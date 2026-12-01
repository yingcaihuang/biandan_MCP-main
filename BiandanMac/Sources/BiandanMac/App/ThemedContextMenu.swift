#if canImport(AppKit)
import AppKit
#endif
import SwiftUI

// MARK: - 主题右键菜单（替代系统 .contextMenu）
//
// 用法：view.themedContextMenu(onOpen: { 选中等 }) { close in ThemedMenuPanel { … } }
// 右键或 Control+点击时在鼠标位置弹出主题面板；左键、拖动、悬停不受影响。

/// 右键区域登记：每个 `.themedContextMenu` 在背景放一个不接收任何事件的 CatcherView，只用来登记位置。
/// 窗口层的本地事件监听收到右键 / Control+左键后，找出鼠标所在、可见、面积最小的区域交给它处理，
/// 所以卡片优先于所在的象限；没有登记的地方（如输入框）仍走系统默认行为。
#if os(macOS)
final class CatcherView: NSView {
    var onRightClick: ((CGPoint, CGSize) -> Void)?

    override var isFlipped: Bool { true }

    /// 永远不参与命中测试：左键、拖动、悬停、滚动全部交给下面的 SwiftUI 内容。
    override func hitTest(_ point: NSPoint) -> NSView? { nil }

    override func viewDidMoveToWindow() {
        super.viewDidMoveToWindow()
        if window != nil { ContextMenuRouter.register(self) }
    }
}

@MainActor
enum ContextMenuRouter {
    private struct Entry { weak var view: CatcherView? }
    private static var entries: [Entry] = []
    private static var monitor: Any?

    static func register(_ view: CatcherView) {
        entries.removeAll { $0.view == nil || $0.view === view }
        entries.append(Entry(view: view))
        installMonitor()
    }

    private static func installMonitor() {
        guard monitor == nil else { return }
        monitor = NSEvent.addLocalMonitorForEvents(matching: [.rightMouseDown, .leftMouseDown]) { event in
            if event.type == .leftMouseDown && !event.modifierFlags.contains(.control) { return event }
            let handled = MainActor.assumeIsolated {
                route(window: event.window, location: event.locationInWindow)
            }
            return handled ? nil : event
        }
    }

    /// 返回是否有区域处理了这次右键。`location` 是窗口坐标（左下角原点）。
    @discardableResult
    static func route(window: NSWindow?, location: NSPoint) -> Bool {
        guard let window, window.attachedSheet == nil else { return false }
        var best: (view: CatcherView, point: CGPoint, area: CGFloat)?
        for entry in entries {
            guard let view = entry.view, view.window === window, !view.isHiddenOrHasHiddenAncestor,
                  view.onRightClick != nil else { continue }
            let point = view.convert(location, from: nil)
            // visibleRect 在某些情况下（如离屏窗口）不会裁到自身 bounds，必须取交集。
            guard view.bounds.intersection(view.visibleRect).contains(point) else { continue }
            let area = view.bounds.width * view.bounds.height
            if best == nil || area < best!.area { best = (view, point, area) }
        }
        guard let best else { return false }
        best.view.onRightClick?(best.point, best.view.bounds.size)
        return true
    }
}

private struct RightClickCatcher: NSViewRepresentable {
    let onRightClick: (CGPoint, CGSize) -> Void

    func makeNSView(context: Context) -> CatcherView {
        let view = CatcherView()
        view.onRightClick = onRightClick
        return view
    }

    func updateNSView(_ view: CatcherView, context: Context) {
        view.onRightClick = onRightClick
    }
}

private struct ThemedContextMenuModifier<MenuContent: View>: ViewModifier {
    let onOpen: (() -> Void)?
    let menu: (@escaping () -> Void) -> MenuContent
    @State private var open = false
    @State private var anchor: UnitPoint = .center

    func body(content: Content) -> some View {
        content
            .background(RightClickCatcher { point, size in
                let width = max(size.width, 1)
                let height = max(size.height, 1)
                anchor = UnitPoint(x: min(max(point.x / width, 0), 1), y: min(max(point.y / height, 0), 1))
                onOpen?()
                open = true
            })
            .popover(isPresented: $open, attachmentAnchor: .point(anchor), arrowEdge: .trailing) {
                menu { open = false }
            }
    }
}

#else
/// iOS：长按弹出主题面板（没有右键）。
private struct ThemedContextMenuModifier<MenuContent: View>: ViewModifier {
    let onOpen: (() -> Void)?
    let menu: (@escaping () -> Void) -> MenuContent
    @State private var open = false
    func body(content: Content) -> some View {
        content
            .onLongPressGesture {
                onOpen?()
                open = true
            }
            .popover(isPresented: $open) {
                menu { open = false }
            }
    }
}
#endif
extension View {
    /// 主题右键菜单。`menu` 收到一个 close 回调，执行操作前先调用它收起面板。
    func themedContextMenu<MenuContent: View>(onOpen: (() -> Void)? = nil,
                                              @ViewBuilder menu: @escaping (_ close: @escaping () -> Void) -> MenuContent) -> some View {
        modifier(ThemedContextMenuModifier(onOpen: onOpen, menu: menu))
    }
}

/// 等弹出面板收起后再执行（例如打开弹窗），避免和 popover 的关闭动画冲突。
func afterMenuCloses(_ body: @escaping @MainActor () -> Void) {
    Task { @MainActor in
        try? await Task.sleep(for: .milliseconds(180))
        body()
    }
}

// MARK: - 面板组件

/// 弹出面板外框：可选的标题（左侧色条）+ 分组卡片。
struct ThemedMenuPanel<Content: View>: View {
    let title: String?
    let subtitle: String?
    let tint: Color
    /// 面板宽度。一般 270；任务卡片的右键面板里有粒子选择器，用 330。
    let width: CGFloat
    let content: Content

    init(title: String? = nil, subtitle: String? = nil, tint: Color = Theme.accent, width: CGFloat = 270,
         @ViewBuilder content: () -> Content) {
        self.title = title
        self.subtitle = subtitle
        self.tint = tint
        self.width = width
        self.content = content()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if let title {
                HStack(spacing: 8) {
                    RoundedRectangle(cornerRadius: 2)
                        .fill(tint)
                        .frame(width: 4, height: subtitle == nil ? 16 : 30)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(title)
                            .font(.system(size: 13.5, weight: .heavy))
                            .foregroundStyle(Theme.text)
                            .lineLimit(1)
                        if let subtitle {
                            Text(subtitle)
                                .font(.system(size: 11))
                                .foregroundStyle(Theme.subtext)
                                .lineLimit(1)
                        }
                    }
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 2)
                .padding(.bottom, 2)
            }
            content
        }
        .padding(10)
        .frame(width: width)
        .popoverBackground(Theme.panel)
    }
}

/// 一组菜单行，放在白色卡片里。
struct ThemedMenuGroup<Content: View>: View {
    let content: Content

    init(@ViewBuilder content: () -> Content) {
        self.content = content()
    }

    var body: some View {
        VStack(spacing: 0) { content }.themedCard()
    }
}

struct ThemedMenuSeparator: View {
    var body: some View {
        Rectangle().fill(Color(hex: 0xF0EADD)).frame(height: 1).padding(.leading, 46)
    }
}

struct ThemedMenuCaption: View {
    let text: String
    init(_ text: String) { self.text = text }

    var body: some View {
        Text(text)
            .font(.system(size: 11, weight: .semibold))
            .foregroundStyle(Theme.subtext)
            .padding(.leading, 2)
            .padding(.top, 2)
    }
}

// MARK: - 任务卡片的右键面板

/// 小号胶囊按钮（右键面板里的快捷改期）。
struct ThemedMenuChip: View {
    let title: String
    var tint: Color = Theme.accent
    let action: () -> Void
    @State private var hovering = false

    var body: some View {
        let fill: Color = hovering ? tint.opacity(0.16) : Theme.card
        return Button(action: action) {
            // 一行放 4 个，宽度有限：只显示文字，颜色区分类型。
            Text(title)
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(tint == Theme.subtext ? Theme.subtext : Theme.text)
                .lineLimit(1)
                .fixedSize()
            .padding(.horizontal, 4)
            .padding(.vertical, 6)
            .frame(maxWidth: .infinity)
            .background(RoundedRectangle(cornerRadius: 8, style: .continuous).fill(fill))
            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).stroke(Theme.line))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .onHover { hovering = $0 }
    }
}

/// 面板底部的一排图标按钮（图标 + 小字），用来把次要操作压成一行。
struct ThemedMenuIconButton: View {
    let icon: String
    let title: String
    var tint: Color = Theme.accent
    var destructive = false
    let action: () -> Void
    @State private var hovering = false

    var body: some View {
        let blockOpacity: Double = hovering ? 0.26 : 0.15
        let labelColor: Color = destructive ? Theme.overdue : Theme.subtext
        return Button(action: action) {
            VStack(spacing: 3) {
                ZStack {
                    RoundedRectangle(cornerRadius: 7).fill(tint.opacity(blockOpacity))
                    Image(systemName: icon)
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(tint)
                }
                .frame(width: 28, height: 26)
                Text(title)
                    .font(.system(size: 10.5, weight: .semibold))
                    .foregroundStyle(labelColor)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 7)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .onHover { hovering = $0 }
        .help(title)
    }
}

/// 任务右键面板中间的分段（纯数据，便于测试）。一次只显示一个区，和 iPhone「更多」面板一致。
enum ContextMenuTab: String, CaseIterable, Identifiable {
    case reschedule, quadrant, list

    var id: String { rawValue }

    var title: String {
        switch self {
        case .reschedule: return "改期"
        case .quadrant: return "象限"
        case .list: return "分类"
        }
    }

    static let storageKey = "biandan.contextMenuTab"

    /// 已完成、已放弃的任务不能改期，没有「改期」这一段。
    static func available(pending: Bool) -> [ContextMenuTab] {
        pending ? allCases : [.quadrant, .list]
    }

    /// 上次停在哪个区就打开哪个；那个区这次不可用时回到第一个。
    static func resolve(_ raw: String, available: [ContextMenuTab]) -> ContextMenuTab {
        if let tab = ContextMenuTab(rawValue: raw), available.contains(tab) { return tab }
        return available.first ?? .quadrant
    }
}

struct OccurrenceContextMenu: View {
    @Environment(AppModel.self) private var model
    let item: OccurrenceItem
    let close: () -> Void
    /// 记住上次停在哪个区。
    @AppStorage(ContextMenuTab.storageKey) private var tabRaw = ContextMenuTab.reschedule.rawValue

    private func run(_ action: @escaping @MainActor () async -> Void) {
        close()
        Task { @MainActor in await action() }
    }

    /// 下一个周一（今天是周一时取下周一）。
    static func nextMonday(after day: LocalDate) -> LocalDate {
        let weekday = Calendar(identifier: .gregorian).component(.weekday, from: day.date()) // 1 = 周日，2 = 周一
        let offset = (9 - weekday) % 7
        return day.adding(days: offset == 0 ? 7 : offset)
    }

    var body: some View {
        let task = item.task
        let subtitle = item.scheduleText(today: model.today) + (task.isRepeating ? " · " + RuleSummary.describe(task) : "")
        let tabs = ContextMenuTab.available(pending: item.status == .pending)
        let tab = ContextMenuTab.resolve(tabRaw, available: tabs)
        // 以前改期、象限、分类从上往下平铺，面板很长；现在中间用分段，一次只显示一个区，
        // 内容和卡片快捷操作同一套粒子选择器（先选，再点确认）。
        ThemedMenuPanel(title: task.taskTitle.isEmpty ? "（无标题）" : task.taskTitle, subtitle: subtitle,
                        tint: task.quadrant.tint, width: 330) {
            statusGroup
            ThemedSegmented(selection: Binding(get: { tab }, set: { tabRaw = $0.rawValue }),
                            options: tabs.map { ThemeOption(value: $0, title: $0.title) })
            Group {
                switch tab {
                case .reschedule: rescheduleSection
                case .quadrant: quadrantSection
                case .list: listSection
                }
            }
            .id(tab)
            .motionTransition(.opacity)
            toolbar
        }
        .motionAnimation(.easeOut(0.15), value: tab)
    }

    // MARK: 状态

    @ViewBuilder
    private var statusGroup: some View {
        let progress = item.progress
        ThemedMenuGroup {
            switch item.status {
            case .pending:
                ThemedMenuRow(icon: "checkmark", title: "完成本次", tint: Theme.done) {
                    run { await model.toggleCompletion(item) }
                }
                ThemedMenuSeparator()
                ThemedMenuRow(icon: "slash.circle", title: "放弃本次", tint: Theme.subtext) {
                    run { await model.abandon(item) }
                }
                if progress.completedCount > 0 {
                    ThemedMenuSeparator()
                    ThemedMenuRow(icon: "arrow.counterclockwise", title: "清零进度",
                                  detail: "已完成 \(progress.completedCount) / \(progress.targetCount)",
                                  tint: Theme.accent) {
                        run { await model.reopen(item) }
                    }
                }
            case .completed:
                ThemedMenuRow(icon: "arrow.uturn.backward", title: "撤销完成", tint: Theme.accent) {
                    run { await model.toggleCompletion(item) }
                }
            case .abandoned:
                ThemedMenuRow(icon: "arrow.uturn.backward", title: "恢复", tint: Theme.accent) {
                    run { await model.toggleCompletion(item) }
                }
            }
        }
    }

    // MARK: 改期

    /// 粒子滑杆在今天 / 明天 / 下周一之间选，再点「改到 X」。保留原来的持续天数和时刻；重复任务只改这一次（脱离系列）。
    private var rescheduleSection: some View {
        let task = item.task
        let today = model.today
        let current: LocalDate? = task.undated ? nil : item.occurrence.startDate
        let target = item
        let taskID = task.id1
        return CardReschedulePanel(
            choices: QuickRescheduleChoice.make(today: today, nextMonday: Self.nextMonday(after: today), current: current),
            caption: task.isRepeating ? "只改这一次" : nil,
            canClear: !task.isRepeating && !task.undated,
            onPick: { day in run { await model.rescheduleKeepingSpan(target, to: day) } },
            onClear: { run { await model.clearSchedule(taskID) } },
            framed: false)
    }

    // MARK: 象限

    /// 2×2 粒子面板，再点「移到「X」」。
    private var quadrantSection: some View {
        let id = item.id
        return CardQuadrantPanel(current: item.task.quadrant, showsCaption: false, framed: false) { quadrant in
            run { await model.moveToQuadrant(occurrenceID: id, quadrant) }
        }
    }

    // MARK: 分类

    /// 色点星云胶囊，再点「移到「X」」；「＋ 新建」先收起面板再打开新建分类。
    private var listSection: some View {
        let taskID = item.task.id1
        return CardListPanel(lists: model.snapshot.choiceLists, current: item.task.id3, counts: model.counts.perList,
                             onPick: { id in run { await model.moveTask(taskID, to: id) } },
                             onNew: {
                                 close()
                                 afterMenuCloses { model.listEditor = ListEditorRequest(list: nil) }
                             },
                             showsCaption: false, framed: false)
    }

    // MARK: 底部图标栏

    private var toolbar: some View {
        let task = item.task
        let target = item
        return HStack(spacing: 0) {
            ThemedMenuIconButton(icon: task.collected ? "star.slash" : "star",
                                 title: task.collected ? "取消收藏" : "收藏", tint: Theme.accent) {
                run { await model.updateTask(task.id1, collected: !task.collected) }
            }
            ThemedMenuIconButton(icon: "repeat", title: task.isRepeating ? "重复规则" : "设为重复",
                                 tint: Quadrant.notImportantUrgent.tint) {
                close()
                afterMenuCloses { model.recurrenceRequest = task }
            }
            ThemedMenuIconButton(icon: "doc.on.doc", title: "复制标题", tint: Theme.subtext) {
                close()
                PlatformActions.copyToPasteboard(task.taskTitle)
            }
            ThemedMenuIconButton(icon: "trash", title: "删除", tint: Theme.overdue, destructive: true) {
                close()
                afterMenuCloses { model.deleteRequest = target }
            }
        }
        .themedCard()
    }
}

// MARK: - 侧栏待办单的右键面板

struct ListContextMenu: View {
    @Environment(AppModel.self) private var model
    let list: TodoList
    let close: () -> Void

    var body: some View {
        let count = model.counts.perList[list.id3] ?? 0
        ThemedMenuPanel(title: list.displayName, subtitle: "\(count) 条待完成", tint: list.swatch) {
            ThemedMenuGroup {
                ThemedMenuRow(icon: "plus", title: "在此新建任务", tint: Theme.accent, shortcut: "⌘N") {
                    close()
                    afterMenuCloses {
                        var preset = NewTaskPreset()
                        preset.listID = list.id3
                        preset.listPinned = true
                        preset.date = model.today
                        model.newTaskPreset = preset
                    }
                }
            }
            if list.isDefault {
                ThemedMenuCaption("「未分类」不能改名或删除")
            } else {
                ThemedMenuGroup {
                    ThemedMenuRow(icon: "pencil", title: "编辑名称和颜色…", tint: Quadrant.notImportantUrgent.tint) {
                        close()
                        afterMenuCloses { model.listEditor = ListEditorRequest(list: list) }
                    }
                }
                ThemedMenuGroup {
                    ThemedMenuRow(icon: "trash", title: "删除分类…", tint: Theme.overdue, destructive: true) {
                        close()
                        afterMenuCloses { model.listDeleteRequest = list }
                    }
                }
            }
        }
    }
}
