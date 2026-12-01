import SwiftUI

/// 添加待办弹层。iPhone 半屏 / 全屏两档，iPad 为表单式居中弹层。
/// 输入框用本地规则自动识别日期、时刻、重复、分类和重要 / 紧急；手动改过的分组不会被再次覆盖。
struct IOSComposeView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @Environment(\.iosTaskWriter) private var makeWriter
    let preset: NewTaskPreset
    @Binding var detent: PresentationDetent
    @State private var draft: IOSTaskDraft
    @State private var touched: Set<IOSDraftField> = []
    @State private var input = ""
    /// 规则识别出并自动填入的地点（用户手动改过地点后不再覆盖）。
    @State private var autoPlace: String?
    @State private var placeTask: Task<Void, Never>?
    @State private var sending = false
    @State private var showList = false
    @State private var showQuadrant = false
    @State private var subtasksOpen = false
    @State private var timeOpen = false
    @State private var locationOpen = false
    @State private var remarkOpen = false
    @State private var moreOpen = false
    /// 已经写了内容时点「取消」先问一下，免得手滑丢掉。
    @State private var confirmDiscard = false
    @FocusState private var focused: Bool

    init(preset: NewTaskPreset, detent: Binding<PresentationDetent>) {
        self.preset = preset
        _detent = detent
        var initial = IOSTaskDraft(preset: preset)
        #if DEBUG
        if IOSDemo.isEnabled { IOSDemo.decorateCompose(&initial) }
        #endif
        _draft = State(initialValue: initial)
        let launch = IOSLaunchSheet.current
        _timeOpen = State(initialValue: launch == "compose-dates")
        _moreOpen = State(initialValue: launch == "compose-more")
    }

    private var expanded: Bool { detent == .large }
    private var canSend: Bool { !draft.trimmedTitle.isEmpty && draft.coordinateError == nil && !sending }
    /// 写过东西（输入框、备注、子任务）才算有内容；只改了分类、日期这类不问，直接关。
    private var hasContent: Bool {
        !input.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            || !draft.remark.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            || !draft.subtasks.isEmpty
    }

    var body: some View {
        VStack(spacing: 0) {
            header
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    inputField
                    chipRow
                    Divider()
                    rows
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 24)
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .padding(.top, 8)
        .background(Theme.background.ignoresSafeArea())
        .iosOperationAlert()
        .onAppear {
            // 默认分类是待建的「工作」、而「工作」其实已经有了：换成真实 ID，选择器里才对得上。
            draft.listID = model.snapshot.resolvedListID(draft.listID)
            if IOSLaunchSheet.current == nil { focused = true }
        }
    }

    // MARK: 顶栏

    private var header: some View {
        HStack {
            Button {
                withMotion(.gentle) { detent = expanded ? .medium : .large }
            } label: {
                Label(expanded ? "收起" : "展开",
                      systemImage: expanded ? "arrow.down.right.and.arrow.up.left" : "arrow.up.left.and.arrow.down.right")
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(.secondary)
            }
            Spacer()
            HStack(spacing: 10) {
                // 取消：和智能添加右上角的关闭按钮同一个样子（浅灰圆底 ×），放在发送箭头左边。
                Button(action: cancel) {
                    Image(systemName: "xmark")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundStyle(Theme.subtext)
                        .frame(width: 36, height: 36)
                        .background(Color.primary.opacity(0.06), in: Circle())
                        .contentShape(Circle())
                }
                .buttonStyle(.plain)
                .disabled(sending)
                .accessibilityLabel("取消")
                Button(action: send) {
                    Image(systemName: sending ? "ellipsis" : "arrow.up")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundStyle(.white)
                        .frame(width: 36, height: 36)
                        .background(canSend ? IOSColors.selectedOrange : Color.gray.opacity(0.4), in: Circle())
                }
                .disabled(!canSend)
                .accessibilityLabel("发送")
            }
        }
        // 标题叠在中间：右边两个按钮比左边宽，用 Spacer 夹着会偏左。
        .overlay {
            Text("添加待办").font(.system(size: 17, weight: .semibold)).allowsHitTesting(false)
        }
        .padding(.horizontal, 20)
        .padding(.top, 14)
        .padding(.bottom, 8)
        .alert("放弃这条待办？", isPresented: $confirmDiscard) {
            Button("放弃", role: .destructive) { dismiss() }
            Button("继续编辑", role: .cancel) {}
        } message: {
            Text("写的内容不会保存。")
        }
    }

    private func cancel() {
        if hasContent { confirmDiscard = true } else { dismiss() }
    }

    // MARK: 地点识别
    /// 稍等输入停下后识别地点，填入地点名，并（设置允许时）在地图上查坐标。
    private func recognizePlace(in text: String) {
        placeTask?.cancel()
        guard !touched.contains(.location) else { return }
        let place = IOSPlaceRecognizer.place(in: text)
        guard let place else {
            // 之前自动填的地点已不在文字里：撤销。
            if autoPlace != nil, draft.locationName == autoPlace {
                draft.locationName = ""; draft.latitude = nil; draft.longitude = nil
            }
            autoPlace = nil
            return
        }
        if draft.locationName != place {
            draft.locationName = place; draft.latitude = nil; draft.longitude = nil
        }
        autoPlace = place
        guard model.autoLocateCapturePlace, !draft.hasCoordinate else { return }
        placeTask = Task {
            try? await Task.sleep(for: .milliseconds(600))
            guard !Task.isCancelled else { return }
            let found = await PlaceLocator.locate(place)
            guard !Task.isCancelled, !touched.contains(.location), draft.locationName == place, let found else { return }
            draft.latitude = found.latitude
            draft.longitude = found.longitude
        }
    }

    // MARK: 输入

    private var inputField: some View {
        VStack(alignment: .leading, spacing: 6) {
            TextField("输入时间和事项，自动识别", text: $input, axis: .vertical)
                .font(.system(size: 18))
                .lineLimit(1...4)
                .focused($focused)
                .submitLabel(.send)
                .onSubmit { if canSend { send() } }
                .onChange(of: input) { _, text in
                    let parsed = model.parseQuickAdd(text)
                    draft = draft.applying(parsed: parsed, touched: touched)
                    recognizePlace(in: parsed.title)
                }
            let hint = input.trimmingCharacters(in: .whitespaces).isEmpty ? "" : model.quickAddHint(model.parseQuickAdd(input), preset: preset)
            if !hint.isEmpty {
                Text(hint).font(.footnote).foregroundStyle(IOSColors.selectedOrange).lineLimit(2)
            }
        }
    }

    private var chipRow: some View {
        HStack(spacing: 8) {
            Button { showList = true } label: {
                let list = model.snapshot.list(draft.listID)
                IOSChip(icon: "folder.fill", title: list?.isDefault == false ? list?.displayName : nil, tint: list?.swatch ?? .secondary)
                    .accessibilityLabel("分类：\(list?.displayName ?? "未分类")")
            }
            .buttonStyle(.plain)
            .popover(isPresented: $showList) {
                IOSListPopover(lists: model.snapshot.lists,
                               selection: Binding(get: { draft.listID }, set: { draft.listID = $0; touched.insert(.list) }),
                               forNewTask: true) {
                    showList = false
                }
            }
            Button { showQuadrant = true } label: {
                IOSChip(icon: "square.grid.2x2.fill", tint: draft.quadrant.tint, active: draft.quadrant != .neither)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("四象限：\(draft.quadrant.title)")
            .popover(isPresented: $showQuadrant) {
                IOSQuadrantPopover(quadrant: Binding(get: { draft.quadrant }, set: { draft.quadrant = $0; touched.insert(.quadrant) })) {
                    showQuadrant = false
                }
            }
            Button { draft.collected.toggle() } label: {
                IOSChip(icon: draft.collected ? "star.fill" : "star", active: draft.collected)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(draft.collected ? "取消收藏" : "收藏")
            Spacer(minLength: 4)
            IOSReminderMenu(draft: $draft) { touched.insert(.reminder) }.layoutPriority(2)
            IOSDateMenu(draft: $draft, today: model.today) { touched.insert(.date) }.layoutPriority(2)
        }
    }

    // MARK: 展开行

    private var rows: some View {
        VStack(spacing: 0) {
            IOSExpandRow(icon: "checklist", title: "完成目标", value: IOSGoalEditor<EmptyView>.summary(draft),
                         expanded: $subtasksOpen) {
                IOSGoalEditor(draft: $draft) { IOSSubtaskEditor(subtasks: $draft.subtasks) }
            }
            Divider()
            IOSExpandRow(icon: "clock", title: "时间", value: IOSScheduleEditor.summary(draft, today: model.today),
                         expanded: $timeOpen) {
                IOSScheduleEditor(draft: $draft, today: model.today) { touched.formUnion([.date, .time, .repeatRule]) }
            }
            Divider()
            IOSExpandRow(icon: "mappin.and.ellipse", title: "地点", value: draft.hasLocation ? draft.locationName : "无地点",
                         expanded: $locationOpen) {
                IOSLocationRow(draft: $draft, showsCoordinates: false) { touched.insert(.location); placeTask?.cancel() }
            }
            Divider()
            IOSExpandRow(icon: "text.alignleft", title: "备注", value: draft.remark.isEmpty ? nil : draft.remark,
                         expanded: $remarkOpen) {
                TextField("添加备注", text: $draft.remark, axis: .vertical)
                    .font(.system(size: 16))
                    .lineLimit(3...10)
            }
            Divider()
            IOSExpandRow(icon: "ellipsis.circle", title: "更多选项",
                         value: draft.remindEnabled || draft.hasCoordinate ? "已设置" : nil, expanded: $moreOpen) {
                IOSReminderEditor(draft: $draft, today: model.today) { touched.insert(.reminder) }
                Divider()
                IOSCoordinateEditor(draft: $draft) { touched.insert(.location); placeTask?.cancel() }
            }
        }
    }

    // MARK: 发送

    private func send() {
        guard canSend else { return }
        sending = true
        Task {
            let ok = await makeWriter(model).create(draft)
            sending = false
            if ok { dismiss() }
        }
    }
}

// MARK: - 共用

extension View {
    /// 操作失败提示。弹层里的页面必须自己挂一个：根视图的提示无法盖在已显示的弹层上。
    func iosOperationAlert() -> some View { modifier(IOSOperationAlert()) }

    /// iPad 上用页面式大弹层（iOS 18+，约占窗口 9 成）：只给字段多的导入向导 / 编辑来源 / 日志 / 预览用：详情、新建、智能添加、导入向导等字段多的页面用它。
    @ViewBuilder func iosLargeSheetSizing() -> some View {
        if #available(iOS 18.0, *), UIDevice.current.userInterfaceIdiom == .pad {
            self.presentationSizing(.page)
        } else {
            self
        }
    }
    /// iPad 上用表单式居中弹层（iOS 18+）；iPhone 保持半屏 / 全屏。
    @ViewBuilder func iosFormSheetSizing() -> some View {
        if #available(iOS 18.0, *), UIDevice.current.userInterfaceIdiom == .pad {
            self.presentationSizing(.form)
        } else {
            self
        }
    }
}

private struct IOSOperationAlert: ViewModifier {
    @Environment(AppModel.self) private var model
    func body(content: Content) -> some View {
        content.alert("操作失败", isPresented: Binding(get: { model.operationError != nil },
                                                     set: { if !$0 { model.operationError = nil } })) {
            Button("好") { model.operationError = nil }
        } message: {
            Text(model.operationError ?? "")
        }
    }
}

/// 仅 Debug 演示模式：BIANDAN_IOS_SHEET=compose|compose-full|detail|list-popover|quadrant-popover，启动时直接打开对应界面。
enum IOSLaunchSheet {
    static var current: String? {
        #if DEBUG
        return IOSDemo.isEnabled ? IOSDemo.sheet : nil
        #else
        return nil
        #endif
    }
}
