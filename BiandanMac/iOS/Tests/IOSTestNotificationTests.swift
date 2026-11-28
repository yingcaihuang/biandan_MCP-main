import XCTest
@testable import BiandanMac
final class IOSTestNotificationTests: XCTestCase {
    func testStepForEveryStatus() {
        XCTAssertEqual(IOSTestNotification.step(for: .notDetermined), .requestThenSend)
        XCTAssertEqual(IOSTestNotification.step(for: .authorized), .send)
        XCTAssertEqual(IOSTestNotification.step(for: .denied), .openSettings("通知权限已关闭，请在系统设置中允许便单发送通知。"))
        XCTAssertEqual(IOSTestNotification.step(for: .silenced), .openSettings("已授权但提醒样式为「无」，请在系统设置中改为横幅。"))
        XCTAssertEqual(IOSTestNotification.step(for: .unavailable), .unavailable("当前环境不支持系统通知。"))
    }
    func testCatalogHasTestNotificationOnceAfterReminders() {
        let rows = IOSSettingsCatalog.groups.first { $0.title == "外观与显示" }!.rows.map(\.capability)
        XCTAssertEqual(rows.filter { $0 == .testNotification }.count, 1)
        XCTAssertEqual(rows.firstIndex(of: .testNotification), rows.firstIndex(of: .reminders)! + 1)
    }
}
