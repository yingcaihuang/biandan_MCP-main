import GRDB
import XCTest
@testable import BiandanMac
final class ImportPeriodTests: XCTestCase {
    private let now = Date(timeIntervalSince1970: 1_800_000_000)
    private func source(_ id: String = "s", period: ImportSyncPeriod?, lastSync: Date? = nil, completedAt: Date? = nil,
                        retryAt: Date? = nil, failures: Int = 0, enabled: Bool = true,
                        kind: ImportSource.Kind = .url) -> ImportSource {
        ImportSource(id: id, kind: kind, name: id, listID: "l", address: "https://x.example.com/\(id)",
                     createdAt: now.addingTimeInterval(-86_400), lastSyncAt: lastSync, lastCount: 0, enabled: enabled,
                     failures: failures, retryAt: retryAt, period: period, completedAt: completedAt)
    }
    func testPeriodCodeRoundTrip() {
        for period in ImportSyncPeriod.choices {
            XCTAssertEqual(ImportSyncPeriod(code: period.code), period)
        }
        XCTAssertEqual(ImportSyncPeriod.manual.code, 0)
        XCTAssertEqual(ImportSyncPeriod.once.code, -1)
        XCTAssertNil(ImportSyncPeriod(code: -2))
        XCTAssertEqual(ImportSyncPeriod.choices.map(\.title),
                       ["仅手动", "一次性", "15 分钟", "30 分钟", "1 小时", "3 小时", "6 小时", "每天"])
    }
    // MARK: 每个来源自己的周期
    func testPerSourceIntervalDecidesDue() {
        let ago = now.addingTimeInterval(-20 * 60)
        let fast = source("a", period: .every(15), lastSync: ago)
        let slow = source("b", period: .every(180), lastSync: ago)
        let manual = source("c", period: .manual, lastSync: now.addingTimeInterval(-86_400 * 30))
        XCTAssertTrue(ImportSchedule.isDue(fast, now: now, defaultMinutes: 30))
        XCTAssertFalse(ImportSchedule.isDue(slow, now: now, defaultMinutes: 30))
        XCTAssertFalse(ImportSchedule.isDue(manual, now: now, defaultMinutes: 30))
        // 全局默认值不影响已有周期的来源。
        XCTAssertFalse(ImportSchedule.isDue(slow, now: now, defaultMinutes: 15))
        // 从没同步过：周期来源马上到期；文件和已暂停的来源永远不到期。
        XCTAssertTrue(ImportSchedule.isDue(source(period: .every(60)), now: now, defaultMinutes: 30))
        XCTAssertFalse(ImportSchedule.isDue(source(period: nil, kind: .file), now: now, defaultMinutes: 30))
        XCTAssertFalse(ImportSchedule.isDue(source(period: .every(60), enabled: false), now: now, defaultMinutes: 30))
        // App 不在前台期间周期已过：回到前台时到期。
        XCTAssertTrue(ImportSchedule.isDue(source(period: .every(60), lastSync: now.addingTimeInterval(-3 * 3600)),
                                           now: now, defaultMinutes: 30))
    }
    // MARK: 一次性
    func testOneShotIsNotRescheduled() {
        let old = now.addingTimeInterval(-86_400 * 10)
        let done = source(period: .once, lastSync: old, completedAt: old)
        XCTAssertFalse(ImportSchedule.isDue(done, now: now, defaultMinutes: 30))
        XCTAssertNil(ImportSchedule.effectiveMinutes(done, defaultMinutes: 30))
        // 首次导入由添加队列驱动：还没失败过，调度器不碰。
        XCTAssertFalse(ImportSchedule.isDue(source(period: .once), now: now, defaultMinutes: 30))
        // 首次导入失败：到 retryAt 之前不重试，之后重试。
        let failed = source(period: .once, retryAt: now.addingTimeInterval(600), failures: 1)
        XCTAssertFalse(ImportSchedule.isDue(failed, now: now, defaultMinutes: 30))
        XCTAssertTrue(ImportSchedule.isDue(failed, now: now.addingTimeInterval(601), defaultMinutes: 30))
        XCTAssertEqual(ImportSchedule.periodText(done, defaultMinutes: 30), "一次性 · 已完成，不再自动同步")
        XCTAssertEqual(ImportSchedule.periodText(source(period: .once), defaultMinutes: 30), "一次性 · 等待首次导入")
    }
    func testChangingPeriodAppliesOneShotRules() {
        var s = source(period: .once, lastSync: now, completedAt: now)
        ImportSchedule.apply(.every(60), to: &s)
        XCTAssertEqual(s.period, .every(60))
        XCTAssertNil(s.completedAt)
        // 已经同步过的来源改成一次性：视为已完成。
        var synced = source(period: .every(30), lastSync: now)
        ImportSchedule.apply(.once, to: &synced)
        XCTAssertEqual(synced.completedAt, now)
        XCTAssertFalse(ImportSchedule.isDue(synced, now: now.addingTimeInterval(86_400), defaultMinutes: 30))
        // 从没同步过的来源改成一次性：还没完成。
        var fresh = source(period: .every(30))
        ImportSchedule.apply(.once, to: &fresh)
        XCTAssertNil(fresh.completedAt)
    }
    func testPeriodAndCompletionPersist() throws {
        let store = try LocalStore()
        try store.saveImportSource(source("a", period: .every(180)))
        try store.saveImportSource(source("b", period: .once, lastSync: now, completedAt: now))
        try store.saveImportSource(source("c", period: .manual))
        let byID = Dictionary(uniqueKeysWithValues: try store.importSources().map { ($0.id, $0) })
        XCTAssertEqual(byID["a"]?.period, .every(180))
        XCTAssertEqual(byID["b"]?.period, .once)
        XCTAssertNotNil(byID["b"]?.completedAt)
        XCTAssertEqual(byID["c"]?.period, .manual)
        XCTAssertNil(byID["c"]?.completedAt)
    }
    // MARK: 旧来源
    func testLegacySourceFallsBackToDefault() throws {
        let store = try LocalStore()
        // 旧版本写入的行：没有 sync_period / completed_at。
        try store.dbQueue.write { db in
            try db.execute(sql: """
                INSERT INTO import_source (id, kind, name, list_id, address, created_at, last_count, enabled)
                VALUES ('old', 'url', '旧订阅', 'l', 'https://x.example.com/old', '2026-01-01T00:00:00.000Z', 0, 1)
                """)
        }
        let legacy = try XCTUnwrap(store.importSources().first)
        XCTAssertNil(legacy.period)
        XCTAssertNil(legacy.completedAt)
        XCTAssertEqual(ImportSchedule.effectiveMinutes(legacy, defaultMinutes: 30), 30)
        XCTAssertNil(ImportSchedule.effectiveMinutes(legacy, defaultMinutes: 0))
        var due = legacy
        due.lastSyncAt = now.addingTimeInterval(-31 * 60)
        XCTAssertTrue(ImportSchedule.isDue(due, now: now, defaultMinutes: 30))
        XCTAssertFalse(ImportSchedule.isDue(due, now: now, defaultMinutes: 60))
        XCTAssertFalse(ImportSchedule.isDue(due, now: now, defaultMinutes: 0))
        XCTAssertEqual(ImportSchedule.periodText(legacy, defaultMinutes: 30), "跟随默认（每 30 分钟）")
        XCTAssertEqual(ImportSchedule.periodText(legacy, defaultMinutes: 0), "跟随默认（仅手动）")
    }
    // MARK: 按来源的退避
    func testBackoffIsPerSource() {
        let fast = source("a", period: .every(15))
        let slow = source("b", period: .every(360))
        XCTAssertEqual(ImportSchedule.retryInterval(fast, defaultMinutes: 30), 15)
        XCTAssertEqual(ImportSchedule.retryInterval(slow, defaultMinutes: 30), 360)
        XCTAssertEqual(ImportSchedule.retryInterval(source(period: .once), defaultMinutes: 30), 30)
        XCTAssertEqual(ImportSchedule.retryInterval(source(period: nil), defaultMinutes: 60), 60)
        XCTAssertEqual(ImportSchedule.retryInterval(source(period: .manual), defaultMinutes: 30), 0)
        let fastDelay = ImportBackoff.delayMinutes(failures: 3, interval: ImportSchedule.retryInterval(fast, defaultMinutes: 30))
        let slowDelay = ImportBackoff.delayMinutes(failures: 3, interval: ImportSchedule.retryInterval(slow, defaultMinutes: 30))
        XCTAssertEqual(fastDelay, 30)
        XCTAssertEqual(slowDelay, 720)
        XCTAssertNotEqual(fastDelay, slowDelay)
        // 最长 12 小时。
        XCTAssertEqual(ImportBackoff.delayMinutes(failures: 12, interval: 15), ImportBackoff.maxDelayMinutes)
        XCTAssertEqual(ImportBackoff.delayMinutes(failures: 3, interval: 1440), ImportBackoff.maxDelayMinutes)
        // 一个来源在退避中，不影响另一个来源到期。
        let backedOff = source("a", period: .every(15), lastSync: now.addingTimeInterval(-3600),
                               retryAt: now.addingTimeInterval(1800), failures: 3)
        let other = source("b", period: .every(15), lastSync: now.addingTimeInterval(-3600))
        XCTAssertFalse(ImportSchedule.isDue(backedOff, now: now, defaultMinutes: 30))
        XCTAssertTrue(ImportSchedule.isDue(other, now: now, defaultMinutes: 30))
    }
    func testPeriodTexts() {
        XCTAssertEqual(ImportSchedule.periodText(source(period: .every(30)), defaultMinutes: 30), "每 30 分钟")
        XCTAssertEqual(ImportSchedule.periodText(source(period: .every(60)), defaultMinutes: 30), "每 1 小时")
        XCTAssertEqual(ImportSchedule.periodText(source(period: .every(1440)), defaultMinutes: 30), "每天")
        XCTAssertEqual(ImportSchedule.periodText(source(period: .manual), defaultMinutes: 30), "仅手动")
        XCTAssertEqual(AppModel.importIntervalTitle(1440), "每天")
        XCTAssertEqual(AppModel.importIntervalTitle(0), "仅手动")
    }
    func testQueuedSourcesAreLeftToTheImportQueue() {
        let now = Date()
        let queued = source("q", period: .every(30))
        let ready = source("r", period: .every(30), lastSync: now.addingTimeInterval(-7200))
        let due = ImportSchedule.dueSources([queued, ready], now: now, defaultMinutes: 30, queued: { $0 == "q" })
        XCTAssertEqual(due.map(\.id), ["r"])
        let all = ImportSchedule.dueSources([queued, ready], now: now, defaultMinutes: 30, queued: { _ in false })
        XCTAssertEqual(all.count, 2)
    }
}
