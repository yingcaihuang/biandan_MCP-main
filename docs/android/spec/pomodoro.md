# 番茄钟（pomodoro）

Swift 来源：`S/App/PomodoroTimer.swift`（`PomodoroSession`）、`S/Core/FocusCodec.swift`、`T/PomodoroTests.swift`。Kotlin：`Pomodoro.kt`。时间用「毫秒时间戳」由调用方注入，核心不读系统时钟。

## 会话
预设 15/25/45/60 分钟；计划时长至少 1 分钟。暂停的时间不计入专注。
- `elapsed(now) = clamp(end − start − pausedSeconds, 0, planned)`，暂停中 `end = pausedAt`。
- `remaining`、`isFinished(remaining ≤ 0)`、`progress`、`remainingFraction`。
- `canFinishEarly`：已专注 ≥ 60 秒。
- 阶段 `phase(remainingFraction)`：>75% → 0，>50% → 1，>25% → 2，其余 3。
- `clock(seconds)`：向上取整到秒，`mm:ss`，负数 → `00:00`。例 `1499.2 → "25:00"`。

## 结束补记 `record(now, completed)`
- 计满：记整个计划分钟、好番茄 1、中断 0。
- 提前结束：记已专注整分钟，好 0、中断 1。
- 不足 1 分钟：不记。
例：25 分钟，10 分 30 秒后提前结束 → 10 分钟，bad=1。

## 补记的专注记录
`tomato.time` = 开始毫秒时间戳；`log` 见 codecs.md。`FocusInput.link` 关联实例（`occurrenceId`、`listId`、标题）。

## 未完成
到时通知、后台计时器、圆环动画（UI 里程碑）；`FocusDayRow` 汇总未移植。
