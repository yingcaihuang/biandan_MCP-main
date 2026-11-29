import SwiftUI
import XCTest
@testable import BiandanMac

final class IOSDateFormatTests: XCTestCase {
    private let today = LocalDate(year: 2026, month: 11, day: 24)!

    func testTitleSameAndCrossYear() {
        XCTAssertEqual(IOSDateFormat.day(today, today: today), "11月24日 " + LocalDate.weekdayNames[today.weekday])
        let next = LocalDate(year: 2027, month: 1, day: 3)!
        XCTAssertEqual(IOSDateFormat.day(next, today: today), "2027年1月3日 " + LocalDate.weekdayNames[next.weekday])
        XCTAssertEqual(IOSDateFormat.day(next, today: today), DateText.title(next, today: today))
        XCTAssertTrue(IOSDateFormat.day(today, today: today).hasSuffix("周二"))
        XCTAssertTrue(IOSDateFormat.day(next, today: today).hasSuffix("周日"))
    }

    func testRelativeLabels() {
        let expected: [(Int, String)] = [(-1, "昨天"), (-5, "5天前"), (0, "今天"), (1, "明天"), (2, "后天"), (3, "3天后")]
        for (offset, text) in expected {
            let day = today.adding(days: offset)
            XCTAssertEqual(IOSDateFormat.relative(day, today: today), text)
            XCTAssertEqual(IOSDateFormat.relative(day, today: today), DateText.relative(day, today: today))
        }
    }

    func testShortDayMenuTitleAndTime() {
        XCTAssertEqual(IOSDateFormat.shortDay(today.adding(days: 6), today: today), "11月30日")
        XCTAssertEqual(IOSDateFormat.shortDay(LocalDate(year: 2027, month: 1, day: 3)!, today: today), "2027年1月3日")
        XCTAssertEqual(IOSDateFormat.menuTitle(nil, today: today), "无日期")
        XCTAssertEqual(IOSDateFormat.menuTitle(today.adding(days: 2), today: today), "后天")
        XCTAssertEqual(IOSDateFormat.menuTitle(today.adding(days: 9), today: today), "12月3日")
        XCTAssertEqual(IOSDateFormat.time(LocalTime(hour: 9, minute: 5)!), "09:05")
        XCTAssertEqual(IOSDateFormat.dateTime(today, LocalTime(hour: 21, minute: 30)!, today: today), "11月24日 周二 21:30")
        XCTAssertEqual(IOSDateFormat.monthTitle(today), "2026年11月")
        XCTAssertEqual(IOSDateFormat.fullHeader(today), "2026年11月24日 周二")
    }

    func testCalendarFollowsWeekStart() {
        XCTAssertEqual(IOSDateFormat.calendar(weekStart: 0).firstWeekday, 1)
        XCTAssertEqual(IOSDateFormat.calendar(weekStart: 1).firstWeekday, 2)
        XCTAssertEqual(IOSDateFormat.calendar(weekStart: 1).identifier, .gregorian)
        XCTAssertEqual(IOSDateFormat.calendar(weekStart: 0).locale?.identifier, "zh_CN")
        XCTAssertEqual(IOSDateFormat.locale.identifier, "zh_CN")
    }

    func testFormTimeRoundTrip() {
        for (h, m) in [(0, 0), (9, 5), (13, 45), (23, 59)] {
            let time = LocalTime(hour: h, minute: m)!
            XCTAssertEqual(IOSFormTime.time(IOSFormTime.date(time)), time)
        }
        var day = today
        let binding = IOSFormTime.dateBinding(Binding(get: { day }, set: { day = $0 }))
        binding.wrappedValue = today.adding(days: 3).date()
        XCTAssertEqual(day, today.adding(days: 3))
    }

    func testTimestampIsChineseOnly() {
        let cal = IOSDateFormat.calendar(weekStart: 0)
        let now = cal.date(from: DateComponents(year: 2026, month: 11, day: 24, hour: 12))!
        let same = cal.date(from: DateComponents(year: 2026, month: 3, day: 5, hour: 9, minute: 30))!
        let other = cal.date(from: DateComponents(year: 2025, month: 12, day: 31, hour: 23, minute: 8))!
        XCTAssertEqual(IOSDateFormat.timestamp(same, now: now), "3月5日 09:30")
        XCTAssertEqual(IOSDateFormat.timestamp(other, now: now), "2025年12月31日 23:08")
        XCTAssertEqual(IOSDateFormat.clock(same), "09:30")
    }

    func testNoLatinLettersInDateStrings() {
        let next = LocalDate(year: 2027, month: 1, day: 3)!
        let time = LocalTime(hour: 8, minute: 0)!
        let texts = [IOSDateFormat.day(today, today: today), IOSDateFormat.day(next, today: today),
                     IOSDateFormat.dateTime(next, time, today: today),
                     IOSDateFormat.timestamp(Date()), IOSReminderOffset.absolute(next, time).title]
        for text in texts {
            XCTAssertNil(text.range(of: "[A-Za-z]", options: .regularExpression), text)
        }
    }

    func testReminderAbsoluteTitle() {
        let time = LocalTime(hour: 9, minute: 0)!
        XCTAssertTrue(IOSReminderOffset.absolute(LocalDate.today(), time).title.hasSuffix("09:00"))
    }
}
