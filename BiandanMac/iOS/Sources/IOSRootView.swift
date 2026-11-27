import SwiftUI

/// 按登录状态切换登录页和主界面；主界面按尺寸类别切换 iPad 三栏 / iPhone 标签页。
struct IOSRootView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.horizontalSizeClass) private var sizeClass

    /// 仅 Debug：BIANDAN_IOS_PREVIEW=1 时不登录直接显示主界面（空数据），用于查看版式截图。
    private static var previewMain: Bool {
        #if DEBUG
        ProcessInfo.processInfo.environment["BIANDAN_IOS_PREVIEW"] == "1"
        #else
        false
        #endif
    }

    var body: some View {
        @Bindable var model = model
        Group {
            switch Self.previewMain ? .signedIn : model.authState {
            case .checking:
                ProgressView("正在读取本机凭据…")
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background(Theme.background)
            case .signedOut, .signingIn:
                IOSLoginView()
            case .signedIn:
                if sizeClass == .regular { IOSSplitView() } else { IOSTabView() }
            }
        }
        .sheet(item: $model.newTaskPreset) { preset in
            IOSNewTaskForm(preset: preset)
                .environment(model)
        }
        .alert("操作失败", isPresented: Binding(get: { model.operationError != nil },
                                              set: { if !$0 { model.operationError = nil } })) {
            Button("好") { model.operationError = nil }
        } message: {
            Text(model.operationError ?? "")
        }
    }
}

/// iPad：侧栏 / 待办列表 / 详情 三栏。
struct IOSSplitView: View {
    @Environment(AppModel.self) private var model
    @State private var showSettings = false

    private static let pages: [SidebarItem] = SidebarItem.views.filter { $0 != .quadrant && $0 != .calendar && $0 != .conflicts }

    var body: some View {
        @Bindable var model = model
        NavigationSplitView {
            List(selection: $model.sidebarSelection) {
                Section("视图") {
                    ForEach(Self.pages + [.calendar], id: \.self) { item in
                        Label(item.title, systemImage: item.systemImage)
                            .badge(IOSBadge.count(model, item))
                            .tag(item)
                    }
                }
                Section("分类") {
                    ForEach(model.snapshot.lists) { list in
                        Label(list.displayName, systemImage: SidebarItem.list(list.id).systemImage)
                            .tag(SidebarItem.list(list.id))
                    }
                }
            }
            .navigationTitle("便单")
            .toolbar {
                ToolbarItem(placement: .bottomBar) {
                    Button { showSettings = true } label: { Label("设置", systemImage: "gearshape") }
                }
            }
        } content: {
            Group {
                if model.sidebarSelection == .calendar {
                    IOSCalendarView()
                } else {
                    IOSOccurrenceList(item: model.sidebarSelection ?? .today, selection: $model.selectedOccurrenceID)
                }
            }
            .navigationSplitViewColumnWidth(min: 320, ideal: 380, max: 480)
        } detail: {
            if let item = model.selectedItem {
                IOSOccurrenceDetail(item: item)
            } else {
                ContentUnavailableView("选择一条待办", systemImage: "checklist")
            }
        }
        .sheet(isPresented: $showSettings) {
            NavigationStack { IOSSettingsView().toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { showSettings = false } } } }
        }
        .onAppear { if model.sidebarSelection == .quadrant || model.sidebarSelection == nil { model.sidebarSelection = .today } }
    }
}

/// iPhone：今天 / 日历 / 分类 / 设置 四个标签。
struct IOSTabView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        TabView {
            NavigationStack { IOSOccurrenceList(item: .today, selection: nil, pushDetail: true) }
                .tabItem { Label("今天", systemImage: "sun.max") }
            NavigationStack { IOSCalendarView() }
                .tabItem { Label("日历", systemImage: "calendar") }
            NavigationStack { IOSListsView() }
                .tabItem { Label("分类", systemImage: "list.bullet") }
            NavigationStack { IOSSettingsView() }
                .tabItem { Label("设置", systemImage: "gearshape") }
        }
        .tint(Theme.huawei)
    }
}

@MainActor enum IOSBadge {
    static func count(_ model: AppModel, _ item: SidebarItem) -> Int {
        let c = model.counts
        switch item {
        case .overdue: return c.overdue
        case .today: return c.today
        case .next7: return c.next7Days
        case .all: return c.allPending
        case .important: return c.important
        case .collected: return c.collected
        case .undated: return c.undated
        default: return 0
        }
    }
}

/// 分类列表（iPhone）：进入后显示该分类的待办。
struct IOSListsView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        List {
            Section("视图") {
                ForEach(SidebarItem.views.filter { $0 != .quadrant && $0 != .calendar && $0 != .conflicts }, id: \.self) { item in
                    NavigationLink {
                        IOSOccurrenceList(item: item, selection: nil, pushDetail: true)
                    } label: {
                        Label(item.title, systemImage: item.systemImage).badge(IOSBadge.count(model, item))
                    }
                }
            }
            Section("分类") {
                ForEach(model.snapshot.lists) { list in
                    NavigationLink {
                        IOSOccurrenceList(item: .list(list.id), selection: nil, pushDetail: true)
                    } label: {
                        Label(list.displayName, systemImage: "list.bullet")
                    }
                }
            }
        }
        .navigationTitle("分类")
    }
}
