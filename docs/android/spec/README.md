# Android 领域规格

每份规格对应 `BiandanAndroid/core` 里的实现与测试，Swift 是权威来源。路径前缀：`S/` = `BiandanMac/Sources/BiandanMac/`，`T/` = `BiandanMac/Tests/BiandanMacTests/`，`I/` = `BiandanMac/iOS/Sources/`。

| 规格 | Kotlin 实现 | 验证 |
|---|---|---|
| [models.md](models.md) | `Models.kt`, `LocalDate.kt`, `Json.kt`, `DataSnapshot.kt` | golden `progress`, `occurrence_ids` |
| [codecs.md](codecs.md) | `Codecs.kt`, `BusinessId.kt`, `Pomodoro.kt`(FocusCodec), `Auth.kt` | golden `content_decode/encode`, `form`, `pkce` |
| [recurrence.md](recurrence.md) | `Recurrence.kt`, `Lunar.kt` | golden `rules`, `recurrence` |
| [quick-add.md](quick-add.md) | `QuickAdd.kt` | `tools/quickadd-cases.json`, `QuickAddInputTest` |
| [views-and-counts.md](views-and-counts.md) | `DataSnapshot.kt` | `StatsAndSnapshotTest` |
| [stats-timeline.md](stats-timeline.md) | `Stats.kt` | `StatsAndSnapshotTest` |
| [pomodoro.md](pomodoro.md) | `Pomodoro.kt` | `PomodoroTest` |

| [habit-conflict-timeline.md](habit-conflict-timeline.md) | `HabitStats.kt`, `ScheduleConflict.kt`, `TimelineLayout.kt`, `DayAgendaLayout.kt` | `HabitStatsTest`, `ScheduleConflictTest`, `TimelineLayoutTest` |
| [holidays-solar-lunar.md](holidays-solar-lunar.md) | `Holidays.kt`, `HolidayUpdater.kt`, `SolarTerms.kt`, `Lunar.kt`, network `OkHttpHolidaySource.kt` | `HolidayTest`, `SolarLunarTest`, `OkHttpHolidaySourceTest` |
| [raw-record-merge-repeat.md](raw-record-merge-repeat.md) | `Models.kt`, `Cloud.kt`, `RenewalStatus.kt`, `TaskPlanner.kt` | `RawRecordMergeTest`, `TaskPlannerTest` |
| [ai-schedule.md](ai-schedule.md) | `AiSchedule.kt`, `DecisionGate.kt`, network `AiScheduleClient.kt` | `AiScheduleTest`, `DecisionGateTest`, `AiScheduleClientTest` |
未移植：AI 决策的 HTTP 调用与用量统计、本机关键词分类打分（ScheduleCategorizer.suggest）、规则识别（SentenceScheduleParser / RuleScheduleExtractor）、PriorityCue。
