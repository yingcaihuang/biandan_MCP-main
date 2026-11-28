# RawRecord / 冲突合并 / 续期文案 / 新建与重复规则展开
Swift 来源：`S/Core/Models.swift`(RawRecord.normalize)、`S/Sync/BiandanService.swift`(AttributeMatch, dateWindow, locationChanges)、`S/Sync/ConflictMerge.swift`、`S/Sync/SyncEngine.swift`(RecordKind.title/pullOrder)、`S/Auth/RenewalStatus.swift`(RenewalText)、`S/Sync/BiandanService+Tasks.swift`(createTaskBody, newOccurrence, reconcileTask)、`S/Sync/BiandanService+Recurrence.swift`(diffRecurrence)。
Kotlin：`Models.kt`、`Json.kt`、`Cloud.kt`、`RenewalStatus.kt`、`TaskPlanner.kt`、`QuickAdd.kt`(CreateTaskInput 扩展)。测试：`RawRecordMergeTest`（Swift CoreTests/ConflictTests/RenewalTests 移植）、`TaskPlannerTest`。

- **RawRecord.normalize**：兼容 `recordID`/`id`、`attributes`/`fields`（`{value}` 包装）；云端长 ID 保持字符串；现在也保留 `createdTime`/`editedTime`（非字符串用 `displayText`）；`businessId` 取 id1/id2/id3/time。`RecordKind.title`、`RecordKind.pullOrder`（分类 → 待办 → 实例 → 专注）。
- **AttributeMatch**：已与 Swift 一致（早期 PROGRESS 记录的 JSON 相等缺口已不存在）：业务键按文本比较，数字/布尔按数值比较（1 == 1.0 == true），字符串不当数字，缺失 = null。新增测试覆盖这些口径。`ConflictMerge.label/message` 补齐（同类字段合并成一个名字）。
- **RenewalStatus**：数据部分核对一致，补 `RenewalText`（下次续期、剩余天数、卡片状态、提醒色等级 `RenewalSeverity`），时间用毫秒 + 时区参数。
- **TaskPlanner.plan(input, taskId, listValue)**：不做 I/O，按 Swift `createTaskBody` 校验输入并生成任务行和实例行；重复任务用 `Recurrence.windows`（含 `weekStart`、`chinaMakeup`），实例 ID 由任务 ID + 开始日期派生，一次性任务实例 ID = 任务 ID。`CreateTaskInput` 增加 `subtasks`、`targetCount`、`location`、`weekStart`、`chinaMakeup`（默认值，不影响旧调用）。错误用 `TaskInputException`（文案同 Swift）。`diffRecurrence` 把已完成/有进度/已放弃/过去的实例保护起来，其余新增、改期或移除；`taskFinished` 对应 reconcile_task。
- 与 golden `recurrence` 用例的对照：凡能用 `RepeatRule` 表达的无 `from_date` 用例，经 `plan` 得到的窗口和实例 ID 与 golden 一致。
