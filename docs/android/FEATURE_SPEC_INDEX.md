# 功能规格索引

给 Android 开发者对照实现用：每个功能列出“权威来源”（Swift 源文件、文档、关键算法文件、可当作验收用例的测试）。路径均相对仓库根目录 `/`，已用 `ls` 核对存在。

约定：

- `S/` = `BiandanMac/Sources/BiandanMac/`
- `I/` = `BiandanMac/iOS/Sources/`
- `T/` = `BiandanMac/Tests/BiandanMacTests/`
- `D/` = `BiandanMac/docs/ios/`
- 「规格」列：**需独立规格** = 建议在 `docs/android` 之外写成语言无关规格（见 `ANDROID_PLAN.md` 4.4）；否则写“直接对照源码即可”。
- iOS 的测试目录 `BiandanMac/iOS/Tests/`（`IOSComposeTests`、`IOSQuickActionTests`、`IOSDrawerModelTests`、`IOSSmartAddTests`、`IOSPomodoroTests`、`IOSTimelineTests`、`IOSLayoutModeTests` 等）里的纯逻辑测试同样可作为用例来源。
- 原则：macOS 共享核心（`S/`）是业务规则的权威；`I/` 是触屏交互的权威；两者冲突时，先看对应 `D/` 文档里的说明，仍不清楚就标「待确认」。

## 1. 账号与云端

| 功能 | 权威来源 | 关键算法 / 备注 | 规格 |
|---|---|---|---|
| 华为 OAuth 登录 | `S/Auth/OAuthFlow.swift`（配置 `OAuthConfig`、PKCE、`LoopbackReceiver`、`code(fromCallback:)`）；`I/IOSLoginView.swift`；`S/Auth/AuthCallbackPage.swift`；`docs/developers/cloud-access.md` 第 2 节；`docs/macos/auth-callback-*.html`（回调页样式） | `state` 前缀 `biandan-local-v1.`；PKCE S256；`access_type=offline`；换码 `redirect_uri` 仍填官网地址。iOS 回调路径的最终机制待确认 | **需独立规格**（登录 / 续期状态机） |
| 令牌与续期 | `S/Auth/TokenProvider.swift`、`S/Auth/RenewalStatus.swift`、`S/Auth/LoginProgress.swift`；`T/RenewalTests.swift`、`T/AccountProfileTests.swift` | 合并并发刷新；401 后只重试被拒请求；`reauthorization_required` 清凭据；180 天刷新令牌估算 | 同上 |
| 凭据存储 | `S/Auth/TokenProvider.swift` 中 `CredentialStore`（钥匙串，账号名 `huawei-refresh-<sha256(endpoint)[:24]>`） | Android 用 Keystore，不必同名 | 直接对照 |
| 云协议客户端 | `S/Cloud/SyncAPIClient.swift`、`S/Cloud/HTTPTransport.swift`、`S/Cloud/RetryPolicy.swift`、`S/Cloud/SyncDiagnostics.swift`；`docs/developers/cloud-access.md` 第 3 节 | 头、翻页（页上限 200、游标重复即失败）、`baseversion`、重试（429 全部、503 仅 GET，最多 3 次） | **需独立规格** |
| 数据模型与字段 | `docs/developers/data-model.md`；`S/Core/Models.swift`；`S/Core/Codecs.swift`；`S/Core/FocusCodec.swift`；`S/Core/JSONValue.swift`；`S/Core/BusinessID.swift` | 四表 44 列；业务 ID 用 JS 安全整数范围；`taskContent` / `loopUnit` / `loopDate` 编码 | **需独立规格**（字段编码） |
| 本地库结构 | `S/Store/LocalStore.swift`（`StoreSchema`、`migrator` v1–v4）；`S/Store/DataSnapshot.swift`；`S/Store/DataSnapshot+Optimistic.swift` | 业务主键不加 UNIQUE；`raw_attributes` 无损回写；`outbox`、`sync_meta` | 直接对照 |
| 拉取同步 | `S/Sync/SyncEngine.swift`（拉取顺序 `favorites → Task → showTask → tomato`，事务写入）；`S/Sync/SyncThrottle.swift`；`T/StoreTests.swift`、`T/StoreRecoveryTests.swift` | 任何一张表失败则不改本地 | **需独立规格**（同步协议） |
| 写入与离线队列 | `S/Sync/BiandanService.swift`、`BiandanService+Tasks.swift`、`BiandanService+Recurrence.swift`、`BiandanService+Focus.swift`；`S/Sync/Outbox.swift`；`S/Sync/ConflictMerge.swift`；`S/Sync/BatchConcurrency.swift`；`T/OutboxTests.swift`、`T/OutboxDisplayTests.swift`、`T/EditBaselineTests.swift` | 先读最新版本核对 `baseversion`；创建超时先按业务 ID 核对再决定是否重试；重试复用原业务 ID | **需独立规格** |
| 黄金用例 | `T/Fixtures/golden.json`；`T/GoldenTests.swift`；生成脚本 `Tools/gen_golden.py`（需要仓库外的 Python 发布包） | 跨端一致性输入 | 直接复用 |

## 2. 清单、视图与过滤

| 功能 | 权威来源 | 关键算法 / 备注 | 规格 |
|---|---|---|---|
| 侧栏项目与过滤 | `S/App/AppModel.swift`（`SidebarItem`、`SummaryRange`）；`S/Store/DataSnapshot.swift`（`items(_ query:)`、`counts(today:weekStart:)`）；`I/IOSDrawerModel.swift`；`T/SidebarDropTests.swift`、`T/ListSectionTests.swift`；`D/ios-sidebar-timeline-notify.md` | 角标用 `activePending` / `activeImportant` / `activeCollected` / `completed` / `abandoned` / 冲突数 / `activeList(id3)`（不含逾期） | **需独立规格**（视图过滤规则） |
| 逾期定义 | `S/App/OverdueFilter.swift`；`S/Core/Models.swift`（`isOverdue(today:)`） | | 直接对照 |
| 清单页与卡片 | `I/IOSListPage.swift`、`I/IOSOccurrenceViews.swift`、`I/IOSCategoryTag.swift`、`I/IOSCardGrid.swift`；`D/ios-fixes-and-smart-add.md` 第 2 节 | 在单个分类清单内隐藏分类标签；默认清单名称「未分类」 | 直接对照 |
| 完成 / 放弃 / 恢复 | `S/App/AppModel+Actions.swift`、`S/App/AppModel+ListCompletion.swift`、`S/App/AppModel+Undo.swift`；`T/ReminderActionTests.swift` | iOS 暂无撤销入口（未设置 `undoManager`） | 直接对照 |
| 搜索 | `S/Store/DataSnapshot.swift`（`tasks(matching:listID:)`） | 搜索范围：标题、备注（iOS 占位文案）；其余待确认 | 直接对照 |
| 日程冲突 | `S/App/ScheduleConflict.swift`；`S/App/AppModel+Conflicts.swift`；`S/Views/ConflictListView.swift`、`ConflictBadge.swift`；`T/ConflictTests.swift`、`T/ScheduleConflictTests.swift` | 区间重叠 `start < otherEnd && other < end`；以分钟计 | 直接对照 |
| 批量选择 | `S/App/AppModel+Batch.swift`；`T/BatchUndoTests.swift`、`T/BatchNotifierTests.swift` | iOS 无批量（无修饰键） | 直接对照（不迁移） |

## 3. 日历

| 功能 | 权威来源 | 关键算法 / 备注 | 规格 |
|---|---|---|---|
| iOS 日历页 | `I/IOSCalendarPage.swift`、`I/IOSCalendarAggregate.swift`（按天索引、排序、标题条截断、热度四档 0 / 1 / 2–3 / 4+）；`D/ios-fixes-and-smart-add.md` 第 3 节；iOS 测试 `BiandanMac/iOS/Tests/IOSCalendarAggregateTests.swift` | 月格显示条数 N 由格高决定，超出显示「+k」；格高 ≥ 96pt 才显示农历；筛选「全部 / 待完成 / 已完成 / 仅重要」只作用于月 / 年 | 直接对照 |
| 日历数据与导航 | `S/App/AppModel+Calendar.swift`；`T/CalendarNavigationTests.swift`、`T/CalendarDropTests.swift`；`S/Views/CalendarView.swift`、`S/Views/CalendarYearView.swift`、`S/Views/CalendarDayTimeline.swift`（macOS 形态） | 周起始 `weekStart`（iOS 为周一） | 直接对照 |
| 日视图排布 | `S/App/DayAgendaLayout.swift`；`T/DayAgendaLayoutTests.swift` | | 直接对照 |
| 农历 | `S/Core/LunarCalendar.swift`；`T/CoreTests.swift`（是否含农历用例待确认） | 仅 2024–2027，范围外不显示 | **需独立规格**（日期历法） |
| 节气 | `I/IOSHelpers.swift`（`SolarTerm`，天文近似公式；测试 `BiandanMac/iOS/Tests/IOSHelpersTests.swift`） | 节气日用节气名替代农历日 | **需独立规格** |
| 节假日与补班 | `S/Sync/HolidayUpdater.swift`（数据源 `https://raw.githubusercontent.com/NateScarlet/holiday-cn/master/%d.json`）；`S/App/AppModel+Holidays.swift`；`T/HolidayTests.swift` | 国内网络可用性待确认 | **需独立规格** |
| 日期类型 | `S/Core/LocalDate.swift` | 云端日期无时区偏移，按本地日历 | 直接对照 |

## 4. 四象限

| 功能 | 权威来源 | 关键算法 / 备注 | 规格 |
|---|---|---|---|
| 象限定义与颜色 | `S/Core/Models.swift`（`Quadrant`：`importantUrgent`、`importantNotUrgent`、`notImportantUrgent`、`neither`）；`BiandanMac/DESIGN.md`（四色） | `Quadrant(important:urgent:)` | 直接对照 |
| iOS 四象限页 | `I/IOSQuadrantPage.swift`；`D/ios-fixes-and-smart-add.md` 第 4 节；`D/ios-ipad-redesign.md` 2.5 | 近 3 天范围菜单（`quadrantRange`）；窄象限行只显示分类圆点 | 直接对照 |
| 拖动换象限 | `I/IOSQuadrantDrop.swift`（`resolve`：外部文本 / 未知 id / 同象限返回 nil；载荷 `biandan-occ:<occurrenceID>`）；核心 API `moveToQuadrant(occurrenceID:_:)`（`S/App/AppModel+Actions.swift` 第 199 行）；iOS 测试 `BiandanMac/iOS/Tests/IOSQuadrantDropTests.swift` | 重复任务拖动移动整个任务；用右键菜单代替长按面板以避免与拖动冲突 | 直接对照 |
| 优先级提示 | `S/Capture/PriorityCue.swift`；`T/PriorityCueTests.swift` | 用于智能添加推断象限 | 直接对照 |

## 5. 添加、编辑、详情、重复

| 功能 | 权威来源 | 关键算法 / 备注 | 规格 |
|---|---|---|---|
| 快速添加语法 | `S/App/QuickAddParser.swift`（`parse`、`dateToken`、`repeatToken`、`resolveRepeat`）；`T/QuickAddParsingTests.swift`、`T/QuickAddTests.swift`；`D/ios-compose-edit-settings.md` | 日期、时刻、重复、`@分类`、`#重要/#紧急`；默认结束时刻 `defaultEnd` | **需独立规格** |
| 添加表单与草稿 | `I/IOSComposeSheet.swift`、`I/IOSTaskDraft.swift`（含提醒预设换算 `IOSReminderOffset`）、`I/IOSFormParts.swift`、`I/IOSTaskWriter.swift` | 解析出的值只填入尚未手动改过的控件；创建后再 `updateTask(collected:)` 设收藏 | 直接对照 |
| 详情与保存计划 | `I/IOSTaskDetail.swift`（`IOSEditPlan`）；macOS 对应视图 `S/Views/InspectorEditing.swift`、`S/Views/InspectorView.swift`；iOS 测试 `BiandanMac/iOS/Tests/IOSComposeTests.swift`；`D/ios-compose-edit-settings.md` “已知取舍” | 保存顺序：基本信息 → 清单 → 日程 → 重复 → 目标 → 地点 → 提醒（最后）；合并一步撤销 | **需独立规格**（保存顺序与重复任务改期语义） |
| 重复规则 | `S/Core/Recurrence.swift`（`RepeatRule`、`Recurrence.windows`、`candidates`、`RuleSummary`）；`S/Sync/BiandanService+Recurrence.swift`；`T/RecurrenceDiffTests.swift`；`docs/developers/data-model.md`“loopUnit 和 loopDate 编码” | 展开规则、节假日补班 `chinaMakeup`、周起始、`updateRecurrence` 不能改回「仅一次」 | **需独立规格** |
| 子任务与目标 | `S/Core/Models.swift`（`OccurrenceItem.progress`）；`S/App/AppModel+Actions.swift`（`setSubtask` 第 167 行、`editGoal` 第 378 行）；`S/Sync/BiandanService+Tasks.swift`（`setSubtask` 第 599 行） | | 直接对照 |
| 删除 | `S/Views/NewTaskSheet.swift`（`DeleteTaskSheet`，第 301 行）；`I/IOSRootView.swift` 挂载弹层 | 重复任务在弹窗里选范围 | 直接对照 |
| 撤销 | `S/App/AppModel+Undo.swift` | iOS 未启用 | 直接对照 |

## 6. 提醒与通知

| 功能 | 权威来源 | 关键算法 / 备注 | 规格 |
|---|---|---|---|
| 提醒默认规则 | `S/App/ReminderPolicy.swift`（全天默认 9:00；追加提醒 `[15, 75]` 分钟；`backfill`）；`T/ReminderTests.swift` | | **需独立规格** |
| 提醒规划 | `S/App/ReminderScheduler.swift`（`ReminderPlanner.plan`、`chain`、`missed`）；`S/App/AppModel+Reminders.swift`；`S/App/AppModel+SchedulePush.swift`（仅推送服务，不迁移） | 提醒链（已处理则取消）；错过的提醒补发 | **需独立规格** |
| 通知操作 | `S/App/ReminderActions.swift`；`T/ReminderActionTests.swift`；`I/BiandanIOSApp.swift`（通知点击 / 完成 / 放弃 / 稍后） | | 直接对照 |
| 提示音 | `S/App/ReminderSound.swift`；`T/ReminderSoundTests.swift` | Android 用通知渠道声音，可不迁移合成音 | 直接对照（可裁剪） |
| 测试通知 | `I/IOSTestNotification.swift`（状态 → 步骤纯映射）；`D/ios-sidebar-timeline-notify.md` 第 3 节 | 已授权 / 未询问 / 已拒绝 / 不可用 四分支 | 直接对照 |

## 7. 番茄钟、打卡、统计

| 功能 | 权威来源 | 关键算法 / 备注 | 规格 |
|---|---|---|---|
| 番茄钟会话 | `S/App/PomodoroTimer.swift`（`PomodoroSession`：`remaining(at:)`、`canFinishEarly`（≥ 60 秒）、`phase`、`clock`；预设 `[15, 25, 45, 60]`）；`T/PomodoroTests.swift`、`T/PomodoroPhaseTests.swift`；`S/Core/FocusCodec.swift`；`T/FocusTests.swift` | 基于墙钟；专注记录写入 `tomato` 表（`time` 为毫秒时间戳） | 直接对照 |
| 全局倒计时 chip | `I/IOSPomodoroState.swift`、`I/IOSPomodoroViews.swift`；`D/ios-pomodoro-global.md` | chip 样式阈值：≥ 230pt full、≥ 170pt compact、否则仅圆环；结束通知延迟 = 剩余 + 1 秒 | 直接对照 |
| 番茄钟页与记录 | `I/IOSFocusPage.swift`；`S/Views/FocusListView.swift`、`S/Views/FocusSheets.swift`、`S/Views/PomodoroPanel.swift`、`S/Views/PomodoroDial.swift`；`S/App/AppModel+Focus.swift` | 休息 / 暂停时长在 iOS 只是本机设置，没有计时行为 | 直接对照 |
| 打卡 | `S/App/HabitStats.swift`（`summaries`、`streaks`）；`I/IOSHabitPage.swift`；`T/HabitTests.swift`；`S/Views/HabitListView.swift` | 连续天数、近 14 天 | 直接对照 |
| 今日进度与时光轴数据 | `S/App/TodayProgress.swift`（`progressSummary`、`timelineItems`）；`I/IOSTimelineCard.swift`、`I/IOSTimelinePrefs.swift`；`D/ios-sidebar-timeline-notify.md` 第 2 节 | 范围今天 / 近 7 天 / 本月；日历与四象限用 `.all` | 直接对照 |
| 统计 | `S/App/Stats.swift`（`StatsRange` 7 / 30 / 90 天，90 天按周；`StatsBucket`、`StatsSummary`）；`S/Views/StatsView.swift`；`T/StatsTests.swift`；`T/ChartHoverTests.swift`（macOS 悬停，不迁移） | iOS 迁移中，另一工作流会新增 `BiandanMac/docs/ios/ios-import-and-stats.md`（写本文时尚不存在；`BiandanMac/iOS/Tests/IOSImportTests.swift` 已出现，说明开发在进行） | **需独立规格** |
| AI 用量与决策统计 | `S/App/AIUsageStats.swift`、`S/Capture/AIUsage.swift`、`S/Capture/DecisionUsage.swift`、`S/Views/AIUsageStatsView.swift`、`DecisionStatsView.swift`；`T/AIUsageStatsTests.swift`、`T/DecisionStatsTests.swift` | iOS 暂无视图 | 直接对照（阶段 3 评估） |

## 8. 快捷操作

| 功能 | 权威来源 | 关键算法 / 备注 | 规格 |
|---|---|---|---|
| 操作集合与可用性 | `I/IOSQuickActions.swift`（`IOSQuickAction`、`IOSQuickActionRules`、执行器）；`I/IOSQuickActionViews.swift`；`D/ios-quick-actions.md`；`S/Views/CardQuickActions.swift`（macOS） | 待办中 / 已完成 / 已放弃三态可用性表；「清除日期」仅非重复且已有日期；重复任务改期只改这一次 | **需独立规格**（可用性表，量小，可并入视图过滤规格） |
| 改期核心 | `S/App/AppModel+Batch.swift`（`rescheduleKeepingSpan` 第 126 行）；`S/App/AppModel+Actions.swift`（`clearSchedule` 第 367 行、`moveToQuadrant` 第 199 行、`moveTask` 第 250 行）；iOS 测试 `BiandanMac/iOS/Tests/IOSQuickActionTests.swift` | 保留时长与时刻 | 直接对照 |

## 9. 智能添加

| 功能 | 权威来源 | 关键算法 / 备注 | 规格 |
|---|---|---|---|
| 编排 | `I/IOSSmartAddEngine.swift`（`commitPlan` 纯函数）；`I/IOSSmartAddView.swift`；`D/ios-fixes-and-smart-add.md` 第 5 节 | 提交时先补建缺失清单再创建任务 | 直接对照 |
| 规则识别 | `S/Capture/SentenceScheduleParser.swift`、`S/Capture/ScheduleExtractor.swift`（`RuleScheduleExtractor`）、`S/Capture/ScheduleCandidate.swift`、`S/Capture/CaptureTrust.swift`；`T/SentenceScheduleParserTests.swift`、`T/RuleDraftTests.swift`、`T/CaptureFalsePositiveTests.swift`、`T/CaptureTrustTests.swift`、`T/FeishuCaptureTests.swift` | 用例丰富，适合作为一致性输入 | **需独立规格** |
| 分类 | `S/Capture/ScheduleCategorizer.swift`；`T/ScheduleCategorizerTests.swift` | | 直接对照 |
| AI 识别 | `S/Capture/AIScheduleExtractor.swift`（默认 `https://api.deepseek.com`，模型 `deepseek-flash` / `deepseek-v4-pro`）；`S/App/QuickAddAI.swift`；`T/AIScheduleExtractorTests.swift`、`T/QuickAddAITests.swift` | OpenAI 兼容接口；提示词与解析规则是关键 | **需独立规格**（提示词与响应解析） |
| AI 决策 | `S/Capture/DecisionGate.swift`（阿里云百炼 `decision-model-preview`；区域北京 / 新加坡；灵敏度 loose / balanced / strict；门槛 0.15 / 0.30 / 0.45；3 秒超时；失败时照常调用大模型）；`T/DecisionGateTests.swift`、`T/DecisionDisplayTests.swift`、`T/DecisionReadinessTests.swift`、`T/DecisionVerdictFloorTests.swift` | 默认关闭；只发文字不发截图 | **需独立规格** |
| 地点识别 | `I/IOSPlaceRecognizer.swift`；`S/Capture/PlaceLocator.swift`（MapKit）；`T/GeoTextTests.swift` | 识别用本机规则，查坐标走地图服务 | 直接对照（坐标部分依地图选型） |
| 密钥 | `S/Capture/AIScheduleExtractor.swift`、`S/Capture/DecisionGate.swift` 中 `AIKeyStore` / `DecisionKeyStore`（钥匙串）；`I/IOSSettingsSheets.swift` | | 直接对照 |

## 10. 地点

| 功能 | 权威来源 | 关键算法 / 备注 | 规格 |
|---|---|---|---|
| 选点页 | `I/IOSLocationPicker.swift`；`S/Views/LocationPickerSheet.swift` | 大陆 Apple 地图为 GCJ-02，坐标原样保存；海外 WGS-84 | **需独立规格**（坐标系约定，需确认云端与鸿蒙端的约定） |
| 地点提醒 | `S/Core/Models.swift`（经纬度、提醒字段）；`docs/developers/data-model.md`“循环与地点提醒” | 具体字段名见 data-model | 直接对照 |

## 11. 导入日程（macOS 已有，iOS 迁移中）

| 功能 | 权威来源 | 关键算法 / 备注 | 规格 |
|---|---|---|---|
| 来源模型与存储 | `S/Import/ImportStore.swift`（`ImportSource.Kind`：`file`、`url`、`caldav`、`system`；表 `import_source`、`import_link`）；`S/Import/ImportLog.swift`（`import_sync_log`） | 导入映射只在本机，不上云 | 直接对照 |
| 每来源同步周期 | `S/Import/ImportPeriod.swift`（`ImportSyncPeriod` 编码：仅手动 0、一次性 -1、每 n 分钟 n；预设 15 / 30 / 60 / 180 / 360 / 1440；`ImportSchedule.effectiveMinutes`）；`S/Import/ImportPeriodPicker.swift`；`T/ImportPeriodTests.swift` | period 为空的旧来源沿用全局默认 | **需独立规格** |
| 调度、重试与退避 | `S/Import/AppModel+Import.swift`、`AppModel+ImportQueue.swift`、`AppModel+ImportHealth.swift`、`AppModel+ImportEdit.swift`；`T/ImportHealthTests.swift` | 同步中的来源在队列里时定时同步跳过（最近提交 `ecb680e`） | **需独立规格** |
| ICS 解析与导入 | `S/Import/ICSParser.swift`、`S/Import/ICSImport.swift`、`S/Import/ICSSubscription.swift`；`T/ICSImportTests.swift` | | **需独立规格**（ICS 子集与重复规则映射） |
| CalDAV | `S/Import/CalDAVClient.swift`、`S/Import/CalDAVConnectSheet.swift`；`T/CalDAVTests.swift` | | 直接对照 |
| 系统日历 | `S/Import/SystemCalendarImport.swift`（EventKit）、`S/Import/AppModel+SystemCalendar.swift`、`S/Import/SystemCalendarSheet.swift` | Android 对应 `CalendarContract`，字段映射待设计 | 直接对照 + 待确认 |
| 日志与统计视图 | `S/Import/ImportSyncStats.swift`、`ImportSyncStatsView.swift`、`ImportLogSheet.swift`、`ImportView.swift`、`ImportSourceRow.swift`、`ImportSourceEditSheet.swift`、`URLSubscribeSheet.swift`、`ImportPreviewSheet.swift`；`T/ImportSyncStatsTests.swift` | iOS 界面由另一工作流产出 | 直接对照 |

## 12. 设置、外观、备份

| 功能 | 权威来源 | 关键算法 / 备注 | 规格 |
|---|---|---|---|
| iOS 设置结构 | `I/IOSSettingsView.swift`、`I/IOSSettingsRows.swift`（`IOSSettingsCatalog` 行表）、`I/IOSSettingsSheets.swift`；`D/ios-compose-edit-settings.md`“设置” | 分组：智能体 / 数据与同步 / 外观与显示 / 关于；每行对应一个真实能力 | 直接对照 |
| 同步间隔 | `S/App/AppModel.swift`（`DefaultsKey.syncInterval`，默认 5 分钟） | | 直接对照 |
| 备份与导出 | `S/App/AppModel+Export.swift`、`S/App/DataExport.swift`；`T/DataExportTests.swift` | iOS 没有导入 / 恢复 | 直接对照 |
| 账号头像 | `S/Views/AccountAvatar.swift`、`S/Auth/TokenProvider.swift` 中 `AccountProfile` | | 直接对照 |
| 清除本机数据 | `S/App/AppModel+Profile.swift`、`S/App/AppModel+StoreRecovery.swift`（`signOut(keepCache:false)`）；`T/StoreRecoveryTests.swift` | 云端数据不动 | 直接对照 |

## 13. 外壳、平板、主题

| 功能 | 权威来源 | 关键算法 / 备注 | 规格 |
|---|---|---|---|
| iPhone 外壳 | `I/IOSRootView.swift`、`I/BiandanIOSApp.swift`、`I/IOSDrawer.swift`；`D/ui-redesign.md`；`D/ios-fixes-and-smart-add.md` 第 1 节（底栏不透明、内容在底栏上沿结束） | | 直接对照 |
| iPad / 宽屏外壳 | `I/IOSLayoutMode.swift`（宽度阈值）、`I/IOSPadShell.swift`、`I/IOSPadSidebar.swift`、`I/IOSPadChrome.swift`、`I/IOSGridLayout.swift`、`I/IOSPresentationState.swift`、`I/IOSShortcut.swift`；`D/ios-ipad-redesign.md` | 只按宽度分模式；详情用居中表单 sheet；Android 以 `WindowSizeClass` 为准，不照抄阈值 | 直接对照 |
| 主题 | `I/IOSTheme.swift`、`S/App/Theme.swift`、`S/App/ThemeKit.swift`、`S/App/ProgressPalette.swift`；`BiandanMac/DESIGN.md` | 颜色表见 `ANDROID_PLAN.md` 7.1 | 直接对照 |
| 触感与 toast | `I/IOSFeedback.swift` | | 直接对照 |
| 演示数据 | `I/IOSDemoData.swift`（环境变量预设） | 建议 Android 建对应 demo flavor（待决策） | 直接对照 |
| 小组件数据 | `S/Widget/WidgetShared.swift`、`S/Widget/WidgetPublisher.swift`；`BiandanMac/Widget/`（macOS 扩展工程）；`T/MenuBarAgendaTests.swift`（复用 `MenuBarAgenda.slot`） | 主程序写 `widget.json`（今天起 3 天）；Android 小组件直接读 Room | 直接对照 |
| App Intents / Spotlight | `S/Widget/BiandanIntents.swift`、`S/App/SpotlightIndex.swift`；`T/SpotlightTests.swift` | Android 对应静态 / 动态 Shortcuts | 直接对照 |
| 新手引导 | `S/Onboarding/Onboarding.swift`、`ChecklistCard.swift`、`WelcomeView.swift`；`T/OnboardingTests.swift` | iOS 未移植，Android 视需求 | 待确认 |

## 14. 不迁移的 macOS 专属项（参考）

清单与理由见 `D/macos-only-features.md`。包括：`S/MCP/*`、`S/Capture/ScreenTextCapture.swift`、`FloatingBall.swift`、`ScheduleService.swift`、`S/App/GlobalHotKey.swift`、`MenuBarAgenda.swift`（菜单栏部分）、`AppUpdater.swift`、`WindowSetup.swift`、`S/App/SchedulePush.swift` 与 `BiandanAPI/`（把日程推送到自建服务器给 ESP32 用）。

## 15. 建议新增的独立规格清单

| 序号 | 规格 | 依据 | 备注 |
|---|---|---|---|
| 1 | 云同步协议与重放语义 | 第 1 节 | 附 `golden.json` 对应用例说明 |
| 2 | 字段编码（`taskContent`、`loopUnit`、`loopDate`、`FocusCodec`） | 第 1、5 节 | 并入 `docs/developers/data-model.md` 的延伸 |
| 3 | 重复规则展开、节假日补班、农历 / 节气 | 第 3、5 节 | |
| 4 | 快速添加与规则识别语法 | 第 5、9 节 | |
| 5 | 视图过滤、角标、象限、快捷操作可用性 | 第 2、4、8 节 | |
| 6 | 编辑保存顺序与重复任务语义 | 第 5 节 | |
| 7 | 提醒规划与追加提醒链 | 第 6 节 | |
| 8 | 统计算法 | 第 7 节 | 等 iOS 统计迁移完成再定稿 |
| 9 | 导入同步周期与调度 | 第 11 节 | 等 iOS 导入迁移完成再定稿 |
| 10 | 登录与续期状态机 | 第 1 节 | |
| 11 | AI 识别提示词与决策门 | 第 9 节 | 注意不要把密钥写进规格 |

这些规格建议放在 `docs/android` 之外（位置待用户确认，见 `ANDROID_PLAN.md` 第 8 节 Q14），由后续步骤产出，Android 与 Swift 共用同一套输入输出用例。
