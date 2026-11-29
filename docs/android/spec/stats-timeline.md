# 统计与时间轴聚合（stats-timeline）

Swift 来源：`S/App/Stats.swift`、`T/StatsTests.swift`。Kotlin：`Stats.kt`。

## 范围与桶
近 7 / 30 / 90 天；90 天按周汇总（桶从 weekStart 对齐的周首开始，每桶 7 天），其余按天。
`end = 今天`，`start = 今天 − (天数−1)`；周桶时 start 再退到周首。
例：今天 2026-11-21（周六），周一起，近 7 天 → start 11-15，7 个桶（11-20 在下标 5）。

## 指标
- `completed`：范围内按**完成日期**完成的实例数（含无日期任务）。
- 到期：非无日期、结束日（缺省开始日）落在范围内的实例；`dueCompleted / dueAbandoned / dueTotal`；`onTimeRate = dueCompleted / dueTotal`（总数 0 → null）。
- `overdue`：当前逾期的待完成实例。
- 专注：范围内 `tomato.date` 的记录数与分钟数，并按桶累计。
- 象限、分类分布：待完成实例按**任务去重**；分类按数量降序、同数量按名称升序，最多 8 项。
- `dailyAverage = completed / 天数`。
- `durationText`：`45 分钟`、`2 小时`、`2 小时 5 分`。

例（StatsAndSnapshotTest，今天 11-21）：完成 1（11-01 的在范围外）、到期 2、完成 1 → 准时率 0.5、逾期 1；重复任务 3 个实例只算一个任务，不重要且不紧急 = 2。

## 未完成
时间轴布局 `S/App/TimelineLayout.swift`、`DayAgendaLayout.swift` 属 UI 布局（日历日视图/时间轴），在 UI 里程碑按需移植；`HabitStats.swift` 未移植。
