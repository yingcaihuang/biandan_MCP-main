# 便单 Android 版规划

> 状态：规划稿，未开始开发。本文只做调研与方案，不含任何 Android 代码。
> 调研依据：`BiandanMac/Sources/BiandanMac`（共享核心）、`BiandanMac/iOS/Sources`（iOS/iPadOS 界面）、`BiandanMac/docs/ios/*.md`、`docs/developers/*.md`、`docs/macos/plan.md`。
> 凡是我没有在源码或文档里读到的结论，都标了「待确认」，请不要当作事实。
> 路径约定：文中形如 `Auth/OAuthFlow.swift` 的相对路径均相对 `BiandanMac/Sources/BiandanMac/`；`iOS/Sources/...` 相对 `BiandanMac/`。
> 配套文件：[UI 参考截图索引](ui-reference/INDEX.md) · [功能规格索引](FEATURE_SPEC_INDEX.md)

## 目录

1. [目标与范围](#1-目标与范围)
2. [现有产品功能清单与 Android 实现思路](#2-现有产品功能清单与-android-实现思路)
3. [技术方案对比与推荐](#3-技术方案对比与推荐)
4. [架构](#4-架构)
5. [分阶段里程碑](#5-分阶段里程碑)
6. [风险与未知](#6-风险与未知)
7. [UI 设计迁移指南](#7-ui-设计迁移指南)
8. [待用户确认的问题清单](#8-待用户确认的问题清单)

---

## 1. 目标与范围

### 1.1 目标

做一个原生 Android 版便单，登录同一个华为账号，与 macOS、iOS/iPadOS 以及鸿蒙版共享同一份云端数据（华为同步容器 `rongqi`，四张表 `favorites`、`Task`、`showTask`、`tomato`）。界面沿用 iOS 版的暖色风格，但交互按 Android 习惯重做，不照搬 iOS 控件。

### 1.2 与现有端的对齐程度

以 iOS/iPadOS 为主要参照，因为它已经把 macOS 的核心功能裁剪成了触屏形态。macOS 独有、依赖桌面环境的功能不追。

| 层级 | 含义 | 范围 |
|---|---|---|
| **MVP（Android 首发必须有）** | 能日常替代手机上的便单 | 华为账号登录与保持登录；云同步（读 + 写 + 离线队列）；清单（含分类筛选、搜索、行内快捷图标、左右滑）；添加 / 编辑 / 详情（时间、重复、子任务、提醒、象限、收藏、备注）；日历（周 / 月 / 年）；四象限（含拖动换象限）；到点通知；设置（账号、同步、到点通知 + 测试通知、外观）；平板两栏的基础适配 |
| **阶段 2** | 对齐 iOS 现状 | 打卡；番茄钟（前台服务 + 常驻通知）与全局倒计时 chip；本机规则快速添加 + 智能添加（规则 + AI + 决策模型）；时光轴；抽屉的全部视图（含日程冲突）；地点（地图选点 + 地点提醒）；快捷操作面板 |
| **阶段 3** | macOS 已有、iOS 正在迁移 | 导入日程（CalDAV / URL 订阅 / 系统日历 `CalendarContract` / .ics 文件，每来源同步周期）；统计；桌面小组件（Glance）；App Shortcuts / 快捷方式；本地备份与导出；平板打磨（折叠屏、键盘快捷键） |
| **不做** | 见下表理由 | |

**不做的功能与理由**

| 功能 | 理由 |
|---|---|
| 内置 MCP 服务（macOS 35 个工具，监听 127.0.0.1:42682） | iOS 版已明确排除（`macos-only-features.md`）。Android 技术上可以起本地 HTTP 服务，但需要前台服务常驻，被厂商杀后台概率高，且手机上缺少本机 AI 客户端需要连它的场景。详见 3.11。 |
| 屏幕截图 OCR 识别日程、悬浮球、全局快捷键、Services 菜单、菜单栏 | macOS 桌面专属。Android 的对应思路（分享菜单接收文字、无障碍悬浮窗）合规风险高，首版不做；分享菜单接收文字放到阶段 3 评估。 |
| Sparkle 自动更新 | 靠应用商店更新。 |
| 便单 VIP、头像框、小艺小助手 | iOS 版同样去掉（核心没有对应能力，见 `ios-compose-edit-settings.md`）。 |
| 添加附件 / 图片 | 云端只存文件名字符串，没有上传 API。 |
| 灵动岛 / Live Activity | iOS 也没做。Android 对应物是番茄钟的常驻通知，属于阶段 2。 |
| 日历外观里 macOS 的悬停、右键菜单、批量选择修饰键 | 触屏不适用。 |

### 1.3 成功标准（概括）

- 同一账号在 Android 上的新增、完成、改期、删除，在 macOS / iOS 上刷新后一致，反之亦然（验收见 5 节）。
- 重复任务展开出的日程次数、日期，与 macOS 在同一批黄金用例上完全一致。
- 到点提醒在主流国产系统上能按时弹出（需要用户设置白名单的部分有引导，见 3.6）。

---

## 2. 现有产品功能清单与 Android 实现思路

难度：低 = 常规 Android 开发；中 = 需要设计或有平台坑；高 = 有外部依赖或不确定性，需要预研。「iOS 做法」基于源码与文档。

### 2.1 登录与账号

**现状（读自源码）**

- macOS（`Auth/OAuthFlow.swift`）：用便单已登记的**网页版华为 OAuth 客户端**（`clientID 5765880207852987515`，授权地址 `oauth-login.cloud.huawei.com/oauth2/v3/authorize`），已登记回调是官网地址 `https://www.biandangroup.com/#/biandan_online`。本机先在 `127.0.0.1:42681/biandan/callback` 起一个回环监听；`state` 以 `biandan-local-v1.` 开头，官网中转页拿到授权码后把它跳转到这个回环地址。用 PKCE（S256）换码，`access_type=offline`，scope 为 `openid profile`。
- 换到的刷新令牌交给便单续期服务（`https://auth.biandangroup.com/v1/device`、`/v1/refresh`），由它持有 Client Secret，返回访问令牌与「设备凭据」`device_grant`（`Auth/TokenProvider.swift`）。刷新令牌常规有效期 180 天；设备凭据也有到期时间（`Auth/RenewalStatus.swift`）。
- iOS（`iOS/Sources/IOSLoginView.swift`）：用 `ASWebAuthenticationSession`（`callbackURLScheme: "biandan"`）在应用内打开授权页，并提供「粘贴回调链接或授权码」兜底。`macos-only-features.md` 记录：官网中转页能否跳转到 `biandan://` 不在本仓库内，**未用真实华为账号验证**。你提到的「iOS 上已改为应用内接收」，我在代码里看到的是「应用内打开授权页 + 粘贴兜底」，回环监听 `LoopbackReceiver` 在 iOS 上被替换，具体“应用内接收”的最终机制**待确认**（建议你确认 iOS 当前实际可用的路径）。
- 文档 `docs/developers/cloud-access.md` 明确：用自有 OAuth 客户端 ID 需要自己登记回调和匹配的续期服务；便单续期服务只认便单网页版客户端的配置。

**Android 方案对比**

| 方案 | 做法 | 优点 | 缺点 / 风险 |
|---|---|---|---|
| A. 沿用网页 OAuth + WebView 内拦截 | 应用内 WebView 打开授权页，`shouldOverrideUrlLoading` 里拦截发往 `redirectURI` 的跳转，直接取 `code` | 不需要官网配合；不需要回环；和现有登记完全兼容 | 华为授权页对内嵌 WebView 的限制**待确认**；官网回调页把 code 放 query 还是 fragment（地址里带 `#/`）**待确认**；内嵌 WebView 不能复用系统浏览器的登录态；安全评审上不如系统浏览器 |
| B. Custom Tabs + 回环监听（与 macOS 相同） | 在 App 内先监听 `127.0.0.1:42681`，再用 Custom Tabs 打开授权页，官网中转页跳回回环 | 与 macOS 协议完全一致，无需官网改动；使用系统浏览器 | 授权期间 App 退到后台，监听可能被冻结（用前台服务缓解）；Chrome 对 http 回环跳转一般允许，但部分国产浏览器**待确认**；端口占用 |
| C. Custom Tabs + App Links / 自定义 scheme | 官网中转页改为跳 `https://www.biandangroup.com/...` App Link 或 `biandan://` | 体验最好，Android 官方推荐形态 | **需要官网中转页和 Digital Asset Links（`assetlinks.json`）配合**，不在本仓库内，需要网站维护者改；与 iOS 的“中转页能否跳 `biandan://`”是同一个未决问题 |
| D. 华为 Account Kit（HMS） | 用华为官方 SDK 登录 | 华为设备上体验最佳，一键登录 | 需要在 AppGallery Connect 为 Android 应用新注册 OAuth 客户端，**续期服务只认便单网页版客户端**，需要服务端同步改造；同步容器 `rongqi` 的访问权限是否对新客户端放开**待确认**；非华为手机需要 HMS Core |
| E. 粘贴回调（兜底） | 用户手动复制回调链接 | 零依赖 | 体验差，只能做兜底 |

**推荐**：阶段 0 先验证 **A**（成本最低、不依赖任何外部改动），并行评估 **B** 与 **C**；**E 作为所有方案的兜底**。D 只在“华为设备原生体验”成为硬需求、并且能协调续期服务改造时再考虑。最终选择需要用户拍板（见 8 节 Q1）。

**凭据保存**：刷新令牌 + 设备凭据作为一项原子保存（对应 macOS 的 `StoredCredential`）。Android 用 Android Keystore 生成 AES-GCM 密钥，加密后存 DataStore（`EncryptedSharedPreferences` 已被官方标记为弃用，建议直接用 Keystore + DataStore，**待确认**所选库版本）。访问令牌只放内存。

难度：**高**（授权回调有外部依赖）。

### 2.2 云同步

- 协议（读自 `Cloud/SyncAPIClient.swift`、`docs/developers/cloud-access.md`）：基础地址 `https://driveapis.cloud.huawei.com.cn/sync/v1/rongqi`；`Authorization: Bearer <访问令牌>`；固定头 `x-hw-sync-env: dataSync2DP`、`x-hw-app-version`（代码里是 `16.3.0.001`）、`x-hw-trace-id`；列表 `GET /kinds/{kind}/record`（`pageSize` ≤ 100、`cursor` 翻页、`fields` 投影，最多翻 200 页，游标重复视为失败）；详情、新增 `POST`、更新 `PATCH`（带 `baseversion`，body 为合并后的完整 attributes）、删除 `DELETE`；429 全部重试、503 仅读请求重试（`Cloud/RetryPolicy.swift`，最多 3 次，退避 0.5/1/2 秒或 `Retry-After`）；401 换新令牌后只重试被拒的那次；不跟随重定向。
- 拉取：先 `favorites`、`Task`，再 `showTask`、`tomato`；四张表全部成功才在一个事务里写入本地库（`Sync/SyncEngine.swift`）。
- 写入：乐观更新本地 + 业务命令队列 `outbox`，离线或失败时用原业务 ID 重放（`Sync/Outbox.swift`、`Sync/BiandanService*.swift`、`Sync/ConflictMerge.swift`）。
- 数据模型：44 列、跨表写入规则见 `docs/developers/data-model.md`；字段编码（`taskContent`、`loopUnit`、`loopDate`）在 `Core/Codecs.swift`、`Core/FocusCodec.swift`。

**Android 做法**：用 Kotlin 重新实现，不能直接复用 Swift。强烈建议**先把协议与编码写成语言无关的规格**（见 4.4），并复用仓库里的黄金用例 `BiandanMac/Tests/BiandanMacTests/Fixtures/golden.json`（由 `Tools/gen_golden.py` 生成）作为 Android 单元测试的输入，保证三端一致。网络层用 OkHttp 的 `Authenticator`/拦截器实现 401 刷新；数据以 `kotlinx.serialization` 的 `JsonElement` 保存原始 attributes，避免无损回写时丢未知字段（对应 `RecordMeta.raw`）。

难度：**高**（量大，且一旦写错会污染用户云端数据）。MVP 中同步必须带完整的写入测试和一个隔离测试账号。

### 2.3 功能逐项清单

| 功能 | iOS / macOS 现状（来源） | Android 实现思路 | 难度 |
|---|---|---|---|
| 清单 | 侧栏视图：逾期、今天、近 7 天、全部待办、重要、无日期、收藏、已完成、已放弃、日程冲突，加分类（`SidebarItem`，`IOSDrawerModel`）；卡片显示分类标签、行内 4 图标（`IOSListPage`、`IOSOccurrenceViews`） | `LazyColumn` + `SwipeToDismissBox`；视图过滤规则写成与平台无关的纯函数 + 单测 | 中 |
| 日历（周 / 月 / 年） | 月格按可用高度均分行高，每格最多 N 条彩色标题条 +k；年为 12 个迷你月按热度着色；点某天展开底部日面板；农历（`LunarCalendar`，仅 2024–2027）、节气（`SolarTerm`，天文近似公式）、中国节假日补班（`HolidayUpdater`，数据源 `NateScarlet/holiday-cn`） | 自绘月网格（`Layout`/`Canvas`）+ `BottomSheetScaffold` 日面板；农历 / 节气 / 节假日算法写成规格并跟随黄金用例 | 高 |
| 四象限 | 2×2；颜色 `Quadrant.tint`；近 3 天范围菜单；行可拖动到别的象限（`IOSQuadrantDrop`，调用 `moveToQuadrant`）；按住 = 菜单、按住并移动 = 拖动；重复任务拖动影响整个任务 | Compose `dragAndDropSource / dragAndDropTarget`，或 `detectDragGesturesAfterLongPress` 自实现；与上下文菜单冲突的处理要在预研中验证（iOS 为此改成右键菜单） | 中 |
| 打卡 | `HabitStats`：连续天数、近 14 天圆点、今日打卡（`toggleCompletion`） | 纯逻辑翻译 + 卡片列表 | 低 |
| 番茄钟 | `PomodoroSession`（基于墙钟，暂停 / 继续 / 结束，15/25/45/60 分钟预设）；专注记录写入 `tomato` 表；全局页头倒计时 chip、关联行 badge、控制面板；结束时本地通知（开始时排一条延时通知，id `biandan.pomodoro.end`） | **前台服务 + 常驻通知**显示倒计时（`Notification.ProgressStyle` / 自定义 Chronometer），到点用精确闹钟；会话状态存本地库防进程被杀；页头 chip 用 Compose `TimelineView` 等价物（每秒 `produceState`） | 中 |
| 添加待办 | 半屏 / 全屏 sheet；输入时本机规则解析（`QuickAddParser`：日期、时刻、重复、`@分类`、`#重要/#紧急`）；工具条：清单、象限、收藏、提醒、日期；展开：时间 / 重复、子任务、地点、备注；提醒预设“准时 / 提前 5/15/30 分 / 1 / 2 小时 / 1 天”换算成绝对日期 + 时刻 | `ModalBottomSheet`；解析器从 Swift 逐条翻译，用 `QuickAddParsingTests` 等现有测试用例的输入输出做对照（见规格索引） | 中 |
| 详情 / 编辑 | 点「保存」才写入；`IOSEditPlan` 只列出有变化的分组，按固定顺序调用（基本信息 → 清单 → 日程 → 重复 → 目标 → 地点 → 提醒最后，因为改期会平移提醒），合并为一步撤销；重复任务改日期只改这一次（`rescheduleOccurrence`），改规则从今天起生效 | 全屏 Destination；同一套表单组件复用于添加；保存顺序与规则写成规格 | 中 |
| 重复规则 | `Core/Recurrence.swift`：`RepeatRule` 编码为云端 `loopUnit` / `loopDate` 等字段；`windows()` 展开；含中国节假日补班开关、农历、周起始 | 规格先行，黄金用例驱动；这是最容易出跨端差异的部分 | 高 |
| 子任务 | `subtasks`、`editGoal`、`setSubtask`；进度来自 `OccurrenceItem.progress` | 表单内可增删行 | 低 |
| 地点 | 名称 + 经纬度 + 地点提醒；iOS 用 MapKit 搜索，`IOSLocationPicker`；坐标在中国大陆是 GCJ-02 并**原样保存** | 见 3.7 地图选型；坐标系是关键约束 | 高 |
| 提醒与到点通知 | `ReminderPlanner.plan` 生成提醒序列；首次提醒后没处理则 +15 分钟、再 +60 分钟追加两次（`ReminderPolicy.followUpMinutes = [15, 75]`）；全天日程默认 9:00；通知上有完成 / 放弃 / 稍后操作；设置里有「发送测试通知」 | `AlarmManager.setExactAndAllowWhileIdle` + 通知渠道 + 通知 Action；详见 3.6 | 高 |
| 智能添加 | `IOSSmartAddEngine`：输入 → `ScheduleExtractor.extract`（规则 `SentenceScheduleParser` / AI `AIScheduleExtractor` OpenAI 兼容接口，默认 `https://api.deepseek.com` / iOS 26 端侧模型）→ `ScheduleCategorizer.apply` → 预览卡片可改 → 提交（先补建缺失清单再 `createTask`）；AI 决策 `DecisionGate`（阿里云百炼 `decision-model-preview`，3 秒超时，判断没有日程就跳过大模型，默认关闭） | 规则识别与分类写成规格并翻译；AI 部分用 OkHttp 调同一 OpenAI 兼容接口；密钥存 Keystore；Android 没有 Apple 端侧模型，可选 ML Kit GenAI / Gemini Nano（**待确认**设备覆盖面，首版不依赖） | 中 |
| 快捷操作 | 行内图标：改期（今天 / 明天 / 下周一 / 清除日期）、移到分类、收藏、更多；左滑：删除、收藏、更多；右滑：完成 / 撤销、放弃；面板：完成/放弃、改期、象限、分类、番茄钟、重复规则、复制标题、删除（`IOSQuickActions` 的可用性规则是纯函数） | `SwipeToDismissBox`（不要整行滑到底删除）+ `ModalBottomSheet`；规则表翻译为单测 | 中 |
| 时光轴 | `SummaryTimelineStrip`、范围（今天 / 近 7 天 / 本月）；清单、日历、四象限三处可在设置里分别开关；iPhone 默认折叠；点圆点弹气泡 | `Canvas` 自绘；气泡用 `Popup` | 中 |
| 抽屉 / 侧栏 | `IOSDrawerModel` 镜像 macOS 角标规则：`activePending`、`activeImportant` 等；冲突数红色 | `ModalNavigationDrawer`；角标规则写成规格 | 低 |
| 日程冲突 | `ScheduleConflict.swift`、`ConflictListView` | 纯逻辑翻译 | 低 |
| 导入日程 | `Import/*`：来源 `file / url / caldav / system`；`CalDAVClient`、`ICSParser`、`ICSSubscription`、`SystemCalendarImport`（EventKit）；每来源同步周期 `ImportSyncPeriod`（仅手动 `0` / 一次性 `-1` / 每 n 分钟，预设 15、30、60、180、360、1440）已在 macOS 提交；本地表 `import_source`、`import_link`、`import_sync_log` | CalDAV / ICS 自行解析（量较大）；系统日历用 `CalendarContract` + `READ_CALENDAR` 权限；周期调度用 WorkManager（最小 15 分钟）。iOS 侧正在迁移，Android 跟随其最终形态（待 `ios-import-and-stats.md`） | 高 |
| 统计 | `App/Stats.swift`：范围 7 / 30 / 90 天（90 天按周汇总）、完成数、到期数、象限分布、清单分布、专注分钟；`AIUsageStats`、`DecisionStats` | 纯逻辑翻译 + Compose 图表（自绘 Canvas，避免大型图表库） | 中 |
| 小组件 | macOS WidgetKit：主程序把今天起 3 天待办写成 `widget.json` 放 App Group（`Widget/WidgetShared.swift`、`WidgetPublisher.swift`）；iOS 版没做 | Glance 小组件，数据从 Room 读；点击用 deep link | 中 |
| Spotlight → App Shortcuts | macOS/iOS：`SpotlightIndex`（CoreSpotlight）、`BiandanIntents`（App Intents：新建、查今天等） | Android 对应物：静态 / 动态 Shortcuts（长按图标）+ `ShortcutManager`；系统搜索不索引应用内数据（可选 `AppSearch`，**待确认**价值） | 低 |
| 设置 | 头像昵称；智能体（AI 识别 / 决策）；账号与云同步、同步间隔（默认 5 分钟）、本地备份与导出；联动系统日历；清除本机数据；外观与显示（周起始、`chinaMakeup`、显示已完成、到点通知、三个时光轴开关） | `LazyColumn` 分组卡片 | 低 |
| 本地备份与导出 | `AppModel+Export`、`DataExport`；iOS 没有导入 / 恢复 | Storage Access Framework `CreateDocument`；是否提供导入**待确认** | 低 |
| 数据上报 / BiandanAPI | macOS 把日程推送到自建服务器供 ESP32 读取（`SchedulePush`、`BiandanAPI/`） | 与手机场景无关，不做 | - |

---

## 3. 技术方案对比与推荐

### 3.1 总体技术栈

| 方案 | 优点 | 缺点 |
|---|---|---|
| **原生 Kotlin + Jetpack Compose + Material 3** | 通知 / 精确闹钟 / 前台服务 / 小组件 / 厂商适配全部是一等公民；Compose 对折叠屏与平板支持好；招人和资料多 | 逻辑要重写一遍（同步、重复规则、解析），与 Swift 三份 |
| Kotlin Multiplatform 共享逻辑 | 理论上一份逻辑跑 Android + iOS | 现有 macOS / iOS 核心已经是 Swift，几千行已测代码要重写成 Kotlin 才能共享，反而变成“改造 iOS”；会碰到现有两端；收益在只有 Android 新增时不成立 |
| Flutter | 一套界面代码 | 通知、闹钟、前台服务、小组件、厂商保活都要写原生插件；与 iOS 已有 SwiftUI 无复用；Impeller 对复杂自绘（月历、时光轴）没问题但整体增加包体和维护面 |
| React Native | JS 生态 | 同上，且后台任务与精确闹钟更依赖原生模块 |

**推荐：原生 Kotlin + Compose + Material 3（自定义暖色主题）。** 理由：这个产品的核心卖点（到点提醒、番茄钟常驻、小组件、后台同步）全是系统级能力；iOS / macOS 已经是原生 Swift，没有可共享的跨平台层；现有的是“一套 Swift 核心”，Android 只能重写，与其用跨平台框架多包一层，不如把精力花在**语言无关规格 + 黄金用例**上保证三端一致。KMP 暂不采用，但把纯逻辑模块（`core-model`、`core-sync` 的编码与展开）保持为**不依赖 Android 的纯 Kotlin 模块**，将来想用 KMP 迁出到 iOS 时成本最低。

### 3.2 本地存储

Room（SQLite）。表结构与 iOS 的 GRDB 对应（`Store/LocalStore.swift`）：

- 四张同步表 `task`、`show_task`、`favorites`、`tomato`：每张有 `cloud_id TEXT PRIMARY KEY`、`version`、`created_time`、`edited_time`、`synced_at`、`raw_attributes TEXT`（原始 JSON）加业务列；业务主键**不加 UNIQUE**（云端可能出现重复业务 ID，由快照层报告而不是让写入失败）；索引与 iOS 相同（`task_by_id1`、`show_task_by_date` 等）。
- 本机表：`outbox`、`sync_meta`；导入相关 `import_source`、`import_link`、`import_sync_log`（阶段 3）。
- 迁移：对应 GRDB 的 `v1`…`v4-import-period`，Room 用 `Migration`，从第一版起写迁移测试。
- Android 版与 iOS 版的**本地库不需要互通**，只有云端格式必须一致。

### 3.3 网络

OkHttp（+ 手写薄封装）或 Ktor 皆可。**推荐 OkHttp**：`Authenticator` 天然适配“401 后刷新并只重试这一个请求”，拦截器便于统一加 `x-hw-*` 头和脱敏日志；不跟随重定向（`followRedirects(false)`，对应 Swift 的 `NoRedirectDelegate`）。日志不得输出令牌（文档要求）。

### 3.4 凭据

Android Keystore 非导出密钥 + DataStore（见 2.1）。AI 密钥（DeepSeek 或兼容接口、DashScope）同样存加密区，**与同步凭据分开存**（与 macOS 做法一致）。关闭系统自动备份对这些文件的备份（`android:allowBackup` 与 `dataExtractionRules`），避免密钥被备份到其他设备后无法解密或泄露。

### 3.5 后台同步

iOS 现状是“回到前台时刷新并按需同步”（`scenePhase == .active`），macOS 有定时同步（默认 5 分钟，`syncIntervalMinutes`）。Android 方案：

- 前台：`ProcessLifecycleOwner` 进入前台时同步；前台期间按设置间隔定时。
- 后台：`WorkManager` 周期任务（最小 15 分钟，且系统可能延后），仅在有网络时跑。
- 数据变化后（本地写入）立即触发一次带防抖的同步（对应 macOS 的 `SyncThrottle`）。
- **到点提醒不能依赖同步**：同步只负责更新数据，提醒由本地闹钟保证（3.6）。云端改动到达后要重新排程。

### 3.6 提醒与到点通知

macOS 的 `ReminderPlanner` 生成提醒请求序列，iOS 用 `UNUserNotificationCenter`。Android 对应：

- `AlarmManager.setExactAndAllowWhileIdle()`。Android 12+ 精确闹钟需要 `SCHEDULE_EXACT_ALARM`，Android 13+ 的 `USE_EXACT_ALARM` 仅限闹钟 / 日历类 App，**上架时能否使用待确认**；使用前检查 `canScheduleExactAlarms()`，未授权时引导到系统设置，并降级为 `setAndAllowWhileIdle`（可能延迟几分钟，要在设置页如实告知）。
- 通知渠道：至少三个——到点提醒（高重要性）、番茄钟（常驻，低打扰）、同步 / 其他（低）。渠道一旦创建，用户改过的声音等设置不会被应用覆盖，所以渠道 ID 要谨慎设计。
- Android 13+ 需要运行时权限 `POST_NOTIFICATIONS`；被拒后的“发送测试通知”流程对应 iOS 的 `IOSTestNotification`：已授权 → 约 2 秒后发；未询问 → 请求再发；已拒绝 → 引导到系统通知设置。
- 重启后恢复：监听 `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED`，并在时区或系统时间变化（`ACTION_TIMEZONE_CHANGED`、`ACTION_TIME_CHANGED`）时从本地库重排所有提醒。每次同步完成后也重排。系统对已排闹钟数量没有公开硬上限但不应一次排数百个；只排未来一段窗口（例如接下来 N 天或前 M 个）并用 WorkManager 周期补排，**窗口大小待预研确定**。
- 通知 Action：完成 / 放弃 / 稍后提醒，通过 `BroadcastReceiver` 直接改本地库并入队 outbox。
- 提醒链（首次 + 15 分钟 + 1 小时追加提醒，已处理则取消）规则来自 `ReminderPolicy` / `ReminderPlanner.chain`，写进规格。

### 3.7 地图与地点

用户的要求里有「国内 GCJ-02 坐标说明」：便单云端保存的地点坐标，macOS / iOS 用 Apple 地图，在中国大陆 Apple 地图返回的是 **GCJ-02**，并且代码选择**原样保存**，海外为 WGS-84（`Views/LocationPickerSheet.swift` 里有这句提示）。因此 Android 选型的硬约束是：**写入云端的坐标必须与 Apple 地图在大陆返回的坐标同系（GCJ-02）**，否则同一地点在 iOS 和 Android 上会偏移几百米。云端对海外坐标如何约定、鸿蒙端用什么坐标系，**待确认**。

| 方案 | 坐标系 | 优点 | 缺点 |
|---|---|---|---|
| 高德地图 SDK（地图 + POI 搜索） | 默认 GCJ-02，与 iOS 大陆数据一致 | 国内数据最全，免费额度可用；Android 端与国内手机适配好 | 需要申请 Key、做隐私合规（初始化前必须先弹隐私同意并调用 SDK 隐私接口）；海外数据弱；包体增加 |
| 百度地图 SDK | 默认 BD-09，需转换为 GCJ-02（有公开的转换算法，但是有精度损失） | 国内数据全 | 坐标系多一次转换；合规同上 |
| Google Maps | 全球 WGS-84（在大陆展示按监管会偏移，API 行为**待确认**） | 海外好；Play 版体验好 | 大陆手机多数没有 GMS，不可用；坐标系与云端不一致 |
| 华为 Map Kit（HMS） | GCJ-02（**待确认**） | 华为 / 鸿蒙设备原生 | 依赖 HMS Core，非华为手机覆盖差 |
| 不做地图，只存地点名 + 手动输入 | - | 零依赖 | 丢失地点提醒功能 |

**推荐**：阶段 2 使用**高德 SDK**（以国内用户为主、坐标系天然匹配）；Google Play 渠道包可以另做 flavor，仅在 GMS 可用时使用并显式转换坐标（**待决策**）。把“地点提供者”抽象成接口（`PlaceProvider`），不要把高德类型漏到业务层。MVP 里地点字段只读显示（来自云端）且不丢失，编辑放阶段 2。阶段 0 要验证：同一地点在高德与 iOS 上写入云端的坐标差异是否在可接受范围。

### 3.8 平板与折叠屏

iOS 的做法（`ios-ipad-redesign.md`）：只按**窗口宽度**而不是设备型号分模式——宽 < 640 为紧凑（iPhone 外壳）；640–1100 为 `padCollapsed`（侧栏默认收起，覆盖式）；≥ 1100 为 `padPinned`（侧栏常驻）。详情不再放右栏，而是居中表单 sheet；清单用自适应网格 `adaptive(340–560)`；弹层上提到根。Android 对应：

- 用 `currentWindowAdaptiveInfo()` 的 `WindowSizeClass`（宽度 Compact < 600dp、Medium 600–840dp、Expanded ≥ 840dp，与 iOS 阈值不同，**以 Android 官方分级为准，不照抄 640 / 1100**）。Compact = 手机布局；Medium = 侧栏收起 + 网格；Expanded = 常驻侧栏 + 网格（`PermanentNavigationDrawer`）。
- 不做三栏、不做右侧常驻详情栏：这是用户明确否定过的 iPad 交互，Android 平板保持同一原则；详情用居中 Dialog / 大屏 Sheet。
- 折叠屏：按窗口大小响应，监听 `WindowInfoTracker` 的铰链姿态用于半折叠状态时的双窗格（可选，阶段 3）；多窗口 / 分屏 / 平行视界下窗口变化不能丢失未保存的草稿（iOS 版在缩放换壳时会丢草稿，这是已知缺陷，Android 用 `rememberSaveable` + ViewModel 避免）。
- 键盘快捷键（平板外接键盘）：对应 iPad 的 ⌘N、⇧⌘N、⌘F、⌘,、⌘R、⌘1–5，阶段 3。
- 参考截图：[14-ipad-tablet](ui-reference/14-ipad-tablet) 与各功能目录里的 `ipad13-*`。

### 3.9 国内厂商后台限制与华为 / 鸿蒙兼容

- 国产 ROM（小米 MIUI/HyperOS、OPPO ColorOS、vivo OriginOS、华为 EMUI/HarmonyOS）会限制后台、自启动和精确闹钟。对策：首次启用提醒时做一次**权限与保活向导**（通知权限、精确闹钟、电池优化白名单 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`、各家“自启动 / 后台弹出界面 / 锁屏显示”设置页跳转）。具体各品牌设置页的 Intent 不稳定，**待用 dontkillmyapp.com 一类资料与真机验证**，不写死承诺。
- **HMS 与 GMS**：同步接口 `driveapis.cloud.huawei.com.cn` 是纯 HTTPS，不依赖 GMS 或 HMS。推送本应用不需要（提醒是本地闹钟）。因此首版**不集成任何厂商推送 SDK**；只有地图（3.7）与 Account Kit（2.1 方案 D）会引入 HMS / GMS 依赖。
- **鸿蒙 NEXT**（纯血鸿蒙）不兼容 Android APK。便单已有鸿蒙版（`docs/developers/data-model.md` 说明数据模型来自鸿蒙端），本规划只针对 Android / 以及仍可运行 Android 应用的鸿蒙 4 及以前设备；对鸿蒙 NEXT 用户直接用鸿蒙版。
- 渠道：HarmonyOS 4 及更早的华为设备安装 Android 包时，是否支持“精确闹钟、前台服务”的行为需要真机验证。

### 3.10 番茄钟与前台服务

- 开始番茄钟时启动前台服务（`foregroundServiceType` 使用 `specialUse` 或 `shortService`，Android 14 起必须声明类型，且 `specialUse` 需要在 Play 提交时说明用途；**具体选哪个待确认**），常驻通知显示剩余时间与暂停 / 结束按钮。倒计时基于“结束时间戳”而不是累加，进程被杀后可从本地存储恢复（对应 iOS `PomodoroSession.remaining(at:)` 基于日期）。
- 到点：同时排一个精确闹钟，进程不在时也能出完成通知（修补 iOS 的缺口：iOS 后台 ticker 停止后核心不会自动结束）。
- 应用内的页头 chip、关联行 badge、控制面板见 `ios-pomodoro-global.md`；提前结束确认：专注满 1 分钟才可“提前结束并记录”，否则只能放弃（`canFinishEarly`）。
- 灵动岛没有对应物，常驻通知 + 可选的锁屏小组件替代。

### 3.11 内置 MCP 服务

macOS 版在 `127.0.0.1:42682` 起 MCP HTTP 服务，让本机 Claude Desktop 等 AI 客户端读写便单（35 个工具）。Android 技术上可以：前台服务 + `ServerSocket` / 内嵌 HTTP 服务器。但：（1）手机上的 AI 客户端通常是 App，沙盒里无法连另一个 App 的 127.0.0.1 之外的受限端口策略**待确认**；（2）需要常驻前台服务，耗电且易被杀；（3）暴露本地写权限的安全面（要有访问密钥，`MCPAccessKey` 的做法）。**结论：首版不做**；如果用户确有“手机上的 AI 助手控制便单”场景，更合适的方式是 Android App Actions / Intent 暴露少数动作，或官方 MCP 远程化，由用户决定（Q9）。

### 3.12 推荐汇总

| 维度 | 推荐 |
|---|---|
| 框架 | 原生 Kotlin + Compose + Material 3 |
| 本地库 | Room |
| 网络 | OkHttp + kotlinx.serialization |
| 凭据 | Android Keystore + DataStore |
| 后台同步 | 前台触发 + WorkManager 周期（≥ 15 分钟） |
| 提醒 | `AlarmManager` 精确闹钟 + 通知渠道 + 重启恢复 |
| 番茄钟 | 前台服务 + 常驻通知 + 精确闹钟 |
| 小组件 | Glance |
| 地图 | 高德（GCJ-02），抽象成接口 |
| 平板 | `WindowSizeClass` 两栏，无常驻详情栏 |
| 登录 | 先验证 WebView 拦截回调（A），并行评估 B / C，E 兜底 |
| 跨端一致性 | 语言无关规格 + 黄金用例 |

### 3.13 需要用户拍板的决策点

见 8 节，其中最关键的三项：**登录方案**（取决于官网中转页能否改）、**地图 SDK**（高德 vs 兼顾海外）、**首发渠道与是否依赖 HMS**。

---

## 4. 架构

### 4.1 模块划分

多模块 Gradle 工程（模块名为建议）：

| 模块 | 职责 | 依赖 Android？ |
|---|---|---|
| `core-model` | 数据模型、`LocalDate`/`LocalTime`、`RepeatRule`、`Quadrant`、编码解码（`Codecs`、`FocusCodec`）、重复规则展开、农历 / 节气 / 节假日 | 否（纯 Kotlin） |
| `core-logic` | 视图过滤（侧栏项、角标）、快速添加解析、象限规则、统计算法、冲突检测、提醒规划、番茄钟状态 | 否（纯 Kotlin） |
| `core-sync` | 云协议客户端、重试策略、`SyncEngine`、`Outbox`、冲突合并 | 否（OkHttp 作为接口注入） |
| `core-auth` | OAuth（PKCE）、令牌提供者、续期、凭据存储接口 | 否 + Android 实现在 `data` |
| `data` | Room 数据库与 DAO、`DataSnapshot` 的构建、凭据 Keystore 实现、WorkManager 任务 | 是 |
| `platform` | 通知、闹钟、前台服务、系统日历、小组件数据发布、App Shortcuts | 是 |
| `ui-theme` | 暖色主题、`ColorScheme`、形状、排版、玻璃 / 半透明组件、动效 | 是 |
| `ui-components` | 卡片、行、标签、象限格、时光轴、番茄钟圆环等通用组件 | 是 |
| `feature-list`、`feature-calendar`、`feature-quadrant`、`feature-habit`、`feature-pomodoro`、`feature-compose`（添加 / 详情）、`feature-smartadd`、`feature-settings`、`feature-import`、`feature-stats`、`feature-login` | 各页面与 ViewModel | 是 |
| `app` | 导航、依赖注入装配、窗口自适应外壳 | 是 |

### 4.2 状态管理与依赖注入

- 单向数据流：Room 为唯一数据源 → `DataSnapshot`（只读，内存聚合）→ `StateFlow` → Compose。写操作经 `Service`（对应 `BiandanService`）→ 乐观更新本地 → 写 outbox → 同步。与 `AppModel` 一个大对象的 iOS 做法不同，Android 拆成每个 feature 的 `ViewModel`，共享一个 `Repository`。
- 依赖注入：Hilt 或 Koin。推荐 **Hilt**（官方、与 WorkManager / ViewModel / Compose 集成好）；缺点是编译慢，可接受。纯 Kotlin 模块不依赖 DI 框架，用构造函数注入。
- 时间与时区：所有“今天”的判断经一个可注入的 `Clock`，便于测试（iOS 里大量 `today:` 参数就是这个目的）。云端日期时刻按设备本地日历、不带时区偏移（`data-model.md`）。

### 4.3 Swift 到 Android 的对应表

| iOS / macOS 源（`BiandanMac/Sources/BiandanMac` 或 `iOS/Sources`） | Android 模块 |
|---|---|
| `Core/Models.swift`、`Core/Codecs.swift`、`Core/FocusCodec.swift`、`Core/JSONValue.swift`、`Core/LocalDate.swift`、`Core/BusinessID.swift` | `core-model` |
| `Core/Recurrence.swift`、`Core/LunarCalendar.swift`、`Sync/HolidayUpdater.swift`、`iOS/Sources/IOSHelpers.swift` 内的 `SolarTerm`（仅 iOS 目录，节气） | `core-model` |
| `Cloud/SyncAPIClient.swift`、`HTTPTransport.swift`、`RetryPolicy.swift`、`SyncDiagnostics.swift` | `core-sync` |
| `Sync/SyncEngine.swift`、`Outbox.swift`、`ConflictMerge.swift`、`SyncThrottle.swift`、`BiandanService*.swift` | `core-sync`（命令）+ `data`（持久化） |
| `Auth/OAuthFlow.swift`、`TokenProvider.swift`、`RenewalStatus.swift`、`LoginProgress.swift` | `core-auth` + `feature-login` |
| `Store/LocalStore.swift`、`DataSnapshot.swift`、`DataSnapshot+Optimistic.swift` | `data` |
| `App/QuickAddParser.swift`、`QuickAddAI.swift`、`Capture/SentenceScheduleParser.swift`、`ScheduleCategorizer.swift`、`ScheduleExtractor.swift`、`AIScheduleExtractor.swift`、`DecisionGate.swift`、`PriorityCue.swift` | `core-logic`（解析）+ `feature-smartadd` |
| `App/ReminderPolicy.swift`、`ReminderScheduler.swift`（`ReminderPlanner`）、`ReminderActions.swift` | `core-logic`（规划）+ `platform`（闹钟 / 通知） |
| `App/PomodoroTimer.swift`、`iOS/Sources/IOSPomodoroState.swift`、`IOSPomodoroViews.swift` | `core-logic` + `platform`（前台服务）+ `feature-pomodoro` |
| `App/HabitStats.swift`、`TodayProgress.swift`、`Stats.swift`、`ScheduleConflict.swift`、`OverdueFilter.swift` | `core-logic` |
| `App/AppModel.swift`（`SidebarItem`、`OccurrenceQuery`）、`iOS/Sources/IOSDrawerModel.swift` | `core-logic` |
| `Import/*` | `core-logic`（ICS / CalDAV 解析）+ `feature-import` + `platform`（CalendarContract） |
| `Widget/WidgetShared.swift`、`WidgetPublisher.swift` | `platform`（Glance 数据） |
| `Widget/BiandanIntents.swift`、`App/SpotlightIndex.swift` | `platform`（Shortcuts） |
| `iOS/Sources/IOSTheme.swift`、`App/Theme.swift`、`ThemeKit.swift` | `ui-theme` |
| `iOS/Sources/IOSListPage.swift`、`IOSOccurrenceViews.swift`、`IOSCategoryTag.swift`、`IOSCardGrid.swift` | `feature-list` + `ui-components` |
| `iOS/Sources/IOSCalendarPage.swift`、`IOSCalendarAggregate.swift` | `feature-calendar` |
| `iOS/Sources/IOSQuadrantPage.swift`、`IOSQuadrantDrop.swift` | `feature-quadrant` |
| `iOS/Sources/IOSHabitPage.swift`、`IOSFocusPage.swift` | `feature-habit`、`feature-pomodoro` |
| `iOS/Sources/IOSComposeSheet.swift`、`IOSTaskDetail.swift`、`IOSTaskDraft.swift`、`IOSTaskWriter.swift`、`IOSFormParts.swift`、`IOSLocationPicker.swift`、`IOSPlaceRecognizer.swift` | `feature-compose` |
| `iOS/Sources/IOSSmartAddView.swift`、`IOSSmartAddEngine.swift` | `feature-smartadd` |
| `iOS/Sources/IOSQuickActions.swift`、`IOSQuickActionViews.swift` | `feature-list`（共用组件） |
| `iOS/Sources/IOSSettingsView.swift`、`IOSSettingsRows.swift`、`IOSSettingsSheets.swift`、`IOSTestNotification.swift` | `feature-settings` |
| `iOS/Sources/IOSTimelineCard.swift`、`IOSTimelinePrefs.swift` | `ui-components` |
| `iOS/Sources/IOSLayoutMode.swift`、`IOSPadShell.swift`、`IOSPadSidebar.swift`、`IOSGridLayout.swift`、`IOSPresentationState.swift` | `app`（自适应外壳） |
| `iOS/Sources/IOSRootView.swift`、`BiandanIOSApp.swift`、`IOSDrawer.swift` | `app` |
| `iOS/Sources/IOSDemoData.swift`（演示数据 + 环境变量预设） | Android 可建 `demo` flavor，用同样的演示数据生成截图（建议，**待决策**） |
| `MCP/*`、`Capture/ScreenTextCapture.swift`、`FloatingBall.swift`、`GlobalHotKey.swift`、`MenuBarAgenda.swift`、`AppUpdater.swift` | 不迁移 |

### 4.4 建议先写成语言无关规格的内容

这些逻辑最容易在三端出现细微差异，且已经有 Swift 实现和测试可作“事实标准”。建议在 `docs/android` **之外**（例如新建 `docs/spec/`，**位置待用户确认**）由后续步骤产出规格，每份规格附输入 / 输出用例，并把用例导出为 JSON 供 Android 和 Swift 同时跑：

1. **云同步协议**：认证头、翻页、重试、`baseversion` 并发、四表拉取顺序与事务语义、outbox 重放。基础：`docs/developers/cloud-access.md`、`Cloud/*`、`Sync/*`。
2. **字段编码**：`taskContent`、`loopUnit`、`loopDate`、`FocusCodec`。基础：`docs/developers/data-model.md`、`Core/Codecs.swift`。
3. **重复规则展开**：`Recurrence.windows`、节假日补班、农历、周起始。基础：`Core/Recurrence.swift` + `RecurrenceDiffTests`。
4. **快速添加解析**：`QuickAddParser` 的语法（日期词、时刻、重复词、`@分类`、`#重要/#紧急`）。基础：`QuickAddParsingTests`、`QuickAddTests`。
5. **视图与象限过滤规则**：每个 `SidebarItem` 的筛选与角标（`activePending` 等）、象限范围、逾期定义。基础：`AppModel.swift`、`DataSnapshot.swift`、`IOSDrawerModel.swift`。
6. **统计算法**：范围、分桶（>30 天按周）、到期数 / 完成数口径。基础：`App/Stats.swift`、`StatsTests`。
7. **提醒规划**：默认提醒时刻、追加提醒链、改期时提醒平移、补提醒。基础：`ReminderPolicy`、`ReminderScheduler`、`ReminderTests`。
8. **导入同步周期**：`ImportSyncPeriod` 编码（0 / -1 / n）与 `ImportSchedule`。基础：`Import/ImportPeriod.swift`、`ImportPeriodTests`。
9. **登录 / 续期状态机**：令牌失效、`reauthorization_required`、429 / 503 处理。基础：`Auth/*`、`RenewalTests`。

另一个事实：`Tools/gen_golden.py` 的用法是 `python3 Tools/gen_golden.py [path/to/biandan-mcp-preview-*-python.zip]`，即黄金用例由**仓库之外的 Python 发布包**生成，生成结果 `golden.json` 已提交。Android 可以直接复用 `golden.json`；要扩充用例就需要拿到那个 Python 包（见 8 节 Q15）。

---

## 5. 分阶段里程碑

人周估算基于以下**假设**：1 名有 Compose 与 Android 后台经验的开发者全职；设计师按需配合，不计入；每周 5 个工作日；已有 macOS / iOS 源码与测试可读；不含应用商店审核等待时间；阶段间有约 10–15% 的联调与返工缓冲已计入区间。多人并行可缩短日历时间，不会等比缩短人周。

### 阶段 0：技术预研（约 2–3 人周）

| 项 | 内容 |
|---|---|
| 范围 | ① OAuth：验证 WebView 拦截（A）、Custom Tabs + 回环（B）、App Link（C）三条路径在真机（至少华为、小米、Pixel）上的可行性，确认回调 code 位置；② 云协议：用测试账号走通 `about`、列表、创建 / 更新 / 删除，对照 `golden.json` 验证编码；③ 地图：高德 SDK 的坐标与 iOS 的对比、隐私合规接入成本；④ 精确闹钟：国产机上 `setExactAndAllowWhileIdle` 实测；⑤ 四象限拖动与菜单冲突的原型 |
| 产出 | 预研报告（每项结论 + 数据）；最小可运行原型（不进主工程）；决策点 Q1、Q2、Q4 的建议答案 |
| 验收 | 能用测试账号在真机上完成登录 → 拉取四张表 → 创建一条待办并在 macOS / iOS 上看到；至少 3 个品牌真机上到点提醒准时（或明确不准的原因）；地点坐标对比结果写入报告 |

### 阶段 1：MVP（约 10–14 人周）

| 项 | 内容 |
|---|---|
| 范围 | 见 1.2 的 MVP 行。含：工程骨架与主题；`core-model`、`core-sync`、`data`；登录与续期；同步（拉取 + 写入 + outbox）；清单 / 日历 / 四象限 / 添加 / 编辑 / 详情；到点通知与测试通知；设置；手机与平板基础两栏 |
| 产出 | 内测包；`core-*` 模块的单元测试（含黄金用例）；与 iOS 的双端一致性检查清单 |
| 验收 | ① 黄金用例（重复展开、编码）全部通过；② 测试账号上增删改完成、改期、重复任务的“只改这一次”与 macOS 一致；③ 断网创建后联网自动重放且不重复；④ 重启手机后 24 小时内的提醒仍准时；⑤ 401 / 429 / 503 的提示符合 `cloud-access.md`；⑥ 崩溃率与基础性能指标（冷启动、列表滚动）达到约定阈值（阈值**待团队确定**） |

### 阶段 2：对齐 iOS（约 8–12 人周）

| 项 | 内容 |
|---|---|
| 范围 | 打卡；番茄钟（前台服务 + 全局 chip + 关联 badge）；本机规则快速添加 + 智能添加（规则 + AI + 决策）；时光轴；抽屉全部视图与冲突；地点（高德）与地点提醒；快捷操作面板与左右滑；完整的平板与折叠屏适配；本地备份导出 |
| 产出 | 公测包；UI 对照报告（逐页与 `ui-reference` 对照） |
| 验收 | 每页与参考截图逐项对照，差异记录在案；番茄钟被杀后恢复、到点出通知；智能添加在无 Key / 有 Key / 开决策三种配置下行为正确；AI 密钥不进日志与备份 |

### 阶段 3：补齐 macOS 与生态（约 6–10 人周）

| 项 | 内容 |
|---|---|
| 范围 | 导入日程（CalDAV、URL 订阅、系统日历、.ics，每来源同步周期）；统计；Glance 小组件；App Shortcuts；键盘快捷键；分享菜单接收文字（评估）；平行视界 / 折叠屏半折叠打磨 |
| 前置 | iOS 的导入与统计迁移完成并出文档（`ios-import-and-stats.md`），Android 以其最终形态为准 |
| 验收 | 导入的来源在重启与低电量下按各自周期同步；一次性来源只同步一次；统计与 macOS 在同一数据上数值一致 |

**总计粗估 26–39 人周（约 6–9 个月单人）**，不含登录方案 C / D 需要官网或服务端配合的等待时间。估算不确定性最大的是：阶段 0 的登录结论、重复规则一致性（高）、国产 ROM 提醒稳定性、导入日程的 CalDAV 兼容性。

### 5.5 测试策略

- **单元测试**：`core-*` 纯 Kotlin 模块 JVM 测试，复用 `golden.json` 与现有 Swift 测试用例的输入输出（先整理成 JSON，见 4.4）。目标：规格里的每条规则有用例。
- **数据库**：Room 迁移测试；同步事务测试（四表全部成功才落库）。
- **Compose UI 测试**：`createComposeRule`，覆盖添加 → 保存、象限拖动、日历日面板、设置开关。
- **截图对比测试**：Paparazzi 或 Roborazzi，对关键页面在手机 / 平板 / 暗色（若支持）下生成基线，与 [ui-reference](ui-reference/INDEX.md) 做人工对照而不是像素对比（两端字体与渲染不同）。
- **真机矩阵**：华为、小米、OPPO / vivo、Pixel 各至少一台，覆盖提醒与前台服务；Android 12 / 13 / 14 / 15 各一。
- **云端安全**：只用隔离测试账号；任何写测试先在测试账号跑；日志脱敏测试（令牌不出现在日志）。

### 5.6 发布策略

- 渠道优先级：**华为应用市场（AppGallery）**（用户群与华为账号一致）→ 小米 / OPPO / vivo / 应用宝 → Google Play（面向海外与 GMS 设备）。各渠道要求不同：隐私政策、权限用途说明、实名主体、软著 / ICP 备案等，**具体清单待确认**；国内渠道普遍要求隐私合规自查（SDK 初始化前征得同意）。
- 版本：内测（Firebase App Distribution 或蒲公英，**待选**）→ 灰度 → 全量。
- 签名：每个渠道使用同一个签名密钥由用户保管（丢失无法更新），**密钥保管责任待确认**。
- 权限最小化：精确闹钟、前台服务类型、通知、位置（仅用于地图选点，不做持续定位）、日历读取（仅导入功能）在 Play Console 与各家商店需要逐项说明用途。

---

## 6. 风险与未知

| 风险 | 说明 | 缓解 |
|---|---|---|
| 云协议逆向与稳定性 | 同步接口 `driveapis.cloud.huawei.com.cn/sync/v1/rongqi` 是便单客户端已验证的行为，并非官方对第三方公开的 API；`x-hw-app-version` 是固定字符串；华为若调整会同时影响所有端 | 协议集中在 `core-sync` 一个模块；加连通性自检（对应 `check()`）与诊断日志；协议变更时三端同时受影响，需约定联络机制；上线前用测试账号回归 |
| OAuth 回调 | 见 2.1，三条路径都依赖外部（官网中转页、系统浏览器行为、华为授权页对 WebView 的限制） | 阶段 0 先验证；E 粘贴回调始终保留 |
| 续期服务依赖 | 便单续期服务（`auth.biandangroup.com`）只认便单网页版客户端；Client Secret 由服务持有 | 复用同一客户端，不自行换客户端；设备凭据到期、`403`、`429` 的处理沿用文档 |
| 后台限制 | 国产 ROM 杀后台导致提醒与番茄钟失效 | 保活向导 + 精确闹钟 + 前台服务；对不可靠的机型在设置页如实说明 |
| 精确闹钟政策 | `SCHEDULE_EXACT_ALARM` 在 Android 14 起默认被拒，`USE_EXACT_ALARM` 限定用途；Play 审核 | 阶段 0 确认可行；降级方案可用 |
| 权限与隐私合规 | 通知、位置、日历、精确闹钟；国内商店要求隐私政策与首次启动同意；高德等 SDK 的合规初始化 | 权限按用到再请求；写隐私政策；SDK 清单随版本维护 |
| AI 密钥与隐私披露 | 智能添加会把用户文字发送到所选主机（默认 `api.deepseek.com`）；启用决策模型时还发到阿里云百炼 DashScope（`DecisionGate`）；iOS 界面已有联网说明 | Android 复制同样的披露文案；密钥存 Keystore，不进备份与日志；默认关闭 AI；隐私政策里写明第三方处理 |
| 双端数据一致性 | 重复规则、农历、节假日补班、周起始、提醒平移、并发写入（`baseversion` 冲突）任何一处不同都会让 Android 与 macOS/iOS 显示不一致，甚至写坏云端 | 规格 + 黄金用例；MVP 前期对写操作加“只读保护开关”和隔离测试账号；保留原始 `raw_attributes` 无损回写；云端冲突（409）先读回再合并（`ConflictMerge`） |
| 节假日 / 农历范围 | `LunarCalendar` 仅 2024–2027；节假日来自 GitHub 上的 `holiday-cn` 数据，国内网络下的可用性**待确认** | 先对齐现状；数据源可用性在阶段 1 验证 |
| 导入日程复杂度 | CalDAV / ICS 兼容性问题多 | 放阶段 3，复用 macOS 的测试 ICS 用例（`ICSImportTests`、`CalDAVTests`） |
| iOS 侧尚未完成项 | 导入与统计正在迁移；iOS 的 OAuth 路径、`IOSTaskWriting` 等可能再变 | 规划以当前分支状态为准，阶段 3 前再核对 |
| 团队与人力 | 估算假设单人全职 | 见 5 节假设 |

---

## 7. UI 设计迁移指南

参考：[ui-reference/INDEX.md](ui-reference/INDEX.md)、`BiandanMac/DESIGN.md`（macOS 主题规范）、`iOS/Sources/IOSTheme.swift`、`App/Theme.swift`。

### 7.1 视觉语言映射

| iOS 视觉元素 | 来源值 | Material 3 / Android 映射建议 |
|---|---|---|
| 暖色渐变背景 | `IOSColors.backgroundTop #FFF6E3` → `backgroundBottom #F7EEDD` | 根 `Box` 垂直渐变背景；`Scaffold(containerColor = Transparent)`；M3 `surface` 取近似色 |
| 页面底色（macOS） | `Theme.background #F4EFE3`、面板 `#FBF8F1`、卡片 `#FFFDF8`、描边 `#E6DFCF` | 自定义 `ColorScheme`：`background / surface / surfaceContainer / outlineVariant` 逐一对应 |
| 强调色 | macOS `Theme.accent #F5B800`；iOS 选中橙 `IOSColors.selectedOrange #FF8A1F`（`IOSTheme.swift`）。用户描述的“橙黄 #F5A800 一类”在源码中**没有这个确切值**，应以这两个值为准，**待确认**取哪个作 `primary` | 主按钮、开关、选中 tab 用 `primary`；选中 tab / FAB 用 `#FF8A1F`；两色关系需设计确认 |
| 危险色 | `Theme.overdue #D93025` | `error` |
| 华为登录红 | `Theme.huawei #CE0E2D` | 仅用于登录按钮 |
| 象限色 | 红 `#E5483A`、黄 `#E9BC12`、蓝 `#4BA9E0`、绿 `#5DB65A` | 自定义扩展色（`Quadrant.tint/fill/title`），不要塞进 M3 动态色 |
| AI 彩色圆环 | `IOSColors.ring`（`#FF5E7E #FFB020 #4BD08B #3AA0FF #A56BFF`）渐变 | `Brush.sweepGradient` 绘制，点击打开智能添加 |
| 动态取色 | iOS 无 | **不使用 Material You 动态取色作为主色**（会破坏品牌色与象限色）；可提供“跟随系统”选项但默认关，**待决策** |
| 圆角 | 卡片 10–18，大块 14，按钮 8 | M3 `Shapes`：small 8 / medium 14 / large 18 |
| 字体 | iOS 用系统字体；标题 heavy 粗体 | 使用系统 Roboto / 厂商字体，标题 `FontWeight.ExtraBold`；不要自带字体（包体与授权） |

### 7.2 毛玻璃的取舍

iOS 26 用 `glassEffect`，更低版本用 `.ultraThinMaterial`。Android 没有同款：

1. **默认方案（所有设备）**：半透明 `Surface`（`surface.copy(alpha = 0.85f)`）+ 0.5dp 白色描边 + 轻阴影。观感接近且无性能风险。
2. **增强方案（Android 12 / API 31+）**：`Modifier.blur()` 只对其**子内容**模糊，不是“背后的内容模糊”；要得到真正的背景模糊需要在自己的渲染层里对背景内容 `graphicsLayer` + `RenderEffect.createBlurEffect`，或用 `Haze` 这类第三方库（**待评估**其维护状态与性能）。仅在高端设备且“动画与效果”开关打开时启用。
3. **降级**：API < 31、低内存设备、省电模式、系统“移除动画”开启时使用方案 1。
4. **悬浮胶囊底栏下方的内容透出**（iOS 曾经的 bug）：Android 底栏应使用不透明背景色或让列表留出底栏高度的 `contentPadding`，不要让列表从半透明栏下透出（见 `ios-fixes-and-smart-add.md` 第 1 节：最终方案是页面在底栏上沿结束）。

### 7.3 导航与手势差异

| 项 | iOS | Android 建议 |
|---|---|---|
| 主导航 | 悬浮胶囊标签栏，5 个标签：清单 / 日历 / 四象限 / 打卡 / 番茄钟 | **手机用 M3 `NavigationBar`（底部导航）**，5 项，选中指示器用橙色；不做悬浮胶囊（容易与系统手势条冲突，且 Android 用户对底栏有稳定预期）。如果设计坚持品牌感，可做“带圆角的浮起 NavigationBar”，但内容区仍需在其上沿结束 |
| 平板 | 侧栏 + 全宽内容 | `NavigationRail`（Medium）/ 常驻 `PermanentNavigationDrawer`（Expanded） |
| 抽屉 | 左上角菜单打开，宽约 80% | `ModalNavigationDrawer`，边缘滑动打开；与系统返回手势区域冲突时（Android 10+ 手势导航左右边缘返回）需在预研中验证：边缘抽屉与返回手势的优先级是 Android 常见坑，建议除了边缘滑动再提供菜单按钮 |
| 返回 | 侧滑返回 | **预测性返回**（Android 13+ `enableOnBackInvokedCallback`，Android 14+ 动画）：sheet、详情、抽屉都接入 `BackHandler` / `PredictiveBackHandler`；有未保存修改时拦截并确认（对应 iOS 的 `interactiveDismissDisabled`） |
| 半屏弹层 | `presentationDetents([.medium, .large])` | `ModalBottomSheet`（`skipPartiallyExpanded = false`） |
| 长按菜单 | `.contextMenu` | 长按 `DropdownMenu`；四象限里“长按 = 菜单、长按后移动 = 拖动”要实测区分 |
| 左 / 右滑 | `swipeActions` | `SwipeToDismissBox`；删除不允许整行滑到底；右滑完成可以整行滑到底 |
| 下拉刷新 | 有 | `PullToRefreshBox` |
| FAB | 橙色圆形 `+` | M3 `FloatingActionButton`，位置避开底部导航与日面板 |
| 顶部 | 大标题 + AI 彩环 + 头像 | `LargeTopAppBar` 滚动折叠；AI 彩环与番茄钟 chip 放 actions |
| 状态栏与边到边 | - | `enableEdgeToEdge()`，处理 `WindowInsets`（Android 15 强制边到边） |

### 7.4 触感与动效

- 触感：iOS 用 `UIImpactFeedbackGenerator`。Android 用 `HapticFeedback`（Compose `LocalHapticFeedback`），常量用 `TextHandleMove / LongPress / Confirm / Reject`（API 30+ 的 `CONFIRM` / `REJECT` 可用，低版本回退）。用在：拖动目标变化、拖放成功、番茄钟开始（中等力度）与结束（成功）。设置里提供“触感反馈”开关。**不同厂商马达差异大，需真机调**。
- 动效：参照 iOS 悬停放大（1.0 → 约 1.02）与描边加粗（3.5dp）作为拖放目标高亮；折叠展开用 `animateContentSize`；共享元素转场（卡片到详情）可选。遵循系统“移除动画”（`Settings.Global.ANIMATOR_DURATION_SCALE` 为 0 时关闭装饰动画）。
- 暗色模式：iOS 文档没有暗色主题的描述（**待确认**是否存在）；Android 首版建议只做浅色，暗色放后续，避免暖色品牌被系统强制反色。需要 `android:forceDarkAllowed="false"`。

---

## 8. 待用户确认的问题清单

下面是需要你决定或确认的事项，按影响从大到小排序。

**决策类**

1. **登录方案**：同意先预研 WebView 拦截（A）、并评估 Custom Tabs + 回环（B）与 App Link（C）吗？官网中转页（`https://www.biandangroup.com/#/biandan_online`）你们能改吗（能否让它跳转到 `biandan://` 或 App Link）？是否接受华为 Account Kit（D，需要续期服务改造）？
2. **iOS 当前登录实际可用的路径**是什么（`ASWebAuthenticationSession` 回调真的能成功，还是只能靠粘贴回调链接）？这决定 Android 可以参考哪一种。
3. **技术栈**：确认采用原生 Kotlin + Compose，而不是 Flutter / KMP。
4. **地图**：高德（国内为主）是否可以？是否需要兼顾海外（Google Play 版另做 flavor）？云端地点坐标对海外和鸿蒙端的约定是什么？
5. **渠道与依赖**：首发渠道是华为应用市场吗？是否允许依赖 HMS Core？是否需要在 Google Play 上架？
6. **MVP 范围**：你是否同意 1.2 的划分？（尤其“打卡 / 番茄钟 / 智能添加 / 地点”放阶段 2，是否要提前？）
7. **平板与折叠屏**是否首发就要支持，还是先手机、后平板？
8. **暗色模式**是否需要？iOS 是否有暗色版？
9. **MCP**：手机上是否有“让 AI 助手控制便单”的需求？若无则不做。
10. **导入日程 / 统计**以 iOS 当前正在迁移的最终形态为准，是否同意？

**需要你提供的信息 / 权限**

11. 一个**隔离的华为测试账号**（用于同步写入测试），以及是否允许在其上做破坏性测试。
12. 应用包名、签名密钥保管人、AppGallery Connect / 高德 / Google Play 开发者账号的所属主体。
13. 是否有可对接的服务端开发者（续期服务、官网中转页）。
14. **规格文档放置位置**：4.4 建议的语言无关规格放在哪个目录（建议 `docs/spec/`）？是否同意在 Swift 与 Android 两端共用 `golden.json` 作为一致性测试输入？
15. 黄金用例由仓库外的 Python 发布包生成（见 4.4），Android 侧能否拿到该包用来扩充用例？
16. **颜色**：强调色用 `#F5B800`（macOS）、`#FF8A1F`（iOS 选中）还是你说的 `#F5A800` 一类的另一个值？
17. **隐私政策与合规主体**：谁负责撰写与备案？AI 功能的数据披露文案是否沿用 iOS 现有文案？
18. **国产手机保活**：是否接受“保活向导 + 如实告知不保证”的方案，而不是申请厂商白名单？

**待我后续核对的事项（不需要你回答）**

- `ui-reference/15-import`、`16-stats` 已补截图；`ANDROID_PLAN.md` 2.3 节对应行还要按 `ios-import-and-stats.md` 的最终形态核对。
