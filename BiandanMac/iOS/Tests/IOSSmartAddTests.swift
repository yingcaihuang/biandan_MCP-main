import XCTest
@testable import BiandanMac
final class IOSSmartAddTests: XCTestCase {
    private let today = LocalDate(year: 2026, month: 5, day: 4)!   // 周一
    private let lists: [(id: String, name: String)] = [(TodoList.defaultID, "未分类"), ("work", "工作")]
    func testRulesPathFindsTwoDatedEvents() async {
        let result = await IOSSmartAddEngine.run(
            input: .text("明天下午3点开会，周五10点体检"), today: today, weekStart: 1, lists: lists,
            ai: .disabled, decision: .disabled, allowNewCategory: false)
        XCTAssertEqual(result.candidates.count, 2)
        XCTAssertEqual(result.candidates.first?.date, today.adding(days: 1))
        XCTAssertEqual(result.candidates.first?.start, LocalTime(hour: 15, minute: 0))
        XCTAssertEqual(result.candidates.last?.date, LocalDate(year: 2026, month: 5, day: 8))
        XCTAssertEqual(result.candidates.last?.start, LocalTime(hour: 10, minute: 0))
    }
    func testInjectedExtractorFlowsThroughCategorizerAndUsage() async {
        var seenInput: CaptureInputSource?
        var seenLines: [String] = []
        let result = await IOSSmartAddEngine.run(
            input: .text("a\n\nb"), today: today, weekStart: 1, lists: lists,
            ai: .disabled, decision: .disabled, allowNewCategory: true,
            extract: { lines, _, _, _, _, _, input in
                seenInput = input
                seenLines = lines.map(\.text)
                var candidate = ScheduleCandidate(title: "项目周会")
                candidate.suggestedCategory = "工作"
                return ScheduleExtraction(candidates: [candidate], source: .ai, note: "ok")
            })
        XCTAssertEqual(seenInput, .clipboard)
        XCTAssertEqual(seenLines, ["a", "b"])
        XCTAssertEqual(result.sourceTitle, "AI 识别")
        XCTAssertEqual(result.note, "ok")
        XCTAssertEqual(result.candidates.first?.category, .existing("work"))
    }
    func testCommitPlanOnlyNewCategoriesCreateListsAndSkipsExcluded() {
        var a = ScheduleCandidate(title: "体检"); a.category = .new(name: "健康", colorIndex: 3)
        var b = ScheduleCandidate(title: "复查"); b.category = .new(name: "健康", colorIndex: 3)
        var c = ScheduleCandidate(title: "开会"); c.category = .existing("work")
        var d = ScheduleCandidate(title: "不要"); d.include = false; d.category = .new(name: "其他", colorIndex: 2)
        var e = ScheduleCandidate(title: "   "); e.category = .new(name: "空", colorIndex: 1)
        let plan = IOSSmartAddEngine.commitPlan([a, b, c, d, e])
        XCTAssertEqual(plan.newLists.map(\.name), ["健康"])
        XCTAssertEqual(plan.newLists.first?.colorIndex, 3)
        XCTAssertEqual(plan.tasks.map(\.candidate.title), ["体检", "复查", "开会"])
        XCTAssertEqual(plan.tasks.map(\.newListName), ["健康", "健康", nil])
    }
    func testReusableListIDMatchesByNameButNotDefault() {
        XCTAssertEqual(IOSSmartAddEngine.reusableListID(named: "工作", lists: lists), "work")
        XCTAssertNil(IOSSmartAddEngine.reusableListID(named: "未分类", lists: lists))
        XCTAssertNil(IOSSmartAddEngine.reusableListID(named: "健康", lists: lists))
    }
    func testAIJSONToCandidateToInput() throws {
        let json = """
        {"events":[{"title":"季度评审","startDate":"2026-05-06","startTime":"14:00","endDate":"","endTime":"15:30",
        "location":"3楼会议室","source":"周三下午2点评审","category":"工作","important":true,"urgent":false}]}
        """
        let found = try AIScheduleExtractor.candidates(fromContent: json, today: today)
        XCTAssertEqual(found.count, 1)
        let candidate = try XCTUnwrap(found.first)
        let input = try XCTUnwrap(candidate.input(listID: "work"))
        XCTAssertEqual(input.title, "季度评审")
        XCTAssertEqual(input.listID, "work")
        XCTAssertEqual(input.startDate, LocalDate(year: 2026, month: 5, day: 6))
        XCTAssertEqual(input.startTime, LocalTime(hour: 14, minute: 0))
        XCTAssertEqual(input.endTime, LocalTime(hour: 15, minute: 30))
        XCTAssertTrue(input.important)
        XCTAssertFalse(input.urgent)
    }
    func testSingleTodoFallbackUsesFirstLine() {
        let one = IOSSmartAddView.singleTodo(from: "  \n买牛奶\n再买面包")
        XCTAssertEqual(one?.title, "买牛奶")
        XCTAssertNil(IOSSmartAddView.singleTodo(from: " \n "))
    }
}
