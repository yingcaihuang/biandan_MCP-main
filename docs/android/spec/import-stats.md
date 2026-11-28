# 导入日程与统计（M6 FEAT-007）
Swift 来源：`Import/ICSParser.swift`、`ICSImport.swift`、`ImportPeriod.swift`、`ImportStore.swift`（ImportPlanner）、`CalDAVClient.swift`、`ICSSubscription.swift`、`SystemCalendarImport.swift`；`Capture/AIUsage.swift`、`App/AIUsageStats.swift`、`Import/ImportSyncStats.swift`；iOS 版 `IOSImport*`、`IOSStats*`。

## 代码位置
- core：`Ics.kt`（解析）、`IcsImport.kt`（事件映射、计划、指纹、`ImportLink`）、`ImportPeriod.kt`（仅手动 / 一次性 / N 分钟，`ImportSchedule`）、`SystemCalendar.kt`、`UsageStats.kt`、`AiUsageLog.kt`。
- network：`CalendarFeeds.kt`（URL 订阅）、`CalDavClient.kt`。
- data：`ImportSyncer.kt`（唯一的写入路径，经 `DataSource`，所以受 `WriteGuard` 约束）。
- app：`importer/AppImportFeed.kt`、`ui/ImportPages.kt`、`ui/StatsPage.kt`，`Session` 里的调度。

## 每个来源单独的同步周期
`import_source.syncIntervalMinutes` 存编码：0 仅手动，-1 一次性，N 分钟。未知编码当作「跟随默认」。一次性来源首次成功后即「已完成」（`lastSyncAt != null`），首次失败会在下次补同步时重试。添加向导里周期是最后一步，文件没有周期。没有改 Room 表结构（仍是 v3）。

## 调度
- 前台：`Session.onResume` 每分钟最多一次调用 `syncDueImports()`，按各来源周期补同步。
- 后台：WorkManager 周期任务 `biandan-import`，系统下限 15 分钟，且可能被推迟；所以 15 / 30 分钟的周期只在 App 打开时才准，后台只是尽力而为。「自动同步」开关关闭后两者都不跑。

## 写入安全
导入新建的是便单任务，必须走 `DataSource`。真实库在 `allowCloudWrites` 关闭时：向导 / 编辑 / 立即同步直接提示「只读模式，未修改任何数据」，后台补同步静默跳过；`ImportSyncer.sync` 自己也会收到 `ReadOnlyModeException`，什么都不写，只在日志里记一行失败。演示库正常写本机。测试只用内存假数据源和 loopback MockWebServer。

## 与 Swift 的差异
- 对应关系存在 `import_item`：`contentHash` 列里打包 `指纹|开始日|已放弃`（`ImportLink.packed`），避免再改表。
- 没有失败退避计数和自动暂停（Swift 的 `failures/retryAt/autoPaused`）；失败只写日志，下一次补同步照常重试。
- 系统日历用 `CalendarContract.Instances`，每次发生都按次导入（key 为 `事件id#日期`，上限 500 条），没有把规则重复折回重复任务。
- 导入同步统计没有用时和触发方式（日志表没有这两列）。
- 统计页没有「AI 决策」：Android 还没有决策模型调用，没有可记录的数据。
- 导入新建的重复任务，结束日期按 `QuickAddParser.seriesEnd`（天 1 年、月 2 年、年 10 年）。
- 修了一个旧问题：App 里新建分类的 id 是 16 位，`TaskPlanner.plan` 的分类值原来是 Int，往新分类里加任务会报「分类无效」；改为 Long。

## 统计
图表用 Compose Canvas 自绘（堆叠柱，点柱子看数值，横向占比条）。不用 Vico：少一个依赖、APK 更小，这里只需要柱状和占比两种图。AI 调用由 `AiRunner` 包装层记录到 `noBackupFilesDir/ai-usage.json`（上限 5000 条，只有次数、用时、token、已脱敏的错误，没有请求文字、回复和密钥）。CSV 通过 FileProvider 和系统分享面板导出。

## 未验证
- 没有连真实 CalDAV / 订阅服务，也没有在真机上试系统日历权限和 `CalendarContract`（只在模拟器上看了页面）。
- 截图里的来源和统计数字是调试版演示数据（`Session.seedDemoImports`、`BiandanApp` 里的合成 AI 记录）。
- 写入真实云端的导入没有测，开关保持默认关闭。
