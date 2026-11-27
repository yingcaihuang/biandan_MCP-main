import SwiftUI

/// iOS 设置：账号、同步、提醒、关于。没有更新、菜单栏、全局快捷键、MCP 等 macOS 专属项。
struct IOSSettingsView: View {
    @Environment(AppModel.self) private var model
    @State private var confirmSignOut = false

    var body: some View {
        @Bindable var model = model
        Form {
            Section("账号") {
                LabeledContent("昵称", value: model.profile.displayName)
                Button("退出登录", role: .destructive) { confirmSignOut = true }
            }
            Section("同步") {
                LabeledContent("上次同步", value: model.lastSyncedAt.map { $0.formatted(date: .abbreviated, time: .shortened) } ?? "尚未同步")
                if let error = model.lastError { Text(error).font(.footnote).foregroundStyle(Theme.overdue) }
                Button("立即同步") { Task { _ = await model.syncNow() } }
                    .disabled(model.syncStatus.isSyncing)
            }
            Section("提醒") {
                Toggle("到点通知", isOn: $model.remindersEnabled)
                if let notice = model.reminderNotice { Text(notice).font(.footnote).foregroundStyle(Theme.subtext) }
            }
            Section("显示") {
                Toggle("列表里显示已完成", isOn: $model.showCompletedInList)
            }
            Section("关于") {
                LabeledContent("版本", value: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "")
                Text("iOS / iPadOS 版不含 macOS 专属功能（菜单栏、全局快捷键、悬浮球、截屏识别、内置 MCP、自动更新）。")
                    .font(.footnote).foregroundStyle(Theme.subtext)
            }
        }
        .navigationTitle("设置")
        .confirmationDialog("退出登录？", isPresented: $confirmSignOut) {
            Button("退出并保留本机缓存") { Task { await model.signOut(keepCache: true) } }
            Button("退出并清除本机数据", role: .destructive) { Task { await model.signOut(keepCache: false) } }
        }
    }
}
