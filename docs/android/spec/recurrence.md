# 重复规则（recurrence）

Swift 来源：`S/Core/Recurrence.swift`、`S/Core/LunarCalendar.swift`（含 `ChinaMakeup`）。Kotlin：`Recurrence.kt`、`Lunar.kt`。验证：golden `rules`(19) 和 `recurrence`(32)。

## 规则编码 `RepeatRule.encode()`
非自定义模式不许带 unit/interval/dates/dayFilter。自定义时：
- interval、duration 都在 1–366。
- 单位 ≠ 天 ⟺ 必须选日期（按天不能选日期）。
- 年：日期 `MM-DD`，公历要是有效日期；农历年月 1–12 日 1–30。周 0–6，月 1–32（32=月末），农历月 1–30。
- `loopDate` 为日期字符串字典序排序后逗号连接（`["3","1"]` → `"1,3"`；`["08-15","01-01"]` → `"01-01,08-15"`）。
例：`custom/week/dates=[3,1]` → `loopSet=1, loopUnit=1, loopBaseNumber=1, loopDate="1,3", duration=1`。
`custom/week + workdays 筛选` → `loopUnit=201`。

## 实例窗口 `Recurrence.windows`
输入：startTime/endTime（1900-01-31…2100-12-31）、validStart/EndTime、loopSet/Unit/BaseNumber/Date、duration、`weekStart`、`chinaMakeup`、`fromDate`、`allowEmpty`。
候选日期：
- 艾宾浩斯：偏移 0,1,2,4,6,14，之后 29 起每 15 天。
- 每周(周期)/自定义周：以 weekStart 对齐的周首，每 `7×interval` 天一周；自定义周按所选星期取日。**自定义周不对偏移取模，偏移可为 -1**（与 Python 一致）。
- 每月(周期)/自定义月：每 interval 月；日号超出当月天数顺延到下月（JS `setDate`），32=月末。
- 每年(周期)/自定义年：每 interval 年，无效日期（如平年 02-29）跳过。
- 农历月/年：用 1900–2100 年位表，闰月与本月同月号；以 start 所在农历月为锚。
- 其他（含未知 loopSet）：按天，每 interval 天。
过滤：`fromDate` 之前丢弃；周期模式允许落在 start 之前的周/月/年首；休息日 = 周六日，`chinaMakeup` 时在调休集合里的日期翻转；工作日/休息日筛选只对应保留。
结束日：每周=+6 天，每月=月末，每年=12-31，其余 `+duration-1`。一次最多 1000 个实例，结束晚于 2100-12-31 或结束早于开始都报错。
调休数据只内置 2024–2027，范围外且筛选≠全部且 `chinaMakeup` 时报错（例 `err_makeup_2030`）。
例：`weekly_mon_wed`（custom 周，dates=1,3，2026-11-23 起）→ 11-23、11-25、11-30…。

## 摘要文字 `RuleSummary.describe`
例：「每周 一、三」「每2月 15日、月末」「工作日」「每天 · 持续3天」。不重复→「不重复」。

## 未完成
远程补充节假日（HolidayUpdater）、节气未移植；没有黄金用例需要。
