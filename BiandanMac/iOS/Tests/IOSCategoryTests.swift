import XCTest
@testable import BiandanMac
#if DEBUG
final class IOSCategoryTests: XCTestCase {
    private let today = LocalDate(year: 2026, month: 5, day: 20)!
    private func item(_ id: String, in snapshot: DataSnapshot) throws -> OccurrenceItem {
        try XCTUnwrap(snapshot.item(occurrenceID: id))
    }
    func testExistingListGivesNameAndColor() throws {
        let snapshot = IOSDemo.snapshot(today: today)
        let label = try XCTUnwrap(IOSCategoryLabel.make(try item("od1", in: snapshot), snapshot: snapshot, hideListID: nil))
        XCTAssertEqual(label.name, "工作")
    }
    func testMissingListIsUncategorized() throws {
        let snapshot = IOSDemo.snapshot(today: today)
        let orphan = DataSnapshot()
        let label = try XCTUnwrap(IOSCategoryLabel.make(try item("od1", in: snapshot), snapshot: orphan, hideListID: nil))
        XCTAssertEqual(label.name, "未分类")
    }
    func testHideListIDReturnsNilOnlyForThatList() throws {
        let snapshot = IOSDemo.snapshot(today: today)
        let work = try item("od1", in: snapshot)
        XCTAssertNil(IOSCategoryLabel.make(work, snapshot: snapshot, hideListID: work.task.id3))
        XCTAssertNotNil(IOSCategoryLabel.make(work, snapshot: snapshot, hideListID: "3"))
    }
    func testDemoHasDistinctListColors() {
        let lists = IOSDemo.snapshot(today: today).lists
        XCTAssertGreaterThanOrEqual(Set(lists.map(\.favoritesColor)).count, 3)
    }
}
#endif
