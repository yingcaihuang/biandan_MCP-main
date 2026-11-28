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

/// 顶部横幅提示，2.5 秒后自动消失。
@MainActor @Observable
final class IOSToastCenter {
    private(set) var message: String?
    private var token = 0
    static let duration: Duration = .milliseconds(2500)

    func show(_ text: String) {
        token += 1
        let mine = token
        message = text
        Task { @MainActor [weak self] in
            try? await Task.sleep(for: Self.duration)
            guard let self, self.token == mine else { return }
            self.message = nil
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

struct IOSToastBanner: View {
    let center: IOSToastCenter
    var body: some View {
        VStack {
            if let message = center.message {
                Label(message, systemImage: "timer")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(Theme.text)
                    .lineLimit(2)
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .background(.regularMaterial, in: Capsule())
                    .shadow(color: .black.opacity(0.12), radius: 8, y: 2)
                    .padding(.top, 8)
                    .padding(.horizontal, 20)
                    .transition(.move(edge: .top).combined(with: .opacity))
                    .accessibilityElement(children: .combine)
            }
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .allowsHitTesting(false)
        .animation(.easeOut(duration: 0.25), value: center.message)
        .onChange(of: center.message) { _, new in
            if let new { UIAccessibility.post(notification: .announcement, argument: new) }
        }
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
