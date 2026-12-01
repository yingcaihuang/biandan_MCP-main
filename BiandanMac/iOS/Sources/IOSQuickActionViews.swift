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

// MARK: - 行内图标
/// 行内图标弹出的选择块种类。
enum IOSRowPicker: Hashable {
    case reschedule, list, quadrant, pomodoro
    #if DEBUG
    init?(launch: String?) {
        switch launch {
        case "row-date": self = .reschedule
        case "row-list": self = .list
        case "row-quadrant": self = .quadrant
        case "row-pomodoro": self = .pomodoro
        default: return nil
        }
    }
    #endif
}
/// 待办行底部的快捷图标：改期、移到分类、收藏、移到象限、番茄钟、删除、更多。
/// 可见 28pt，点击区 44pt；宽度不够时按 `IOSQuickActionRules.inlineLayout` 收进「更多」面板。
struct IOSRowActionBar: View {
    @Environment(AppModel.self) private var model
    @Environment(\.iosQuickActionRunner) private var makeRunner
    @Environment(\.iosShowQuickPanel) private var showPanel
    @Environment(\.iosStartPomodoro) private var startPomodoro
    @Environment(\.iosShowPomodoroPanel) private var showPomodoroPanel
    let item: OccurrenceItem
    @State private var barWidth: CGFloat = 400
    @State private var picker: IOSRowPicker?
    @State private var showAddList = false
    private var hasDate: Bool { !item.task.undated }
    var body: some View {
        let layout = IOSQuickActionRules.inlineLayout(item: item, availableWidth: barWidth,
                                                      signedIn: model.authState == .signedIn)
        HStack(spacing: 0) {
            Spacer(minLength: 0)
            ForEach(layout.visible, id: \.self) { action in
                icon(action)
                    .padding(.leading, action == .delete ? layout.deleteGap : 0)
            }
        }
        .buttonStyle(.plain)
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { barWidth = $0 }
        .sheet(isPresented: $showAddList) {
            IOSAddListSheet()
                .environment(model)
                .iosFormSheetSizing()
        }
        .task {
            #if DEBUG
            // 仅 Debug：BIANDAN_IOS_SHEET=row-pomodoro|row-date|row-list|row-quadrant 时，目标行（BIANDAN_IOS_ROW，默认第一个出现的行）自动打开对应选择块。
            if let kind = IOSRowPicker(launch: IOSLaunchSheet.current), IOSRowPickerPreset.claim(item.id) {
                try? await Task.sleep(for: .seconds(1.2))
                picker = kind
            }
            #endif
        }
    }
    @ViewBuilder private func icon(_ action: IOSInlineAction) -> some View {
        switch action {
        case .reschedule: rescheduleMenu
        case .list: listMenu
        case .star:
            Button { run(.toggleStar) } label: {
                glyph(item.task.collected ? "star.fill" : "star",
                      tint: item.task.collected ? IOSColors.selectedOrange : Theme.subtext)
            }
            .accessibilityLabel(IOSQuickActionRules.starTitle(item))
        case .quadrant: quadrantMenu
        case .pomodoro: pomodoroIcon
        case .delete:
            Button { run(.delete) } label: { glyph("trash", tint: Theme.overdue) }
                .accessibilityLabel("删除")
        case .more:
            Button { showPanel() } label: { glyph("ellipsis", tint: Theme.subtext) }
                .accessibilityLabel("更多操作")
        }
    }
    private var rescheduleMenu: some View {
        pickerButton(.reschedule, "calendar", tint: hasDate ? IOSColors.selectedOrange : Theme.subtext, label: "改期") {
            IOSReschedulePicker(item: item) { pick($0) }
        }
    }
    private var listMenu: some View {
        pickerButton(.list, "folder", tint: Theme.subtext, label: "移到分类") {
            IOSListPicker(item: item, onRun: { pick($0) }, onNewList: {
                picker = nil
                later { showAddList = true }
            })
        }
    }
    private var quadrantMenu: some View {
        pickerButton(.quadrant, "square.grid.2x2.fill", tint: item.task.quadrant.tint,
                     label: IOSQuickActionRules.quadrantAccessibilityLabel(item)) {
            IOSQuadrantPicker(item: item) { pick($0) }
        }
    }
    /// 番茄钟：三种状态都打开选择块（可开始 / 本项进行中 / 被其他事项占用），守卫规则不变。
    private var pomodoroIcon: some View {
        let here = IOSPomodoroStartGuard.decide(session: model.pomodoro, target: item, now: Date()) == .showCurrent
        return pickerButton(.pomodoro, "timer", tint: here ? IOSColors.selectedOrange : Theme.subtext, label: "番茄钟",
                            hint: here ? "打开选择块，可打开控制面板" : nil) {
            IOSPomodoroPicker(item: item, onStart: { minutes in
                picker = nil
                IOSHaptics.impact(.light)
                later { startPomodoro(minutes, item, item.id) }
            }, onOpenPanel: {
                picker = nil
                later { showPomodoroPanel() }
            })
        }
    }
    /// 小图标 + 锚定在它上面的 popover 选择块（iPhone 上也不变成 sheet）。
    private func pickerButton<Content: View>(_ kind: IOSRowPicker, _ symbol: String, tint: Color, label: String,
                                             hint: String? = nil,
                                             @ViewBuilder content: @escaping () -> Content) -> some View {
        Button { picker = kind } label: { glyph(symbol, tint: tint) }
            .accessibilityLabel(label)
            .accessibilityHint(hint ?? "")
            .popover(isPresented: Binding(get: { picker == kind }, set: { if !$0, picker == kind { picker = nil } })) {
                content().environment(model)
            }
    }
    /// 选中：执行动作，成功后收起并给轻触感；失败时留在选择块里，由里面的 `iosOperationAlert` 提示。
    private func pick(_ action: IOSQuickAction?) {
        guard let action else { picker = nil; return }
        let runner = makeRunner(model)
        let item = item
        Task { @MainActor in
            await runner.perform(action, on: item)
            if model.operationError == nil {
                IOSHaptics.impact(.light)
                picker = nil
            }
        }
    }
    /// 等 popover 收起后再弹下一层界面（sheet / 提示 不能叠在 popover 上）。
    private func later(_ work: @escaping @MainActor () -> Void) {
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(450))
            work()
        }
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
/// 「更多」面板中间一次只显示一个区，用顶部分段切换（纯数据，便于测试）。
enum IOSQuickPanelTab: String, CaseIterable, Identifiable {
    case reschedule, quadrant, list, pomodoro

    var id: String { rawValue }

    var title: String {
        switch self {
        case .reschedule: return "改期"
        case .quadrant: return "象限"
        case .list: return "分类"
        case .pomodoro: return "番茄钟"
        }
    }

    static let storageKey = "biandan.ios.quickPanelTab"

    /// 不能开番茄钟（已完成、没登录）时不显示「番茄钟」。
    static func available(canPomodoro: Bool) -> [IOSQuickPanelTab] {
        canPomodoro ? allCases : allCases.filter { $0 != .pomodoro }
    }

    /// 上次停在哪个区就打开哪个；那个区这次不可用时回到「改期」。
    static func resolve(_ raw: String, available: [IOSQuickPanelTab]) -> IOSQuickPanelTab {
        guard let tab = IOSQuickPanelTab(rawValue: raw), available.contains(tab) else { return .reschedule }
        return tab
    }
}

struct IOSQuickActionPanel: View {
    @Environment(AppModel.self) private var model
    @Environment(\.iosQuickActionRunner) private var makeRunner
    @Environment(\.iosOpenRepeat) private var openRepeat
    @Environment(\.iosStartPomodoro) private var startPomodoro
    let item: OccurrenceItem
    let dismiss: () -> Void
    @State private var showAddList = false
    /// 记住上次停在哪个区。
    @AppStorage(IOSQuickPanelTab.storageKey) private var tabRaw = IOSQuickPanelTab.reschedule.rawValue

    private var current: OccurrenceItem { model.snapshot.item(occurrenceID: item.id) ?? item }

    var body: some View {
        let item = current
        let tabs = IOSQuickPanelTab.available(canPomodoro: IOSQuickActionRules.canPomodoro(item) && model.authState == .signedIn)
        let tab = IOSQuickPanelTab.resolve(tabRaw, available: tabs)
        // 以前改期、象限、分类、番茄钟四个区从上往下排，面板很长要滚动，滚动又会和滑杆、象限面板的拖动抢手势。
        // 现在中间一次只显示一个区，顶部分段切换；内容放得下时不滚动（scrollBounceBehavior），手势不冲突。
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                header(item)
                statusRow(item)
                Picker("", selection: Binding(get: { tab }, set: { tabRaw = $0.rawValue })) {
                    ForEach(tabs) { Text($0.title).tag($0) }
                }
                .pickerStyle(.segmented)
                .labelsHidden()
                Group {
                    switch tab {
                    case .reschedule: rescheduleSection(item)
                    case .quadrant: quadrantSection(item)
                    case .list: listSection(item)
                    case .pomodoro: pomodoroSection
                    }
                }
                .id(tab)
                .motionTransition(.opacity)
                bottomRow(item)
            }
            .padding(16)
            .motionAnimation(.easeOut(0.15), value: tab)
        }
        .scrollBounceBehavior(.basedOnSize)
        .background(Theme.background.ignoresSafeArea())
        .iosBackground()
        .iosOperationAlert()
        // 四个区里最高的（番茄钟、改期）也放得下，不用滚动；需要时还能拉到全屏。
        .presentationDetents([.height(540), .large])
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
        section(IOSQuickActionRules.rescheduleHeader(item)) {
            IOSRescheduleSlider(
                options: IOSQuickActionRules.rescheduleOptions(item, today: model.today),
                canClear: IOSQuickActionRules.canClearDate(item),
                onPick: { if let action = IOSQuickActionRules.rescheduleChoice(item, $0) { run(action) } else { dismiss() } },
                onClear: { run(.clearDate) },
                onCustom: { run(.reschedule($0)) },
                customStart: item.occurrence.startDate ?? model.today)
        }
    }
    private func quadrantSection(_ item: OccurrenceItem) -> some View {
        // 分段已经写了「象限」，这里不再放小标题。
        Group {
            IOSQuadrantChooser(current: item.task.quadrant, padHeight: 160) { quadrant in
                if let action = IOSQuickActionRules.quadrantChoice(item, selecting: quadrant) { run(action) } else { dismiss() }
            }
        }
    }
    private func listSection(_ item: OccurrenceItem) -> some View {
        // 和待办行的分类图标同一个色点星云胶囊。
        IOSListChooser(current: item.task.id3, onNewList: { showAddList = true }) { id in
            if id == item.task.id3 { dismiss() } else { run(.list(id)) }
        }
    }

    private var pomodoroSection: some View {
        // 和待办行的番茄钟图标、「番茄钟」页同一个暖色粒子滑杆。
        IOSPomodoroSliderStart { run(.pomodoro(minutes: $0)) }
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
            // 先收起面板，再由根视图判定并弹出提示（弹层不能叠在面板上）。
            guard IOSQuickActionRules.canPomodoro(item) else { return }
            let start = startPomodoro
            close()
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(450))
                start(minutes, item, item.id)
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

    /// 是否挂 swipeActions。
    var usesSwipeActions: Bool { self == .full }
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
        } else {
            // 四象限要拖动换象限：按住直接开始拖动，不能再挂 contextMenu（会先弹菜单，拖不起来）。
            base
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
enum IOSRowPickerPreset {
    private static var claimedID: String?
    /// 指定了 BIANDAN_IOS_ROW 就只认那一行；否则第一个出现的行。
    @MainActor static func claim(_ id: String) -> Bool {
        if let target = ProcessInfo.processInfo.environment["BIANDAN_IOS_ROW"] { return id == target }
        if claimedID == nil { claimedID = id }
        return claimedID == id
    }
}
enum IOSQuickPanelPreset {
    private static var claimedID: String?
    /// 第一个出现的行记下自己的 id；该行被重建时仍可再次打开。
    @MainActor static func claim(_ id: String) -> Bool {
        if claimedID == nil { claimedID = id }
        return claimedID == id
    }
}
#endif
