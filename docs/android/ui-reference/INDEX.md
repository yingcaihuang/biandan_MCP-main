# UI 参考截图索引

本目录是从 iOS / iPadOS 版复制来的 UI 参考图，供 Android 版对照实现。**只复制，没有移动或改动原文件**。所有截图来自 DEBUG 演示数据（`BIANDAN_IOS_DEMO=1`），不含真实账号。

## 使用说明

- 命名：`<设备>-<页面>-<状态>.png`。设备为 `iphone`（iPhone 17 Pro，1206×2622）、`ipad13`（iPad 13 竖屏，2064×2752）、`ipad11`（iPad 11 竖屏）。
- 来源路径列相对 `BiandanMac/docs/`。文档列相对 `BiandanMac/docs/ios/`。iOS 源码列相对仓库根目录。
- 「Android 实现提示」是建议，不是已确定的设计；组件名对应 Jetpack Compose / Material 3。
- **分辨率提示**：来自 `ios/screenshots/ipad-redesign/` 的图被缩小过（iPad 825×1100，iPhone 506×1100），细节不如其他目录的原始截图。以后补拍时建议统一重拍原始分辨率。
- 状态列带「旧布局」的图：背景仍是 iPad 改版前的“侧栏 + 内容 + 右侧空白详情栏”，只用于参考其中的弹层或高亮效果，不要参考外壳布局。



## 01-login（登录）

| 文件 | 页面 | 状态 | 来源路径 | iOS 源码 | 文档 | Android 实现提示 | 备注 |
|---|---|---|---|---|---|---|---|
| [iphone-login-default.png](01-login/iphone-login-default.png) | 登录页 | 未登录默认 | `ios/screenshots/iphone-login.png` | `BiandanMac/iOS/Sources/IOSLoginView.swift` | [macos-only-features.md](../../../BiandanMac/docs/ios/macos-only-features.md) | 登录屏：Logo + 说明 + 华为红色胶囊按钮；登录中展开粘贴回调框（Android 若用 WebView 拦截回调可省略） | - |
| [ipad13-login-default.png](01-login/ipad13-login-default.png) | 登录页 | 未登录默认（iPad 13 竖屏） | `ios/screenshots/ipad-login.png` | `BiandanMac/iOS/Sources/IOSLoginView.swift` | [macos-only-features.md](../../../BiandanMac/docs/ios/macos-only-features.md) | 平板同一屏居中，内容限宽 520dp | - |

## 02-list（清单）

| 文件 | 页面 | 状态 | 来源路径 | iOS 源码 | 文档 | Android 实现提示 | 备注 |
|---|---|---|---|---|---|---|---|
| [iphone-list-default.png](02-list/iphone-list-default.png) | 清单（全部待办） | 默认：时光轴折叠 | `ios/screenshots/ios-sidebar-timeline-notify/iphone-list-collapsed.png` | `BiandanMac/iOS/Sources/IOSListPage.swift`<br>`BiandanMac/iOS/Sources/IOSOccurrenceViews.swift`<br>`BiandanMac/iOS/Sources/IOSTimelineCard.swift` | [ios-sidebar-timeline-notify.md](../../../BiandanMac/docs/ios/ios-sidebar-timeline-notify.md) | LazyColumn + 卡片 Row；顶部进度卡为可折叠 Card；行内 4 个图标 + SwipeToDismissBox | 与 13-timeline/iphone-timeline-collapsed 是同一张图（同一状态按功能各放一份） |
| [ipad13-list-default.png](02-list/ipad13-list-default.png) | 清单（全部待办） | **已过时**：iPad 13 竖屏 2 列卡片网格（已改为单列，见 14-ipad-tablet/ipad13-list-single-column.png） | `ios/screenshots/ipad-redesign/ipad13-p-list.png` | `BiandanMac/iOS/Sources/IOSPadShell.swift`<br>`BiandanMac/iOS/Sources/IOSCardGrid.swift`<br>`BiandanMac/iOS/Sources/IOSGridLayout.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | LazyVerticalGrid(GridCells.Adaptive(340.dp))；Medium/Expanded 宽度使用 | 分辨率较低（825×1100） |
| [fab-iphone-list-default.png](02-list/fab-iphone-list-default.png) | 清单 | iPhone 默认：右下橙色 +，上方日历小按钮成组 | `ios/screenshots/ios-draggable-fab/iphone-list-default.png` | `BiandanMac/iOS/Sources/IOSFloatingAdd.swift`<br>`BiandanMac/iOS/Sources/IOSFabLayout.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | Android 对应：可拖动 FAB（吸附左右边，位置相对比例持久化） | 模拟器无法验证拖动，左侧位置由 BIANDAN_IOS_FAB 预置 |
| [fab-iphone-list-left04.png](02-list/fab-iphone-list-left04.png) | 清单 | iPhone + 已拖到左侧中部（预置 left-0.4） | `ios/screenshots/ios-draggable-fab/iphone-list-left04.png` | `BiandanMac/iOS/Sources/IOSFloatingAdd.swift`<br>`BiandanMac/iOS/Sources/IOSFabLayout.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | Android 对应：可拖动 FAB（吸附左右边，位置相对比例持久化） | 模拟器无法验证拖动，左侧位置由 BIANDAN_IOS_FAB 预置 |
| [fab-iphone-list-top.png](02-list/fab-iphone-list-top.png) | 清单 | iPhone + 拖到最上端：停在页眉下沿，不压页眉 | `ios/screenshots/ios-draggable-fab/iphone-list-top.png` | `BiandanMac/iOS/Sources/IOSFloatingAdd.swift`<br>`BiandanMac/iOS/Sources/IOSFabLayout.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | Android 对应：可拖动 FAB（吸附左右边，位置相对比例持久化） | 模拟器无法验证拖动，左侧位置由 BIANDAN_IOS_FAB 预置 |
| [fab-ipad-list-left04.png](02-list/fab-ipad-list-left04.png) | 清单 | iPad + 已拖到左侧中部；导航栏右侧已无 + | `ios/screenshots/ios-draggable-fab/ipad-list-left04.png` | `BiandanMac/iOS/Sources/IOSFloatingAdd.swift`<br>`BiandanMac/iOS/Sources/IOSFabLayout.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | Android 对应：可拖动 FAB（吸附左右边，位置相对比例持久化） | 模拟器无法验证拖动，左侧位置由 BIANDAN_IOS_FAB 预置 |
| [fab-ipad-list-default.png](02-list/fab-ipad-list-default.png) | 清单 | iPad 默认：右下橙色 +；导航栏右侧只有彩环/头像 | `ios/screenshots/ios-draggable-fab/ipad-list-default.png` | `BiandanMac/iOS/Sources/IOSFloatingAdd.swift`<br>`BiandanMac/iOS/Sources/IOSFabLayout.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | Android 对应：可拖动 FAB（吸附左右边，位置相对比例持久化） | 模拟器无法验证拖动，左侧位置由 BIANDAN_IOS_FAB 预置 |

## 03-calendar（日历）

| 文件 | 页面 | 状态 | 来源路径 | iOS 源码 | 文档 | Android 实现提示 | 备注 |
|---|---|---|---|---|---|---|---|
| [iphone-cal-week-default.png](03-calendar/iphone-cal-week-default.png) | 日历 | 周视图 + 时光轴 | `ios/screenshots/ios-sidebar-timeline-notify/iphone-cal-week.png` | `BiandanMac/iOS/Sources/IOSCalendarPage.swift` | [ios-sidebar-timeline-notify.md](../../../BiandanMac/docs/ios/ios-sidebar-timeline-notify.md) | 周条带 + 当日列表 | - |
| [iphone-cal-month-timeline.png](03-calendar/iphone-cal-month-timeline.png) | 日历 | 月视图 + 时光轴开启 | `ios/screenshots/ios-sidebar-timeline-notify/iphone-cal-month.png` | `BiandanMac/iOS/Sources/IOSCalendarPage.swift`<br>`BiandanMac/iOS/Sources/IOSCalendarAggregate.swift` | [ios-sidebar-timeline-notify.md](../../../BiandanMac/docs/ios/ios-sidebar-timeline-notify.md) | 月网格：每格日期 + 最多 N 条彩色标题条 +k；Canvas 或 Grid 自绘 | 月网格最后一周被日面板条遮住一部分（iOS 已知问题，Android 避免） |
| [iphone-cal-month-panel-collapsed.png](03-calendar/iphone-cal-month-panel-collapsed.png) | 日历 | 月视图：日面板收起（无时光轴） | `ios/screenshots/ios-fixes/iphone-cal-month-collapsed.png` | `BiandanMac/iOS/Sources/IOSCalendarPage.swift` | [ios-fixes-and-smart-add.md](../../../BiandanMac/docs/ios/ios-fixes-and-smart-add.md) | 底部 44dp 条「M/D 周X · n 条」，BottomSheetScaffold peekHeight | - |
| [iphone-cal-month-panel-expanded.png](03-calendar/iphone-cal-month-panel-expanded.png) | 日历 | 月视图：日面板展开（约 42% 高） | `ios/screenshots/ios-fixes/iphone-cal-month-expanded.png` | `BiandanMac/iOS/Sources/IOSCalendarPage.swift`<br>`BiandanMac/iOS/Sources/IOSOccurrenceViews.swift` | [ios-fixes-and-smart-add.md](../../../BiandanMac/docs/ios/ios-fixes-and-smart-add.md) | BottomSheetScaffold 展开态，列表可继续操作 | - |
| [iphone-cal-year-default.png](03-calendar/iphone-cal-year-default.png) | 日历 | 年视图：12 个迷你月，日期按热度着色 | `ios/screenshots/ios-fixes/iphone-cal-year.png` | `BiandanMac/iOS/Sources/IOSCalendarPage.swift`<br>`BiandanMac/iOS/Sources/IOSCalendarAggregate.swift` | [ios-fixes-and-smart-add.md](../../../BiandanMac/docs/ios/ios-fixes-and-smart-add.md) | 3 列迷你月网格，四档热度色 | 12 月行会被悬浮按钮盖住一部分（iOS 已知问题） |
| [ipad13-cal-week-default.png](03-calendar/ipad13-cal-week-default.png) | 日历 | iPad 13 周视图 | `ios/screenshots/ipad-redesign/ipad13-p-cal-week.png` | `BiandanMac/iOS/Sources/IOSPadShell.swift`<br>`BiandanMac/iOS/Sources/IOSCalendarPage.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | - | 分辨率较低 |
| [ipad13-cal-month-default.png](03-calendar/ipad13-cal-month-default.png) | 日历 | iPad 13 月视图 + 底部日面板 | `ios/screenshots/ipad-redesign/ipad13-p-cal-month.png` | `BiandanMac/iOS/Sources/IOSCalendarPage.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | 已过时：日面板内为卡片网格，现为单列 | 分辨率较低 |
| [ipad13-cal-year-default.png](03-calendar/ipad13-cal-year-default.png) | 日历 | iPad 13 年视图（4 列） | `ios/screenshots/ipad-redesign/ipad13-p-cal-year.png` | `BiandanMac/iOS/Sources/IOSCalendarPage.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | - | 分辨率较低 |

## 04-quadrant（四象限）

| 文件 | 页面 | 状态 | 来源路径 | iOS 源码 | 文档 | Android 实现提示 | 备注 |
|---|---|---|---|---|---|---|---|
| [iphone-quadrant-default.png](04-quadrant/iphone-quadrant-default.png) | 四象限 | 默认 + 时光轴 | `ios/screenshots/ios-sidebar-timeline-notify/iphone-quadrant.png` | `BiandanMac/iOS/Sources/IOSQuadrantPage.swift`<br>`BiandanMac/iOS/Sources/IOSQuadrantDrop.swift` | [ios-sidebar-timeline-notify.md](../../../BiandanMac/docs/ios/ios-sidebar-timeline-notify.md) | 2×2 Grid，四色边框/底色；行可 dragAndDropSource | - |
| [iphone-quadrant-drop-hover.png](04-quadrant/iphone-quadrant-drop-hover.png) | 四象限 | 拖动悬停在「重要但不紧急」象限（描边加粗、填充 18%、放大） | `ios/screenshots/ios-fixes/iphone-quadrant-drop-hover.png` | `BiandanMac/iOS/Sources/IOSQuadrantDrop.swift`<br>`BiandanMac/iOS/Sources/IOSQuadrantPage.swift` | [ios-fixes-and-smart-add.md](../../../BiandanMac/docs/ios/ios-fixes-and-smart-add.md) | Modifier.dragAndDropTarget + 高亮动画 + HapticFeedback | 此图为预置状态，非真实拖动 |
| [ipad13-quadrant-default.png](04-quadrant/ipad13-quadrant-default.png) | 四象限 | iPad 13 竖屏 2×2 充满 | `ios/screenshots/ipad-redesign/ipad13-p-quadrant.png` | `BiandanMac/iOS/Sources/IOSQuadrantPage.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | - | 分辨率较低 |
| [ipad13-quadrant-drop-hover.png](04-quadrant/ipad13-quadrant-drop-hover.png) | 四象限 | iPad 拖动悬停 | `ios/screenshots/ios-fixes/ipad-quadrant-drop-hover.png` | `BiandanMac/iOS/Sources/IOSQuadrantDrop.swift` | [ios-fixes-and-smart-add.md](../../../BiandanMac/docs/ios/ios-fixes-and-smart-add.md) | - | 背景为旧版 iPad 布局（含右侧空白详情栏），只参考悬停高亮效果 |

## 05-habit（打卡）

| 文件 | 页面 | 状态 | 来源路径 | iOS 源码 | 文档 | Android 实现提示 | 备注 |
|---|---|---|---|---|---|---|---|
| [iphone-habit-default.png](05-habit/iphone-habit-default.png) | 打卡 | 默认（示例数据无历史，连续天数为 0） | `ios/screenshots/ios-fixes/iphone-tab3-habit.png` | `BiandanMac/iOS/Sources/IOSHabitPage.swift` | [ui-redesign.md](../../../BiandanMac/docs/ios/ui-redesign.md) | 卡片：标题 + 连续天数 + 近 14 天圆点 + 今日打卡按钮 | - |
| [ipad13-habit-default.png](05-habit/ipad13-habit-default.png) | 打卡 | iPad 13 内容限宽 720 居中 | `ios/screenshots/ipad-redesign/ipad13-p-habit.png` | `BiandanMac/iOS/Sources/IOSHabitPage.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | - | 分辨率较低 |

## 06-pomodoro（番茄钟）

| 文件 | 页面 | 状态 | 来源路径 | iOS 源码 | 文档 | Android 实现提示 | 备注 |
|---|---|---|---|---|---|---|---|
| [iphone-focus-idle.png](06-pomodoro/iphone-focus-idle.png) | 番茄钟 | **已过时**：空闲：时长选择（见 iphone-focus-page-idle.png） | `ios/screenshots/ios-fixes/iphone-tab4-focus.png` | `BiandanMac/iOS/Sources/IOSFocusPage.swift` | [ui-redesign.md](../../../BiandanMac/docs/ios/ui-redesign.md) | Tab 页：圆环 + 时长 chips + 关联事项选择 | - |
| [iphone-focus-running.png](06-pomodoro/iphone-focus-running.png) | 番茄钟 | **已过时**：进行中（见 iphone-focus-page-running.png） | `ios/screenshots/ios-pomodoro-global/iphone-tab4-running.png` | `BiandanMac/iOS/Sources/IOSFocusPage.swift`<br>`BiandanMac/iOS/Sources/IOSPomodoroViews.swift`<br>`BiandanMac/iOS/Sources/IOSPomodoroState.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | 前台服务 + 常驻通知（ongoing）展示同一倒计时 | - |
| [iphone-list-pomodoro-running.png](06-pomodoro/iphone-list-pomodoro-running.png) | 番茄钟 · 全局 chip | 清单页头部倒计时 chip（运行） | `ios/screenshots/ios-pomodoro-global/iphone-tab0-running.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift`<br>`BiandanMac/iOS/Sources/IOSPomodoroState.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | TopAppBar actions 中的 chip（圆环 + mm:ss），点开 ModalBottomSheet | - |
| [iphone-list-pomodoro-paused.png](06-pomodoro/iphone-list-pomodoro-paused.png) | 番茄钟 · 全局 chip | 暂停（灰圈 + 暂停符号） | `ios/screenshots/ios-pomodoro-global/iphone-tab0-paused.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [iphone-calendar-pomodoro-running.png](06-pomodoro/iphone-calendar-pomodoro-running.png) | 番茄钟 · 全局 chip | 日历页：页头 chip + 关联行 badge | `ios/screenshots/ios-pomodoro-global/iphone-tab1-running.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift`<br>`BiandanMac/iOS/Sources/IOSCalendarPage.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [iphone-quadrant-pomodoro-running.png](06-pomodoro/iphone-quadrant-pomodoro-running.png) | 番茄钟 · 全局 chip | 四象限：运行（半宽行只显示圆环） | `ios/screenshots/ios-pomodoro-global/iphone-tab2-running.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift`<br>`BiandanMac/iOS/Sources/IOSQuadrantPage.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [iphone-quadrant-pomodoro-paused.png](06-pomodoro/iphone-quadrant-pomodoro-paused.png) | 番茄钟 · 全局 chip | 四象限：暂停 | `ios/screenshots/ios-pomodoro-global/iphone-tab2-paused.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [iphone-habit-pomodoro-running.png](06-pomodoro/iphone-habit-pomodoro-running.png) | 番茄钟 · 全局 chip | 打卡页头部 chip | `ios/screenshots/ios-pomodoro-global/iphone-tab3-running.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [iphone-pomodoro-panel.png](06-pomodoro/iphone-pomodoro-panel.png) | 番茄钟 · 控制面板 | **已过时**：半高 sheet：暂停/继续、结束、打开番茄钟页（见 iphone-pomodoro-panel-running.png） | `ios/screenshots/ios-pomodoro-global/iphone-panel.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | ModalBottomSheet；结束需确认对话框（提前结束并记录 / 放弃 / 取消） | - |
| [iphone-pomodoro-toast.png](06-pomodoro/iphone-pomodoro-toast.png) | 番茄钟 · 启动反馈 | **已过时**：顶部 toast「已开始 N 分钟专注」2.5 秒（见 iphone-pomodoro-toast-anchored.png） | `ios/screenshots/ios-pomodoro-global/iphone-toast.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift`<br>`BiandanMac/iOS/Sources/IOSFeedback.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | Snackbar/自定义顶部 toast + HapticFeedback | - |
| [ipad13-focus-idle.png](06-pomodoro/ipad13-focus-idle.png) | 番茄钟 | iPad 空闲 | `ios/screenshots/ipad-redesign/ipad13-p-focus.png` | `BiandanMac/iOS/Sources/IOSFocusPage.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | - | 分辨率较低 |
| [ipad13-focus-running.png](06-pomodoro/ipad13-focus-running.png) | 番茄钟 | iPad 进行中 | `ios/screenshots/ios-pomodoro-global/ipad-focus-running.png` | `BiandanMac/iOS/Sources/IOSFocusPage.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [ipad13-quadrant-pomodoro-running.png](06-pomodoro/ipad13-quadrant-pomodoro-running.png) | 番茄钟 · 全局 chip | iPad 四象限页：工具栏 chip 运行 + 关联行 mm:ss | `ios/screenshots/ios-pomodoro-global/ipad-running.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift`<br>`BiandanMac/iOS/Sources/IOSPadChrome.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | 原名 ipad-running.png；与 ipad-quadrant-running.png 画面相近，后者作为重复舍弃 |
| [ipad13-quadrant-pomodoro-paused.png](06-pomodoro/ipad13-quadrant-pomodoro-paused.png) | 番茄钟 · 全局 chip | iPad 暂停（画面为四象限页，未逐像素确认） | `ios/screenshots/ios-pomodoro-global/ipad-paused.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [ipad13-calendar-pomodoro-running.png](06-pomodoro/ipad13-calendar-pomodoro-running.png) | 番茄钟 · 全局 chip | iPad 日历运行中 | `ios/screenshots/ios-pomodoro-global/ipad-calendar-running.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [ipad13-habit-pomodoro-running.png](06-pomodoro/ipad13-habit-pomodoro-running.png) | 番茄钟 · 全局 chip | iPad 打卡页运行中 | `ios/screenshots/ios-pomodoro-global/ipad-checkin-running.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [ipad13-pomodoro-panel.png](06-pomodoro/ipad13-pomodoro-panel.png) | 番茄钟 · 控制面板 | **已过时**：iPad popover（见 ipad13-pomodoro-panel-running.png） | `ios/screenshots/ios-pomodoro-global/ipad-panel.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | 大屏用 Popup/DropdownMenu 锚定 | - |
| [ipad13-pomodoro-toast.png](06-pomodoro/ipad13-pomodoro-toast.png) | 番茄钟 · 启动反馈 | **已过时**：iPad toast（见 ipad13-pomodoro-toast-anchored.png） | `ios/screenshots/ios-pomodoro-global/ipad-toast.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [iphone-pomodoro-panel-running.png](06-pomodoro/iphone-pomodoro-panel-running.png) | 番茄钟 · 控制面板 | iPhone sheet（440pt 档）：运行中 | `ios/screenshots/ios-pomodoro-polish/panel-iphone-running.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | ModalBottomSheet，关联事项行 + 圆环 + 暂停/结束 | - |
| [iphone-pomodoro-panel-paused.png](06-pomodoro/iphone-pomodoro-panel-paused.png) | 番茄钟 · 控制面板 | iPhone sheet：暂停 | `ios/screenshots/ios-pomodoro-polish/panel-iphone-paused.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | 同上，按钮变「继续」 | - |
| [ipad13-pomodoro-panel-running.png](06-pomodoro/ipad13-pomodoro-panel-running.png) | 番茄钟 · 控制面板 | iPad popover：运行中 | `ios/screenshots/ios-pomodoro-polish/panel-ipad-running.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | Popup 锚定触发元素 | - |
| [ipad13-pomodoro-panel-paused.png](06-pomodoro/ipad13-pomodoro-panel-paused.png) | 番茄钟 · 控制面板 | iPad popover：暂停 | `ios/screenshots/ios-pomodoro-polish/panel-ipad-paused.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | 同上 | - |
| [iphone-pomodoro-toast-anchored.png](06-pomodoro/iphone-pomodoro-toast-anchored.png) | 番茄钟 · 启动反馈 | 提示锚定在被启动卡片内沿（气泡 + 橙描边） | `ios/screenshots/ios-pomodoro-polish/iphone-pomodoro-toast.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift`<br>`BiandanMac/iOS/Sources/IOSFeedback.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | 卡片可见时显示在卡片内下沿，2.5 秒；暂停/继续 1.8 秒 | - |
| [iphone-pomodoro-toast-bottom.png](06-pomodoro/iphone-pomodoro-toast-bottom.png) | 番茄钟 · 启动反馈 | 锚点不可见：底部横幅（悬浮标签栏上方） | `ios/screenshots/ios-pomodoro-polish/iphone-pomodoro-toast-bottom.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift`<br>`BiandanMac/iOS/Sources/IOSFeedback.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | 无锚点或卡片不可见时落到底部 | - |
| [ipad13-pomodoro-toast-anchored.png](06-pomodoro/ipad13-pomodoro-toast-anchored.png) | 番茄钟 · 启动反馈 | iPad 锚定提示 | `ios/screenshots/ios-pomodoro-polish/toast-ipad-anchored.png` | `BiandanMac/iOS/Sources/IOSPomodoroViews.swift`<br>`BiandanMac/iOS/Sources/IOSFeedback.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | 同 iPhone | - |
| [iphone-pomodoro-blocked.png](06-pomodoro/iphone-pomodoro-blocked.png) | 番茄钟 · 冲突提示 | 已有番茄钟时再点开始：alert「无法开始番茄钟」 | `ios/screenshots/ios-pomodoro-polish/pomodoro-blocked-iphone.png` | `BiandanMac/iOS/Sources/IOSPomodoroGuard.swift`<br>`BiandanMac/iOS/Sources/IOSRootView.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | AlertDialog：查看当前 / 取消；不提供结束并开始新的 | - |
| [ipad13-pomodoro-blocked.png](06-pomodoro/ipad13-pomodoro-blocked.png) | 番茄钟 · 冲突提示 | iPad 同上 | `ios/screenshots/ios-pomodoro-polish/pomodoro-blocked-ipad.png` | `BiandanMac/iOS/Sources/IOSPomodoroGuard.swift`<br>`BiandanMac/iOS/Sources/IOSRootView.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | 同上 | - |
| [iphone-focus-page-idle.png](06-pomodoro/iphone-focus-page-idle.png) | 番茄钟页（改版） | 空闲：时长快捷 + 专注步进 + 今日记录 | `ios/screenshots/ios-pomodoro-polish/focus-page-iphone-idle.png` | `BiandanMac/iOS/Sources/IOSFocusPage.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | 已去掉休息/暂停步进 | - |
| [iphone-focus-page-running.png](06-pomodoro/iphone-focus-page-running.png) | 番茄钟页（改版） | 进行中 | `ios/screenshots/ios-pomodoro-polish/focus-page-iphone-running.png` | `BiandanMac/iOS/Sources/IOSFocusPage.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [iphone-focus-page-paused.png](06-pomodoro/iphone-focus-page-paused.png) | 番茄钟页（改版） | 暂停 | `ios/screenshots/ios-pomodoro-polish/focus-page-iphone-paused.png` | `BiandanMac/iOS/Sources/IOSFocusPage.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [ipad13-focus-page-idle.png](06-pomodoro/ipad13-focus-page-idle.png) | 番茄钟页（改版） | iPad 空闲 | `ios/screenshots/ios-pomodoro-polish/focus-page-ipad-idle.png` | `BiandanMac/iOS/Sources/IOSFocusPage.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [ipad13-focus-page-running.png](06-pomodoro/ipad13-focus-page-running.png) | 番茄钟页（改版） | iPad 进行中 | `ios/screenshots/ios-pomodoro-polish/focus-page-ipad-running.png` | `BiandanMac/iOS/Sources/IOSFocusPage.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [ipad13-focus-page-paused.png](06-pomodoro/ipad13-focus-page-paused.png) | 番茄钟页（改版） | iPad 暂停 | `ios/screenshots/ios-pomodoro-polish/focus-page-ipad-paused.png` | `BiandanMac/iOS/Sources/IOSFocusPage.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | - | - |
| [iphone-focus-picker-next7.png](06-pomodoro/iphone-focus-picker-next7.png) | 番茄钟 · 关联事项选择器 | iPhone：范围「近 7 天」（非今天），按日分组，中文日期 + 相对标签 | `ios/screenshots/ios-fields-and-dates/iphone-focus-picker-next7.png` | `BiandanMac/iOS/Sources/IOSLinkPicker.swift`<br>`BiandanMac/iOS/Sources/IOSFocusPage.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | ModalBottomSheet：搜索框 + 范围 FilterChip + 按日分组 LazyColumn | - |
| [ipad13-focus-picker-next7.png](06-pomodoro/ipad13-focus-picker-next7.png) | 番茄钟 · 关联事项选择器 | iPad：范围「近 7 天」（非今天），按日分组，中文日期 + 相对标签 | `ios/screenshots/ios-fields-and-dates/ipad13-focus-picker-next7.png` | `BiandanMac/iOS/Sources/IOSLinkPicker.swift`<br>`BiandanMac/iOS/Sources/IOSFocusPage.swift` | [ios-pomodoro-global.md](../../../BiandanMac/docs/ios/ios-pomodoro-global.md) | ModalBottomSheet：搜索框 + 范围 FilterChip + 按日分组 LazyColumn | - |

## 07-compose（添加待办）

| 文件 | 页面 | 状态 | 来源路径 | iOS 源码 | 文档 | Android 实现提示 | 备注 |
|---|---|---|---|---|---|---|---|
| [iphone-compose-half.png](07-compose/iphone-compose-half.png) | 添加待办 | 半屏（medium） | `ios/screenshots/compose-edit-settings/iphone17pro-compose.png` | `BiandanMac/iOS/Sources/IOSComposeSheet.swift`<br>`BiandanMac/iOS/Sources/IOSFormParts.swift`<br>`BiandanMac/iOS/Sources/IOSTaskDraft.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | ModalBottomSheet（partially expanded）+ 工具条：清单/象限/收藏/提醒/日期 | - |
| [iphone-compose-full.png](07-compose/iphone-compose-full.png) | 添加待办 | 展开（large）：时间/重复/子任务/地点/备注 | `ios/screenshots/compose-edit-settings/iphone17pro-compose-full.png` | `BiandanMac/iOS/Sources/IOSComposeSheet.swift`<br>`BiandanMac/iOS/Sources/IOSFormParts.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 同一 sheet 展开态 | - |
| [iphone-compose-list-popover.png](07-compose/iphone-compose-list-popover.png) | 添加待办 · 清单选择 | 清单浮层 | `ios/screenshots/compose-edit-settings/iphone17pro-list-popover.png` | `BiandanMac/iOS/Sources/IOSComposeSheet.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | DropdownMenu / 小 Popup | - |
| [iphone-compose-quadrant-popover.png](07-compose/iphone-compose-quadrant-popover.png) | 添加待办 · 象限选择 | 象限气泡（2×2 圆点） | `ios/screenshots/compose-edit-settings/iphone17pro-quadrant-popover.png` | `BiandanMac/iOS/Sources/IOSComposeSheet.swift`<br>`BiandanMac/iOS/Sources/IOSFormParts.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | - | - |
| [ipad13-compose-half.png](07-compose/ipad13-compose-half.png) | 添加待办 | iPad 居中 form sheet | `ios/screenshots/compose-edit-settings/ipad13-compose.png` | `BiandanMac/iOS/Sources/IOSComposeSheet.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 大屏用 Dialog（固定宽 ~540dp） | 弹层不受旧版布局影响 |
| [ipad13-compose-full.png](07-compose/ipad13-compose-full.png) | 添加待办 | iPad 展开 | `ios/screenshots/compose-edit-settings/ipad13-compose-full.png` | `BiandanMac/iOS/Sources/IOSComposeSheet.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | - | - |
| [ipad13-compose-list-popover.png](07-compose/ipad13-compose-list-popover.png) | 添加待办 · 清单选择 | iPad popover | `ios/screenshots/compose-edit-settings/ipad13-list-popover.png` | `BiandanMac/iOS/Sources/IOSComposeSheet.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | - | - |
| [ipad13-compose-quadrant-popover.png](07-compose/ipad13-compose-quadrant-popover.png) | 添加待办 · 象限选择 | iPad popover | `ios/screenshots/compose-edit-settings/ipad13-quadrant-popover.png` | `BiandanMac/iOS/Sources/IOSComposeSheet.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | - | - |
| [iphone-compose-dates.png](07-compose/iphone-compose-dates.png) | 添加待办 · 日期区 | iPhone：开始 / 结束为中文日期，结束日跨年显示「2027年1月3日」，右侧橙色相对标签 | `ios/screenshots/ios-fields-and-dates/iphone-compose-dates.png` | `BiandanMac/iOS/Sources/IOSFormParts.swift`<br>`BiandanMac/iOS/Sources/IOSDateFormat.swift` | [ios-chinese-dates.md](../../../BiandanMac/docs/ios/ios-chinese-dates.md) | 日期用中文格式化，DatePicker 选中后显示「11月24日 周二」+ 相对标签 | - |
| [ipad13-compose-dates.png](07-compose/ipad13-compose-dates.png) | 添加待办 · 日期区 | iPad：开始 / 结束为中文日期，结束日跨年显示「2027年1月3日」，右侧橙色相对标签 | `ios/screenshots/ios-fields-and-dates/ipad13-compose-dates.png` | `BiandanMac/iOS/Sources/IOSFormParts.swift`<br>`BiandanMac/iOS/Sources/IOSDateFormat.swift` | [ios-chinese-dates.md](../../../BiandanMac/docs/ios/ios-chinese-dates.md) | 日期用中文格式化，DatePicker 选中后显示「11月24日 周二」+ 相对标签 | - |
| [iphone-compose-more.png](07-compose/iphone-compose-more.png) | 添加待办 · 更多选项 | iPhone：展开：时间提醒（日期 + 时刻）、纬度 / 经度 | `ios/screenshots/ios-fields-and-dates/iphone-compose-more.png` | `BiandanMac/iOS/Sources/IOSFieldEditors.swift`<br>`BiandanMac/iOS/Sources/IOSComposeSheet.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 折叠区，默认收起 | - |
| [ipad13-compose-more.png](07-compose/ipad13-compose-more.png) | 添加待办 · 更多选项 | iPad：展开：时间提醒（日期 + 时刻）、纬度 / 经度 | `ios/screenshots/ios-fields-and-dates/ipad13-compose-more.png` | `BiandanMac/iOS/Sources/IOSFieldEditors.swift`<br>`BiandanMac/iOS/Sources/IOSComposeSheet.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 折叠区，默认收起 | - |

## 08-detail-edit（详情与编辑）

| 文件 | 页面 | 状态 | 来源路径 | iOS 源码 | 文档 | Android 实现提示 | 备注 |
|---|---|---|---|---|---|---|---|
| [iphone-detail-default.png](08-detail-edit/iphone-detail-default.png) | 待办详情/编辑 | iPhone 全屏 | `ios/screenshots/compose-edit-settings/iphone17pro-detail.png` | `BiandanMac/iOS/Sources/IOSTaskDetail.swift`<br>`BiandanMac/iOS/Sources/IOSFormParts.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 全屏 Activity/Navigation 目的地；保存按变化分组写入 | - |
| [ipad13-detail-default.png](08-detail-edit/ipad13-detail-default.png) | 待办详情/编辑 | iPad 居中表单 sheet（替代旧三栏内嵌详情） | `ios/screenshots/ipad-redesign/ipad13-p-detail.png` | `BiandanMac/iOS/Sources/IOSTaskDetail.swift`<br>`BiandanMac/iOS/Sources/IOSPresentationState.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | Dialog / 大屏 Sheet | 分辨率较低 |
| [iphone-delete-confirm-single.png](08-detail-edit/iphone-delete-confirm-single.png) | 删除确认 | iPhone 单次任务（半屏 sheet，按内容高度） | `ios/screenshots/ios-delete-and-settings/iphone-delete-single.png` | `BiandanMac/iOS/Sources/IOSDeleteConfirm.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | Android 对应：删除确认用 ModalBottomSheet / 平板 Dialog | - |
| [iphone-delete-confirm-repeat.png](08-detail-edit/iphone-delete-confirm-repeat.png) | 删除确认 | iPhone 重复任务（三种范围） | `ios/screenshots/ios-delete-and-settings/iphone-delete-repeat.png` | `BiandanMac/iOS/Sources/IOSDeleteConfirm.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | Android 对应：删除确认用 ModalBottomSheet / 平板 Dialog | - |
| [ipad-delete-confirm-single.png](08-detail-edit/ipad-delete-confirm-single.png) | 删除确认 | iPad 单次任务（居中紧凑表单，约 440pt 宽） | `ios/screenshots/ios-delete-and-settings/ipad-delete-single.png` | `BiandanMac/iOS/Sources/IOSDeleteConfirm.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | Android 对应：删除确认用 ModalBottomSheet / 平板 Dialog | - |
| [ipad-delete-confirm-repeat.png](08-detail-edit/ipad-delete-confirm-repeat.png) | 删除确认 | iPad 重复任务 | `ios/screenshots/ios-delete-and-settings/ipad-delete-repeat.png` | `BiandanMac/iOS/Sources/IOSDeleteConfirm.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | Android 对应：删除确认用 ModalBottomSheet / 平板 Dialog | - |
| [iphone-detail-time.png](08-detail-edit/iphone-detail-time.png) | 详情编辑 · 时间 | iPhone：起止日期、指定时刻、重复入口 | `ios/screenshots/ios-fields-and-dates/iphone-detail-time.png` | `BiandanMac/iOS/Sources/IOSTaskDetail.swift`<br>`BiandanMac/iOS/Sources/IOSFieldEditors.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 分组折叠行，没有每组独立保存按钮 | - |
| [ipad13-detail-time.png](08-detail-edit/ipad13-detail-time.png) | 详情编辑 · 时间 | iPad：起止日期、指定时刻、重复入口 | `ios/screenshots/ios-fields-and-dates/ipad13-detail-time.png` | `BiandanMac/iOS/Sources/IOSTaskDetail.swift`<br>`BiandanMac/iOS/Sources/IOSFieldEditors.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 分组折叠行，没有每组独立保存按钮 | - |
| [iphone-detail-remind.png](08-detail-edit/iphone-detail-remind.png) | 详情编辑 · 时间提醒 | iPhone：提醒开关 + 提醒于 + 提醒时刻 | `ios/screenshots/ios-fields-and-dates/iphone-detail-remind.png` | `BiandanMac/iOS/Sources/IOSTaskDetail.swift`<br>`BiandanMac/iOS/Sources/IOSFieldEditors.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 分组折叠行，没有每组独立保存按钮 | - |
| [ipad13-detail-remind.png](08-detail-edit/ipad13-detail-remind.png) | 详情编辑 · 时间提醒 | iPad：提醒开关 + 提醒于 + 提醒时刻 | `ios/screenshots/ios-fields-and-dates/ipad13-detail-remind.png` | `BiandanMac/iOS/Sources/IOSTaskDetail.swift`<br>`BiandanMac/iOS/Sources/IOSFieldEditors.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 分组折叠行，没有每组独立保存按钮 | - |
| [iphone-detail-location.png](08-detail-edit/iphone-detail-location.png) | 详情编辑 · 地点 | iPhone：地点名、重新选点、纬度 / 经度、到达地点时提醒 | `ios/screenshots/ios-fields-and-dates/iphone-detail-location.png` | `BiandanMac/iOS/Sources/IOSTaskDetail.swift`<br>`BiandanMac/iOS/Sources/IOSFieldEditors.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 分组折叠行，没有每组独立保存按钮 | - |
| [ipad13-detail-location.png](08-detail-edit/ipad13-detail-location.png) | 详情编辑 · 地点 | iPad：地点名、重新选点、纬度 / 经度、到达地点时提醒 | `ios/screenshots/ios-fields-and-dates/ipad13-detail-location.png` | `BiandanMac/iOS/Sources/IOSTaskDetail.swift`<br>`BiandanMac/iOS/Sources/IOSFieldEditors.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 分组折叠行，没有每组独立保存按钮 | - |
| [iphone-detail-goal.png](08-detail-edit/iphone-detail-goal.png) | 详情编辑 · 完成目标 | iPhone：按次数 / 子任务分段，子任务清单 | `ios/screenshots/ios-fields-and-dates/iphone-detail-goal.png` | `BiandanMac/iOS/Sources/IOSTaskDetail.swift`<br>`BiandanMac/iOS/Sources/IOSFieldEditors.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 分组折叠行，没有每组独立保存按钮 | - |
| [ipad13-detail-goal.png](08-detail-edit/ipad13-detail-goal.png) | 详情编辑 · 完成目标 | iPad：按次数 / 子任务分段，子任务清单 | `ios/screenshots/ios-fields-and-dates/ipad13-detail-goal.png` | `BiandanMac/iOS/Sources/IOSTaskDetail.swift`<br>`BiandanMac/iOS/Sources/IOSFieldEditors.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 分组折叠行，没有每组独立保存按钮 | - |
| [iphone-detail-repeat.png](08-detail-edit/iphone-detail-repeat.png) | 详情编辑 · 重复 | iPhone：每周重复任务：时间分组中的重复行与习惯开关 | `ios/screenshots/ios-fields-and-dates/iphone-detail-repeat.png` | `BiandanMac/iOS/Sources/IOSTaskDetail.swift`<br>`BiandanMac/iOS/Sources/IOSFieldEditors.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 分组折叠行，没有每组独立保存按钮 | - |
| [ipad13-detail-repeat.png](08-detail-edit/ipad13-detail-repeat.png) | 详情编辑 · 重复 | iPad：每周重复任务：时间分组中的重复行与习惯开关 | `ios/screenshots/ios-fields-and-dates/ipad13-detail-repeat.png` | `BiandanMac/iOS/Sources/IOSTaskDetail.swift`<br>`BiandanMac/iOS/Sources/IOSFieldEditors.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 分组折叠行，没有每组独立保存按钮 | - |

## 09-quick-actions（快捷操作）

| 文件 | 页面 | 状态 | 来源路径 | iOS 源码 | 文档 | Android 实现提示 | 备注 |
|---|---|---|---|---|---|---|---|
| [iphone-rows-default.png](09-quick-actions/iphone-rows-default.png) | 快捷操作 · 行内图标 | **已过时**：每行底部 4 图标：改期/分类/收藏/更多（现为 5 图标，见 iphone-rows-inline-quadrant.png） | `ios/screenshots/quick-actions/iphone17pro-rows.png` | `BiandanMac/iOS/Sources/IOSQuickActionViews.swift`<br>`BiandanMac/iOS/Sources/IOSQuickActions.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | Row 内 4 个 IconButton（可见 28dp，触控区 48dp） | - |
| [iphone-rows-inline-quadrant.png](09-quick-actions/iphone-rows-inline-quadrant.png) | 快捷操作 · 行内图标 | **已过时**：每行 5 图标：改期/分类/收藏/移到象限（四宫格，着当前象限色）/更多（见 iphone-rows-7icons.png） | `ios/screenshots/ios-inline-quadrant/iphone-list.png` | `BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 象限图标点开 DropdownMenu，四项带色点、当前项打勾（iOS 现已改为自定义选择块，旧系统 Menu 样式已过时） | 菜单展开态未截（simctl 不能点按） |
| [iphone-panel-default.png](09-quick-actions/iphone-panel-default.png) | 快捷操作 · 面板 | 半屏 sheet（重复任务显示「只改这一次」） | `ios/screenshots/quick-actions/iphone17pro-panel.png` | `BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | ModalBottomSheet | - |
| [ipad13-panel-default.png](09-quick-actions/ipad13-panel-default.png) | 快捷操作 · 面板 | iPad popover（含番茄钟与底部四钮） | `ios/screenshots/quick-actions/ipad13-panel.png` | `BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 锚定 Popup | 弹层不受旧版布局影响 |
| [iphone-rows-7icons.png](09-quick-actions/iphone-rows-7icons.png) | 快捷操作 · 行内图标 | 每行 7 图标：改期/分类/收藏/象限/番茄钟/删除（红）/更多 | `ios/screenshots/ios-pomodoro-polish/rows-7icons-iphone.png` | `BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | IconButton 行；窄宽按 象限→改期→分类→收藏→番茄钟 收进更多 | 窄宽收纳只有单测，无截图 |
| [ipad13-rows-7icons.png](09-quick-actions/ipad13-rows-7icons.png) | 快捷操作 · 行内图标 | iPad 单列，每行 7 图标 | `ios/screenshots/ios-pomodoro-polish/rows-7icons-ipad.png` | `BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 同上 | - |
| [rowpop-iphone-pomodoro-ready.png](09-quick-actions/rowpop-iphone-pomodoro-ready.png) | 快捷操作 · 行内弹出（iPhone 17 Pro） | 番茄钟选择块 · 可开始（25 高亮） | `ios/screenshots/ios-row-popovers/iphone-pomodoro-ready.png` | `BiandanMac/iOS/Sources/IOSRowPickers.swift`<br>`BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 锚定在图标上的小 Popup（不用 Sheet） | 触感、真机点击未验证 |
| [rowpop-iphone-pomodoro-running-here.png](09-quick-actions/rowpop-iphone-pomodoro-running-here.png) | 快捷操作 · 行内弹出（iPhone 17 Pro） | 番茄钟选择块 · 本项进行中（剩余时间 + 打开控制面板） | `ios/screenshots/ios-row-popovers/iphone-pomodoro-running-here.png` | `BiandanMac/iOS/Sources/IOSRowPickers.swift`<br>`BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 锚定在图标上的小 Popup（不用 Sheet） | 触感、真机点击未验证 |
| [rowpop-iphone-pomodoro-blocked.png](09-quick-actions/rowpop-iphone-pomodoro-blocked.png) | 快捷操作 · 行内弹出（iPhone 17 Pro） | 番茄钟选择块 · 被其他事项占用（说明 + 查看当前番茄钟） | `ios/screenshots/ios-row-popovers/iphone-pomodoro-blocked.png` | `BiandanMac/iOS/Sources/IOSRowPickers.swift`<br>`BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 锚定在图标上的小 Popup（不用 Sheet） | 触感、真机点击未验证 |
| [rowpop-iphone-date.png](09-quick-actions/rowpop-iphone-date.png) | 快捷操作 · 行内弹出（iPhone 17 Pro） | 改期选择块（今天/明天/无日期，当前日期高亮，日期小字） | `ios/screenshots/ios-row-popovers/iphone-date.png` | `BiandanMac/iOS/Sources/IOSRowPickers.swift`<br>`BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 锚定在图标上的小 Popup（不用 Sheet） | 触感、真机点击未验证 |
| [rowpop-iphone-list.png](09-quick-actions/rowpop-iphone-list.png) | 快捷操作 · 行内弹出（iPhone 17 Pro） | 移到分类选择块（色点 + 名称，当前项打勾，末尾新建分类） | `ios/screenshots/ios-row-popovers/iphone-list.png` | `BiandanMac/iOS/Sources/IOSRowPickers.swift`<br>`BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 锚定在图标上的小 Popup（不用 Sheet） | 触感、真机点击未验证 |
| [rowpop-iphone-quadrant.png](09-quick-actions/rowpop-iphone-quadrant.png) | 快捷操作 · 行内弹出（iPhone 17 Pro） | 移到象限选择块（2×2 色块，当前象限勾选） | `ios/screenshots/ios-row-popovers/iphone-quadrant.png` | `BiandanMac/iOS/Sources/IOSRowPickers.swift`<br>`BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 锚定在图标上的小 Popup（不用 Sheet） | 触感、真机点击未验证 |
| [rowpop-ipad-pomodoro-ready.png](09-quick-actions/rowpop-ipad-pomodoro-ready.png) | 快捷操作 · 行内弹出（iPad 13） | 番茄钟选择块 · 可开始（25 高亮） | `ios/screenshots/ios-row-popovers/ipad-pomodoro-ready.png` | `BiandanMac/iOS/Sources/IOSRowPickers.swift`<br>`BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 锚定在图标上的小 Popup（不用 Sheet） | 触感、真机点击未验证 |
| [rowpop-ipad-pomodoro-running-here.png](09-quick-actions/rowpop-ipad-pomodoro-running-here.png) | 快捷操作 · 行内弹出（iPad 13） | 番茄钟选择块 · 本项进行中（剩余时间 + 打开控制面板） | `ios/screenshots/ios-row-popovers/ipad-pomodoro-running-here.png` | `BiandanMac/iOS/Sources/IOSRowPickers.swift`<br>`BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 锚定在图标上的小 Popup（不用 Sheet） | 触感、真机点击未验证 |
| [rowpop-ipad-pomodoro-blocked.png](09-quick-actions/rowpop-ipad-pomodoro-blocked.png) | 快捷操作 · 行内弹出（iPad 13） | 番茄钟选择块 · 被其他事项占用（说明 + 查看当前番茄钟） | `ios/screenshots/ios-row-popovers/ipad-pomodoro-blocked.png` | `BiandanMac/iOS/Sources/IOSRowPickers.swift`<br>`BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 锚定在图标上的小 Popup（不用 Sheet） | 触感、真机点击未验证 |
| [rowpop-ipad-date.png](09-quick-actions/rowpop-ipad-date.png) | 快捷操作 · 行内弹出（iPad 13） | 改期选择块（今天/明天/无日期，当前日期高亮，日期小字） | `ios/screenshots/ios-row-popovers/ipad-date.png` | `BiandanMac/iOS/Sources/IOSRowPickers.swift`<br>`BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 锚定在图标上的小 Popup（不用 Sheet） | 触感、真机点击未验证 |
| [rowpop-ipad-list.png](09-quick-actions/rowpop-ipad-list.png) | 快捷操作 · 行内弹出（iPad 13） | 移到分类选择块（色点 + 名称，当前项打勾，末尾新建分类） | `ios/screenshots/ios-row-popovers/ipad-list.png` | `BiandanMac/iOS/Sources/IOSRowPickers.swift`<br>`BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 锚定在图标上的小 Popup（不用 Sheet） | 触感、真机点击未验证 |
| [rowpop-ipad-quadrant.png](09-quick-actions/rowpop-ipad-quadrant.png) | 快捷操作 · 行内弹出（iPad 13） | 移到象限选择块（2×2 色块，当前象限勾选） | `ios/screenshots/ios-row-popovers/ipad-quadrant.png` | `BiandanMac/iOS/Sources/IOSRowPickers.swift`<br>`BiandanMac/iOS/Sources/IOSQuickActionViews.swift` | [ios-quick-actions.md](../../../BiandanMac/docs/ios/ios-quick-actions.md) | 锚定在图标上的小 Popup（不用 Sheet） | 触感、真机点击未验证 |

## 10-smart-add（智能添加）

| 文件 | 页面 | 状态 | 来源路径 | iOS 源码 | 文档 | Android 实现提示 | 备注 |
|---|---|---|---|---|---|---|---|
| [iphone-smart-add-input.png](10-smart-add/iphone-smart-add-input.png) | 智能添加 | 输入步骤 | `ios/screenshots/ios-fixes/iphone-smart-add.png` | `BiandanMac/iOS/Sources/IOSSmartAddView.swift`<br>`BiandanMac/iOS/Sources/IOSSmartAddEngine.swift` | [ios-fixes-and-smart-add.md](../../../BiandanMac/docs/ios/ios-fixes-and-smart-add.md) | 两步表单：输入 → 候选预览 | - |
| [iphone-smart-add-result.png](10-smart-add/iphone-smart-add-result.png) | 智能添加 | 预览步骤：候选卡片可勾选/改字段 | `ios/screenshots/ios-fixes/iphone-smart-add-result.png` | `BiandanMac/iOS/Sources/IOSSmartAddView.swift` | [ios-fixes-and-smart-add.md](../../../BiandanMac/docs/ios/ios-fixes-and-smart-add.md) | - | - |
| [ipad13-smart-add-input.png](10-smart-add/ipad13-smart-add-input.png) | 智能添加 | iPad 输入步骤 | `ios/screenshots/ipad-redesign/ipad13-p-smart-add.png` | `BiandanMac/iOS/Sources/IOSSmartAddView.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | - | 分辨率较低 |
| [ipad13-smart-add-result.png](10-smart-add/ipad13-smart-add-result.png) | 智能添加 | iPad 预览步骤 | `ios/screenshots/ios-fixes/ipad-smart-add-result.png` | `BiandanMac/iOS/Sources/IOSSmartAddView.swift` | [ios-fixes-and-smart-add.md](../../../BiandanMac/docs/ios/ios-fixes-and-smart-add.md) | - | 弹层不受旧版布局影响；背景为旧布局 |

## 11-settings（设置）

| 文件 | 页面 | 状态 | 来源路径 | iOS 源码 | 文档 | Android 实现提示 | 备注 |
|---|---|---|---|---|---|---|---|
| [iphone-settings-default.png](11-settings/iphone-settings-default.png) | 设置 | 主页顶部：分组卡片 | `ios/screenshots/compose-edit-settings/iphone17pro-settings.png` | `BiandanMac/iOS/Sources/IOSSettingsView.swift`<br>`BiandanMac/iOS/Sources/IOSSettingsRows.swift` | [ios-compose-edit-settings.md](../../../BiandanMac/docs/ios/ios-compose-edit-settings.md) | 设置页：分组卡片 + ListItem | 此图早于「时光轴开关」「发送测试通知」两行 |
| [iphone-settings-test-notification.png](11-settings/iphone-settings-test-notification.png) | 设置 | 「外观与显示」：时光轴开关 + 发送测试通知 | `ios/screenshots/ios-sidebar-timeline-notify/iphone-settings-test-notification.png` | `BiandanMac/iOS/Sources/IOSSettingsRows.swift`<br>`BiandanMac/iOS/Sources/IOSTestNotification.swift` | [ios-sidebar-timeline-notify.md](../../../BiandanMac/docs/ios/ios-sidebar-timeline-notify.md) | - | 系统授权弹窗盖在页面上 |
| [iphone-settings-ai-decision.png](11-settings/iphone-settings-ai-decision.png) | 设置 · AI 智能识别 | 含「AI 决策（可选）」 | `ios/screenshots/ios-fixes/iphone-settings-ai-decision.png` | `BiandanMac/iOS/Sources/IOSSettingsSheets.swift` | [ios-fixes-and-smart-add.md](../../../BiandanMac/docs/ios/ios-fixes-and-smart-add.md) | 二级页 | - |
| [ipad13-settings-default.png](11-settings/ipad13-settings-default.png) | 设置 | **已过时**（iPad 设置已改全屏，见 ipad13-settings-home）iPad form sheet | `ios/screenshots/ipad-redesign/ipad13-p-settings.png` | `BiandanMac/iOS/Sources/IOSSettingsView.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | - | 分辨率较低 |
| [ipad13-settings-ai-decision.png](11-settings/ipad13-settings-ai-decision.png) | 设置 · AI 智能识别 | **已过时**（iPad 设置已改全屏，见 ipad13-settings-home）iPad，含决策模型 | `ios/screenshots/ios-fixes/ipad-settings-ai-decision.png` | `BiandanMac/iOS/Sources/IOSSettingsSheets.swift` | [ios-fixes-and-smart-add.md](../../../BiandanMac/docs/ios/ios-fixes-and-smart-add.md) | - | 弹层不受旧版布局影响 |
| [ipad13-settings-test-notification.png](11-settings/ipad13-settings-test-notification.png) | 设置 | **已过时**（iPad 设置已改全屏，见 ipad13-settings-home）iPad：时光轴开关 + 测试通知 | `ios/screenshots/ios-sidebar-timeline-notify/ipad-settings-test-notification.png` | `BiandanMac/iOS/Sources/IOSSettingsRows.swift` | [ios-sidebar-timeline-notify.md](../../../BiandanMac/docs/ios/ios-sidebar-timeline-notify.md) | - | 背景为旧布局 |
| [ipad13-settings-home.png](11-settings/ipad13-settings-home.png) | 设置 | iPad 全屏设置首页（左栏分区，右栏账号） | `ios/screenshots/ios-delete-and-settings/ipad-settings-home.png` | `BiandanMac/iOS/Sources/IOSSettingsPad.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | 平板：左分区列表 + 右详情（NavigationRail + 详情窗格） | - |
| [ipad13-settings-import.png](11-settings/ipad13-settings-import.png) | 设置 · 导入日程 | iPad 全屏设置 · 右栏内的二级页 | `ios/screenshots/ios-delete-and-settings/ipad-settings-import.png` | `BiandanMac/iOS/Sources/IOSSettingsPad.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | 平板：左分区列表 + 右详情（NavigationRail + 详情窗格） | - |
| [ipad13-settings-stats.png](11-settings/ipad13-settings-stats.png) | 设置 · 统计 | iPad 全屏设置 · 右栏内的二级页 | `ios/screenshots/ios-delete-and-settings/ipad-settings-stats.png` | `BiandanMac/iOS/Sources/IOSSettingsPad.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | 平板：左分区列表 + 右详情（NavigationRail + 详情窗格） | - |

## 12-drawer-sidebar（抽屉与侧栏）

| 文件 | 页面 | 状态 | 来源路径 | iOS 源码 | 文档 | Android 实现提示 | 备注 |
|---|---|---|---|---|---|---|---|
| [iphone-drawer-default.png](12-drawer-sidebar/iphone-drawer-default.png) | 抽屉（左上角展开） | 「视图」「分类」两组 + 角标 | `ios/screenshots/ios-sidebar-timeline-notify/iphone-drawer.png` | `BiandanMac/iOS/Sources/IOSDrawer.swift`<br>`BiandanMac/iOS/Sources/IOSDrawerModel.swift` | [ios-sidebar-timeline-notify.md](../../../BiandanMac/docs/ios/ios-sidebar-timeline-notify.md) | ModalNavigationDrawer（宽约 80%） | - |
| [iphone-conflicts-default.png](12-drawer-sidebar/iphone-conflicts-default.png) | 日程冲突 | 冲突列表（红色角标入口） | `ios/screenshots/ios-sidebar-timeline-notify/iphone-conflicts.png` | `BiandanMac/iOS/Sources/IOSListPage.swift`<br>`BiandanMac/Sources/BiandanMac/Views/ConflictListView.swift` | [ios-sidebar-timeline-notify.md](../../../BiandanMac/docs/ios/ios-sidebar-timeline-notify.md) | - | - |
| [ipad13-sidebar-open.png](12-drawer-sidebar/ipad13-sidebar-open.png) | iPad 侧栏 | 覆盖式侧栏展开 | `ios/screenshots/ipad-redesign/ipad13-p-sidebar.png` | `BiandanMac/iOS/Sources/IOSPadSidebar.swift`<br>`BiandanMac/iOS/Sources/IOSPadShell.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | PermanentNavigationDrawer（Expanded）/ ModalNavigationDrawer（Medium） | 分辨率较低 |
| [ipad13-conflicts-default.png](12-drawer-sidebar/ipad13-conflicts-default.png) | 日程冲突 | iPad | `ios/screenshots/ios-sidebar-timeline-notify/ipad-conflicts.png` | `BiandanMac/iOS/Sources/IOSListPage.swift` | [ios-sidebar-timeline-notify.md](../../../BiandanMac/docs/ios/ios-sidebar-timeline-notify.md) | - | 背景为旧布局 |

## 13-timeline（时光轴）

| 文件 | 页面 | 状态 | 来源路径 | iOS 源码 | 文档 | Android 实现提示 | 备注 |
|---|---|---|---|---|---|---|---|
| [iphone-timeline-collapsed.png](13-timeline/iphone-timeline-collapsed.png) | 时光轴 | 折叠（iPhone 默认） | `ios/screenshots/ios-sidebar-timeline-notify/iphone-list-collapsed.png` | `BiandanMac/iOS/Sources/IOSTimelineCard.swift`<br>`BiandanMac/iOS/Sources/IOSTimelinePrefs.swift` | [ios-sidebar-timeline-notify.md](../../../BiandanMac/docs/ios/ios-sidebar-timeline-notify.md) | 可折叠 Card + 自绘时间轴 Canvas | - |
| [iphone-timeline-expanded.png](13-timeline/iphone-timeline-expanded.png) | 时光轴 | 展开：今天/近7天/本月范围 | `ios/screenshots/ios-sidebar-timeline-notify/iphone-list-expanded.png` | `BiandanMac/iOS/Sources/IOSTimelineCard.swift` | [ios-sidebar-timeline-notify.md](../../../BiandanMac/docs/ios/ios-sidebar-timeline-notify.md) | - | - |
| [iphone-timeline-bubble.png](13-timeline/iphone-timeline-bubble.png) | 时光轴 | 点按圆点弹出气泡（标题/区间/状态/查看详情） | `ios/screenshots/ios-sidebar-timeline-notify/iphone-list-bubble.png` | `BiandanMac/iOS/Sources/IOSTimelineCard.swift` | [ios-sidebar-timeline-notify.md](../../../BiandanMac/docs/ios/ios-sidebar-timeline-notify.md) | Popup（触屏无悬停） | - |
| [iphone-timeline-off.png](13-timeline/iphone-timeline-off.png) | 时光轴 | 设置中关闭后 | `ios/screenshots/ios-sidebar-timeline-notify/iphone-timeline-off.png` | `BiandanMac/iOS/Sources/IOSTimelinePrefs.swift` | [ios-sidebar-timeline-notify.md](../../../BiandanMac/docs/ios/ios-sidebar-timeline-notify.md) | - | - |

## 14-ipad-tablet（平板与窄窗口变体）

| 文件 | 页面 | 状态 | 来源路径 | iOS 源码 | 文档 | Android 实现提示 | 备注 |
|---|---|---|---|---|---|---|---|
| [ipad13-list-single-column.png](14-ipad-tablet/ipad13-list-single-column.png) | iPad 13 竖屏清单 | 单列 List，内容居中最大 800pt，时光轴在顶部 | `ios/screenshots/ios-inline-quadrant/ipad13-list.png` | `BiandanMac/iOS/Sources/IOSPadShell.swift`<br>`BiandanMac/iOS/Sources/IOSPadLayout.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | 平板同样一行一张卡片，内容限宽 800dp | 取代旧 2 列网格图 |
| [fab-ipad-pinned-sidebar.png](14-ipad-tablet/fab-ipad-pinned-sidebar.png) | iPad 常驻侧栏 | + 在最上端：只在内容区，不进入侧栏、不压导航栏 | `ios/screenshots/ios-draggable-fab/ipad-pinned-sidebar-left0.png` | `BiandanMac/iOS/Sources/IOSFloatingAdd.swift`<br>`BiandanMac/iOS/Sources/IOSFabLayout.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | Android 对应：可拖动 FAB（吸附左右边，位置相对比例持久化） | 模拟器无法验证拖动，左侧位置由 BIANDAN_IOS_FAB 预置 |
| [fab-ipad-quadrant-left04.png](14-ipad-tablet/fab-ipad-quadrant-left04.png) | iPad 四象限 | + 在左侧中部 | `ios/screenshots/ios-draggable-fab/ipad-quadrant-left04.png` | `BiandanMac/iOS/Sources/IOSFloatingAdd.swift`<br>`BiandanMac/iOS/Sources/IOSFabLayout.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | Android 对应：可拖动 FAB（吸附左右边，位置相对比例持久化） | 模拟器无法验证拖动，左侧位置由 BIANDAN_IOS_FAB 预置 |
| [fab-ipad-calendar-year.png](14-ipad-tablet/fab-ipad-calendar-year.png) | iPad 日历年视图 | + 在日面板上方，年视图底部留白 | `ios/screenshots/ios-draggable-fab/ipad-calendar-year.png` | `BiandanMac/iOS/Sources/IOSFloatingAdd.swift`<br>`BiandanMac/iOS/Sources/IOSFabLayout.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | Android 对应：可拖动 FAB（吸附左右边，位置相对比例持久化） | 模拟器无法验证拖动，左侧位置由 BIANDAN_IOS_FAB 预置 |
| [fab-iphone-calendar-month.png](14-ipad-tablet/fab-iphone-calendar-month.png) | iPhone 日历月视图 | + 停在日面板条上方，不盖展开箭头 | `ios/screenshots/ios-draggable-fab/iphone-calendar-month.png` | `BiandanMac/iOS/Sources/IOSFloatingAdd.swift`<br>`BiandanMac/iOS/Sources/IOSFabLayout.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | Android 对应：可拖动 FAB（吸附左右边，位置相对比例持久化） | 模拟器无法验证拖动，左侧位置由 BIANDAN_IOS_FAB 预置 |
| [ipad13-calendar-day-single-column.png](14-ipad-tablet/ipad13-calendar-day-single-column.png) | iPad 13 日历周视图当天列表 | 单列，限宽 800pt | `ios/screenshots/ios-inline-quadrant/ipad13-calendar-day-panel.png` | `BiandanMac/iOS/Sources/IOSCalendarPage.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | - | - |
| [ipad11-list-default.png](14-ipad-tablet/ipad11-list-default.png) | iPad 11 竖屏 | **已过时**：清单（旧网格布局，现为单列） | `ios/screenshots/ipad-redesign/ipad11-p-list.png` | `BiandanMac/iOS/Sources/IOSLayoutMode.swift`<br>`BiandanMac/iOS/Sources/IOSGridLayout.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | WindowSizeClass Medium | 分辨率较低 |
| [ipad11-quadrant-default.png](14-ipad-tablet/ipad11-quadrant-default.png) | iPad 11 竖屏 | 四象限 | `ios/screenshots/ipad-redesign/ipad11-p-quadrant.png` | `BiandanMac/iOS/Sources/IOSQuadrantPage.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | - | 分辨率较低 |
| [ipad13-list-narrow-w500.png](14-ipad-tablet/ipad13-list-narrow-w500.png) | iPad 窄窗口 | 宽 < 640 回退到 iPhone 外壳（悬浮底栏 + 抽屉） | `ios/screenshots/ipad-redesign/ipad13-w500-list.png` | `BiandanMac/iOS/Sources/IOSLayoutMode.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | WindowSizeClass Compact 回退手机布局（折叠屏外屏同理） | 分辨率较低 |
| [ipad13-settings-home.png](14-ipad-tablet/ipad13-settings-home.png) | 设置 | iPad 全屏设置首页（左栏分区，右栏账号） | `ios/screenshots/ios-delete-and-settings/ipad-settings-home.png` | `BiandanMac/iOS/Sources/IOSSettingsPad.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | 平板：左分区列表 + 右详情（NavigationRail + 详情窗格） | - |
| [ipad13-settings-import.png](14-ipad-tablet/ipad13-settings-import.png) | 设置 · 导入日程 | iPad 全屏设置 · 右栏内的二级页 | `ios/screenshots/ios-delete-and-settings/ipad-settings-import.png` | `BiandanMac/iOS/Sources/IOSSettingsPad.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | 平板：左分区列表 + 右详情（NavigationRail + 详情窗格） | - |
| [ipad13-settings-stats.png](14-ipad-tablet/ipad13-settings-stats.png) | 设置 · 统计 | iPad 全屏设置 · 右栏内的二级页 | `ios/screenshots/ios-delete-and-settings/ipad-settings-stats.png` | `BiandanMac/iOS/Sources/IOSSettingsPad.swift` | [ios-ipad-redesign.md](../../../BiandanMac/docs/ios/ios-ipad-redesign.md) | 平板：左分区列表 + 右详情（NavigationRail + 详情窗格） | - |


## 15-import、16-stats
来源 `BiandanMac/docs/ios/screenshots/ios-import-stats/`，文档 [ios-import-and-stats.md](../../../BiandanMac/docs/ios/ios-import-and-stats.md)。iOS 源码文件名以仓库实际为准（该文档“代码”一节）。

### 15-import
| 文件 | 页面 / 状态 | iOS 源码 | Android 提示 |
|---|---|---|---|
| [iphone-import-settings-entry.png](15-import/iphone-import-settings-entry.png) | 设置里的「导入日程」入口 | `IOSSettingsView.swift` | 设置列表项 → 二级页（`IOSSettingsRows.swift`） |
| [iphone-import-list.png](15-import/iphone-import-list.png) | 已导入列表：每项显示自己的同步周期、分类、上次同步 | `BiandanMac/iOS/Sources/IOSImportHubView.swift` | LazyColumn + 卡片，右侧 DropdownMenu |
| [iphone-import-add-period.png](15-import/iphone-import-add-period.png) | 添加向导最后一步：选同步周期 | `IOSImportAddSheet.swift`（IOSImportPeriodList） | ModalBottomSheet + 单选列表 |
| [iphone-import-log.png](15-import/iphone-import-log.png) | 同步日志 | `IOSImportEditSheet.swift`（日志） | LazyColumn |
| [ipad-import-settings-entry.png](15-import/ipad-import-settings-entry.png) | iPad 设置入口 | 同上 | 大屏表单 sheet |
| [ipad-import-list.png](15-import/ipad-import-list.png) | iPad 已导入列表 | 同上 | 大屏卡片网格 |
| [ipad-import-add-period.png](15-import/ipad-import-add-period.png) | iPad 添加向导选周期 | `IOSImportAddSheet.swift`（IOSImportPeriodList） | Dialog 表单 |
| [ipad-import-log.png](15-import/ipad-import-log.png) | iPad 同步日志 | 同上 | 大屏列表 |

### 16-stats
| 文件 | 页面 / 状态 | iOS 源码 | Android 提示 |
|---|---|---|---|
| [iphone-stats.png](16-stats/iphone-stats.png) | 统计：任务页 | `IOSStatsView.swift`、`IOSStatsCards.swift` | Compose Canvas / Vico 图表 |
| [iphone-stats-ai.png](16-stats/iphone-stats-ai.png) | 统计：AI 识别页 | 同上 | 分段控件 + 图表 |
| [ipad-stats.png](16-stats/ipad-stats.png) | iPad 统计：任务页 | 同上 | 大屏双列 |
| [ipad-stats-ai.png](16-stats/ipad-stats-ai.png) | iPad 统计：AI 识别页 | 同上 | 大屏双列 |

统计只截了任务和 AI 识别两页；AI 决策、导入同步等统计页没有截图。

## 舍弃的截图及理由

以最新状态为准。

| 来源 | 张数 | 理由 |
|---|---:|---|
| `ios/screenshots/` 根目录的 `iphone-*.png`、`ipad-*.png`（login 除外）和 `screenshots/ios-redesign/*`（12 张） | 约 24 | 最初改版的截图（`ui-redesign.md`）。底栏下方透出列表、iPad 仍是三栏，均已被后续修复覆盖。`ios-redesign/ipad-drawer.png` 与 `ipad-quadrant.png` 文件内容完全相同。`iphone-main.png`、`ipad-main.png` 是更早的空数据预览界面，已废弃。 |
| `ios-fixes/` 的 `iphone-tab0-list`、`iphone-tab1-calendar`、`iphone-tab2-quadrant`、`iphone-cal-week`、`iphone-quadrant` | 5 | 被 `ios-sidebar-timeline-notify` 中带时光轴的同页截图覆盖。 |
| `ios-fixes/` 的 `ipad-list`、`ipad-quadrant`、`ipad-cal-month`、`ipad-cal-year`、`ipad-smart-add` | 5 | iPad 旧三栏布局，由 `ipad-redesign` 的 `ipad13-p-*` 取代。 |
| `ios-sidebar-timeline-notify/` 的 `ipad-list-*`、`ipad-cal-*`、`ipad-quadrant`、`ipad-timeline-off` | 7 | 同上，iPad 旧布局。 |
| iPad 小窗设置截图（`11-settings/ipad13-settings-default`、`-ai-decision`、`-test-notification`） | 3 | 过时：iPad 设置已改全屏，保留供对照。 |
| `compose-edit-settings/` 的 `ipad13-detail`（内嵌详情栏，旧）、`ipad13-settings`（由 `ipad13-p-settings` 取代）、`ipad13-settings-ai`、`iphone17pro-settings-ai`（由带「AI 决策」的版本取代） | 4 | 过时。 |
| `quick-actions/ipad13-rows.png` | 1 | iPad 旧布局的行内图标；行内图标以 iPhone 图和新 iPad 网格图为准。 |
| `ios-pomodoro-global/ipad-quadrant-running.png` | 1 | 与 `ipad-running.png` 画面相近，作为重复舍弃（未逐像素比对）。 |
| `ipad-redesign/` 的 `iphone-*`（4 张）与 `ipad13-w800-list.png` | 5 | iPhone 图是低分辨率的回归对照，已有原始分辨率版本；w800 图文档注明与竖屏全宽图相同。 |
| `screenshots/login.png`、`login-done.png`、`settings-account.png`、`quadrant.png`、`changelog/**` | 7 | macOS 截图，不是 iOS 参考。需要看 macOS 形态时直接读原路径。 |

## 尚缺的截图清单

iOS 已有功能但没有截图的页面或状态（文档中明确记为“模拟器无法验证”的项也列在内）。

| 缺口 | 原因 / 备注 |
|---|---|
| iPad 横屏（侧栏常驻 + 3 列网格，`padPinned`） | simctl 不能旋转；`BIANDAN_IOS_ORIENTATION=landscape` 在 iPad 模拟器没有生效（见 `ios-ipad-redesign.md` 第 6 节） |
| 左滑 / 右滑 swipeActions 展开态 | simctl 不能合成手势；需 XCUITest 或真机录屏 |
| 四象限拖放进行中（真实拖动影像） | 现有悬停图是预置状态 |
| 四象限长按上下文菜单 | 同上 |
| 行内「改期」「移到分类」系统菜单展开态 | **已过时**：行内已改为自定义选择块 popover，见 `rowpop-*.png` |
| 空状态（清单无待办、日历某天无日程、打卡无打卡项） | 未截图；`iphone-main.png` 是旧版空预览，已舍弃 |
| 错误态（同步失败、登录失败、`operationError` 弹窗、授权过期重新登录） | 未截图 |
| 登录中（展开「粘贴回调链接」输入区） | 仅有未登录默认图 |
| 通知：到点通知横幅、锁屏通知、通知里的完成 / 放弃 / 稍后操作 | 模拟器通知授权框会遮挡；需真机 |
| 番茄钟自然结束的成功提示 + 提前结束确认对话框 | 未截图 |
| 删除确认弹层（`DeleteTaskSheet`，含重复任务范围选择） | 未截图 |
| 地点选择页（`IOSLocationPicker`）与「地点提醒」 | 未截图 |
| 重复规则编辑（自定义重复） | 未截图 |
| 子任务展开与进度 | 详情图中是否包含待确认 |
| 设置二级页：账号与云同步、本地备份与导出、联动系统日历、清除本机数据确认 | 只有设置主页与 AI 页 |
| 搜索（清单搜索框有内容、无结果） | 未截图 |
| 添加待办「本机规则识别」输入后的预览行 | 未截图 |
| 智能添加：识别中、识别失败 / 无日程提示、未填 Key 的设置链接 | 未截图 |
| 日程冲突详情之外的 iPad 侧栏（常驻态） | 依赖横屏 |
| 暗色模式 | 文档未提到 iOS 有暗色主题，**待确认**是否存在 |
| 动态字体放大后的布局 | 文档标为未检查 |
| 导入日程（来源列表、添加 CalDAV / URL / 系统日历、每来源同步周期选择、同步日志） | 待另一工作流完成后补 |
| 统计页（趋势、象限分布、清单分布、AI 用量） | 待另一工作流完成后补 |

## 后续每个 iOS 功能完成后的截图约定

1. 设备：iPhone 17 Pro（`3AC77839-0072-4EF3-B323-375F3892B625`）与 iPad 13（`6E62D45B-8A54-4DDF-9615-E9038E2E94FD`）各一套，竖屏，原始分辨率，不缩放。需要时加 iPad 11 竖屏。
2. 命名：`<设备>-<页面>-<状态>.png`，设备取 `iphone` / `ipad13` / `ipad11`，状态用 `default`、`expanded`、`collapsed`、`paused`、`running`、`empty`、`error`、`popover` 等英文小写词，用连字符连接。
3. 位置：iOS 功能自己的截图仍放在 `BiandanMac/docs/ios/screenshots/<功能名>/`；同时复制一份到本目录对应子目录（导入 → `15-import`，统计 → `16-stats`，其余新功能新建 `NN-<功能>`），并在本文件登记一行：文件、页面、状态、来源路径、iOS 源码、文档、Android 提示。
4. 同一状态以最新截图为准；被覆盖的旧图在“舍弃的截图”表里记一笔。
5. 数据：只用演示模式，不使用真实账号。启动命令：
   ```sh
   xcrun simctl boot <udid>
   SIMCTL_CHILD_BIANDAN_IOS_DEMO=1 SIMCTL_CHILD_BIANDAN_IOS_TAB=0 xcrun simctl launch <udid> ai.racore.Biandan.ios
   xcrun simctl io <udid> screenshot out.png
   ```
6. 演示模式环境变量（仅 DEBUG；在源码中 grep 到的名称，用法见各文档）：

| 变量 | 作用 | 见 |
|---|---|---|
| `BIANDAN_IOS_DEMO=1` | 使用演示数据，不联网 | 全部文档 |
| `BIANDAN_IOS_PREVIEW=1` | 不登录直接进主界面（空数据，旧版预览） | `macos-only-features.md` |
| `BIANDAN_IOS_TAB=0…4` | 选标签：清单 / 日历 / 四象限 / 打卡 / 番茄钟（iPad 映射到侧栏） | `ui-redesign.md` |
| `BIANDAN_IOS_DRAWER=1` | 打开抽屉 | `ui-redesign.md` |
| `BIANDAN_IOS_SIDEBAR=1` | 侧栏收起模式下启动时打开侧栏 | `IOSDemoData.swift` |
| `BIANDAN_IOS_SELECT=overdue｜today｜next7｜all｜important｜undated｜collected｜completed｜abandoned｜conflicts` | 预选侧栏筛选 | `IOSDemoData.swift` |
| `BIANDAN_IOS_CAL=week｜month｜year`、`BIANDAN_IOS_CAL_PANEL=1` | 日历范围；展开日面板 | `IOSDemoData.swift` |
| `BIANDAN_IOS_SHEET=compose｜compose-full｜detail｜list-popover｜quadrant-popover｜settings｜settings-ai｜quick-panel｜quadrant-drop-hover｜pomodoro-panel｜pomodoro-toast` | 启动时打开对应弹层 | 各文档；另有 `smart-add`、`smart-add-result`（`IOSDemoData.swift`） |
| `BIANDAN_IOS_SHEET=focus-picker`（配 `BIANDAN_IOS_TAB=4`、`BIANDAN_IOS_LINK_SCOPE=today｜next7｜all｜day｜view`、`BIANDAN_IOS_LINK_SEARCH`、`BIANDAN_IOS_CAL_DAY=YYYY-MM-DD`）、`compose-dates`、`compose-more`、`detail-fields:time｜remind｜location｜goal｜repeat｜repeat-rule` | 番茄钟关联选择器预选范围；新建面板预填日期 / 更多选项；带完整字段的演示待办详情分组 | `IOSDemoData.swift` |
| `BIANDAN_IOS_POMODORO=running｜paused` | 预置 25 分钟会话（已过 7 分钟） | `ios-pomodoro-global.md` |
| `BIANDAN_IOS_TIMELINE`、`_EXPANDED`、`_BUBBLE`、`_OFF` | 时光轴折叠 / 展开 / 气泡 / 关闭 | `ios-sidebar-timeline-notify.md` |
| `BIANDAN_IOS_REMINDERS` | 预置开启到点通知（会触发系统授权框，截图前注意） | `ios-sidebar-timeline-notify.md` |
| `BIANDAN_IOS_FAB=left｜right-<0–1>` | 预置悬浮 + 位置（吸附边-垂直比例）；演示模式不设则重置为默认 | `ios-ipad-redesign.md` |
| `BIANDAN_IOS_WIDTH=<pt>` | 覆盖窗口宽度，用来验证窄宽度回退 | `ios-ipad-redesign.md` |
| `BIANDAN_IOS_ORIENTATION=landscape` | 横屏（iPad 模拟器无效） | `ios-ipad-redesign.md` |

   模拟器无法点按、滚动、滑动、旋转；需要这些状态时用真机录屏或新增 XCUITest（见缺口表）。
