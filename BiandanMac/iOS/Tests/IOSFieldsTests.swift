import XCTest
@testable import BiandanMac

#if DEBUG
@MainActor
final class IOSFieldsTests: XCTestCase {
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
        var draft = IOSTaskDraft(preset: preset)
        draft.title = "字段"
        return draft
    }

    // MARK: 草稿 → 新建参数
    func testCountGoalCreateInput() throws {
        var draft = newDraft()
        draft.targetCount = 3
        var input = try XCTUnwrap(draft.createInput())
        XCTAssertEqual(input.targetCount, 3)
        XCTAssertEqual(input.subtasks, [])
        draft.targetCount = 1
        input = try XCTUnwrap(draft.createInput())
        XCTAssertNil(input.targetCount, "1 次是默认值，不额外传")
        draft.targetCount = 500
        XCTAssertEqual(draft.goalCount, 99, "次数限制在 1–99")
    }

    func testChecklistGoalCreateInputIgnoresCount() throws {
        var draft = newDraft()
        draft.goalMode = .checklist
        draft.targetCount = 5
        draft.subtasks = ["a", " ", "b"]
        let input = try XCTUnwrap(draft.createInput())
        XCTAssertEqual(input.subtasks, ["a", "b"])
        XCTAssertNil(input.targetCount, "子任务和次数二选一")
        draft.goalMode = .count
        XCTAssertEqual(try XCTUnwrap(draft.createInput()).subtasks, [], "按次数时清单不写入")
    }

    func testAbsoluteReminderCreateInput() throws {
        var draft = newDraft()
        draft.reminder = .absolute(date(2026, 11, 25), time(8, 15))
        let input = try XCTUnwrap(draft.createInput())
        XCTAssertEqual(input.reminderDate, date(2026, 11, 25))
        XCTAssertEqual(input.reminderTime, time(8, 15))
    }

    func testManualCoordinatesCreateInput() throws {
        var draft = newDraft()
        draft.locationName = "公司"
        draft.latitudeText = "31.2304"
        draft.longitudeText = " 121.4737 "
        draft.locationRemind = true
        XCTAssertNil(draft.coordinateError)
        let input = try XCTUnwrap(draft.createInput())
        XCTAssertEqual(input.location?.latitude, 31.2304)
        XCTAssertEqual(input.location?.longitude, 121.4737)
        XCTAssertEqual(input.location?.remind, true)
    }

    func testInvalidCoordinatesAreRejected() {
        var draft = newDraft()
        for (lat, lon) in [("31.2", ""), ("", "121.4"), ("abc", "121"), ("91", "10"), ("10", "181"), ("-1", "-1")] {
            draft.latitudeText = lat
            draft.longitudeText = lon
            XCTAssertEqual(draft.coordinateError, "纬度和经度需要一起填写，并且是数字。", "\(lat),\(lon)")
            XCTAssertNil(draft.createInput())
            XCTAssertFalse(draft.hasCoordinate)
        }
        draft.latitudeText = ""
        draft.longitudeText = ""
        XCTAssertNil(draft.coordinateError)
        XCTAssertNotNil(draft.createInput())
    }

    func testPickerSetsCoordinateText() {
        var draft = IOSTaskDraft()
        draft.latitude = 31.230416
        draft.longitude = 121.473701
        XCTAssertEqual(draft.latitudeText, "31.230416")
        XCTAssertTrue(draft.hasCoordinate)
        draft.latitude = nil
        XCTAssertEqual(draft.latitudeText, "")
        XCTAssertFalse(draft.hasCoordinate)
    }

    // MARK: 提醒联动
    func testReminderToggleAndLinkage() {
        var draft = newDraft()
        draft.reminder = .none
        draft.remindEnabled = true
        XCTAssertEqual(draft.reminder, .before(0))
        XCTAssertEqual(draft.reminderDate, today)
        XCTAssertEqual(draft.reminderClock, time(9), "全天默认 9:00")
        // 偏移跟随开始时间。
        draft.reminder = .before(30)
        draft.allDay = false
        draft.startTime = time(15)
        XCTAssertEqual(draft.reminderClock, time(14, 30))
        draft.startDate = today.adding(days: 1)
        XCTAssertEqual(draft.reminderDate, today.adding(days: 1))
        // 手动改时刻后变成固定提醒，不再跟随。
        draft.setReminder(time: time(7, 45))
        XCTAssertEqual(draft.reminder, .absolute(today.adding(days: 1), time(7, 45)))
        draft.startDate = today.adding(days: 3)
        XCTAssertEqual(draft.reminderDate, today.adding(days: 1))
        draft.setReminder(date: today)
        XCTAssertEqual(draft.reminder, .absolute(today, time(7, 45)))
        draft.remindEnabled = false
        XCTAssertEqual(draft.reminder, .none)
    }

    func testNoDateMeansNoReminder() throws {
        var draft = IOSTaskDraft()
        draft.title = "无日期"
        draft.remindEnabled = true
        XCTAssertEqual(draft.reminder, .none, "没有日期时打不开提醒")
        var dated = newDraft()
        dated.reminder = .absolute(today, time(8))
        dated.setHasDate(false, today: today)
        XCTAssertNil(dated.startDate)
        XCTAssertEqual(dated.reminder, .none)
        XCTAssertNil(dated.repeatRule)
        dated.setHasDate(true, today: today.adding(days: 2))
        XCTAssertEqual(dated.startDate, today.adding(days: 2))
        XCTAssertEqual(dated.endDate, today.adding(days: 2))
        // 未打开日期却有绝对提醒也不会发给核心（核心要求提醒必须有开始日期）。
        var odd = IOSTaskDraft()
        odd.title = "x"
        odd.reminder = .absolute(today, time(8))
        XCTAssertNil(try XCTUnwrap(odd.createInput()).reminderDate)
    }

    // MARK: 保存计划
    func testEditPlanForNewFields() {
        let old = newDraft()
        var changed = old
        changed.targetCount = 4
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: changed), [.goal])
        changed = old
        changed.goalMode = .checklist
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: changed), [], "空清单等同 1 次，没有变化")
        changed = old
        changed.targetCount = 1
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: changed), [])
        changed = old
        changed.goalMode = .checklist
        changed.subtasks = ["x"]
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: changed), [.goal])
        changed = old
        changed.latitudeText = "30"
        changed.longitudeText = "120"
        changed.locationName = "地点"
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: changed), [.location])
        changed = old
        changed.reminder = .absolute(today, time(6))
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: changed), [.reminder])
        changed = old
        changed.remindEnabled = false
        XCTAssertEqual(IOSEditPlan.steps(old: old, new: changed), [.reminder])
        changed = old
        changed.habit = true
        changed.repeatRule = RepeatRule(mode: .daily, durationDays: 1)
        XCTAssertTrue(IOSEditPlan.steps(old: old, new: changed).contains(.recurrence))
    }

    // MARK: 读回与内存写入器
    func testDemoWriterAppliesNewFieldsAndReadsBack() async throws {
        let model = demoModel()
        let writer = DemoTaskWriter(model: model)
        var draft = newDraft()
        draft.title = "新字段演示"
        draft.targetCount = 3
        draft.reminder = .absolute(date(2026, 11, 26), time(8, 30))
        draft.locationName = "上海"
        draft.latitudeText = "31.23"
        draft.longitudeText = "121.47"
        draft.locationRemind = true
        let created = await writer.create(draft)
        XCTAssertTrue(created)
        let item = try XCTUnwrap(model.items(for: .all).first { $0.task.taskTitle == "新字段演示" })
        let read = IOSTaskDraft(item: item)
        XCTAssertEqual(read.goalMode, .count)
        XCTAssertEqual(read.targetCount, 3)
        XCTAssertEqual(read.reminder, .absolute(date(2026, 11, 26), time(8, 30)))
        XCTAssertEqual(read.latitude, 31.23)
        XCTAssertEqual(read.longitude, 121.47)
        XCTAssertTrue(read.locationRemind)

        // 编辑：改成清单、清掉坐标。
        var edited = read
        edited.goalMode = .checklist
        edited.subtasks = ["一", "二"]
        edited.latitudeText = ""
        edited.longitudeText = ""
        edited.locationRemind = false
        let saved = await writer.save(edited, from: item)
        XCTAssertTrue(saved)
        let updated = try XCTUnwrap(model.snapshot.item(occurrenceID: item.id))
        let again = IOSTaskDraft(item: updated)
        XCTAssertEqual(again.goalMode, .checklist)
        XCTAssertEqual(again.subtasks, ["一", "二"])
        XCTAssertFalse(again.hasCoordinate)
        XCTAssertEqual(again.locationName, "上海")
        XCTAssertEqual(IOSEditPlan.steps(old: again, new: again), [])
    }

    func testDraftReadsChecklistGoalFromTask() throws {
        let model = demoModel()
        let checklist = model.snapshot.tasks.values.first { $0.goal.isChecklist }
        if let checklist, let item = model.items(for: .all).first(where: { $0.task.id1 == checklist.id1 }) {
            let draft = IOSTaskDraft(item: item)
            XCTAssertEqual(draft.goalMode, .checklist)
            XCTAssertFalse(draft.cleanSubtasks.isEmpty)
        }
        let plain = try XCTUnwrap(model.snapshot.item(occurrenceID: "od9"))
        let draft = IOSTaskDraft(item: plain)
        XCTAssertEqual(draft.goalMode, .count)
        XCTAssertGreaterThanOrEqual(draft.targetCount, 1)
    }

    func testReminderSummaryText() {
        let absolute = IOSReminderOffset.absolute(date(2026, 11, 28), time(8, 5))
        XCTAssertEqual(absolute.summary(date: date(2026, 11, 28), time: time(8, 5), today: today),
                       IOSDateFormat.dateTime(date(2026, 11, 28), time(8, 5), today: today))
        XCTAssertTrue(IOSReminderOffset.before(15).summary(date: today, time: time(9, 45), today: today).hasPrefix("提前15分钟（"))
    }
}
#endif
