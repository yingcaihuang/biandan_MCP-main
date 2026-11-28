import Foundation
/// 「发送测试通知」按钮的下一步（纯映射，复用共享核心的通知逻辑）。
enum IOSTestNotificationStep: Equatable {
    case requestThenSend
    case send
    case openSettings(String)
    case unavailable(String)
}
enum IOSTestNotification {
    static func step(for status: ReminderStatus) -> IOSTestNotificationStep {
        switch status {
        case .notDetermined: return .requestThenSend
        case .authorized: return .send
        case .denied: return .openSettings("通知权限已关闭，请在系统设置中允许便单发送通知。")
        case .silenced: return .openSettings("已授权但提醒样式为「无」，请在系统设置中改为横幅。")
        case .unavailable: return .unavailable("当前环境不支持系统通知。")
        }
    }
    /// 刷新授权状态后按需申请授权并发送。返回最终步骤，设置页据此决定是否弹出「打开系统设置」。
    @MainActor
    static func run(_ model: AppModel) async -> IOSTestNotificationStep {
        await model.refreshReminderStatus()
        var result = step(for: model.reminderStatus)
        switch result {
        case .requestThenSend:
            await model.requestReminderAuthorization()
            result = step(for: model.reminderStatus)
            if result == .send { await model.sendTestReminder() }
        case .send:
            await model.sendTestReminder()
        case .openSettings(let message), .unavailable(let message):
            model.reminderNotice = message
        }
        return result
    }
}
