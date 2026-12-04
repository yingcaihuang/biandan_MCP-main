import SwiftUI

// MARK: - Date ↔ LocalDate / LocalTime

extension LocalTime {
    static func from(_ date: Date, calendar: Calendar = .current) -> LocalTime {
        let parts = calendar.dateComponents([.hour, .minute], from: date)
        return LocalTime(hour: parts.hour ?? 0, minute: parts.minute ?? 0) ?? .startOfDay
    }

    func date(on day: LocalDate, calendar: Calendar = .current) -> Date {
        calendar.date(from: DateComponents(year: day.year, month: day.month, day: day.day,
                                           hour: hour, minute: minute)) ?? Date()
    }
}

extension AppModel {
    /// 按当前侧栏位置生成新建任务的预设。
    func makeNewTaskPreset() -> NewTaskPreset {
        var preset = NewTaskPreset()
        switch sidebarSelection {
        case .list(let id)?:
            preset.listID = id
            preset.listPinned = true
            preset.date = today
        case .undated?:
            preset.date = nil
        case .important?:
            // 在「重要待办」里新建的任务默认标为重要。
            preset.important = true
            preset.date = today
        // 在「逾期」里新建的任务也默认今天（新建的不会是逾期的，会出现在「今天」里）。
        case .overdue?, .collected?, .today?, .next7?, .all?, .quadrant?, .calendar?, .completed?, .abandoned?, .focus?, .habits?, .stats?, .conflicts?, .importer?, nil:
            preset.date = today
        }
        return preset
    }
}

// MARK: - 新建面板：从标题识别日期、日程跟着提醒走

enum NewTaskScheduling {
    struct TitleSchedule: Equatable {
        var date: LocalDate?
        var start: LocalTime?
        var end: LocalTime?
    }

    /// 标题里写的日期和时刻，可以在句子中间（「大龙站明天上午10点测试」→ 明天 10:00–10:30）。都没有时返回 nil。
    static func fromTitle(_ title: String, today: LocalDate, weekStart: Int) -> TitleSchedule? {
        let text = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return nil }
        let events = SentenceScheduleParser.parse(text, base: today, weekStart: weekStart)
        guard let event = events.first(where: { !$0.cancelled && ($0.date != nil || $0.start != nil) }) else {
            return nil
        }
        var found = TitleSchedule(date: event.date, start: event.start, end: nil)
        if let start = event.start {
            found.end = endTime(start: start, end: event.end, minutes: event.durationMinutes)
        }
        return found
    }

    /// 写了结束时刻就用它；写了时长按时长算；否则开始后 30 分钟。
    static func endTime(start: LocalTime, end: LocalTime?, minutes: Int?) -> LocalTime {
        if let end, end > start { return end }
        let begin = start.hour * 60 + start.minute
        if let minutes, minutes > 0 {
            let total = min(begin + minutes, 23 * 60 + 59)
            if total > begin, let shifted = LocalTime(hour: total / 60, minute: total % 60) { return shifted }
        }
        return QuickAddParser.defaultEnd(start)
    }

    /// 开始日期粒子滑杆的一档。
    struct DayStop: Equatable {
        var title: String
        var day: LocalDate
    }

    /// 下一个周一（今天是周一时取下周一）。LocalDate.weekday：0 = 周日。
    static func nextMonday(after day: LocalDate) -> LocalDate {
        let offset = (8 - day.weekday) % 7
        return day.adding(days: offset == 0 ? 7 : offset)
    }

    /// 档位：今天、明天、下周一，加上不在这几档里的日期（标题识别出的、手动选的），按日期排、去重。
    static func dayStops(today: LocalDate, extra: [LocalDate]) -> [DayStop] {
        var stops = [DayStop(title: "今天", day: today), DayStop(title: "明天", day: today.adding(days: 1)),
                     DayStop(title: "下周一", day: nextMonday(after: today))]
        for day in extra { stops.append(DayStop(title: "\(day.month)月\(day.day)日", day: day)) }
        var seen = Set<LocalDate>()
        return stops.filter { seen.insert($0.day).inserted }.sorted { $0.day < $1.day }
    }

    /// 一次性任务的提醒改到结束日期之后：开始、结束日期一起移到提醒那天，天数不变。
    /// 提醒在日程范围内或更早（提前提醒）时返回 nil，不动日期。
    static func datesFollowingReminder(start: LocalDate, end: LocalDate,
                                       reminder: LocalDate) -> (start: LocalDate, end: LocalDate)? {
        guard reminder > end else { return nil }
        return (reminder, reminder.adding(days: max(start.days(to: end), 0)))
    }
}

private struct SubtaskDraft: Identifiable {
    let id = UUID()
    var title: String
}

private enum GoalMode: String, CaseIterable, Identifiable {
    case count, checklist
    var id: String { rawValue }
    var title: String { self == .count ? "按次数" : "子任务" }
}

// MARK: - 新建任务

/// 新建任务（一次性或重复）。外观沿用四象限主题，标题栏随所选象限变色。
struct NewTaskSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss

    @State private var title = ""
    @State private var remark = ""
    @State private var listID: String
    @State private var quadrant: Quadrant
    @State private var hasDate: Bool
    @State private var startDay: Date
    @State private var endDay: Date
    @State private var hasTime = false
    @State private var startClock: Date
    @State private var endClock: Date
    @State private var goalMode: GoalMode = .count
    @State private var targetCount = 1
    @State private var subtasks: [SubtaskDraft] = []
    @State private var remind = true
    /// 手动改过提醒时间后，不再跟着开始时刻走。
    @State private var remindTouched = false
    @State private var remindAt: Date
    @State private var saving = false
    @State private var repeats = false
    @State private var ruleDraft: RuleDraft
    /// 手动改过日期 / 时刻后，标题里识别到的不再覆盖。
    @State private var dateTouched = false
    @State private var timeTouched = false
    @State private var titleSchedule: NewTaskScheduling.TitleSchedule?
    /// 出现过的、不在「今天 / 明天 / 下周一」里的开始日期：滑回别的档后这一档还留着，滑杆不跳。
    @State private var extraDay: LocalDate?
    /// 打开面板时的默认值：标题里的日期、时刻删掉后恢复成这些。
    private let initialHasDate: Bool
    private let initialDay: Date
    private let initialStart: Date

    init(preset: NewTaskPreset) {
        let day = preset.date ?? LocalDate.today()
        let hour = (Calendar.current.component(.hour, from: Date()) + 1) % 24
        let start = (LocalTime(hour: hour, minute: 0) ?? .startOfDay).date(on: day)
        _listID = State(initialValue: preset.listID)
        _quadrant = State(initialValue: Quadrant(important: preset.important, urgent: preset.urgent))
        _hasDate = State(initialValue: preset.date != nil)
        _startDay = State(initialValue: day.date())
        _endDay = State(initialValue: day.date())
        _startClock = State(initialValue: start)
        _endClock = State(initialValue: start.addingTimeInterval(30 * 60))
        _remindAt = State(initialValue: start)
        _ruleDraft = State(initialValue: RuleDraft(start: day))
        initialHasDate = preset.date != nil
        initialDay = day.date()
        initialStart = start
    }

    private var validStart: String { hasTime ? BiandanService.clockText(LocalTime.from(startClock)) : "00:00:00" }
    private var validEnd: String { hasTime ? BiandanService.clockText(LocalTime.from(endClock)) : "23:59:00" }

    /// 没手动改过时，提醒跟着开始日期和时刻走；没有时刻的当天 9:00。
    private var defaultRemindAt: Date {
        let time = hasTime ? LocalTime.from(startClock) : ReminderPolicy.allDayTime
        return time.date(on: LocalDate.today(startDay))
    }

    private var effectiveRemindAt: Date { remindTouched ? remindAt : defaultRemindAt }

    private var remindAtBinding: Binding<Date> {
        Binding(get: { effectiveRemindAt }, set: { newValue in
            remindAt = newValue
            remindTouched = true
            followReminder(newValue)
        })
    }

    /// 改了就记下「手动改过日期」。
    private func markDate<Value>(_ value: Binding<Value>) -> Binding<Value> {
        Binding(get: { value.wrappedValue }, set: { value.wrappedValue = $0; dateTouched = true })
    }

    /// 改了就记下「手动改过时刻」。
    private func markTime<Value>(_ value: Binding<Value>) -> Binding<Value> {
        Binding(get: { value.wrappedValue }, set: { value.wrappedValue = $0; timeTouched = true })
    }

    // MARK: 开始日期粒子滑杆

    private var dayStops: [NewTaskScheduling.DayStop] {
        let start = LocalDate.today(startDay)
        let extras: [LocalDate] = [start] + (extraDay.map { [$0] } ?? [])
        return NewTaskScheduling.dayStops(today: model.today, extra: extras)
    }

    private var dayStopBinding: Binding<Int> {
        Binding(get: {
            let start = LocalDate.today(startDay)
            return dayStops.firstIndex { $0.day == start } ?? 0
        }, set: { index in
            let stops = dayStops
            guard stops.indices.contains(index) else { return }
            setDay(stops[index].day.date())
            dateTouched = true
        })
    }

    private var dayStopSlider: some View {
        ParticleStopSlider(
            selection: dayStopBinding,
            stops: dayStops.map { ParticleStop(id: $0.day.iso, label: $0.title, thumb: "\($0.day.day)") },
            palette: .days, trackHeight: 32,
            accessibilityTitle: "开始日期")
    }

    private var listCounts: [String: Int] { model.counts.perList }

    /// 标题下面的小字：这次按标题设了哪些。
    private var titleHint: String? {
        guard let found = titleSchedule else { return nil }
        var parts: [String] = []
        if let date = found.date, !dateTouched { parts.append("\(date.month)月\(date.day)日") }
        if let start = found.start, !timeTouched, hasDate {
            parts.append(String(format: "%02d:%02d", start.hour, start.minute))
        }
        guard !parts.isEmpty else { return nil }
        return ["已按标题设为", parts.joined(separator: " "), "，可在下面修改"].joined()
    }

    private var trimmedTitle: String { title.trimmingCharacters(in: .whitespacesAndNewlines) }

    var body: some View {
        ThemedSheet("新建任务", subtitle: "保存后同步到你的便单账号，手机和其他设备都能看到",
                    tag: ThemeTag(text: quadrant.title, color: quadrant.tint),
                    headerFill: quadrant.fill, titleColor: quadrant.titleColor) {
            InspectorSection("内容") {
                VStack(alignment: .leading, spacing: 8) {
                    TextField("", text: $title, prompt: Text("要做什么？"))
                        .themedField()
                    if let hint = titleHint {
                        Text(verbatim: hint)
                            .font(.system(size: 11.5))
                            .foregroundStyle(Theme.subtext)
                    }
                    TextField("", text: $remark, prompt: Text("备注（可选）"), axis: .vertical)
                        .lineLimit(2...5)
                        .themedField()
                }
                .padding(10)
            }

            InspectorSection("四象限") {
                VStack(alignment: .leading, spacing: 6) {
                    QuadrantParticlePad(selection: $quadrant, current: nil, height: 140)
                    Text(verbatim: "点一下或拖动，也能用方向键")
                        .font(.system(size: 11))
                        .foregroundStyle(Theme.subtext)
                }
                .padding(10)
            }

            InspectorSection("分类") {
                ListParticleCloud(selection: $listID, lists: model.snapshot.newTaskChoiceLists, current: nil,
                                  counts: listCounts, chipHeight: 28)
                    .padding(10)
            }

            InspectorSection("时间") {
                ThemedRow("指定日期", field: "haveNoTime") { ThemedSwitch(isOn: markDate($hasDate)) }
                if hasDate {
                    dayStopSlider
                        .padding(.horizontal, 10)
                        .padding(.top, 8)
                    ThemedRow("开始日期", field: "startTime") {
                        ThemedDateField(date: markDate($startDay), tint: quadrant.tint)
                    }
                    ThemedRow(repeats ? "重复截止" : "结束日期", field: "endTime") {
                        ThemedDateField(date: markDate($endDay), minimum: startDay, tint: quadrant.tint)
                    }
                    ThemedRow("指定时刻") { ThemedSwitch(isOn: markTime($hasTime)) }
                    if hasTime {
                        ThemedRow("开始时刻", field: "validStartTime") {
                            ThemedTimeField(time: markTime($startClock), tint: quadrant.tint)
                        }
                        ThemedRow("结束时刻", field: "validEndTime") {
                            ThemedTimeField(time: markTime($endClock), tint: quadrant.tint)
                        }
                    }
                    ThemedRow("时间提醒", field: "isRemind") { ThemedSwitch(isOn: $remind) }
                    if remind {
                        ThemedRow("提醒于", field: "remindDate·remindTime") {
                            HStack(spacing: 6) {
                                ThemedDateField(date: remindAtBinding, tint: quadrant.tint)
                                ThemedTimeField(time: remindAtBinding, tint: quadrant.tint)
                            }
                                .labelsHidden()
                        }
                    }
                }
            }

            if hasDate {
                InspectorSection("重复") {
                    ThemedRow("重复", field: "isLoop") { ThemedSwitch(isOn: $repeats) }
                }
                if repeats {
                    RepeatRuleEditor(draft: $ruleDraft, start: LocalDate.today(startDay), end: LocalDate.today(endDay),
                                     validStart: validStart, validEnd: validEnd, tint: quadrant.tint)
                }
            }

            InspectorSection("完成目标") {
                ThemedRow("方式", field: "unitTimeNumber") {
                    ThemedSegmented(selection: $goalMode,
                                    options: GoalMode.allCases.map { ThemeOption(value: $0, title: $0.title) })
                }
                if goalMode == .count {
                    ThemedRow("每次需完成") {
                        Stepper(value: $targetCount, in: 1...99) {
                            Text(verbatim: "\(targetCount) 次")
                        }
                        .fixedSize()
                    }
                } else {
                    VStack(alignment: .leading, spacing: 6) {
                        ForEach($subtasks) { $draft in
                            HStack(spacing: 6) {
                                TextField("", text: $draft.title, prompt: Text("子任务"))
                                    .themedField()
                                Button {
                                    subtasks.removeAll { $0.id == draft.id }
                                } label: {
                                    Image(systemName: "minus.circle")
                                        .foregroundStyle(Theme.subtext)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        Button("＋ 添加子任务") { subtasks.append(SubtaskDraft(title: "")) }
                            .buttonStyle(.themed)
                            .disabled(subtasks.count >= 20)
                    }
                    .padding(10)
                    .overlay(alignment: .top) {
                        Rectangle().fill(Color(hex: 0xF0EADD)).frame(height: 1)
                    }
                }
            }

            ThemedErrorText(message: model.operationError)
        } footer: {
            if saving { ProgressView().controlSize(.small) }
            Spacer()
            Button("取消") { dismiss() }
                .buttonStyle(.themed)
                .keyboardShortcut(.cancelAction)
            Button("创建") { save() }
                .buttonStyle(.themedPrimary)
                .keyboardShortcut(.defaultAction)
                .disabled(trimmedTitle.isEmpty || saving)
        }
        .frame(width: 520, height: 660)
        // 开始日期晚于结束日期时，结束日期跟着移。
        .onChange(of: startDay) { _, newValue in
            if endDay < newValue { endDay = newValue }
            // 开始日期不在「今天 / 明天 / 下周一」里时记下，滑杆上留一档给它。
            let day = LocalDate.today(newValue)
            let base = NewTaskScheduling.dayStops(today: model.today, extra: []).map(\.day)
            if !base.contains(day) { extraDay = day }
        }
        // 打开重复时，截止日期默认延后一个月。
        .onChange(of: repeats) { _, on in
            let start = LocalDate.today(startDay)
            if on && LocalDate.today(endDay) <= start {
                endDay = start.adding(months: 1).date()
            }
        }
        // 同一天里结束时刻不晚于开始时刻时，结束时刻自动设为开始后 30 分钟。
        .onChange(of: startClock) { _, newValue in
            guard LocalDate.today(startDay) == LocalDate.today(endDay) else { return }
            let start = LocalTime.from(newValue)
            guard LocalTime.from(endClock) <= start else { return }
            let total = min(start.hour * 60 + start.minute + 30, 23 * 60 + 59)
            if let shifted = LocalTime(hour: total / 60, minute: total % 60) {
                endClock = shifted.date(on: LocalDate.today(endClock))
            }
        }
        .onAppear {
            model.operationError = nil
            // 待建的「工作」已经有同名分类时换成它的 ID，胶囊才对得上选中项（原 ThemedListPicker 也这样做）。
            listID = model.snapshot.resolvedListID(listID)
        }
        // 标题里写了「明天上午10点」这类日期、时刻时，填进没手动改过的字段。
        .onChange(of: title) { _, newValue in applyTitleSchedule(newValue) }
    }

    private func applyTitleSchedule(_ text: String) {
        let found = NewTaskScheduling.fromTitle(text, today: model.today, weekStart: model.weekStart)
        titleSchedule = found
        if !dateTouched {
            // 只写了时刻、面板本来没日期时，按今天。
            if let date = found?.date ?? (found?.start != nil && !initialHasDate ? model.today : nil) {
                hasDate = true
                setDay(date.date())
            } else {
                hasDate = initialHasDate
                setDay(initialDay)
            }
        }
        if !timeTouched {
            let day = LocalDate.today(startDay)
            if let start = found?.start, hasDate {
                hasTime = true
                startClock = start.date(on: day)
                endClock = (found?.end ?? QuickAddParser.defaultEnd(start)).date(on: day)
            } else {
                hasTime = false
                startClock = initialStart
                endClock = initialStart.addingTimeInterval(30 * 60)
            }
        }
    }

    /// 换开始日期；一次性任务的结束日期跟着移，天数不变（重复任务的截止日期由 onChange 保证不早于开始）。
    private func setDay(_ day: Date) {
        let span = LocalDate.today(startDay).days(to: LocalDate.today(endDay))
        startDay = day
        if !repeats { endDay = LocalDate.today(day).adding(days: max(span, 0)).date() }
    }

    /// 一次性任务的提醒改到结束日期之后：开始、结束日期一起移到提醒那天。提前提醒不动。
    private func followReminder(_ at: Date) {
        guard hasDate, !repeats else { return }
        guard let moved = NewTaskScheduling.datesFollowingReminder(
            start: LocalDate.today(startDay), end: LocalDate.today(endDay), reminder: LocalDate.today(at)) else { return }
        startDay = moved.start.date()
        endDay = moved.end.date()
        dateTouched = true
    }

    private func save() {
        var input = CreateTaskInput(title: trimmedTitle)
        input.remark = remark
        input.listID = listID
        input.important = quadrant.isImportant
        input.urgent = quadrant.isUrgent
        if hasDate {
            let start = LocalDate.today(startDay)
            let end = max(LocalDate.today(endDay), start)
            input.startDate = start
            input.endDate = end
            if hasTime {
                input.startTime = LocalTime.from(startClock)
                input.endTime = LocalTime.from(endClock)
            }
            if remind {
                let at = effectiveRemindAt
                input.reminderDate = LocalDate.today(at)
                input.reminderTime = LocalTime.from(at)
            }
            if repeats {
                input.repeatRule = ruleDraft.rule
                input.habit = ruleDraft.habit
            }
        }
        switch goalMode {
        case .count:
            input.targetCount = targetCount
        case .checklist:
            let titles = subtasks.map { $0.title.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
            if titles.isEmpty {
                input.targetCount = 1
            } else {
                input.subtasks = titles
            }
        }
        saving = true
        let final = input
        Task {
            let ok = await model.createTask(final)
            saving = false
            if ok { dismiss() }
        }
    }
}

// MARK: - 删除确认

/// 删除前先预览影响范围；重复任务需要选择范围。
struct DeleteTaskSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    let item: OccurrenceItem

    @State private var scope: DeleteScope = .occurrence
    @State private var plan: DeletePlan?
    @State private var loading = false
    @State private var working = false

    var body: some View {
        let quadrant = item.task.quadrant
        ThemedSheet("删除任务",
                    subtitle: item.task.taskTitle.isEmpty ? "（无标题）" : item.task.taskTitle,
                    tag: ThemeTag(text: "无法撤销", color: Theme.overdue),
                    headerFill: quadrant.fill, titleColor: quadrant.titleColor) {
            if item.task.isRepeating {
                InspectorSection("删除范围") {
                    ThemedChoiceList(selection: $scope,
                                     options: DeleteScope.allCases.map { ThemeOption(value: $0, title: $0.title) })
                }
                if scope == .futurePending, let start = item.occurrence.startDate {
                    Text(verbatim: "从 \(start.iso) 起，未完成的实例会被删除。")
                        .font(.system(size: 12))
                        .foregroundStyle(Theme.subtext)
                }
            }

            InspectorSection("影响范围") {
                HStack(spacing: 6) {
                    if loading {
                        ProgressView().controlSize(.small)
                        Text("正在计算影响范围…")
                    } else if let plan {
                        Image(systemName: "info.circle").foregroundStyle(Theme.subtext)
                        Text(verbatim: "将删除 \(plan.occurrenceIDs.count) 个执行实例"
                             + (plan.deletesTaskDefinition ? "，并删除任务定义。" : "，保留任务定义。"))
                    } else {
                        Text("无法计算影响范围")
                    }
                    Spacer(minLength: 0)
                }
                .font(.system(size: 12.5))
                .foregroundStyle(Color(hex: 0x4A453C))
                .padding(10)
            }

            Text("删除会同步到云端和其他设备。")
                .font(.system(size: 11.5))
                .foregroundStyle(Theme.overdue)

            ThemedErrorText(message: model.operationError)
        } footer: {
            if working { ProgressView().controlSize(.small) }
            Spacer()
            Button("取消") { dismiss() }
                .buttonStyle(.themed)
                .keyboardShortcut(.cancelAction)
            Button("删除", role: .destructive) { confirm() }
                .buttonStyle(.themedDestructive)
                .keyboardShortcut(.defaultAction)
                .disabled(working || loading || plan == nil)
        }
        .frame(width: 440, height: item.task.isRepeating ? 440 : 330)
        .onAppear { model.operationError = nil }
        .task(id: scope) { await refresh() }
    }

    private func refresh() async {
        loading = true
        plan = await model.deletePlan(item, scope: scope)
        loading = false
    }

    private func confirm() {
        working = true
        Task {
            let ok = await model.deleteTask(item, scope: scope)
            working = false
            if ok { dismiss() }
        }
    }
}
