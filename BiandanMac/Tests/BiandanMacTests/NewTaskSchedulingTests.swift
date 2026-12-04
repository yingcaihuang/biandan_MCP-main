import XCTest
@testable import BiandanMac

final class NewTaskSchedulingTests: XCTestCase {
    /// 2026-12-04 是周五。
    private let today = LocalDate(iso: "2026-12-04")!

    private func day(_ iso: String) -> LocalDate { LocalDate(iso: iso)! }
    private func clock(_ hour: Int, _ minute: Int = 0) -> LocalTime { LocalTime(hour: hour, minute: minute)! }

    private func found(_ title: String) -> NewTaskScheduling.TitleSchedule? {
        NewTaskScheduling.fromTitle(title, today: today, weekStart: 1)
    }

    // MARK: - 从标题识别

    func testDateAndTimeInMiddleOfTitle() {
        let schedule = found("大龙站明天上午10点测试")
        XCTAssertEqual(schedule?.date, day("2026-12-05"))
        XCTAssertEqual(schedule?.start, clock(10))
        XCTAssertEqual(schedule?.end, clock(10, 30), "没写结束时刻按 30 分钟")
    }

    func testTimeRangeInTitle() {
        let schedule = found("下周二下午3:00-4:30 项目周会")
        XCTAssertEqual(schedule?.date, day("2026-12-08"))
        XCTAssertEqual(schedule?.start, clock(15))
        XCTAssertEqual(schedule?.end, clock(16, 30))
    }

    func testTitleWithoutScheduleLeavesFieldsAlone() {
        XCTAssertNil(found("写周报"))
        XCTAssertNil(found("   "))
    }

    func testTimeOnlyTitle() {
        let schedule = found("下午3点开会")
        XCTAssertEqual(schedule?.start, clock(15))
    }

    func testEndTimeRules() {
        XCTAssertEqual(NewTaskScheduling.endTime(start: clock(10), end: clock(11), minutes: nil), clock(11))
        XCTAssertEqual(NewTaskScheduling.endTime(start: clock(10), end: nil, minutes: 90), clock(11, 30))
        XCTAssertEqual(NewTaskScheduling.endTime(start: clock(10), end: clock(9), minutes: nil), clock(10, 30),
                       "结束早于开始时按 30 分钟")
        XCTAssertEqual(NewTaskScheduling.endTime(start: clock(23, 50), end: nil, minutes: 60), clock(23, 59))
    }

    // MARK: - 开始日期粒子滑杆的档位

    func testNextMonday() {
        XCTAssertEqual(NewTaskScheduling.nextMonday(after: day("2026-12-04")), day("2026-12-07"), "周五")
        XCTAssertEqual(NewTaskScheduling.nextMonday(after: day("2026-12-06")), day("2026-12-07"), "周日")
        XCTAssertEqual(NewTaskScheduling.nextMonday(after: day("2026-12-07")), day("2026-12-14"), "周一取下周一")
    }

    func testDayStops() {
        let base = NewTaskScheduling.dayStops(today: today, extra: [])
        XCTAssertEqual(base.map(\.title), ["今天", "明天", "下周一"])
        XCTAssertEqual(base.map(\.day), [day("2026-12-04"), day("2026-12-05"), day("2026-12-07")])

        let extra = NewTaskScheduling.dayStops(today: today, extra: [day("2026-12-10"), day("2026-12-05")])
        XCTAssertEqual(extra.map(\.title), ["今天", "明天", "下周一", "12月10日"], "已有的日期不重复，按日期排")

        let sunday = NewTaskScheduling.dayStops(today: day("2026-12-06"), extra: [])
        XCTAssertEqual(sunday.map(\.title), ["今天", "明天"], "周日的明天就是下周一，只留一档")
    }

    // MARK: - 日程跟着提醒走

    func testReminderAfterEndMovesDates() {
        // 昨天那条：日程 12-03 全天，提醒改到 12-04 10:00 → 日程也移到 12-04。
        let moved = NewTaskScheduling.datesFollowingReminder(start: day("2026-12-03"), end: day("2026-12-03"),
                                                             reminder: day("2026-12-04"))
        XCTAssertEqual(moved?.start, day("2026-12-04"))
        XCTAssertEqual(moved?.end, day("2026-12-04"))

        let span = NewTaskScheduling.datesFollowingReminder(start: day("2026-12-03"), end: day("2026-12-05"),
                                                            reminder: day("2026-12-06"))
        XCTAssertEqual(span?.start, day("2026-12-06"))
        XCTAssertEqual(span?.end, day("2026-12-08"), "天数不变")
    }

    func testReminderInsideOrBeforeKeepsDates() {
        XCTAssertNil(NewTaskScheduling.datesFollowingReminder(start: day("2026-12-03"), end: day("2026-12-05"),
                                                              reminder: day("2026-12-04")), "在日程范围内")
        XCTAssertNil(NewTaskScheduling.datesFollowingReminder(start: day("2026-12-03"), end: day("2026-12-03"),
                                                              reminder: day("2026-12-02")), "提前提醒")
    }
}
