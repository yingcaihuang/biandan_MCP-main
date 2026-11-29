# iOS / iPadOS 中文日期规范
所有日期、时刻的显示与选择都走 `iOS/Sources/IOSDateFormat.swift`，不在视图里直接用 `DateFormatter`、`.formatted(...)` 或默认 locale 的 `DatePicker`。
## 格式
| 用途 | 函数 | 例子 |
|---|---|---|
| 日期 | `day(_:today:)`（核心 `DateText.title`） | `11月24日 周二`，不是今年时 `2027年1月3日 周日` |
| 相对标签 | `relative(_:today:)` | 今天 / 明天 / 后天 / 昨天 / `5天前` / `3天后` |
| 日期加标签 | `dayWithRelative` | `11月24日 周二 · 明天` |
| 紧凑日期 | `shortDay` | `11月24日`，跨年带年份 |
| 菜单与胶囊 | `menuTitle` | 今天 / 明天 / 后天，其余同 `day` |
| 时刻 | `time(_:)` | 24 小时制 `09:00`（与 macOS `LocalTime.shortText` 一致） |
| 日期时刻 | `dateTime` | `11月24日 周二 09:00` |
| 月标题、日历表头、时间戳 | `monthTitle`、`fullHeader`、`timestamp`、`clock` | `2026年11月`、`11月24日 周二 农历…`、`11月24日 09:30` |
## 选择器
`View.iosChineseDatePicker()` 给子树设置 `zh_CN` locale 和公历，一周起始日跟随设置里的「周起始日」（`model.weekStart`，0 = 周日，1 = 周一）。使用它的视图必须在环境里有 `AppModel`。
开始 / 结束日期行 `IOSDateRow` 显示「中文日期 + 橙色相对标签」，原生 `DatePicker` 以透明方式叠在上面接收点击，所以不会出现英文月份或 `M/D/YYYY`。时刻选择器在 zh_CN 环境下，模拟器上显示 24 小时制。
`IOSFormTime` 以固定的 2001-01-01 作为基准日在 `Date` 和 `LocalTime` 之间转换，避免跨午夜漂移。
## 检查
`grep -n "formatted(\|DateFormatter\|%d/\|DatePicker" iOS/Sources` 的剩余命中都是 `IOSDateRow`、位置选择和智能添加里的 zh_CN 选择器。单元测试 `IOSDateFormatTests` 覆盖同年 / 跨年、星期、相对标签、24 小时制、周起始日、往返转换，并断言输出里没有英文字母。
## 不改的地方
`ScheduleConflicts.dayText` 属于共享核心，iOS 的冲突提示继续使用它，没有改动。
