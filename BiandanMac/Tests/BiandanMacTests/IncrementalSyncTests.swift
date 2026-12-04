import XCTest
@testable import BiandanMac

final class IncrementalSyncTests: XCTestCase {
    private typealias Event = SyncAPIClient.ChangeEvent

    private func task(_ id: String, _ title: String, version: Int = 1, extra: JSONObject = [:]) -> RawRecord {
        RawRecord(kind: .task, cloudID: "c\(id)", version: version, createdTime: nil, editedTime: nil,
                  attributes: ["id1": .int(Int64(id)!), "taskTitle": .string(title), "id3": .int(1)]
                      .merging(extra) { _, new in new })
    }

    private func key(_ id: String, _ kind: RecordKind = .task) -> RemovedRecord {
        RemovedRecord(kind: kind, cloudID: "c\(id)")
    }

    // MARK: - 解析变更页

    func testParseChangesNormalizesEvents() throws {
        let page = try SyncAPIClient.parseChanges([
            "changes": .array([
                .object(["id": .string("c1"), "changeType": .string("Task"), "deleted": .bool(false),
                         "record": .object(["kind": .string("Task"), "id": .string("c1"), "version": .int(3),
                                            "attributes": .object(["id1": .int(1), "taskTitle": .string("a")])])]),
                .object(["id": .int(42), "changeType": .string("tomato"), "deleted": .bool(true)]),
                .object(["id": .string("x"), "changeType": .string("otherTable"), "deleted": .bool(false)]),
            ]),
            "nextCursor": .null,
            "newStartCursor": .string("n2"),
        ], cursor: "n1")
        XCTAssertEqual(page.changes.count, 2, "不认识的表跳过")
        XCTAssertEqual(page.changes[0].kind, .task)
        XCTAssertEqual(page.changes[0].record?.version, 3)
        XCTAssertEqual(page.changes[0].record?.attributes?.string("taskTitle"), "a")
        XCTAssertEqual(page.changes[1], Event(kind: .tomato, cloudID: "42", deleted: true, record: nil))
        XCTAssertNil(page.nextCursor)
        XCTAssertEqual(page.newStartCursor, "n2")
    }

    func testRecordWithoutIntegerVersionNeedsDetail() throws {
        let page = try SyncAPIClient.parseChanges([
            "changes": .array([.object(["id": .string("c1"), "changeType": .string("Task"), "deleted": .bool(false),
                                        "record": .object(["version": .string("3"),
                                                           "attributes": .object(["id1": .int(1)])])])]),
            "nextCursor": .string("n2"),
        ], cursor: "n1")
        XCTAssertNil(page.changes[0].record)
        XCTAssertEqual(page.nextCursor, "n2")
    }

    func testParseChangesRejectsBrokenPages() {
        func code(_ result: JSONObject) -> String? {
            do {
                _ = try SyncAPIClient.parseChanges(result, cursor: "n1")
                return nil
            } catch let error as CloudError {
                return error.code
            } catch {
                return "other"
            }
        }
        let required = SyncAPIClient.snapshotRequired
        func one(_ event: JSONObject) -> JSONObject {
            ["changes": .array([.object(event)]), "newStartCursor": .string("n2")]
        }
        XCTAssertEqual(code(["changes": .array([]), "nextCursor": .string("n1")]), required, "游标没前进")
        XCTAssertEqual(code(["changes": .array([])]), required, "末页没有新起点")
        XCTAssertEqual(code(["nextCursor": .string("n2")]), required, "没有 changes")
        XCTAssertEqual(code(["changes": .array([]), "newStartCursor": .int(5)]), required, "游标不是字符串")
        XCTAssertEqual(code(one(["id": .string("c1"), "changeType": .string("Task")])), required, "缺删除标记")
        XCTAssertEqual(code(one(["changeType": .string("Task"), "deleted": .bool(false)])), required, "缺 ID")
        XCTAssertEqual(code(one(["id": .string(".."), "changeType": .string("Task"), "deleted": .bool(false)])),
                       required, "ID 是 ..")
        XCTAssertEqual(code(one(["id": .string("c1"), "deleted": .bool(false)])), required, "缺表名")
        XCTAssertEqual(code(one(["id": .string("c1"), "changeType": .string("Task"), "deleted": .bool(false),
                                 "record": .object(["kind": .string("favorites")])])), required, "表名矛盾")
        XCTAssertEqual(code(one(["id": .string("c1"), "changeType": .string("Task"), "deleted": .bool(false),
                                 "record": .object(["id": .string("c2"), "version": .int(1),
                                                    "attributes": .object([:])])])), required, "ID 不一致")
    }

    // MARK: - 哪些变更直接采用、哪些要核对

    func testPlanUsesEventRecordsAndChecksTheRest() {
        let stored: [RemovedRecord: RawRecord] = [
            key("1"): task("1", "a", version: 2),
            key("3"): task("3", "c", version: 5),
            key("4"): task("4", "d", extra: ["futureField": .string("x")]),
            key("5"): task("5", "e"),
            key("6"): task("6", "f", version: 2),
        ]
        let events: [RemovedRecord: Event] = [
            key("1"): Event(kind: .task, cloudID: "c1", deleted: false, record: task("1", "a2", version: 3)),
            key("2"): Event(kind: .task, cloudID: "c2", deleted: false, record: task("2", "new")),
            key("3"): Event(kind: .task, cloudID: "c3", deleted: false, record: task("3", "old", version: 4)),
            key("4"): Event(kind: .task, cloudID: "c4", deleted: false, record: task("4", "d", version: 2)),
            key("5"): Event(kind: .task, cloudID: "c5", deleted: true, record: nil),
            key("6"): Event(kind: .task, cloudID: "c6", deleted: false, record: task("6", "f2", version: 2)),
            key("7"): Event(kind: .task, cloudID: "c7", deleted: false, record: nil),
        ]
        let plan = SyncEngine.plan(events, stored: stored)
        XCTAssertEqual(plan.upserted, [task("1", "a2", version: 3)])
        XCTAssertEqual(plan.skipped, 1, "比本地旧的版本跳过")
        // 本地没有、字段变少、删除、同版本不同内容、没有记录：都按 ID 核对。
        XCTAssertEqual(plan.details, [key("2"), key("4"), key("5"), key("6"), key("7")])
    }

    // MARK: - 本地库

    func testFullApplySavesAndClearsCursor() throws {
        let store = try LocalStore()
        XCTAssertNil(try store.syncCursor())
        let at = Date(timeIntervalSince1970: 1_000)
        _ = try store.apply([.task: [task("1", "a")]], startCursor: "s1", at: at)
        XCTAssertEqual(try store.syncCursor(), SyncCursor(cursor: "s1", snapshotAt: at))
        // 完整同步没取到起点：清掉旧起点，下次仍完整同步。
        _ = try store.apply([.task: [task("1", "a")]])
        XCTAssertNil(try store.syncCursor())
    }

    func testIncrementalApplyTouchesOnlyChangedRecords() throws {
        let store = try LocalStore()
        let snapshotAt = Date(timeIntervalSince1970: 1_000)
        _ = try store.apply([.task: [task("1", "a"), task("2", "b"), task("3", "c")]], startCursor: "s1", at: snapshotAt)

        let report = try store.applyIncremental(
            [task("1", "a2", version: 2), task("9", "new"), task("2", "ignored", version: 9)],
            removed: [key("2"), key("404", .tomato)], startCursor: "s2", at: Date(timeIntervalSince1970: 2_000))
        XCTAssertTrue(report.incremental)
        XCTAssertEqual(report.changes[.task], StoreChange(inserted: 1, updated: 1, deleted: 1, unchanged: 0))
        XCTAssertNil(report.changes[.tomato], "本地没有的记录不算删除")

        let snapshot = try store.loadSnapshot()
        XCTAssertEqual(snapshot.tasks["1"]?.taskTitle, "a2")
        XCTAssertNil(snapshot.tasks["2"], "同时出现在删除里的以删除为准")
        XCTAssertEqual(snapshot.tasks["3"]?.taskTitle, "c", "不在变更里的记录不动")
        XCTAssertEqual(snapshot.tasks["9"]?.taskTitle, "new")
        XCTAssertEqual(try store.syncCursor(), SyncCursor(cursor: "s2", snapshotAt: snapshotAt),
                       "增量同步只换起点，不改完整同步时间")

        let found = try store.storedRecords([key("1"), key("3"), key("404")])
        XCTAssertEqual(found.count, 2)
        XCTAssertEqual(found[key("1")]?.version, 2)
    }

    func testClearAndWipeRemoveCursor() throws {
        let store = try LocalStore()
        _ = try store.apply([.task: [task("1", "a")]], startCursor: "s1")
        try store.clearSyncCursor()
        XCTAssertNil(try store.syncCursor())
        XCTAssertEqual(try store.loadSnapshot().tasks.count, 1, "清起点不清数据")

        _ = try store.apply([.task: [task("1", "a")]], startCursor: "s1")
        try store.wipe()
        XCTAssertNil(try store.syncCursor())
    }

    func testWhenToSyncFully() {
        let now = Date(timeIntervalSince1970: 100_000)
        let recent = now.addingTimeInterval(-600)
        XCTAssertNotNil(SyncEngine.fullSyncReason(requestedFull: true, snapshotAt: recent, now: now, retryAt: .distantPast),
                        "手动同步总是完整同步")
        XCTAssertNil(SyncEngine.fullSyncReason(requestedFull: false, snapshotAt: recent, now: now, retryAt: .distantPast),
                     "自动同步、1 小时内做过完整同步：只读变更")
        XCTAssertNotNil(SyncEngine.fullSyncReason(requestedFull: false, snapshotAt: nil, now: now, retryAt: .distantPast))
        XCTAssertNotNil(SyncEngine.fullSyncReason(requestedFull: false, snapshotAt: now.addingTimeInterval(-3_600),
                                                  now: now, retryAt: .distantPast), "超过 1 小时做完整核对")
        XCTAssertNotNil(SyncEngine.fullSyncReason(requestedFull: false, snapshotAt: now.addingTimeInterval(60),
                                                  now: now, retryAt: .distantPast), "时钟回拨")
        XCTAssertNotNil(SyncEngine.fullSyncReason(requestedFull: false, snapshotAt: recent, now: now,
                                                  retryAt: now.addingTimeInterval(60)), "云端不支持增量的退避期内")
    }

    func testFallbackRules() {
        XCTAssertTrue(SyncEngine.fallsBackToFull(CloudError("x", status: 410, code: SyncAPIClient.snapshotRequired)))
        XCTAssertTrue(SyncEngine.fallsBackToFull(CloudError("x", status: 404)))
        XCTAssertTrue(SyncEngine.fallsBackToFull(CloudError("x", status: 500)))
        XCTAssertFalse(SyncEngine.fallsBackToFull(CloudError("x", status: 401)))
        XCTAssertFalse(SyncEngine.fallsBackToFull(CloudError("x", status: 429)))
        XCTAssertFalse(SyncEngine.fallsBackToFull(CloudError("x", network: true)))
    }
}
