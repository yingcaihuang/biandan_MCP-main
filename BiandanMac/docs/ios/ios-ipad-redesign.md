# iPadOS 交互重设计：去掉右侧详情栏
分支 `feature/ios-ipados`。核心（`Sources/BiandanMac`）、macOS 界面与 BiandanAPI 均未改动（`git diff 599a27c -- BiandanMac/Sources BiandanMac/Tests BiandanAPI` 为空）。截图在 `screenshots/ipad-redesign/`，全部来自演示数据（`BIANDAN_IOS_DEMO=1`）。
用户反馈：iPad 最右侧（第三栏）空间利用很差，不是 macOS，这种交互别扭，请重新考虑 iPad 交互。

## 1. 原来的结构和问题
`IOSSplitView` 是三栏 `NavigationSplitView`：侧栏 + 320–480pt 内容栏 + 详情栏。
- 内容栏被限宽，日历月视图和四象限被压进约 400pt；其余空间给了常空的详情栏，没选中时整块空白。
- 要先选中再看右栏，iPad 与 iPhone 的点击语义不同（选中 vs 进详情）。
- 只看 `horizontalSizeClass`，Split View 1/2、Stage Manager 小窗口仍是三栏。
- 设置、智能添加、详情的弹层分别挂在两个壳里，缩放换壳时被收掉。
- 选中写入共用核心的 `AppModel.selectedOccurrenceID`，macOS 与番茄钟也读它。

## 2. 新设计
两种壳。紧凑（iPhone、窄窗口）完全沿用 iPhone；宽屏 iPad 是两栏：侧栏 + 全宽内容，没有常驻详情栏。
### 2.1 布局模式（`IOSLayoutMode`，纯逻辑）
由根视图 `GeometryReader` 的窗口宽度和 size class 决定，不判设备型号：
| 条件 | 模式 | 说明 |
|---|---|---|
| compact 或宽 < 640 | `.compact` | iPhone 壳（悬浮胶囊 + 抽屉）。含 Split View 1/3、Slide Over |
| 640 ≤ 宽 < 1100 | `.padCollapsed` | iPad 竖屏（13" 竖屏 1032、11" 竖屏 834）、Split View 1/2。侧栏默认收起，系统按钮拉出覆盖式侧栏，选中后自动收起 |
| 宽 ≥ 1100 | `.padPinned` | 横屏全屏，侧栏常驻 |
只用宽度是因为 Stage Manager 下窗口宽度连续变化，宽度能同时处理 11" 与 13"。DEBUG 下 `BIANDAN_IOS_WIDTH` 覆盖宽度，用来验证窄宽度回退。
### 2.2 导航
`NavigationSplitView(columnVisibility:)` 两栏，可见性由 `IOSSidebarPolicy` 决定。侧栏（`IOSPadSidebar`）保留视图、打卡/番茄钟、分类、角标与告警色、底部设置，并在分类末尾加了「添加待办单」。页面顶部用系统导航栏：左侧栏开关，右侧搜索（清单）、智能添加彩环、头像（设置）。iPad 不画自绘页头；「新建」不在导航栏，见文末「统一悬浮 +」。
没有采用 iPadOS 18 的 `TabView(.sidebarAdaptable)`：部署目标是 iOS 17.0，且侧栏要带数量角标、分类分组、红色告警，Tab 模型表达不了。也没有在 iPad 用底部胶囊：宽屏下手够不到，且与侧栏重复。
### 2.3 详情：居中表单 sheet，不用 popover 或覆盖面板
点卡片弹 `.sheet` + `presentationSizing(.form)`（`iosFormSheetSizing()`）。
- 详情是长表单（标题、清单、象限、提醒、子任务、时间/重复、地点、备注），里面还会弹 popover 和日期选择；popover 套 popover 在 iPad 上会互相顶掉，锚点在网格卡片上，旋转缩放时易错位。
- 与新建、设置、智能添加一致，只有一种「编辑弹层」心智。
- 有未保存修改时 `interactiveDismissDisabled`，仍走「放弃修改」确认。
- 自绘覆盖面板要自己处理键盘避让、手势冲突、无障碍，不值得。
快捷操作面板保持 popover（锚在行上、内容短）。iPhone 保持全屏。详情状态存在 `IOSPresentationState`，不再写 `AppModel.selectedOccurrenceID`。
### 2.4 弹层上提到根
设置、智能添加、详情的状态由 `IOSSignedInRoot` 持有，页面通过环境回调（`iosOpenDetail`、`iosOpenRepeat`、`iosShowSettings`、`iosShowAI`）触发。紧凑与宽屏互换时设置/智能添加不会收掉。
### 2.5 页面布局（仅 pad 模式）
- 清单：`LazyVGrid`，`adaptive(minimum: 340, maximum: 560)`，`IOSGridLayout.columnCount(width:)`。竖屏 2 列，横屏预计 3 列。不用单列宽卡片：1000pt 下行过长、卡片稀疏。网格里没有 `swipeActions`（只在 `List` 生效），所以用 `IOSQuickActionMode.noSwipe`：行内小按钮 + 长按菜单 + 快捷操作 popover。时光轴整行跨列。
- 日历：不在右侧放日程栏（那就回到被否定的形态）。月/年视图当天面板默认展开，高度约 38%，里面是卡片网格；周视图的日列表也是网格。
- 四象限：2×2 充满，字号和内边距放大 1.3 倍，拖放、各象限「+」保留。
- 打卡、番茄钟：内容限宽 720 居中。
- 设置、智能添加、新建：仍是 sheet。
### 2.6 键盘与指针
- 快捷键（`IOSShortcut` 映射表，`IOSPadShell` 里的隐藏按钮绑定 `.keyboardShortcut`）：⌘N 新建、⇧⌘N 智能添加、⌘F 搜索、⌘, 设置、⌘R 同步、⌘1–5 清单/日历/四象限/打卡/番茄钟。⌘F 在非清单页会先回到「全部待办」再聚焦搜索。快捷键只在 iPad 壳生效，iPhone 不变。
- 悬停：清单卡片、日历日卡片、侧栏行、四象限格用 `hoverEffect(.highlight)`（四象限仅 pad 模式启用）。
- 没做：方向键在网格里逐卡移动（`LazyVGrid` 无原生焦点环）；卡片拖到侧栏分类（需要新的拖放载荷，且模拟器无法验证）；`.commands` 系统菜单栏（需把导航状态上移到 App 层）。

## 3. 保留 / 重写 / 删除
| 项 | 处置 |
|---|---|
| `IOSSplitView`（三栏） | 删除，由 `IOSPadShell` 取代 |
| `IOSOccurrenceList`（`List(selection:)`） | 删除，由 `IOSPadListPage` + `IOSCardGrid` 取代；`IOSOccurrenceRow`、`IOSConflictList` 保留 |
| `IOSTaskDetailView(inline:)` | 重写参数为 `presentation: .fullScreen/.sheet`；表单主体不动。注意：sheet 下保存后会关闭（原 iPad 内嵌保存后留在原处）；删除统一先关闭再延迟 450ms 弹确认 |
| `model.selectedOccurrenceID` 作 iOS 详情路由 | 停用，不改核心（演示后端 `IOSTaskWriter` 仍会设置它，因为它模拟核心 createTask） |
| `IOSTabView`、`IOSDrawer`、`IOSHeaderBar`、`IOSFab`、`IOSListPage` | 保留，仅 `.compact` |
| `IOSDrawerModel` | 保留，iPad 侧栏复用 |
| 快捷操作 popover | 保留 |
| 新增 | `IOSLayoutMode`、`IOSPresentationState`、`IOSGridLayout`、`IOSShortcut`、`IOSPadShell`、`IOSPadSidebar`、`IOSPadChrome`、`IOSCardGrid`、`IOSSignedInRoot` |

## 4. 截图
`screenshots/ipad-redesign/`：
| 文件 | 内容 |
|---|---|
| `ipad13-p-list` / `-cal-week` / `-cal-month` / `-cal-year` / `-quadrant` / `-habit` / `-focus` | iPad 13 竖屏各页 |
| `ipad13-p-detail` / `-sidebar` / `-settings` / `-smart-add` | 详情 sheet、侧栏展开、设置、智能添加 |
| `ipad13-w800-list` / `-w500-list` | `BIANDAN_IOS_WIDTH=800`（collapsed）与 `=500`（回退 iPhone 壳） |
| `ipad11-p-list` / `-quadrant` | iPad 11 竖屏 |
| `iphone-list` / `-cal-month` / `-quadrant` / `-detail` | iPhone 17 Pro 对照，无回归 |
截图看过：无右侧栏，无裁切，详情为居中 sheet，侧栏为覆盖式。打卡页内容少，所以下方空白是数据少，不是布局问题。`ipad13-w800-list` 因真实窗口仍是 1032，与竖屏全宽截图相同。

## 5. 验证结果
- iOS `xcodebuild test`：iPhone 17 Pro（`3AC77839-…`）与 iPad 13（`6E62D45B-…`）各 446 个测试，1 跳过，0 失败（基线 422；新增纯逻辑测试 23、快捷操作规则 1）。
- macOS `swift build` 通过，`swift test` 424 个测试，1 跳过，0 失败。
- `git diff 599a27c -- BiandanMac/Sources BiandanMac/Tests BiandanAPI` 为空。

## 6. 模拟器无法验证的项
- 横屏：`BIANDAN_IOS_ORIENTATION=landscape` 在 iPad 模拟器没有转屏，simctl 不能旋转，也没有 Simulator 应用可用 AppleScript 操作。横屏常驻侧栏与 3 列网格只由 `IOSLayoutModeTests`、`IOSGridLayoutTests` 覆盖，无截图。
- 手势：左滑（iPhone）、长按菜单、四象限拖放。
- 硬件键盘快捷键与指针悬停效果。
- Stage Manager / Split View 的真实缩放；缩放换壳时详情 sheet 会重建，未保存草稿丢失，日历的 `scale/selected` 页面状态也会重置。
- iOS 17 系统上 sheet 的 `.form` 尺寸（iOS 17 退回普通页面 sheet）。
- 模拟器的通知授权框会遮挡截图，需重启模拟器清掉后再用不带 `BIANDAN_IOS_REMINDERS` 的参数启动。

## 变更：清单与日列表由网格改回单列（用户偏好）
用户不喜欢一行两张卡片的交互，要求一行一个。以上「清单：LazyVGrid」「日历：卡片网格」两条作废，改为：
- 清单页 `IOSPadListPage`：单列 `List`（`.plain`），与 iPhone 一致，iPad 也有左右滑（`.full` 模式）。时光轴在列表上方。内容区居中，最大宽度 800pt（`IOSPadListLayout.maxContentWidth`，避免 1000pt 以上行过长），左右留 16pt。List 放在 `NavigationSplitView` 详情栏里没有问题，下拉刷新与 `.searchable` 沿用。
- 日历：月/年视图当天面板与周视图日列表也用同一单列 List 并限宽；冲突列表（`IOSConflictList`）两端统一为 List。
- 删除 `IOSGridLayout`、`IOSCardGrid` 与 `IOSGridLayoutTests`；`iosPadReadingWidth`（打卡、番茄钟）移到 `IOSPadLayout.swift`。四象限页不变。
- 横屏 3 列的说明不再适用；横屏单列居中，未截图。
- 验证：iPhone 17 Pro 与 iPad 13 各 484 个测试通过（1 跳过），macOS `swift test` 433 个通过。

## 变更：iOS 删除确认与 iPad 全屏设置

### 删除确认（`IOSDeleteConfirmView`，`IOSDeleteConfirm.swift`）
- 之前 iOS 复用共享核心里 macOS 风格的 `DeleteTaskSheet`（固定 440×330/440 的窗口尺寸）。现在根视图 `IOSRootView` 的 `.sheet(item: $model.deleteRequest)` 改用 iOS 自己的视图；`DeleteTaskSheet` 与 macOS 行为不变。
- 内容：红色垃圾桶图标 + 标题，待删事项卡（分类色点、标题、时间/重复摘要、分类标签），重复任务的范围单选（范围与 API 同核心：`DeleteScope` 仅本次 / 本次及之后未完成的 / 整个系列，每项一句说明），影响范围（沿用 `model.deletePlan` 预览），红色确认按钮（文案随范围：删除本次 / 删除本次及之后 / 删除整个系列；非重复为「删除」），取消。处理中按钮禁用并显示进度、不可下拉关闭；失败走 `iosOperationAlert`，成功给 `IOSHaptics.success()`。删除调用仍是 `model.deleteTask(_:scope:)`，撤销行为不变。
- 呈现：iPhone 为 `.height(内容高度)` detent 的半屏 sheet（用 `onGeometryChange` 量内容高度）；iPad 用 `presentationSizing(.fitted)`，内容理想宽度 440pt（上限 480pt）。
- 入口：行内删除、左滑、快捷操作面板、长按菜单都是设置 `model.deleteRequest`，自动走新界面。
- 详情页删除：以前是 `dismiss()` 后固定等 450ms。现在 `IOSPresentationState.requestDelete` 记下 `pendingDelete` 并关闭详情，根视图在详情 sheet / 全屏封面的 `onDismiss` 里取走并设置 `deleteRequest`，不再依赖固定延迟。快捷操作面板里点删除仍是「面板关闭后等 450ms」（面板在行内持有，没有可挂 onDismiss 的统一位置），未改。
- Debug 预置：`BIANDAN_IOS_SHEET=delete-single`（od2，单次任务）、`delete-repeat`（od3，重复任务）。演示模式下影响范围用本地估算值，不调云端。

### iPad 全屏设置（`IOSPadSettingsView`，`IOSSettingsPad.swift`）
- 方案：fullScreenCover + 设置自己的 `NavigationSplitView`（二选一里选这个）。理由：设置本身有 9 个分区，需要左右两栏才不像放大的手机页；放在两栏壳里替换内容区会与根视图持有弹层的约定（换壳不丢弹层）冲突，而封面同样由 `IOSSignedInRoot` 持有。
- 条件：`IOSPadSettingsNav.usesFullScreen(mode)`，即 `padCollapsed` / `padPinned`；`compact`（iPhone、窄窗口）仍是原来的 `IOSSettingsView` sheet，未改动。
- 左栏分区（`IOSSettingsSection`）：账号；智能体 → AI 智能识别；数据与同步 → 账号与云同步、导入日程、统计、本地备份与导出；偏好 → 外观与显示、通知；更多 → 关于。右栏是该分区详情；通知从原「外观与显示」卡里拆出。
- 二级页在右栏内显示：新增 `IOSSettingsPage` 容器，嵌入时（`iosSettingsEmbedded`）不再自带 NavigationStack 与「完成」，标题进右栏导航栏，「完成」关闭整个设置。导入日程、统计、AI、同步、备份都用它；单独弹出时行为不变。
- 二级弹层尺寸：导入向导、编辑来源、同步日志、导入预览在 iPad 上改用 `presentationSizing(.page)`（`iosLargeSheetSizing`，约占窗口 9 成），原来的 `.form`（约 540×620）太小。
- 智能添加、新建、详情：截图检查后仍用 `.form`。试过 `.page`，内容很少的页面会在 9 成大的弹层里留下大片空白，反而不好看；曾试自定义 `PresentationSizing` 固定 700pt，模拟器上尺寸没有生效，已放弃。这三个页面没有加大。
- Debug 预置：`BIANDAN_IOS_SHEET=settings`（账号）、`settings-import`、`settings-stats`、`settings-ai` 等，iPad 上自动选中对应分区。

### 截图
`docs/ios/screenshots/ios-delete-and-settings/`：`iphone-delete-{single,repeat}`、`ipad-delete-{single,repeat}`、`ipad-settings-{home,import,stats}`。已复制到 `docs/android/ui-reference` 的 08 / 11 / 14 目录并登记；旧的 iPad 小窗设置截图标为过时。

### 未验证
- simctl 不能点按：删除确认的按钮点击、进度、失败提示、成功触感，范围单选的点击，iPad 设置左栏切换与右栏内导航，没有交互验证。
- iPad 竖屏以外（横屏、Split View 窄窗口）的设置和删除确认没有截图。
- 导入向导 / 编辑来源 / 日志 / 预览的 `.page` 尺寸没有截图（只能点按触发）。
- iPhone 删除确认下方有约 40pt 底部留白（home 指示条安全区）。

## 统一的可拖动悬浮「+」
### 为什么 iPad 改回悬浮按钮
最初 iPad 把「+」放进导航栏右侧工具栏，结果它挨着最上面的彩环，位置跑偏；用户也希望 iPhone / iPad 风格统一，并且「+」能拖开，避免遮挡内容。现在 iPad（`padCollapsed` / `padPinned`）与 iPhone 共用同一个橙色圆形 `IOSFab`（iPhone 56pt，iPad 60pt），导航栏里只剩番茄钟胶囊、彩环、头像。⌘N 不变。
### 行为
- 有「+」的页面：清单、日历、四象限（iPad 的清单页 `IOSPadListPage` 也有）。打卡、番茄钟原本就没有，保持没有。
- 点击新建；拖动 6pt 以上才算拖动（`DragGesture(minimumDistance: 6)`，手势只挂在「+」自身，不影响列表滚动、左右滑和边缘返回）。拖动时放大 1.1 倍、阴影加深、轻触感；松手吸附到更近的左 / 右边缘，垂直位置保留，spring 动画（减弱动态效果时改为淡入淡出）。VoiceOver 提供「移到左侧 / 移到右侧」动作。
- 清单页的日历小按钮：与「+」成组（在「+」上方），一起移动；组高 110pt，随组计算活动范围。
- 四象限：拖放悬停某个象限时，按钮变为 35% 透明且不接收事件。
- 活动范围：页面内容区（系统导航栏、iPhone 悬浮标签栏、iPad 侧栏都在它之外）再减去 iPhone 自绘页眉（顶部 64pt）；日历月 / 年视图再减去日面板高度（收起或展开，用 `onGeometryChange` 量），所以不会盖住面板和展开箭头。
- 持久化：UserDefaults 键 `iosFabPlacement`，值 `吸附边:垂直比例`（`IOSFabPlacement`）。只存相对值，换算由 `IOSFabArea` 完成，旋转、窗口缩放、compact 与 pad 布局切换后都落在合法位置。iPhone、iPad 与各页面共用一份：比例本来就与设备无关，且 Split View 在 compact / pad 间切换时位置保持一致。
- 恢复默认位置：设置 → 外观与显示 →「恢复「+」默认位置」（iPhone 设置页与 iPad 全屏设置都有）。默认是右下角。
### 其他布局跟随
- 列表、日历周视图当天列表、年视图网格的底部留白：「+」停在靠底区域（垂直比例 ≥ 0.7）时让出整组高度，否则只留 16pt（`IOSFabMetrics.contentInset`）。
- 番茄钟底部横幅：「+」靠底时横幅两侧各多留 68pt，长文案不会压到按钮（`IOSToastBanner.sideInset`）。卡片内的锚定提示不受影响。
### 纯函数与测试
`IOSFabLayout.swift`：`IOSFabPlacement`（解析 / 序列化 / 容错）、`IOSFabArea`（`center(for:)` 相对 → 绝对、`clamp`、`snap`）、`IOSFabMetrics`（尺寸、留白）。`IOSFabLayoutTests` 13 个用例覆盖默认位置、页眉 / 底部面板限制、吸附与边选择、旋转后比例保持、空间不足退化、存取容错、留白。
### Debug 预置与截图
`BIANDAN_IOS_FAB=left-0.4`（`left|right-<比例>`）。截图在 `docs/ios/screenshots/ios-draggable-fab/`，并复制到 `docs/android/ui-reference` 的 02-list、14-ipad-tablet 并登记。
### 未验证
- simctl 不能合成拖动：拖动手势本身、点击与拖动的区分、触感、吸附 spring 动画、与系统边缘返回手势的冲突，都没有在模拟器上验证，需要真机检查。位置靠预置模拟，吸附与限制靠单元测试。
- 横屏、Split View 缩放后的位置没有截图。
- 手势被系统取消（来电、手势冲突）时没有单独收尾，下次拖动才会重置状态。
