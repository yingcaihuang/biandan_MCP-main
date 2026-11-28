import SwiftUI

/// 番茄钟在 iOS 各处的展示状态：由 `PomodoroSession?` 和当前时间推出，不含计时逻辑（计时在 AppModel）。
struct IOSPomodoroState: Equatable {
    enum Phase: Equatable { case none, running, paused }

    let session: PomodoroSession?
    let now: Date

    init(session: PomodoroSession?, now: Date) {
        self.session = session
        self.now = now
    }

    var phase: Phase {
        guard let session else { return .none }
        return session.isPaused ? .paused : .running
    }
    var isActive: Bool { phase != .none }
    var remaining: TimeInterval { session?.remaining(at: now) ?? 0 }
    /// 「24:59」
    var clock: String { PomodoroSession.clock(remaining) }
    /// 剩余整分钟（向上取整），例如 24′
    var minutesText: String { "\(max(Int((remaining / 60).rounded(.up)), 0))′" }
    var title: String { session?.title ?? "" }
    var progress: Double { session?.progress(at: now) ?? 0 }
    var linkedOccurrenceID: String? { session?.link?.occurrenceID }

    func isLinked(to item: OccurrenceItem) -> Bool {
        guard let id = linkedOccurrenceID else { return false }
        return id == item.id
    }

    /// 读屏文字，例如「番茄钟 剩余 24:59，点按管理」
    var accessibilityValue: String {
        switch phase {
        case .none: return ""
        case .running: return "剩余 \(clock)"
        case .paused: return "已暂停，剩余 \(clock)"
        }
    }
}

/// 顶栏倒计时的版式：按可用宽度和字号档位降级。
enum IOSPomodoroChipStyle: Equatable {
    case full, compact, iconOnly

    static let fullWidth: CGFloat = 230
    static let compactWidth: CGFloat = 170

    static func style(availableWidth: CGFloat, dynamicTypeSize: DynamicTypeSize) -> IOSPomodoroChipStyle {
        var level: Int
        if availableWidth >= fullWidth { level = 0 }
        else if availableWidth >= compactWidth { level = 1 }
        else { level = 2 }
        // 字号大于 xxxLarge 时再降一级
        if dynamicTypeSize > .xxxLarge { level = min(level + 1, 2) }
        return [.full, .compact, .iconOnly][level]
    }
}

/// 控制面板里可用的操作。
struct IOSPomodoroPanelActions: Equatable {
    enum Toggle: Equatable { case pause, resume }
    var toggle: Toggle
    /// 提前结束并记录（不足 1 分钟不可用）
    var canFinishEarly: Bool
    /// 放弃不记录
    var canDiscard = true
    /// 结束一律需要确认
    var finishNeedsConfirmation = true
    var canJump = true

    static func actions(for state: IOSPomodoroState) -> IOSPomodoroPanelActions? {
        guard let session = state.session else { return nil }
        return IOSPomodoroPanelActions(toggle: session.isPaused ? .resume : .pause,
                                       canFinishEarly: session.canFinishEarly(at: state.now))
    }

    var toggleTitle: String { toggle == .pause ? "暂停" : "继续" }
}

/// 结束提醒的排定决策：只在前台时钟之外补一条后台通知。
enum IOSPomodoroAlert {
    static let identifier = "biandan.pomodoro.end"
    /// 比前台结束晚 1 秒，前台正常结束时会先取消，避免重复通知。
    static let grace: TimeInterval = 1

    enum Plan: Equatable {
        case schedule(after: TimeInterval)
        case cancel
        case none
    }

    static func plan(session: PomodoroSession?, now: Date, authorized: Bool) -> Plan {
        guard let session else { return .cancel }
        guard !session.isPaused, !session.isFinished(at: now) else { return .cancel }
        guard authorized else { return .none }
        return .schedule(after: session.remaining(at: now) + grace)
    }
}
