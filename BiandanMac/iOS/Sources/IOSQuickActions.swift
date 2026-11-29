import SwiftUI

/// 待办行的快捷操作。每一项都对应核心里已有的功能。
enum IOSQuickAction: Hashable {
    case complete
    case reopen
    case restore
    case abandon
    case reschedule(LocalDate)
    case clearDate
    case quadrant(Quadrant)
    case list(String)
    case toggleStar
    case copyTitle
    case delete
    case openRepeat
    case pomodoro(minutes: Int)
}

/// 滑动按钮：普通操作，或「更多」（打开快捷操作面板）。
enum IOSSwipeButton: Hashable {
    case action(IOSQuickAction)
    case more
}

/// 行内按钮条上的图标，从左到右。
enum IOSInlineAction: Hashable {
    case reschedule, list, star, quadrant, pomodoro, delete, more
}
/// 快捷操作的可用性与文案。纯函数，便于单测。
enum IOSQuickActionRules {
    /// 行内图标的点击区宽度（pt）。
    static let inlineSlot: CGFloat = 44
    /// 删除图标与前一个图标之间的间隙（pt），宽度不够时最先去掉。
    static let inlineDeleteGap: CGFloat = 4
    /// 宽度不够时依次收进「更多」面板的图标。
    private static let inlineHideOrder: [IOSInlineAction] = [.quadrant, .reschedule, .list, .star, .pomodoro]
    /// 行内图标布局。顺序：改期、移到分类、收藏、移到象限、番茄钟、删除、更多。
    /// 番茄钟只对待完成且已登录的事项出现；删除和更多不会被收起。
    /// 先去掉删除前的 4pt 间隙，再按 `inlineHideOrder` 收起图标；收起的仍可在「更多」面板里操作。
    static func inlineLayout(item: OccurrenceItem, availableWidth: CGFloat, signedIn: Bool)
        -> (visible: [IOSInlineAction], overflow: [IOSInlineAction], deleteGap: CGFloat) {
        var visible: [IOSInlineAction] = [.reschedule, .list, .star, .quadrant]
        if canPomodoro(item), signedIn { visible.append(.pomodoro) }
        visible += [.delete, .more]
        var overflow: [IOSInlineAction] = []
        func fits(_ gap: CGFloat) -> Bool {
            Int(((availableWidth - gap) / inlineSlot).rounded(.down)) >= visible.count
        }
        for hidden in inlineHideOrder where !fits(0) {
            guard let index = visible.firstIndex(of: hidden) else { continue }
            visible.remove(at: index)
            overflow.append(hidden)
        }
        return (visible, overflow, fits(inlineDeleteGap) ? inlineDeleteGap : 0)
    }
    /// 行内「移到象限」菜单选中某象限时要执行的动作；选当前象限不动作。
    static func quadrantChoice(_ item: OccurrenceItem, selecting quadrant: Quadrant) -> IOSQuickAction? {
        quadrant == item.task.quadrant ? nil : .quadrant(quadrant)
    }
    /// 行内「移到象限」图标的无障碍标签，带当前象限。
    static func quadrantAccessibilityLabel(_ item: OccurrenceItem) -> String {
        "移到象限：" + item.task.quadrant.title
    }

    /// 状态相关的主操作：待完成 → 完成 + 放弃；已完成 → 撤销完成；已放弃 → 恢复。
    static func availableStatusActions(_ item: OccurrenceItem) -> [IOSQuickAction] {
        switch item.status {
        case .pending: return [.complete, .abandon]
        case .completed: return [.reopen]
        case .abandoned: return [.restore]
        }
    }

    /// 改期选项：今天 / 明天 / 下周一，排除当前开始日。
    static func rescheduleChoices(_ item: OccurrenceItem, today: LocalDate) -> [(title: String, date: LocalDate)] {
        let current: LocalDate? = item.task.undated ? nil : item.occurrence.startDate
        let all: [(title: String, date: LocalDate)] = [
            ("今天", today),
            ("明天", today.adding(days: 1)),
            ("下周一", IOSDateMenu.nextMonday(after: today)),
        ]
        return all.filter { $0.date != current }
    }

    /// 改期区的标题：重复任务只改这一次。
    static func rescheduleHeader(_ item: OccurrenceItem) -> String {
        item.task.isRepeating ? "改期（只改这一次）" : "改期"
    }

    /// 清除日期：重复任务和本来就没有日期的任务不提供（与 macOS 一致）。
    static func canClearDate(_ item: OccurrenceItem) -> Bool {
        !item.task.isRepeating && !item.task.undated
    }

    /// 番茄钟只对待完成的实例开放。
    static func canPomodoro(_ item: OccurrenceItem) -> Bool { item.status == .pending }

    /// 右滑（leading）：完成 / 撤销完成 / 恢复；待完成再加「放弃」。
    static func swipeLeading(_ item: OccurrenceItem) -> [IOSSwipeButton] {
        availableStatusActions(item).map { .action($0) }
    }

    /// 左滑（trailing）：删除、收藏/取消收藏、更多。
    static func swipeTrailing(_ item: OccurrenceItem) -> [IOSSwipeButton] {
        [.action(.delete), .action(.toggleStar), .more]
    }

    static func starTitle(_ item: OccurrenceItem) -> String { item.task.collected ? "取消收藏" : "收藏" }

    static func statusTitle(_ action: IOSQuickAction) -> String {
        switch action {
        case .complete: return "完成"
        case .reopen: return "撤销完成"
        case .restore: return "恢复"
        case .abandon: return "放弃"
        default: return ""
        }
    }

    /// 面板顶部的时间摘要：日期行；有「还有N天」时附在后面。
    static func summary(_ item: OccurrenceItem, today: LocalDate) -> String {
        var text = IOSDateText.dateLine(item, today: today)
        if let remaining = IOSDateText.remaining(item, today: today) { text += " · " + remaining }
        return text
    }
}

// MARK: - 执行器

@MainActor
protocol IOSQuickActionPerforming {
    func perform(_ action: IOSQuickAction, on item: OccurrenceItem) async
}

typealias IOSQuickActionRunnerFactory = @MainActor (AppModel) -> any IOSQuickActionPerforming

private struct IOSQuickActionRunnerKey: EnvironmentKey {
    static var defaultValue: IOSQuickActionRunnerFactory {
        #if DEBUG
        if IOSDemo.isEnabled { return { DemoQuickActionRunner(model: $0) } }
        #endif
        return { LiveQuickActionRunner(model: $0) }
    }
}

extension EnvironmentValues {
    var iosQuickActionRunner: IOSQuickActionRunnerFactory {
        get { self[IOSQuickActionRunnerKey.self] }
        set { self[IOSQuickActionRunnerKey.self] = newValue }
    }
}

// MARK: - Live

/// 映射到核心的写入 API（都已带乐观更新、离线队列和撤销登记）。
@MainActor
struct LiveQuickActionRunner: IOSQuickActionPerforming {
    let model: AppModel

    func perform(_ action: IOSQuickAction, on item: OccurrenceItem) async {
        let taskID = item.task.id1
        switch action {
        case .complete, .reopen, .restore:
            await model.toggleCompletion(item)
        case .abandon:
            await model.abandon(item)
        case .reschedule(let day):
            await model.rescheduleKeepingSpan(item, to: day)
        case .clearDate:
            guard IOSQuickActionRules.canClearDate(item) else { return }
            await model.clearSchedule(taskID)
        case .quadrant(let quadrant):
            await model.moveToQuadrant(occurrenceID: item.id, quadrant)
        case .list(let listID):
            guard listID != item.task.id3 else { return }
            await model.moveTask(taskID, to: listID)
        case .toggleStar:
            await model.updateTask(taskID, collected: !item.task.collected)
        case .copyTitle:
            PlatformActions.copyToPasteboard(item.task.taskTitle)
        case .delete:
            model.deleteRequest = item
        case .openRepeat:
            break // 由界面打开详情的「时间/重复」区，不经过执行器。
        case .pomodoro(let minutes):
            guard IOSQuickActionRules.canPomodoro(item) else { return }
            // 兜底：已有番茄钟时不能被覆盖。
            guard IOSPomodoroStartGuard.decide(session: model.pomodoro, target: item, now: Date()) == .start else { return }
            model.startPomodoro(minutes: minutes, item: item)
        }
    }
}

// MARK: - Demo（仅 Debug）

#if DEBUG
/// 演示模式没有真实账号，核心写入会联网失败，所以只改内存快照。
@MainActor
struct DemoQuickActionRunner: IOSQuickActionPerforming {
    let model: AppModel

    func perform(_ action: IOSQuickAction, on item: OccurrenceItem) async {
        let taskID = item.task.id1
        switch action {
        case .complete:
            let target = item.task.unitTimeNumber == 0 ? 1 : item.task.unitTimeNumber
            model.snapshot.editOccurrence(item.id) {
                $0.completedCount = target
                $0.isFinish = 1
            }
        case .reopen, .restore:
            model.snapshot.editOccurrence(item.id) {
                $0.completedCount = 0
                $0.isFinish = 0
            }
        case .abandon:
            model.snapshot.editOccurrence(item.id) {
                $0.completedCount = -1
                $0.isFinish = 0
            }
        case .reschedule(let day):
            var span = 0
            if !item.task.undated, let start = item.occurrence.startDate, let end = item.occurrence.endDate {
                span = max(start.days(to: end), 0)
            }
            let end = day.adding(days: span)
            if !item.task.isRepeating {
                model.snapshot.editTask(taskID) {
                    $0.haveNoTime = 0
                    $0.startTime = day.iso
                    $0.endTime = end.iso
                }
            }
            model.snapshot.editOccurrence(item.id) {
                $0.startTime = day.iso
                $0.endTime = end.iso
            }
        case .clearDate:
            guard IOSQuickActionRules.canClearDate(item) else { return }
            model.snapshot.editTask(taskID) { $0.haveNoTime = 1 }
            for occurrence in model.snapshot.occurrencesByTask[taskID] ?? [] {
                model.snapshot.editOccurrence(occurrence.id2) {
                    $0.startTime = LocalDate.undatedStart.iso
                    $0.endTime = LocalDate.maxSupported.iso
                    $0.validStartTime = "00:00:00"
                    $0.validEndTime = "23:59:00"
                }
            }
        case .quadrant(let quadrant):
            model.snapshot.editTask(taskID) {
                $0.isImportant = quadrant.isImportant ? 1 : 0
                $0.isUrgency = quadrant.isUrgent ? 1 : 0
            }
        case .list(let listID):
            model.snapshot.editTask(taskID) { $0.id3 = listID }
        case .toggleStar:
            model.snapshot.editTask(taskID) { $0.isCollectible = $0.isCollectible != 0 ? 0 : 1 }
        case .copyTitle:
            PlatformActions.copyToPasteboard(item.task.taskTitle)
        case .delete:
            model.deleteRequest = item
        case .openRepeat:
            break
        case .pomodoro(let minutes):
            guard IOSQuickActionRules.canPomodoro(item) else { return }
            // 兜底：已有番茄钟时不能被覆盖。
            guard IOSPomodoroStartGuard.decide(session: model.pomodoro, target: item, now: Date()) == .start else { return }
            model.startPomodoro(minutes: minutes, item: item)
        }
    }
}
#endif
