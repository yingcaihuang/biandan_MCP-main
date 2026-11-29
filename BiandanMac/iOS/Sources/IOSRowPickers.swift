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
        let current: LocalDate? = item.task.undated ? nil : item.occurrence.startDate
        var seen = Set<LocalDate>()
        let all: [(String, LocalDate)] = [
            ("今天", today),
            ("明天", today.adding(days: 1)),
            ("下周一", IOSDateMenu.nextMonday(after: today)),
        ]
        return all.compactMap { title, date in
            guard seen.insert(date).inserted else { return nil }
            return IOSRescheduleOption(title: title, date: date, subtitle: dateSubtitle(date), isCurrent: date == current)
        }
    }

    /// 选改期块：选当前日期不动作。
    static func rescheduleChoice(_ item: OccurrenceItem, _ option: IOSRescheduleOption) -> IOSQuickAction? {
        option.isCurrent ? nil : .reschedule(option.date)
    }

    /// 时长块的默认高亮：上次用的时长在预设里就用它，否则 25。
    static func defaultPomodoroMinutes(preferred: Int) -> Int {
        PomodoroSession.presets.contains(preferred) ? preferred : 25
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

/// 改期块：今天 / 明天 / 下周一 / 无日期。
struct IOSRescheduleBlocks: View {
    let options: [IOSRescheduleOption]
    let canClear: Bool
    let onPick: (IOSRescheduleOption) -> Void
    let onClear: () -> Void
    /// 自选任意一天：不传则不显示「选日期」块。
    var onCustom: ((LocalDate) -> Void)?
    var customStart: LocalDate = .today()
    @State private var showCustom = false

    var body: some View {
        HStack(spacing: 6) {
            ForEach(options, id: \.date) { option in
                Button { onPick(option) } label: {
                    VStack(spacing: 2) {
                        Text(option.title).font(.system(size: 14, weight: .semibold)).foregroundStyle(Theme.text)
                        Text(option.subtitle).font(.system(size: 10)).foregroundStyle(Theme.subtext)
                    }
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
                    .frame(maxWidth: .infinity, minHeight: 48)
                    .modifier(IOSBlockBackground(selected: option.isCurrent))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("改到\(option.title)，\(option.subtitle)")
                .accessibilityAddTraits(option.isCurrent ? .isSelected : [])
            }
            if canClear {
                Button(action: onClear) {
                    VStack(spacing: 2) {
                        Text("无日期").font(.system(size: 14, weight: .semibold)).foregroundStyle(Theme.text)
                        Text("清除").font(.system(size: 10)).foregroundStyle(Theme.subtext)
                    }
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
                    .frame(maxWidth: .infinity, minHeight: 48)
                    .modifier(IOSBlockBackground(selected: false))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("清除日期")
            }
            if onCustom != nil {
                Button { showCustom = true } label: {
                    VStack(spacing: 2) {
                        Text("选日期").font(.system(size: 14, weight: .semibold)).foregroundStyle(Theme.text)
                        Text("自选").font(.system(size: 10)).foregroundStyle(Theme.subtext)
                    }
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
                    .frame(maxWidth: .infinity, minHeight: 48)
                    .modifier(IOSBlockBackground(selected: false))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("改到其他日期")
            }
        }
        .sheet(isPresented: $showCustom) {
            IOSReschedulePickDateSheet(start: customStart) { day in
                showCustom = false
                onCustom?(day)
            }
        }
    }
}

/// 改期自选日期：zh_CN 图形日历，选好后点「改到这天」。
struct IOSReschedulePickDateSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    let start: LocalDate
    let onPick: (LocalDate) -> Void
    @State private var day: LocalDate

    init(start: LocalDate, onPick: @escaping (LocalDate) -> Void) {
        self.start = start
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
                    Text("改到这天").font(.system(size: 16, weight: .semibold)).foregroundStyle(.white)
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

/// 象限 2×2 色块。
struct IOSQuadrantBlocks: View {
    let current: Quadrant
    let onPick: (Quadrant) -> Void

    var body: some View {
        LazyVGrid(columns: [GridItem(.flexible(), spacing: 6), GridItem(.flexible(), spacing: 6)], spacing: 6) {
            ForEach(Quadrant.allCases, id: \.self) { quadrant in
                Button { onPick(quadrant) } label: {
                    HStack(spacing: 4) {
                        Text(quadrant.title)
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(quadrant.titleColor)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                        if current == quadrant {
                            Image(systemName: "checkmark").font(.system(size: 11, weight: .bold))
                                .foregroundStyle(quadrant.tint)
                        }
                    }
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .modifier(IOSBlockBackground(selected: current == quadrant, fill: quadrant.fill, stroke: quadrant.tint))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("移到" + quadrant.title)
                .accessibilityAddTraits(current == quadrant ? .isSelected : [])
            }
        }
    }
}

/// 番茄钟时长块：大数字 + 「分钟」。
struct IOSDurationBlocks: View {
    let defaultMinutes: Int
    let onPick: (Int) -> Void

    var body: some View {
        HStack(spacing: 6) {
            ForEach(PomodoroSession.presets, id: \.self) { minutes in
                Button { onPick(minutes) } label: {
                    VStack(spacing: 0) {
                        Text("\(minutes)").font(.system(size: 22, weight: .bold, design: .rounded))
                            .foregroundStyle(minutes == defaultMinutes ? IOSColors.selectedOrange : Theme.text)
                        Text("分钟").font(.system(size: 10)).foregroundStyle(Theme.subtext)
                    }
                    .frame(maxWidth: .infinity, minHeight: 52)
                    .modifier(IOSBlockBackground(selected: minutes == defaultMinutes))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("专注 \(minutes) 分钟")
                .accessibilityHint(minutes == defaultMinutes ? "常用" : "")
            }
        }
    }
}

// MARK: - 行内四个选择块

struct IOSReschedulePicker: View {
    @Environment(AppModel.self) private var model
    let item: OccurrenceItem
    let onRun: (IOSQuickAction?) -> Void

    var body: some View {
        IOSPickerPopover(title: "改期", note: item.task.isRepeating ? "只改这一次" : nil) {
            IOSRescheduleBlocks(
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
        IOSPickerPopover(title: "移到象限", width: 260) {
            IOSQuadrantBlocks(current: item.task.quadrant) { quadrant in
                onRun(IOSQuickActionRules.quadrantChoice(item, selecting: quadrant))
            }
        }
    }
}

struct IOSListPicker: View {
    @Environment(AppModel.self) private var model
    let item: OccurrenceItem
    let onRun: (IOSQuickAction?) -> Void
    let onNewList: () -> Void

    var body: some View {
        IOSPickerPopover(title: "移到分类", width: 210) {
            ScrollView {
                VStack(spacing: 3) {
                    ForEach(model.snapshot.lists, id: \.id) { list in
                        Button { onRun(list.id == item.task.id3 ? nil : .list(list.id)) } label: {
                            HStack(spacing: 8) {
                                Circle().fill(list.swatch).frame(width: 10, height: 10)
                                Text(list.displayName).font(.system(size: 14)).foregroundStyle(Theme.text).lineLimit(1)
                                Spacer(minLength: 0)
                                if list.id == item.task.id3 {
                                    Image(systemName: "checkmark").font(.system(size: 12, weight: .bold))
                                        .foregroundStyle(IOSColors.selectedOrange)
                                }
                            }
                            .padding(.horizontal, 10)
                            .frame(minHeight: 34)
                            .modifier(IOSBlockBackground(selected: list.id == item.task.id3))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(list.displayName)
                        .accessibilityAddTraits(list.id == item.task.id3 ? .isSelected : [])
                    }
                }
            }
            .frame(maxHeight: 190)
            .fixedSize(horizontal: false, vertical: true)
            Button(action: onNewList) {
                HStack(spacing: 6) {
                    Image(systemName: "plus").font(.system(size: 11, weight: .bold))
                    Text("新建分类…").font(.system(size: 13))
                }
                .foregroundStyle(IOSColors.selectedOrange)
                .frame(maxWidth: .infinity, minHeight: 36)
                .modifier(IOSBlockBackground(selected: false))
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
        IOSPickerPopover(title: title) {
            TimelineView(.periodic(from: .now, by: 1)) { context in
                switch IOSQuickActionRules.pomodoroPickerState(session: model.pomodoro, target: item, now: context.date,
                                                                preferredMinutes: model.pomodoroMinutes) {
                case .ready(let defaultMinutes):
                    IOSDurationBlocks(defaultMinutes: defaultMinutes, onPick: onStart)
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
