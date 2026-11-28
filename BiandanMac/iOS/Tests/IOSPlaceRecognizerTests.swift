import XCTest
@testable import BiandanMac

final class IOSPlaceRecognizerTests: XCTestCase {
    func testGoToPlaceWithActivity() {
        XCTAssertEqual(IOSPlaceRecognizer.place(in: "去芙蓉湖爬山"), "芙蓉湖")
        XCTAssertEqual(IOSPlaceRecognizer.place(in: "到西湖散步"), "西湖")
        XCTAssertEqual(IOSPlaceRecognizer.place(in: "前往上海虹桥站接人"), "上海虹桥站")
    }
    func testAtPlaceRules() {
        XCTAssertEqual(IOSPlaceRecognizer.place(in: "在3楼开会"), "3楼")
    }
    func testNoPlace() {
        XCTAssertNil(IOSPlaceRecognizer.place(in: "写周报"))
        XCTAssertNil(IOSPlaceRecognizer.place(in: "现在开会"))
        XCTAssertNil(IOSPlaceRecognizer.place(in: ""))
    }
}
