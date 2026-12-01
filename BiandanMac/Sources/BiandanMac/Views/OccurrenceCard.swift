import SwiftUI

extension OccurrenceItem {
    static func dayLabel(_ day: LocalDate, today: LocalDate) -> String {
        switch today.days(to: day) {
        case 0: return "今天"
        case 1: return "明天"
        case -1: return "昨天"
        default: return day.year == today.year ? "\(day.month)/\(day.day)" : day.iso
        }
    }

    /// 卡片上的时间文本，例如「09:30–10:00」「明天」「11/23 → 11/29」。
    func scheduleText(today: LocalDate) -> String {
        guard !task.undated, let start = occurrence.startDate else { return "无日期" }
        let end = occurrence.endDate ?? start
        let allDay = occurrence.validStartTime.hasPrefix("00:00") && occurrence.validEndTime.hasPrefix("23:59")
        let from = occurrence.startClock?.shortText ?? ""
        let to = occurrence.endClock?.shortText ?? ""
        // 开始、结束时刻相同时只显示一个时刻。
        let clock = from == to ? from : "\(from)–\(to)"
        if start == end {
            if allDay { return Self.dayLabel(start, today: today) }
            let prefix = start == today ? "" : Self.dayLabel(start, today: today) + " "
            return prefix + clock
        }
        let range = "\(Self.dayLabel(start, today: today)) → \(Self.dayLabel(end, today: today))"
        return allDay ? range : range + " " + clock
    }
}

private struct MetaChip {
    var icon: String?
    var text: String
    var tint: Color?
}

/// 一个执行实例的卡片，用于四象限、列表和日历。P3 只读，圆圈不可点。
struct OccurrenceCard: View {
    @Environment(AppModel.self) private var model
    @Environment(\.conflictIndex) private var conflictIndex
    let item: OccurrenceItem
    var compact = false
    var showList = true
    /// 单选时的毛玻璃底和弹一下（G1）。日程冲突列表里关掉。日历小卡片（compact）一律不加。
    var glassSelection = true
    @State private var hovering = false
    /// 跟手高光的位置（单位坐标）；鼠标不在卡片上时为 nil。
    @State private var hoverPoint: UnitPoint?
    @State private var cardSize: CGSize = .zero
    /// 刚被单选的那一下。
    @State private var popping = false
    @State private var quickOpen: CardQuickAction?
    /// 点完成圆圈后、真正完成前的对勾进度（0…1）；nil 表示没有在播放。
    @State private var checkDrawing: Double?
    /// 每次完成加一，重新播放一次小光点。
    @State private var burst = 0
    /// 正在播放完成反馈，期间再点圆圈不重复触发。
    @State private var completing = false

    /// 快捷操作条：鼠标在卡片上、卡片被选中或面板开着时显示；多选时让位给底部批量操作栏，日历小卡片不显示。
    private func showsQuickActions(selected: Bool) -> Bool {
        guard !compact, model.multiSelection.isEmpty else { return false }
        return hovering || selected || quickOpen != nil
    }

    /// 这张卡片正在计番茄钟：快捷图标前面一直显示倒计时。日历小卡片不显示。
    private var focusSession: PomodoroSession? {
        guard !compact, item.status == .pending, let session = model.pomodoro,
              session.link?.occurrenceID == item.id else { return nil }
        return session
    }

    var body: some View {
        let multi = model.multiSelection.contains(item.id)
        let selected = multi || model.selectedOccurrenceID == item.id
        let quick = showsQuickActions(selected: selected)
        // 悬停抬起：日历小卡片不抬，「卡片弹簧手感」关掉或不是「完整」档时不抬。
        let lifted = hovering && !compact && MotionSettings.shared.cardSpringActive
        // 单选（不是 ⌘ 多选、不在选择模式）：毛玻璃底、选中浮起、弹一下。
        let motion = MotionSettings.shared
        let glassy = glassSelection && !compact
        let single = glassy && model.multiSelection.isEmpty && !model.selectionMode && model.selectedOccurrenceID == item.id
        let frosted = single && motion.frostedCards
        let springy = single && motion.cardSpringActive
        let tint = model.checkboxTint(for: item.task) ?? Theme.accent
        let highlight: UnitPoint? = glassy && hovering && motion.frostedCards ? hoverPoint : nil
        // 跟着鼠标倾斜（设置里「卡片跟随鼠标倾斜」，默认关）：只倾斜画面，点击区域不变。
        let tilt = glassy && hovering && motion.cardTiltActive ? CardTilt.angles(hoverPoint) : .zero
        let progress = item.progress
        HStack(alignment: .top, spacing: 9) {
            if model.selectionMode {
                // 选择模式：完成圆圈换成勾选框，避免误点完成。
                SelectionCheckbox(on: multi) { model.tapSelect(item) }
                    .padding(.top, 2)
            } else {
                Button {
                    tapCircle()
                } label: {
                    StatusCircle(status: item.status, tint: model.checkboxTint(for: item.task), drawing: checkDrawing)
                        .overlay {
                            if burst > 0 {
                                CompletionBurst(colors: [model.checkboxTint(for: item.task) ?? Theme.done, Theme.accent])
                                    .id(burst)
                            }
                        }
                        .contentShape(Circle())
                }
                .buttonStyle(CirclePressStyle(active: MotionSettings.shared.cardSpringActive))
                .padding(.top, 2)
                .help(item.status == .pending ? "完成本次" : (item.status == .completed ? "撤销完成" : "恢复"))
            }
            VStack(alignment: .leading, spacing: 3) {
                Text(item.task.taskTitle.isEmpty ? "（无标题）" : item.task.taskTitle)
                    .font(.system(size: 13, weight: .semibold))
                    .strikethrough(item.status != .pending)
                    .foregroundStyle(item.status == .pending ? Theme.text : Theme.subtext)
                    .lineLimit(compact ? 1 : 2)
                if !compact {
                    HStack(spacing: 8) {
                        ForEach(Array(chips.enumerated()), id: \.offset) { _, chip in
                            HStack(spacing: 3) {
                                if let icon = chip.icon {
                                    Image(systemName: icon).font(.system(size: 9.5))
                                        .foregroundStyle(chip.tint ?? Theme.subtext)
                                }
                                Text(chip.text)
                                    .foregroundStyle(chip.icon == nil ? (chip.tint ?? Theme.subtext) : Theme.subtext)
                            }
                        }
                    }
                    .font(.system(size: 11.5))
                    .lineLimit(1)
                    if item.status == .pending && progress.targetCount > 1 {
                        ThinProgress(fraction: progress.fraction)
                            .padding(.top, 2)
                    }
                }
            }
            Spacer(minLength: 0)
            if item.status == .pending, let partners = conflictIndex[item.id], !partners.isEmpty {
                ConflictBadge(partners: partners, compact: compact)
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, compact ? 5 : 8)
        .background(CardPlate(fill: multi ? Theme.selectionFill : Theme.card.opacity(0.92),
                              border: selected ? Theme.accent : Color.clear,
                              borderWidth: frosted ? 1.5 : 2,
                              lifted: lifted,
                              frostedTint: frosted ? tint : nil,
                              raised: springy,
                              popping: popping,
                              popExtra: motion.popAmount.cardExtra,
                              highlight: highlight,
                              highlightTint: tint))
        .overlay(alignment: .bottomTrailing) {
            let session = focusSession
            if quick || session != nil {
                HStack(spacing: 6) {
                    if let session {
                        CardPomodoroBadge(session: session) {
                            if model.multiSelection.isEmpty { quickOpen = .pomodoro }
                        }
                    }
                    if quick {
                        CardQuickActions(item: item, open: $quickOpen)
                    }
                }
                .padding(.trailing, 6)
                .padding(.bottom, 4)
                .motionTransition(.opacity)
            }
        }
        .rotation3DEffect(.degrees(tilt.x), axis: (x: 1, y: 0, z: 0), perspective: 0.4)
        .rotation3DEffect(.degrees(tilt.y), axis: (x: 0, y: 1, z: 0), perspective: 0.4)
        .motionAnimation(.spring(response: 0.25, damping: 0.8), value: tilt)
        .motionAnimation(.easeOut(0.12), value: quick)
        // 悬停抬起、选中浮起用设置里的弹簧参数。
        .motionAnimation(motion.glassSpring, value: lifted)
        .motionAnimation(.easeOut(0.15), value: frosted)
        .motionAnimation(motion.glassSpring, value: springy)
        .onGeometryChange(for: CGSize.self) { $0.size } action: { cardSize = $0 }
        .onContinuousHover { phase in hover(phase) }
        // 弹一下跟「弹簧效果」走，和毛玻璃开关无关（两个开关分开了）。
        .onChange(of: single) { old, new in
            if new && !old { pop() }
        }
        .contentShape(Rectangle())
        .onTapGesture {
            model.tapSelect(item)
        }
        .draggable(item.id)
        .themedContextMenu(onOpen: {
            model.selectedOccurrenceID = item.id
            model.selectedFocusID = nil
        }) { close in
            OccurrenceContextMenu(item: item, close: close).environment(model)
        }
    }

    /// 鼠标在卡片上移动：记下跟手高光的位置。移动很小时不更新，减少重绘。
    private func hover(_ phase: HoverPhase) {
        switch phase {
        case .active(let location):
            if !hovering { hovering = true }
            let motion = MotionSettings.shared
            guard glassSelection, !compact, motion.frostedCards || motion.cardTiltActive else { return }
            let point = FrostedSurfaceRules.highlightPoint(location: location, size: cardSize)
            if let old = hoverPoint, abs(old.x - point.x) + abs(old.y - point.y) < 0.02 { return }
            hoverPoint = point
        case .ended:
            hovering = false
            hoverPoint = nil
        }
    }

    /// 刚被单选：快速放大（「弹起幅度」），再用设置里的弹簧落回浮起的大小。用方向键快速往下翻时不弹。
    private func pop() {
        let now = Date()
        let since = CardSelectionPulse.lastSelection.map { now.timeIntervalSince($0) }
        CardSelectionPulse.lastSelection = now
        let motion = MotionSettings.shared
        guard CardSelectionPulse.shouldPop(becameSelected: true, sinceLast: since,
                                           springActive: motion.cardSpringActive) else { return }
        withMotion(.easeOut(0.09)) { popping = true }
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(110))
            withMotion(MotionSettings.shared.glassSpring) { popping = false }
        }
    }

    /// 点完成圆圈。庆祝效果打开时先画出对勾（「完整」档还会冒一圈小光点、轻震一下），停一下再真正完成，
    /// 卡片随后离开列表。写云端失败、状态退回时对勾直接消失，不再播放第二次。
    private func tapCircle() {
        guard !completing else { return }
        let motion = MotionSettings.shared
        let feedback = CompletionFeedback.mode(level: motion.effectiveLevel, celebrate: motion.celebrate,
                                               status: item.status)
        let target = item
        guard feedback != .none else {
            Task { await model.toggleCompletion(target) }
            return
        }
        completing = true
        withoutMotion { checkDrawing = feedback == .full ? 0 : 1 }
        if feedback == .full { PlatformActions.hapticTap() }
        Task { @MainActor in
            if feedback == .full {
                // 等对勾的起始状态先画出来，再弹簧画到 1。
                try? await Task.sleep(for: .milliseconds(16))
                withMotion(.bouncy) { checkDrawing = 1 }
                burst += 1
            }
            try? await Task.sleep(for: feedback.delay)
            await model.toggleCompletion(target)
            withoutMotion {
                checkDrawing = nil
                burst = 0
            }
            completing = false
        }
    }

    private var chips: [MetaChip] {
        let task = item.task
        let progress = item.progress
        var result: [MetaChip] = []
        let overdue = item.isOverdue(today: model.today)
        result.append(MetaChip(icon: nil, text: (overdue ? "逾期 · " : "") + item.scheduleText(today: model.today),
                               tint: overdue ? Theme.overdue : nil))
        if task.isRepeating {
            result.append(MetaChip(icon: "repeat", text: RuleSummary.describe(task), tint: nil))
        }
        if task.isHabit {
            result.append(MetaChip(icon: "leaf", text: "习惯", tint: Theme.done))
        }
        if task.hasTimeReminder {
            let time = LocalTime(text: task.remindTime)?.shortText ?? ""
            result.append(MetaChip(icon: "bell", text: time, tint: nil))
        }
        if task.hasLocation {
            result.append(MetaChip(icon: task.hasLocationReminder ? "mappin.and.ellipse" : "mappin",
                                   text: task.location.isEmpty ? "地点提醒" : task.location, tint: nil))
        }
        if task.goal.isChecklist {
            result.append(MetaChip(icon: "checklist", text: "\(progress.completedCount)/\(progress.targetCount)", tint: nil))
        } else if progress.targetCount > 1 {
            result.append(MetaChip(icon: nil, text: "次数 \(progress.completedCount)/\(progress.targetCount)", tint: nil))
        }
        if item.status == .completed, let at = item.occurrence.completedAt {
            result.append(MetaChip(icon: nil, text: "完成于 " + String(at.dropFirst(11).prefix(5)), tint: nil))
        }
        if task.collected {
            result.append(MetaChip(icon: "star.fill", text: "", tint: Theme.accent))
        }
        if showList, task.id3 != TodoList.defaultID, let list = model.snapshot.list(task.id3) {
            result.append(MetaChip(icon: "circle.fill", text: list.displayName, tint: list.swatch))
        }
        return result
    }
}

/// 完成圆圈的取色：开关打开且待办单选了颜色时用待办单颜色；默认色（0 号）和关闭时返回 nil，保持原样式。
enum CheckboxTint {
    static func hex(listColor: ListColor?, enabled: Bool) -> UInt32? {
        guard enabled, let listColor, listColor.colorIndex > 0,
              ListColor.palette.indices.contains(listColor.colorIndex) else { return nil }
        return listColor.hex
    }
}

extension AppModel {
    func checkboxTint(for task: TaskDef) -> Color? {
        CheckboxTint.hex(listColor: snapshot.list(task.id3)?.color, enabled: tintCheckboxByList).map { Color(hex: $0) }
    }
}

struct StatusCircle: View {
    let status: OccurrenceStatus
    /// nil 表示原样式：灰色圆圈、绿色完成。
    var tint: Color? = nil
    var size: CGFloat = 16
    /// 待完成状态下正在画的对勾（0…1），用于点圆圈后、真正完成前的动画；nil 为普通圆圈。
    var drawing: Double? = nil

    private var ring: Color { tint ?? Color(hex: 0xB9B09C) }
    private var filled: Color { tint ?? Theme.done }
    private var abandonedRing: Color { tint.map { $0.opacity(0.55) } ?? Color(hex: 0xB9B09C) }

    var body: some View {
        switch status {
        case .pending:
            if let drawing {
                completedMark(drawing)
            } else {
                Circle()
                    .stroke(ring, lineWidth: tint == nil ? 1.6 : 1.9)
                    .frame(width: size, height: size)
            }
        case .completed:
            completedMark(1)
        case .abandoned:
            ZStack {
                Circle().stroke(abandonedRing, lineWidth: 1.6)
                Image(systemName: "minus")
                    .font(.system(size: size * 0.55, weight: .bold))
                    .foregroundStyle(Theme.subtext)
            }
            .frame(width: size, height: size)
        }
    }

    /// 已完成的样子：实心圆 + 白色对勾。progress 从 0 到 1 时圆从小弹到正常大小、对勾一笔画出。
    private func completedMark(_ progress: Double) -> some View {
        ZStack {
            Circle()
                .fill(filled)
                .scaleEffect(0.6 + 0.4 * progress)
            CheckmarkShape()
                .trim(from: 0, to: min(max(progress, 0), 1))
                .stroke(Color.white, style: StrokeStyle(lineWidth: max(1.6, size * 0.13), lineCap: .round, lineJoin: .round))
                .frame(width: size * 0.62, height: size * 0.62)
        }
        .frame(width: size, height: size)
    }
}

struct ThinProgress: View {
    let fraction: Double
    var width: CGFloat = 120

    var body: some View {
        ZStack(alignment: .leading) {
            Capsule().fill(Color(hex: 0xE7E0D0))
            Capsule().fill(Theme.accent).frame(width: width * max(0, min(fraction, 1)))
        }
        .frame(width: width, height: 4)
    }
}
