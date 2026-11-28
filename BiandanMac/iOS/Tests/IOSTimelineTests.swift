import XCTest
@testable import BiandanMac
#if DEBUG
@MainActor
final class IOSTimelineTests: XCTestCase {
    private let today = LocalDate(year: 2026, month: 5, day: 20)!
    private func prefs() -> IOSTimelinePrefs {
        let name = "ios-timeline-tests-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: name)!
        defaults.removePersistentDomain(forName: name)
        return IOSTimelinePrefs(defaults: defaults)
    }
    func testDefaultsOnAndIndependentPerPage() {
        let p = prefs()
        for page in IOSTimelinePrefs.Page.allCases { XCTAssertTrue(p.isShown(page)) }
        p.setShown(.calendar, false)
        XCTAssertTrue(p.isShown(.list))
        XCTAssertFalse(p.isShown(.calendar))
        XCTAssertTrue(p.isShown(.quadrant))
        p.setShown(.calendar, true)
        XCTAssertTrue(p.isShown(.calendar))
        XCTAssertEqual(IOSTimelinePrefs.Page.allCases.map(\.key),
                       ["biandan.ios.timeline.list", "biandan.ios.timeline.calendar", "biandan.ios.timeline.quadrant"])
    }
    func testExpandedDefaultAndPersistence() {
        XCTAssertFalse(IOSTimelinePrefs.defaultExpanded(compact: true))
        XCTAssertTrue(IOSTimelinePrefs.defaultExpanded(compact: false))
        let p = prefs()
        XCTAssertFalse(p.isExpanded(compact: true))
        XCTAssertTrue(p.isExpanded(compact: false))
        p.setExpanded(true)
        XCTAssertTrue(p.isExpanded(compact: true))
        p.setExpanded(false)
        XCTAssertFalse(p.isExpanded(compact: false))
    }
    func testSettingsHaveThreeTimelineRows() {
        let rows = IOSSettingsCatalog.groups.first { $0.title == "外观与显示" }!.rows.map(\.capability)
        for c in [IOSSettingsCapability.timelineList, .timelineCalendar, .timelineQuadrant] {
            XCTAssertEqual(rows.filter { $0 == c }.count, 1)
        }
    }
    func testAggregationPerRange() {
        let model = AppModel()
        model.installDemoData()
        let t = model.today
        model.summaryRange = .today
        let day = model.progressSummary(for: .all)
        let manual = TodayProgress.make(model.snapshot.items(OccurrenceQuery(status: .all)), start: t, end: t)
        XCTAssertEqual(day, manual)
        model.summaryRange = .month
        let month = model.progressSummary(for: .all)
        XCTAssertGreaterThanOrEqual(month.total, day.total)
        let items = model.timelineItems(for: .all)
        XCTAssertTrue(items.allSatisfy { !$0.task.undated && $0.status != .abandoned })
        XCTAssertEqual(items.count, month.total)
        XCTAssertTrue(model.timelineItems(for: .undated).isEmpty)
        // 昨天逾期未完成的任务按原定日期计入本月，不计入今天。
        model.summaryRange = .today
        XCTAssertFalse(model.timelineItems(for: .all).contains { $0.task.taskTitle == "回复客户邮件" })
        model.summaryRange = .next7
        XCTAssertLessThanOrEqual(model.progressSummary(for: .all).total, month.total + 7 * 100)
    }
    func testBubbleTextAndOverflow() {
        let snapshot = IOSDemo.snapshot(today: today)
        let items = snapshot.items(OccurrenceQuery(status: .all))
        let dentist = items.first { $0.task.taskTitle == "预约牙医" }!
        let row = IOSTimelineBubble.row(dentist, today: today)
        XCTAssertEqual(row.title, "预约牙医")
        XCTAssertTrue(row.detail.contains(dentist.status.title))
        XCTAssertFalse(row.overdue)
        let overdue = items.first { $0.task.taskTitle == "回复客户邮件" }!
        let o = IOSTimelineBubble.row(overdue, today: today)
        XCTAssertTrue(o.overdue)
        XCTAssertTrue(o.detail.hasSuffix("逾期"))
        // 同一天超过 maxLanes 个：范围视图里这一天被归在一组，条上用「+N」。
        let groups = TimelineLayout.range(items, start: today, end: today.adding(days: 6))
        let busy = groups.first { $0.items.count > TimelineLayout.maxLanes }
        XCTAssertNotNil(busy)
    }
}
#endif
