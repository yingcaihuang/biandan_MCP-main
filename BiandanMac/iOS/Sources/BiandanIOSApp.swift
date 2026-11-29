import CoreSpotlight
import SwiftUI
import UIKit
import UserNotifications

/// iOS / iPadOS 入口。通知、链接的处理与 macOS 的 AppDelegate 一致（BiandanApp.swift）。
@main
struct BiandanIOSApp: App {
    @UIApplicationDelegateAdaptor(IOSAppDelegate.self) private var delegate
    @State private var model = AppModel()
    @Environment(\.scenePhase) private var scenePhase
    init() {
        #if DEBUG
        IOSDemo.applyFabPreset()
        #endif
    }

    var body: some Scene {
        WindowGroup {
            IOSRootView()
                .environment(model)
                .preferredColorScheme(.light)
                .task {
                    #if DEBUG
                    if IOSDemo.isEnabled { model.installDemoData(); return }
                    #endif
                    await model.bootstrap()
                }
                .onOpenURL { url in
                    guard let link = WidgetShared.parse(url) else { return }
                    if case .occurrence(let id) = link { ReminderInbox.reveal(.occurrence(id)) }
                    NotificationCenter.default.post(name: .biandanOpenOccurrence, object: nil)
                }
                .onContinueUserActivity(CSSearchableItemActionType) { activity in
                    SpotlightIndex.open(activity)
                }
        }
        .onChange(of: scenePhase) { _, phase in
            guard phase == .active else { return }
            #if DEBUG
            if IOSDemo.isEnabled { return } // 示例数据不联网同步，否则会因无凭据被登出
            #endif
            model.appBecameActive()
            // iOS 没有常驻进程：回到前台时，按每个来源自己的周期补同步到期的导入来源。
            Task { await model.syncDueImportSources() }
        }
    }
}

final class IOSAppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        if ReminderScheduler.isAvailable {
            UNUserNotificationCenter.current().delegate = self
            UNUserNotificationCenter.current().setNotificationCategories([ReminderAction.category()])
        }
        return true
    }

    /// 应用在前台时也显示横幅。
    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                            withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([.banner, .list, .sound])
    }

    /// 点击通知：定位到对应的执行实例。点操作按钮：完成、放弃本次（后台）或稍后提醒。
    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                            withCompletionHandler completionHandler: @escaping () -> Void) {
        let content = response.notification.request.content
        let id = content.userInfo["occurrenceID"] as? String
        switch ReminderAction(rawValue: response.actionIdentifier) {
        case .complete?, .abandon?:
            ReminderAcknowledgements.cancelFollowUps(content.userInfo["chainKey"] as? String)
            let abandon = response.actionIdentifier == ReminderAction.abandon.rawValue
            if let id {
                DispatchQueue.main.async {
                    MainActor.assumeIsolated {
                        if abandon {
                            ReminderInbox.pendingAbandon.append(id)
                        } else {
                            ReminderInbox.pendingComplete.append(id)
                        }
                        NotificationCenter.default.post(name: .biandanCompleteOccurrence, object: nil)
                    }
                }
            }
            completionHandler()
            return
        case let action?:
            if let seconds = action.snoozeSeconds {
                let chainKey = content.userInfo["chainKey"] as? String
                ReminderAcknowledgements.mark(chainKey)
                ReminderAcknowledgements.cancelFollowUps(chainKey)
                let done = IOSCompletion(completionHandler)
                ReminderSnooze.schedule(content, after: seconds) { done.call() }
                return
            }
        case nil:
            break
        }
        let importSource = content.userInfo["importSourceID"] as? String
        DispatchQueue.main.async {
            MainActor.assumeIsolated {
                if let id {
                    ReminderInbox.reveal(.occurrence(id))
                } else if importSource != nil {
                    ReminderInbox.reveal(.importer)
                }
                NotificationCenter.default.post(name: .biandanOpenOccurrence, object: nil)
            }
        }
        completionHandler()
    }
}

private struct IOSCompletion: @unchecked Sendable {
    let handler: () -> Void
    init(_ handler: @escaping () -> Void) { self.handler = handler }
    func call() { handler() }
}
