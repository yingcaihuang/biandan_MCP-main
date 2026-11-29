#if DEBUG
import Foundation
import UIKit

/// 仅 Debug：内存中的示例数据，用于截图和版式检查，不读钥匙串、不联网、不写本地库。
/// 环境变量：BIANDAN_IOS_DEMO=1 启用；BIANDAN_IOS_TAB=0–4 预选标签；BIANDAN_IOS_DRAWER=1 预先打开抽屉。
/// RawRecord 的整数字段是 Int64。
func jint(_ value: Int) -> JSONValue { .int(Int64(value)) }

enum IOSDemo {
    private static var env: [String: String] { ProcessInfo.processInfo.environment }

    static var isEnabled: Bool { env["BIANDAN_IOS_DEMO"] == "1" }
    static var initialTab: Int? { env["BIANDAN_IOS_TAB"].flatMap(Int.init).flatMap { (0...4).contains($0) ? $0 : nil } }
    /// BIANDAN_IOS_SHEET=compose|compose-full|detail|list-popover|quadrant-popover|settings|settings-ai|smart-add|smart-add-result：启动时直接打开对应界面。
    static var sheet: String? { env["BIANDAN_IOS_SHEET"] }
    /// BIANDAN_IOS_POMODORO=running|paused：启动时就有一个关联「整理季度汇报」的 25 分钟番茄钟（已走 7 分钟，不启动计时器）。
    /// BIANDAN_IOS_SHEET=pomodoro-panel 打开控制面板，pomodoro-toast 在关联卡片上显示启动提示，pomodoro-toast-bottom 强制底部横幅，pomodoro-blocked（需配合 running）对另一条事项点开始以显示拦截提示。
    static var pomodoro: String? { env["BIANDAN_IOS_POMODORO"] }
    /// BIANDAN_IOS_CAL=month|year|week 选日历范围；BIANDAN_IOS_CAL_PANEL=1 展开日面板。
    static var calendarScale: String? { env["BIANDAN_IOS_CAL"] }
    static var calendarPanelExpanded: Bool { env["BIANDAN_IOS_CAL_PANEL"] == "1" }
    /// BIANDAN_IOS_REMINDERS=1：到点通知置为开启且已授权（只设状态，不弹系统授权）。
    static var remindersOn: Bool { env["BIANDAN_IOS_REMINDERS"] == "1" }
    /// BIANDAN_IOS_SELECT=overdue|today|next7|all|important|undated|collected|completed|abandoned|conflicts：预选侧栏筛选。
    static var selectedItem: SidebarItem? {
        switch env["BIANDAN_IOS_SELECT"] {
        case "overdue": return .overdue
        case "today": return .today
        case "next7": return .next7
        case "all": return .all
        case "important": return .important
        case "undated": return .undated
        case "collected": return .collected
        case "completed": return .completed
        case "abandoned": return .abandoned
        case "conflicts": return .conflicts
        default: return nil
        }
    }
    /// BIANDAN_IOS_TIMELINE=today|next7|month 选时光轴范围；_EXPANDED=1|0 展开/折叠；_BUBBLE=1 打开第一个圆点的气泡；_OFF=1 关闭三个页面的时光轴。
    static var timelineRange: ProgressRange? {
        switch env["BIANDAN_IOS_TIMELINE"] {
        case "today": return .today
        case "next7": return .next7
        case "month": return .month
        default: return nil
        }
    }
    static var timelineExpanded: Bool? { env["BIANDAN_IOS_TIMELINE_EXPANDED"].map { $0 == "1" } }
    static var timelineBubble: Bool { env["BIANDAN_IOS_TIMELINE_BUBBLE"] == "1" }
    static var timelineOff: Bool { env["BIANDAN_IOS_TIMELINE_OFF"] == "1" }
    /// BIANDAN_IOS_SHEET=focus-picker 打开番茄钟页并弹出关联事项选择器；BIANDAN_IOS_LINK_SCOPE=today|next7|day|view|all 选范围（day 用 BIANDAN_IOS_CAL_DAY=YYYY-MM-DD，view 用 BIANDAN_IOS_SELECT），BIANDAN_IOS_LINK_SEARCH=文字 预填搜索。
    /// BIANDAN_IOS_SHEET=compose-dates|compose-more 打开新建面板（大尺寸）并展开时间 / 更多选项；detail-fields:time|remind|location|goal|repeat|repeat-rule 打开带完整字段的演示待办详情并展开对应分组。
    static var linkScope: String? { env["BIANDAN_IOS_LINK_SCOPE"] }
    static var linkSearch: String? { env["BIANDAN_IOS_LINK_SEARCH"] }
    static var calendarDay: LocalDate? { LocalDate(iso: env["BIANDAN_IOS_CAL_DAY"]) }
    /// BIANDAN_IOS_WIDTH=500|800|…：覆盖根视图用来选布局模式的窗口宽度（验证窄宽度布局）。
    static var width: CGFloat? { env["BIANDAN_IOS_WIDTH"].flatMap(Double.init).map { CGFloat($0) } }
    /// BIANDAN_IOS_SIDEBAR=1：收起模式下启动时打开侧栏。
    static var sidebarOpen: Bool { env["BIANDAN_IOS_SIDEBAR"] == "1" }
    /// BIANDAN_IOS_ORIENTATION=landscape|portrait：启动时请求转屏（simctl 不能旋转）。
    static var orientation: String? { env["BIANDAN_IOS_ORIENTATION"] }
    @MainActor static func applyOrientation() {
        guard isEnabled, let o = orientation,
              let scene = UIApplication.shared.connectedScenes.first as? UIWindowScene else { return }
        let mask: UIInterfaceOrientationMask = o == "landscape" ? .landscape : .portrait
        scene.requestGeometryUpdate(.iOS(interfaceOrientations: mask)) { _ in }
    }
    /// BIANDAN_IOS_FAB=left-0.4：模拟悬浮「+」已被拖到左侧中部；演示模式下没设置就重置为默认位置。
    static func applyFabPreset() {
        guard isEnabled else { return }
        let defaults = UserDefaults.standard
        if let raw = env["BIANDAN_IOS_FAB"], let placement = IOSFabPlacement.parseShorthand(raw) {
            defaults.set(placement.storageValue, forKey: IOSFabPlacement.storageKey)
        } else {
            defaults.removeObject(forKey: IOSFabPlacement.storageKey)
        }
    }
    static var drawerOpen: Bool { env["BIANDAN_IOS_DRAWER"] == "1" }

    private static func record(_ kind: RecordKind, _ id: String, _ attributes: JSONObject) -> RawRecord {
        RawRecord(kind: kind, cloudID: id, version: 1, createdTime: nil, editedTime: nil, attributes: attributes)
    }

    private static func list(_ id: Int, _ name: String, colorIndex: Int) -> RawRecord {
        record(.favorites, "l\(id)", [
            "id3": .string("\(id)"), "favoritesName": .string(name), "favoritesColor": jint(id * 100 + colorIndex),
        ])
    }

    private struct TaskSpec {
        var id: String
        var title: String
        var list: Int
        var start: LocalDate
        var end: LocalDate
        var from = "00:00:00"
        var to = "23:59:00"
        var remark = ""
        var important = false
        var urgent = false
        var collected = false
        var remind = false
        var loop = 0
        var loopSet = 0
        var goal = 1
        var done = false
        var progress = 0
        var undated = false
        var remindBits: Int?
        var remindDate: LocalDate?
        var remindTime = "09:00:00"
        var location = ""
        var coordinate: (lat: Double, lon: Double)?
        var subtasks: [String] = []
        var loopUnit = 0
        var loopDates = ""
    }

    /// 只有设了提醒日期 / 地点的演示待办才带这些字段，其余保持原样。
    private static func extraAttributes(_ spec: TaskSpec) -> JSONObject {
        var extra: JSONObject = [:]
        if let day = spec.remindDate { extra["remindDate"] = .string(day.iso); extra["remindTime"] = .string(spec.remindTime) }
        if !spec.location.isEmpty { extra["location"] = .string(spec.location) }
        if let coordinate = spec.coordinate { extra["latitude"] = .double(coordinate.lat); extra["longitude"] = .double(coordinate.lon) }
        return extra
    }
    private static func records(_ spec: TaskSpec) -> (task: RawRecord, occurrence: RawRecord) {
        let content = TaskContent(remark: spec.remark, subtasks: spec.subtasks).encoded()
        let base: JSONObject = [
            "id1": .string(spec.id), "taskTitle": .string(spec.title), "taskContent": .string(spec.remark.isEmpty && spec.subtasks.isEmpty ? "" : content),
            "id3": .string("\(spec.list)"), "isImportant": jint(spec.important ? 1 : 0), "isUrgency": jint(spec.urgent ? 1 : 0),
            "isCollectible": jint(spec.collected ? 1 : 0), "startTime": .string(spec.start.iso), "endTime": .string(spec.end.iso),
            "isLoop": jint(spec.loop), "loopSet": jint(spec.loopSet), "loopBaseNumber": jint(1), "loopUnit": jint(spec.loopUnit), "loopDate": .string(spec.loopDates),
            "haveNoTime": jint(spec.undated ? 1 : 0),
            "unitTimeNumber": jint(spec.subtasks.isEmpty ? spec.goal : ((1 << spec.subtasks.count) - 1) * 100),
            "validStartTime": .string(spec.from), "validEndTime": .string(spec.to),
            "isRemind": jint(spec.remindBits ?? (spec.remind ? 1 : 0)), "isFinish": jint(0),
        ]
        let task = record(.task, "t\(spec.id)", base.merging(extraAttributes(spec)) { $1 })
        let occurrence = record(.showTask, "o\(spec.id)", [
            "id1": .string(spec.id), "id2": .string("o" + spec.id),
            "startTime": .string(spec.start.iso), "endTime": .string(spec.end.iso),
            "validStartTime": .string(spec.from), "validEndTime": .string(spec.to),
            "completedCount": jint(spec.done ? max(spec.goal, 1) : spec.progress), "isFinish": jint(spec.done ? 1 : 0),
            "recentFinishedTime": .string(spec.done ? spec.start.iso + " 08:00:00" : ""),
        ])
        return (task, occurrence)
    }

    private static func focus(_ day: LocalDate, hour: Int, good: Int, bad: Int = 0, minutes: Double) -> RawRecord {
        let stamp = Int(day.date().timeIntervalSince1970) + hour * 3600
        return record(.tomato, "f\(stamp)", [
            "time": .string("\(stamp * 1000)"), "date": .string(day.iso), "goodCount": jint(good),
            "badCount": jint(bad), "minutes": .double(minutes), "log": .string(""),
        ])
    }

    /// 以 today 为基准生成：6 个待办单、13 个待办（含重复、重要、已完成、打卡、多次目标）和专注记录。
    /// extras 为 true 时多加两条字段齐全的待办（od70 / od71），只给 detail-fields 截图预设用，默认数据与计数不变。
    static func snapshot(today: LocalDate, extras: Bool = false) -> DataSnapshot {
        func d(_ offset: Int) -> LocalDate { today.adding(days: offset) }
        let lists = [
            list(1, "未分类", colorIndex: 0), list(2, "工作", colorIndex: 1), list(3, "生活", colorIndex: 2),
            list(4, "娱乐", colorIndex: 3), list(5, "运动", colorIndex: 4), list(6, "财务", colorIndex: 5),
        ]
        let specs: [TaskSpec] = [
            TaskSpec(id: "d1", title: "整理季度汇报", list: 2, start: d(0), end: d(3), remark: "把数据补齐，周五前发出", important: true, urgent: true, remind: true),
            TaskSpec(id: "d2", title: "预约牙医", list: 3, start: d(2), end: d(2), from: "15:00:00", to: "15:30:00", important: true, collected: true, remind: true),
            TaskSpec(id: "d3", title: "每日英语打卡", list: 3, start: d(0), end: d(0), loop: 2, loopSet: 1),
            TaskSpec(id: "d4", title: "跑步 5 公里", list: 5, start: d(0), end: d(0), loop: 2, loopSet: 1, goal: 5, progress: 2),
            TaskSpec(id: "d5", title: "看新上映的电影", list: 4, start: d(5), end: d(5), from: "19:30:00", to: "22:00:00"),
            TaskSpec(id: "d6", title: "缴纳房租", list: 6, start: d(4), end: d(4), important: true, urgent: true, remind: true),
            TaskSpec(id: "d7", title: "周会准备", list: 2, start: d(1), end: d(1), urgent: true, loop: 1, loopSet: 1),
            TaskSpec(id: "d8", title: "读完《人月神话》", list: 3, start: d(-2), end: d(6), remark: "每天三十页", important: true),
            TaskSpec(id: "d9", title: "整理照片", list: 4, start: d(0), end: d(0), undated: true),
            TaskSpec(id: "d10", title: "回复客户邮件", list: 2, start: d(-1), end: d(-1), urgent: true),
            TaskSpec(id: "d11", title: "买咖啡豆", list: 3, start: d(-1), end: d(-1), done: true),
            TaskSpec(id: "d12", title: "游泳", list: 5, start: d(3), end: d(3), from: "07:00:00", to: "08:00:00", collected: true),
            TaskSpec(id: "d14", title: "给妈妈打电话", list: 3, start: d(1), end: d(1), from: "20:00:00", to: "20:30:00"),
            TaskSpec(id: "d15", title: "更新项目周报", list: 2, start: d(2), end: d(2)),
            TaskSpec(id: "d16", title: "整理本月账单", list: 6, start: d(3), end: d(3)),
            TaskSpec(id: "d20", title: "晨会", list: 2, start: d(-12), end: d(-12)),
            TaskSpec(id: "d21", title: "写周报", list: 2, start: d(-9), end: d(-9), from: "10:00:00", to: "10:30:00"),
            TaskSpec(id: "d22", title: "健身房", list: 5, start: d(-7), end: d(-7), from: "11:00:00", to: "11:30:00"),
            TaskSpec(id: "d23", title: "超市采购", list: 3, start: d(-6), end: d(-5)),
            TaskSpec(id: "d24", title: "交水电费", list: 6, start: d(-5), end: d(-5), from: "13:00:00", to: "13:30:00"),
            TaskSpec(id: "d25", title: "看展", list: 4, start: d(-4), end: d(-4), from: "14:00:00", to: "14:30:00"),
            TaskSpec(id: "d26", title: "code review", list: 2, start: d(-3), end: d(-3)),
            TaskSpec(id: "d27", title: "约朋友吃饭", list: 3, start: d(-3), end: d(-3), from: "16:00:00", to: "16:30:00"),
            TaskSpec(id: "d28", title: "还信用卡", list: 6, start: d(-2), end: d(-2), from: "09:00:00", to: "09:30:00"),
            TaskSpec(id: "d29", title: "瑜伽课", list: 5, start: d(1), end: d(1)),
            TaskSpec(id: "d30", title: "整理文档", list: 2, start: d(2), end: d(2), from: "11:00:00", to: "11:30:00"),
            TaskSpec(id: "d31", title: "追剧", list: 4, start: d(4), end: d(4), from: "12:00:00", to: "12:30:00"),
            TaskSpec(id: "d32", title: "取快递", list: 3, start: d(5), end: d(5)),
            TaskSpec(id: "d33", title: "需求评审", list: 2, start: d(5), end: d(5), from: "14:00:00", to: "14:30:00"),
            TaskSpec(id: "d34", title: "给花浇水", list: 3, start: d(7), end: d(7), from: "15:00:00", to: "15:30:00"),
            TaskSpec(id: "d35", title: "晨会", list: 2, start: d(7), end: d(7)),
            TaskSpec(id: "d36", title: "写周报", list: 2, start: d(8), end: d(8), from: "09:00:00", to: "09:30:00"),
            TaskSpec(id: "d37", title: "健身房", list: 5, start: d(8), end: d(8), from: "10:00:00", to: "10:30:00"),
            TaskSpec(id: "d38", title: "超市采购", list: 3, start: d(10), end: d(10)),
            TaskSpec(id: "d39", title: "交水电费", list: 6, start: d(11), end: d(11), from: "12:00:00", to: "12:30:00"),
            TaskSpec(id: "d40", title: "看展20", list: 4, start: d(12), end: d(12), from: "13:00:00", to: "13:30:00"),
            TaskSpec(id: "d41", title: "code review21", list: 2, start: d(12), end: d(12)),
            TaskSpec(id: "d42", title: "约朋友吃饭22", list: 3, start: d(13), end: d(13), from: "15:00:00", to: "15:30:00"),
            TaskSpec(id: "d43", title: "还信用卡23", list: 6, start: d(14), end: d(14), from: "16:00:00", to: "16:30:00"),
            TaskSpec(id: "d44", title: "瑜伽课24", list: 5, start: d(15), end: d(15)),
            TaskSpec(id: "d45", title: "整理文档25", list: 2, start: d(16), end: d(16), from: "10:00:00", to: "10:30:00"),
            TaskSpec(id: "d46", title: "追剧26", list: 4, start: d(17), end: d(17), from: "11:00:00", to: "11:30:00"),
            TaskSpec(id: "d47", title: "取快递27", list: 3, start: d(18), end: d(18)),
            TaskSpec(id: "d48", title: "需求评审28", list: 2, start: d(19), end: d(19), from: "13:00:00", to: "13:30:00"),
            TaskSpec(id: "d49", title: "给花浇水29", list: 3, start: d(20), end: d(20), from: "14:00:00", to: "14:30:00"),
            TaskSpec(id: "d50", title: "晨会", list: 2, start: d(-27), end: d(-27)),
            TaskSpec(id: "d51", title: "健身房", list: 5, start: d(-26), end: d(-26), from: "10:00:00", to: "10:30:00"),
            TaskSpec(id: "d52", title: "交房租", list: 6, start: d(-26), end: d(-26)),
            TaskSpec(id: "d53", title: "看电影", list: 4, start: d(-24), end: d(-24), from: "12:00:00", to: "12:30:00"),
            TaskSpec(id: "d54", title: "买菜", list: 3, start: d(-22), end: d(-22)),
            TaskSpec(id: "d55", title: "需求评审", list: 2, start: d(-22), end: d(-22), from: "14:00:00", to: "14:30:00"),
            TaskSpec(id: "d56", title: "还花呗", list: 6, start: d(-22), end: d(-22)),
            TaskSpec(id: "d57", title: "跑步", list: 5, start: d(-21), end: d(-21), from: "16:00:00", to: "16:30:00"),
            TaskSpec(id: "d58", title: "晨会", list: 2, start: d(-19), end: d(-19)),
            TaskSpec(id: "d59", title: "健身房", list: 5, start: d(-18), end: d(-18), from: "10:00:00", to: "10:30:00"),
            TaskSpec(id: "d60", title: "交房租", list: 6, start: d(-18), end: d(-18)),
            TaskSpec(id: "d61", title: "看电影", list: 4, start: d(-16), end: d(-16), from: "12:00:00", to: "12:30:00"),
            TaskSpec(id: "d62", title: "买菜", list: 3, start: d(-15), end: d(-15)),
            TaskSpec(id: "d63", title: "需求评审", list: 2, start: d(-14), end: d(-14), from: "14:00:00", to: "14:30:00"),
            TaskSpec(id: "d64", title: "还花呗", list: 6, start: d(-14), end: d(-14)),
            TaskSpec(id: "d65", title: "跑步", list: 5, start: d(-13), end: d(-13), from: "16:00:00", to: "16:30:00"),
            TaskSpec(id: "d17", title: "和牙医确认时间", list: 3, start: d(2), end: d(2), from: "15:15:00", to: "15:45:00"),
            TaskSpec(id: "d18", title: "退订旧会员", list: 6, start: d(-3), end: d(-3), progress: -1),
            TaskSpec(id: "d13", title: "季度报税", list: 6, start: d(9), end: d(9), important: true),
        ]
        var all = specs
        if extras {
            all.append(TaskSpec(id: "d70", title: "项目评审与复盘", list: 2, start: d(3), end: d(5), from: "14:00:00", to: "15:30:00",
                                remark: "带上上季度的数据", important: true, collected: true, remindBits: 3, remindDate: d(2), remindTime: "18:30:00",
                                location: "上海市徐汇区漕河泾开发区", coordinate: (31.1757, 121.3968),
                                subtasks: ["整理数据", "准备演示稿", "确认参会人"]))
            all.append(TaskSpec(id: "d71", title: "每周例会", list: 2, start: d(1), end: d(1), from: "10:00:00", to: "11:00:00",
                                loop: 1, loopSet: 1, loopUnit: 1, loopDates: "1,3"))
        }
        let pairs = all.map(records)
        let focusRecords = [
            focus(today, hour: 9, good: 2, minutes: 50), focus(today, hour: 14, good: 1, bad: 1, minutes: 25),
            focus(d(-1), hour: 10, good: 3, minutes: 75),
        ]
        return DataSnapshot(lists: lists, tasks: pairs.map(\.task), occurrences: pairs.map(\.occurrence),
                            focus: focusRecords, lastPulledAt: Date())
    }
}

extension IOSDemo {
    /// 新建面板截图预设：compose-dates 给一个不是今天、结束日跨年的日期区；compose-more 给提醒与坐标。
    static func decorateCompose(_ draft: inout IOSTaskDraft) {
        let today = LocalDate.today()
        switch IOSLaunchSheet.current {
        case "compose-dates":
            draft.startDate = today.adding(days: 3)
            draft.endDate = LocalDate(year: today.year + 1, month: 1, day: 3)!
            draft.allDay = false
            draft.startTime = LocalTime(hour: 14, minute: 0)!
            draft.endTime = LocalTime(hour: 15, minute: 30)!
        case "compose-more":
            draft.startDate = today.adding(days: 2)
            draft.endDate = today.adding(days: 2)
            draft.allDay = false
            draft.startTime = LocalTime(hour: 9, minute: 30)!
            draft.endTime = LocalTime(hour: 10, minute: 30)!
            draft.setReminder(date: today.adding(days: 1), time: LocalTime(hour: 18, minute: 0)!)
            draft.locationName = "上海市徐汇区漕河泾开发区"
            draft.latitudeText = "31.1757"
            draft.longitudeText = "121.3968"
        default: break
        }
    }
}
extension AppModel {
    /// 把示例数据装进模型并置为已登录，不碰任何真实账号。
    func installDemoData() {
        snapshot = IOSDemo.snapshot(today: today, extras: IOSLaunchSheet.current?.hasPrefix("detail-fields") == true)
        profile = .placeholder
        authState = .signedIn
        let prefs = IOSTimelinePrefs()
        for page in IOSTimelinePrefs.Page.allCases { prefs.setShown(page, !IOSDemo.timelineOff) }
        if let expanded = IOSDemo.timelineExpanded { prefs.setExpanded(expanded) }
        if let range = IOSDemo.timelineRange { summaryRange = range }
        if let mode = IOSDemo.pomodoro, mode == "running" || mode == "paused" {
            var session = PomodoroSession(startedAt: Date().addingTimeInterval(-7 * 60), plannedMinutes: 25, title: "整理季度汇报",
                                          link: FocusLink(occurrenceID: "od1", listID: 2, title: "整理季度汇报"))
            if mode == "paused" { session.pause(at: Date()) }
            pomodoro = session
        }
        importSources = IOSDemo.importSources()
        if IOSDemo.remindersOn {
            remindersEnabled = true
            reminderStatus = .authorized
        }
    }
}

extension IOSDemo {
    /// 导入日程示例来源：URL 每 30 分钟、CalDAV 每小时（带一条失败）、一次性已完成。只在内存里，不写库、不进钥匙串。
    static func importSources(now: Date = Date()) -> [ImportSource] {
        [
            ImportSource(id: "demo-url", kind: .url, name: "团队日历", listID: "2", address: "https://calendar.example.com/team.ics",
                         createdAt: now.addingTimeInterval(-86400 * 9), lastSyncAt: now.addingTimeInterval(-12 * 60), lastCount: 42,
                         enabled: true, period: .every(30)),
            ImportSource(id: "demo-caldav", kind: .caldav, name: "飞书·我的日历", listID: "3", address: "https://caldav.example.com/me/",
                         createdAt: now.addingTimeInterval(-86400 * 5), lastSyncAt: now.addingTimeInterval(-3 * 3600), lastCount: 18,
                         enabled: true, failures: 1, lastError: "网络错误：连接超时", period: .every(60)),
            ImportSource(id: "demo-once", kind: .url, name: "2026 公共假期", listID: "4", address: "https://holidays.example.com/cn.ics",
                         createdAt: now.addingTimeInterval(-86400 * 20), lastSyncAt: now.addingTimeInterval(-86400 * 20), lastCount: 21,
                         enabled: true, period: .once, completedAt: now.addingTimeInterval(-86400 * 20)),
        ]
    }
    static func importLogs(sourceID: String?, now: Date = Date()) -> [ImportSyncLog] {
        let all = [
            ImportSyncLog(id: 3, sourceID: "demo-caldav", sourceName: "飞书·我的日历", trigger: .automatic, startedAt: now.addingTimeInterval(-3 * 3600),
                          durationMs: 8200, ok: false, fetched: 0, added: 0, updated: 0, removed: 0, failed: 0, message: "网络错误：连接超时"),
            ImportSyncLog(id: 2, sourceID: "demo-url", sourceName: "团队日历", trigger: .automatic, startedAt: now.addingTimeInterval(-12 * 60),
                          durationMs: 640, ok: true, fetched: 42, added: 1, updated: 2, removed: 0, failed: 0, message: ""),
            ImportSyncLog(id: 1, sourceID: "demo-once", sourceName: "2026 公共假期", trigger: .added, startedAt: now.addingTimeInterval(-86400 * 20),
                          durationMs: 1900, ok: true, fetched: 21, added: 21, updated: 0, removed: 0, failed: 0, message: ""),
        ]
        return sourceID.map { id in all.filter { $0.sourceID == id } } ?? all
    }
}

extension IOSDemo {
    /// 统计页示例：AI 识别、AI 决策、导入同步记录。只在内存里，不写 ai-usage.json、decision-usage.json 和同步日志。
    static func statsInput(today: LocalDate, now: Date = Date()) -> IOSStatsInput {
        func at(_ daysAgo: Int, hour: Int) -> Date {
            let day = today.adding(days: -daysAgo).date()
            return Calendar.current.date(byAdding: .hour, value: hour, to: day) ?? day
        }
        var ai: [AIUsageRecord] = []
        for i in 0..<18 {
            var record = AIUsageRecord(date: at(i * 5 / 3, hour: 9 + i % 9), model: i % 4 == 0 ? "deepseek-v4-pro" : "deepseek-v4-flash",
                                       host: "api.deepseek.com", trigger: i % 3 == 0 ? .quickAdd : .fallback)
            record.apply(AITokenUsage(prompt: 1800 + i * 40, completion: 60 + i, cacheHit: 1500, cacheMiss: 300 + i * 40))
            record.inputCharacters = 40 + i * 3
            record.finish(started: record.date.addingTimeInterval(-Double(900 + i * 130) / 1000), events: i % 5 == 4 ? 0 : 1,
                          error: i % 9 == 8 ? "网络错误：连接超时" : nil)
            record.durationMs = 900 + i * 130
            ai.append(record)
        }
        var decisions: [DecisionRecord] = []
        for i in 0..<24 {
            var record = DecisionRecord(date: at(i * 4 / 3, hour: 8 + i % 10), trigger: .quickAdd, sensitivity: .balanced, aiModel: "deepseek-v4-flash")
            record.outcome = i % 5 == 0 ? .block : (i % 11 == 10 ? .failed : .pass)
            record.durationMs = 180 + (i % 6) * 40
            if record.outcome == .block { record.savedUSD = 0.0004; record.savedMs = 1100 }
            decisions.append(record)
        }
        let logs = importLogs(sourceID: nil, now: now) + (0..<10).map { i in
            ImportSyncLog(id: Int64(10 + i), sourceID: i % 2 == 0 ? "demo-url" : "demo-caldav", sourceName: i % 2 == 0 ? "团队日历" : "飞书·我的日历",
                          trigger: .automatic, startedAt: at(i * 2, hour: 10), durationMs: 700 + i * 90, ok: i % 5 != 4,
                          fetched: 30 + i, added: i % 3, updated: i % 2, removed: 0, failed: 0, message: i % 5 == 4 ? "网络错误：连接超时" : "")
        }
        return IOSStatsInput(aiRecords: ai, decisionRecords: decisions, importLogs: logs)
    }
}
#endif
