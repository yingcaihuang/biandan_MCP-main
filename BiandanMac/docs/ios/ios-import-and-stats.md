# iOS / iPadOS：导入日程（统计部分见后续任务）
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
