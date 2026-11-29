import XCTest
@testable import BiandanMac

final class IOSFabLayoutTests: XCTestCase {
    private let area = IOSFabArea(container: CGSize(width: 400, height: 700), top: 64, bottom: 16, side: 20,
                                  group: CGSize(width: 56, height: 56))

    func testDefaultPlacementIsBottomTrailing() {
        XCTAssertEqual(IOSFabPlacement.default, IOSFabPlacement(edge: .trailing, ratio: 1))
        let c = area.center(for: .default)
        XCTAssertEqual(c.x, 400 - 20 - 28)
        XCTAssertEqual(c.y, 700 - 16 - 28)
    }
    func testTopPlacementStopsBelowHeader() {
        let c = area.center(for: IOSFabPlacement(edge: .leading, ratio: 0))
        XCTAssertEqual(c.x, 20 + 28)
        XCTAssertEqual(c.y - 28, 64)   // 组上沿正好在页眉下沿
    }
    func testClampKeepsPointInsideSafeRange() {
        let p = area.clamp(CGPoint(x: -50, y: 9999))
        XCTAssertEqual(p, CGPoint(x: 48, y: 700 - 16 - 28))
        let q = area.clamp(CGPoint(x: 9999, y: -9999))
        XCTAssertEqual(q, CGPoint(x: 400 - 48, y: 64 + 28))
    }
    func testSnapPicksNearerEdgeAndKeepsVerticalRatio() {
        let left = area.snap(CGPoint(x: 150, y: 374))
        XCTAssertEqual(left.edge, .leading)
        XCTAssertEqual(left.ratio, 0.5, accuracy: 0.001)
        XCTAssertEqual(area.snap(CGPoint(x: 250, y: 374)).edge, .trailing)
        XCTAssertEqual(area.snap(CGPoint(x: 200, y: 300)).edge, .trailing) // 正中间归右边
    }
    func testSnapOutsideAreaIsClamped() {
        let p = area.snap(CGPoint(x: 10, y: -100))
        XCTAssertEqual(p, IOSFabPlacement(edge: .leading, ratio: 0))
        XCTAssertEqual(area.snap(CGPoint(x: 390, y: 5000)), IOSFabPlacement(edge: .trailing, ratio: 1))
    }
    func testBottomReserveKeepsButtonAbovePanel() {
        let withPanel = IOSFabArea(container: area.container, top: 64, bottom: 44 + 16, side: 20, group: area.group)
        XCTAssertEqual(withPanel.center(for: .default).y + 28, 700 - 44 - 16)
    }
    func testRatioSurvivesResizeAndRotation() {
        let placement = IOSFabPlacement(edge: .leading, ratio: 0.4)
        let landscape = IOSFabArea(container: CGSize(width: 900, height: 400), top: 64, bottom: 16, side: 20, group: area.group)
        let c = landscape.center(for: placement)
        let back = landscape.snap(c)
        XCTAssertEqual(back.edge, placement.edge)
        XCTAssertEqual(back.ratio, placement.ratio, accuracy: 1e-9)
        XCTAssertTrue(landscape.yRange.contains(c.y))
        XCTAssertEqual(c.x, 48)
    }
    func testTooSmallContainerCollapsesToCenter() {
        let tiny = IOSFabArea(container: CGSize(width: 40, height: 100), top: 64, bottom: 16, side: 20, group: area.group)
        let c = tiny.center(for: IOSFabPlacement(edge: .trailing, ratio: 0.3))
        XCTAssertTrue(c.x.isFinite && c.y.isFinite)
        XCTAssertEqual(tiny.snap(c).ratio, 1)
    }
    func testGroupWithAccessoryUsesTallerRange() {
        let group = IOSFabMetrics.groupSize(pad: false, hasAccessory: true)
        XCTAssertEqual(group.height, 56 + 44 + 10)
        let tall = IOSFabArea(container: area.container, top: 64, bottom: 16, side: 20, group: group)
        XCTAssertEqual(tall.center(for: .default).y + group.height / 2, 700 - 16)
    }
    func testStorageRoundTripAndFallback() {
        let p = IOSFabPlacement(edge: .leading, ratio: 0.4)
        XCTAssertEqual(IOSFabPlacement.parse(p.storageValue), p)
        XCTAssertEqual(IOSFabPlacement.parse(nil), .default)
        XCTAssertEqual(IOSFabPlacement.parse(""), .default)
        XCTAssertEqual(IOSFabPlacement.parse("top:0.2"), .default)
        XCTAssertEqual(IOSFabPlacement.parse("leading:abc"), .default)
        XCTAssertEqual(IOSFabPlacement.parse("trailing:7").ratio, 1)
        XCTAssertEqual(IOSFabPlacement.parse("leading:-3").ratio, 0)
        XCTAssertEqual(IOSFabPlacement(edge: .leading, ratio: .nan).ratio, 1)
    }
    func testDebugShorthand() {
        XCTAssertEqual(IOSFabPlacement.parseShorthand("left-0.4"), IOSFabPlacement(edge: .leading, ratio: 0.4))
        XCTAssertEqual(IOSFabPlacement.parseShorthand("right-1"), IOSFabPlacement(edge: .trailing, ratio: 1))
        XCTAssertNil(IOSFabPlacement.parseShorthand("middle-1"))
    }
    func testContentInsetOnlyReservesWhenNearBottom() {
        let bottom = IOSFabMetrics.contentInset(.default, pad: false, hasAccessory: false)
        XCTAssertEqual(bottom, 56 + 16 + 12)
        XCTAssertEqual(IOSFabMetrics.contentInset(IOSFabPlacement(edge: .leading, ratio: 0.4), pad: false, hasAccessory: false), 16)
        XCTAssertGreaterThan(IOSFabMetrics.contentInset(.default, pad: false, hasAccessory: true), bottom)
        XCTAssertGreaterThan(IOSFabMetrics.contentInset(.default, pad: true, hasAccessory: false), bottom)
    }
    func testBannerSideInset() {
        XCTAssertEqual(IOSFabMetrics.bannerSideInset(.default, pad: false), 68)
        XCTAssertEqual(IOSFabMetrics.bannerSideInset(IOSFabPlacement(edge: .trailing, ratio: 0.2), pad: false), 0)
    }
}
