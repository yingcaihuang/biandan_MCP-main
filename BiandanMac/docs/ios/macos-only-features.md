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
- iOS 测试 353 个（1 个跳过），macOS 测试 424 个。以下测试文件只在 macOS 运行，已在 `iOS/project.yml` 排除：
  - 依赖 AppKit / Carbon：BrandIconTests、ContextMenuRouterTests、GlobalHotKeyTests、HelperViewHitTestTests、MenuRenderTests、PickerRenderTests、ProgressPaletteTests、TimelineConflictTests、TimelineLayoutTests
  - 依赖 MCP 服务：MCPBatchDeleteTests、MCPHTTPServerTests、MCPTests
  - 被测类型在 macOS 专属文件里：AppUpdateStatusTests、CaptureTimingTests、OnboardingTests、PreviewPlacementTests、TextRecognizerStripTests
- GoldenTests 在 SwiftPM 下用 `Bundle.module`，在 Xcode 下用 `Bundle(for:)`，Fixtures 作为文件夹资源打进测试包。
