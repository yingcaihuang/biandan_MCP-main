import XCTest
@testable import BiandanMac

#if DEBUG
final class IOSHelpersTests: XCTestCase {
    private func date(_ y: Int, _ m: Int, _ d: Int) -> LocalDate { LocalDate(year: y, month: m, day: d)! }

    func testSolarTerms() {
        XCTAssertEqual(SolarTerm.name(on: date(2026, 11, 22)), "小雪")
        XCTAssertEqual(SolarTerm.name(on: date(2026, 12, 22)), "冬至")
        XCTAssertEqual(SolarTerm.name(on: date(2026, 11, 7)), "立冬")
        XCTAssertEqual(SolarTerm.name(on: date(2026, 2, 4)), "立春")
        XCTAssertEqual(SolarTerm.name(on: date(2026, 2, 18)), "雨水")
        XCTAssertEqual(SolarTerm.name(on: date(2026, 3, 20)), "春分")
        XCTAssertEqual(SolarTerm.name(on: date(2026, 9, 23)), "秋分")
        XCTAssertEqual(SolarTerm.name(on: date(2025, 2, 3)), "立春")
        XCTAssertEqual(SolarTerm.name(on: date(2024, 12, 21)), "冬至")
        XCTAssertEqual(SolarTerm.name(on: date(2027, 12, 22)), "冬至")
        XCTAssertNil(SolarTerm.name(on: date(2026, 11, 23)))
        XCTAssertNil(SolarTerm.name(on: date(1999, 11, 22)))
        for year in 2024...2027 {
            let count = (1...12).reduce(0) { $0 + SolarTerm.days(year: year, month: $1).count }
            XCTAssertEqual(count, 24)
        }
    }

    private func item(start: LocalDate, end: LocalDate, from: String = "00:00:00", to: String = "23:59:00",
                      undated: Bool = false, loop: Int = 0, done: Bool = false) -> OccurrenceItem {
        let taskRecord = RawRecord(kind: .task, cloudID: "t", version: 1, createdTime: nil, editedTime: nil, attributes: [
            "id1": .string("t"), "taskTitle": .string("x"), "startTime": .string(start.iso), "endTime": .string(end.iso),
            "isLoop": jint(loop), "loopSet": jint(loop), "loopBaseNumber": jint(1), "loopUnit": jint(0),
            "haveNoTime": jint(undated ? 1 : 0),
        ])
        let occRecord = RawRecord(kind: .showTask, cloudID: "o", version: 1, createdTime: nil, editedTime: nil, attributes: [
            "id1": .string("t"), "id2": .string("o"), "startTime": .string(start.iso), "endTime": .string(end.iso),
            "validStartTime": .string(from), "validEndTime": .string(to), "isFinish": jint(done ? 1 : 0),
        ])
        return OccurrenceItem(occurrence: Occurrence(record: occRecord), task: TaskDef(record: taskRecord))
    }

    func testDateLine() {
        let today = date(2026, 11, 27)
        XCTAssertEqual(IOSDateText.dateLine(item(start: date(2026, 11, 30), end: date(2026, 11, 30)), today: today), "11月30日全天")
        XCTAssertEqual(IOSDateText.dateLine(item(start: today, end: today, loop: 1), today: today), "今天全天（每天）")
        XCTAssertEqual(IOSDateText.dateLine(item(start: date(2026, 11, 24), end: date(2026, 11, 27)), today: today), "11月24日 > 今天全天")
        XCTAssertEqual(IOSDateText.dateLine(item(start: date(2026, 11, 24), end: date(2026, 11, 28)), today: today), "11月24日 > 11月28日全天")
        XCTAssertEqual(IOSDateText.dateLine(item(start: date(2026, 11, 30), end: date(2026, 11, 30), from: "15:00:00", to: "15:30:00"), today: today),
                       "11月30日 15:00-15:30")
        XCTAssertEqual(IOSDateText.dateLine(item(start: date(2027, 1, 2), end: date(2027, 1, 2)), today: today), "2027年1月2日全天")
        XCTAssertEqual(IOSDateText.dateLine(item(start: today, end: today, undated: true), today: today), "无日期")
    }

    func testRemaining() {
        let today = date(2026, 11, 27)
        XCTAssertEqual(IOSDateText.remaining(item(start: date(2026, 11, 30), end: date(2026, 11, 30)), today: today), "还有3天")
        XCTAssertEqual(IOSDateText.remaining(item(start: today, end: today), today: today), "今天")
        XCTAssertEqual(IOSDateText.remaining(item(start: date(2026, 11, 25), end: date(2026, 11, 26)), today: today), "已逾期1天")
        XCTAssertEqual(IOSDateText.remaining(item(start: date(2026, 11, 25), end: date(2026, 12, 1)), today: today), "还有4天")
        XCTAssertNil(IOSDateText.remaining(item(start: date(2026, 11, 30), end: date(2026, 11, 30), done: true), today: today))
        XCTAssertNil(IOSDateText.remaining(item(start: today, end: today, undated: true), today: today))
    }

    func testDemoSnapshot() {
        let today = date(2026, 11, 27)
        let snapshot = IOSDemo.snapshot(today: today)
        XCTAssertGreaterThanOrEqual(snapshot.lists.count, 6)
        XCTAssertGreaterThanOrEqual(snapshot.tasks.count, 12)
        XCTAssertEqual(snapshot.occurrences.count, snapshot.tasks.count)
        XCTAssertFalse(snapshot.focus.isEmpty)
        XCTAssertTrue(snapshot.warnings.isEmpty, "\(snapshot.warnings)")
        XCTAssertTrue(snapshot.tasks.values.contains { $0.isHabit })
        XCTAssertTrue(snapshot.occurrences.contains { $0.status == .completed })
    }
}
#endif
