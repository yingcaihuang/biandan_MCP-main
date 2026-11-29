import Foundation

/// 表单里的控件分组。用户手动改过的分组不再被自然语言解析覆盖。
enum IOSDraftField: Hashable, Sendable {
    case title, list, quadrant, date, time, repeatRule, reminder, location
}

/// 提醒：不提醒 / 开始前 N 分钟（0 = 准时）/ 固定日期时刻。
/// 核心只存绝对日期 + 时刻，偏移只是界面上的预设，读回时再反推。
enum IOSReminderOffset: Hashable, Sendable {
    case none
    case before(Int)
    case absolute(LocalDate, LocalTime)

    /// 菜单里的预设（顺序即显示顺序）。
    static let presets: [IOSReminderOffset] = [.none, .before(0), .before(5), .before(15), .before(30),
                                               .before(60), .before(120), .before(1440)]

    var title: String {
        switch self {
        case .none: return "不提醒"
        case .before(0): return "准时"
        case .before(let minutes) where minutes % 1440 == 0: return "提前\(minutes / 1440)天"
        case .before(let minutes) where minutes % 60 == 0: return "提前\(minutes / 60)小时"
        case .before(let minutes): return "提前\(minutes)分钟"
        case .absolute(let date, let time): return IOSDateFormat.dateTime(date, time, today: .today())
        }
    }

    private static func floorDiv(_ a: Int, _ b: Int) -> Int {
        let q = a / b
        return (a % b != 0 && (a < 0) != (b < 0)) ? q - 1 : q
    }

    /// 换算成核心要的绝对日期 + 时刻。开始时刻缺省（全天）按 9:00，与 `ReminderPolicy.fillDefault` 一致。
    static func resolve(_ offset: IOSReminderOffset, startDate: LocalDate?, startTime: LocalTime?) -> (date: LocalDate, time: LocalTime)? {
        switch offset {
        case .none:
            return nil
        case .absolute(let date, let time):
            return (date, time)
        case .before(let minutes):
            guard let startDate else { return nil }
            let base = startTime ?? ReminderPolicy.allDayTime
            let total = base.hour * 60 + base.minute - minutes
            let shift = floorDiv(total, 1440)
            let rest = total - shift * 1440
            guard let time = LocalTime(hour: rest / 60, minute: rest % 60) else { return nil }
            return (startDate.adding(days: shift), time)
        }
    }

    /// 从任务已存的提醒时刻反推偏移；对不上任何预设就保留绝对时刻。
    static func infer(task: TaskDef, startDate: LocalDate?, startTime: LocalTime?) -> IOSReminderOffset {
        guard task.hasTimeReminder, let date = LocalDate(iso: task.remindDate),
              let time = LocalTime(text: task.remindTime) else { return .none }
        guard let startDate else { return .absolute(date, time) }
        let base = startTime ?? ReminderPolicy.allDayTime
        let minutes = date.days(to: startDate) * 1440 + (base.hour * 60 + base.minute) - (time.hour * 60 + time.minute)
        let candidate = IOSReminderOffset.before(minutes)
        return presets.contains(candidate) ? candidate : .absolute(date, time)
    }
}

/// 完成目标的方式：按次数（每次需要完成 N 次）/ 子任务清单。
enum IOSGoalMode: Hashable, Sendable { case count, checklist }
/// 添加 / 编辑共用的表单草稿。纯数据，不依赖界面。
struct IOSTaskDraft: Equatable, Sendable {
    var title = ""
    var remark = ""
    var listID = TodoList.defaultID
    var important = false
    var urgent = false
    var collected = false
    /// nil = 无日期。
    var startDate: LocalDate?
    var endDate: LocalDate?
    var allDay = true
    var startTime = LocalTime(hour: 9, minute: 0)!
    var endTime = LocalTime(hour: 9, minute: 30)!
    var reminder: IOSReminderOffset = .none
    var repeatRule: RepeatRule?
    var habit = false
    var subtasks: [String] = []
    /// 完成目标方式与每次次数（1...99）。子任务只在 `.checklist` 下生效，切回按次数时保留输入但不写入。
    var goalMode: IOSGoalMode = .count
    var targetCount = 1
    var locationName = ""
    /// 坐标文字缓冲：输入到一半（只填了一个、不是数字）时不写入，`coordinateError` 给出提示。
    var latitudeText = ""
    var longitudeText = ""
    var locationRemind = false

    init() {}

    init(preset: NewTaskPreset) {
        listID = preset.listID
        important = preset.important
        urgent = preset.urgent
        startDate = preset.date
        endDate = preset.date
        reminder = preset.date == nil ? .none : .before(0)
    }

    /// 从已有任务读回。重复任务的提醒按系列开始日期反推（提醒时刻对每一次都生效）。
    init(item: OccurrenceItem) {
        let task = item.task
        let occurrence = item.occurrence
        title = task.taskTitle
        let content = task.content
        remark = content.remark
        subtasks = content.subtasks
        goalMode = task.goal.isChecklist ? .checklist : .count
        targetCount = task.goal.isChecklist ? 1 : min(max(task.goal.targetCount, 1), 99)
        listID = task.id3
        important = task.important
        urgent = task.urgent
        collected = task.collected
        if !task.undated {
            startDate = occurrence.startDate
            endDate = occurrence.endDate
        }
        let from = occurrence.startClock
        let to = occurrence.endClock
        allDay = (from == nil || from == .startOfDay) && (to == nil || to! >= LocalTime(hour: 23, minute: 59)!)
        if !allDay {
            startTime = from ?? startTime
            endTime = to ?? QuickAddParser.defaultEnd(startTime)
        }
        repeatRule = RepeatRule(task: task)
        habit = task.isHabit
        if task.hasLocation {
            locationName = task.location
            if task.hasCoordinate {
                latitude = task.latitude
                longitude = task.longitude
            }
            locationRemind = task.hasLocationReminder
        }
        if task.isRepeating, let seriesStart = task.startDate {
            let clock = task.startClock
            reminder = .infer(task: task, startDate: seriesStart, startTime: clock == .startOfDay ? nil : clock)
        } else {
            reminder = .infer(task: task, startDate: startDate, startTime: allDay ? nil : startTime)
        }
    }

    var trimmedTitle: String { title.trimmingCharacters(in: .whitespacesAndNewlines) }
    var cleanSubtasks: [String] {
        subtasks.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
    }
    /// 完成目标里真正生效的子任务；按次数、或清单为空时为空。
    var goalSubtasks: [String] { goalMode == .checklist ? cleanSubtasks : [] }
    /// 按次数的目标次数；清单方式（含清单为空）固定为 1。
    var goalCount: Int { goalMode == .count ? min(max(targetCount, 1), 99) : 1 }
    var latitude: Double? {
        get { Self.number(latitudeText) }
        set { latitudeText = newValue.map(GeoText.format) ?? "" }
    }
    var longitude: Double? {
        get { Self.number(longitudeText) }
        set { longitudeText = newValue.map(GeoText.format) ?? "" }
    }
    private static func number(_ text: String) -> Double? {
        let trimmed = text.trimmingCharacters(in: .whitespaces)
        return trimmed.isEmpty ? nil : Double(trimmed)
    }
    /// 两个都为空，或两个都是范围内的数字时有效（与 macOS 检查坐标的规则一致）。
    var coordinateError: String? {
        let lat = latitudeText.trimmingCharacters(in: .whitespaces)
        let lon = longitudeText.trimmingCharacters(in: .whitespaces)
        if lat.isEmpty && lon.isEmpty { return nil }
        guard GeoText.coordinate(latitude: lat, longitude: lon) != nil else {
            return "纬度和经度需要一起填写，并且是数字。"
        }
        return nil
    }
    var hasCoordinate: Bool { coordinateError == nil && latitude != nil && longitude != nil }
    var hasLocation: Bool { !locationName.trimmingCharacters(in: .whitespaces).isEmpty || hasCoordinate }
    var quadrant: Quadrant {
        get { Quadrant(important: important, urgent: urgent) }
        set { important = newValue.isImportant; urgent = newValue.isUrgent }
    }
    var resolvedReminder: (date: LocalDate, time: LocalTime)? {
        IOSReminderOffset.resolve(reminder, startDate: startDate, startTime: allDay ? nil : startTime)
    }
    /// 「时间提醒」开关。提醒需要日期：没有开始日期时打不开；打开时默认「准时」（= 开始时刻，全天为 9:00）。
    var remindEnabled: Bool {
        get { reminder != .none }
        set {
            if !newValue { reminder = .none } else if reminder == .none, startDate != nil { reminder = .before(0) }
        }
    }
    /// 提醒日期 / 时刻（偏移预设会换算成绝对值显示）。改其中任何一个都会变成固定的绝对提醒。
    var reminderDate: LocalDate? { resolvedReminder?.date }
    var reminderClock: LocalTime? { resolvedReminder?.time }
    mutating func setReminder(date: LocalDate? = nil, time: LocalTime? = nil) {
        guard let current = resolvedReminder ?? startDate.map({ ($0, ReminderPolicy.allDayTime) }) else { return }
        reminder = .absolute(date ?? current.date, time ?? current.time)
    }
    /// 「指定日期」开关：关闭时同时清掉重复和提醒（它们都依赖日期）。
    mutating func setHasDate(_ on: Bool, today: LocalDate) {
        if on {
            guard startDate == nil else { return }
            startDate = today
            endDate = today
        } else {
            startDate = nil
            endDate = nil
            repeatRule = nil
            habit = false
            reminder = .none
        }
    }

    /// 把自然语言解析结果填进没手动改过的分组。标题总是取解析后的正文。
    func applying(parsed: QuickAddDraft, touched: Set<IOSDraftField>) -> IOSTaskDraft {
        var next = self
        next.title = parsed.title
        if !touched.contains(.list), let id = parsed.listID { next.listID = id }
        if !touched.contains(.quadrant) {
            if let important = parsed.important { next.important = important }
            if let urgent = parsed.urgent { next.urgent = urgent }
        }
        var date = parsed.dateSet ? parsed.date : nil
        if date == nil, !parsed.dateSet, parsed.startTime != nil || parsed.repeatRule != nil { date = parsed.today }
        if !touched.contains(.date), let date {
            next.startDate = date
            next.endDate = date
        }
        if !touched.contains(.time), let start = parsed.startTime {
            next.allDay = false
            next.startTime = start
            next.endTime = parsed.endTime ?? QuickAddParser.defaultEnd(start)
        }
        if !touched.contains(.repeatRule), let rule = parsed.repeatRule {
            next.repeatRule = rule
            next.habit = parsed.habit
        }
        // 解析出了时刻且没手动选过提醒：按开始时刻提醒（默认「准时」）。
        if !touched.contains(.reminder), next.startDate != nil, next.reminder == .none || parsed.startTime != nil {
            next.reminder = .before(0)
        }
        return next
    }

    /// 新建参数；标题为空返回 nil。收藏没有对应字段，由写入器在创建后补一次 `updateTask(collected:)`。
    func createInput() -> CreateTaskInput? {
        guard !trimmedTitle.isEmpty, coordinateError == nil else { return nil }
        var input = CreateTaskInput(title: trimmedTitle)
        input.remark = remark
        input.listID = listID
        input.important = important
        input.urgent = urgent
        input.subtasks = goalSubtasks
        if goalMode == .count, goalCount > 1 { input.targetCount = goalCount }
        if let start = startDate {
            input.startDate = start
            input.endDate = max(endDate ?? start, start)
            if !allDay {
                input.startTime = startTime
                input.endTime = max(endTime, startTime)
            }
            if let rule = repeatRule {
                input.repeatRule = rule
                input.habit = habit
                input.endDate = QuickAddParser.seriesEnd(start, rule)
            }
        }
        if startDate != nil, let resolved = resolvedReminder {
            input.reminderDate = resolved.date
            input.reminderTime = resolved.time
        }
        if hasLocation {
            let name = locationName.trimmingCharacters(in: .whitespaces)
            input.location = LocationInput(name: name.isEmpty ? nil : name, latitude: latitude, longitude: longitude,
                                           remind: hasCoordinate ? locationRemind : nil)
        }
        return input
    }
}

/// 编辑保存要调用的核心分组。顺序即调用顺序：改期会平移提醒，所以提醒放最后。
enum IOSEditStep: Int, Hashable, Comparable, Sendable {
    case basics, list, schedule, clearSchedule, recurrence, goal, location, clearLocation, reminder
    static func < (lhs: IOSEditStep, rhs: IOSEditStep) -> Bool { lhs.rawValue < rhs.rawValue }
}

enum IOSEditPlan {
    /// 只列出有变化的分组。同时改了日程和重复规则时只保留 `.recurrence`（它自带起止日期和时刻）。
    static func steps(old: IOSTaskDraft, new: IOSTaskDraft) -> [IOSEditStep] {
        var steps: [IOSEditStep] = []
        if new.trimmedTitle != old.trimmedTitle || new.remark != old.remark || new.important != old.important
            || new.urgent != old.urgent || new.collected != old.collected {
            steps.append(.basics)
        }
        if new.listID != old.listID { steps.append(.list) }
        var scheduleChanged = false
        if new.startDate == nil {
            if old.startDate != nil {
                steps.append(.clearSchedule)
                scheduleChanged = true
            }
        } else {
            let timeChanged = new.allDay != old.allDay || (!new.allDay && (new.startTime != old.startTime || new.endTime != old.endTime))
            scheduleChanged = new.startDate != old.startDate || new.endDate != old.endDate || timeChanged
        }
        let ruleChanged = new.repeatRule != nil && (new.repeatRule != old.repeatRule || new.habit != old.habit)
        if ruleChanged {
            steps.append(.recurrence)
        } else if scheduleChanged, new.startDate != nil {
            steps.append(.schedule)
        }
        if new.goalSubtasks != old.goalSubtasks || new.goalCount != old.goalCount { steps.append(.goal) }
        if new.hasLocation {
            let changed = new.locationName.trimmingCharacters(in: .whitespaces) != old.locationName.trimmingCharacters(in: .whitespaces)
                || new.latitude != old.latitude || new.longitude != old.longitude || new.locationRemind != old.locationRemind
            if changed { steps.append(.location) }
        } else if old.hasLocation {
            steps.append(.clearLocation)
        }
        let reminderChanged = new.reminder != old.reminder
        let shifted = (scheduleChanged || ruleChanged) && new.reminder != .none
        if reminderChanged || shifted { steps.append(.reminder) }
        return steps.sorted()
    }
}

extension RuleDraft {
    /// 从 `RepeatRule` 还原界面草稿（`RuleDraft.init(task:)` 只能读已保存的任务）。
    init(rule: RepeatRule, start: LocalDate, habit: Bool) {
        self.init(start: start)
        self.habit = habit
        mode = rule.mode
        duration = max(rule.durationDays ?? 1, 1)
        guard mode == .custom else { return }
        interval = max(rule.interval ?? 1, 1)
        unit = rule.unit ?? .day
        filter = rule.dayFilter ?? .all
        let dates = rule.dates ?? []
        switch unit {
        case .day: break
        case .week: weekdays = Set(dates.compactMap { Int($0) })
        case .month: monthDays = Set(dates.compactMap { Int($0) })
        case .lunarMonth: lunarMonthDays = Set(dates.compactMap { Int($0) })
        case .year: yearDates = dates.sorted()
        case .lunarYear: lunarYearDates = dates.sorted()
        }
    }
}
