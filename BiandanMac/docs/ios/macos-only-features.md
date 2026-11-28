# macOS 专属功能清单（iOS / iPadOS 适配）

分支 `feature/ios-ipados`。扫描范围：`Sources/BiandanMac`、`Widget/`、`Tools/`。
扫描方式：grep `AppKit|Sparkle|Carbon|ScreenCaptureKit|Vision|NSApp|NSWorkspace|NSSound|NSSavePanel|NSOpenPanel|NSPasteboard|NSEvent|NSWindow|Network`。

处置说明：

- **移除**：iOS 不提供该功能；文件整体用 `#if os(macOS)` 包住，并在 iOS 工程中排除。
- **替换**：iOS 提供等价但不同的实现，通过 `App/PlatformShims.swift` 或 `#if os(macOS)` 分支处理。
- **保留**：共享代码，iOS 与 macOS 共用。

## 功能表

| 功能 | 文件 | iOS 处置 | 原因 |
|---|---|---|---|
| 自动更新（Sparkle） | `App/AppUpdater.swift`、`Views/UpdatePanel.swift`、`Views/SettingsView.swift` 更新分区、`AppModel.swift` 中 `AppUpdater.shared` | 移除 | Sparkle 只支持 macOS，iOS 通过 App Store/TestFlight 更新 |
| 应用入口 / Window / AppDelegate | `App/BiandanApp.swift` | 移除，iOS 另写入口 | 使用 `NSApplicationDelegateAdaptor`、`Window`、`MenuBarExtra`、`Settings` 场景 |
| 菜单栏常驻 | `App/MenuBarAgenda.swift`、`Views/MenuBarView.swift`、`AppModel.showMenuBarExtra / menuBarCountdown / hideDockIcon`、`AppModel+Reminders.menuBarBadge / menuBarItems` | 移除 | iOS 没有菜单栏和 Dock。`MenuBarAgenda.slot` 被 Widget 数据复用，需保留逻辑部分 |
| 全局快捷键 | `App/GlobalHotKey.swift`（Carbon.HIToolbox） | 移除 | iOS 无全局热键 |
| 全局快速添加面板 | `Views/GlobalQuickAddPanel.swift`（NSPanel） | 移除 | 依赖 NSPanel 与全局热键 |
| 桌面浮窗球 | `Capture/FloatingBall.swift`、`AppModel.showFloatingBall`、`Onboarding` 中引用 | 移除 | 依赖 NSPanel 悬浮于其他应用之上，iOS 不允许 |
| 屏幕截图识别日程 | `Capture/ScreenTextCapture.swift`（ScreenCaptureKit、Vision）、`Capture/SchedulePreview.swift`、`Capture/SchedulePreviewView.swift`、`Capture/CaptureTiming.swift` 中截图部分 | 移除 | ScreenCaptureKit 在 iOS 不可用，且应用无法截取其他应用画面 |
| 系统「服务」菜单 | `Capture/ScheduleService.swift`（NSServices） | 移除 | iOS 无 Services 菜单 |
| 窗口层级与窗口设置 | `App/WindowLevel.swift`、`App/WindowSetup.swift` | 移除 | NSWindow 专属 |
| 主窗口键盘监听 | `Views/MainKeyMonitor.swift`、`App/AppModel+Keyboard.swift`（NSEvent 本地监视器） | 移除 | NSEvent 专属；iOS 键盘快捷键后续可用 `.keyboardShortcut` 实现 |
| 主题化右键菜单 | `App/ThemedContextMenu.swift`（NSMenu / NSView） | 移除 | iOS 用 `.contextMenu` |
| 新手引导覆盖层 | `Onboarding/TourOverlay.swift`（NSView 命中测试） | 移除 | 依赖 AppKit 视图层；`Onboarding.swift` 中的步骤数据保留，浮窗球步骤在 iOS 跳过 |
| 内置 MCP 服务（35 个工具） | `MCP/*`、`App/AppModel+MCP.swift`、`AppModel.mcpServer` | 移除 | `MCPHTTPServer` 在 127.0.0.1:42682 监听，供 Claude Desktop 等本机进程访问；iOS 沙盒下其他 App 无法连入，后台还会被挂起 |
| OAuth 回环接收 | `Auth/OAuthFlow.swift` 中 `LoopbackReceiver`（Network，127.0.0.1:42681） | 替换 | iOS 打开 Safari 时本应用被挂起，回环不可用。iOS 用 `ASWebAuthenticationSession` 打开 `OAuthFlow.authorizeURL`，并提供「粘贴回调链接/code」兜底 |
| 打开 URL / 系统设置 | `NSWorkspace.shared.open` 出现于 `AppModel.swift`、`AppModel+Reminders.swift`、`OAuthFlow.swift`、`SystemCalendarSheet.swift`、`ChecklistCard.swift`、`SettingsView.swift` | 替换 | `PlatformActions.open(_:)`；iOS 用 `UIApplication.open` |
| 在 Finder 中显示 | `AppModel+Export.swift`、`SettingsView.swift`（`activateFileViewerSelecting`） | 替换 | `PlatformActions.revealInFinder` 在 iOS 为空操作，导出改用分享面板 |
| 保存 / 打开面板 | `AppModel+Export.swift`、`AIUsageStatsView.swift`（NSSavePanel）、`AppModel+Import.swift`（NSOpenPanel） | 替换 | iOS 用 `fileExporter` / `fileImporter` / ShareLink |
| 剪贴板 | `ImportLogSheet.swift`（NSPasteboard） | 替换 | `PlatformActions.copyToPasteboard` |
| 提示音 | `App/ReminderSound.swift`（NSSound）、`App/PomodoroTimer.swift`、`ReminderScheduler.swift` | 替换 | `PlatformActions.playBeep / playSound`，iOS 用 AudioToolbox / AVAudioPlayer |
| 睡眠 / 唤醒 / 应用启动退出监听 | `AppModel+Reminders.swift`（`NSWorkspace.notificationCenter`） | 移除 | iOS 无对应通知；前台切换用 `scenePhase` |
| 应用激活 | `NSApp.activate`：`AppModel.swift`、`AppModel+Reminders.swift`、`SettingsNavigator.swift` | 替换 | `PlatformActions.activateApp`，iOS 空操作 |
| 设置窗口跳转 | `App/SettingsNavigator.swift`（`showSettingsWindow:`） | 移除 | iOS 设置是普通页面 |
| 批量选择修饰键 | `AppModel+Batch.swift`（`NSEvent.modifierFlags`、`NSApp.keyWindow`） | 替换 | iOS 无修饰键，按普通点按处理 |
| 品牌图标（NSImage） | `App/BrandIcon.swift`、`SettingsView.swift`（`NSApp.applicationIconImage`） | 替换 | `PlatformImage` 别名 |
| 系统日历颜色转换 | `Import/SystemCalendarImport.swift`（`NSColor`） | 替换 | iOS 用 `UIColor`，EventKit 本身可用 |
| 渲染字体 | `Capture/CaptureTiming.swift`（NSFont / NSColor） | 替换 | 仅测试用的渲染辅助 |
| 屏幕录制权限入口 | `SettingsView.swift`（`ScheduleCaptureFlow.screenRecordingSettings`、`NSApplication.didBecomeActiveNotification`） | 移除 / 替换 | 对应功能已移除；前台通知改用 `UIApplication.didBecomeActiveNotification` |
| WidgetKit 小组件扩展 | `Widget/`（XcodeGen 工程 `Widget/project.yml`） | 不移植 | macOS 扩展依赖 macOS App Group 与签名；`Sources/BiandanMac/Widget/*.swift` 的共享数据部分保留 |
| 发布与打包脚本 | `Tools/build_app.sh`、`notarize.sh`、`release.sh`、`make_update.sh`、`sync_site.sh`、`sync_update.sh`、`setup_signing.sh`、`tag_release.sh`、`github_release.sh`、`dev_run.sh`、`BiandanMac.entitlements`、`BiandanMac.dev.entitlements` | 不移植 | macOS 公证、Sparkle 更新源、Developer ID 签名；iOS 走 Xcode / App Store Connect |
| Package.swift 的 rpath unsafeFlags、Sparkle 依赖 | `Package.swift` | 保持不变 | iOS 用独立的 XcodeGen 工程，只依赖 GRDB |

## 保留（共享）的部分

`Core/`、`Store/`、`Sync/`、`Cloud/`、`Auth/`（除回环接收）、`Capture` 中的解析器（ScheduleCandidate、SentenceScheduleParser、ScheduleCategorizer、PriorityCue、DecisionGate、AIScheduleExtractor）、`Import` 中的 ICS / CalDAV / EventKit、`AppModel*.swift` 其余部分、`Theme` 与大部分 SwiftUI 视图。

## 实现方式

1. `App/PlatformShims.swift` 提供跨平台辅助：`PlatformActions.open / copyToPasteboard / playBeep / activateApp / revealInFinder`。
2. 仅 macOS 的文件整体包在 `#if os(macOS)` 内；共享文件中的 macOS 片段用 `#if os(macOS)` 就地隔离。
3. macOS 行为不变，`swift build` 与 `swift test` 必须保持通过。
## iOS 工程与测试（FEAT-002）
- 工程由 XcodeGen 生成：`cd BiandanMac/iOS && xcodegen generate`，产物 `Biandan.xcodeproj` 不提交。
- 构建：`xcodebuild -project Biandan.xcodeproj -scheme BiandanIOS -destination 'platform=iOS Simulator,name=iPhone 17 Pro' CODE_SIGNING_ALLOWED=NO build`；测试把 `build` 换成 `test`。
- iOS 工程直接编译 `Sources/BiandanMac`，只依赖 GRDB；`MCP/**` 与 `App/AppModel+MCP.swift` 在 `iOS/project.yml` 中排除，其余 macOS 专属代码用 `#if os(macOS)` 隔离。
- iOS 测试 408 个（1 个跳过），macOS 测试 424 个。以下测试文件只在 macOS 运行，已在 `iOS/project.yml` 排除：
  - 依赖 AppKit / Carbon：BrandIconTests、ContextMenuRouterTests、GlobalHotKeyTests、HelperViewHitTestTests、MenuRenderTests、PickerRenderTests、ProgressPaletteTests、TimelineConflictTests、TimelineLayoutTests
  - 依赖 MCP 服务：MCPBatchDeleteTests、MCPHTTPServerTests、MCPTests
  - 被测类型在 macOS 专属文件里：AppUpdateStatusTests、CaptureTimingTests、OnboardingTests、PreviewPlacementTests、TextRecognizerStripTests
- GoldenTests 在 SwiftPM 下用 `Bundle.module`，在 Xcode 下用 `Bundle(for:)`，Fixtures 作为文件夹资源打进测试包。
## iOS / iPadOS 界面（FEAT-003）
- 入口 `iOS/Sources/BiandanIOSApp.swift`：`UIApplicationDelegateAdaptor` 处理通知（点击、完成、放弃、稍后提醒，与 macOS 的 AppDelegate 一致）；`onOpenURL` 经 `WidgetShared.parse` 打开 `biandan://`；`scenePhase` 变为 active 时刷新并按需同步。
- `IOSRootView`：regular 宽度（iPad）用三栏 `NavigationSplitView`（视图与分类 / 待办列表 / 详情）；compact（iPhone）用 `TabView`（今天、日历、分类、设置）。新建任务为 `IOSNewTaskForm` 表单。
- `IOSLoginView`：`ASWebAuthenticationSession` 打开华为授权页，并提供「粘贴回调链接或授权码」兜底（`AppModel.beginSignIn` / `completeSignIn(callback:)`，`OAuthFlow.exchange(code:)` 与 `code(fromCallback:)`，校验 state）。
- `IOSSettingsView`：账号、同步、到点通知、显示、关于；没有更新、菜单栏、全局快捷键、MCP 等项。
- 视图为新写的 List 版，没有复用 macOS 的 `OccurrenceListView`、`CalendarView`、`InspectorView`（依赖悬停、拖放、右键菜单等 macOS 交互）。
- Debug 构建下设置环境变量 `BIANDAN_IOS_PREVIEW=1`（`SIMCTL_CHILD_BIANDAN_IOS_PREVIEW=1 xcrun simctl launch …`）可不登录直接显示主界面（空数据）。
- 截图：`docs/ios/screenshots/`。`iphone-login.png`、`ipad-login.png` 为未登录状态；`iphone-main.png`（标签页）、`ipad-main.png`（三栏，竖屏时侧栏收起）为预览模式下的主界面，没有真实账号数据。
## 未解决 / 已知限制
- OAuth 回跳：已登记的回调是官网地址 `https://www.biandangroup.com/#/biandan_online`。官网中转页能否跳转到 `biandan://` 不在本仓库内（BiandanAPI 不可修改），目前以粘贴回调链接作为可用路径，未用真实华为账号验证。
- 没有 iOS 小组件；iOS 版未配置签名与 App Group（模拟器用 `CODE_SIGNING_ALLOWED=NO`），真机需自行配置。
- 没有截屏 / OCR 识别日程、悬浮球、全局快速添加、菜单栏。文字智能添加（规则 / AI / 决策模型）已移植到 iOS，见 [ios-fixes-and-smart-add.md](ios-fixes-and-smart-add.md)。
- 日历、详情为简化版；四象限、专注、习惯、冲突等页面见各自文档；统计已做（设置 → 统计，任务 / AI 识别 / AI 决策 / 导入同步，精简版，见 ios-import-and-stats.md）；导入日程已做。
- `FoundationModels` 相关代码在 `#if canImport(FoundationModels)` 内，iOS 17–25 上不可用；iOS 26 真机可用端侧模型，模拟器回退到规则识别。
- 模拟器名称可能显示为 `iPhone 17 Pro (26)`，此时 `-destination` 请用 `id=<UDID>`。
