# 视图与数量（views-and-counts）

Swift 来源：`S/App/AppModel.swift`(SidebarItem)、`S/Store/DataSnapshot.swift`(items / counts)、`S/App/OverdueFilter.swift`、`I/IOSDrawerModel.swift`。Kotlin：`DataSnapshot.kt`。验证：`StatsAndSnapshotTest`（Swift 没有对应测试，期望值由 Swift 实现推出）。

## 视图顺序
逾期、今天、近 7 天、全部待办、重要待办、四象限、日历、日程冲突、无日期、收藏、已完成、已放弃（`SidebarItem.views`）。

## 查询 `items(query)`
- 状态过滤：pending / completed / abandoned / all。
- 已完成按实际完成日筛选日期；无日期任务只在 `includeUndated` 时出现；其他按 `[start,end]` 与实例区间相交。
- 排序：已完成按 `completedAt`，其余按 `startTime`，再按 validStartTime、实例 ID。

## 数量 `counts(today)`
只数有所属任务的实例：已完成、已放弃各自计数后跳过；待完成计入 allPending、分类、收藏、重要；无日期单独计数并不再看日期；与今天相交→今天；与今天起 7 天相交→近 7 天；结束日 < 今天→逾期（并按分类/重要/收藏分别记）。
展示口径：全部待办 = allPending − 逾期；重要、收藏、分类同样扣掉逾期。
例（StatsAndSnapshotTest）：5 个待完成实例，1 个逾期 → 全部待办 4，重要待办 0。

## 逾期过滤 `OverdueFilter`
- `逾期` 只显示逾期项；`日历 / 已完成 / 已放弃` 显示全部；其余视图去掉逾期项。

## 抽屉角标 `DrawerModel`
今天、近 7 天、全部、无日期、收藏、重要、已完成、已放弃、逾期、冲突各取对应计数；分类取 `activeList`；逾期或冲突 > 0 时显示红色警示。
日历与四象限在手机上切底部标签页（`destination`，UI 里程碑再做）。

## 未完成
日程冲突检测 `ScheduleConflict`（`S/App/ScheduleConflict.swift`，测试 `ScheduleConflictTests`/`ConflictTests`）未移植，冲突数暂由调用方传入。
