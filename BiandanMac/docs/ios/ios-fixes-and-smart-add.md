# iOS 修复与智能添加（5 项问题）
分支 `feature/ios-ipados`。核心（`Sources/BiandanMac`）与 macOS 界面、BiandanAPI 均未改动。截图在 `screenshots/ios-fixes/`，由 `BIANDAN_IOS_DEMO=1` 演示数据生成。

## 1. 底栏下方还能看到列表
- **原因**：`IOSTabView` 是 ZStack，页面铺满全屏，悬浮底栏（半透明玻璃）叠在上面，各页只靠 `contentMargins`/`padding` 让最后一行躲开，其余行都从底栏下透出。
- **方案**：改为 `VStack { 页面; 底栏 }`，底栏背后是不透明的暖色底（`IOSColors.backgroundBottom`，顶部 14pt 渐隐，延伸到 Home 指示条下）。页面在底栏上沿结束，内容只会从底栏上沿滑入。原先 120/110/92pt 的补偿改为 72/16/8pt。
- **取舍**：最初尝试 `.safeAreaInset(edge: .bottom)`，但不会传入各页内部的 `NavigationStack`，行和 + 按钮仍在底栏下，所以改用 VStack。iPad 没有悬浮底栏，不受影响。
- 截图：`iphone-tab0-list.png`、`iphone-tab1-calendar.png`、`iphone-tab2-quadrant.png`、`iphone-tab3-habit.png`、`iphone-tab4-focus.png`、`ipad-list.png`。

## 2. 列表中显示分类
- **原因**：`IOSTodoCard` 只显示标题、剩余时间、日期和备注，分类颜色只用在复选框圈上。
- **方案**：新增 `IOSCategoryTag`（圆点 + 分类名，底色为分类色 12%），放在日期行末尾，不影响操作按钮栏。纯函数 `IOSCategoryLabel.make` 有单元测试。
  - 清单页、日历日列表、iPad 内容列：显示彩色标签；在单个分类清单内（`hideListID`）隐藏，避免重复。
  - 四象限行较窄：只显示 7pt 圆点，分类名放在无障碍标签里。
  - 默认清单显示其名称「未分类」。
- 截图：`ipad-list.png`（标签在日期行）。

## 3. 日历月 / 年视图
- **原因**：月视图是固定高度的大网格卡片（每行约 72pt，最多 6 行），年视图只是 12 个按钮，没有日程信息，日列表被挤到屏幕底部。
- **方案**：
  - 月：网格按可用高度均分行高；每格显示日期数字（今天 / 选中为圆）和最多 N 条一行的彩色标题条（N 由格高决定：iPhone 约 2，iPad 最多 4–5），超出显示「+k」，已完成的变淡；格高 ≥ 96pt 才显示农历。
  - 年：12 个迷你月（宽度 < 600pt 为 3 列，否则 4 列），日期数字按热度分四档（0、1、2–3、4+）着色；点月份标题进入月视图，点某天选中该天。
  - 日面板：点某天后在布局内展开底部面板（不是弹窗，待办仍可操作）。收起为 44pt 条「M/D 周X · n 条」，展开约占 42% 高度，复用 `IOSOccurrenceRow`（行内操作与左滑照常可用）。
  - 周视图不变。iPad 内容列改用同一 `IOSCalendarPage(showsHeader:false)`，`IOSCalendarView` 只保留 `localDate`（`IOSFormParts` 在用）。
  - 聚合逻辑 `IOSCalendarAggregate`（按天索引、排序、标题条截断、热度）有单元测试。
- **取舍**：月 / 年网格遵循「全部 / 待完成 / 已完成 / 仅重要」筛选，周条带不遵循（与原来一致）。iPhone 年视图可滚动，12 月最后一行在未滚动时会被悬浮按钮盖住一部分。
- 截图：`iphone-cal-month-collapsed.png`、`iphone-cal-month-expanded.png`、`iphone-cal-year.png`、`iphone-cal-week.png`、`ipad-cal-month.png`、`ipad-cal-year.png`。

## 4. 四象限拖动换象限
- **原因**：象限行只有长按弹出面板，没有拖放。
- **方案**：每行 `.draggable`，载荷为字符串 `biandan-occ:<occurrenceID>`（不新增自定义 UTType，不改 Info.plist）；每个象限面板 `.dropDestination(for: String.self)`，悬停时描边加粗到 3.5pt、填充色 18%、轻微放大，并有触感反馈（目标变化 `.impact`，成功 `.success`）。落点经纯函数 `IOSQuadrantDrop.resolve` 判断（外部文本、未知 id、同象限返回 nil），再调用核心已有的 `AppModel.moveToQuadrant`（乐观更新、写入 outbox、可撤销）。空象限也可放入。iPad 同一份代码。
- **取舍：用右键菜单而不是长按面板**。`.draggable` 的抬起和 `onLongPressGesture` 都在约 0.5 秒触发，会互相抵消（不移动就松手会取消长按）。因此 `.longPressOnly` 模式改为 `.contextMenu`，由系统区分：按住 = 菜单，按住并移动 = 拖动，滚动不受影响。菜单含「更多操作…」（打开原面板）、完成 / 撤销、收藏、删除。`.full` 模式未改。
- **重复任务**：象限是任务属性而不是某一次出现的属性，所以拖动一次会移动该任务的所有出现。
- 截图：`iphone-quadrant.png`、`iphone-quadrant-drop-hover.png`（`BIANDAN_IOS_SHEET=quadrant-drop-hover` 预设，高亮「重要但不紧急」）、`ipad-quadrant.png`、`ipad-quadrant-drop-hover.png`。

## 5. 智能添加（彩虹圆环）
- **原因**：圆环弹出的是 macOS 的 `QuickAddBar` 单行输入条，样式与添加待办不一致，也没有预览和修改的步骤；iPad 没有入口。
- **方案**：新的 `IOSSmartAddView` 半屏 / 全屏表单（`.medium/.large`，暖色玻璃卡片，`iosFormSheetSizing()`）。
  1. 输入：多行文本框、`PasteButton`（不触发粘贴权限提示）、「识别」按钮、识别引擎标签（规则识别 / AI · 模型名 / 端侧模型 iOS 26），开启 AI 但没填 Key 时给出设置链接，并有一行联网说明（AI 识别会把文字发送到哪个主机；启用决策模型时同时说明 DashScope）。
  2. 预览：每条候选一张卡片，可勾选、改标题、日期时间、象限、分类（已有清单或建议的新清单）、地点，显示识别备注；底部「添加 N 条」。识别不到时给提示和「按一条待办添加」。
  - 流程：`ScheduleExtractor.extract`（与 macOS 同一份）→ `ScheduleCategorizer.apply` → 提交时先 `createList(select:false)` 补建缺失清单，再 `createTask`。编排放在可测试的 `IOSSmartAddEngine`（可注入 extract 闭包，`commitPlan` 为纯函数）。
  - 设置：`IOSAISettingsSheet` 新增「AI 决策（可选）」：开关、地域、业务空间 ID、灵敏度、DashScope Key（`DecisionKeyStore`）、测试（`DecisionGate.test`）。
  - iPad：内容列工具栏增加彩虹圆环按钮。
- 截图：`iphone-smart-add.png`、`iphone-smart-add-result.png`、`ipad-smart-add.png`、`ipad-smart-add-result.png`、`iphone-settings-ai-decision.png`、`ipad-settings-ai-decision.png`。

### 与 macOS AI 决策模型的结合
- **macOS 能做的**：截图 / 剪贴板 / 拖入文字 / 服务菜单作为输入，规则 + 端侧模型 + OpenAI 兼容接口提取，决策模型先判断「有没有日程」，用量统计。
- **iOS 已编译进来的共享代码**（只排除 `MCP/**`）：`ScheduleExtractor`、`RuleScheduleExtractor` / `SentenceScheduleParser`、`AIScheduleExtractor`、`ScheduleCategorizer`、`DecisionGate`、`AIKeyStore` / `DecisionKeyStore`（Keychain）。
- **FoundationModels**：`ScheduleExtractor` 中 `#if canImport(FoundationModels)` + `@available(iOS 26)` 分支，iOS 26 且开启 Apple Intelligence 的真机可直接用端侧模型；模拟器回退到规则识别。
- **OpenAI 兼容接口**：默认 `https://api.deepseek.com`，可改地址与模型名；Key 存 Keychain；仅在用户选择 AI 模式时联网，界面有说明。
- **DashScope 决策**：阿里云百炼 `decision-model-preview`，3 秒超时，判断没有日程时跳过 AI 调用；默认关闭。

### macOS 专属、iOS 没有的能力与扩展点
| 能力 | iOS 状态 | 扩展点 |
|---|---|---|
| 屏幕截图 OCR（ScreenCaptureKit + Vision） | 没有 | 照片 / 截图选取后用 Vision 识别文字，作为 `IOSSmartAddInput` 新分支 |
| 悬浮球、全局快捷键、Services 菜单 | 没有 | iOS 不允许；可改为 Share Extension / App Intents / 快捷指令 |
| 剪贴板监听、拖入文字 | 没有 | 现用 `PasteButton` 手动粘贴；拖入可加 `.dropDestination` |
| 决策统计 / AI 用量统计页面 | 没有 | 共享的 `AIUsage*` 数据已在，缺 iOS 视图 |
| `IOSSmartAddInput` | 只有 `.text` | 代码注释里留了 照片 / 截图 / Share Extension / App Intents 的位置 |

## 剩余差异
- 年视图 iPhone 上 12 月行在未滚动时被 + 按钮遮挡一部分。
- 重复任务的象限按整个任务生效，不能只移动某一天。
- 智能添加没有 macOS 的屏幕预览窗口和用量统计。
- 番茄钟休息 / 暂停时长仍只是本机设置。

## 验证记录
- iOS `xcodegen generate` 后 `xcodebuild test`：iPhone 17 Pro（`3AC77839-…`）与 iPad 13（`6E62D45B-…`）各 408 个测试，1 跳过，0 失败（基线 387；新增 IOSCategoryTests 4、IOSCalendarAggregateTests 7、IOSQuadrantDropTests 4、IOSSmartAddTests 6）。
- macOS `swift build` 通过，`swift test` 424 个测试，1 跳过，0 失败（与基线相同）。
- 截图均在模拟器中查看过。

## 未做 / 未验证
- simctl 不能合成拖动、长按、左滑、点按，所以象限拖放、右键菜单与拖动的判别、触感反馈、日历点按展开面板、智能添加的粘贴 / 菜单 / 提交点按都没有截图验证；拖放落点与提交计划由单元测试覆盖（`IOSSmartAddEngine.commit` 本身没有单元测试）。需要真机手动检查。
- 没有用真实账号验证。
- iOS 26 端侧 FoundationModels 在模拟器上不可用，未测试。
- 没有 API Key，真实的 AI 与 DashScope 调用未测试。
- 未截取「列表滚动到底」的状态（simctl 不能滚动），底部留白由布局保证。
