import SwiftUI
/// 按登录状态切换登录页和主界面；主界面见 IOSSignedInRoot。
struct IOSRootView: View {
    @Environment(AppModel.self) private var model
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
                IOSSignedInRoot()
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
            IOSDeleteConfirmView(item: item)
                .environment(model)
        }
        .onAppear {
            switch IOSLaunchSheet.current {
            case "compose": model.newTaskPreset = model.makeNewTaskPreset()
            case "compose-full":
                composeDetent = .large
                model.newTaskPreset = model.makeNewTaskPreset()
            case "compose-dates", "compose-more":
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

/// 登录后的主界面：按窗口宽度在 iPhone 壳与 iPad 两栏壳之间切换，设置 / 智能添加 / 详情弹层持有在这一层，
/// 换壳（Split View 缩放）时不会被收掉。
struct IOSSignedInRoot: View {
    @Environment(AppModel.self) private var model
    @Environment(\.horizontalSizeClass) private var sizeClass
    @State private var presentation = IOSPresentationState()
    @State private var toast = IOSToastCenter()
    @State private var viewContext = IOSViewContext()
    @State private var showPomodoroPanel = false
    @State private var pomodoroBlocked: String?
    @AppStorage(IOSFabPlacement.storageKey) private var fabStored = ""

    var body: some View {
        GeometryReader { geo in
            let mode = layoutMode(width: geo.size.width)
            Group {
                if mode == .compact { IOSTabView() } else { IOSPadShell(mode: mode) }
            }
            .environment(\.iosLayoutMode, mode)
            .environment(\.iosToast, toast)
            .environment(viewContext)
            .onChange(of: model.sidebarSelection) { _, new in viewContext.noteSelection(new) }
            .environment(\.iosOpenFocusPage) { model.sidebarSelection = .focus }
            .environment(\.iosStartPomodoro) { minutes, item, anchor in startPomodoro(minutes: minutes, item: item, anchor: anchor) }
            .environment(\.iosShowPomodoroPanel) { showPomodoroPanel = true }
            // 下面这些弹窗挂在 .environment(viewContext) 外面，弹出的内容拿不到它，要各自再传一次：
            // 智能添加（IOSSmartAddView）里读 viewContext 判断是不是从日历页打开的，拿不到会直接崩溃。
            .sheet(isPresented: $showPomodoroPanel) {
                IOSPomodoroControlPanel(isPresented: $showPomodoroPanel)
                    .environment(model)
                    .environment(viewContext)
                    .environment(\.iosToast, toast)
                    .environment(\.iosOpenDetail) { presentation.openDetail($0) }
                    .presentationDetents([.height(440), .large])
                    .presentationDragIndicator(.visible)
            }
            .alert("无法开始番茄钟", isPresented: Binding(get: { pomodoroBlocked != nil },
                                                      set: { if !$0 { pomodoroBlocked = nil } })) {
                Button("查看当前番茄钟") { showPomodoroPanel = true }
                Button("取消", role: .cancel) {}
            } message: {
                Text(pomodoroBlocked ?? "")
            }
            .overlay { IOSToastBanner(center: toast, bottomInset: mode == .compact ? 96 : 12,
                                           sideInset: IOSFabMetrics.bannerSideInset(.parse(fabStored), pad: mode.isPad)) }
            .onChange(of: model.pomodoro) { old, new in pomodoroChanged(old: old, new: new) }
            .environment(\.iosShowSettings) { presentation.openSettings() }
            .environment(\.iosShowAI) { presentation.openAI() }
            .environment(\.iosOpenDetail) { presentation.openDetail($0) }
            .environment(\.iosOpenRepeat) { presentation.openRepeat($0) }
            .environment(\.iosRequestDelete) { presentation.requestDelete($0) }
            // iPad 宽窗口：全屏设置（左分区右详情）；iPhone 与窄窗口：原有 sheet。
            .sheet(isPresented: settingsBinding(fullScreen: false, mode: mode)) {
                IOSSettingsView()
                    .environment(viewContext)
                    .iosFormSheetSizing()
            }
            .fullScreenCover(isPresented: settingsBinding(fullScreen: true, mode: mode)) {
                IOSPadSettingsView()
                    .environment(model)
                    .environment(viewContext)
            }
            .sheet(isPresented: flag(\.showAI)) {
                IOSSmartAddView()
                    .environment(model)
                    .environment(viewContext)
                    .presentationDetents([.medium, .large])
                    .presentationDragIndicator(.visible)
                    .presentationBackground(IOSColors.backgroundBottom)
                    .iosFormSheetSizing()
            }
            // 宽屏：居中表单 sheet；iPhone：全屏。同一时间只有一个绑定有值。
            .sheet(item: detailBinding(pad: true, mode: mode), onDismiss: showPendingDelete) { item in
                IOSTaskDetailView(item: item, presentation: .sheet, openTime: presentation.opensRepeat)
                    .environment(model)
                    .environment(viewContext)
                    .iosFormSheetSizing()
            }
            .fullScreenCover(item: detailBinding(pad: false, mode: mode), onDismiss: showPendingDelete) { item in
                IOSTaskDetailView(item: item, presentation: .fullScreen, openTime: presentation.opensRepeat)
                    .environment(model)
                    .environment(viewContext)
            }
            .onAppear {
                viewContext.noteSelection(model.sidebarSelection)
                applyLaunchPresets()
            }
        }
    }

    private func showPendingDelete() {
        if let item = presentation.takePendingDelete() { model.deleteRequest = item }
    }
    /// 所有番茄钟启动入口的唯一实现：先判定，一次只允许一个番茄钟。
    private func startPomodoro(minutes: Int, item: OccurrenceItem?, anchor: String?) {
        switch IOSPomodoroStartGuard.decide(session: model.pomodoro, target: item, now: Date()) {
        case .start:
            model.startPomodoro(minutes: minutes, item: item)
            IOSHaptics.impact(.medium)
            toast.show("已开始 \(minutes) 分钟专注", anchor: anchor)
        case .showCurrent:
            showPomodoroPanel = true
        case .blockedByOther(let title, let remaining, let paused):
            pomodoroBlocked = IOSPomodoroStartGuard.blockedMessage(title: title, remaining: remaining, paused: paused)
        }
    }

    /// 排定 / 取消后台结束通知；自然结束时给成功触感和横幅。
    private func pomodoroChanged(old: PomodoroSession?, new: PomodoroSession?) {
        let now = Date()
        let authorized = model.reminderStatus.isAuthorized
        IOSPomodoroAlertScheduler.apply(IOSPomodoroAlert.plan(session: new, now: now, authorized: authorized))
        if let old, new == nil, !old.isPaused, old.isFinished(at: now) {
            IOSHaptics.success()
            toast.show("「\(old.title)」专注完成", anchor: old.link?.occurrenceID)
        }
    }

    private func layoutMode(width: CGFloat) -> IOSLayoutMode {
        var w = width
        #if DEBUG
        if let override = IOSDemo.width { w = override }
        #endif
        return IOSLayoutMode.resolve(sizeClass: sizeClass, width: w)
    }

    private func flag(_ key: WritableKeyPath<IOSPresentationState, Bool>) -> Binding<Bool> {
        Binding(get: { presentation[keyPath: key] }, set: { if !$0 { presentation[keyPath: key] = false } })
    }

    private func settingsBinding(fullScreen: Bool, mode: IOSLayoutMode) -> Binding<Bool> {
        Binding(
            get: { IOSPadSettingsNav.usesFullScreen(mode) == fullScreen && presentation.showSettings },
            set: { if !$0 { presentation.showSettings = false } })
    }
    private func detailBinding(pad: Bool, mode: IOSLayoutMode) -> Binding<OccurrenceItem?> {
        Binding(
            get: { mode.isPad == pad ? presentation.detail : nil },
            set: { if $0 == nil { presentation.closeDetail() } })
    }

    private func applyLaunchPresets() {
        #if DEBUG
        IOSDemo.applyOrientation()
        let launch = IOSLaunchSheet.current
        if launch?.hasPrefix("settings") == true { presentation.openSettings() }
        if launch?.hasPrefix("smart-add") == true { presentation.openAI() }
        if let day = IOSDemo.calendarDay { viewContext.calendarDay = day }
        if let filter = IOSDemo.selectedItem { viewContext.noteSelection(filter) }
        if launch?.hasPrefix("detail-fields:") == true,
           let item = model.snapshot.item(occurrenceID: launch == "detail-fields:repeat" || launch == "detail-fields:repeat-rule" ? "od71" : "od70") {
            presentation.openDetail(item)
        }
        if launch == "delete-single" { model.deleteRequest = model.snapshot.item(occurrenceID: "od2") }
        if launch == "delete-repeat" { model.deleteRequest = model.snapshot.item(occurrenceID: "od3") }
        if launch?.hasSuffix("popover") == true || launch == "detail",
           let item = model.snapshot.item(occurrenceID: "od1") {
            presentation.openDetail(item)
        }
        if launch == "pomodoro-toast" { toast.show("已开始 25 分钟专注", anchor: model.pomodoro?.link?.occurrenceID ?? "od1") }
        if launch == "pomodoro-toast-bottom" { toast.show("已开始 25 分钟专注") }
        // 配合 BIANDAN_IOS_POMODORO=running：对另一条事项再点开始，截图被拦截的提示。
        if launch == "pomodoro-blocked", let other = model.snapshot.item(occurrenceID: "od2") {
            startPomodoro(minutes: 25, item: other, anchor: nil)
        }
        #endif
    }
}

/// iPhone：自绘悬浮胶囊 5 标签 + 左侧抽屉。
struct IOSTabView: View {
    @Environment(AppModel.self) private var model
    @State private var tab = 0
    @State private var drawerOpen = false
    @Environment(\.iosShowSettings) private var showSettings
    @Environment(\.iosShowAI) private var showAI

    private static let tabs: [(String, String)] = [
        ("清单", "checklist"), ("日历", "calendar"), ("四象限", "square.grid.2x2"), ("打卡", "checkmark.seal"), ("番茄钟", "timer"),
    ]

    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                IOSBackground()
                VStack(spacing: 0) {
                // 5 个页面放进系统 TabView（系统标签栏隐藏，底部仍是自绘的胶囊标签栏）。
                // 以前用 switch 切换，每切一次就把旧页面整个销毁、新页面从头建：NavigationStack、List、分段控件
                // 都是 UIKit 控件，创建很慢（Instruments 里单次最长 24.8 ms，超过一帧）。TabView 会把打开过的页面保留下来，
                // 再切回来不用重建，日历的年 / 月 / 周、列表滚动位置也不会被重置；
                // 切换时照常触发 onAppear / onDisappear（日历默认日期、番茄钟保持亮屏、卡片提示气泡都依赖它）。
                TabView(selection: $tab) {
                    page(0) { IOSListPage(onMenu: openDrawer, onAI: showAI, onAvatar: showSettings) }
                    page(1) { IOSCalendarPage(onMenu: openDrawer, onAI: showAI, onAvatar: showSettings) }
                    page(2) { IOSQuadrantPage(onMenu: openDrawer, onAI: showAI, onAvatar: showSettings) }
                    page(3) { IOSHabitPage(onMenu: openDrawer, onAI: showAI, onAvatar: showSettings) }
                    page(4) { IOSFocusPage(onMenu: openDrawer, onAI: showAI, onAvatar: showSettings) }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                tabBar
                }
                if drawerOpen {
                    Color.black.opacity(0.3).ignoresSafeArea()
                        .onTapGesture { withMotion(.easeOut(0.25)) { drawerOpen = false } }
                        .motionTransition(.opacity)
                    IOSDrawer { item in
                        switch IOSDrawerModel.destination(for: item) {
                        case .filter(let filter):
                            model.sidebarSelection = filter
                            tab = 0
                        case .tab(let n):
                            tab = n
                        }
                        withMotion(.easeOut(0.25)) { drawerOpen = false }
                    }
                    .frame(width: geo.size.width * 0.8)
                    .frame(maxHeight: .infinity)
                    .background(.ultraThinMaterial)
                    .motionTransition(.move(edge: .leading))
                }
            }
        }
        .environment(\.iosOpenFocusPage) { tab = 4 }
        .onChange(of: model.sidebarSelection) { _, new in
            // 时光轴里点「冲突」会直接改筛选，要回到清单页才看得到。
            if new == .conflicts, tab != 0 { tab = 0 }
        }
        .onAppear {
            // 从宽屏壳缩回来时，侧栏选中可能是只有 iPad 才有的页面，手机壳里要回到清单。
            if [nil, .quadrant, .calendar, .habits, .focus].contains(model.sidebarSelection) { model.sidebarSelection = .all }
            #if DEBUG
            if let t = IOSDemo.initialTab { tab = t }
            if IOSDemo.drawerOpen { drawerOpen = true }
            if let s = IOSDemo.selectedItem { model.sidebarSelection = s }
            #endif
        }
    }

    private func openDrawer() { withMotion(.easeOut(0.25)) { drawerOpen = true } }

    /// TabView 里的一页。外壳按序号比较，之后切标签不会再重算这一页；
    /// 「是不是当前页」放在外壳外面用环境值传进去，只有读它的地方（倒计时、循环动画）会刷新。
    private func page<Content: View>(_ index: Int, @ViewBuilder _ content: @escaping () -> Content) -> some View {
        IOSTabPageHost(index: index, content: content)
            .equatable()
            .environment(\.pageVisible, tab == index)
            .tag(index)
    }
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
/// iPhone TabView 里一页的外壳。
///
/// 页面接收 onMenu / onAI / onAvatar 这些闭包。SwiftUI 没法判断两个闭包是不是同一个，会当成每次都变了：
/// 不加这层外壳，每切一次标签（IOSTabView 的 body 重算），5 个页面的 body 都要跟着重算一遍，
/// 里面的 List 也要重新比对（Instruments 里 IOSCalendarPage、IOSQuadrantPage 切 1 次各算 1 次，单次最长 11–13 ms）。
/// 外壳只按序号比较，页面建好以后就不再因为切标签重算；页面自己读的数据（model、环境值）变了，照常刷新。
/// 闭包只在第一次建页面时取一次：openDrawer 改的是 IOSTabView 的 @State，showAI / showSettings 来自根视图，都不会变。
private struct IOSTabPageHost<Content: View>: View, Equatable {
    let index: Int
    let content: () -> Content

    init(index: Int, @ViewBuilder content: @escaping () -> Content) {
        self.index = index
        self.content = content
    }

    nonisolated static func == (lhs: Self, rhs: Self) -> Bool { lhs.index == rhs.index }

    var body: some View {
        content()
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            // TabView 默认给每页铺系统背景色，打卡、番茄钟页自己没画背景，这里垫上暖色渐变。
            .background { IOSBackground() }
            // 隐藏系统标签栏，只用 IOSTabView 自绘的胶囊标签栏。
            .toolbar(.hidden, for: .tabBar)
    }
}

@MainActor enum IOSBadge {
    static func count(_ model: AppModel, _ item: SidebarItem) -> Int {
        IOSDrawerModel.badge(item: item, counts: model.counts, conflictCount: model.scheduleConflicts.count)
    }
}

// MARK: - 环境值

private struct IOSLayoutModeKey: EnvironmentKey {
    static let defaultValue = IOSLayoutMode.compact
}
private struct IOSShowSettingsKey: EnvironmentKey {
    static let defaultValue: () -> Void = {}
}
private struct IOSRequestDeleteKey: EnvironmentKey {
    static let defaultValue: (OccurrenceItem) -> Void = { _ in }
}
private struct IOSShowAIKey: EnvironmentKey {
    static let defaultValue: () -> Void = {}
}
extension EnvironmentValues {
    /// 根视图按窗口宽度算出的布局模式。
    var iosLayoutMode: IOSLayoutMode {
        get { self[IOSLayoutModeKey.self] }
        set { self[IOSLayoutModeKey.self] = newValue }
    }
    /// 打开设置 sheet（弹层由根视图持有）。
    var iosShowSettings: () -> Void {
        get { self[IOSShowSettingsKey.self] }
        set { self[IOSShowSettingsKey.self] = newValue }
    }
    /// 详情页请求删除：先收起详情，再弹出删除确认。
    var iosRequestDelete: (OccurrenceItem) -> Void {
        get { self[IOSRequestDeleteKey.self] }
        set { self[IOSRequestDeleteKey.self] = newValue }
    }
    /// 打开智能添加 sheet。
    var iosShowAI: () -> Void {
        get { self[IOSShowAIKey.self] }
        set { self[IOSShowAIKey.self] = newValue }
    }
}

/// 手机壳里每页自带 NavigationStack；宽屏壳的详情栏已经有一个，不再嵌套。
struct IOSPhoneStack<Content: View>: View {
    @Environment(\.iosLayoutMode) private var mode
    private let content: Content
    init(@ViewBuilder content: () -> Content) { self.content = content() }
    var body: some View {
        if mode.isPad { content } else { NavigationStack { content } }
    }
}

extension View {
    /// 手机壳用自绘页头，隐藏系统导航栏；宽屏壳用系统导航栏。
    func iosHidesPhoneNavBar() -> some View { modifier(IOSHidesPhoneNavBar()) }
}

private struct IOSHidesPhoneNavBar: ViewModifier {
    @Environment(\.iosLayoutMode) private var mode
    func body(content: Content) -> some View {
        content.toolbar(mode.isPad ? .automatic : .hidden, for: .navigationBar)
    }
}
