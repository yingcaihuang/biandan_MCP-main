import MapKit
import SwiftUI

/// 添加 / 编辑表单共用的小组件。只读写 `IOSTaskDraft`，不直接调用核心写入。
enum IOSFormTime {
    private static var calendar: Calendar { IOSDateFormat.calendar(weekStart: 0) }
    /// 固定在 2001-01-01 这一天上设置时刻，避免随当前日期漂移（夏令时等）。
    static func date(_ time: LocalTime) -> Date {
        let base = calendar.date(from: DateComponents(year: 2001, month: 1, day: 1)) ?? Date(timeIntervalSinceReferenceDate: 0)
        return calendar.date(bySettingHour: time.hour, minute: time.minute, second: 0, of: base) ?? base
    }
    static func time(_ date: Date) -> LocalTime {
        let c = calendar.dateComponents([.hour, .minute], from: date)
        return LocalTime(hour: c.hour ?? 0, minute: c.minute ?? 0) ?? .startOfDay
    }
    static func binding(_ date: Binding<LocalDate?>, fallback: LocalDate) -> Binding<Date> {
        Binding(get: { (date.wrappedValue ?? fallback).date() },
                set: { date.wrappedValue = IOSCalendarView.localDate($0) })
    }
    static func dateBinding(_ date: Binding<LocalDate>) -> Binding<Date> {
        Binding(get: { date.wrappedValue.date() }, set: { date.wrappedValue = IOSCalendarView.localDate($0) })
    }
}

// MARK: - 胶囊 / 展开行

/// 工具条里的胶囊按钮：图标 + 可选文字，选中态为橙色。
struct IOSChip: View {
    let icon: String
    var title: String?
    var tint: Color = .secondary
    var active = false

    var body: some View {
        HStack(spacing: 4) {
            Image(systemName: icon).font(.system(size: 15, weight: .semibold))
            if let title { Text(title).font(.system(size: 14, weight: .medium)).lineLimit(1) }
        }
        .foregroundStyle(active ? IOSColors.selectedOrange : tint)
        .padding(.horizontal, 12)
        .frame(minWidth: 40, minHeight: 36)
        .background(active ? IOSColors.selectedOrange.opacity(0.14) : Color.primary.opacity(0.06), in: Capsule())
        .contentShape(Capsule())
    }
}

/// 一行：图标 + 标题 + 当前值，点击展开 / 收起下面的内容。
struct IOSExpandRow<Content: View>: View {
    let icon: String
    let title: String
    var value: String?
    @Binding var expanded: Bool
    @ViewBuilder var content: () -> Content

    var body: some View {
        VStack(spacing: 0) {
            Button {
                withMotion(.easeOut(0.2)) { expanded.toggle() }
            } label: {
                HStack(spacing: 10) {
                    Image(systemName: icon).frame(width: 22).foregroundStyle(.secondary)
                    Text(title).foregroundStyle(.primary)
                    Spacer(minLength: 8)
                    if let value { Text(value).foregroundStyle(.secondary).lineLimit(2).multilineTextAlignment(.trailing).fixedSize(horizontal: false, vertical: true) }
                    Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(.tertiary)
                        .rotationEffect(.degrees(expanded ? 90 : 0))
                }
                .font(.system(size: 16))
                .padding(.vertical, 12)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if expanded {
                VStack(alignment: .leading, spacing: 10) { content() }
                    .padding(.bottom, 12)
                    .motionTransition(.opacity)
            }
        }
    }
}

// MARK: - 分类浮层

/// 添加待办、任务详情的分类：和待办行、「更多」面板同一个色点星云胶囊（IOSListChooser），选好后点「设为「X」」。
/// 这里改的是还没保存的草稿，所以用「设为」。
struct IOSListPopover: View {
    let lists: [TodoList]
    @Binding var selection: String
    /// 新建待办：没有「工作」时最前面有个待建的「工作」（添加时才新建）。任务详情改的是已有待办，不传。
    var forNewTask = false
    var onPick: () -> Void = {}

    var body: some View {
        IOSPickerPopover(title: "分类", width: 320) {
            IOSListChooser(current: selection, verb: "设为", forNewTask: forNewTask) { id in
                selection = id
                onPick()
            }
        }
    }
}

// MARK: - 四象限气泡

extension Quadrant {
    /// 2×2 圆点的排列顺序：左上 重要且紧急，右上 重要不紧急，左下 紧急不重要，右下 都不是。
    static let grid: [[Quadrant]] = [[.importantUrgent, .importantNotUrgent], [.notImportantUrgent, .neither]]
}

/// 添加待办、任务详情的四象限：和待办行同一个 2×2 粒子面板（IOSQuadrantChooser），选好后点「设为「X」」。
struct IOSQuadrantPopover: View {
    @Binding var quadrant: Quadrant
    var onPick: () -> Void = {}

    var body: some View {
        IOSPickerPopover(title: "四象限", width: 300) {
            IOSQuadrantChooser(current: quadrant, padHeight: 160, verb: "设为") { picked in
                quadrant = picked
                onPick()
            }
        }
    }
}

// MARK: - 提醒

struct IOSReminderMenu: View {
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Binding var draft: IOSTaskDraft
    var onChange: () -> Void = {}

    private var choices: [IOSReminderOffset] {
        var list = IOSReminderOffset.presets
        if case .absolute = draft.reminder { list.append(draft.reminder) }
        return list
    }

    var body: some View {
        Menu {
            ForEach(choices, id: \.self) { choice in
                Button {
                    draft.reminder = choice
                    onChange()
                } label: {
                    if draft.reminder == choice { Label(choice.title, systemImage: "checkmark") } else { Text(choice.title) }
                }
            }
        } label: {
            IOSChip(icon: draft.reminder == .none ? "bell" : "bell.fill",
                    title: draft.reminder == .none ? nil : chipTitle,
                    active: draft.reminder != .none)
        }
        .disabled(draft.startDate == nil && !isAbsolute)
    }

    /// 胶囊里用短写法（不带星期），窄屏不被截断。
    private var chipTitle: String {
        if case .absolute(let date, let time) = draft.reminder {
            if sizeClass == .compact { return time.shortText }
            return IOSDateFormat.shortDay(date, today: .today()) + " " + time.shortText
        }
        return draft.reminder.title
    }
    private var isAbsolute: Bool {
        if case .absolute = draft.reminder { return true }
        return false
    }
}

// MARK: - 日期

/// 日期：点胶囊弹出和待办行改期同一个粒子滑杆（IOSRescheduleSlider），在今天 / 明天 / 下周一之间选，
/// 下面「选日期…」「无日期」，最后点「设为明天（12月1日）」。
struct IOSDateMenu: View {
    @Binding var draft: IOSTaskDraft
    let today: LocalDate
    var onChange: () -> Void = {}
    @State private var open = false

    private func set(_ date: LocalDate?) {
        draft.startDate = date
        draft.endDate = date
        if date == nil { draft.repeatRule = nil }
        onChange()
        open = false
    }

    static func nextMonday(after today: LocalDate) -> LocalDate {
        // weekday: 0 = 周日 … 6 = 周六
        let delta = (8 - today.weekday) % 7
        return today.adding(days: delta == 0 ? 7 : delta)
    }

    static func title(_ date: LocalDate?, today: LocalDate) -> String {
        IOSDateFormat.menuTitle(date, today: today)
    }
    var body: some View {
        Button { open = true } label: {
            IOSChip(icon: "calendar", title: Self.title(draft.startDate, today: today), active: draft.startDate != nil)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("日期：\(Self.title(draft.startDate, today: today))")
        .popover(isPresented: $open) {
            IOSPickerPopover(title: "日期", width: 320) {
                IOSRescheduleSlider(
                    options: IOSQuickActionRules.dateOptions(current: draft.startDate, today: today),
                    canClear: draft.startDate != nil,
                    onPick: { set($0.date) },
                    onClear: { set(nil) },
                    onCustom: { set($0) },
                    customStart: draft.startDate ?? today,
                    verb: "设为")
            }
        }
    }
}

/// 日期行：显示「11月24日 周二」+ 相对日期标签，点击弹出（隐形的）系统日期选择器。
struct IOSDateRow: View {
    let title: String
    let day: LocalDate
    let today: LocalDate
    let selection: Binding<Date>
    var minimum: Date?

    var body: some View {
        HStack {
            Text(title)
            Spacer(minLength: 8)
            Text(IOSDateFormat.day(day, today: today))
                .foregroundStyle(Theme.text)
                .padding(.horizontal, 10).padding(.vertical, 6)
                .background(Color.primary.opacity(0.06), in: RoundedRectangle(cornerRadius: 8))
                .overlay { picker.colorMultiply(.clear).opacity(0.02) }
                .clipShape(RoundedRectangle(cornerRadius: 8))
            Text(IOSDateFormat.relative(day, today: today))
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(IOSColors.selectedOrange)
                .padding(.horizontal, 8).padding(.vertical, 3)
                .background(IOSColors.selectedOrange.opacity(0.14), in: Capsule())
        }
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private var picker: some View {
        if let minimum {
            DatePicker(title, selection: selection, in: minimum..., displayedComponents: .date).labelsHidden()
        } else {
            DatePicker(title, selection: selection, displayedComponents: .date).labelsHidden()
        }
    }
}

// MARK: - 日程（全天 / 起止 / 重复）

struct IOSScheduleEditor: View {
    @Binding var draft: IOSTaskDraft
    let today: LocalDate
    /// 编辑已有重复任务时为 true：核心不支持改回「仅一次」。
    var lockedRepeating = false
    var onChange: () -> Void = {}

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Toggle("指定日期", isOn: Binding(get: { draft.startDate != nil },
                                              set: { draft.setHasDate($0, today: today); onChange() }))
                .tint(IOSColors.selectedOrange)
                .disabled(lockedRepeating)
            if draft.startDate == nil {
                Text("无日期。打开「指定日期」后可以设置时刻、提醒和重复。").font(.footnote).foregroundStyle(.secondary)
            } else {
                IOSDateRow(title: "开始", day: draft.startDate ?? today, today: today,
                           selection: IOSFormTime.binding(startBinding, fallback: today))
                IOSDateRow(title: "结束", day: draft.endDate ?? draft.startDate ?? today, today: today,
                           selection: IOSFormTime.binding(endBinding, fallback: draft.startDate ?? today),
                           minimum: (draft.startDate ?? today).date())
                Toggle("指定时刻", isOn: Binding(get: { !draft.allDay }, set: { draft.allDay = !$0; onChange() }))
                    .tint(IOSColors.selectedOrange)
                if !draft.allDay {
                    DatePicker("开始时刻", selection: Binding(get: { IOSFormTime.date(draft.startTime) },
                                                               set: { draft.startTime = IOSFormTime.time($0); onChange() }),
                               displayedComponents: .hourAndMinute)
                    DatePicker("结束时刻", selection: Binding(get: { IOSFormTime.date(draft.endTime) },
                                                               set: { draft.endTime = IOSFormTime.time($0); onChange() }),
                               displayedComponents: .hourAndMinute)
                }
                IOSRepeatPicker(draft: $draft, lockedRepeating: lockedRepeating, onChange: onChange)
            }
        }
        .font(.system(size: 16))
    }

    private var startBinding: Binding<LocalDate?> {
        Binding(get: { draft.startDate }, set: {
            guard let value = $0 else { return }
            let span = draft.startDate.flatMap { start in draft.endDate.map { start.days(to: $0) } } ?? 0
            draft.startDate = value
            draft.endDate = value.adding(days: max(span, 0))
            onChange()
        })
    }
    private var endBinding: Binding<LocalDate?> {
        Binding(get: { draft.endDate ?? draft.startDate }, set: { draft.endDate = $0; onChange() })
    }

    /// 摘要，例如「今天全天（仅一次）」。
    static func summary(_ draft: IOSTaskDraft, today: LocalDate) -> String {
        guard let start = draft.startDate else { return "无日期" }
        var text = IOSDateFormat.menuTitle(start, today: today)
        if let end = draft.endDate, end != start { text += " – " + IOSDateFormat.menuTitle(end, today: today) }
        text += draft.allDay ? "全天" : " " + draft.startTime.shortText + "–" + draft.endTime.shortText
        text += "（" + IOSRepeatPicker.title(draft.repeatRule) + "）"
        return text
    }
}

private extension Binding {
    func onChange(_ action: @escaping () -> Void) -> Binding<Value> {
        Binding(get: { wrappedValue }, set: { wrappedValue = $0; action() })
    }
}

// MARK: - 重复

struct IOSRepeatPicker: View {
    @Environment(AppModel.self) private var model
    @Binding var draft: IOSTaskDraft
    var lockedRepeating = false
    var onChange: () -> Void = {}
    @State private var editing: RuleDraft?

    private static let presets: [(title: String, rule: RepeatRule)] = [
        ("每天", RepeatRule(mode: .daily, durationDays: 1)),
        ("工作日", RepeatRule(mode: .workdays, durationDays: 1)),
    ]

    static func title(_ rule: RepeatRule?) -> String {
        guard let rule else { return "仅一次" }
        if rule.mode == .custom, let unit = rule.unit {
            let interval = rule.interval ?? 1
            switch unit {
            case .week where interval == 1: return "每周"
            case .month where interval == 1: return "每月"
            case .year where interval == 1: return "每年"
            default: return "自定义"
            }
        }
        return rule.mode.title
    }

    private func preset(_ unit: LoopUnitKind, start: LocalDate) -> RepeatRule {
        var rule = RuleDraft(start: start)
        rule.mode = .custom
        rule.unit = unit
        rule.interval = 1
        return rule.rule
    }

    var body: some View {
        let start = draft.startDate ?? model.today
        VStack(alignment: .leading, spacing: 10) {
        Menu {
            if !lockedRepeating {
                Button("不重复") { draft.repeatRule = nil; draft.habit = false; onChange() }
            }
            ForEach(Self.presets, id: \.title) { item in
                Button(item.title) { draft.repeatRule = item.rule; onChange() }
            }
            Button("每周") { draft.repeatRule = preset(.week, start: start); onChange() }
            Button("每月") { draft.repeatRule = preset(.month, start: start); onChange() }
            Button("每年") { draft.repeatRule = preset(.year, start: start); onChange() }
            Button("自定义…") {
                editing = RuleDraft(rule: draft.repeatRule ?? preset(.week, start: start), start: start, habit: draft.habit)
            }
        } label: {
            HStack {
                Text("重复").foregroundStyle(.primary)
                Spacer()
                Text(Self.title(draft.repeatRule)).foregroundStyle(.secondary)
                Image(systemName: "chevron.up.chevron.down").font(.caption).foregroundStyle(.tertiary)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        if draft.repeatRule != nil {
            Toggle("标记为习惯（打卡）", isOn: $draft.habit.onChange(onChange)).tint(IOSColors.selectedOrange)
        }
        }
        .onAppear {
            // 仅 Debug：BIANDAN_IOS_SHEET=detail-fields:repeat-rule 时自动打开自定义重复。
            if IOSLaunchSheet.current == "detail-fields:repeat-rule", editing == nil {
                editing = RuleDraft(rule: draft.repeatRule ?? preset(.week, start: start), start: start, habit: draft.habit)
            }
        }
        .sheet(isPresented: Binding(get: { editing != nil }, set: { if !$0 { editing = nil } })) {
            IOSRepeatRuleSheet(draft: Binding(get: { editing ?? RuleDraft(start: start) }, set: { editing = $0 }),
                               start: start, validStart: draft.allDay ? "00:00:00" : draft.startTime.text,
                               validEnd: draft.allDay ? "23:59:00" : draft.endTime.text) { result in
                draft.repeatRule = result.rule
                draft.habit = result.habit
                onChange()
            }
        }
    }
}

/// 共享的 `RepeatRuleEditor` 是 macOS 风格的，这里包一层导航栏和滚动。
struct IOSRepeatRuleSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @Binding var draft: RuleDraft
    let start: LocalDate
    let validStart: String
    let validEnd: String
    let onDone: (RuleDraft) -> Void

    var body: some View {
        NavigationStack {
            ScrollView {
                RepeatRuleEditor(draft: $draft, start: start, end: QuickAddParser.seriesEnd(start, draft.rule),
                                 validStart: validStart, validEnd: validEnd, tint: IOSColors.selectedOrange)
                    .padding()
            }
            .background(Theme.background)
            .navigationTitle("自定义重复")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { onDone(draft); dismiss() }
                }
            }
        }
        .environment(model)
    }
}

// MARK: - 子任务

struct IOSSubtaskEditor: View {
    @Binding var subtasks: [String]
    var onChange: () -> Void = {}
    @State private var newTitle = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ForEach(subtasks.indices, id: \.self) { index in
                HStack(spacing: 8) {
                    Image(systemName: "circle").foregroundStyle(.secondary)
                    TextField("子任务", text: Binding(get: { subtasks[index] },
                                                    set: { if subtasks.indices.contains(index) { subtasks[index] = $0; onChange() } }))
                    Button {
                        subtasks.remove(at: index)
                        onChange()
                    } label: {
                        Image(systemName: "minus.circle.fill").foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("删除子任务")
                }
            }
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
        .font(.system(size: 16))
    }

    private func commit() {
        let text = newTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        subtasks.append(text)
        newTitle = ""
        onChange()
    }
}

// MARK: - 地点

struct IOSLocationRow: View {
    @Binding var draft: IOSTaskDraft
    /// 纬度 / 经度输入框：详情里直接显示；新建里放在「更多选项」。
    var showsCoordinates = true
    var onChange: () -> Void = {}
    @State private var picking = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            TextField("无地点", text: $draft.locationName.onChange(onChange))
                .font(.system(size: 16))
            HStack {
                Button {
                    picking = true
                } label: {
                    Label(draft.hasCoordinate ? "重新选点" : "在地图上选点", systemImage: "mappin.and.ellipse")
                        .font(.system(size: 15, weight: .medium))
                }
                Spacer()
                if draft.hasLocation {
                    Button("清除", role: .destructive) {
                        draft.locationName = ""
                        draft.latitude = nil
                        draft.longitude = nil
                        draft.locationRemind = false
                        onChange()
                    }
                    .font(.system(size: 15))
                }
            }
            if showsCoordinates { IOSCoordinateEditor(draft: $draft, onChange: onChange) }
            Toggle("到达地点时提醒", isOn: $draft.locationRemind.onChange(onChange))
                .tint(IOSColors.selectedOrange)
                .disabled(!draft.hasCoordinate)
            if !draft.hasCoordinate {
                Text("先选点或填写经纬度，才能开启地点提醒。").font(.footnote).foregroundStyle(.secondary)
            }
        }
        .sheet(isPresented: $picking) {
            let initial = draft.hasCoordinate ? CLLocationCoordinate2D(latitude: draft.latitude!, longitude: draft.longitude!) : nil
            IOSLocationPicker(initialName: draft.locationName, initial: initial) { picked in
                draft.locationName = picked.name
                draft.latitude = picked.latitude
                draft.longitude = picked.longitude
                onChange()
            }
        }
    }
}
