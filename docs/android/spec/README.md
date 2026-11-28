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

未移植（见各规格末尾）：HabitStats、ScheduleConflict、TimelineLayout/DayAgendaLayout（UI 布局，M3 之后）、远程节假日补充（HolidayUpdater）、`RawRecord.normalize`（M4/M5 同步时）。
