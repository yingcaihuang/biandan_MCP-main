import XCTest
@testable import BiandanMac
#if DEBUG
/// 查询缓存（AppModel+QueryCache.swift）：同一份数据只算一次，数据一变就重新算。
@MainActor
final class IOSQueryCacheTests: XCTestCase {
    private let today = LocalDate(year: 2026, month: 11, day: 27)!

    private func demoModel() -> AppModel {
        let model = AppModel()
        model.today = today
        model.snapshot = IOSDemo.snapshot(today: today)
        return model
    }

    func testSameQueryIsCached() {
        let model = demoModel()
        XCTAssertTrue(model.queryCache.isEmpty)
        let first = model.items(for: .all)
        XCTAssertEqual(model.queryCache.count, 1)
        let second = model.items(for: .all)
        XCTAssertEqual(first.map(\.id), second.map(\.id))
        XCTAssertEqual(model.queryCache.count, 1)
    }

    func testEditingSnapshotClearsCache() throws {
        let model = demoModel()
        let before = model.items(for: .all)
        let target = try XCTUnwrap(before.first)
        XCTAssertFalse(model.queryCache.isEmpty)
        // 原地修改也要清空：放弃这一项后，「全部待办」里不应再有它。
        model.snapshot.editOccurrence(target.id) { $0.completedCount = -1 }
        XCTAssertTrue(model.queryCache.isEmpty)
        XCTAssertFalse(model.items(for: .all).contains { $0.id == target.id })
    }

    func testSearchTextIsPartOfTheKey() {
        let model = demoModel()
        let all = model.items(for: .all)
        model.searchText = "不会匹配到任何待办的搜索词"
        XCTAssertTrue(model.items(for: .all).isEmpty)
        model.searchText = ""
        XCTAssertEqual(model.items(for: .all).map(\.id), all.map(\.id))
    }

    func testCacheSizeIsCapped() {
        let model = demoModel()
        for i in 0..<(AppModel.queryCacheLimit + 10) {
            model.searchText = "搜索\(i)"
            _ = model.items(for: .all)
        }
        XCTAssertLessThanOrEqual(model.queryCache.count, AppModel.queryCacheLimit)
    }
}
#endif
