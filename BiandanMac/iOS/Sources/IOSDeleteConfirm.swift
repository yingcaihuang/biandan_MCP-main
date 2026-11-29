import SwiftUI

/// 重复任务删除范围的一项：范围、标题（沿用核心 DeleteScope.title）和一句说明。
struct IOSDeleteOption: Equatable, Identifiable {
    let scope: DeleteScope
    let title: String
    let detail: String
    var id: DeleteScope { scope }
}

/// iOS 删除确认的纯逻辑：范围选项、按钮文案、影响范围文案。范围与调用的 API 与核心 DeleteTaskSheet 完全一致。
enum IOSDeleteRules {
    /// 非重复任务没有范围可选；重复任务给出核心支持的全部三种范围。
    static func options(repeating: Bool, from start: LocalDate?) -> [IOSDeleteOption] {
        guard repeating else { return [] }
        return DeleteScope.allCases.map { IOSDeleteOption(scope: $0, title: $0.title, detail: detail($0, from: start)) }
    }
    static func detail(_ scope: DeleteScope, from start: LocalDate?) -> String {
        switch scope {
        case .occurrence: return "只删除这一次，系列里其他日期保留。"
        case .futurePending:
            if let start { return "从 \(start.iso) 起，未完成的实例会被删除，已完成的保留。" }
            return "本次起，未完成的实例会被删除，已完成的保留。"
        case .series: return "删除这个重复任务的全部实例和任务本身。"
        }
    }
    /// 红色删除按钮的文案：重复任务随范围变化。
    static func confirmTitle(repeating: Bool, scope: DeleteScope) -> String {
        guard repeating else { return "删除" }
        switch scope {
        case .occurrence: return "删除本次"
        case .futurePending: return "删除本次及之后"
        case .series: return "删除整个系列"
        }
    }
    static func headline(repeating: Bool) -> String { repeating ? "删除重复日程？" : "删除这条日程？" }
    static func impactText(_ plan: DeletePlan) -> String {
        "将删除 \(plan.occurrenceIDs.count) 个执行实例" + (plan.deletesTaskDefinition ? "，并删除任务定义。" : "，保留任务定义。")
    }
    /// 弹层高度 = 内容高度 + 拖拽条留白。
    static func detentHeight(content: CGFloat) -> CGFloat { ceil(content) + 28 }
}

/// iOS 删除确认：iPhone 为按内容高度的半屏 sheet，iPad 为居中紧凑表单。
struct IOSDeleteConfirmView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    let item: OccurrenceItem
    @State private var scope: DeleteScope = .occurrence
    @State private var plan: DeletePlan?
    @State private var loading = false
    @State private var working = false
    @State private var contentHeight: CGFloat = 420

    private var repeating: Bool { item.task.isRepeating }

    var body: some View {
        ScrollView {
            content
                .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { contentHeight = $0 }
        }
        .scrollBounceBehavior(.basedOnSize)
        .iosBackground()
        .iosOperationAlert()
        .tint(Theme.accent)
        .presentationDetents([.height(IOSDeleteRules.detentHeight(content: contentHeight))])
        .presentationDragIndicator(.visible)
        .presentationCornerRadius(28)
        .iosCompactSheetSizing()
        .interactiveDismissDisabled(working)
        .onAppear { model.operationError = nil }
        .task(id: scope) { await refresh() }
    }

    private var content: some View {
        VStack(spacing: 16) {
            VStack(spacing: 6) {
                Image(systemName: "trash.fill")
                    .font(.system(size: 20, weight: .semibold)).foregroundStyle(Theme.overdue)
                    .frame(width: 46, height: 46).background(Theme.overdue.opacity(0.12), in: Circle())
                Text(IOSDeleteRules.headline(repeating: repeating)).font(.title3.weight(.bold)).foregroundStyle(Theme.text)
                Text("删除会同步到云端和其他设备。").font(.footnote).foregroundStyle(Theme.subtext)
            }
            .padding(.top, 18)
            target
            if repeating { scopeList }
            impact
            VStack(spacing: 10) {
                Button { confirm() } label: {
                    HStack(spacing: 8) {
                        if working { ProgressView().controlSize(.small).tint(.white) }
                        Text(IOSDeleteRules.confirmTitle(repeating: repeating, scope: scope))
                    }
                    .font(.system(size: 17, weight: .semibold)).foregroundStyle(.white)
                    .frame(maxWidth: .infinity, minHeight: 50)
                    .background(Theme.overdue.opacity(canConfirm ? 1 : 0.4), in: Capsule())
                }
                .disabled(!canConfirm)
                Button { dismiss() } label: {
                    Text("取消").font(.system(size: 17, weight: .medium)).foregroundStyle(Theme.text)
                        .frame(maxWidth: .infinity, minHeight: 48).iosGlassCapsule()
                }
                .disabled(working)
            }
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 20).padding(.bottom, 16)
        .frame(minWidth: 0, idealWidth: 440, maxWidth: 480)
        .frame(maxWidth: .infinity)
    }

    private var canConfirm: Bool { !working && !loading && plan != nil }

    private var target: some View {
        let list = model.snapshot.list(item.task.id3)
        let draft = IOSTaskDraft(item: item)
        return HStack(alignment: .top, spacing: 10) {
            Circle().fill(list?.swatch ?? Theme.subtext).frame(width: 10, height: 10).padding(.top, 6)
            VStack(alignment: .leading, spacing: 4) {
                Text(item.task.taskTitle.isEmpty ? "（无标题）" : item.task.taskTitle)
                    .font(.system(size: 16, weight: .semibold)).foregroundStyle(Theme.text).lineLimit(2)
                Text(IOSScheduleEditor.summary(draft, today: model.today))
                    .font(.system(size: 13)).foregroundStyle(Theme.subtext).lineLimit(2)
                if let list { IOSCategoryTag(name: list.displayName, color: list.swatch) }
            }
            Spacer(minLength: 0)
        }
        .padding(14).frame(maxWidth: .infinity, alignment: .leading).iosGlassCard()
        .accessibilityElement(children: .combine)
    }

    private var scopeList: some View {
        VStack(spacing: 0) {
            let options = IOSDeleteRules.options(repeating: repeating, from: item.occurrence.startDate)
            ForEach(Array(options.enumerated()), id: \.element.id) { index, option in
                if index > 0 { Divider().padding(.leading, 44) }
                Button { scope = option.scope } label: {
                    HStack(alignment: .top, spacing: 12) {
                        Image(systemName: scope == option.scope ? "largecircle.fill.circle" : "circle")
                            .font(.system(size: 20))
                            .foregroundStyle(scope == option.scope ? IOSColors.selectedOrange : Theme.subtext)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(option.title).font(.system(size: 15, weight: .semibold)).foregroundStyle(Theme.text)
                            Text(option.detail).font(.system(size: 12.5)).foregroundStyle(Theme.subtext)
                                .multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                        }
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 14).padding(.vertical, 11).contentShape(Rectangle())
                }
                .buttonStyle(.plain).disabled(working)
                .accessibilityAddTraits(scope == option.scope ? .isSelected : [])
            }
        }
        .iosGlassCard()
    }

    private var impact: some View {
        HStack(spacing: 6) {
            if loading {
                ProgressView().controlSize(.small)
                Text("正在计算影响范围…")
            } else if let plan {
                Image(systemName: "info.circle")
                Text(IOSDeleteRules.impactText(plan))
            } else {
                Text("无法计算影响范围")
            }
            Spacer(minLength: 0)
        }
        .font(.system(size: 12.5)).foregroundStyle(Theme.subtext).padding(.horizontal, 4)
    }

    private func refresh() async {
        loading = true
        #if DEBUG
        if IOSDemo.isEnabled {
            let count = scope == .series ? 12 : (scope == .futurePending ? 5 : 1)
            plan = DeletePlan(taskID: item.task.id1, title: item.task.taskTitle, scope: scope,
                              occurrenceIDs: (0..<count).map { "demo\($0)" },
                              deletesTaskDefinition: !repeating || scope == .series)
            loading = false
            return
        }
        #endif
        plan = await model.deletePlan(item, scope: scope)
        loading = false
    }

    private func confirm() {
        working = true
        Task {
            let ok = await model.deleteTask(item, scope: scope)
            working = false
            if ok {
                IOSHaptics.success()
                dismiss()
            }
        }
    }
}

extension View {
    /// iPad 上按内容大小居中显示的紧凑表单（iOS 18+）；iPhone 保持半屏 sheet。
    @ViewBuilder func iosCompactSheetSizing() -> some View {
        if #available(iOS 18.0, *), UIDevice.current.userInterfaceIdiom == .pad {
            self.presentationSizing(.fitted)
        } else {
            self
        }
    }
}
