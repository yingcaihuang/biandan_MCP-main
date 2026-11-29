import XCTest
@testable import BiandanMac
#if DEBUG
@MainActor
final class IOSLinkPickerTests: XCTestCase {
    private let today = LocalDate(year: 2026, month: 11, day: 27)!
    private func demoModel() -> AppModel {
        let model = AppModel()
        model.today = today
        model.snapshot = IOSDemo.snapshot(today: today)
        return model
    }
    private func ids(_ items: [OccurrenceItem]) -> [String] { items.map(\.id) }

    func testTodayScopeIsPendingOnly() {
        let model = demoModel()
        let items = IOSLinkCandidates.items(scope: .today, search: "", model: model)
        XCTAssertFalse(items.isEmpty)
        XCTAssertTrue(items.allSatisfy { $0.status == .pending })
        XCTAssertEqual(Set(ids(items)), Set(model.items(for: .today).filter { $0.status == .pending }.map(\.id)))
    }

    func testWiderScopesIncludeOtherDays() {
        let model = demoModel()
        let today = Set(ids(IOSLinkCandidates.items(scope: .today, search: "", model: model)))
        let week = Set(ids(IOSLinkCandidates.items(scope: .next7, search: "", model: model)))
        let all = Set(ids(IOSLinkCandidates.items(scope: .all, search: "", model: model)))
        XCTAssertTrue(today.isSubset(of: week) || week.count >= today.count)
        XCTAssertTrue(week.isSubset(of: all))
        XCTAssertGreaterThan(all.count, today.count, "全部待办要比今天多，否则选择器仍只能选今天")
    }

    func testDayScopeFollowsCalendarDay() throws {
        let model = demoModel()
        let day = today.adding(days: 3)
        let items = IOSLinkCandidates.items(scope: .day(day), search: "", model: model)
        XCTAssertFalse(items.isEmpty)
        XCTAssertTrue(items.allSatisfy { IOSCalendarPage.covers($0, day) })
        XCTAssertTrue(items.contains { $0.occurrence.startDate != today }, "应能选到非今天的事项")
    }

    func testViewScopeUsesSidebarFilter() {
        let model = demoModel()
        let items = IOSLinkCandidates.items(scope: .view(.important), search: "", model: model)
        XCTAssertEqual(Set(ids(items)), Set(model.items(for: .important).filter { $0.status == .pending }.map(\.id)))
    }

    func testSearchMatchesTitleCaseInsensitiveAndNarrows() throws {
        let model = demoModel()
        let all = IOSLinkCandidates.items(scope: .all, search: "", model: model)
        let first = try XCTUnwrap(all.first)
        let word = String(first.task.taskTitle.prefix(2)).uppercased()
        let hit = IOSLinkCandidates.items(scope: .all, search: "  \(word) ", model: model)
        XCTAssertTrue(hit.contains { $0.id == first.id })
        XCTAssertLessThanOrEqual(hit.count, all.count)
        XCTAssertTrue(IOSLinkCandidates.items(scope: .all, search: "zz不存在zz", model: model).isEmpty)
    }

    func testSearchMatchesListName() throws {
        let model = demoModel()
        let all = IOSLinkCandidates.items(scope: .all, search: "", model: model)
        let first = try XCTUnwrap(all.first)
        let listName = try XCTUnwrap(model.snapshot.list(first.task.id3)?.displayName)
        let hit = IOSLinkCandidates.items(scope: .all, search: listName, model: model)
        XCTAssertTrue(hit.contains { $0.id == first.id })
    }

    func testSortedByDateWithUndatedLast() {
        let model = demoModel()
        let items = IOSLinkCandidates.items(scope: .all, search: "", model: model)
        let dates = items.map(\.occurrence.startDate)
        var seenUndated = false
        var previous: LocalDate?
        for date in dates {
            if let date {
                XCTAssertFalse(seenUndated, "有日期的不能排在无日期之后")
                if let previous { XCTAssertLessThanOrEqual(previous, date) }
                previous = date
            } else { seenUndated = true }
        }
    }

    func testGroupingKeepsOrderAndSplitsByDay() {
        let model = demoModel()
        let items = IOSLinkCandidates.items(scope: .all, search: "", model: model)
        let groups = IOSLinkCandidates.grouped(items)
        XCTAssertEqual(groups.flatMap(\.items).map(\.id), ids(items))
        let days = groups.map(\.day)
        XCTAssertEqual(days.count, Set(days.map { $0?.description ?? "nil" }).count)
    }

    func testDefaultScopeFollowsLastFilter() {
        XCTAssertEqual(IOSLinkCandidates.defaultScope(lastFilter: nil), .today)
        XCTAssertEqual(IOSLinkCandidates.defaultScope(lastFilter: .today), .today)
        XCTAssertEqual(IOSLinkCandidates.defaultScope(lastFilter: .all), .today)
        XCTAssertEqual(IOSLinkCandidates.defaultScope(lastFilter: .next7), .next7)
        XCTAssertEqual(IOSLinkCandidates.defaultScope(lastFilter: .important), .view(.important))
        XCTAssertEqual(IOSLinkCandidates.defaultScope(lastFilter: .list("3")), .view(.list("3")))
    }

    func testScopeChips() {
        let other = today.adding(days: 5)
        XCTAssertEqual(IOSLinkCandidates.scopes(lastFilter: nil, calendarDay: today, today: today),
                       [.today, .next7, .all])
        XCTAssertEqual(IOSLinkCandidates.scopes(lastFilter: .important, calendarDay: other, today: today),
                       [.today, .next7, .view(.important), .day(other), .all])
        XCTAssertEqual(IOSLinkCandidates.scopes(lastFilter: .next7, calendarDay: today, today: today),
                       [.today, .next7, .all])
    }

    func testScopeTitles() {
        let model = demoModel()
        XCTAssertEqual(IOSLinkScope.view(.important).title(model: model), "当前视图（重要待办）")
        XCTAssertEqual(IOSLinkScope.day(today.adding(days: 1)).title(model: model),
                       "日历所选（\(IOSDateFormat.day(today.adding(days: 1), today: today))）")
        XCTAssertEqual(IOSLinkScope.all.title(model: model), "全部待办")
    }
}

@MainActor
final class IOSViewContextTests: XCTestCase {
    private let today = LocalDate(year: 2026, month: 11, day: 27)!

    func testCalendarDayIsKept() {
        let context = IOSViewContext(calendarDay: today)
        context.calendarDay = today.adding(days: 9)
        context.noteSelection(.focus)
        context.noteSelection(.calendar)
        XCTAssertEqual(context.calendarDay, today.adding(days: 9))
    }

    func testOnlyListFiltersAreRemembered() {
        let context = IOSViewContext(calendarDay: today)
        context.noteSelection(.next7)
        XCTAssertEqual(context.lastFilter, .next7)
        context.noteSelection(.focus)
        context.noteSelection(.calendar)
        context.noteSelection(nil)
        context.noteSelection(.stats)
        XCTAssertEqual(context.lastFilter, .next7)
        context.noteSelection(.list("5"))
        XCTAssertEqual(context.lastFilter, .list("5"))
    }

    func testNewTaskDefaultDateFollowsCalendarOnlyOnCalendar() {
        let day = today.adding(days: 4)
        var base = NewTaskPreset()
        base.date = today
        XCTAssertEqual(IOSNewTaskDefaults.preset(base: base, calendarVisible: true, calendarDay: day).date, day)
        XCTAssertEqual(IOSNewTaskDefaults.preset(base: base, calendarVisible: false, calendarDay: day).date, today)
    }

    func testNewTaskDefaultKeepsListAndFlags() {
        var base = NewTaskPreset()
        base.listID = "7"
        base.important = true
        let preset = IOSNewTaskDefaults.preset(base: base, calendarVisible: true, calendarDay: today)
        XCTAssertEqual(preset.listID, "7")
        XCTAssertTrue(preset.important)
    }

    func testSmartAddSingleTodoUsesCalendarDay() throws {
        let day = today.adding(days: 2)
        let undated = try XCTUnwrap(IOSSmartAddView.singleTodo(from: "买牛奶"))
        XCTAssertNil(undated.date)
        let dated = try XCTUnwrap(IOSSmartAddView.singleTodo(from: "买牛奶", defaultDay: day, today: today))
        XCTAssertEqual(dated.date, day)
    }
}
#endif
