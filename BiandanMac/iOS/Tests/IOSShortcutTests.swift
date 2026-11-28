import XCTest
@testable import BiandanMac

final class IOSShortcutTests: XCTestCase {
    func testNoDuplicateBindings() {
        let keys = IOSShortcut.all.map { "\($0.key)\($0.command)\($0.shift)" }
        XCTAssertEqual(Set(keys).count, keys.count)
    }

    func testCommandOneToFiveMapToPages() {
        let expected: [SidebarItem] = [.all, .calendar, .quadrant, .habits, .focus]
        for (i, item) in expected.enumerated() {
            XCTAssertEqual(IOSShortcut.action(key: Character("\(i + 1)"), command: true, shift: false), .goto(item))
        }
        XCTAssertNil(IOSShortcut.action(key: "6", command: true, shift: false))
    }

    func testNewTaskAndSmartAddDifferByShift() {
        XCTAssertEqual(IOSShortcut.action(key: "n", command: true, shift: false), .newTask)
        XCTAssertEqual(IOSShortcut.action(key: "n", command: true, shift: true), .smartAdd)
    }

    func testOtherActions() {
        XCTAssertEqual(IOSShortcut.action(key: "f", command: true, shift: false), .search)
        XCTAssertEqual(IOSShortcut.action(key: ",", command: true, shift: false), .settings)
        XCTAssertEqual(IOSShortcut.action(key: "r", command: true, shift: false), .sync)
        XCTAssertNil(IOSShortcut.action(key: "n", command: false, shift: false))
    }

    func testEveryShortcutHasTitle() {
        XCTAssertTrue(IOSShortcut.all.allSatisfy { !$0.title.isEmpty })
    }
}
