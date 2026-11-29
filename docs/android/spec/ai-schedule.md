# AI 识别日程 / 快速添加接 AI / AI 决策
Swift 来源：`S/Capture/AIScheduleExtractor.swift`、`S/Capture/ScheduleCandidate.swift`(CaptureLine / ChatTimestamp / ClockText / ScheduleCandidate)、`S/Capture/ScheduleCategorizer.swift`(情景名、promptCategories、resolve)、`S/App/QuickAddAI.swift`、`S/Views/NoteLinks.swift`、`S/Capture/DecisionGate.swift`。
Kotlin：`core/AiSchedule.kt`、`core/DecisionGate.kt`（纯逻辑，无 HTTP）；`network/AiScheduleClient.kt`（OpenAI 兼容客户端）。测试：`AiScheduleTest`、`DecisionGateTest`（core）、`AiScheduleClientTest`（:network，MockWebServer 回环）。

- **提示词**：`AiScheduleExtractor.systemPrompt` 与 Swift 逐字相同；用户消息 = 今天日期 + 可选分类 + `<<<文字开始>>>…<<<文字结束>>>`，最多 12000 字，超出取末尾并加提示。
- **请求**：`POST {base}/chat/completions`，`Authorization: Bearer <key>`，`temperature 0.1`、`max_tokens 4000`、`response_format json_object`、`stream false`；host 含 `deepseek` 时才带 `thinking: disabled`。base URL、模型、key 都由调用方传入（`AiExtractionSettings`），key 只放请求头。
- **解析**：容忍代码块和前后说明（取第一个 `{` 到最后一个 `}`）；字段类型不对当作空；`events` 不是数组或含非对象元素时视为没有日程；标题为空、重复项丢弃；`tentative` 默认不勾选；四象限只在重要/紧急非全否时采用；`category` 经 `SceneCategories.resolve` 归到已有分类或建议新建（内置 13 个情景名，关键词打分的本机分类没有移植）。
- **候选日程**：`ScheduleCandidate.fromModel`（日期/时刻写法不对当作没有；结束早于开始去掉；日期已过去默认不勾）和 `toInput(listId)`（有时刻则时间段默认 30 分钟并设同刻提醒，无时刻提醒当天 9:00，地点/原文写进备注）。
- **快速添加**：`QuickAddAi.rulesInput`（网址/邮箱进备注）、`merge`（显式 @分类/#重要 以本机解析为准，在具体分类里添加时留在该分类）、`outcome`/`fallback`（超时 8 秒或失败退回本机规则并带说明）。AI 调用在 :network，超时由调用方的协程控制。
- **AI 决策**：`DecisionSettings.endpoint`（业务空间 ID 或粘贴的完整地址）、`DecisionHints`、`DecisionGate.body`（四个问题）、`parse`、`verdict`（按灵敏度的拦截阈值与原因文案）。决策的 HTTP 调用、用量统计和省钱估算没有移植；决策失败或超时时调用方照常调 AI。
- **安全**：`AiScheduleClient` 的异常文案不含 key、URL、请求体或原始响应；服务商返回的 `error.message` 先经 `Redactor`、key 原文和 `sk-` 形态替换并截断到 120 字；日志只写状态码和 token 数，不含用户文字。
