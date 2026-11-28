import SwiftUI
import XCTest
@testable import BiandanMac

final class IOSLayoutModeTests: XCTestCase {
    private func mode(_ w: CGFloat, _ c: UserInterfaceSizeClass? = .regular) -> IOSLayoutMode {
        IOSLayoutMode.resolve(sizeClass: c, width: w)
    }

    func testCompactSizeClassIsAlwaysCompact() {
        for w: CGFloat in [320, 393, 700, 1032, 1376] { XCTAssertEqual(mode(w, .compact), .compact) }
    }

    func testThresholds() {
        XCTAssertEqual(mode(639), .compact)
        XCTAssertEqual(mode(640), .padCollapsed)
        XCTAssertEqual(mode(1099), .padCollapsed)
        XCTAssertEqual(mode(1100), .padPinned)
    }

    func testRealIPadWidths() {
        XCTAssertEqual(mode(834), .padCollapsed)   // 11" 竖屏
        XCTAssertEqual(mode(1032), .padCollapsed)  // 13" 竖屏
        XCTAssertEqual(mode(1210), .padPinned)     // 11" 横屏
        XCTAssertEqual(mode(1376), .padPinned)     // 13" 横屏
    }

    func testSplitViewWidths() {
        XCTAssertEqual(mode(507), .compact)        // 1/3
        XCTAssertEqual(mode(678), .padCollapsed)   // 1/2（11" 横屏）
        XCTAssertEqual(mode(500), .compact)
    }

    func testNilSizeClassFallsBackToWidth() {
        XCTAssertEqual(mode(800, nil), .padCollapsed)
        XCTAssertEqual(mode(400, nil), .compact)
    }

    func testIsPad() {
        XCTAssertFalse(IOSLayoutMode.compact.isPad)
        XCTAssertTrue(IOSLayoutMode.padCollapsed.isPad)
        XCTAssertTrue(IOSLayoutMode.padPinned.isPad)
    }
}
