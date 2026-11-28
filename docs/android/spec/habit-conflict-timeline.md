# 习惯 / 日程冲突 / 时光轴 / 日视图排布
Swift 来源：`S/App/HabitStats.swift`、`S/App/ScheduleConflict.swift`、`S/App/AppModel+Conflicts.swift`、`S/App/TimelineLayout.swift`、`S/App/DayAgendaLayout.swift`、`S/App/TodayProgress.swift`(ProgressRange)、`S/Views/CalendarDayTimeline.swift`(DayAgendaMetrics)、`I/IOSTimelineCard.swift`、`I/IOSTimelinePrefs.swift`、`I/IOSCalendarAggregate.swift`、`I/IOSHabitPage.swift`。
Kotlin：`HabitStats.kt`、`ScheduleConflict.kt`、`TimelineLayout.kt`、`DayAgendaLayout.kt`、`Models.kt`(Occurrence/TaskDef 新增 `startClock`/`endClock`)。测试：`HabitStatsTest`、`ScheduleConflictTest`、`TimelineLayoutTest`（由 Swift 测试逐条移植）。

- **HabitSummary**：新增 `streakTitle`（「连续天数/周数/月数/年数/次数」）、`recentDots(today, 14)`（最旧在前、最后一个是今天，供 14 天打卡点）、`checkedToday` 原已有。习惯页必须按任务 id1 分组，每个习惯一张卡。
- **ScheduleConflicts**：只看待完成、有具体时刻的日程；首尾相接不算冲突；23:59 结束按 24:00；开始=结束按 1 分钟；整天占满按全天忽略；跨天按天截断。`groups` 连锁成组，`partners` 只列直接重叠项，`overlapSpans` 合并重叠分钟。`upcoming(snapshot, today, nowMinutes)` 取今天起 30 天（抽屉「日程冲突」徽标 = 组数，与 `DrawerModel.badge(Conflicts, …)` 配合，`isAlert` 非零变红）。时间由调用方传入。
- **TimelineLayout**：单日时间条标记按 0–1 位置；全天任务有时间提醒时按提醒时刻画空心点；最多 3 层、同层间距 0.022；`range` 把每项放在范围内第一天；`rangeTicks` ≤7 天每天一个，否则 1/5/10/15/20/25 号和最后一天。`ProgressRange`：今天 / 近 7 天 / 本月。气泡文案 `TimelineBubble.row`（日程文本由 UI 层的 `scheduleText` 传入，逾期追加「 · 逾期」）。`TimelinePrefs` 只含默认值（小屏折叠、大屏展开）与各页开关 key，存储在 app 层。
- **DayAgendaLayout / DayAgendaMetrics**：日视图块并排列算法（块至少按 30 分钟算重叠）、时间轴小时范围（默认 8–18，随日程和现在外扩）、`DayAgendaMetrics`（每小时 45dp、顶部留白 8、周视图错开叠放）。`CalendarAggregate`：月/年视图按天聚合、待完成在前排序、热度 0–3、格内标题条数。
