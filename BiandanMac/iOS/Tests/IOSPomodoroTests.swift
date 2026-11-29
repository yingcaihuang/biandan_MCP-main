import SwiftUI
import XCTest
@testable import BiandanMac

#if DEBUG
@MainActor
final class IOSPomodoroTests: XCTestCase {
    private let t0 = Date(timeIntervalSince1970: 1_000_000)

    private func session(minutes: Int = 25, linked: String? = nil) -> PomodoroSession {
        let link = linked.map { FocusLink(occurrenceID: $0, listID: 1, title: "任务") }
        return PomodoroSession(startedAt: t0, plannedMinutes: minutes, title: "写周报", link: link)
    }

    func testRunningFormatting() {
        let state = IOSPomodoroState(session: session(), now: t0.addingTimeInterval(1))
        XCTAssertEqual(state.phase, .running)
        XCTAssertEqual(state.clock, "24:59")
        XCTAssertEqual(state.minutesText, "25′")
        XCTAssertEqual(state.title, "写周报")
        XCTAssertEqual(state.accessibilityValue, "剩余 24:59")
        let late = IOSPomodoroState(session: session(), now: t0.addingTimeInterval(24 * 60 + 30))
        XCTAssertEqual(late.clock, "00:30")
        XCTAssertEqual(late.minutesText, "1′")
    }

    func testNoneState() {
        let state = IOSPomodoroState(session: nil, now: t0)
        XCTAssertEqual(state.phase, .none)
        XCTAssertFalse(state.isActive)
        XCTAssertEqual(state.clock, "00:00")
        XCTAssertNil(IOSPomodoroPanelActions.actions(for: state))
    }

    func testPausedStaysFrozen() {
        var s = session()
        s.pause(at: t0.addingTimeInterval(60))
        let state = IOSPomodoroState(session: s, now: t0.addingTimeInterval(600))
        XCTAssertEqual(state.phase, .paused)
        XCTAssertEqual(state.clock, "24:00")
        XCTAssertEqual(state.accessibilityValue, "已暂停，剩余 24:00")
    }

    func testLinkMatching() throws {
        let model = AppModel()
        let today = LocalDate(year: 2026, month: 11, day: 27)!
        model.today = today
        model.snapshot = IOSDemo.snapshot(today: today)
        let occurrence = try XCTUnwrap(model.snapshot.occurrencesByTask["d1"]?.first)
        let item = try XCTUnwrap(model.snapshot.item(occurrenceID: occurrence.id2))
        let other = try XCTUnwrap(model.snapshot.occurrencesByTask["d7"]?.first)
        let otherItem = try XCTUnwrap(model.snapshot.item(occurrenceID: other.id2))
        let linked = IOSPomodoroState(session: session(linked: item.id), now: t0)
        XCTAssertTrue(linked.isLinked(to: item))
        XCTAssertFalse(linked.isLinked(to: otherItem))
        XCTAssertFalse(IOSPomodoroState(session: session(), now: t0).isLinked(to: item))
        XCTAssertFalse(IOSPomodoroState(session: nil, now: t0).isLinked(to: item))
    }

    func testChipStyleThresholds() {
        let regular = DynamicTypeSize.large
        XCTAssertEqual(IOSPomodoroChipStyle.style(availableWidth: 230, dynamicTypeSize: regular), .full)
        XCTAssertEqual(IOSPomodoroChipStyle.style(availableWidth: 229, dynamicTypeSize: regular), .compact)
        XCTAssertEqual(IOSPomodoroChipStyle.style(availableWidth: 170, dynamicTypeSize: regular), .compact)
        XCTAssertEqual(IOSPomodoroChipStyle.style(availableWidth: 169, dynamicTypeSize: regular), .iconOnly)
        // xxxLarge 不降级，更大降一级
        XCTAssertEqual(IOSPomodoroChipStyle.style(availableWidth: 300, dynamicTypeSize: .xxxLarge), .full)
        XCTAssertEqual(IOSPomodoroChipStyle.style(availableWidth: 300, dynamicTypeSize: .accessibility1), .compact)
        XCTAssertEqual(IOSPomodoroChipStyle.style(availableWidth: 200, dynamicTypeSize: .accessibility1), .iconOnly)
        XCTAssertEqual(IOSPomodoroChipStyle.style(availableWidth: 100, dynamicTypeSize: .accessibility5), .iconOnly)
    }

    func testPanelActions() throws {
        let early = try XCTUnwrap(IOSPomodoroPanelActions.actions(for: IOSPomodoroState(session: session(), now: t0.addingTimeInterval(30))))
        XCTAssertEqual(early.toggle, .pause)
        XCTAssertEqual(early.toggleTitle, "暂停")
        XCTAssertFalse(early.canFinishEarly)
        XCTAssertTrue(early.finishNeedsConfirmation)
        XCTAssertTrue(early.canDiscard)
        var paused = session()
        paused.pause(at: t0.addingTimeInterval(120))
        let actions = try XCTUnwrap(IOSPomodoroPanelActions.actions(for: IOSPomodoroState(session: paused, now: t0.addingTimeInterval(200))))
        XCTAssertEqual(actions.toggle, .resume)
        XCTAssertEqual(actions.toggleTitle, "继续")
        XCTAssertTrue(actions.canFinishEarly)
    }

    func testAlertPlan() {
        let running = session()
        XCTAssertEqual(IOSPomodoroAlert.plan(session: running, now: t0.addingTimeInterval(60), authorized: true),
                       .schedule(after: 24 * 60 + 1))
        XCTAssertEqual(IOSPomodoroAlert.plan(session: running, now: t0, authorized: false), .none)
        XCTAssertEqual(IOSPomodoroAlert.plan(session: nil, now: t0, authorized: true), .cancel)
        var paused = session()
        paused.pause(at: t0.addingTimeInterval(60))
        XCTAssertEqual(IOSPomodoroAlert.plan(session: paused, now: t0.addingTimeInterval(90), authorized: true), .cancel)
        XCTAssertEqual(IOSPomodoroAlert.plan(session: running, now: t0.addingTimeInterval(25 * 60), authorized: true), .cancel)
    }

    private func record(_ id: String, good: Int, bad: Int = 0, minutes: Double) -> FocusRecord {
        FocusRecord(record: RawRecord(kind: .tomato, cloudID: id, version: 1, createdTime: nil, editedTime: nil, attributes: [
            "time": .string(id), "date": .string("2026-01-01"), "goodCount": jint(good),
            "badCount": jint(bad), "minutes": .double(minutes), "log": .string(""),
        ]))
    }

    func testTodayStatsEmpty() {
        let stats = IOSPomodoroTodayStats(records: [])
        XCTAssertEqual(stats.goodCount, 0)
        XCTAssertEqual(stats.minutes, 0)
        XCTAssertTrue(stats.isEmpty)
        XCTAssertEqual(stats.summary, "今日 0 颗 · 0 分钟")
    }

    func testTodayStatsMixedAndRounding() {
        let stats = IOSPomodoroTodayStats(records: [
            record("1", good: 2, minutes: 50), record("2", good: 1, bad: 1, minutes: 24.6), record("3", good: 0, bad: 1, minutes: 0.4),
        ])
        XCTAssertEqual(stats.goodCount, 3)
        XCTAssertEqual(stats.minutes, 75)
        XCTAssertFalse(stats.isEmpty)
        XCTAssertEqual(stats.summary, "今日 3 颗 · 75 分钟")
    }
}
#endif
