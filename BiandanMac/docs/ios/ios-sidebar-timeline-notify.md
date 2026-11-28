# iOS 侧栏补齐、时光轴、测试通知（3 项需求）
分支 `feature/ios-ipados`。核心（`Sources/BiandanMac`）、macOS 界面与 BiandanAPI 均未改动（`git diff 2b96c75 -- Sources Tests ../BiandanAPI` 为空）。截图在 `screenshots/ios-sidebar-timeline-notify/`，由 `BIANDAN_IOS_DEMO=1` 演示数据生成。

## 1. 左上角展开后补齐视图
- **原因**：抽屉只有「全部 / 单日 / 浏览」分段，没有四象限、日历、日程冲突，数量角标用的是含逾期的 `allPending` 等，与 macOS 不一致。
- **方案**：去掉分段，分「视图」「分类」两组。纯函数 `IOSDrawerModel`（目的地、角标、分类角标、是否告警）镜像 macOS `SidebarView.badge(for:)`：`activePending`、`activeImportant`、`activeCollected`、`completed`、`abandoned`、冲突数、分类用 `activeList(id3)`。`IOSBadge` 改为委托它。
- iPad 侧栏同一份项目与角标。
- **功能映射 macOS → iOS**

| 视图 | iOS 行为 | 数据来源 |
|---|---|---|
| 逾期 / 今天 / 近 7 天 / 全部待办 / 重要待办 / 无日期 / 收藏 / 已完成 / 已放弃 | 切到清单页并设置 `model.sidebarSelection` | `model.items(for:)`；角标 `counts.*` |
| 四象限 | 切换到四象限标签（iPad 为侧栏项） | 无角标 |
| 日历 | 切换到日历标签 | 无角标 |
| 日程冲突 | 清单页显示共享 `ConflictListView` | `model.scheduleConflicts`；角标为冲突数，红色 |
| 分类 | 清单页按分类筛选 | `counts.activeList(list.id3)` |

- 截图：`iphone-drawer.png`、`iphone-conflicts.png`、`ipad-conflicts.png`。

## 2. 清单、日历、四象限的时光轴
- **复用的共享类型**（已编译进 iOS，未改）：`SummaryTimelineStrip`、`SummaryProgressRing`、`Greeting`、`ProgressRange`、`progressSummary`、`timelineItems`、`timelineTint`、`progressLabel`、`model.summaryRange`。新写的只有 `IOSTimelineCard`（卡片外壳、范围选择、折叠箭头、点按气泡）和 `IOSTimelinePrefs`。
- **范围**：今天 / 近 7 天 / 本月，沿用 `model.summaryRange`。
- **全局范围**：清单页跟随当前筛选（与 macOS 卡片一致）；日历、四象限用 `.all`，不跟日历选中日期或象限范围联动。原因：卡片回答的是「这段时间进展如何」，联动会让完成率随浏览跳动。
- **点按气泡代替悬停**：共享的 `TimelineHoverLayer` 悬停在触屏上无效，点单个圆点会触发 `onSelect`，iOS 据此弹出气泡（标题、日期区间、状态、「查看详情」）。
- **设置开关**：外观与显示里三个开关（清单 / 日历 / 四象限），存 UserDefaults，默认开。折叠状态单独保存，默认 iPhone 折叠、iPad 展开。
- 截图：`iphone-list-collapsed.png`、`iphone-list-expanded.png`、`iphone-list-bubble.png`、`iphone-cal-week.png`、`iphone-cal-month.png`、`iphone-quadrant.png`、`iphone-timeline-off.png`，以及对应的 `ipad-*.png`。

## 3. 到点通知的「发送测试通知」
- 新增 `IOSTestNotification`（状态到步骤的纯映射 + 执行器），复用核心 `requestReminderAuthorization()`、`sendTestReminder()`、`openNotificationSettings()`。
- 设置的「外观与显示」里，只有「到点通知」开启时才出现「发送测试通知」行（`IOSSettingsCapability.testNotification`）。
- 状态分支：已授权 → 约 2 秒后发测试通知；未询问 → 先请求授权，再发送；已拒绝 → 引导到系统设置；不可用 → 提示。
- `IOSAppDelegate` 已实现 `willPresent` 返回 `[.banner,.list,.sound]`，前台也会出横幅，本次未改。
- 截图：`iphone-settings-test-notification.png`、`ipad-settings-test-notification.png`。

## 取舍
- 四象限 / 日历是「切标签」，其余是「筛选清单」。
- 月视图格内只显示条数的设计不是本次改动；时光轴开启时月网格仍可用，但 iPhone 上最后一周会被日面板条遮住一部分（可在设置里关掉日历时光轴获得更多空间）。
- `+N` 圆点芯片不能点按（共享层 `item == nil`），不改共享视图。

## 改动文件与测试
- 新增：`IOSDrawerModel`、`IOSTestNotification`、`IOSTimelineCard`、`IOSTimelinePrefs`；测试 `IOSDrawerModelTests`、`IOSTestNotificationTests`、`IOSTimelineTests`。
- 修改：`IOSDrawer`、`IOSRootView`、`IOSListPage`、`IOSCalendarPage`、`IOSQuadrantPage`、`IOSOccurrenceViews`、`IOSSettingsRows`、`IOSSettingsView`、`IOSDemoData`。
- 演示预设：`BIANDAN_IOS_SELECT`、`BIANDAN_IOS_REMINDERS`、`BIANDAN_IOS_TIMELINE`、`_EXPANDED`、`_BUBBLE`、`_OFF`。

## 验证
- iPhone 17 Pro 模拟器 `xcodebuild test`：422 个测试，1 个跳过，0 失败。
- iPad 13 模拟器 `xcodebuild test`：422 个测试，1 个跳过，0 失败。
- macOS `swift build && swift test`：424 个测试，1 个跳过，0 失败。
- 已逐张查看截图：底栏下方无列表透出，卡片无裁切，列表未被挤压。

## 未验证项
- simctl 不能点按、滚动、滑动：点按气泡、三个开关的切换、折叠箭头需真机手动检查。
- 设置截图中系统「发送通知」授权弹窗盖在页面上（演示预设开启到点通知会触发授权请求，模拟器上无法点掉），「发送测试通知」行仍可见在底部；真实通知送达、前台横幅、拒绝后跳转系统设置未在真机验证。
- iPad 竖屏默认收起侧栏，所以没有 iPad 侧栏截图（simctl 不能展开或旋转）；iPad 侧栏的项目与角标由 `IOSDrawerModelTests` 和代码共用保证，未截图。
- `+N` 芯片不可点按；动态字体、横屏未检查。
