import SwiftUI

/// iPad 两栏壳：侧栏 + 全宽内容，没有常驻详情栏；点待办在根视图弹居中表单 sheet。
struct IOSPadShell: View {
    @Environment(AppModel.self) private var model
    let mode: IOSLayoutMode
    @Environment(\.iosShowSettings) private var showSettings
    @Environment(\.iosShowAI) private var showAI
    @Environment(IOSViewContext.self) private var viewContext
    @State private var visibility: NavigationSplitViewVisibility
    @State private var searchPresented = false

    init(mode: IOSLayoutMode) {
        self.mode = mode
        _visibility = State(initialValue: IOSSidebarPolicy.initialVisibility(mode))
    }

    var body: some View {
        NavigationSplitView(columnVisibility: $visibility) {
            IOSPadSidebar()
        } detail: {
            NavigationStack {
                page
                    .iosBackground()
                    .background { shortcutButtons }
            }
        }
        .navigationSplitViewStyle(.balanced)
        .onChange(of: model.sidebarSelection) { _, _ in
            if IOSSidebarPolicy.collapsesAfterSelection(mode) { visibility = .detailOnly }
        }
        .onChange(of: mode) { _, new in
            visibility = IOSSidebarPolicy.visibility(after: new, current: visibility)
        }
        .onAppear {
            if model.sidebarSelection == nil { model.sidebarSelection = .all }
            #if DEBUG
            if let t = IOSDemo.initialTab {
                model.sidebarSelection = [SidebarItem.all, .calendar, .quadrant, .habits, .focus][t]
            }
            if let s = IOSDemo.selectedItem { model.sidebarSelection = s }
            if IOSDemo.sidebarOpen { visibility = .all }
            #endif
        }
    }

    /// 硬件键盘快捷键：隐藏按钮绑定 .keyboardShortcut，映射表见 IOSShortcut。
    private var shortcutButtons: some View {
        ZStack {
            ForEach(IOSShortcut.all, id: \.title) { shortcut in
                Button(shortcut.title) { perform(shortcut.action) }
                    .keyboardShortcut(KeyEquivalent(shortcut.key),
                                      modifiers: shortcut.shift ? [.command, .shift] : .command)
            }
        }
        .opacity(0)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
    private func perform(_ action: IOSShortcutAction) {
        switch action {
        case .newTask: model.newTaskPreset = IOSNewTaskDefaults.preset(model: model, context: viewContext)
        case .smartAdd: showAI()
        case .settings: showSettings()
        case .goto(let item): model.sidebarSelection = item
        case .sync:
            #if DEBUG
            if IOSDemo.isEnabled { return }
            #endif
            Task { _ = await model.syncNow() }
        case .search:
            // 搜索框只在清单页；其它页先回到清单再聚焦。
            if let sel = model.sidebarSelection, ![.calendar, .quadrant, .habits, .focus].contains(sel) {
                searchPresented = true
            } else {
                model.sidebarSelection = .all
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { searchPresented = true }
            }
        }
    }
    @ViewBuilder private var page: some View {
        let selection = model.sidebarSelection ?? .all
        switch selection {
        case .calendar:
            IOSCalendarPage(showsHeader: false).iosPadChrome(title: "日历")
        case .quadrant:
            IOSQuadrantPage(showsHeader: false).iosPadChrome(title: "四象限")
        case .habits:
            IOSHabitPage(showsHeader: false).iosPadChrome(title: "打卡")
        case .focus:
            IOSFocusPage(showsHeader: false).iosPadChrome(title: "番茄钟")
        default:
            IOSPadListPage(item: selection, searchPresented: $searchPresented).iosPadChrome(title: model.title(for: selection))
        }
    }
}

/// 清单页：一行一张卡片的单列 List（与 iPhone 一致，支持左右滑），宽屏下居中并限制最大宽度。
struct IOSPadListPage: View {
    @Environment(AppModel.self) private var model
    let item: SidebarItem
    @Binding var searchPresented: Bool
    @AppStorage(IOSFabPlacement.storageKey) private var fabStored = ""
    var body: some View {
        @Bindable var model = model
        let hideListID: String? = { if case .list(let id) = item { return id }; return nil }()
        Group {
            if item == .conflicts {
                VStack(spacing: 0) {
                    IOSTimelineSlot(page: .list, item: item).padding(.vertical, 6)
                    IOSConflictList()
                }
                .iosPadListWidth()
            } else {
                let items = model.items(for: item)
                VStack(spacing: 6) {
                    IOSTimelineSlot(page: .list, item: item)
                    List {
                        if items.isEmpty {
                            ContentUnavailableView("没有待办", systemImage: "checkmark.circle",
                                                   description: Text(model.syncStatus.isSyncing ? "正在同步…" : "下拉刷新，或点右上角新建。"))
                                .padding(.top, 40)
                                .listRowBackground(Color.clear)
                                .listRowSeparator(.hidden)
                        }
                        ForEach(items) { row in
                            IOSOccurrenceRow(item: row, hideListID: hideListID)
                                .iosOpensDetail(row)
                                .hoverEffect(.highlight)
                                .listRowInsets(EdgeInsets(top: 5, leading: IOSPadListLayout.margin,
                                                          bottom: 5, trailing: IOSPadListLayout.margin))
                        }
                    }
                    .listStyle(.plain)
                    .scrollContentBackground(.hidden)
                    .contentMargins(.bottom, IOSFabMetrics.contentInset(.parse(fabStored), pad: true, hasAccessory: false), for: .scrollContent)
                }
                .padding(.top, 6)
                .iosPadListWidth()
            }
        }
        .refreshable {
            #if DEBUG
            if IOSDemo.isEnabled { return }
            #endif
            _ = await model.syncNow()
        }
        .searchable(text: $model.searchText, isPresented: $searchPresented, prompt: "搜索标题、备注")
        .iosFloatingAdd { model.newTaskPreset = model.makeNewTaskPreset() }
    }
}
