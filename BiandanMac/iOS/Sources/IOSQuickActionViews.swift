import SwiftUI

// MARK: - 环境：打开快捷操作面板

private struct IOSShowQuickPanelKey: EnvironmentKey {
    static let defaultValue: () -> Void = {}
}

extension EnvironmentValues {
    /// 由 `iosQuickActions` 修饰器注入；行内的「更多」按钮调用它打开面板。
    var iosShowQuickPanel: () -> Void {
        get { self[IOSShowQuickPanelKey.self] }
        set { self[IOSShowQuickPanelKey.self] = newValue }
    }
}

// MARK: - 行内 4 个图标

/// 待办行底部的快捷图标：改期、移到分类、收藏、更多。可见 28pt，点击区 44pt。
struct IOSRowActionBar: View {
    @Environment(AppModel.self) private var model
    @Environment(\.iosQuickActionRunner) private var makeRunner
    @Environment(\.iosShowQuickPanel) private var showPanel
    let item: OccurrenceItem

    private var hasDate: Bool { !item.task.undated }

    var body: some View {
        HStack(spacing: 0) {
            Spacer(minLength: 0)
            Menu {
                ForEach(IOSQuickActionRules.rescheduleChoices(item, today: model.today), id: \.date) { choice in
                    Button(choice.title) { run(.reschedule(choice.date)) }
                }
                if IOSQuickActionRules.canClearDate(item) {
                    Button("无日期", role: .destructive) { run(.clearDate) }
                }
            } label: {
                glyph("calendar", tint: hasDate ? IOSColors.selectedOrange : Theme.subtext)
            }
            .accessibilityLabel("改期")
            Menu {
                ForEach(model.snapshot.lists, id: \.id) { list in
                    Button {
                        run(.list(list.id))
                    } label: {
                        if list.id == item.task.id3 {
                            Label(list.displayName, systemImage: "checkmark")
                        } else {
                            Text(list.displayName)
                        }
                    }
                }
            } label: {
                glyph("folder", tint: Theme.subtext)
            }
            .accessibilityLabel("移到分类")
            Button { run(.toggleStar) } label: {
                glyph(item.task.collected ? "star.fill" : "star",
                      tint: item.task.collected ? IOSColors.selectedOrange : Theme.subtext)
            }
            .accessibilityLabel(IOSQuickActionRules.starTitle(item))
            Button { showPanel() } label: {
                glyph("ellipsis", tint: Theme.subtext)
            }
            .accessibilityLabel("更多操作")
        }
        .buttonStyle(.plain)
        .menuStyle(.button)
    }

    private func glyph(_ name: String, tint: Color) -> some View {
        Image(systemName: name)
            .font(.system(size: 14, weight: .semibold))
            .foregroundStyle(tint)
            .frame(width: 28, height: 28)
            .background(Color.white.opacity(0.6), in: Circle())
            .frame(width: 44, height: 44)
            .contentShape(Rectangle())
    }

    private func run(_ action: IOSQuickAction) {
        let runner = makeRunner(model)
        Task { await runner.perform(action, on: item) }
    }
}

// MARK: - 面板

/// 快捷操作面板：iPhone 为半屏 sheet，iPad 为 popover。
struct IOSQuickActionPanel: View {
    @Environment(AppModel.self) private var model
    @Environment(\.iosQuickActionRunner) private var makeRunner
    @Environment(\.iosOpenRepeat) private var openRepeat
    @Environment(\.iosToast) private var toast
    let item: OccurrenceItem
    let dismiss: () -> Void
    @State private var showAddList = false

    private var current: OccurrenceItem { model.snapshot.item(occurrenceID: item.id) ?? item }

    var body: some View {
        let item = current
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                header(item)
                statusRow(item)
                rescheduleSection(item)
                quadrantSection(item)
                listSection(item)
                if IOSQuickActionRules.canPomodoro(item), model.authState == .signedIn {
                    pomodoroSection
                }
                bottomRow(item)
            }
            .padding(16)
        }
        .background(Theme.background.ignoresSafeArea())
        .iosBackground()
        .iosOperationAlert()
        .presentationDetents([.medium, .large])
        .presentationCompactAdaptation(.sheet)
        .sheet(isPresented: $showAddList) {
            IOSAddListSheet()
                .environment(model)
                .iosFormSheetSizing()
        }
        .frame(minWidth: 320, idealWidth: 360)
    }

    // MARK: 版块

    private func header(_ item: OccurrenceItem) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(item.task.taskTitle.isEmpty ? "（无标题）" : item.task.taskTitle)
                .font(.system(size: 18, weight: .bold))
                .foregroundStyle(Theme.text)
                .lineLimit(2)
            Text(IOSQuickActionRules.summary(item, today: model.today) + (item.task.isRepeating ? " · 重复" : ""))
                .font(.system(size: 13))
                .foregroundStyle(Theme.subtext)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func statusRow(_ item: OccurrenceItem) -> some View {
        HStack(spacing: 10) {
            ForEach(IOSQuickActionRules.availableStatusActions(item), id: \.self) { action in
                let primary = action != .abandon
                Button { run(action) } label: {
                    Text(statusTitle(action, item))
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(primary ? Color.white : Theme.text)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(primary ? IOSColors.selectedOrange : Color.white.opacity(0.7),
                                    in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func statusTitle(_ action: IOSQuickAction, _ item: OccurrenceItem) -> String {
        let base = IOSQuickActionRules.statusTitle(action)
        return item.task.isRepeating && (action == .complete || action == .abandon) ? base + "本次" : base
    }

    private func rescheduleSection(_ item: OccurrenceItem) -> some View {
        let choices = IOSQuickActionRules.rescheduleChoices(item, today: model.today)
        return section(IOSQuickActionRules.rescheduleHeader(item)) {
            HStack(spacing: 8) {
                ForEach(choices, id: \.date) { choice in
                    chip(choice.title, systemImage: "calendar") { run(.reschedule(choice.date)) }
                }
                if IOSQuickActionRules.canClearDate(item) {
                    chip("无日期", systemImage: "calendar.badge.minus") { run(.clearDate) }
                }
            }
        }
    }

    private func quadrantSection(_ item: OccurrenceItem) -> some View {
        section("移到象限") {
            LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                ForEach(Quadrant.allCases, id: \.self) { quadrant in
                    Button { run(.quadrant(quadrant)) } label: {
                        HStack(spacing: 4) {
                            Text(quadrant.title)
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(quadrant.titleColor)
                                .lineLimit(1)
                                .minimumScaleFactor(0.8)
                            if item.task.quadrant == quadrant {
                                Image(systemName: "checkmark").font(.system(size: 11, weight: .bold))
                                    .foregroundStyle(quadrant.tint)
                            }
                        }
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(quadrant.fill, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .stroke(quadrant.tint, lineWidth: item.task.quadrant == quadrant ? 1.5 : 0))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("移到" + quadrant.title)
                }
            }
        }
    }

    private func listSection(_ item: OccurrenceItem) -> some View {
        section("移到分类") {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 100), spacing: 8)], spacing: 8) {
                ForEach(model.snapshot.lists, id: \.id) { list in
                    Button { run(.list(list.id)) } label: {
                        HStack(spacing: 6) {
                            Circle().fill(list.swatch).frame(width: 10, height: 10)
                            Text(list.displayName).font(.system(size: 13)).foregroundStyle(Theme.text).lineLimit(1)
                            Spacer(minLength: 0)
                            if list.id == item.task.id3 {
                                Image(systemName: "checkmark").font(.system(size: 11, weight: .bold))
                                    .foregroundStyle(IOSColors.selectedOrange)
                            }
                        }
                        .padding(.horizontal, 10)
                        .frame(minHeight: 40)
                        .background(Color.white.opacity(0.7), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
                Button { showAddList = true } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "plus").font(.system(size: 11, weight: .bold))
                        Text("新建分类…").font(.system(size: 13))
                    }
                    .foregroundStyle(IOSColors.selectedOrange)
                    .frame(maxWidth: .infinity, minHeight: 40)
                    .background(Color.white.opacity(0.7), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                .buttonStyle(.plain)
            }
        }
    }

    private var pomodoroSection: some View {
        section("番茄钟") {
            HStack(spacing: 8) {
                ForEach(PomodoroSession.presets, id: \.self) { minutes in
                    chip("\(minutes) 分钟", systemImage: "timer") { run(.pomodoro(minutes: minutes)) }
                }
            }
        }
    }

    private func bottomRow(_ item: OccurrenceItem) -> some View {
        HStack(spacing: 8) {
            toolButton(item.task.collected ? "star.fill" : "star", IOSQuickActionRules.starTitle(item),
                       tint: IOSColors.selectedOrange) { run(.toggleStar) }
            toolButton("repeat", "重复规则", tint: Theme.text) { run(.openRepeat) }
            toolButton("doc.on.doc", "复制标题", tint: Theme.text) { run(.copyTitle) }
            toolButton("trash", "删除", tint: Theme.overdue) { run(.delete) }
        }
    }

    // MARK: 小件

    private func section<Content: View>(_ title: String, @ViewBuilder _ content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title).font(.system(size: 13, weight: .semibold)).foregroundStyle(Theme.subtext)
            content()
        }
    }

    private func chip(_ title: String, systemImage: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 4) {
                Image(systemName: systemImage).font(.system(size: 12))
                Text(title).font(.system(size: 13, weight: .medium)).lineLimit(1)
            }
            .foregroundStyle(Theme.text)
            .frame(maxWidth: .infinity, minHeight: 44)
            .background(Color.white.opacity(0.7), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private func toolButton(_ icon: String, _ title: String, tint: Color, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Image(systemName: icon).font(.system(size: 17, weight: .semibold))
                Text(title).font(.system(size: 11)).lineLimit(1)
            }
            .foregroundStyle(tint)
            .frame(maxWidth: .infinity, minHeight: 56)
            .background(Color.white.opacity(0.7), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title)
    }

    // MARK: 执行

    /// 执行后关闭面板；失败时保留面板，由 `.iosOperationAlert()` 提示。
    /// 删除和重复规则要在面板收起后再弹出下一层界面。
    private func run(_ action: IOSQuickAction) {
        let runner = makeRunner(model)
        let item = current
        let model = model
        let close = dismiss
        let openRepeat = openRepeat
        switch action {
        case .delete, .openRepeat:
            close()
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(450))
                if action == .openRepeat { openRepeat(item) } else { await runner.perform(action, on: item) }
            }
        case .pomodoro(let minutes):
            let toast = toast
            Task { @MainActor in
                await runner.perform(action, on: item)
                guard model.operationError == nil else { return }
                close()
                if model.pomodoro != nil {
                    IOSHaptics.impact(.medium)
                    toast?.show("已开始 \(minutes) 分钟专注：\(item.task.taskTitle)")
                }
            }
        default:
            Task { @MainActor in
                await runner.perform(action, on: item)
                if model.operationError == nil { close() }
            }
        }
    }
}

// MARK: - 修饰器

enum IOSQuickActionMode {
    /// 行内图标 + 左右滑 + 面板（List 里的行）。
    case full
    /// 四象限里的窄行：长按留给拖动，不挂长按菜单；快捷操作靠行尾的「…」按钮打开面板。
    case longPressOnly
    /// 宽屏卡片网格：行内图标 + 长按菜单 + 面板，没有左右滑（滑动只在 List 里生效）。
    case noSwipe

    /// 是否挂 swipeActions。
    var usesSwipeActions: Bool { self == .full }
    /// 是否挂长按菜单（contextMenu）。
    var usesContextMenu: Bool { self == .noSwipe }
}

extension View {
    func iosQuickActions(_ item: OccurrenceItem, mode: IOSQuickActionMode = .full) -> some View {
        modifier(IOSQuickActionsModifier(item: item, mode: mode))
    }
}

private struct IOSQuickActionsModifier: ViewModifier {
    @Environment(AppModel.self) private var model
    @Environment(\.iosQuickActionRunner) private var makeRunner
    let item: OccurrenceItem
    let mode: IOSQuickActionMode
    @State private var showPanel = false

    func body(content: Content) -> some View {
        let base = content
            .environment(\.iosShowQuickPanel) { showPanel = true }
            .popover(isPresented: $showPanel) {
                IOSQuickActionPanel(item: item) { showPanel = false }
                    .environment(model)
            }
            .task {
                #if DEBUG
                // 仅 Debug：BIANDAN_IOS_SHEET=quick-panel 时，第一个出现的行自动打开快捷操作面板（截图用）。
                if mode != .longPressOnly, IOSLaunchSheet.current == "quick-panel", IOSQuickPanelPreset.claim(item.id) {
                    try? await Task.sleep(for: .seconds(1))
                    showPanel = true
                }
                #endif
            }
        if mode.usesSwipeActions {
            base
                .swipeActions(edge: .leading, allowsFullSwipe: true) {
                    ForEach(IOSQuickActionRules.swipeLeading(item), id: \.self) { swipeButton($0) }
                }
                .swipeActions(edge: .trailing, allowsFullSwipe: false) {
                    ForEach(IOSQuickActionRules.swipeTrailing(item), id: \.self) { swipeButton($0) }
                }
        } else if mode == .longPressOnly {
            // 四象限要拖动换象限：按住直接开始拖动，不能再挂 contextMenu（会先弹菜单，拖不起来）。
            base
        } else {
            base.contextMenu {
                Button { showPanel = true } label: { Label("更多操作…", systemImage: "ellipsis.circle") }
                ForEach(IOSQuickActionRules.availableStatusActions(item), id: \.self) { action in
                    Button { run(action) } label: { Label(title(action), systemImage: icon(action)) }
                }
                Button { run(.toggleStar) } label: { Label(title(.toggleStar), systemImage: icon(.toggleStar)) }
                Button(role: .destructive) { run(.delete) } label: { Label("删除", systemImage: "trash") }
            }
        }
    }

    @ViewBuilder
    private func swipeButton(_ button: IOSSwipeButton) -> some View {
        switch button {
        case .more:
            Button { showPanel = true } label: { Label("更多", systemImage: "ellipsis") }
                .tint(.gray)
        case .action(let action):
            Button { run(action) } label: { Label(title(action), systemImage: icon(action)) }
                .tint(tint(action))
        }
    }

    private func run(_ action: IOSQuickAction) {
        let runner = makeRunner(model)
        let item = item
        Task { await runner.perform(action, on: item) }
    }

    private func title(_ action: IOSQuickAction) -> String {
        switch action {
        case .delete: return "删除"
        case .toggleStar: return IOSQuickActionRules.starTitle(item)
        default: return IOSQuickActionRules.statusTitle(action)
        }
    }

    private func icon(_ action: IOSQuickAction) -> String {
        switch action {
        case .complete: return "checkmark.circle"
        case .reopen: return "arrow.uturn.backward.circle"
        case .restore: return "arrow.counterclockwise.circle"
        case .abandon: return "xmark.circle"
        case .delete: return "trash"
        case .toggleStar: return item.task.collected ? "star.slash" : "star"
        default: return "ellipsis"
        }
    }

    private func tint(_ action: IOSQuickAction) -> Color {
        switch action {
        case .complete, .reopen, .restore: return .green
        case .abandon: return .gray
        case .delete: return .red
        case .toggleStar: return IOSColors.selectedOrange
        default: return .gray
        }
    }
}

/// 行尾的「…」：打开该行的快捷操作面板（四象限用，替代会和拖动冲突的长按菜单）。
struct IOSRowMoreButton: View {
    @Environment(\.iosShowQuickPanel) private var showPanel
    var size: CGFloat = 24
    var body: some View {
        Button { showPanel() } label: {
            Image(systemName: "ellipsis")
                .font(.system(size: size * 0.5, weight: .bold))
                .foregroundStyle(Theme.subtext)
                .frame(width: size, height: size)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("更多操作")
    }
}

#if DEBUG
enum IOSQuickPanelPreset {
    private static var claimedID: String?
    /// 第一个出现的行记下自己的 id；该行被重建时仍可再次打开。
    @MainActor static func claim(_ id: String) -> Bool {
        if claimedID == nil { claimedID = id }
        return claimedID == id
    }
}
#endif
