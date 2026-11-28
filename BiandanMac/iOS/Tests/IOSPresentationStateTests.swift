import XCTest
@testable import BiandanMac

#if DEBUG
@MainActor
final class IOSPresentationStateTests: XCTestCase {
    private func item() -> OccurrenceItem {
        let model = AppModel()
        model.installDemoData()
        return model.items(for: .all)[0]
    }

    func testOpenAndCloseDetail() {
        var s = IOSPresentationState()
        XCTAssertFalse(s.isPresenting)
        let a = item()
        s.openDetail(a)
        XCTAssertEqual(s.detail?.id, a.id)
        XCTAssertFalse(s.opensRepeat)
        XCTAssertTrue(s.isPresenting)
        s.closeDetail()
        XCTAssertNil(s.detail)
        XCTAssertFalse(s.isPresenting)
    }

    func testOpenRepeatSetsFlagAndCloseClearsIt() {
        var s = IOSPresentationState()
        s.openRepeat(item())
        XCTAssertTrue(s.opensRepeat)
        s.closeDetail()
        XCTAssertFalse(s.opensRepeat)
    }

    func testOpenDetailAfterRepeatResetsFlag() {
        var s = IOSPresentationState()
        s.openRepeat(item())
        s.openDetail(item())
        XCTAssertFalse(s.opensRepeat)
    }

    func testSheetsAreMutuallyExclusive() {
        var s = IOSPresentationState()
        s.openSettings()
        XCTAssertTrue(s.showSettings)
        s.openAI()
        XCTAssertTrue(s.showAI)
        XCTAssertFalse(s.showSettings)
        s.openDetail(item())
        XCTAssertNotNil(s.detail)
        XCTAssertFalse(s.showAI)
        s.openSettings()
        XCTAssertNil(s.detail)
    }

    func testCloseAll() {
        var s = IOSPresentationState()
        s.openRepeat(item())
        s.closeAll()
        XCTAssertEqual(s, IOSPresentationState())
    }
}
#endif
