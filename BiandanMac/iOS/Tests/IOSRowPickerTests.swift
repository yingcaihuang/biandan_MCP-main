import XCTest
@testable import BiandanMac

#if DEBUG
@MainActor
final class IOSRowPickerTests: XCTestCase {
    private let today = LocalDate(year: 2026, month: 11, day: 27)! // 周五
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

    func testDateSubtitle() {
        XCTAssertEqual(IOSQuickActionRules.dateSubtitle(today), "11月27日 周五")
        XCTAssertEqual(IOSQuickActionRules.dateSubtitle(today.adding(days: 3)), "11月30日 周一")
    }

    func testRescheduleOptionsKeepCurrentAndMarkIt() throws {
        let model = demoModel()
        let a = try item(model, task: "d1")
        let options = IOSQuickActionRules.rescheduleOptions(a, today: today)
        XCTAssertEqual(options.map(\.title), ["今天", "明天", "下周一"])
        XCTAssertEqual(options.map(\.subtitle), ["11月27日 周五", "11月28日 周六", "11月30日 周一"])
        XCTAssertEqual(options.filter(\.isCurrent).count, a.occurrence.startDate.map { d in [today, today.adding(days: 1), today.adding(days: 3)].contains(d) ? 1 : 0 })
        // 选当前日期不动作，选其他日期改期。
        for option in options {
            XCTAssertEqual(IOSQuickActionRules.rescheduleChoice(a, option), option.isCurrent ? nil : .reschedule(option.date))
        }
    }

    func testRescheduleOptionsDropDuplicateDates() throws {
        let model = demoModel()
        let sunday = LocalDate(year: 2026, month: 11, day: 29)! // 明天就是周一，与下周一同日
        let options = IOSQuickActionRules.rescheduleOptions(try item(model, task: "d1"), today: sunday)
        XCTAssertEqual(Set(options.map(\.date)).count, options.count)
    }

    func testUndatedHasNoCurrentOption() throws {
        let model = demoModel()
        let undated = try XCTUnwrap(model.snapshot.tasks.values.first { $0.undated })
        let occurrence = try XCTUnwrap(model.snapshot.occurrencesByTask[undated.id1]?.first)
        let it = try XCTUnwrap(model.snapshot.item(occurrenceID: occurrence.id2))
        XCTAssertTrue(IOSQuickActionRules.rescheduleOptions(it, today: today).allSatisfy { !$0.isCurrent })
    }

    func testDefaultMinutes() {
        XCTAssertEqual(IOSQuickActionRules.defaultPomodoroMinutes(preferred: 45), 45)
        XCTAssertEqual(IOSQuickActionRules.defaultPomodoroMinutes(preferred: 33), 25)
    }

    func testPomodoroPickerStates() throws {
        let model = demoModel()
        let a = try item(model, task: "d1")
        let b = try item(model, task: "d2")
        XCTAssertEqual(IOSQuickActionRules.pomodoroPickerState(session: nil, target: a, now: now, preferredMinutes: 45),
                       .ready(defaultMinutes: 45))
        let session = PomodoroSession(startedAt: now.addingTimeInterval(-60), plannedMinutes: 25, title: a.task.taskTitle,
                                      link: FocusLink(occurrenceID: a.id, listID: 1, title: a.task.taskTitle))
        XCTAssertEqual(IOSQuickActionRules.pomodoroPickerState(session: session, target: a, now: now, preferredMinutes: 25),
                       .runningHere(remaining: 24 * 60, paused: false))
        XCTAssertEqual(IOSQuickActionRules.pomodoroPickerState(session: session, target: b, now: now, preferredMinutes: 25),
                       .blocked(title: a.task.taskTitle, remaining: 24 * 60, paused: false))
        var paused = session
        paused.pause(at: now)
        XCTAssertEqual(IOSQuickActionRules.pomodoroPickerState(session: paused, target: b, now: now, preferredMinutes: 25),
                       .blocked(title: a.task.taskTitle, remaining: 24 * 60, paused: true))
    }
}
#endif
