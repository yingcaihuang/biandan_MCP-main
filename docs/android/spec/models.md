# 模型（models）

Swift 来源：`S/Core/Models.swift`、`S/Core/LocalDate.swift`、`S/Core/JSONValue.swift`。Kotlin：`Models.kt`、`LocalDate.kt`、`Json.kt`。

## 记录与表
四张云表，每条记录只有 `attributes`（业务字段）；业务主键不唯一约束（见 M3）。

| 表 | `RecordKind` | 业务主键 |
|---|---|---|
| `favorites` | FAVORITES | `id3` |
| `Task` | TASK | `id1` |
| `showTask` | SHOW_TASK | `id2` |
| `tomato` | TOMATO | `time`（开始时间毫秒） |

## 宽松读取（JSONValue 的 intValue / identifierString）
| 输入 | `int()` | `identifier()` |
|---|---|---|
| `1` | 1 | "1" |
| `1.0` | 1 | "1" |
| `1.5` | null | null |
| `"7"` / `" 7 "` | 7 | "7" |
| `true` | 1 | null |
| `"abc"` | null | "abc" |
| `""` | null | null |

缺字段时使用原生默认值：`validStartTime=00:00:00`，`validEndTime=23:59:59`，`unitTimeNumber=1`，`loopBaseNumber=1`，`latitude/longitude=-1`，其余整数 0、字符串空。

## TaskDef 规则
- `id3 <= 1` 一律归一为 `"1"`（默认分类，显示名「未分类」）。
- `isRepeating = isLoop != 0 || loopSet != 0`；`isHabit = isLoop >= 2`。
- `hasLocation = location 非空 || 坐标不是 (-1,-1) || 地点提醒位`。
- `quadrant`: (重要,紧急) → 重要且紧急 / 重要但不紧急 / 不重要但紧急 / 不重要且不紧急。

## Occurrence 状态
`isFinish != 0` → completed；否则 `completedCount < 0` → abandoned；否则 pending。
例：`isFinish=0, completedCount=-1` → abandoned；`isFinish=1, completedCount=-1` → completed。
`completedAt` 仅 completed 且 `recentFinishedTime` 非空时有值，`completedDate` 取前 10 位。

## LocalDate / LocalTime
无时区。`YYYY-MM-DD` 严格解析（`2026-2-3`、`2026-02-30` 均为 null）。`weekday` 0=周日…6=周六；`pythonWeekday` 0=周一。`plusMonths` 日号夹到月末（1-31 + 1 个月 = 2-28/29）。支持范围 1900-01-31 … 2100-12-31。
例：`LocalDate(2026-11-20).weekday == 5`（周五）。
