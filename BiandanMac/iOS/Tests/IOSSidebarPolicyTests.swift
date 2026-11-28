import SwiftUI
import XCTest
@testable import BiandanMac

final class IOSSidebarPolicyTests: XCTestCase {
    func testInitialVisibility() {
        XCTAssertEqual(IOSSidebarPolicy.initialVisibility(.padPinned), .all)
        XCTAssertEqual(IOSSidebarPolicy.initialVisibility(.padCollapsed), .detailOnly)
        XCTAssertEqual(IOSSidebarPolicy.initialVisibility(.compact), .detailOnly)
    }

    func testOnlyCollapsedModeCollapsesAfterSelection() {
        XCTAssertTrue(IOSSidebarPolicy.collapsesAfterSelection(.padCollapsed))
        XCTAssertFalse(IOSSidebarPolicy.collapsesAfterSelection(.padPinned))
        XCTAssertFalse(IOSSidebarPolicy.collapsesAfterSelection(.compact))
    }

    func testModeChangeVisibility() {
        XCTAssertEqual(IOSSidebarPolicy.visibility(after: .padPinned, current: .detailOnly), .all)
        XCTAssertEqual(IOSSidebarPolicy.visibility(after: .padCollapsed, current: .all), .detailOnly)
        XCTAssertEqual(IOSSidebarPolicy.visibility(after: .padCollapsed, current: .detailOnly), .detailOnly)
        XCTAssertEqual(IOSSidebarPolicy.visibility(after: .compact, current: .all), .detailOnly)
    }
}
