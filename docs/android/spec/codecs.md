# 字段编码（codecs）

Swift 来源：`S/Core/Codecs.swift`、`S/Core/BusinessID.swift`、`S/Core/FocusCodec.swift`、`S/Cloud/HTTPTransport.swift`(formEncode)、`S/Auth/OAuthFlow.swift`(PKCE)。Kotlin：`Codecs.kt`、`BusinessId.kt`、`Pomodoro.kt`(FocusCodec)、`Auth.kt`。验证：`T/Fixtures/golden.json` 的 `content_decode`(15) `content_encode`(5) `occurrence_ids`(4) `form`(1) `pkce`(3)。

## 业务 ID
- 合法：`^[1-9][0-9]{0,15}$` 且 ≤ 2^53-1。
- 新建：微秒时间戳。
- 实例 ID：`2^51 + (SHA-256("taskId:yyyy-MM-dd") 前 8 字节大端无符号 mod 2^51)`。脱离系列用 `occurrenceId(occurrenceId, "detached")`。

## taskContent
外层是 JSON 字符串数组：首元素是备注，或附件包 `[备注, [文件…]]` 的 JSON 文本；其余元素是子任务。
| 输入 raw | 结果 |
|---|---|
| `["note","a","b"]` | remark=note, subtasks=[a,b] |
| `["[\"note\",[\"f1\"]]","a"]` | remark=note, attachments=[f1], subtasks=[a] |
| `not json` / `[1,2]` | remark=raw（当纯文本） |
写出用原生 `JSON.stringify` 紧凑格式（无空格，`/` 不转义，非 ASCII 不转义，控制字符用 `\n \t \b \f \r` 或 `\u00xx`）；读回时兼容 Python 带空格格式。附件为空时首元素就是备注本身。

## unitTimeNumber（完成目标）
`>=100` → 子任务模式，掩码 = 值/100，目标数 = 置位数；否则次数模式，`max(值,1)`。
进度：次数模式 `completedCount` 直接用；子任务模式 `completedCount/100` 是已完成位掩码，`completedSubtaskIndices` 为置位下标。
例：unit=300（掩码 3，两项），completedCount=100 → 完成 1/2，下标 [0]。

## favoritesColor
`sortIndex*100 + colorIndex`（颜色 0=默认，1–8 鲜亮，9–16 柔和，17–24 莫兰迪）。

## isRemind / isLoop / loopSet / loopUnit
- isRemind：位0 时间提醒，位1 地点提醒。
- isLoop：0 一次，1 重复，>=2 习惯。
- loopSet：0 无，1 自定义，2 工作日，3 休息日，4 每天，5 艾宾浩斯，6 每周(周期)，7 每月，8 每年。
- loopUnit = 单位 + 100×筛选；单位 0 天 1 周 2 月 3 年 4 农历月 5 农历年；筛选 0 全部 1 休息日 2 工作日。例 `201` = 周 + 只保留工作日。

## tomato.log（FocusLog）
空串 / 旧纯文本 / JSON 对象三种。`eventId=-1` 视为无关联。新建时按 `{"eventId": 123, "eventType": 3, "eventTitle": "…", "endTime": "…"}`（Python `json.dumps` 风格，冒号和逗号后带空格）。时长必须 1–1440，向下取整。

## 授权编码
- form 编码：保留 `A-Za-z0-9-._~`，空格→`+`，其余按 UTF-8 字节 `%XX`（大写）。
- PKCE：`base64url(SHA-256(verifier))` 无填充。
