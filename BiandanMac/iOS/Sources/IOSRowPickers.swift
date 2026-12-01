import SwiftUI

// MARK: - 纯逻辑

/// 改期选项块：标题、日期小字（如「11/30 周一」）、是否为当前日期。
struct IOSRescheduleOption: Equatable {
    let title: String
    let date: LocalDate
    let subtitle: String
    let isCurrent: Bool
}

/// 行内番茄钟选择块的三种状态。
enum IOSPomodoroPickerState: Equatable {
    /// 没有进行中的番茄钟：显示时长块，`defaultMinutes` 高亮。
    case ready(defaultMinutes: Int)
    /// 进行中的就是这一项：显示剩余时间和「打开控制面板」。
    case runningHere(remaining: TimeInterval, paused: Bool)
    /// 别的事项占用：显示冲突说明和「查看当前番茄钟」。
    case blocked(title: String, remaining: TimeInterval, paused: Bool)
}

extension IOSQuickActionRules {
    /// 「11/30 周一」。
    static func dateSubtitle(_ date: LocalDate) -> String {
        "\(date.month)月\(date.day)日 \(LocalDate.weekdayNames[date.weekday])"
    }

    /// 行内改期选择块：今天 / 明天 / 下周一（日期相同只留第一个），当前日期标记高亮而不是被排除。
    static func rescheduleOptions(_ item: OccurrenceItem, today: LocalDate) -> [IOSRescheduleOption] {
        dateOptions(current: item.task.undated ? nil : item.occurrence.startDate, today: today)
    }

    /// 今天 / 明天 / 下周一（日期相同只留一个），current 那天标出来。待办行改期、添加待办、智能添加共用。
    static func dateOptions(current: LocalDate?, today: LocalDate) -> [IOSRescheduleOption] {
        // 档位规则和 Mac 卡片快捷操作同一份（QuickReschedule.swift），这里只加日期小字。
        QuickRescheduleChoice.make(today: today, nextMonday: IOSDateMenu.nextMonday(after: today), current: current)
            .map { IOSRescheduleOption(title: $0.title, date: $0.day, subtitle: dateSubtitle($0.day), isCurrent: $0.isCurrent) }
    }

    /// 改期滑杆默认停在哪一档：第一个不是当前日期的（改到当前日期没有意义）；都不是就停在第一档。
    static func defaultRescheduleIndex(_ options: [IOSRescheduleOption]) -> Int {
        options.firstIndex { !$0.isCurrent } ?? 0
    }

    /// 选改期块：选当前日期不动作。
    static func rescheduleChoice(_ item: OccurrenceItem, _ option: IOSRescheduleOption) -> IOSQuickAction? {
        option.isCurrent ? nil : .reschedule(option.date)
    }

    /// 番茄钟默认时长：上次用的时长在预设里就用它，否则 15。
    static func defaultPomodoroMinutes(preferred: Int) -> Int {
        PomodoroSession.presets.contains(preferred) ? preferred : 15
    }

    /// 番茄钟选择块状态，由启动守卫的判定映射而来（规则只有一份）。
    static func pomodoroPickerState(session: PomodoroSession?, target: OccurrenceItem, now: Date,
                                    preferredMinutes: Int) -> IOSPomodoroPickerState {
        switch IOSPomodoroStartGuard.decide(session: session, target: target, now: now) {
        case .start:
            return .ready(defaultMinutes: defaultPomodoroMinutes(preferred: preferredMinutes))
        case .showCurrent:
            return .runningHere(remaining: session?.remaining(at: now) ?? 0, paused: session?.isPaused ?? false)
        case .blockedByOther(let title, let remaining, let paused):
            return .blocked(title: title, remaining: remaining, paused: paused)
        }
    }
}

// MARK: - 容器

/// 行内小图标弹出的选择块容器：标题 + 内容，暖色毛玻璃底。
/// 用 `.popover` 锚定在被点的图标上，iPhone 上也保持 popover。
struct IOSPickerPopover<Content: View>: View {
    let title: String
    var note: String?
    var width: CGFloat = 280
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(title).font(.system(size: 14, weight: .bold)).foregroundStyle(Theme.text)
                if let note {
                    Text(note).font(.system(size: 11)).foregroundStyle(Theme.subtext)
                }
            }
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isHeader)
            content()
        }
        .padding(12)
        .frame(width: width, alignment: .leading)
        .presentationCompactAdaptation(.popover)
        .presentationBackground {
            ZStack {
                Rectangle().fill(.ultraThinMaterial)
                IOSColors.backgroundTop.opacity(0.7)
            }
        }
        .iosOperationAlert()
    }
}

// MARK: - 选项块（行内选择块与快捷操作面板共用）

private let iosBlockShape = RoundedRectangle(cornerRadius: 12, style: .continuous)

/// 一个圆角选项块的底：选中时橙色描边和浅橙底。
private struct IOSBlockBackground: ViewModifier {
    var selected: Bool
    var fill: Color = Color.white.opacity(0.7)
    var stroke: Color = IOSColors.selectedOrange
    func body(content: Content) -> some View {
        content
            .background(selected ? stroke.opacity(0.14) : fill, in: iosBlockShape)
            .overlay(iosBlockShape.stroke(stroke, lineWidth: selected ? 1.5 : 0))
            .contentShape(iosBlockShape)
    }
}

/// 改期：粒子滑杆在今天 / 明天 / 下周一之间选（滑块上写着几号，颜色从今天的黄走到之后的蓝），
/// 再点「改到 X」；下面是「选日期…」「无日期」。任务当前的日期在档位文字下有个小点，选到它时按钮变灰。
/// 待办行的改期图标、「更多」面板共用。
struct IOSRescheduleSlider: View {
    let options: [IOSRescheduleOption]
    let canClear: Bool
    let onPick: (IOSRescheduleOption) -> Void
    let onClear: () -> Void
    /// 自选任意一天：不传则不显示「选日期…」。
    var onCustom: ((LocalDate) -> Void)?
    var customStart: LocalDate = .today()
    /// 确认按钮的动词：已有待办用「改到」，添加待办、智能添加里还没保存的用「设为」。
    var verb = "改到"
    @State private var selection: Int
    @State private var showCustom = false

    init(options: [IOSRescheduleOption], canClear: Bool, onPick: @escaping (IOSRescheduleOption) -> Void,
         onClear: @escaping () -> Void, onCustom: ((LocalDate) -> Void)? = nil, customStart: LocalDate = .today(),
         verb: String = "改到") {
        self.options = options
        self.canClear = canClear
        self.onPick = onPick
        self.onClear = onClear
        self.onCustom = onCustom
        self.customStart = customStart
        self.verb = verb
        _selection = State(initialValue: IOSQuickActionRules.defaultRescheduleIndex(options))
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            if !options.isEmpty {
                let option = options[min(max(selection, 0), options.count - 1)]
                let tint = ParticlePalette.days.color(at: options.count > 1 ? Double(selection) / Double(options.count - 1) : 0)
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text(option.title)
                        .font(.system(size: 24, weight: .heavy, design: .rounded))
                        .foregroundStyle(Theme.text)
                        .contentTransition(.opacity)
                    Text(option.subtitle)
                        .font(.system(size: 13))
                        .foregroundStyle(Theme.subtext)
                    Spacer(minLength: 4)
                    if option.isCurrent {
                        Text("当前日期")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(tint)
                    }
                }
                .motionAnimation(.snappy, value: selection)
                ParticleStopSlider(
                    selection: $selection,
                    stops: options.map { ParticleStop(id: $0.date.iso, label: $0.title, thumb: "\($0.date.day)") },
                    palette: .days, trackHeight: 42,
                    marked: options.firstIndex(where: \.isCurrent),
                    accessibilityTitle: "改到哪天")
                if onCustom != nil || canClear {
                    HStack(spacing: 8) {
                        if onCustom != nil {
                            secondary("选日期…", icon: "calendar") { showCustom = true }
                                .accessibilityLabel("改到其他日期")
                        }
                        if canClear {
                            secondary("无日期", icon: "calendar.badge.minus", action: onClear)
                                .accessibilityLabel("清除日期")
                        }
                    }
                }
                Button { onPick(option) } label: {
                    HStack(spacing: 6) {
                        Image(systemName: option.isCurrent ? "checkmark" : "arrow.right")
                        Text(option.isCurrent ? "已在这天" : "\(verb)\(option.title)（\(option.date.month)月\(option.date.day)日）")
                    }
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(Color.white)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .background(option.isCurrent ? Theme.fieldName.opacity(0.45) : IOSColors.selectedOrange, in: iosBlockShape)
                }
                .buttonStyle(.plain)
                .disabled(option.isCurrent)
            }
        }
        .sheet(isPresented: $showCustom) {
            IOSReschedulePickDateSheet(start: customStart, verb: verb) { day in
                showCustom = false
                onCustom?(day)
            }
        }
    }

    private func secondary(_ title: String, icon: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 5) {
                Image(systemName: icon).font(.system(size: 12, weight: .semibold))
                Text(title).font(.system(size: 13, weight: .semibold))
            }
            .foregroundStyle(Theme.text)
            .frame(maxWidth: .infinity, minHeight: 36)
            .modifier(IOSBlockBackground(selected: false))
        }
        .buttonStyle(.plain)
    }
}

/// 改期自选日期：zh_CN 图形日历，选好后点「改到这天」。
struct IOSReschedulePickDateSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    let start: LocalDate
    var verb = "改到"
    let onPick: (LocalDate) -> Void
    @State private var day: LocalDate

    init(start: LocalDate, verb: String = "改到", onPick: @escaping (LocalDate) -> Void) {
        self.start = start
        self.verb = verb
        self.onPick = onPick
        _day = State(initialValue: start)
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                DatePicker("日期", selection: IOSFormTime.dateBinding($day), displayedComponents: .date)
                    .datePickerStyle(.graphical)
                    .tint(IOSColors.selectedOrange)
                    .labelsHidden()
                Text(IOSDateFormat.dayWithRelative(day, today: model.today))
                    .font(.system(size: 15, weight: .medium)).foregroundStyle(Theme.text)
                Button { onPick(day) } label: {
                    Text("\(verb)这天").font(.system(size: 16, weight: .semibold)).foregroundStyle(.white)
                        .frame(maxWidth: .infinity, minHeight: 46)
                        .background(IOSColors.selectedOrange, in: Capsule())
                }
                Spacer(minLength: 0)
            }
            .padding(16)
            .background(IOSColors.backgroundBottom)
            .navigationTitle("选择日期").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } } }
        }
        .iosChineseDatePicker()
        .presentationDetents([.medium, .large])
    }
}

/// 移到象限：粒子面板选好，再点「移到「X」」；选到任务当前的象限时按钮变灰。待办行的象限图标、「更多」面板共用。
struct IOSQuadrantChooser: View {
    let current: Quadrant
    let onPick: (Quadrant) -> Void
    var padHeight: CGFloat = 170
    @State private var selection: Quadrant

    /// 确认按钮的动词：已有待办用「移到」，还没保存的用「设为」。
    var verb = "移到"

    init(current: Quadrant, padHeight: CGFloat = 170, verb: String = "移到", onPick: @escaping (Quadrant) -> Void) {
        self.current = current
        self.padHeight = padHeight
        self.verb = verb
        self.onPick = onPick
        _selection = State(initialValue: current)
    }

    var body: some View {
        let same = selection == current
        VStack(alignment: .leading, spacing: 10) {
            QuadrantParticlePad(selection: $selection, current: current, height: padHeight)
            Button { onPick(selection) } label: {
                HStack(spacing: 6) {
                    Image(systemName: same ? "checkmark" : "arrow.right")
                    Text(same ? "已在这个象限" : "\(verb)「\(selection.title)」")
                }
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(Color.white)
                .frame(maxWidth: .infinity, minHeight: 44)
                .background(same ? Theme.fieldName.opacity(0.45) : selection.titleColor, in: iosBlockShape)
            }
            .buttonStyle(.plain)
            .disabled(same)
        }
    }
}

// MARK: - 行内四个选择块

struct IOSReschedulePicker: View {
    @Environment(AppModel.self) private var model
    let item: OccurrenceItem
    let onRun: (IOSQuickAction?) -> Void

    var body: some View {
        IOSPickerPopover(title: "改期", note: item.task.isRepeating ? "只改这一次" : nil, width: 320) {
            IOSRescheduleSlider(
                options: IOSQuickActionRules.rescheduleOptions(item, today: model.today),
                canClear: IOSQuickActionRules.canClearDate(item),
                onPick: { option in
                    onRun(IOSQuickActionRules.rescheduleChoice(item, option))
                },
                onClear: { onRun(.clearDate) },
                onCustom: { onRun(.reschedule($0)) },
                customStart: item.occurrence.startDate ?? model.today)
        }
    }
}

struct IOSQuadrantPicker: View {
    let item: OccurrenceItem
    let onRun: (IOSQuickAction?) -> Void

    var body: some View {
        IOSPickerPopover(title: "移到象限", width: 300) {
            IOSQuadrantChooser(current: item.task.quadrant) { quadrant in
                onRun(IOSQuickActionRules.quadrantChoice(item, selecting: quadrant))
            }
        }
    }
}

struct IOSListPicker: View {
    let item: OccurrenceItem
    let onRun: (IOSQuickAction?) -> Void
    let onNewList: () -> Void

    var body: some View {
        IOSPickerPopover(title: "移到分类", width: 320) {
            IOSListChooser(current: item.task.id3, onNewList: onNewList) { id in
                onRun(id == item.task.id3 ? nil : .list(id))
            }
        }
    }
}

/// 移到分类：色点星云胶囊（ListParticleCloud）选好，再点「移到「X」」；选到任务当前的分类时按钮变灰。
/// 待办行的分类图标、「更多」面板共用。
struct IOSListChooser: View {
    @Environment(AppModel.self) private var model
    let current: String
    var onNewList: (() -> Void)?
    /// 确认按钮的动词：已有待办用「移到」，还没保存的用「设为」。
    var verb = "移到"
    /// 排在已有分类后面的额外选项（智能添加里建议新建的分类）。
    var extraLists: [TodoList] = []
    /// 新建待办用：还没有「工作」时最前面有个待建的「工作」。
    var forNewTask = false
    let onPick: (String) -> Void
    @State private var selection: String

    init(current: String, verb: String = "移到", extraLists: [TodoList] = [], forNewTask: Bool = false,
         onNewList: (() -> Void)? = nil, onPick: @escaping (String) -> Void) {
        self.current = current
        self.verb = verb
        self.extraLists = extraLists
        self.forNewTask = forNewTask
        self.onNewList = onNewList
        self.onPick = onPick
        _selection = State(initialValue: current)
    }

    var body: some View {
        let same = selection == current
        let name = extraLists.first { $0.id3 == selection }?.displayName
            ?? model.snapshot.list(selection)?.displayName ?? "分类"
        // 「未分类」排最后；新建待办时没有「工作」就在最前面放一个待建的。
        let base = forNewTask ? model.snapshot.newTaskChoiceLists : model.snapshot.choiceLists
        let extras = extraLists.filter { extra in !base.contains { $0.id3 == extra.id3 } }
        VStack(alignment: .leading, spacing: 12) {
            ListParticleCloud(selection: $selection, lists: base + extras, current: current,
                              counts: model.counts.perList, chipHeight: 32, onNew: onNewList)
            Button { onPick(selection) } label: {
                HStack(spacing: 6) {
                    Image(systemName: same ? "checkmark" : "arrow.right")
                    Text(same ? "已在这个分类" : "\(verb)「\(name)」").lineLimit(1)
                }
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(Color.white)
                .frame(maxWidth: .infinity, minHeight: 44)
                .background(same ? Theme.fieldName.opacity(0.45) : IOSColors.selectedOrange, in: iosBlockShape)
            }
            .buttonStyle(.plain)
            .disabled(same)
        }
    }
}

/// 选时长并开始：暖色粒子滑杆（15 / 25 / 45 / 60，和「番茄钟」页同一个组件）+「开始 N 分钟专注」。
/// 选的时长记进 `model.pomodoroMinutes`，下次打开还是它。待办行的番茄钟图标、「更多」面板共用。
struct IOSPomodoroSliderStart: View {
    @Environment(AppModel.self) private var model
    var trackHeight: CGFloat = 42
    let onStart: (Int) -> Void

    var body: some View {
        let minutes = Binding(get: { model.pomodoroMinutes }, set: { model.pomodoroMinutes = $0 })
        VStack(alignment: .leading, spacing: 12) {
            PomodoroDurationPicker(minutes: minutes, range: 5...120, trackHeight: trackHeight)
            Button { onStart(model.pomodoroMinutes) } label: {
                HStack(spacing: 6) {
                    Image(systemName: "play.fill")
                    Text("开始 \(model.pomodoroMinutes) 分钟专注")
                        .monospacedDigit()
                }
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(Color.white)
                .frame(maxWidth: .infinity, minHeight: 44)
                .background(IOSColors.selectedOrange, in: iosBlockShape)
            }
            .buttonStyle(.plain)
        }
    }
}

struct IOSPomodoroPicker: View {
    @Environment(AppModel.self) private var model
    let item: OccurrenceItem
    let onStart: (Int) -> Void
    let onOpenPanel: () -> Void

    var body: some View {
        let state = IOSQuickActionRules.pomodoroPickerState(session: model.pomodoro, target: item, now: Date(),
                                                            preferredMinutes: model.pomodoroMinutes)
        if case .ready = state {
            // 可以开始：弹出暖色粒子滑杆。滑杆不放进每秒刷新的 TimelineView 里，拖动时不会被打断。
            IOSPickerPopover(title: title, width: 320) {
                IOSPomodoroSliderStart(onStart: onStart)
            }
        } else {
            IOSPickerPopover(title: title) {
                runningStatus
            }
        }
    }

    /// 本项正在专注 / 被其他事项占用：每秒刷新剩余时间。
    private var runningStatus: some View {
        TimelineView(.periodic(from: .now, by: 1)) { context in
            switch IOSQuickActionRules.pomodoroPickerState(session: model.pomodoro, target: item, now: context.date,
                                                            preferredMinutes: model.pomodoroMinutes) {
            case .ready:
                // 计时刚好结束、弹层还开着：直接给出滑杆。
                IOSPomodoroSliderStart(onStart: onStart)
            case .runningHere(let remaining, let paused):
                status(icon: "timer", text: "本项正在专注，\(paused ? "已暂停，" : "")剩余 \(PomodoroSession.clock(remaining))",
                       button: "打开控制面板")
            case .blocked(let name, let remaining, let paused):
                status(icon: "exclamationmark.circle",
                       text: IOSPomodoroStartGuard.blockedMessage(title: name, remaining: remaining, paused: paused),
                       button: "查看当前番茄钟")
            }
        }
    }

    private var title: String {
        switch IOSPomodoroStartGuard.decide(session: model.pomodoro, target: item, now: Date()) {
        case .start: return "开始专注"
        case .showCurrent: return "专注中"
        case .blockedByOther: return "已有番茄钟"
        }
    }

    private func status(icon: String, text: String, button: String) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: icon).font(.system(size: 15, weight: .semibold)).foregroundStyle(IOSColors.selectedOrange)
                Text(text).font(.system(size: 13)).foregroundStyle(Theme.text)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Button(action: onOpenPanel) {
                Text(button).font(.system(size: 14, weight: .semibold)).foregroundStyle(Color.white)
                    .frame(maxWidth: .infinity, minHeight: 40)
                    .background(IOSColors.selectedOrange, in: iosBlockShape)
            }
            .buttonStyle(.plain)
        }
    }
}
