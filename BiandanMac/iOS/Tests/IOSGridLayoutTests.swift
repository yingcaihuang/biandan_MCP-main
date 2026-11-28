import CoreGraphics
import XCTest
@testable import BiandanMac

final class IOSGridLayoutTests: XCTestCase {
    func testColumnCounts() {
        XCTAssertEqual(IOSGridLayout.columnCount(width: 340), 1)
        XCTAssertEqual(IOSGridLayout.columnCount(width: 400), 1)
        XCTAssertEqual(IOSGridLayout.columnCount(width: 700), 1)
        XCTAssertEqual(IOSGridLayout.columnCount(width: 834), 2)
        XCTAssertEqual(IOSGridLayout.columnCount(width: 1000), 2)
        XCTAssertEqual(IOSGridLayout.columnCount(width: 1376), 3)
    }

    func testAlwaysAtLeastOneColumn() {
        XCTAssertEqual(IOSGridLayout.columnCount(width: 0), 1)
        XCTAssertEqual(IOSGridLayout.columnCount(width: -10), 1)
    }

    func testCardWidthRespectsMinAndMax() {
        for w: CGFloat in [834, 1000, 1032, 1100, 1376] {
            let cw = IOSGridLayout.cardWidth(width: w)
            XCTAssertGreaterThanOrEqual(cw, IOSGridLayout.minCardWidth, "width \(w)")
            XCTAssertLessThanOrEqual(cw, IOSGridLayout.maxCardWidth, "width \(w)")
        }
    }

    func testColumnsFitInsideMargins() {
        for w: CGFloat in [500, 834, 1032, 1210, 1376] {
            let n = CGFloat(IOSGridLayout.columnCount(width: w))
            let total = n * IOSGridLayout.cardWidth(width: w) + (n - 1) * IOSGridLayout.spacing + IOSGridLayout.margin * 2
            XCTAssertLessThanOrEqual(total, w + 0.5, "width \(w)")
        }
    }
}
