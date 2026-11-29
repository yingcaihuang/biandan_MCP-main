import XCTest
#if DEBUG
@testable import BiandanMac

final class IOSToastTests: XCTestCase {
    func testResolveAnchorVisible() {
        XCTAssertEqual(IOSToastPlacement.resolve(anchor: "a", visible: ["a"]), .card("a"))
    }
    func testResolveAnchorNotVisible() {
        XCTAssertEqual(IOSToastPlacement.resolve(anchor: "a", visible: ["b"]), .bottomBanner)
        XCTAssertEqual(IOSToastPlacement.resolve(anchor: "a", visible: []), .bottomBanner)
    }
    func testResolveNilAnchor() {
        XCTAssertEqual(IOSToastPlacement.resolve(anchor: nil, visible: ["a"]), .bottomBanner)
    }
    func testResolveMultipleVisible() {
        XCTAssertEqual(IOSToastPlacement.resolve(anchor: "b", visible: ["a", "b", "c"]), .card("b"))
    }

    @MainActor func testRegistryAddRemove() {
        let center = IOSToastCenter()
        center.cardAppeared("a")
        center.cardAppeared("a")
        center.cardAppeared("b")
        XCTAssertEqual(center.visibleAnchors, ["a", "b"])
        center.cardDisappeared("a")
        XCTAssertEqual(center.visibleAnchors, ["a", "b"])
        center.cardDisappeared("a")
        XCTAssertEqual(center.visibleAnchors, ["b"])
        center.cardDisappeared("zzz")
        XCTAssertEqual(center.visibleAnchors, ["b"])
    }

    @MainActor func testPlacementFollowsVisibility() {
        let center = IOSToastCenter()
        center.show("x", anchor: "a")
        XCTAssertEqual(center.placement, .bottomBanner)
        center.cardAppeared("a")
        XCTAssertEqual(center.placement, .card("a"))
        center.cardDisappeared("a")
        XCTAssertEqual(center.placement, .bottomBanner)
    }

    @MainActor func testSecondToastIsNotClearedByFirstTimer() async {
        let center = IOSToastCenter()
        center.show("first", duration: .milliseconds(100))
        center.show("second", anchor: "a", duration: .milliseconds(500))
        try? await Task.sleep(for: .milliseconds(250))
        XCTAssertEqual(center.message, "second")
        XCTAssertEqual(center.anchor, "a")
        try? await Task.sleep(for: .milliseconds(500))
        XCTAssertNil(center.message)
        XCTAssertNil(center.anchor)
    }
}
#endif
