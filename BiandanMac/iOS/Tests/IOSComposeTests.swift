import SwiftUI
import XCTest
@testable import BiandanMac
#if DEBUG
@MainActor
final class IOSComposeTests: XCTestCase {
    private func date(_ y: Int, _ m: Int, _ d: Int) -> LocalDate { LocalDate(year: y, month: m, day: d)! }
    private func time(_ h: Int, _ m: Int = 0) -> LocalTime { LocalTime(hour: h, minute: m)! }
    private let today = LocalDate(year: 2026, month: 11, day: 27)!

    private func demoModel() -> AppModel {
        let model = AppModel()
        model.today = today
        model.snapshot = IOSDemo.snapshot(today: today)
        return model
    }

    private func newDraft() -> IOSTaskDraft {
        var preset = NewTaskPreset()
        preset.date = today
        return IOSTaskDraft(preset: preset)
    }

    // MARK: 草稿 → 新建参数

    func testPresetDraft() {
        var preset = NewTaskPreset()
        preset.listID = "3"
        preset.important = true
        preset.date = today
        let draft = IOSTaskDraft(preset: preset)
        XCTAssertEqual(draft.listID, "3")
        XCTAssertTrue(draft.important)
        XCTAssertEqual(draft.startDate, today)
        XCTAssertEqual(draft.reminder, .before(0))
        XCTAssertEqual(IOSTaskDraft(preset: NewTaskPreset()).reminder, .none)
    }

    func testCreateInputMapping() throws {
        var draft = newDraft()
        XCTAssertNil(draft.createInput(), "标题为空不能创建")
        draft.title = "  写周报  "
        draft.remark = "备注"
        draft.listID = "2"
        draft.quadrant = .importantUrgent
        draft.goalMode = .checklist
        draft.subtasks = ["a", " ", "b"]
        draft.allDay = false
        draft.startTime = time(15, 30)
        draft.endTime = time(16, 0)
        draft.reminder = .before(120)
        draft.locationName = "公司"
        draft.latitude = 31.2
        draft.longitude = 121.4
        draft.locationRemind = true
        let input = try XCTUnwrap(draft.createInput())
        XCTAssertEqual(input.title, "写周报")
        XCTAssertEqual(input.remark, "备注")
        XCTAssertEqual(input.listID, "2")
        XCTAssertTrue(input.important)
        XCTAssertTrue(input.urgent)
        XCTAssertEqual(input.subtasks, ["a", "b"])
        XCTAssertEqual(input.startDate, today)
        XCTAssertEqual(input.endDate, today)
        XCTAssertEqual(input.startTime, time(15, 30))
        XCTAssertEqual(input.endTime, time(16, 0))
        XCTAssertEqual(input.reminderDate, today)
        XCTAssertEqual(input.reminderTime, time(13, 30))
        XCTAssertEqual(input.location?.name, "公司")
        XCTAssertEqual(input.location?.remind, true)
    }

    func testCreateInputUndatedAndRepeat() throws {
        var draft = IOSTaskDraft()
        draft.title = "无日期"
        draft.reminder = .before(0)
        var input = try XCTUnwrap(draft.createInput())
        XCTAssertNil(input.startDate)
        XCTAssertNil(input.reminderDate, "无日期时偏移提醒没有基准")

        draft = newDraft()
        draft.title = "每日"
        draft.repeatRule = RepeatRule(mode: .daily, durationDays: 1)
        input = try XCTUnwrap(draft.createInput())
        XCTAssertEqual(input.repeatRule?.mode, .daily)
        XCTAssertEqual(input.endDate, QuickAddParser.seriesEnd(today, RepeatRule(mode: .daily, durationDays: 1)))
    }

    func testAllDayDefaultReminderIsNine() throws {
        var draft = newDraft()
        draft.title = "全天"
        let input = try XCTUnwrap(draft.createInput())
        XCTAssertNil(input.startTime)
        XCTAssertEqual(input.reminderDate, today)
        XCTAssertEqual(input.reminderTime, ReminderPolicy.allDayTime)
        var reference = CreateTaskInput(title: "全天")
        reference.startDate = today
        ReminderPolicy.fillDefault(&reference)
        XCTAssertEqual(input.reminderTime, reference.reminderTime)
    }

    // MARK: 自然语言

    func testParseRespectsTouched() {
        let parsed = QuickAddParser.parse("明天下午3点开会 #重要", today: today)
        var draft = newDraft()
        draft.listID = "5"
        draft.startDate = date(2026, 12, 1)
        draft.endDate = date(2026, 12, 1)
        let kept = draft.applying(parsed: parsed, touched: [.list, .date])
        XCTAssertEqual(kept.title, parsed.title)
        XCTAssertEqual(kept.listID, "5")
        XCTAssertEqual(kept.startDate, date(2026, 12, 1))
        XCTAssertFalse(kept.allDay)
        XCTAssertEqual(kept.startTime, time(15))
        XCTAssertTrue(kept.important)

        let free = draft.applying(parsed: parsed, touched: [])
        XCTAssertEqual(free.startDate, today.adding(days: 1))
        XCTAssertEqual(free.endDate, today.adding(days: 1))

        let blockedTime = draft.applying(parsed: parsed, touched: [.time, .quadrant])
        XCTAssertTrue(blockedTime.allDay)
        XCTAssertFalse(blockedTime.important)
    }

    // MARK: 提醒偏移

    func testReminderResolveAndInferRoundTrip() {
        for offset in IOSReminderOffset.presets where offset != .none {
            for startTime in [time(15, 30), time(0, 20), nil] as [LocalTime?] {
                guard let resolved = IOSReminderOffset.resolve(offset, startDate: today, startTime: startTime) else {
                    return XCTFail("\(offset) 应能换算")
                }
                let record = RawRecord(kind: .task, cloudID: "t", version: 1, createdTime: nil, editedTime: nil, attributes: [
                    "id1": .string("t"), "isRemind": jint(1), "remindDate": .string(resolved.date.iso),
                    "remindTime": .string(BiandanService.clockText(resolved.time)),
                ])
                let inferred = IOSReminderOffset.infer(task: TaskDef(record: record), startDate: today, startTime: startTime)
                XCTAssertEqual(inferred, offset)
            }
        }
    }

    func testReminderAllDayAndAbsolute() {
        let nine = IOSReminderOffset.resolve(.before(0), startDate: today, startTime: nil)
        XCTAssertEqual(nine?.date, today)
        XCTAssertEqual(nine?.time, time(9))
        let early = IOSReminderOffset.resolve(.before(1440), startDate: today, startTime: time(0, 10))
        XCTAssertEqual(early?.date, today.adding(days: -1))
        XCTAssertEqual(early?.time, time(0, 10))
        XCTAssertNil(IOSReminderOffset.resolve(.none, startDate: today, startTime: nil))
        XCTAssertNil(IOSReminderOffset.resolve(.before(5), startDate: nil, startTime: nil))
        let fixed = IOSReminderOffset.absolute(date(2026, 12, 3), time(8, 5))
        XCTAssertEqual(IOSReminderOffset.resolve(fixed, startDate: today, startTime: nil)?.date, date(2026, 12, 3))
        let odd = RawRecord(kind: .task, cloudID: "t", version: 1, createdTime: nil, editedTime: nil, attributes: [
            "id1": .string("t"), "isRemind": jint(1), "remindDate": .string("2026-11-27"), "remindTime": .string("08:07:00"),
        ])
        XCTAssertEqual(IOSReminderOffset.infer(task: TaskDef(record: odd), startDate: today, startTime: time(15)),
                       .absolute(today, time(8, 7)))
        let off = RawRecord(kind: .task, cloudID: "t", version: 1, createdTime: nil, editedTime: nil, attributes: ["id1": .string("t")])
        XCTAssertEqual(IOSReminderOffset.infer(task: TaskDef(record: off), startDate: today, startTime: nil), .none)
    }

    // MARK: 保存计划

    func testEditPlanListsOnlyChangedGroups() {
        let old = newDraft()
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: old), [])

        var changed = old
        changed.title = "新标题"
        changed.collected = true
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: changed), [.basics])

        changed = old
        changed.listID = "4"
        changed.goalMode = .checklist
        changed.subtasks = ["x"]
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: changed), [.list, .goal])

        changed = old
        changed.reminder = .before(60)
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: changed), [.reminder])

        changed = old
        changed.startDate = today.adding(days: 2)
        changed.endDate = today.adding(days: 2)
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: changed), [.schedule, .reminder], "改期后重新换算提醒，且放在最后")

        changed = old
        changed.startDate = nil
        changed.endDate = nil
        changed.reminder = .none
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: changed), [.clearSchedule, .reminder])

        changed = old
        changed.repeatRule = RepeatRule(mode: .daily, durationDays: 1)
        changed.endDate = today.adding(days: 5)
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: changed), [.recurrence, .reminder], "日程和重复同时变只保留 recurrence")

        changed = old
        changed.locationName = "家"
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: changed), [.location])
        XCTAssertEqual(IOSEditPlan.steps(old: changed, new: old), [.clearLocation])
    }

    // MARK: 内存写入器

    func testDemoCreateAppearsInAllItems() async throws {
        let model = demoModel()
        let writer = DemoTaskWriter(model: model)
        var draft = newDraft()
        let before = model.items(for: .all).count
        let rejected = await writer.create(draft)
        XCTAssertFalse(rejected, "空标题不创建")
        draft.title = "新建的演示待办"
        draft.collected = true
        draft.quadrant = .importantNotUrgent
        draft.listID = "2"
        draft.reminder = .before(30)
        draft.allDay = false
        draft.startTime = time(10)
        draft.endTime = time(11)
        let created = await writer.create(draft)
        XCTAssertTrue(created)
        let items = model.items(for: .all)
        XCTAssertEqual(items.count, before + 1)
        let item = try XCTUnwrap(items.first { $0.task.taskTitle == "新建的演示待办" })
        XCTAssertEqual(item.task.id3, "2")
        XCTAssertTrue(item.task.collected)
        XCTAssertTrue(item.task.important)
        XCTAssertFalse(item.task.urgent)
        XCTAssertEqual(item.occurrence.startClock, time(10))
        XCTAssertEqual(model.selectedOccurrenceID, item.id)
        let round = IOSTaskDraft(item: item)
        XCTAssertEqual(round.reminder, .before(30))
        XCTAssertFalse(round.allDay)
    }

    func testDemoSaveUpdatesFields() async throws {
        let model = demoModel()
        let writer = DemoTaskWriter(model: model)
        let item = try XCTUnwrap(model.snapshot.item(occurrenceID: "od2"))
        var draft = IOSTaskDraft(item: item)
        XCTAssertEqual(draft.title, "预约牙医")
        XCTAssertTrue(draft.collected)
        draft.title = "预约牙医（改）"
        draft.listID = "2"
        draft.quadrant = .neither
        draft.collected = false
        draft.reminder = .before(15)
        let saved = await writer.save(draft, from: item)
        XCTAssertTrue(saved)
        let updated = try XCTUnwrap(model.snapshot.item(occurrenceID: "od2"))
        XCTAssertEqual(updated.task.taskTitle, "预约牙医（改）")
        XCTAssertEqual(updated.task.id3, "2")
        XCTAssertEqual(updated.task.quadrant, .neither)
        XCTAssertFalse(updated.task.collected)
        XCTAssertEqual(IOSTaskDraft(item: updated).reminder, .before(15))
        XCTAssertEqual(updated.task.startClock, time(15), "没改日程，开始时刻不变")
    }

    func testDraftFromItemReadsDemoTask() throws {
        let model = demoModel()
        let item = try XCTUnwrap(model.snapshot.item(occurrenceID: "od1"))
        let draft = IOSTaskDraft(item: item)
        XCTAssertEqual(draft.title, "整理季度汇报")
        XCTAssertEqual(draft.remark, "把数据补齐，周五前发出")
        XCTAssertTrue(draft.allDay)
        XCTAssertTrue(draft.important && draft.urgent)
        XCTAssertEqual(draft.startDate, today)
        XCTAssertEqual(draft.endDate, today.adding(days: 3))
        let undated = try XCTUnwrap(model.snapshot.item(occurrenceID: "od9"))
        XCTAssertNil(IOSTaskDraft(item: undated).startDate)
        let repeating = try XCTUnwrap(model.snapshot.item(occurrenceID: "od7"))
        XCTAssertNotNil(IOSTaskDraft(item: repeating).repeatRule)
    }

    func testDemoWriterIsDefaultOnlyInDemoMode() {
        // 测试进程没有 BIANDAN_IOS_DEMO=1，默认应是 Live 写入器。
        let factory = EnvironmentValues().iosTaskWriter
        let writer = factory(AppModel())
        XCTAssertEqual(IOSDemo.isEnabled, writer is DemoTaskWriter)
    }
    func testDateMenuTitlesAndNextMonday() {
        XCTAssertEqual(today.weekday, 5, "2026-11-27 是周五")
        XCTAssertEqual(IOSDateMenu.nextMonday(after: today), date(2026, 11, 30))
        XCTAssertEqual(IOSDateMenu.nextMonday(after: date(2026, 11, 30)), date(2026, 12, 7), "周一选下周一应是 7 天后")
        XCTAssertEqual(IOSDateMenu.title(today, today: today), "今天")
        XCTAssertEqual(IOSDateMenu.title(today.adding(days: 1), today: today), "明天")
        XCTAssertEqual(IOSDateMenu.title(nil, today: today), "无日期")
    }
}
#endif
