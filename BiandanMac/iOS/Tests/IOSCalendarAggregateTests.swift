import XCTest
@testable import BiandanMac
#if DEBUG
final class IOSCalendarAggregateTests: XCTestCase {
    private let today = LocalDate(year: 2026, month: 5, day: 20)!
    private lazy var snapshot = IOSDemo.snapshot(today: today)
    private func item(_ id: String) throws -> OccurrenceItem { try XCTUnwrap(snapshot.item(occurrenceID: id)) }

    func testMultiDayItemAppearsOnEachCoveredDay() throws {
        let d1 = try item("od1") // today ... today+3
        let index = IOSCalendarAggregate.index([d1], from: today.adding(days: -5), to: today.adding(days: 10))
        XCTAssertEqual(Set(index.keys), Set((0...3).map { today.adding(days: $0) }))
    }

    func testRangeIsClampedToWindow() throws {
        let d8 = try item("od8") // today-2 ... today+6
        let index = IOSCalendarAggregate.index([d8], from: today, to: today.adding(days: 2))
        XCTAssertEqual(Set(index.keys), Set((0...2).map { today.adding(days: $0) }))
    }

    func testItemOutsideWindowAndEmptyDays() throws {
        let d1 = try item("od1")
        let index = IOSCalendarAggregate.index([d1], from: today.adding(days: 20), to: today.adding(days: 30))
        XCTAssertTrue(index.isEmpty)
        XCTAssertNil(IOSCalendarAggregate.index([d1], from: today, to: today.adding(days: 5))[today.adding(days: 4)])
        XCTAssertTrue(IOSCalendarAggregate.index([d1], from: today.adding(days: 3), to: today).isEmpty)
    }

    func testSplitLimitAndMore() throws {
        let items = try ["od1", "od3", "od4", "od9"].map(item)
        let r = IOSCalendarAggregate.split(items, limit: 2)
        XCTAssertEqual(r.shown.count, 2)
        XCTAssertEqual(r.more, 2)
        let all = IOSCalendarAggregate.split(items, limit: 10)
        XCTAssertEqual(all.shown.count, 4)
        XCTAssertEqual(all.more, 0)
        let none = IOSCalendarAggregate.split(items, limit: 0)
        XCTAssertEqual(none.shown.count, 0)
        XCTAssertEqual(none.more, 4)
        XCTAssertEqual(IOSCalendarAggregate.split([], limit: 3).more, 0)
    }

    func testSplitPutsPendingBeforeDone() throws {
        let done = try item("od11") // completed
        let pending = try item("od10")
        let r = IOSCalendarAggregate.split([done, pending], limit: 1)
        XCTAssertEqual(r.shown.first?.id, pending.id)
        XCTAssertEqual(r.more, 1)
    }

    func testHeatThresholds() {
        XCTAssertEqual([0, 1, 2, 3, 4, 9].map(IOSCalendarAggregate.heat), [0, 1, 2, 2, 3, 3])
    }

    func testTitleLimitScalesWithHeightAndWidth() {
        XCTAssertEqual(IOSCalendarAggregate.titleLimit(cellHeight: 20, regular: false), 0)
        XCTAssertEqual(IOSCalendarAggregate.titleLimit(cellHeight: 60, regular: false), 2)
        XCTAssertEqual(IOSCalendarAggregate.titleLimit(cellHeight: 200, regular: false), 3)
        XCTAssertEqual(IOSCalendarAggregate.titleLimit(cellHeight: 200, regular: true), 6)
    }
}
#endif
