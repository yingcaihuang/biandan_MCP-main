import SwiftUI

/// 表单保存的出口。界面只依赖这个协议：Live 调用核心，Demo（仅 Debug）只改内存快照。
@MainActor
protocol IOSTaskWriting {
    /// 新建；成功返回 true。
    func create(_ draft: IOSTaskDraft) async -> Bool
    /// 保存对已有任务的修改；成功返回 true。
    func save(_ draft: IOSTaskDraft, from item: OccurrenceItem) async -> Bool
}

typealias IOSTaskWriterFactory = @MainActor (AppModel) -> any IOSTaskWriting

private struct IOSTaskWriterKey: EnvironmentKey {
    static var defaultValue: IOSTaskWriterFactory {
        #if DEBUG
        if IOSDemo.isEnabled { return { DemoTaskWriter(model: $0) } }
        #endif
        return { LiveTaskWriter(model: $0) }
    }
}

extension EnvironmentValues {
    var iosTaskWriter: IOSTaskWriterFactory {
        get { self[IOSTaskWriterKey.self] }
        set { self[IOSTaskWriterKey.self] = newValue }
    }
}

// MARK: - Live

/// 调用核心的写入 API（都已带乐观更新、离线队列和撤销登记）。
@MainActor
struct LiveTaskWriter: IOSTaskWriting {
    let model: AppModel

    func create(_ draft: IOSTaskDraft) async -> Bool {
        guard let input = draft.createInput() else { return false }
        guard await model.createTask(input) else { return false }
        // 创建参数里没有收藏：拿到新任务后补一次。
        if draft.collected, let id = model.selectedOccurrenceID, let item = model.snapshot.item(occurrenceID: id) {
            await model.updateTask(item.task.id1, collected: true)
        }
        return true
    }

    func save(_ draft: IOSTaskDraft, from item: OccurrenceItem) async -> Bool {
        let old = IOSTaskDraft(item: item)
        let steps = IOSEditPlan.steps(old: old, new: draft)
        guard !steps.isEmpty else { return true }
        model.operationError = nil
        // 与批量操作相同：期间只暂存各步撤销，最后合并成一步。
        model.undoCollector = []
        for step in steps {
            guard model.authState == .signedIn else { break }
            await run(step, draft: draft, old: old, item: item)
            if model.operationError != nil { break }
        }
        let collected = model.undoCollector ?? []
        model.undoCollector = nil
        if !collected.isEmpty {
            let plan = UndoPlan.combine(collected)
            model.registerUndoNow("修改任务", undo: plan.undo, redo: plan.redo)
        }
        return model.operationError == nil
    }

    private func run(_ step: IOSEditStep, draft: IOSTaskDraft, old: IOSTaskDraft, item: OccurrenceItem) async {
        let taskID = item.task.id1
        // 前面的步骤可能已经改了任务，后面的步骤读最新的实例。
        let current = model.snapshot.item(occurrenceID: item.id) ?? item
        switch step {
        case .basics:
            await model.updateTask(
                taskID,
                title: draft.trimmedTitle != old.trimmedTitle ? draft.trimmedTitle : nil,
                remark: draft.remark != old.remark ? draft.remark : nil,
                important: draft.important != old.important ? draft.important : nil,
                urgent: draft.urgent != old.urgent ? draft.urgent : nil,
                collected: draft.collected != old.collected ? draft.collected : nil)
        case .list:
            await model.moveTask(taskID, to: draft.listID)
        case .schedule:
            guard let start = draft.startDate else { return }
            let times = Self.times(draft)
            await model.reschedule(current, start: start, end: draft.endDate, startTime: times.start, endTime: times.end)
        case .clearSchedule:
            await model.clearSchedule(taskID)
        case .recurrence:
            guard let rule = draft.repeatRule, let start = draft.startDate else { return }
            let end = item.task.isRepeating ? (item.task.endDate ?? draft.endDate ?? start)
                                            : QuickAddParser.seriesEnd(start, rule)
            let times = Self.times(draft)
            await model.updateRecurrence(taskID, rule: rule, fromDate: model.today, start: start, end: max(end, start),
                                         startTime: times.start, endTime: times.end, habit: draft.habit)
        case .goal:
            // 与 InspectorEditing 的「保存目标」相同：清单非空走子任务，否则走次数。
            let titles = draft.goalSubtasks
            await model.editGoal(taskID, subtasks: titles.isEmpty ? nil : titles, targetCount: titles.isEmpty ? draft.goalCount : nil)
        case .location:
            let name = draft.locationName.trimmingCharacters(in: .whitespaces)
            // 原来有坐标、现在清空：和 macOS 一样写回 -1, -1。
            let clearing = old.hasCoordinate && !draft.hasCoordinate
            await model.setLocation(taskID, name: name, latitude: clearing ? -1 : draft.latitude,
                                    longitude: clearing ? -1 : draft.longitude,
                                    remind: draft.hasCoordinate ? draft.locationRemind : nil)
        case .clearLocation:
            await model.clearLocation(taskID)
        case .reminder:
            if let resolved = draft.resolvedReminder {
                await model.setTimeReminder(taskID, date: resolved.date, time: resolved.time, enabled: true)
            } else {
                await model.setTimeReminder(taskID, date: nil, time: nil, enabled: false)
            }
        }
    }

    /// 全天用 00:00–23:59，与核心的全天窗口一致。
    static func times(_ draft: IOSTaskDraft) -> (start: LocalTime, end: LocalTime) {
        draft.allDay ? (.startOfDay, LocalTime(hour: 23, minute: 59)!) : (draft.startTime, max(draft.endTime, draft.startTime))
    }
}

// MARK: - Demo（仅 Debug）

#if DEBUG
/// 演示模式没有真实账号，核心写入会联网失败并触发 expireSession，所以只改内存快照。
@MainActor
struct DemoTaskWriter: IOSTaskWriting {
    let model: AppModel

    func create(_ draft: IOSTaskDraft) async -> Bool {
        guard draft.createInput() != nil else { return false }
        let id = "demo-" + UUID().uuidString.prefix(8).lowercased()
        let occurrenceID = "o" + id
        let taskRecord = RawRecord(kind: .task, cloudID: id, version: 1, createdTime: nil, editedTime: nil,
                                   attributes: ["id1": .string(id), "taskTitle": .string("")])
        var task = TaskDef(record: taskRecord)
        Self.apply(draft, to: &task)
        let occurrenceRecord = RawRecord(kind: .showTask, cloudID: occurrenceID, version: 1, createdTime: nil, editedTime: nil,
                                         attributes: ["id1": .string(id), "id2": .string(occurrenceID)])
        var occurrence = Occurrence(record: occurrenceRecord)
        Self.apply(draft, to: &occurrence)
        model.snapshot.tasks[id] = task
        model.snapshot.occurrences.append(occurrence)
        model.snapshot.occurrencesByTask[id] = [occurrence]
        model.selectedOccurrenceID = occurrenceID
        return true
    }

    func save(_ draft: IOSTaskDraft, from item: OccurrenceItem) async -> Bool {
        let steps = IOSEditPlan.steps(old: IOSTaskDraft(item: item), new: draft)
        guard !steps.isEmpty else { return true }
        model.snapshot.editTask(item.task.id1) { Self.apply(draft, to: &$0) }
        if steps.contains(where: { $0 == .schedule || $0 == .clearSchedule || $0 == .recurrence }) {
            model.snapshot.editOccurrence(item.id) { Self.apply(draft, to: &$0) }
        }
        return true
    }

    private static func clock(_ time: LocalTime) -> String { BiandanService.clockText(time) }

    static func apply(_ draft: IOSTaskDraft, to task: inout TaskDef) {
        task.taskTitle = draft.trimmedTitle
        var content = task.content
        content.remark = draft.remark
        content.subtasks = draft.goalSubtasks
        task.taskContent = content.encoded()
        task.unitTimeNumber = draft.goalSubtasks.isEmpty ? draft.goalCount : TaskGoal(subtaskCount: draft.goalSubtasks.count).raw
        task.id3 = draft.listID
        task.isImportant = draft.important ? 1 : 0
        task.isUrgency = draft.urgent ? 1 : 0
        task.isCollectible = draft.collected ? 1 : 0
        if let start = draft.startDate {
            let times = LiveTaskWriter.times(draft)
            task.haveNoTime = 0
            task.startTime = start.iso
            task.endTime = max(draft.endDate ?? start, start).iso
            task.validStartTime = clock(times.start)
            task.validEndTime = clock(times.end)
        } else {
            task.haveNoTime = 1
        }
        if let rule = draft.repeatRule {
            task.isLoop = draft.habit ? 2 : 1
            task.loopSet = rule.mode.rawValue
        }
        if draft.startDate != nil, let resolved = draft.resolvedReminder {
            task.remindDate = resolved.date.iso
            task.remindTime = BiandanService.clockText(resolved.time)
            task.isRemind |= 1
        } else {
            task.isRemind &= ~1
        }
        if draft.hasLocation {
            task.location = draft.locationName.trimmingCharacters(in: .whitespaces)
            if let lat = draft.latitude, let lon = draft.longitude {
                task.latitude = lat
                task.longitude = lon
            } else {
                task.latitude = -1
                task.longitude = -1
            }
            task.isRemind = draft.locationRemind && draft.hasCoordinate ? (task.isRemind | 2) : (task.isRemind & ~2)
        } else {
            task.location = ""
            task.latitude = -1
            task.longitude = -1
            task.isRemind &= ~2
        }
    }

    static func apply(_ draft: IOSTaskDraft, to occurrence: inout Occurrence) {
        if let start = draft.startDate {
            let times = LiveTaskWriter.times(draft)
            occurrence.startTime = start.iso
            occurrence.endTime = max(draft.endDate ?? start, start).iso
            occurrence.validStartTime = clock(times.start)
            occurrence.validEndTime = clock(times.end)
        } else {
            occurrence.startTime = LocalDate.undatedStart.iso
            occurrence.endTime = LocalDate.maxSupported.iso
            occurrence.validStartTime = "00:00:00"
            occurrence.validEndTime = "23:59:00"
        }
    }
}
#endif
