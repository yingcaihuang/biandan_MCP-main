import SwiftUI

/// iPad 两栏壳：侧栏 + 全宽内容，没有常驻详情栏；点待办在根视图弹居中表单 sheet。
struct IOSPadShell: View {
    @Environment(AppModel.self) private var model
    let mode: IOSLayoutMode
    @State private var visibility: NavigationSplitViewVisibility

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
            IOSPadListPage(item: selection).iosPadChrome(title: model.title(for: selection))
        }
    }
}

/// 清单页：多列卡片网格（竖屏约 2 列、横屏约 3 列），时光轴放在网格上方整行。
struct IOSPadListPage: View {
    @Environment(AppModel.self) private var model
    let item: SidebarItem
    var body: some View {
        @Bindable var model = model
        let hideListID: String? = { if case .list(let id) = item { return id }; return nil }()
        Group {
            if item == .conflicts {
                VStack(spacing: 0) {
                    IOSTimelineSlot(page: .list, item: item).padding(.vertical, 6)
                    IOSConflictList()
                }
            } else {
                let items = model.items(for: item)
                IOSCardGrid { columns in
                    VStack(spacing: 12) {
                        IOSTimelineSlot(page: .list, item: item)
                        if items.isEmpty {
                            ContentUnavailableView("没有待办", systemImage: "checkmark.circle",
                                                   description: Text(model.syncStatus.isSyncing ? "正在同步…" : "下拉刷新，或点右上角新建。"))
                                .padding(.top, 40)
                        } else {
                            LazyVGrid(columns: columns, spacing: IOSGridLayout.spacing) {
                                ForEach(items) { row in
                                    IOSOccurrenceRow(item: row, hideListID: hideListID)
                                        .iosOpensDetail(row)
                                }
                            }
                        }
                    }
                    .padding(.top, 6)
                }
            }
        }
        .refreshable {
            #if DEBUG
            if IOSDemo.isEnabled { return }
            #endif
            _ = await model.syncNow()
        }
        .searchable(text: $model.searchText, prompt: "搜索标题、备注")
    }
}
