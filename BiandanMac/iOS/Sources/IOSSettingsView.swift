import SwiftUI

/// iOS 设置：分组卡片。只列出共享核心真正支持的项；没有 VIP、头像框、小艺、语言，MCP 只留一行说明。
struct IOSSettingsView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var sheet: SubSheet?
    @State private var confirmClear = false
    @State private var confirmSignOut = false
    @State private var testing = false
    @State private var showOpenSettings = false
    @AppStorage(IOSTimelinePrefs.Page.list.key) private var timelineList = true
    @AppStorage(IOSTimelinePrefs.Page.calendar.key) private var timelineCalendar = true
    @AppStorage(IOSTimelinePrefs.Page.quadrant.key) private var timelineQuadrant = true
    @AppStorage(IOSFabPlacement.storageKey) private var fabStored = ""

    private enum SubSheet: String, Identifiable {
        case ai, sync, backup, importHub, stats, statsAI
        var id: String { rawValue }
    }

    private func spec(_ capability: IOSSettingsCapability) -> IOSSettingsRowSpec {
        IOSSettingsCatalog.allRows.first { $0.capability == capability }!
    }

    private var signedIn: Bool { model.authState == .signedIn }
    private var aiDetail: String {
        guard model.aiKeyConfigured else { return "未配置" }
        return model.aiExtractionMode.title
    }

    var body: some View {
        @Bindable var model = model
        ScrollView {
            VStack(spacing: 20) {
                header
                IOSSettingsCard(title: "智能体", glow: true) {
                    IOSSettingsRow(spec: spec(.aiExtraction), detail: aiDetail, chevron: true) { sheet = .ai }
                }
                Text(IOSSettingsCatalog.mcpFootnote)
                    .font(.footnote).foregroundStyle(Theme.subtext)
                    .frame(maxWidth: .infinity, alignment: .leading).padding(.leading, 6).padding(.top, -12)
                IOSSettingsCard(title: "数据与同步") {
                    IOSSettingsRow(spec: spec(.cloudSync), detail: model.lastSyncedAt.map { IOSDateFormat.clock($0) } ?? "尚未同步",
                                   chevron: true) { sheet = .sync }
                    IOSSettingsDivider()
                    IOSSettingsRow(spec: spec(.importSources), detail: IOSImportRules.hubDetail(model.importSources.count), chevron: true) { sheet = .importHub }
                    IOSSettingsDivider()
                    IOSSettingsRow(spec: spec(.stats), chevron: true) { sheet = .stats }
                    IOSSettingsDivider()
                    IOSSettingsRow(spec: spec(.localBackup), detail: model.lastBackupAt == nil ? "未备份" : "已备份", chevron: true) { sheet = .backup }
                    IOSSettingsDivider()
                    IOSSettingsRow(spec: spec(.clearLocalData), chevron: true) { confirmClear = true }
                }
                IOSSettingsCard(title: "外观与显示") {
                    IOSSettingsRow(spec: spec(.weekStart)) {
                        Picker("", selection: $model.weekStart) {
                            Text("周日").tag(0)
                            Text("周一").tag(1)
                        }.pickerStyle(.segmented).frame(width: 120).labelsHidden()
                    }
                    IOSSettingsDivider()
                    IOSSettingsRow(spec: spec(.chinaMakeup)) { Toggle("", isOn: $model.chinaMakeup).labelsHidden() }
                    IOSSettingsDivider()
                    IOSSettingsRow(spec: spec(.showCompleted)) { Toggle("", isOn: $model.showCompletedInList).labelsHidden() }
                    IOSSettingsDivider()
                    IOSSettingsRow(spec: spec(.reminders)) { Toggle("", isOn: $model.remindersEnabled).labelsHidden() }
                    if model.remindersEnabled {
                        IOSSettingsDivider()
                        IOSSettingsRow(spec: spec(.testNotification)) {
                            testing = true
                            Task {
                                let result = await IOSTestNotification.run(model)
                                if case .openSettings = result { showOpenSettings = true }
                                testing = false
                            }
                        }
                        .disabled(testing).opacity(testing ? 0.5 : 1)
                    }
                    IOSSettingsDivider()
                    IOSSettingsRow(spec: spec(.timelineList)) { Toggle("", isOn: $timelineList).labelsHidden() }
                    IOSSettingsDivider()
                    IOSSettingsRow(spec: spec(.timelineCalendar)) { Toggle("", isOn: $timelineCalendar).labelsHidden() }
                    IOSSettingsDivider()
                    IOSSettingsRow(spec: spec(.timelineQuadrant)) { Toggle("", isOn: $timelineQuadrant).labelsHidden() }
                    IOSSettingsDivider()
                    IOSSettingsRow(spec: spec(.fabPosition), detail: IOSFabPlacement.parse(fabStored) == .default ? "已在默认位置" : nil) {
                        withMotion(.gentle) { fabStored = "" }
                    }
                    Text("时光轴默认在小屏上折叠，点卡片右侧箭头展开。")
                        .font(.footnote).foregroundStyle(Theme.subtext)
                        .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 14).padding(.bottom, 10)
                    if let notice = model.reminderNotice {
                        Text(notice).font(.footnote).foregroundStyle(Theme.subtext)
                            .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 14).padding(.bottom, 10)
                    }
                }
                IOSMotionSettingsCard()
                IOSSettingsCard(title: "关于") {
                    IOSSettingsRow(spec: spec(.appVersion),
                                   detail: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "")
                    IOSSettingsDivider()
                    IOSSettingsRow(spec: spec(.signOut)) { confirmSignOut = true }
                }
            }
            .padding(.horizontal, 16).padding(.bottom, 28)
        }
        .iosBackground()
        .overlay(alignment: .topTrailing) {
            Button { dismiss() } label: {
                Image(systemName: "xmark").font(.system(size: 14, weight: .bold)).foregroundStyle(Theme.text)
                    .frame(width: 34, height: 34).iosGlassCapsule()
            }
            .accessibilityLabel("关闭").padding(.top, 14).padding(.trailing, 16)
        }
        .tint(Theme.accent)
        .sheet(item: $sheet) { item in
            switch item {
            case .ai: IOSAISettingsSheet().environment(model)
            case .sync: IOSSyncSettingsSheet().environment(model)
            case .backup: IOSBackupSettingsSheet().environment(model)
            case .importHub: IOSImportHubView().environment(model).iosFormSheetSizing()
            case .stats: IOSStatsView().environment(model).iosFormSheetSizing()
            case .statsAI: IOSStatsView(initialSubject: .ai).environment(model).iosFormSheetSizing()
            }
        }
        .confirmationDialog("清除本机数据？", isPresented: $confirmClear, titleVisibility: .visible) {
            Button("退出并清除本机数据", role: .destructive) { Task { await model.signOut(keepCache: false) } }
        } message: {
            Text("会退出登录并清空本机缓存，云端数据不受影响。")
        }
        .confirmationDialog("退出登录？", isPresented: $confirmSignOut, titleVisibility: .visible) {
            Button("退出并保留本机缓存") { Task { await model.signOut(keepCache: true) } }
            Button("退出并清除本机数据", role: .destructive) { Task { await model.signOut(keepCache: false) } }
        }
        .alert("通知未开启", isPresented: $showOpenSettings) {
            Button("打开系统设置") { model.openNotificationSettings() }
            Button("取消", role: .cancel) {}
        } message: {
            Text(model.reminderNotice ?? "")
        }
        .onAppear {
            #if DEBUG
            let keepDemoStatus = IOSDemo.remindersOn
            #else
            let keepDemoStatus = false
            #endif
            if !keepDemoStatus { Task { await model.refreshReminderStatus() } }
            #if DEBUG
            if !IOSDemo.isEnabled { model.reloadImportSources() }
            #else
            model.reloadImportSources()
            #endif
            if IOSLaunchSheet.current?.hasPrefix("settings-import") == true { sheet = .importHub }
            if IOSLaunchSheet.current == "settings-stats" { sheet = .stats }
            if IOSLaunchSheet.current == "settings-stats-ai" { sheet = .statsAI }
            if IOSLaunchSheet.current == "settings-ai" || IOSLaunchSheet.current == "settings-ai-decision" { sheet = .ai }
        }
    }

    private var header: some View {
        VStack(spacing: 10) {
            AccountAvatar(profile: model.profile, size: 72)
            Text(model.profile.displayName).font(.title3.weight(.semibold)).foregroundStyle(Theme.text)
        }
        .frame(maxWidth: .infinity).padding(.top, 44).padding(.bottom, 4)
    }
}
