import SwiftUI
import UIKit
import UserNotifications

/// 触感反馈的薄封装。模拟器没有触感，只能在真机上感受。
@MainActor enum IOSHaptics {
    static func impact(_ style: UIImpactFeedbackGenerator.FeedbackStyle = .medium) {
        let generator = UIImpactFeedbackGenerator(style: style)
        generator.prepare()
        generator.impactOccurred()
    }
    static func success() {
        let generator = UINotificationFeedbackGenerator()
        generator.prepare()
        generator.notificationOccurred(.success)
    }
}

/// 提示的落点：锚点卡片可见时贴在卡片内，否则落到底部横幅。
enum IOSToastPlacement: Equatable {
    case card(String)
    case bottomBanner

    /// 纯函数：只有锚点在可见集合里才用卡片形式。
    static func resolve(anchor: String?, visible: Set<String>) -> IOSToastPlacement {
        guard let anchor, visible.contains(anchor) else { return .bottomBanner }
        return .card(anchor)
    }
}

/// 番茄钟提示中心：锚定在被操作的卡片上，锚点不可见时落到底部横幅。
@MainActor @Observable
final class IOSToastCenter {
    private(set) var message: String?
    private(set) var anchor: String?
    private var token = 0
    /// 卡片登记的可见计数（同一条目可能同时出现在两处）。
    private var anchorCounts: [String: Int] = [:]
    // 只是常量（Duration 可以跨线程用），标成 nonisolated：show(_:duration:) 的默认参数在主线程外求值，
    // 不标的话 Swift 6 会报错（现在是警告）。
    nonisolated static let duration: Duration = .milliseconds(2500)
    nonisolated static let shortDuration: Duration = .milliseconds(1800)

    var visibleAnchors: Set<String> { Set(anchorCounts.keys) }

    /// 当前提示的落点；卡片滚出屏幕后自动变成底部横幅。
    var placement: IOSToastPlacement {
        IOSToastPlacement.resolve(anchor: anchor, visible: visibleAnchors)
    }

    func cardAppeared(_ id: String) { anchorCounts[id, default: 0] += 1 }

    func cardDisappeared(_ id: String) {
        guard let count = anchorCounts[id] else { return }
        if count <= 1 { anchorCounts[id] = nil } else { anchorCounts[id] = count - 1 }
    }

    func show(_ text: String, anchor occurrenceID: String? = nil, duration: Duration = IOSToastCenter.duration) {
        token += 1
        let mine = token
        message = text
        anchor = occurrenceID
        UIAccessibility.post(notification: .announcement, argument: text)
        Task { @MainActor [weak self] in
            try? await Task.sleep(for: duration)
            guard let self, self.token == mine else { return }
            self.message = nil
            self.anchor = nil
        }
    }
}

private struct IOSToastCenterKey: EnvironmentKey {
    static let defaultValue: IOSToastCenter? = nil
}
private struct IOSOpenFocusPageKey: EnvironmentKey {
    static let defaultValue: () -> Void = {}
}
extension EnvironmentValues {
    /// 根视图持有的横幅中心；预览里没有时为 nil。
    var iosToast: IOSToastCenter? {
        get { self[IOSToastCenterKey.self] }
        set { self[IOSToastCenterKey.self] = newValue }
    }
    /// 切到番茄钟页（iPhone 为标签 5，iPad 为侧栏「番茄钟」）。
    var iosOpenFocusPage: () -> Void {
        get { self[IOSOpenFocusPageKey.self] }
        set { self[IOSOpenFocusPageKey.self] = newValue }
    }
}

/// 只负责底部横幅形式；卡片形式由 IOSTodoCard 自己画。顶部永远留空。
struct IOSToastBanner: View {
    let center: IOSToastCenter
    /// 底部留白：iPhone 要躲开悬浮标签栏，iPad 只留安全区。
    var bottomInset: CGFloat = 12
    /// 左右额外留白：悬浮「+」靠底时让横幅不压到它。
    var sideInset: CGFloat = 0

    var body: some View {
        VStack {
            Spacer(minLength: 0)
            if let message = center.message, center.placement == .bottomBanner {
                Label(message, systemImage: "timer")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(Theme.text)
                    .lineLimit(2)
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .background(.regularMaterial, in: Capsule())
                    .shadow(color: .black.opacity(0.12), radius: 8, y: 2)
                    .padding(.bottom, bottomInset)
                    .padding(.horizontal, 20 + sideInset)
                    .motionTransition(.move(edge: .bottom).combined(with: .opacity))
                    .accessibilityElement(children: .combine)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
        .allowsHitTesting(false)
        .motionAnimation(.easeOut(0.25), value: center.message)
    }
}

/// 卡片内的提示气泡：贴在卡片下沿内侧（盖住操作栏而不是标题），外加一圈橙色描边。
struct IOSCardToastBubble: View {
    let message: String
    var body: some View {
        Label(message, systemImage: "timer")
            .font(.system(size: 13, weight: .semibold))
            .foregroundStyle(Theme.text)
            .lineLimit(1)
            .padding(.horizontal, 12).padding(.vertical, 6)
            .background(.regularMaterial, in: Capsule())
            .shadow(color: .black.opacity(0.12), radius: 6, y: 1)
            .padding(.bottom, 8)
            .padding(.horizontal, 12)
            .accessibilityHidden(true)
    }
}

/// 番茄钟结束提醒的排定：后台时前台时钟停摆，靠系统在到点时发通知。不弹授权请求。
@MainActor enum IOSPomodoroAlertScheduler {
    static func apply(_ plan: IOSPomodoroAlert.Plan) {
        guard ReminderScheduler.isAvailable else { return }
        let center = UNUserNotificationCenter.current()
        switch plan {
        case .none:
            break
        case .cancel:
            center.removePendingNotificationRequests(withIdentifiers: [IOSPomodoroAlert.identifier])
        case .schedule(let seconds):
            let content = UNMutableNotificationContent()
            content.title = "番茄钟结束"
            content.body = "专注时间到了。"
            content.sound = .default
            let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(seconds, 1), repeats: false)
            center.add(UNNotificationRequest(identifier: IOSPomodoroAlert.identifier, content: content, trigger: trigger),
                       withCompletionHandler: nil)
        }
    }
}
