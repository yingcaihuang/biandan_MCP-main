# iOS / iPadOS：导入日程与统计
分支 `feature/ios-ipados`。核心数据模型与 macOS 相同（任务 1 已做）：`ImportSource.period`（`ImportSyncPeriod`：仅手动 / 一次性 / 每 N 分钟）、`completedAt`，表 `import_source` 的 `sync_period`、`completed_at` 列（迁移 `v4-import-period`，旧来源 `period == nil` 跟随「新来源默认周期」，不会因打开编辑页被转换）。iOS 没有新表。
截图：`screenshots/ios-import-stats/`（`BIANDAN_IOS_DEMO=1`，Debug 示例来源只在内存，不写库、不进钥匙串、不联网）。

## 入口
设置 →「数据与同步」→「导入日程」（账号与云同步之后）。取代原来的「联动系统日历」行，系统日历成为导入页里的一种来源。

## 功能
- 添加：URL 订阅、CalDAV、系统日历（EventKit）、ICS 文件。向导是半屏 sheet（iPad 为 form sheet），周期在最后一步用列表选（`IOSImportPeriodList`）。
- 已导入列表：每项显示自己的同步周期、分类、上次同步、失败原因、「已完成 / 已暂停」标签、写入进度；右侧「…」菜单：立即同步、编辑、同步日志、移除（确认）；长按也有菜单。
- 编辑：名称、分类（可移动已导入任务）、自动同步开关、周期、地址、CalDAV 用户名与密码（留空不改）。
- 同步日志：全部或单个来源，可清空、分享文本（日志本来就不含密码和订阅地址）。
- 默认周期、同步异常通知开关。
- 密码只进 `CalDAVKeychain`（`AfterFirstUnlockThisDeviceOnly`），不写日志和提示；向导和编辑页消失时清空密码状态。

## 来源类型映射
| 类型 | iOS | 说明 |
|---|---|---|
| URL 订阅 | 做 | 网络请求，共享 `ICSSubscription` |
| CalDAV | 做 | 共享 `CalDAVClient`，凭据在钥匙串 |
| 邮箱账户（macOS 文案） | 做，iOS 叫「系统日历」 | 底层是 EventKit，读 iOS「设置 → 日历 → 账户」里的日历；`project.yml` 已有日历权限文案。共享的 `Kind.title` 仍是「邮箱账户」，macOS 不变 |
| .ics 文件 | 做 | `fileImporter` + security-scoped 访问，一次性，预览后写入 |
| 内置 MCP | 不做 | 与本任务无关，见 macos-only-features.md |

## 调度规则
- 每个来源有自己的周期（`ImportSchedule.isDue`）；一次性只在首次导入失败后重试；仅手动不自动同步。
- 前台：App 已登录时共享的 60 秒循环照常运行；`scenePhase == .active` 时额外调用 `syncDueImportSources()`，按各来源周期补同步（离开 3 小时、周期 1 小时的来源回来就同步）。示例数据模式跳过。
- 后台：**不做 `BGAppRefreshTask`**。系统决定执行时间，常常间隔数小时，兑现不了 15/30 分钟的周期；后台只有约 30 秒，且需要无界面地完成登录令牌刷新、本地队列和导入队列；需要在 Info.plist 加 `BGTaskSchedulerPermittedIdentifiers` 与 `UIBackgroundModes: fetch`，无法在模拟器和无真实账号时验证。因此没有加这些键。界面文案：「iOS 在 App 打开时按各来源周期补同步」。

## 代码
新增 `IOSImportModel`（纯逻辑：向导步骤、校验、来源行文字）、`IOSImportHubView`、`IOSImportAddSheet`、`IOSImportEditSheet`（含日志与预览）。改动：`IOSSettingsRows/View`、`BiandanIOSApp`、`IOSDemoData`（Debug）。移除 `IOSSystemCalendarWrapper`（缩放 macOS 表单的做法）。
演示预设：`BIANDAN_IOS_SHEET=settings-import | settings-import-add | settings-import-log`。

## 未验证项
- simctl 不能点按：添加向导的输入、连接、菜单操作、文件选择器、系统日历授权没有交互验证；真实 CalDAV、URL 订阅、EventKit 数据没有测试（无真实账号）。
- 前台补同步由 `ImportSchedule.dueSources` 的单元测试覆盖，`scenePhase` 触发本身未在真机验证。
- 历史同步时间在非中文区域格式会显示英文日期（共享 `importTimeText` 的格式）。
- 后台 `BGAppRefreshTask` 未做（见上）。

# 统计（iOS / iPadOS）
入口：设置 →「数据与同步」→「统计」（导入日程之后），整页 sheet（iPad 为 form sheet）。顶部两个分段控件选主题（任务 / AI 识别 / AI 决策 / 导入同步）和范围（近 7 / 30 / 90 天，`StatsRange`）；手机一列卡片，内容宽度 ≥ 640 的 iPad 两列。图表用 Swift Charts（部署目标 iOS 17），点柱子在图上方显示该天数值（`chartXSelection`）。截图：`screenshots/ios-import-stats/{iphone,ipad}-stats.png`、`*-stats-ai.png`。
## macOS 统计清单（按源码搜索得出）
搜索范围：`Sources/BiandanMac` 中的 `Stats`、`Usage`、`Summary`、`周报`、`复盘`。
| 统计 | 共享核心（已编入 iOS） | iOS 数据来源 | 结论 |
|---|---|---|---|
| 任务：完成数、按期完成率、当前逾期、日均完成、完成趋势、象限分布、分类分布（`StatsCalculator`） | 是 | 同步下来的 `DataSnapshot` | 做 |
| 专注：次数、时长、专注趋势（同上，`snapshot.focus`） | 是 | 云端同步的专注记录，iOS 番茄钟也会写入 | 做 |
| AI 识别用量：次数、成功率、用时、token、预估费用、识别日程数、模型与触发方式占比、趋势（`AIUsageStats`、`AIUsageLog`） | 是 | 本机 `ai-usage.json`，iOS 智能添加经共享识别器写入 | 做；只含本机用量，不含 Mac 上的 |
| AI 识别 CSV 导出（Mac 用 `NSSavePanel`） | `AIUsageLog.csv()` 可用 | 同上 | 改为 `ShareLink` 分享 CSV 文本 |
| AI 决策：判断数、拦下率、误拦率、省下费用、平均判断用时、趋势、结果占比（`DecisionStats`、`DecisionLog`） | 是 | 本机 `decision-usage.json` | 做精简版 |
| AI 决策的明细分布（概率、清晰度、用时分档、时段、内容类型、状态、灵敏度、决策模型、错误等 10 多张表） | 是 | 同上 | 不做：手机上放不下，保留在 Mac |
| AI 用量的趋势指标切换（8 种指标 × 5 种图样式）、P95 / 缓存命中明细、最慢调用、小时分布、用时分档、最近调用列表 | 是 | 同上 | 不做：同上；概览里保留平均用时、P95、token、费用 |
| 导入同步：同步次数、成功率、新增 / 更新 / 移除、平均用时、趋势、来源占比、失败原因（`ImportSyncStats`，表 `import_sync_log`） | 是 | 本机库，iOS 导入日程（本文上半部分）写入 | 做 |
| 导入同步的来源健康表、最近失败列表 | 是 | 同上 | 不做：iOS 在「导入日程 → 同步日志」里看 |
| 习惯统计（`HabitStats`） | 是 | 同步数据 | 不重复：习惯页已显示连续天数和打卡 |
| 今日进度（`TodayProgress`、`TodaySummaryCard`） | 是 | 同步数据 | 不重复：时光轴卡片已显示 |
| 图表悬停提示（`StatsChartHover`，鼠标悬停） | 否（鼠标交互） | - | 不做：iPhone / iPad 没有指针，改用点柱子 |
| 周报 / 复盘 | 源码里不存在（搜索只命中识别规则里的「周报」字样） | - | 没有可迁移的功能 |
| macOS 菜单栏角标、浮窗球 | 否（菜单栏、浮窗仅 macOS） | - | 不做，见 `macos-only-features.md` |
## 实现
`IOSStatsModel`（纯逻辑：主题、数字卡、图表点、占比排序、列数、空状态）、`IOSStatsView`、`IOSStatsCards`。核心 `StatsCalculator` / `AIUsageStats` / `DecisionStats` / `ImportSyncStats` 未改，macOS 不受影响。Debug 示例模式（`BIANDAN_IOS_DEMO=1`）的 AI、决策、同步记录只在内存里（`IOSDemo.statsInput`），不写 `ai-usage.json`。预设：`BIANDAN_IOS_SHEET=settings-stats | settings-stats-ai`。空状态文案与 Mac 一致（「还没有可统计的数据」）。
## 统计部分未验证项
- simctl 不能点按：点柱子显示数值、分段控件切换、`ShareLink` 导出 CSV 没有交互验证；截图只覆盖任务和 AI 识别两页，AI 决策、导入同步页只靠单元测试验证数据，没有截图。
- 示例数据是编造的，没有用真实 DeepSeek 记录或真实导入来源验证数字。
- 统计页每次重绘都会读取 `ai-usage.json` 和同步日志（最多 5000 / 500 条），大数据量下的性能没有测。
- AI 费用按共享的 DeepSeek 价目估算，iOS 上同 Mac。
