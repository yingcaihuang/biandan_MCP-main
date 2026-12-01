import SwiftUI

/// 设置行对应的 AppModel 能力。每一行都必须落在这里，没有对应能力的入口（VIP、头像框、小艺、语言）不出现。
enum IOSSettingsCapability: String, CaseIterable {
    case aiExtraction      // aiExtractionMode / quickAddUsesAI / aiKeyConfigured
    case cloudSync         // syncNow / syncIntervalMinutes / lastSyncedAt
    case localBackup       // backupNow / exportData
    case importSources     // IOSImportHubView：URL 订阅 / CalDAV / 系统日历 / .ics 文件
    case stats             // IOSStatsView：任务 / AI 识别 / AI 决策 / 导入同步
    case clearLocalData    // signOut(keepCache: false)
    case weekStart         // weekStart
    case chinaMakeup       // chinaMakeup
    case showCompleted     // showCompletedInList
    case reminders         // remindersEnabled / reminderNotice
    case testNotification  // IOSTestNotification.run
    case timelineList      // IOSTimelinePrefs.Page.list
    case timelineCalendar  // IOSTimelinePrefs.Page.calendar
    case timelineQuadrant  // IOSTimelinePrefs.Page.quadrant
    case fabPosition       // IOSFabPlacement：恢复悬浮「+」默认位置
    case appVersion        // Bundle 版本
    case signOut           // signOut(keepCache: true)
    case motionLevel       // MotionSettings.level（完整 / 精简 / 关闭）
    case motionCardSpring  // MotionSettings.cardSpring
    case motionCelebrate   // MotionSettings.celebrate
    case motionLiquidRing  // MotionSettings.liquidRing
    case motionPixelCat    // MotionSettings.pixelCat
    case pomodoroStyle     // MotionSettings.pomodoroDialStyle（经典 / 液体 / 星点）
}

struct IOSSettingsRowSpec: Identifiable {
    let capability: IOSSettingsCapability
    let title: String
    let icon: String
    let tint: Color
    var destructive = false
    var id: String { capability.rawValue }
}

struct IOSSettingsGroupSpec: Identifiable {
    let id: String
    let title: String
    let rows: [IOSSettingsRowSpec]
}

/// 设置页的行表（纯数据，供视图渲染和测试）。
enum IOSSettingsCatalog {
    static let groups: [IOSSettingsGroupSpec] = [
        IOSSettingsGroupSpec(id: "agent", title: "智能体", rows: [
            IOSSettingsRowSpec(capability: .aiExtraction, title: "AI 智能识别", icon: "sparkles", tint: Color(hex: 0xA56BFF)),
        ]),
        IOSSettingsGroupSpec(id: "data", title: "数据与同步", rows: [
            IOSSettingsRowSpec(capability: .cloudSync, title: "账号与云同步", icon: "icloud.fill", tint: Color(hex: 0x3AA0FF)),
            IOSSettingsRowSpec(capability: .importSources, title: "导入日程", icon: "square.and.arrow.down.fill", tint: Color(hex: 0xFF5E7E)),
            IOSSettingsRowSpec(capability: .stats, title: "统计", icon: "chart.bar.xaxis", tint: Color(hex: 0x8E5BD6)),
            IOSSettingsRowSpec(capability: .localBackup, title: "本地备份与导出", icon: "externaldrive.fill", tint: Color(hex: 0x4BD08B)),
            IOSSettingsRowSpec(capability: .clearLocalData, title: "清除本机数据", icon: "trash.fill", tint: Theme.overdue, destructive: true),
        ]),
        IOSSettingsGroupSpec(id: "display", title: "外观与显示", rows: [
            IOSSettingsRowSpec(capability: .weekStart, title: "一周开始于", icon: "calendar", tint: IOSColors.selectedOrange),
            IOSSettingsRowSpec(capability: .chinaMakeup, title: "节假日调休", icon: "flag.fill", tint: Color(hex: 0xE5484D)),
            IOSSettingsRowSpec(capability: .showCompleted, title: "列表里显示已完成", icon: "checkmark.circle.fill", tint: Color(hex: 0x4BD08B)),
            IOSSettingsRowSpec(capability: .reminders, title: "到点通知", icon: "bell.fill", tint: Color(hex: 0xFFB020)),
            IOSSettingsRowSpec(capability: .testNotification, title: "发送测试通知", icon: "bell.badge.fill", tint: .orange),
            IOSSettingsRowSpec(capability: .timelineList, title: "清单显示时光轴", icon: "chart.line.uptrend.xyaxis", tint: Color(hex: 0x3AA0FF)),
            IOSSettingsRowSpec(capability: .timelineCalendar, title: "日历显示时光轴", icon: "chart.line.uptrend.xyaxis", tint: Color(hex: 0x4BD08B)),
            IOSSettingsRowSpec(capability: .timelineQuadrant, title: "四象限显示时光轴", icon: "chart.line.uptrend.xyaxis", tint: Color(hex: 0xA56BFF)),
            IOSSettingsRowSpec(capability: .fabPosition, title: "恢复「+」默认位置", icon: "plus.circle.fill", tint: IOSColors.selectedOrange),
        ]),
        IOSSettingsGroupSpec(id: "motion", title: "动画", rows: [
            IOSSettingsRowSpec(capability: .motionLevel, title: "界面动画", icon: "wand.and.stars", tint: Color(hex: 0xFF8A3D)),
            IOSSettingsRowSpec(capability: .motionCardSpring, title: "卡片弹簧手感", icon: "hand.tap.fill", tint: Color(hex: 0x3AA0FF)),
            IOSSettingsRowSpec(capability: .motionCelebrate, title: "完成时的庆祝效果", icon: "checkmark.seal.fill", tint: Color(hex: 0x4BD08B)),
            IOSSettingsRowSpec(capability: .motionLiquidRing, title: "完成率液面", icon: "drop.fill", tint: Color(hex: 0x2FB5C8)),
            IOSSettingsRowSpec(capability: .motionPixelCat, title: "番茄钟像素小猫", icon: "cat.fill", tint: Color(hex: 0xF5A64A)),
            IOSSettingsRowSpec(capability: .pomodoroStyle, title: "倒计时样式", icon: "timer", tint: Color(hex: 0xE5483A)),
        ]),
        IOSSettingsGroupSpec(id: "about", title: "关于", rows: [
            IOSSettingsRowSpec(capability: .appVersion, title: "版本", icon: "info.circle.fill", tint: Color(hex: 0x8E5BD6)),
            IOSSettingsRowSpec(capability: .signOut, title: "退出登录", icon: "rectangle.portrait.and.arrow.right", tint: Theme.overdue, destructive: true),
        ]),
    ]
    static var allRows: [IOSSettingsRowSpec] { groups.flatMap(\.rows) }
    /// MCP 在 iOS 上被排除，只留一句说明，不是可点击的行。
    static let mcpFootnote = "MCP 仅 Mac 版提供"
}

/// 白色玻璃分组卡片。
struct IOSSettingsCard<Content: View>: View {
    var title: String?
    var glow = false
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if let title {
                Text(title).font(.footnote.weight(.semibold)).foregroundStyle(Theme.subtext).padding(.leading, 6)
            }
            VStack(spacing: 0) { content }
                .background(Color.white.opacity(0.78), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay {
                    if glow {
                        RoundedRectangle(cornerRadius: 18, style: .continuous)
                            .strokeBorder(AngularGradient(colors: IOSColors.ring, center: .center), lineWidth: 1.5)
                            .opacity(0.85)
                    }
                }
                .iosGlassCard(cornerRadius: 18)
        }
    }
}

/// 带彩色图标、标题、右侧说明和可选箭头 / 自定义尾部的一行。
struct IOSSettingsRow<Trailing: View>: View {
    let spec: IOSSettingsRowSpec
    var detail: String?
    var chevron = false
    var action: (() -> Void)?
    @ViewBuilder var trailing: Trailing
    var body: some View {
        if let action {
            Button(action: action) { rowBody }.buttonStyle(.plain)
        } else {
            rowBody
        }
    }
    private var rowBody: some View {
        HStack(spacing: 12) {
            Image(systemName: spec.icon)
                .font(.system(size: 14, weight: .semibold)).foregroundStyle(.white)
                .frame(width: 30, height: 30)
                .background(spec.tint.gradient, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            Text(spec.title).font(.body).foregroundStyle(spec.destructive ? Theme.overdue : Theme.text)
            Spacer(minLength: 8)
            if let detail { Text(detail).font(.subheadline).foregroundStyle(Theme.subtext).lineLimit(1) }
            trailing
            if chevron { Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Theme.subtext.opacity(0.6)) }
        }
        .padding(.horizontal, 14).padding(.vertical, 11)
        .frame(minHeight: 52)
        .contentShape(Rectangle())
    }
}

extension IOSSettingsRow where Trailing == EmptyView {
    init(spec: IOSSettingsRowSpec, detail: String? = nil, chevron: Bool = false, action: (() -> Void)? = nil) {
        self.init(spec: spec, detail: detail, chevron: chevron, action: action) { EmptyView() }
    }
}

struct IOSSettingsDivider: View {
    var body: some View { Divider().padding(.leading, 56) }
}
