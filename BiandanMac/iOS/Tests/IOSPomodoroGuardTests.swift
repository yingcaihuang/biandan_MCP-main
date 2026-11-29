import XCTest
@testable import BiandanMac

#if DEBUG
@MainActor
final class IOSPomodoroGuardTests: XCTestCase {
    private let today = LocalDate(year: 2026, month: 11, day: 27)!
    private let now = Date(timeIntervalSince1970: 1_800_000_000)

    private func demoModel() -> AppModel {
        let model = AppModel()
        model.today = today
        model.snapshot = IOSDemo.snapshot(today: today)
        return model
    }
    private func item(_ model: AppModel, task id: String) throws -> OccurrenceItem {
        let occurrence = try XCTUnwrap(model.snapshot.occurrencesByTask[id]?.first)
        return try XCTUnwrap(model.snapshot.item(occurrenceID: occurrence.id2))
    }
    private func session(for item: OccurrenceItem?, minutes: Int = 25, startedAgo: TimeInterval = 0) -> PomodoroSession {
        let link = item.map { FocusLink(occurrenceID: $0.id, listID: 1, title: $0.task.taskTitle) }
        return PomodoroSession(startedAt: now.addingTimeInterval(-startedAgo), plannedMinutes: minutes,
                               title: item?.task.taskTitle ?? "专注", link: link)
    }

    func testNoSessionStarts() throws {
        let model = demoModel()
        let a = try item(model, task: "d1")
        XCTAssertEqual(IOSPomodoroStartGuard.decide(session: nil, target: a, now: now), .start)
        XCTAssertEqual(IOSPomodoroStartGuard.decide(session: nil, target: nil, now: now), .start)
    }
    func testRunningOtherItemIsBlocked() throws {
        let model = demoModel()
        let a = try item(model, task: "d1"), b = try item(model, task: "d2")
        let running = session(for: a, startedAgo: 60)
        XCTAssertEqual(IOSPomodoroStartGuard.decide(session: running, target: b, now: now),
                       .blockedByOther(currentTitle: a.task.taskTitle, remaining: 24 * 60, paused: false))
    }
    func testPausedOtherItemIsBlocked() throws {
        let model = demoModel()
        let a = try item(model, task: "d1"), b = try item(model, task: "d2")
        var paused = session(for: a, startedAgo: 120)
        paused.pause(at: now.addingTimeInterval(-60))
        XCTAssertEqual(IOSPomodoroStartGuard.decide(session: paused, target: b, now: now),
                       .blockedByOther(currentTitle: a.task.taskTitle, remaining: 24 * 60, paused: true))
    }
    func testSameItemShowsCurrent() throws {
        let model = demoModel()
        let a = try item(model, task: "d1")
        var current = session(for: a, startedAgo: 30)
        XCTAssertEqual(IOSPomodoroStartGuard.decide(session: current, target: a, now: now), .showCurrent)
        current.pause(at: now)
        XCTAssertEqual(IOSPomodoroStartGuard.decide(session: current, target: a, now: now), .showCurrent)
    }
    func testFreeFocusTargetIsBlockedWhenSessionExists() throws {
        let model = demoModel()
        let a = try item(model, task: "d1")
        XCTAssertEqual(IOSPomodoroStartGuard.decide(session: session(for: a), target: nil, now: now),
                       .blockedByOther(currentTitle: a.task.taskTitle, remaining: 25 * 60, paused: false))
        // 自由专注在进行时，关联事项的也不能开
        XCTAssertEqual(IOSPomodoroStartGuard.decide(session: session(for: nil), target: a, now: now),
                       .blockedByOther(currentTitle: "专注", remaining: 25 * 60, paused: false))
    }
    func testFinishedButNotClearedSessionStillBlocks() throws {
        let model = demoModel()
        let a = try item(model, task: "d1"), b = try item(model, task: "d2")
        let finished = session(for: a, minutes: 15, startedAgo: 16 * 60)
        XCTAssertEqual(IOSPomodoroStartGuard.decide(session: finished, target: b, now: now),
                       .blockedByOther(currentTitle: a.task.taskTitle, remaining: 0, paused: false))
        XCTAssertEqual(IOSPomodoroStartGuard.decide(session: finished, target: a, now: now), .showCurrent)
    }
    func testBlockedMessage() {
        XCTAssertEqual(IOSPomodoroStartGuard.blockedMessage(title: "写周报", remaining: 24 * 60 + 59),
                       "已有番茄钟进行中：写周报（剩余 24:59）。一次只能进行一个番茄钟，请先结束当前番茄钟。")
        XCTAssertEqual(IOSPomodoroStartGuard.blockedMessage(title: "写周报", remaining: 90, paused: true),
                       "已有番茄钟进行中：写周报（已暂停，剩余 01:30）。一次只能进行一个番茄钟，请先结束当前番茄钟。")
        XCTAssertEqual(IOSPomodoroStartGuard.blockedMessage(title: "", remaining: 60),
                       "已有番茄钟进行中：专注（剩余 01:00）。一次只能进行一个番茄钟，请先结束当前番茄钟。")
    }
    func testRunnerDoesNotReplaceExistingSession() async throws {
        let model = demoModel()
        let a = try item(model, task: "d1"), b = try item(model, task: "d2")
        let runner = DemoQuickActionRunner(model: model)
        await runner.perform(.pomodoro(minutes: 25), on: a)
        let started = try XCTUnwrap(model.pomodoro)
        XCTAssertEqual(started.link?.occurrenceID, a.id)
        await runner.perform(.pomodoro(minutes: 45), on: b)
        XCTAssertEqual(model.pomodoro, started)
        await runner.perform(.pomodoro(minutes: 45), on: a)
        XCTAssertEqual(model.pomodoro, started)
        model.cancelPomodoro()
    }
}
#endif
