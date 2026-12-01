import SwiftUI

/// 卡片上快捷操作弹出的面板。
enum CardQuickAction: Hashable {
    case reschedule, list, quadrant, pomodoro
}

/// 卡片右下角的快捷操作条：改期、移到分类、移到象限、番茄钟、收藏。
/// 鼠标移到卡片上或选中卡片时出现；面板沿用右键菜单的组件，行为与右键菜单一致。
struct CardQuickActions: View {
    @Environment(AppModel.self) private var model
    let item: OccurrenceItem
    @Binding var open: CardQuickAction?

    var body: some View {
        let task = item.task
        let pending = item.status == .pending
        let starIcon = task.collected ? "star.fill" : "star"
        let starHelp = task.collected ? "取消收藏" : "收藏"
        let focusing = model.pomodoro?.link?.occurrenceID == item.id
        let pomodoroHelp = focusing ? "查看番茄钟" : "开始番茄钟"
        HStack(spacing: 1) {
            if pending {
                QuickActionButton(icon: "calendar", help: "改期", active: open == .reschedule) { open = .reschedule }
                    .popover(isPresented: presented(.reschedule), arrowEdge: .bottom) { reschedulePanel }
            }
            QuickActionButton(icon: "folder", help: "移到分类", active: open == .list) { open = .list }
                .popover(isPresented: presented(.list), arrowEdge: .bottom) { listPanel }
            if pending {
                QuickActionButton(icon: "square.grid.2x2", help: "移到象限", active: open == .quadrant) { open = .quadrant }
                    .popover(isPresented: presented(.quadrant), arrowEdge: .bottom) { quadrantPanel }
            }
            if pending {
                QuickActionButton(icon: "timer", help: pomodoroHelp, active: open == .pomodoro || focusing) {
                    open = .pomodoro
                }
                .popover(isPresented: presented(.pomodoro), arrowEdge: .bottom) { pomodoroPanel }
            }
            QuickActionButton(icon: starIcon, help: starHelp, active: task.collected, activeTint: Theme.accent) {
                let id = task.id1
                let collected = !task.collected
                Task { await model.updateTask(id, collected: collected) }
            }
        }
        .padding(2)
        .floatingSurface(Capsule(), shadowRadius: 3, shadowOpacity: 0.1)
    }

    private func presented(_ action: CardQuickAction) -> Binding<Bool> {
        Binding(get: { open == action }, set: { shown in
            if !shown, open == action { open = nil }
        })
    }

    private func run(_ body: @escaping @MainActor () async -> Void) {
        open = nil
        Task { @MainActor in await body() }
    }

    // MARK: 改期

    /// 粒子滑杆在今天 / 明天 / 下周一之间选，再点「改到 X」（和 iPhone 待办行的改期一致）。
    private var reschedulePanel: some View {
        let task = item.task
        let today = model.today
        let current: LocalDate? = task.undated ? nil : item.occurrence.startDate
        let target = item
        let taskID = task.id1
        return CardReschedulePanel(
            choices: QuickRescheduleChoice.make(today: today, nextMonday: OccurrenceContextMenu.nextMonday(after: today),
                                                current: current),
            caption: task.isRepeating ? "改期（只改这一次）" : "改期",
            canClear: !task.isRepeating && !task.undated,
            onPick: { day in run { await model.rescheduleKeepingSpan(target, to: day) } },
            onClear: { run { await model.clearSchedule(taskID) } })
    }

    // MARK: 分类

    /// 色点星云胶囊选分类，再点「移到「X」」（和 iPhone 待办行的分类一致）。
    private var listPanel: some View {
        let taskID = item.task.id1
        return CardListPanel(lists: model.snapshot.choiceLists, current: item.task.id3, counts: model.counts.perList,
                             onPick: { id in run { await model.moveTask(taskID, to: id) } },
                             onNew: { showListEditor() })
    }

    /// 先收起卡片上的弹窗，再打开「新建分类」，免得两个弹窗同时出现。
    private func showListEditor() {
        open = nil
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(200))
            model.listEditor = ListEditorRequest(list: nil)
        }
    }

    // MARK: 象限

    /// 2×2 粒子面板选象限，再点「移到「X」」（和 iPhone 待办行的象限一致）。
    private var quadrantPanel: some View {
        let id = item.id
        return CardQuadrantPanel(current: item.task.quadrant) { quadrant in
            run { await model.moveToQuadrant(occurrenceID: id, quadrant) }
        }
    }

    // MARK: 番茄钟

    private var pomodoroPanel: some View {
        VStack(alignment: .leading, spacing: 8) {
            ThemedMenuCaption("番茄钟")
            if let session = model.pomodoro {
                TimelineView(.periodic(from: .now, by: 1)) { context in
                    runningPomodoro(session, now: context.date)
                }
            } else {
                pomodoroPresets
            }
        }
        .padding(12)
        // 没在计时时放暖色粒子滑杆，宽一些；计时中的面板保持原来的宽度。
        .frame(width: model.pomodoro == nil ? 330 : 290, alignment: .leading)
        .popoverBackground(Theme.background)
    }

    /// 没在计时：暖色粒子滑杆选时长（15 / 25 / 45 / 60，和工具栏番茄钟面板同一个组件），再点「开始」，关联这张卡片。
    /// 选的时长记进 `model.pomodoroMinutes`，下次打开还是它。
    private var pomodoroPresets: some View {
        @Bindable var model = model
        let target = item
        let signedIn = model.authState == .signedIn
        let minutes = model.pomodoroMinutes
        let hint: String = signedIn ? "关联这个任务，到时自动补记专注" : "登录后才能开始番茄钟"
        return VStack(alignment: .leading, spacing: 12) {
            PomodoroDurationPicker(minutes: $model.pomodoroMinutes, range: 5...180, trackHeight: 38)
            HStack(spacing: 8) {
                Text(verbatim: hint)
                    .font(.system(size: 11))
                    .foregroundStyle(Theme.subtext)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 6)
                Button {
                    open = nil
                    model.startPomodoro(minutes: minutes, item: target)
                } label: {
                    Label("开始 \(minutes) 分钟", systemImage: "play.fill")
                        .monospacedDigit()
                }
                .buttonStyle(.themedPrimary)
                .disabled(!signedIn)
            }
        }
    }

    /// 正在计时：这张卡片的可以暂停 / 继续；别的任务在计时时只提示，不另开一个。
    private func runningPomodoro(_ session: PomodoroSession, now: Date) -> some View {
        let mine = session.link?.occurrenceID == item.id
        let paused = session.isPaused
        let status: String
        if mine {
            status = paused ? "已暂停" : "专注中"
        } else {
            status = "正在专注「\(session.title)」"
        }
        let toggleTitle: String = paused ? "继续" : "暂停"
        return VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                PomodoroDial(session: session, now: now, size: 16, lineWidth: 2.5)
                Text(PomodoroSession.clock(session.remaining(at: now)))
                    .font(.system(size: 15, weight: .bold))
                    .monospacedDigit()
                    .foregroundStyle(PomodoroPalette.color(session, at: now))
                Text(verbatim: status)
                    .font(.system(size: 12))
                    .foregroundStyle(Theme.subtext)
                    .lineLimit(1)
            }
            if mine {
                // 和工具栏番茄钟面板一样：暂停 / 继续、提前结束、放弃。
                HStack(spacing: 6) {
                    ThemedMenuChip(title: toggleTitle, tint: Theme.accent) {
                        if paused { model.resumePomodoro() } else { model.pausePomodoro() }
                    }
                    ThemedMenuChip(title: "提前结束", tint: Theme.done) {
                        open = nil
                        Task { await model.finishPomodoro(completed: false) }
                    }
                    .disabled(!session.canFinishEarly(at: now))
                    .help("按已专注的分钟数补记，记为 1 个中断番茄；专注满 1 分钟后可用")
                    ThemedMenuChip(title: "放弃", tint: Theme.overdue) {
                        open = nil
                        model.cancelPomodoro()
                    }
                    .help("放弃本次计时，不记录")
                }
            }
            ThemedMenuChip(title: "打开番茄钟", tint: Theme.subtext) { showPomodoroPanel() }
            Text(verbatim: mine ? "计划 \(session.plannedMinutes) 分钟 · 到时自动补记"
                                : "一次只能计一个番茄钟，结束或放弃后再开始")
                .font(.system(size: 11))
                .foregroundStyle(Theme.subtext)
        }
    }

    /// 先收起卡片上的弹窗，再打开工具栏的番茄钟面板，免得两个弹窗同时出现。
    private func showPomodoroPanel() {
        open = nil
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(200))
            model.showPomodoro = true
        }
    }
}

// MARK: - 外框

private extension View {
    /// 卡片快捷操作的弹层外框（内边距 + 宽度 + 背景）。右键面板里内嵌时不要外框（framed: false），用右键面板自己的。
    @ViewBuilder
    func quickPanelFrame(_ framed: Bool, width: CGFloat) -> some View {
        if framed {
            self.padding(12)
                .frame(width: width, alignment: .leading)
                .popoverBackground(Theme.background)
        } else {
            self
        }
    }
}

// MARK: - 改期面板

/// 改期（卡片快捷操作的弹层和任务右键面板 OccurrenceContextMenu 共用）：大字「明天 12月1日 周二」+ 粒子滑杆（滑块写着几号，颜色从今天的黄走到之后的蓝）
/// + 「无日期」+「改到 X」。任务当前的日期在档位文字下有个小点，选到它时按钮变灰。
struct CardReschedulePanel: View {
    let choices: [QuickRescheduleChoice]
    /// nil 时不显示小标题（右键面板的分段上已经写了「改期」）。
    let caption: String?
    let canClear: Bool
    let onPick: (LocalDate) -> Void
    let onClear: () -> Void
    var framed = true
    /// 批量操作时传入件数，确认按钮写成「3 项改到明天」。
    var itemCount: Int? = nil
    @State private var selection: Int

    init(choices: [QuickRescheduleChoice], caption: String?, canClear: Bool,
         onPick: @escaping (LocalDate) -> Void, onClear: @escaping () -> Void, framed: Bool = true,
         itemCount: Int? = nil) {
        self.choices = choices
        self.caption = caption
        self.canClear = canClear
        self.onPick = onPick
        self.onClear = onClear
        self.framed = framed
        self.itemCount = itemCount
        _selection = State(initialValue: QuickRescheduleChoice.defaultIndex(choices))
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if let caption { ThemedMenuCaption(caption) }
            if !choices.isEmpty {
                let index = min(max(selection, 0), choices.count - 1)
                let choice = choices[index]
                let tint = ParticlePalette.days.color(at: choices.count > 1 ? Double(index) / Double(choices.count - 1) : 0)
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text(verbatim: choice.title)
                        .font(.system(size: 20, weight: .heavy, design: .rounded))
                        .foregroundStyle(Theme.text)
                    Text(verbatim: choice.day.shortTitle)
                        .font(.system(size: 12))
                        .foregroundStyle(Theme.subtext)
                    Spacer(minLength: 4)
                    if choice.isCurrent {
                        Text("当前日期")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(tint)
                    }
                }
                .motionAnimation(.snappy, value: selection)
                ParticleStopSlider(
                    selection: $selection,
                    stops: choices.map { ParticleStop(id: $0.day.iso, label: $0.title, thumb: "\($0.day.day)") },
                    palette: .days, trackHeight: 36,
                    marked: choices.firstIndex(where: \.isCurrent),
                    accessibilityTitle: "改到哪天")
                HStack(spacing: 8) {
                    if canClear {
                        ThemedMenuChip(title: "无日期", tint: Theme.subtext, action: onClear)
                            .help("清除日期")
                    }
                    Spacer(minLength: 6)
                    Button { onPick(choice.day) } label: {
                        Label(choice.isCurrent ? "已在这天" : BatchCount.prefix(itemCount) + "改到\(choice.title)",
                              systemImage: choice.isCurrent ? "checkmark" : "arrow.right")
                    }
                    .buttonStyle(.themedPrimary)
                    .disabled(choice.isCurrent)
                }
            }
        }
        .quickPanelFrame(framed, width: 330)
    }
}

// MARK: - 分类面板

/// 移到分类：色点星云胶囊（点一下或 ← → 选）+「移到「X」」；选到当前分类时按钮变灰。
/// 卡片快捷操作的弹层和任务右键面板共用。
struct CardListPanel: View {
    let lists: [TodoList]
    /// 任务当前的分类；批量操作时选中的任务各不相同，传 nil（这时滑块先停在第一个分类，确认按钮不会禁用）。
    let current: String?
    let counts: [String: Int]
    let onPick: (String) -> Void
    let onNew: () -> Void
    var showsCaption = true
    var framed = true
    /// 批量操作时传入件数，确认按钮写成「3 项移到「工作」」。
    var itemCount: Int? = nil
    @State private var selection: String

    init(lists: [TodoList], current: String?, counts: [String: Int],
         onPick: @escaping (String) -> Void, onNew: @escaping () -> Void,
         showsCaption: Bool = true, framed: Bool = true, itemCount: Int? = nil) {
        self.lists = lists
        self.current = current
        self.counts = counts
        self.onPick = onPick
        self.onNew = onNew
        self.showsCaption = showsCaption
        self.framed = framed
        self.itemCount = itemCount
        // 批量时（没有共同的当前分类）默认停在「工作」，没有就停在第一个不是「未分类」的分类。
        _selection = State(initialValue: current
                           ?? lists.first { !$0.isDefault && $0.displayName == TodoList.preferredName }?.id3
                           ?? lists.first { !$0.isDefault }?.id3 ?? lists.first?.id3 ?? TodoList.defaultID)
    }

    var body: some View {
        let same = selection == current
        let name = lists.first { $0.id3 == selection }?.displayName ?? "分类"
        VStack(alignment: .leading, spacing: 10) {
            if showsCaption { ThemedMenuCaption("移到分类") }
            ListParticleCloud(selection: $selection, lists: lists, current: current, counts: counts,
                              chipHeight: 28, onNew: onNew)
            HStack(spacing: 8) {
                Text(verbatim: "点一下选，也能用 ← →")
                    .font(.system(size: 11))
                    .foregroundStyle(Theme.subtext)
                Spacer(minLength: 6)
                Button { onPick(selection) } label: {
                    Label(same ? "已在这个分类" : BatchCount.prefix(itemCount) + "移到「\(name)」",
                          systemImage: same ? "checkmark" : "arrow.right")
                        .lineLimit(1)
                }
                .buttonStyle(.themedPrimary)
                .disabled(same)
            }
        }
        .quickPanelFrame(framed, width: 330)
    }
}

// MARK: - 象限面板

/// 移到象限：2×2 粒子面板（拖动发光滑块、点一下或用方向键选）+「移到「X」」；选到当前象限时按钮变灰。
/// 卡片快捷操作、任务右键面板、批量操作栏、截图识别预览共用。
struct CardQuadrantPanel: View {
    /// 任务当前的象限；批量操作时选中的任务各不相同，传 nil（这时滑块先停在「重要且紧急」，确认按钮不会禁用）。
    let current: Quadrant?
    let onPick: (Quadrant) -> Void
    var showsCaption = true
    var framed = true
    /// 批量操作时传入件数，确认按钮写成「3 项移到「X」」。
    var itemCount: Int? = nil
    /// 确认按钮的动词：已有任务用「移到」，截图识别预览里还没添加的候选用「设为」。
    var verb = "移到"
    @State private var selection: Quadrant

    init(current: Quadrant?, showsCaption: Bool = true, framed: Bool = true, itemCount: Int? = nil,
         verb: String = "移到", onPick: @escaping (Quadrant) -> Void) {
        self.current = current
        self.showsCaption = showsCaption
        self.framed = framed
        self.itemCount = itemCount
        self.verb = verb
        self.onPick = onPick
        _selection = State(initialValue: current ?? .importantUrgent)
    }

    var body: some View {
        let same = selection == current
        VStack(alignment: .leading, spacing: 10) {
            if showsCaption { ThemedMenuCaption("移到象限") }
            QuadrantParticlePad(selection: $selection, current: current, height: 150)
            HStack(spacing: 8) {
                Text(verbatim: "点一下或拖动，也能用方向键")
                    .font(.system(size: 11))
                    .foregroundStyle(Theme.subtext)
                Spacer(minLength: 6)
                Button { onPick(selection) } label: {
                    Label(same ? "已在这个象限" : BatchCount.prefix(itemCount) + "\(verb)「\(selection.title)」",
                          systemImage: same ? "checkmark" : "arrow.right")
                }
                .buttonStyle(.themedPrimary)
                .disabled(same)
            }
        }
        .quickPanelFrame(framed, width: 320)
    }
}

private struct QuickActionButton: View {
    let icon: String
    let help: String
    var active = false
    var activeTint: Color = Theme.accent
    let action: () -> Void
    @State private var hovering = false

    var body: some View {
        let lit = active || hovering
        let color: Color = lit ? activeTint : Theme.subtext
        let fill: Color = hovering ? activeTint.opacity(0.14) : Color.clear
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 10.5, weight: .semibold))
                .foregroundStyle(color)
                .frame(width: 22, height: 20)
                .background(Capsule().fill(fill))
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .onHover { hovering = $0 }
        .help(help)
    }
}
