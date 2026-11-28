import XCTest
@testable import BiandanMac

#if DEBUG
final class IOSQuadrantDropTests: XCTestCase {
    private let today = LocalDate(year: 2026, month: 5, day: 20)!

    private func sample() throws -> (DataSnapshot, OccurrenceItem) {
        let snapshot = IOSDemo.snapshot(today: today)
        return (snapshot, try XCTUnwrap(snapshot.item(occurrenceID: "od1")))
    }

    func testResolvesToOtherQuadrants() throws {
        let (snapshot, item) = try sample()
        let payload = IOSQuadrantDrop.payload(for: item)
        XCTAssertEqual(payload, "biandan-occ:od1")
        for q in Quadrant.allCases where q != item.task.quadrant {
            XCTAssertEqual(IOSQuadrantDrop.resolve(payload: payload, target: q, snapshot: snapshot), "od1")
        }
    }

    func testSameQuadrantIgnored() throws {
        let (snapshot, item) = try sample()
        XCTAssertNil(IOSQuadrantDrop.resolve(payload: IOSQuadrantDrop.payload(for: item), target: item.task.quadrant, snapshot: snapshot))
    }

    func testForeignTextIgnored() throws {
        let (snapshot, _) = try sample()
        XCTAssertNil(IOSQuadrantDrop.resolve(payload: "od1", target: .neither, snapshot: snapshot))
        XCTAssertNil(IOSQuadrantDrop.resolve(payload: "hello", target: .neither, snapshot: snapshot))
    }

    func testUnknownIDIgnored() throws {
        let (snapshot, _) = try sample()
        XCTAssertNil(IOSQuadrantDrop.resolve(payload: "biandan-occ:nope", target: .neither, snapshot: snapshot))
    }
}
#endif
