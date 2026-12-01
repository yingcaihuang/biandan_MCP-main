import SwiftUI

// MARK: - 纯逻辑：iPad 设置的分区与导航状态

/// iPad 全屏设置左栏的一个分区。
enum IOSSettingsSection: String, CaseIterable, Identifiable {
    case account, ai, sync, importSources, stats, backup, appearance, notifications, about
    var id: String { rawValue }
    var title: String {
        switch self {
        case .account: return "账号"
        case .ai: return "AI 智能识别"
        case .sync: return "账号与云同步"
        case .importSources: return "导入日程"
        case .stats: return "统计"
        case .backup: return "本地备份与导出"
        case .appearance: return "外观与显示"
        case .notifications: return "通知"
        case .about: return "关于"
        }
    }
    var icon: String {
        switch self {
        case .account: return "person.crop.circle.fill"
        case .ai: return "sparkles"
        case .sync: return "icloud.fill"
        case .importSources: return "square.and.arrow.down.fill"
        case .stats: return "chart.bar.xaxis"
        case .backup: return "externaldrive.fill"
        case .appearance: return "paintpalette.fill"
        case .notifications: return "bell.fill"
        case .about: return "info.circle.fill"
        }
    }
    var tint: Color {
        switch self {
        case .account: return Color(hex: 0x3AA0FF)
        case .ai: return Color(hex: 0xA56BFF)
        case .sync: return Color(hex: 0x3AA0FF)
        case .importSources: return Color(hex: 0xFF5E7E)
        case .stats: return Color(hex: 0x8E5BD6)
        case .backup: return Color(hex: 0x4BD08B)
        case .appearance: return IOSColors.selectedOrange
        case .notifications: return Color(hex: 0xFFB020)
        case .about: return Color(hex: 0x8E5BD6)
        }
    }
}

struct IOSSettingsSidebarGroup: Identifiable, Equatable {
    let title: String
    let sections: [IOSSettingsSection]
    var id: String { title }
}

/// iPad 设置的导航规则：左栏分组、默认选中、启动预置。
enum IOSPadSettingsNav {
    static let groups: [IOSSettingsSidebarGroup] = [
        IOSSettingsSidebarGroup(title: "账号", sections: [.account]),
        IOSSettingsSidebarGroup(title: "智能体", sections: [.ai]),
        IOSSettingsSidebarGroup(title: "数据与同步", sections: [.sync, .importSources, .stats, .backup]),
        IOSSettingsSidebarGroup(title: "偏好", sections: [.appearance, .notifications]),
        IOSSettingsSidebarGroup(title: "更多", sections: [.about]),
    ]
    static let defaultSection: IOSSettingsSection = .account
    /// iPad 的宽窗口用全屏设置；紧凑窗口（含 Split View 窄栏）沿用 sheet。
    static func usesFullScreen(_ mode: IOSLayoutMode) -> Bool { mode.isPad }
    /// Debug 预置：BIANDAN_IOS_SHEET=settings-xxx 打开时的初始分区。
    static func section(forLaunch launch: String?) -> IOSSettingsSection {
        guard let launch else { return defaultSection }
        if launch.hasPrefix("settings-import") { return .importSources }
        if launch.hasPrefix("settings-stats") { return .stats }
        if launch.hasPrefix("settings-ai") { return .ai }
        switch launch {
        case "settings-sync": return .sync
        case "settings-backup": return .backup
        case "settings-appearance": return .appearance
        case "settings-notifications": return .notifications
        case "settings-about": return .about
        default: return defaultSection
        }
    }
}

// MARK: - 环境值与页面容器

private struct IOSSettingsEmbeddedKey: EnvironmentKey { static let defaultValue = false }
private struct IOSSettingsCloseKey: EnvironmentKey { static let defaultValue: () -> Void = {} }
extension EnvironmentValues {
    /// 在 iPad 全屏设置的右栏里：二级页不再自带 NavigationStack 和「完成」。
    var iosSettingsEmbedded: Bool {
        get { self[IOSSettingsEmbeddedKey.self] }
        set { self[IOSSettingsEmbeddedKey.self] = newValue }
    }
    var iosSettingsClose: () -> Void {
        get { self[IOSSettingsCloseKey.self] }
        set { self[IOSSettingsCloseKey.self] = newValue }
    }
}

/// 设置二级页的外壳：单独弹出时自带导航栈和「完成」；嵌在 iPad 设置右栏时只加标题，「完成」关闭整个设置。
struct IOSSettingsPage<Content: View>: View {
    @Environment(\.iosSettingsEmbedded) private var embedded
    @Environment(\.iosSettingsClose) private var close
    @Environment(\.dismiss) private var dismiss
    let title: String
    @ViewBuilder var content: Content
    var body: some View {
        if embedded {
            content
                .navigationTitle(title)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { close() } } }
        } else {
            NavigationStack {
                content
                    .navigationTitle(title)
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { dismiss() } } }
            }
            .tint(Theme.accent)
        }
    }
}

// MARK: - iPad 全屏设置

/// iPad 全屏设置：左栏分区列表，右栏详情（类似 iPadOS 系统设置）。二级页在右栏内导航，「完成」关闭整个设置。
struct IOSPadSettingsView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var selection: IOSSettingsSection? = IOSPadSettingsNav.section(forLaunch: IOSLaunchSheet.current)
    @State private var visibility: NavigationSplitViewVisibility = .all
    @State private var confirmClear = false
    @State private var confirmSignOut = false
    @State private var testing = false
    @State private var showOpenSettings = false
    @AppStorage(IOSTimelinePrefs.Page.list.key) private var timelineList = true
    @AppStorage(IOSTimelinePrefs.Page.calendar.key) private var timelineCalendar = true
    @AppStorage(IOSTimelinePrefs.Page.quadrant.key) private var timelineQuadrant = true
    @AppStorage(IOSFabPlacement.storageKey) private var fabStored = ""

    private func spec(_ capability: IOSSettingsCapability) -> IOSSettingsRowSpec {
        IOSSettingsCatalog.allRows.first { $0.capability == capability }!
    }

    var body: some View {
        NavigationSplitView(columnVisibility: $visibility) {
            sidebar
        } detail: {
            NavigationStack {
                page(selection ?? IOSPadSettingsNav.defaultSection)
                    .id(selection)
            }
        }
        .navigationSplitViewStyle(.balanced)
        .environment(\.iosSettingsEmbedded, true)
        .environment(\.iosSettingsClose) { dismiss() }
        .tint(Theme.accent)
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
        }
    }

    // MARK: 左栏

    private var sidebar: some View {
        List(selection: $selection) {
            ForEach(IOSPadSettingsNav.groups) { group in
                Section(group.title) {
                    ForEach(group.sections) { section in sidebarRow(section) }
                }
            }
        }
        .scrollContentBackground(.hidden)
        .iosBackground()
        .navigationTitle("设置")
        .navigationSplitViewColumnWidth(min: 280, ideal: 320, max: 360)
    }

    private func sidebarRow(_ section: IOSSettingsSection) -> some View {
        Label {
            Text(section.title).foregroundStyle(Theme.text)
        } icon: {
            Image(systemName: section.icon).font(.system(size: 14, weight: .semibold)).foregroundStyle(.white)
                .frame(width: 28, height: 28).background(section.tint, in: RoundedRectangle(cornerRadius: 7))
        }
        .tag(section)
        .listRowBackground(selection == section ? IOSColors.selectedOrange.opacity(0.18) : Color.white.opacity(0.55))
    }

    // MARK: 右栏

    @ViewBuilder private func page(_ section: IOSSettingsSection) -> some View {
        switch section {
        case .account: accountPage
        case .ai: IOSAISettingsSheet()
        case .sync: IOSSyncSettingsSheet()
        case .importSources: IOSImportHubView()
        case .stats: IOSStatsView(initialSubject: IOSLaunchSheet.current == "settings-stats-ai" ? .ai : .tasks)
        case .backup: IOSBackupSettingsSheet()
        case .appearance: appearancePage
        case .notifications: notificationsPage
        case .about: aboutPage
        }
    }

    private func cardPage(_ title: String, @ViewBuilder _ content: () -> some View) -> some View {
        IOSSettingsPage(title: title) {
            ScrollView {
                VStack(spacing: 20) { content() }
                    .frame(maxWidth: 640)
                    .padding(.horizontal, 20).padding(.top, 8).padding(.bottom, 28)
                    .frame(maxWidth: .infinity)
            }
            .iosBackground()
        }
    }

    private var accountPage: some View {
        cardPage("账号") {
            VStack(spacing: 10) {
                AccountAvatar(profile: model.profile, size: 88)
                Text(model.profile.displayName).font(.title2.weight(.semibold)).foregroundStyle(Theme.text)
            }
            .frame(maxWidth: .infinity).padding(.vertical, 8)
            IOSSettingsCard(title: "登录状态") {
                IOSSettingsRow(spec: spec(.signOut)) { confirmSignOut = true }
                IOSSettingsDivider()
                IOSSettingsRow(spec: spec(.clearLocalData), chevron: true) { confirmClear = true }
            }
        }
    }

    private var appearancePage: some View {
        @Bindable var model = model
        return cardPage("外观与显示") {
            IOSSettingsCard(title: "日历与列表") {
                IOSSettingsRow(spec: spec(.weekStart)) {
                    Picker("", selection: $model.weekStart) {
                        Text("周日").tag(0)
                        Text("周一").tag(1)
                    }.pickerStyle(.segmented).frame(width: 140).labelsHidden()
                }
                IOSSettingsDivider()
                IOSSettingsRow(spec: spec(.chinaMakeup)) { Toggle("", isOn: $model.chinaMakeup).labelsHidden() }
                IOSSettingsDivider()
                IOSSettingsRow(spec: spec(.showCompleted)) { Toggle("", isOn: $model.showCompletedInList).labelsHidden() }
            }
            IOSSettingsCard(title: "时光轴") {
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
            }
            IOSMotionSettingsCard()
        }
    }

    private var notificationsPage: some View {
        @Bindable var model = model
        return cardPage("通知") {
            IOSSettingsCard(title: "提醒") {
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
                if let notice = model.reminderNotice {
                    Text(notice).font(.footnote).foregroundStyle(Theme.subtext)
                        .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 14).padding(.bottom, 10)
                }
            }
        }
    }

    private var aboutPage: some View {
        cardPage("关于") {
            IOSSettingsCard(title: "便单") {
                IOSSettingsRow(spec: spec(.appVersion),
                               detail: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "")
            }
            Text(IOSSettingsCatalog.mcpFootnote)
                .font(.footnote).foregroundStyle(Theme.subtext)
                .frame(maxWidth: .infinity, alignment: .leading).padding(.leading, 6).padding(.top, -12)
        }
    }
}
