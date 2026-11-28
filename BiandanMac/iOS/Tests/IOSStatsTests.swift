import XCTest
@testable import BiandanMac

@MainActor
final class IOSStatsTests: XCTestCase {
    private let today = LocalDate(year: 2026, month: 11, day: 21)!
    private func noon(_ daysAgo: Int) -> Date { today.adding(days: -daysAgo).date().addingTimeInterval(12 * 3600) }
    private var empty: DataSnapshot { DataSnapshot(lists: [], tasks: [], occurrences: [], focus: [], lastPulledAt: nil) }

    func testSettingsCatalogHasStatsAfterImport() {
        let data = IOSSettingsCatalog.groups.first { $0.id == "data" }!.rows.map(\.capability)
        XCTAssertEqual(data.firstIndex(of: .stats), data.firstIndex(of: .importSources)! + 1)
        XCTAssertEqual(IOSSettingsCatalog.allRows.first { $0.capability == .stats }?.title, "统计")
    }

    func testColumnCount() {
        XCTAssertEqual(IOSStatsRules.columnCount(width: 390), 1)
        XCTAssertEqual(IOSStatsRules.columnCount(width: 820), 2)
    }

    func testEmptyStateFlags() {
        let input = IOSStatsInput(aiRecords: [], decisionRecords: [], importLogs: [])
        for subject in IOSStatsSubject.allCases {
            XCTAssertFalse(IOSStatsRules.hasData(subject, snapshot: empty, input: input), subject.title)
            XCTAssertFalse(subject.emptyTitle.isEmpty)
        }
        var record = AIUsageRecord(date: noon(1), model: "deepseek-v4-flash", host: "api.deepseek.com", trigger: .manual)
        record.success = true
        let withAI = IOSStatsInput(aiRecords: [record], decisionRecords: [], importLogs: [])
        XCTAssertTrue(IOSStatsRules.hasData(.ai, snapshot: empty, input: withAI))
        XCTAssertFalse(IOSStatsRules.hasData(.decision, snapshot: empty, input: withAI))
    }

    func testTaskTilesOnEmptySnapshot() {
        let s = StatsCalculator.summary(empty, range: .week, today: today, weekStart: 1)
        let tiles = IOSStatsRules.taskTiles(s)
        XCTAssertEqual(tiles.map(\.id), ["done", "rate", "overdue", "avg", "focus"])
        XCTAssertEqual(tiles[0].value, "0")
        XCTAssertEqual(tiles[1].value, "—", "没有到期项时不显示百分比")
        XCTAssertFalse(tiles[2].warning)
        XCTAssertEqual(IOSStatsRules.completedPoints(s).count, 7)
    }

    func testAITilesFormatting() {
        var ok = AIUsageRecord(date: noon(1), model: "deepseek-v4-flash", host: "api.deepseek.com", trigger: .manual)
        ok.apply(AITokenUsage(prompt: 20_000, completion: 5_000, cacheHit: 10_000, cacheMiss: 10_000))
        ok.success = true
        ok.durationMs = 2000
        ok.events = 2
        var bad = AIUsageRecord(date: noon(2), model: "deepseek-v4-flash", host: "api.deepseek.com", trigger: .manual)
        bad.error = "超时"
        let s = AIUsageStats.summary([ok, bad], range: .week, today: today, weekStart: 1)
        let tiles = Dictionary(uniqueKeysWithValues: IOSStatsRules.aiTiles(s).map { ($0.id, $0) })
        XCTAssertEqual(tiles["calls"]?.value, "2")
        XCTAssertEqual(tiles["calls"]?.caption, "成功 1 · 失败 1")
        XCTAssertEqual(tiles["rate"]?.value, "50%")
        XCTAssertEqual(tiles["tokens"]?.value, AIUsageFormat.tokens(25_000))
        XCTAssertEqual(tiles["tokens"]?.value, "2.5 万")
        XCTAssertEqual(tiles["events"]?.value, "2")
        XCTAssertEqual(tiles["cost"]?.value, AIUsageFormat.cost(s.cost))
        let call = IOSStatsRules.aiCallPoints(s)
        XCTAssertEqual(call.filter { $0.series == "失败" }.map(\.value).reduce(0, +), 1)
        XCTAssertEqual(IOSStatsRules.aiModelShares(s).first?.count, 2)
    }

    func testSharesSortByCountThenTitle() {
        let rows = [IOSStatsShare(id: "a", title: "B", count: 2), IOSStatsShare(id: "b", title: "A", count: 5),
                    IOSStatsShare(id: "c", title: "C", count: 2)]
        XCTAssertEqual(IOSStatsRules.sortedShares(rows).map(\.id), ["b", "a", "c"])
    }

    func testDecisionTiles() {
        func rec(_ outcome: DecisionOutcome, _ days: Int) -> DecisionRecord {
            var r = DecisionRecord(date: noon(days), trigger: .quickAdd, sensitivity: .balanced, aiModel: "deepseek-v4-flash")
            r.outcome = outcome
            r.durationMs = 200
            return r
        }
        let s = DecisionStats.summary([rec(.pass, 1), rec(.block, 1), rec(.block, 2), rec(.failed, 3)],
                                      range: .week, today: today, weekStart: 1)
        let tiles = Dictionary(uniqueKeysWithValues: IOSStatsRules.decisionTiles(s).map { ($0.id, $0) })
        XCTAssertEqual(tiles["calls"]?.value, "4")
        XCTAssertEqual(tiles["block"]?.value, "67%", "拦下率只算判断成功的 3 次")
        XCTAssertEqual(tiles["false"]?.value, "—")
        XCTAssertEqual(IOSStatsRules.decisionOutcomeShares(s).map(\.count), [1, 2, 1])
        XCTAssertEqual(IOSStatsRules.decisionPoints(s).count, s.buckets.count * 3)
    }

    func testImportTiles() {
        func log(_ ok: Bool, _ days: Int, added: Int) -> ImportSyncLog {
            ImportSyncLog(id: Int64(days), sourceID: "s", sourceName: "团队日历", trigger: .automatic, startedAt: noon(days),
                          durationMs: 1000, ok: ok, fetched: 10, added: added, updated: 0, removed: 0, failed: 0,
                          message: ok ? "" : "网络错误")
        }
        let s = ImportSyncStats.summary([log(true, 1, added: 3), log(false, 2, added: 0), log(true, 3, added: 2)],
                                        range: .week, today: today, weekStart: 1)
        let tiles = Dictionary(uniqueKeysWithValues: IOSStatsRules.importTiles(s).map { ($0.id, $0) })
        XCTAssertEqual(tiles["syncs"]?.value, "3")
        XCTAssertEqual(tiles["syncs"]?.caption, "成功 2 · 失败 1")
        XCTAssertEqual(tiles["added"]?.value, "5")
        XCTAssertEqual(tiles["rate"]?.value, "67%")
        XCTAssertEqual(IOSStatsRules.importSourceShares(s).first?.count, 3)
    }

    func testDemoInputIsInMemoryAndPopulated() {
        #if DEBUG
        let input = IOSDemo.statsInput(today: today)
        XCTAssertFalse(input.aiRecords.isEmpty)
        XCTAssertFalse(input.decisionRecords.isEmpty)
        XCTAssertFalse(input.importLogs.isEmpty)
        #endif
    }

    func testAICSVUsesGivenRecordsOnly() {
        var record = AIUsageRecord(date: noon(1), model: "m", host: "h", trigger: .manual)
        record.success = true
        let text = AIUsageLogCSV(records: [record]).text
        XCTAssertEqual(text.split(separator: "\n").count, 2, "表头加一行")
    }
}
