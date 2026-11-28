import SwiftUI

/// 按登录状态切换登录页和主界面；主界面按尺寸类别切换 iPad 三栏 / iPhone 标签页。
struct IOSRootView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.horizontalSizeClass) private var sizeClass
    @State private var composeDetent: PresentationDetent = .medium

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
        .sheet(item: $model.newTaskPreset, onDismiss: { composeDetent = .medium }) { preset in
            IOSComposeView(preset: preset, detent: $composeDetent)
                .environment(model)
                .presentationDetents([.medium, .large], selection: $composeDetent)
                .presentationDragIndicator(.visible)
                .iosFormSheetSizing()
        }
        .sheet(item: $model.deleteRequest) { item in
            DeleteTaskSheet(item: item)
                .environment(model)
        }
        .onAppear {
            switch IOSLaunchSheet.current {
            case "compose": model.newTaskPreset = model.makeNewTaskPreset()
            case "compose-full":
                composeDetent = .large
                model.newTaskPreset = model.makeNewTaskPreset()
            default: break
            }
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
    @State private var showAI = false
    @State private var repeatID: String?
    @State private var repeatToken = 0

    private static let extraPages: [(item: SidebarItem, title: String, icon: String)] = [
        (.habits, "打卡", "checkmark.seal"), (.focus, "番茄钟", "timer"),
    ]

    var body: some View {
        @Bindable var model = model
        NavigationSplitView {
            List(selection: $model.sidebarSelection) {
                Section("视图") {
                    ForEach(IOSDrawerModel.viewItems, id: \.self) { item in
                        let n = IOSBadge.count(model, item)
                        Label(item.title, systemImage: item.systemImage)
                            .foregroundStyle(IOSDrawerModel.isAlert(item, count: n) ? Theme.overdue : Theme.text)
                            .badge(n)
                            .tag(item)
                    }
                    ForEach(Self.extraPages, id: \.item) { page in
                        Label(page.title, systemImage: page.icon).tag(page.item)
                    }
                }
                Section("分类") {
                    ForEach(model.snapshot.lists) { list in
                        Label(list.displayName, systemImage: SidebarItem.list(list.id).systemImage)
                            .badge(IOSDrawerModel.listBadge(list.id3, counts: model.counts))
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
                    IOSCalendarPage(showsHeader: false)
                } else if model.sidebarSelection == .quadrant {
                    IOSQuadrantPage(showsHeader: false)
                } else if model.sidebarSelection == .conflicts {
                    VStack(spacing: 0) {
                        IOSTimelineSlot(page: .list, item: .conflicts).padding(.vertical, 6)
                        IOSConflictList()
                    }
                } else if model.sidebarSelection == .habits {
                    IOSHabitPage(showsHeader: false)
                } else if model.sidebarSelection == .focus {
                    IOSFocusPage(showsHeader: false)
                } else {
                    IOSOccurrenceList(item: model.sidebarSelection ?? .today, selection: $model.selectedOccurrenceID)
                }
            }
            .iosBackground()
            .toolbar {
                ToolbarItem(placement: .primaryAction) {
                    Button { showAI = true } label: {
                        Circle()
                            .strokeBorder(AngularGradient(colors: IOSColors.ring, center: .center), lineWidth: 4)
                            .frame(width: 24, height: 24)
                    }
                    .accessibilityLabel("智能添加")
                }
            }
            .navigationSplitViewColumnWidth(min: 320, ideal: 380, max: 480)
        } detail: {
            if let item = model.selectedItem {
                IOSTaskDetailView(item: item, inline: true, openTime: repeatToken > 0 && repeatID == item.id)
                    .id("\(item.id)#\(repeatToken)")
            } else {
                ContentUnavailableView("选择一条待办", systemImage: "checklist")
            }
        }
        .sheet(isPresented: $showSettings) {
            IOSSettingsView()
                .iosFormSheetSizing()
        }
        .sheet(isPresented: $showAI) {
            IOSSmartAddView()
                .environment(model)
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
                .presentationBackground(IOSColors.backgroundBottom)
                .iosFormSheetSizing()
        }
        .environment(\.iosOpenDetail) { model.selectedOccurrenceID = $0.id }
        .environment(\.iosOpenRepeat) { item in
            repeatID = item.id
            repeatToken += 1
            model.selectedOccurrenceID = item.id
        }
        .onAppear {
            if model.sidebarSelection == nil { model.sidebarSelection = .today }
            if IOSLaunchSheet.current?.hasPrefix("settings") == true { showSettings = true }
            if IOSLaunchSheet.current?.hasPrefix("smart-add") == true { showAI = true }
            if IOSLaunchSheet.current?.hasSuffix("popover") == true || IOSLaunchSheet.current == "detail" {
                model.selectedOccurrenceID = "od1"
            }
            #if DEBUG
            if let t = IOSDemo.initialTab {
                model.sidebarSelection = [SidebarItem.all, .calendar, .quadrant, .habits, .focus][t]
            }
            if let s = IOSDemo.selectedItem { model.sidebarSelection = s }
            #endif
        }
    }
}

/// iPhone：自绘悬浮胶囊 5 标签 + 左侧抽屉。
struct IOSTabView: View {
    @Environment(AppModel.self) private var model
    @State private var tab = 0
    @State private var drawerOpen = false
    @State private var showSettings = false
    @State private var showAI = false
    @State private var detailItem: OccurrenceItem?
    @State private var detailOpensRepeat = false

    private static let tabs: [(String, String)] = [
        ("清单", "checklist"), ("日历", "calendar"), ("四象限", "square.grid.2x2"), ("打卡", "checkmark.seal"), ("番茄钟", "timer"),
    ]

    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                IOSBackground()
                VStack(spacing: 0) {
                Group {
                    switch tab {
                    case 0:
                        IOSListPage(onMenu: { withAnimation(.easeOut(duration: 0.25)) { drawerOpen = true } },
                                    onCalendar: { tab = 1 }, onAI: { showAI = true }, onAvatar: { showSettings = true })
                    case 1:
                        IOSCalendarPage(onMenu: openDrawer, onAI: { showAI = true }, onAvatar: { showSettings = true })
                    case 2:
                        IOSQuadrantPage(onMenu: openDrawer, onAI: { showAI = true }, onAvatar: { showSettings = true })
                    case 3:
                        IOSHabitPage(onMenu: openDrawer, onAI: { showAI = true }, onAvatar: { showSettings = true })
                    default:
                        IOSFocusPage(onMenu: openDrawer, onAI: { showAI = true }, onAvatar: { showSettings = true })
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                tabBar
                }
                if drawerOpen {
                    Color.black.opacity(0.3).ignoresSafeArea()
                        .onTapGesture { withAnimation(.easeOut(duration: 0.25)) { drawerOpen = false } }
                        .transition(.opacity)
                    IOSDrawer { item in
                        switch IOSDrawerModel.destination(for: item) {
                        case .filter(let filter):
                            model.sidebarSelection = filter
                            tab = 0
                        case .tab(let n):
                            tab = n
                        }
                        withAnimation(.easeOut(duration: 0.25)) { drawerOpen = false }
                    }
                    .frame(width: geo.size.width * 0.8)
                    .frame(maxHeight: .infinity)
                    .background(.ultraThinMaterial)
                    .transition(.move(edge: .leading))
                }
            }
        }
        .sheet(isPresented: $showSettings) {
            IOSSettingsView()
                .iosFormSheetSizing()
        }
        .environment(\.iosOpenDetail) { detailItem = $0 }
        .environment(\.iosOpenRepeat) { item in
            detailOpensRepeat = true
            detailItem = item
        }
        .fullScreenCover(item: $detailItem, onDismiss: { detailOpensRepeat = false }) { item in
            IOSTaskDetailView(item: item, openTime: detailOpensRepeat)
                .environment(model)
        }
        .sheet(isPresented: $showAI) {
            IOSSmartAddView()
                .environment(model)
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
                .presentationBackground(IOSColors.backgroundBottom)
                .iosFormSheetSizing()
        }
        .onChange(of: model.sidebarSelection) { _, new in
            // 时光轴里点「冲突」会直接改筛选，要回到清单页才看得到。
            if new == .conflicts, tab != 0 { tab = 0 }
        }
        .onAppear {
            if model.sidebarSelection == nil || model.sidebarSelection == .quadrant { model.sidebarSelection = .all }
            #if DEBUG
            if let t = IOSDemo.initialTab { tab = t }
            if IOSDemo.drawerOpen { drawerOpen = true }
            if let s = IOSDemo.selectedItem { model.sidebarSelection = s }
            #endif
            if IOSLaunchSheet.current?.hasPrefix("settings") == true { showSettings = true }
            if IOSLaunchSheet.current?.hasPrefix("smart-add") == true { showAI = true }
            if IOSLaunchSheet.current?.hasSuffix("popover") == true || IOSLaunchSheet.current == "detail" {
                detailItem = model.snapshot.item(occurrenceID: "od1")
            }
        }
    }

    private func openDrawer() { withAnimation(.easeOut(duration: 0.25)) { drawerOpen = true } }
    private var tabBar: some View {
        HStack(spacing: 0) {
            ForEach(Self.tabs.indices, id: \.self) { i in
                Button { tab = i } label: {
                    VStack(spacing: 2) {
                        Image(systemName: Self.tabs[i].1).font(.system(size: 20))
                        Text(Self.tabs[i].0).font(.system(size: 11))
                    }
                    .foregroundStyle(tab == i ? IOSColors.selectedOrange : Theme.subtext)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                }
                .accessibilityLabel(Self.tabs[i].0)
            }
        }
        .padding(.horizontal, 8)
        .iosGlassCapsule()
        .padding(.horizontal, 20)
        .padding(.top, 6).padding(.bottom, 8)
        .background(alignment: .bottom) {
            // 不透明暖色底：列表只会从胶囊上沿滑入，静止时胶囊下面看不到内容。
            VStack(spacing: 0) {
                LinearGradient(colors: [IOSColors.backgroundBottom.opacity(0), IOSColors.backgroundBottom],
                               startPoint: .top, endPoint: .bottom)
                    .frame(height: 14)
                IOSColors.backgroundBottom
            }
            .padding(.top, -14)
            .ignoresSafeArea(edges: .bottom)
        }
    }
}
@MainActor enum IOSBadge {
    static func count(_ model: AppModel, _ item: SidebarItem) -> Int {
        IOSDrawerModel.badge(item: item, counts: model.counts, conflictCount: model.scheduleConflicts.count)
    }
}
