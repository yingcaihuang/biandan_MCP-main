import SwiftUI

// MARK: - 打开详情

private struct IOSOpenDetailKey: EnvironmentKey {
    static let defaultValue: (OccurrenceItem) -> Void = { _ in }
}

extension EnvironmentValues {
    /// 点待办行时打开详情。由根视图 `IOSSignedInRoot` 持有弹层：iPhone 全屏，iPad 居中表单 sheet。
    var iosOpenDetail: (OccurrenceItem) -> Void {
        get { self[IOSOpenDetailKey.self] }
        set { self[IOSOpenDetailKey.self] = newValue }
    }
}

extension View {
    /// 点整行打开详情（行内的完成圆圈等按钮仍然优先响应）。
    func iosOpensDetail(_ item: OccurrenceItem) -> some View { modifier(IOSOpensDetail(item: item)) }
}

private struct IOSOpensDetail: ViewModifier {
    @Environment(\.iosOpenDetail) private var open
    let item: OccurrenceItem
    func body(content: Content) -> some View {
        content
            .contentShape(Rectangle())
            .onTapGesture { open(item) }
            .accessibilityAddTraits(.isButton)
    }
}

private struct IOSOpenRepeatKey: EnvironmentKey {
    static let defaultValue: (OccurrenceItem) -> Void = { _ in }
}

extension EnvironmentValues {
    /// 打开详情并展开「时间 / 重复」区（快捷操作面板的「重复规则」使用）。
    var iosOpenRepeat: (OccurrenceItem) -> Void {
        get { self[IOSOpenRepeatKey.self] }
        set { self[IOSOpenRepeatKey.self] = newValue }
    }
}

// MARK: - 详情编辑

enum IOSDetailPresentation: Equatable { case fullScreen, sheet }


/// 待办详情：编辑标题、清单、四象限、收藏、提醒、子任务、时间 / 重复、地点和备注，点「保存」一次写入。
struct IOSTaskDetailView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @Environment(\.iosRequestDelete) private var requestDeleteAction
    @Environment(\.iosTaskWriter) private var makeWriter
    let item: OccurrenceItem
    /// 弹出形态：iPhone 全屏，iPad 居中表单 sheet。
    var presentation: IOSDetailPresentation = .fullScreen
    @State private var base: IOSTaskDraft
    @State private var draft: IOSTaskDraft
    @State private var saving = false
    @State private var confirmDiscard = false
    @State private var showList = false
    @State private var showQuadrant = false
    @State private var subtasksOpen = false
    @State private var timeOpen = false
    @State private var remindOpen = false
    @State private var locationOpen = false
    @State private var remarkOpen = false

    init(item: OccurrenceItem, presentation: IOSDetailPresentation = .fullScreen, openTime: Bool = false) {
        self.item = item
        self.presentation = presentation
        let initial = IOSTaskDraft(item: item)
        _base = State(initialValue: initial)
        _draft = State(initialValue: initial)
        let launch = IOSLaunchSheet.current
        _subtasksOpen = State(initialValue: launch == "detail" && !initial.subtasks.isEmpty)
        _timeOpen = State(initialValue: launch == "detail" || openTime || launch == "detail-fields:time" || launch?.hasPrefix("detail-fields:repeat") == true)
        _remindOpen = State(initialValue: launch == "detail-fields:remind")
        _locationOpen = State(initialValue: launch == "detail-fields:location")
        if launch == "detail-fields:goal" { _subtasksOpen = State(initialValue: true) }
    }

    private var current: OccurrenceItem { model.snapshot.item(occurrenceID: item.id) ?? item }
    private var dirty: Bool { draft != base }
    private var canSave: Bool { dirty && !draft.trimmedTitle.isEmpty && draft.coordinateError == nil && !saving }

    var body: some View {
        VStack(spacing: 0) {
            header
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    statusTag
                    TextField("待办标题", text: $draft.title, axis: .vertical)
                        .font(.system(size: 22, weight: .semibold))
                        .lineLimit(1...4)
                    chipRow
                    progressSection
                    Divider()
                    rows
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 32)
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .padding(.top, 8)
        .background(Theme.background.ignoresSafeArea())
        .iosOperationAlert()
        .interactiveDismissDisabled(presentation == .sheet && dirty)
        .confirmationDialog("有未保存的修改", isPresented: $confirmDiscard, titleVisibility: .visible) {
            Button("放弃修改", role: .destructive) { close() }
            Button("继续编辑", role: .cancel) {}
        }
        .task {
            switch IOSLaunchSheet.current {
            case "list-popover": try? await Task.sleep(for: .milliseconds(700)); showList = true
            case "quadrant-popover": try? await Task.sleep(for: .milliseconds(700)); showQuadrant = true
            default: break
            }
        }
    }

    // MARK: 顶栏

    private var header: some View {
        HStack(spacing: 12) {
            Button {
                if dirty { confirmDiscard = true } else { close() }
            } label: {
                Label(presentation == .sheet ? "关闭" : "收起", systemImage: presentation == .sheet ? "xmark" : "chevron.down")
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(.secondary)
            }
            Spacer()
            Menu {
                Button(current.status == .pending ? "标记完成" : "恢复为待办",
                       systemImage: current.status == .pending ? "checkmark.circle" : "arrow.uturn.backward") {
                    let completing = current.status == .pending
                    Task {
                        await model.toggleCompletion(current)
                        // 菜单里没有圆圈可以弹：完成成功后轻震一下，标题上方的「已完成」标签弹出来。
                        if completing, current.status == .completed, MotionSettings.shared.celebrateActive {
                            IOSHaptics.success()
                        }
                    }
                }
                if current.status == .pending {
                    Button("放弃本次", systemImage: "forward.end") { Task { await model.abandon(current) } }
                    if current.progress.completedCount > 0 {
                        Button("清零进度", systemImage: "arrow.counterclockwise") { Task { await model.reopen(current) } }
                    }
                }
                Button("删除…", systemImage: "trash", role: .destructive) { requestDelete() }
            } label: {
                Image(systemName: "ellipsis")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(.primary)
                    .frame(width: 36, height: 36)
                    .background(Color.primary.opacity(0.06), in: Circle())
            }
            .accessibilityLabel("更多")
            Button(action: save) {
                Text(saving ? "保存中" : "保存")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16)
                    .frame(height: 36)
                    .background(canSave ? IOSColors.selectedOrange : Color.gray.opacity(0.4), in: Capsule())
            }
            .disabled(!canSave)
        }
        .padding(.horizontal, 20)
        .padding(.top, 8)
        .padding(.bottom, 8)
    }

    /// 完成 / 恢复时标签用 Q弹 弹簧弹出（「精简」档淡入，「关闭」档直接出现）。
    @ViewBuilder private var statusTag: some View {
        statusTagContent.motionAnimation(.bouncy, value: current.status)
    }

    @ViewBuilder private var statusTagContent: some View {
        let pop = AnyTransition.scale(scale: 0.6, anchor: .leading).combined(with: .opacity)
        switch current.status {
        case .pending: EmptyView()
        case .completed: Text("已完成").font(.footnote.weight(.semibold)).foregroundStyle(IOSColors.selectedOrange)
            .motionTransition(pop)
        case .abandoned: Text("已放弃").font(.footnote.weight(.semibold)).foregroundStyle(.secondary)
            .motionTransition(pop)
        }
    }

    // MARK: 胶囊

    private var chipRow: some View {
        HStack(spacing: 8) {
            Button { showList = true } label: {
                let list = model.snapshot.list(draft.listID)
                IOSChip(icon: "folder.fill", title: list?.displayName ?? "未分类", tint: list?.swatch ?? .secondary)
            }
            .buttonStyle(.plain)
            .popover(isPresented: $showList) {
                IOSListPopover(lists: model.snapshot.lists, selection: $draft.listID) { showList = false }
            }
            Button { showQuadrant = true } label: {
                IOSChip(icon: "square.grid.2x2.fill", tint: draft.quadrant.tint, active: draft.quadrant != .neither)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("四象限：\(draft.quadrant.title)")
            .popover(isPresented: $showQuadrant) {
                IOSQuadrantPopover(quadrant: $draft.quadrant) { showQuadrant = false }
            }
            Button { draft.collected.toggle() } label: {
                IOSChip(icon: draft.collected ? "star.fill" : "star", active: draft.collected)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(draft.collected ? "取消收藏" : "收藏")
            Spacer(minLength: 4)
            IOSReminderMenu(draft: $draft)
        }
    }

    // MARK: 展开行

    private var rows: some View {
        let done = current.progress.completedSubtaskIndices
        return VStack(spacing: 0) {
            IOSExpandRow(icon: "checklist", title: "完成目标",
                         value: draft.goalMode == .checklist && !draft.cleanSubtasks.isEmpty
                             ? "\(current.progress.completedCount)/\(draft.cleanSubtasks.count)" : IOSGoalEditor<EmptyView>.summary(draft),
                         expanded: $subtasksOpen) {
                IOSGoalEditor(draft: $draft) { subtaskList(done: done) }
            }
            Divider()
            IOSExpandRow(icon: "clock", title: "时间", value: IOSScheduleEditor.summary(draft, today: model.today),
                         expanded: $timeOpen) {
                IOSScheduleEditor(draft: $draft, today: model.today, lockedRepeating: item.task.isRepeating)
                if item.task.isRepeating {
                    Text("重复待办改日期只影响本次；改重复规则从今天起生效。").font(.footnote).foregroundStyle(.secondary)
                }
            }
            Divider()
            IOSExpandRow(icon: "bell", title: "时间提醒",
                         value: draft.remindEnabled ? draft.reminder.title : "未开启", expanded: $remindOpen) {
                IOSReminderEditor(draft: $draft, today: model.today)
            }
            Divider()
            IOSExpandRow(icon: "mappin.and.ellipse", title: "地点", value: draft.hasLocation ? draft.locationName : "无地点",
                         expanded: $locationOpen) {
                IOSLocationRow(draft: $draft)
            }
            Divider()
            IOSExpandRow(icon: "text.alignleft", title: "备注", value: draft.remark.isEmpty ? nil : draft.remark,
                         expanded: $remarkOpen) {
                TextField("添加备注", text: $draft.remark, axis: .vertical)
                    .font(.system(size: 16))
                    .lineLimit(3...10)
            }
            let attachments = item.task.content.attachments
            if !attachments.isEmpty {
                Divider()
                HStack(alignment: .top, spacing: 10) {
                    Image(systemName: "paperclip").frame(width: 22).foregroundStyle(.secondary)
                    VStack(alignment: .leading, spacing: 4) {
                        Text("附件（只读）").foregroundStyle(.primary)
                        ForEach(attachments, id: \.self) { Text($0).font(.footnote).foregroundStyle(.secondary) }
                    }
                    Spacer()
                }
                .font(.system(size: 16))
                .padding(.vertical, 12)
            }
        }
    }

    /// 本次进度：按次数的目标可以直接记次数（立即生效，与 macOS「本次操作」一致）。
    @ViewBuilder private var progressSection: some View {
        let progress = current.progress
        if !current.task.goal.isChecklist, progress.targetCount > 1, current.status != .abandoned {
            Stepper(value: Binding(get: { progress.completedCount },
                                   set: { count in Task { await model.setCount(current, count: count) } }),
                    in: 0...progress.targetCount) {
                Text(verbatim: "已完成 \(progress.completedCount) / \(progress.targetCount) 次")
            }
            .font(.system(size: 16))
        }
    }
    /// 已保存的子任务可以直接勾选（立即生效）；有未保存的子任务改动时先保存再勾选。
    private func subtaskList(done: [Int]) -> some View {
        let unchanged = draft.subtasks == base.subtasks && draft.goalMode == base.goalMode
        return VStack(alignment: .leading, spacing: 8) {
            ForEach(draft.subtasks.indices, id: \.self) { index in
                let checked = done.contains(index)
                HStack(spacing: 8) {
                    Button {
                        Task { await model.setSubtask(current, index: index, checked: !checked) }
                    } label: {
                        Image(systemName: checked ? "checkmark.circle.fill" : "circle")
                            .foregroundStyle(checked ? IOSColors.selectedOrange : Color.secondary)
                    }
                    .buttonStyle(.plain)
                    .disabled(!unchanged)
                    .accessibilityLabel(checked ? "取消勾选" : "勾选")
                    TextField("子任务", text: Binding(get: { draft.subtasks.indices.contains(index) ? draft.subtasks[index] : "" },
                                                    set: { if draft.subtasks.indices.contains(index) { draft.subtasks[index] = $0 } }))
                    Button { draft.subtasks.remove(at: index) } label: {
                        Image(systemName: "minus.circle.fill").foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("删除子任务")
                }
            }
            IOSSubtaskAdder(subtasks: $draft.subtasks)
            if !unchanged && !draft.subtasks.isEmpty {
                Text("保存后才能勾选新增或改过的子任务。").font(.footnote).foregroundStyle(.secondary)
            }
        }
        .font(.system(size: 16))
    }

    // MARK: 动作

    private func close() { dismiss() }

    private func save() {
        guard canSave else { return }
        saving = true
        Task {
            let ok = await makeWriter(model).save(draft, from: current)
            saving = false
            guard ok else { return }
            dismiss()
        }
    }

    /// 删除确认弹层挂在根视图上；详情（全屏或 sheet）要先收起，根视图在收起动画结束后弹出确认。
    private func requestDelete() {
        requestDeleteAction(current)
    }
}
/// 只有一行「添加子任务」输入框。
struct IOSSubtaskAdder: View {
    @Binding var subtasks: [String]
    @State private var newTitle = ""

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: "plus.circle.fill").foregroundStyle(IOSColors.selectedOrange)
            TextField("添加子任务", text: $newTitle)
                .submitLabel(.done)
                .onSubmit(commit)
            if !newTitle.trimmingCharacters(in: .whitespaces).isEmpty {
                Button("添加", action: commit).font(.subheadline.weight(.semibold))
            }
        }
    }

    private func commit() {
        let text = newTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        subtasks.append(text)
        newTitle = ""
    }
}
