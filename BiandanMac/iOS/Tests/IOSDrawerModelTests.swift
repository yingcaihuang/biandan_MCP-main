import XCTest
@testable import BiandanMac
#if DEBUG
@MainActor
final class IOSDrawerModelTests: XCTestCase {
    private let today = LocalDate(year: 2026, month: 5, day: 20)!

    private func counts() -> SidebarCounts { IOSDemo.snapshot(today: today).counts(today: today) }

    func testViewItemsFollowMacOrder() {
        XCTAssertEqual(IOSDrawerModel.viewItems, SidebarItem.views)
        XCTAssertEqual(IOSDrawerModel.viewItems.count, 12)
    }

    func testDestinationMapping() {
        XCTAssertEqual(IOSDrawerModel.destination(for: .calendar), .tab(1))
        XCTAssertEqual(IOSDrawerModel.destination(for: .quadrant), .tab(2))
        XCTAssertEqual(IOSDrawerModel.destination(for: .completed), .filter(.completed))
        XCTAssertEqual(IOSDrawerModel.destination(for: .list("2")), .filter(.list("2")))
    }

    func testBadgeUsesActiveCountsAndOthers() {
        let c = counts()
        func b(_ i: SidebarItem, conflicts: Int = 0) -> Int { IOSDrawerModel.badge(item: i, counts: c, conflictCount: conflicts) }
        XCTAssertEqual(b(.all), c.activePending)
        XCTAssertEqual(b(.important), c.activeImportant)
        XCTAssertEqual(b(.collected), c.activeCollected)
        XCTAssertEqual(b(.today), c.today)
        XCTAssertEqual(b(.next7), c.next7Days)
        XCTAssertEqual(b(.undated), c.undated)
        XCTAssertEqual(b(.completed), c.completed)
        XCTAssertEqual(b(.abandoned), c.abandoned)
        XCTAssertEqual(b(.overdue), c.overdue)
        XCTAssertEqual(b(.conflicts, conflicts: 3), 3)
        XCTAssertEqual(b(.quadrant), 0)
        XCTAssertEqual(b(.calendar), 0)
        XCTAssertLessThan(c.activePending, c.allPending)
    }

    func testDemoCountsAreNonZero() {
        let c = counts()
        for n in [c.overdue, c.today, c.next7Days, c.activeImportant, c.activeCollected, c.completed, c.abandoned, c.undated] {
            XCTAssertGreaterThan(n, 0)
        }
    }

    func testListBadgeExcludesOverdue() {
        var c = SidebarCounts()
        c.perList["2"] = 5
        c.overduePerList["2"] = 2
        XCTAssertEqual(IOSDrawerModel.listBadge("2", counts: c), 3)
        XCTAssertEqual(IOSDrawerModel.listBadge("9", counts: c), 0)
    }

    func testAlertOnlyForOverdueAndConflicts() {
        XCTAssertTrue(IOSDrawerModel.isAlert(.overdue, count: 1))
        XCTAssertTrue(IOSDrawerModel.isAlert(.conflicts, count: 2))
        XCTAssertFalse(IOSDrawerModel.isAlert(.overdue, count: 0))
        XCTAssertFalse(IOSDrawerModel.isAlert(.today, count: 5))
    }

    func testFilterItemsHaveRowsWithDemoData() {
        let model = AppModel()
        model.installDemoData()
        for item in [SidebarItem.completed, .abandoned, .undated, .collected, .important, .overdue] {
            XCTAssertFalse(model.items(for: item).isEmpty, "\(item) 应有数据")
        }
        XCTAssertFalse(model.scheduleConflicts.isEmpty)
    }
}
#endif
