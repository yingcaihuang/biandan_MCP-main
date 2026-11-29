import SwiftUI
import XCTest
@testable import BiandanMac
#if DEBUG
@MainActor
final class IOSQuickActionTests: XCTestCase {
    private let today = LocalDate(year: 2026, month: 11, day: 27)!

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

    // MARK: 规则

    func testStatusActions() throws {
        let model = demoModel()
        let pending = try item(model, task: "d1")
        XCTAssertEqual(pending.status, .pending)
        XCTAssertEqual(IOSQuickActionRules.availableStatusActions(pending), [.complete, .abandon])
        let done = try item(model, task: "d11")
        XCTAssertEqual(done.status, .completed)
        XCTAssertEqual(IOSQuickActionRules.availableStatusActions(done), [.reopen])
        model.snapshot.editOccurrence(pending.id) { $0.completedCount = -1 }
        let abandoned = try item(model, task: "d1")
        XCTAssertEqual(abandoned.status, .abandoned)
        XCTAssertEqual(IOSQuickActionRules.availableStatusActions(abandoned), [.restore])
        XCTAssertTrue(IOSQuickActionRules.canPomodoro(pending))
        XCTAssertFalse(IOSQuickActionRules.canPomodoro(done))
        XCTAssertFalse(IOSQuickActionRules.canPomodoro(abandoned))
    }

    func testRescheduleChoicesExcludeCurrentStart() throws {
        let model = demoModel()
        let tomorrow = today.adding(days: 1)
        let monday = IOSDateMenu.nextMonday(after: today)
        // d1 从今天开始
        let starting = try item(model, task: "d1")
        let choices = IOSQuickActionRules.rescheduleChoices(starting, today: today)
        XCTAssertEqual(choices.map(\.title), ["明天", "下周一"])
        XCTAssertEqual(choices.map(\.date), [tomorrow, monday])
        // d7 从明天开始
        let next = try item(model, task: "d7")
        XCTAssertEqual(IOSQuickActionRules.rescheduleChoices(next, today: today).map(\.title), ["今天", "下周一"])
        // 无日期：三个都可选
        let undated = try item(model, task: "d9")
        XCTAssertEqual(IOSQuickActionRules.rescheduleChoices(undated, today: today).map(\.title), ["今天", "明天", "下周一"])
    }

    func testRepeatingHeaderAndClearDate() throws {
        let model = demoModel()
        let repeating = try item(model, task: "d3")
        XCTAssertTrue(repeating.task.isRepeating)
        XCTAssertEqual(IOSQuickActionRules.rescheduleHeader(repeating), "改期（只改这一次）")
        XCTAssertFalse(IOSQuickActionRules.canClearDate(repeating))
        let plain = try item(model, task: "d1")
        XCTAssertEqual(IOSQuickActionRules.rescheduleHeader(plain), "改期")
        XCTAssertTrue(IOSQuickActionRules.canClearDate(plain))
        let undated = try item(model, task: "d9")
        XCTAssertFalse(IOSQuickActionRules.canClearDate(undated))
    }

    func testSwipeButtons() throws {
        let model = demoModel()
        let pending = try item(model, task: "d1")
        XCTAssertEqual(IOSQuickActionRules.swipeLeading(pending), [.action(.complete), .action(.abandon)])
        XCTAssertEqual(IOSQuickActionRules.swipeLeading(try item(model, task: "d11")), [.action(.reopen)])
        XCTAssertEqual(IOSQuickActionRules.swipeTrailing(pending), [.action(.delete), .action(.toggleStar), .more])
    }

    func testSummaryAndStarTitle() throws {
        let model = demoModel()
        let pending = try item(model, task: "d1")
        let summary = IOSQuickActionRules.summary(pending, today: today)
        XCTAssertTrue(summary.hasPrefix(IOSDateText.dateLine(pending, today: today)))
        XCTAssertTrue(summary.contains("今天"))
        let done = try item(model, task: "d11")
        XCTAssertEqual(IOSQuickActionRules.summary(done, today: today), IOSDateText.dateLine(done, today: today))
        XCTAssertEqual(IOSQuickActionRules.starTitle(pending), "收藏")
        XCTAssertEqual(IOSQuickActionRules.starTitle(try item(model, task: "d2")), "取消收藏")
    }

    // MARK: Demo 执行器

    func testDemoStatusActions() async throws {
        let model = demoModel()
        let runner = DemoQuickActionRunner(model: model)
        let first = try item(model, task: "d1")
        await runner.perform(.complete, on: first)
        XCTAssertEqual(try item(model, task: "d1").status, .completed)
        await runner.perform(.reopen, on: try item(model, task: "d1"))
        XCTAssertEqual(try item(model, task: "d1").status, .pending)
        await runner.perform(.abandon, on: try item(model, task: "d1"))
        XCTAssertEqual(try item(model, task: "d1").status, .abandoned)
        await runner.perform(.restore, on: try item(model, task: "d1"))
        XCTAssertEqual(try item(model, task: "d1").status, .pending)
    }

    func testDemoQuadrantListStar() async throws {
        let model = demoModel()
        let runner = DemoQuickActionRunner(model: model)
        let first = try item(model, task: "d5")
        XCTAssertEqual(first.task.quadrant, .neither)
        await runner.perform(.quadrant(.importantUrgent), on: first)
        XCTAssertEqual(try item(model, task: "d5").task.quadrant, .importantUrgent)
        await runner.perform(.list("6"), on: try item(model, task: "d5"))
        XCTAssertEqual(try item(model, task: "d5").task.id3, "6")
        XCTAssertFalse(try item(model, task: "d5").task.collected)
        await runner.perform(.toggleStar, on: try item(model, task: "d5"))
        XCTAssertTrue(try item(model, task: "d5").task.collected)
        await runner.perform(.toggleStar, on: try item(model, task: "d5"))
        XCTAssertFalse(try item(model, task: "d5").task.collected)
    }

    func testDemoRescheduleKeepsSpan() async throws {
        let model = demoModel()
        let runner = DemoQuickActionRunner(model: model)
        let multi = try item(model, task: "d1") // 今天 → +3 天
        let tomorrow = today.adding(days: 1)
        await runner.perform(.reschedule(tomorrow), on: multi)
        let moved = try item(model, task: "d1")
        XCTAssertEqual(moved.occurrence.startDate, tomorrow)
        XCTAssertEqual(moved.occurrence.endDate, tomorrow.adding(days: 3))
        XCTAssertEqual(moved.task.startTime, tomorrow.iso)
    }

    func testDemoRescheduleRepeatingOnlyChangesOccurrence() async throws {
        let model = demoModel()
        let runner = DemoQuickActionRunner(model: model)
        let repeating = try item(model, task: "d3")
        let originalTaskStart = repeating.task.startTime
        let day = today.adding(days: 2)
        await runner.perform(.reschedule(day), on: repeating)
        let moved = try item(model, task: "d3")
        XCTAssertEqual(moved.occurrence.startDate, day)
        XCTAssertEqual(moved.task.startTime, originalTaskStart)
    }

    func testDemoClearDate() async throws {
        let model = demoModel()
        let runner = DemoQuickActionRunner(model: model)
        await runner.perform(.clearDate, on: try item(model, task: "d1"))
        let cleared = try item(model, task: "d1")
        XCTAssertTrue(cleared.task.undated)
        XCTAssertTrue(model.items(for: .undated).contains { $0.task.id1 == "d1" })
        // 重复任务不会被清除
        await runner.perform(.clearDate, on: try item(model, task: "d3"))
        XCTAssertFalse(try item(model, task: "d3").task.undated)
    }

    func testDemoDeleteSetsRequest() async throws {
        let model = demoModel()
        let target = try item(model, task: "d1")
        await DemoQuickActionRunner(model: model).perform(.delete, on: target)
        XCTAssertEqual(model.deleteRequest?.id, target.id)
    }

    func testInlineLayoutWidths() throws {
        let model = demoModel()
        let pending = try item(model, task: "d1")
        let all: [IOSInlineAction] = [.reschedule, .list, .star, .quadrant, .pomodoro, .delete, .more]
        func layout(_ width: CGFloat) -> (visible: [IOSInlineAction], overflow: [IOSInlineAction], deleteGap: CGFloat) {
            IOSQuickActionRules.inlineLayout(item: pending, availableWidth: width, signedIn: true)
        }
        for width in [402, 343, 312] as [CGFloat] {
            XCTAssertEqual(layout(width).visible, all, "\(width)")
            XCTAssertTrue(layout(width).overflow.isEmpty)
            XCTAssertEqual(layout(width).deleteGap, 4)
        }
        // 先去掉间隙，再收图标
        XCTAssertEqual(layout(308).visible, all)
        XCTAssertEqual(layout(308).deleteGap, 0)
        // 315 放得下 7 个 + 间隙
        XCTAssertEqual(layout(315).deleteGap, 4)
        // 290：收起象限
        XCTAssertEqual(layout(290).visible, [.reschedule, .list, .star, .pomodoro, .delete, .more])
        XCTAssertEqual(layout(290).overflow, [.quadrant])
        XCTAssertEqual(layout(290).deleteGap, 4)
        // 260：再收起改期
        XCTAssertEqual(layout(260).visible, [.list, .star, .pomodoro, .delete, .more])
        XCTAssertEqual(layout(260).overflow, [.quadrant, .reschedule])
        XCTAssertEqual(layout(260).deleteGap, 4)
        // 200：只剩 4 个槽位
        XCTAssertEqual(layout(200).visible, [.star, .pomodoro, .delete, .more])
        XCTAssertEqual(layout(200).overflow, [.quadrant, .reschedule, .list])
        // 极窄：删除和更多不会被收起
        XCTAssertEqual(layout(10).visible, [.delete, .more])
        XCTAssertEqual(layout(10).overflow, [.quadrant, .reschedule, .list, .star, .pomodoro])
        XCTAssertEqual(layout(10).deleteGap, 0)
    }
    func testInlineLayoutStatusAndSignIn() throws {
        let model = demoModel()
        let pending = try item(model, task: "d1")
        let done = try item(model, task: "d11")
        let doneLayout = IOSQuickActionRules.inlineLayout(item: done, availableWidth: 402, signedIn: true)
        XCTAssertEqual(doneLayout.visible, [.reschedule, .list, .star, .quadrant, .delete, .more])
        XCTAssertTrue(doneLayout.overflow.isEmpty)
        model.snapshot.editOccurrence(pending.id) { $0.completedCount = -1 }
        let abandoned = try item(model, task: "d1")
        let abandonedLayout = IOSQuickActionRules.inlineLayout(item: abandoned, availableWidth: 402, signedIn: true)
        XCTAssertFalse(abandonedLayout.visible.contains(.pomodoro))
        XCTAssertTrue(abandonedLayout.visible.contains(.delete))
        let signedOut = IOSQuickActionRules.inlineLayout(item: pending, availableWidth: 402, signedIn: false)
        XCTAssertFalse(signedOut.visible.contains(.pomodoro))
        XCTAssertFalse(signedOut.overflow.contains(.pomodoro))
        XCTAssertEqual(Array(signedOut.visible.suffix(2)), [.delete, .more])
    }
    func testInlineQuadrantChoiceAndLabel() throws {
        let model = demoModel()
        let target = try item(model, task: "d1")
        let current = target.task.quadrant
        XCTAssertNil(IOSQuickActionRules.quadrantChoice(target, selecting: current))
        let other = try XCTUnwrap(Quadrant.allCases.first { $0 != current })
        XCTAssertEqual(IOSQuickActionRules.quadrantChoice(target, selecting: other), .quadrant(other))
        XCTAssertEqual(IOSQuickActionRules.quadrantAccessibilityLabel(target), "移到象限：" + current.title)
    }
    func testQuickActionModeRules() {
        XCTAssertTrue(IOSQuickActionMode.full.usesSwipeActions)
        XCTAssertFalse(IOSQuickActionMode.longPressOnly.usesSwipeActions)
    }
}
#endif
