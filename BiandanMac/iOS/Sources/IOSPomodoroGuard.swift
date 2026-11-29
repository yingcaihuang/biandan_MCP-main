import SwiftUI

/// 启动番茄钟前的判定结果。
enum IOSPomodoroStartDecision: Equatable {
    /// 没有进行中的番茄钟，可以开始。
    case start
    /// 进行中的番茄钟就是这一项，打开控制面板。
    case showCurrent
    /// 已有别的番茄钟（或自由专注）在进行，不能再开。
    case blockedByOther(currentTitle: String, remaining: TimeInterval, paused: Bool)
}

/// 「一次只能进行一个番茄钟」的纯判定。所有启动入口都要经过它。
enum IOSPomodoroStartGuard {
    /// `target` 为 nil 表示不关联事项的自由专注。进行中和暂停中的计时都算「有番茄钟」。
    static func decide(session: PomodoroSession?, target: OccurrenceItem?, now: Date) -> IOSPomodoroStartDecision {
        guard let session else { return .start }
        if let target, session.link?.occurrenceID == target.id { return .showCurrent }
        return .blockedByOther(currentTitle: session.title, remaining: session.remaining(at: now), paused: session.isPaused)
    }

    /// 冲突提示文案。
    static func blockedMessage(title: String, remaining: TimeInterval, paused: Bool = false) -> String {
        let name = title.isEmpty ? "专注" : title
        let state = paused ? "已暂停，" : ""
        return "已有番茄钟进行中：\(name)（\(state)剩余 \(PomodoroSession.clock(remaining))）。一次只能进行一个番茄钟，请先结束当前番茄钟。"
    }
}

private struct IOSStartPomodoroKey: EnvironmentKey {
    static let defaultValue: (_ minutes: Int, _ item: OccurrenceItem?, _ anchor: String?) -> Void = { _, _, _ in }
}
private struct IOSShowPomodoroPanelKey: EnvironmentKey {
    static let defaultValue: () -> Void = {}
}

extension EnvironmentValues {
    /// 唯一的番茄钟启动入口，由根视图注入：判定后开始 / 打开控制面板 / 弹出冲突提示。
    /// `anchor` 是提示要贴着的条目 id（可见时显示在卡片上，否则落到底部横幅）。
    var iosStartPomodoro: (_ minutes: Int, _ item: OccurrenceItem?, _ anchor: String?) -> Void {
        get { self[IOSStartPomodoroKey.self] }
        set { self[IOSStartPomodoroKey.self] = newValue }
    }
    /// 打开番茄钟控制面板（根视图持有）。
    var iosShowPomodoroPanel: () -> Void {
        get { self[IOSShowPomodoroPanelKey.self] }
        set { self[IOSShowPomodoroPanelKey.self] = newValue }
    }
}
