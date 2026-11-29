# iOS / iPadOS 全局番茄钟倒计时与反馈

反馈：在日历或四象限里设一个番茄钟后没有任何反馈；希望日历像 macOS 一样有动态倒计时，启动要有反馈；任意 Tab 最顶层彩色圆环按钮前面加倒计时，点按可暂停或结束。

## 根因

番茄钟其实已经启动。`LiveQuickActionRunner` / `DemoQuickActionRunner` 调用 `model.startPomodoro(minutes:item:)`，核心把 `AppModel.pomodoro` 设为新的 `PomodoroSession` 并启动 `pomodoroTicker`。但 iOS 端只有「番茄钟」页（`IOSFocusPage`）读取 `model.pomodoro`。快捷操作面板在 `Task` 里触发动作后既不关闭，也没有 toast 和触觉；页眉、待办行、日历、四象限都没有订阅。结论：会话在跑，界面没有订阅者，核心没有 bug，因此没有改动 `Sources/BiandanMac`。

第二个缺口：核心的 `finishPomodoro(completed: true)` 只在 500ms 的前台 ticker 里触发，通知 `trigger: nil`。App 被系统挂起后 ticker 停止，到点没有通知，专注记录也要回到前台才写入。`PomodoroSession` 基于日期（`remaining(at:)`），回到前台后时间是准的。

## macOS 参考实现

- `PomodoroToolbarButton`（PomodoroPanel.swift）：工具栏里的倒计时标签，`TimelineView(.periodic by 1)`，点开 `PomodoroPanel` popover。
- `OccurrenceCard`（OccurrenceCard.swift）：关联任务（`session.link?.occurrenceID == item.id`）的卡片右下角显示 `CardPomodoroBadge`（`PomodoroDial` + 时钟 + 百分比）。日历日列表、四象限、清单都复用该卡片。macOS 日历没有单独的页头倒计时。

iOS 对应：页眉倒计时 chip = 工具栏按钮；关联行的 badge = `CardPomodoroBadge`。`PomodoroDial` / `PomodoroPalette` 直接复用。

## 状态来源

唯一来源是 `AppModel.pomodoro: PomodoroSession?`（@Observable）及 `pausePomodoro / resumePomodoro / cancelPomodoro / finishPomodoro(completed:)`。iOS 只增加纯函数 `IOSPomodoroState`（由会话 + 当前时间派生阶段、时钟文本、关联判断），没有第二份计时状态，也没有新的计时器；视图用 `TimelineView` 每秒重绘。

## 阈值与布局

`IOSPomodoroChipStyle.style(availableWidth:dynamicTypeSize:)`：

| 样式 | 条件 | 内容 |
|---|---|---|
| full | 可用宽度 ≥ 230pt | 圆环 + mm:ss |
| compact | ≥ 170pt | 圆环 + 整分钟 |
| iconOnly | < 170pt | 仅圆环 |

动态字体大于 `.xxxLarge` 时降一级。iPhone 页眉用 `onGeometryChange` 量出页眉宽度，传 `宽度 - 120` 给 chip（iPhone 17 Pro 402pt → full）。标题 `lineLimit(1)`，会先被截断（截图里「全部…」），chip 不先缩。iPad：chip 是 `primaryAction` 工具栏组的第一项，在 AI 圆环左边，始终 full。暂停时圆环变灰并显示暂停符号。没有会话时页眉与原来一致。

关联行 badge：清单/日历卡片（iPhone 与 iPad）显示圆环 + mm:ss；四象限行在 iPad 显示圆环 + mm:ss，iPhone 半宽象限行只显示圆环。点按打开同一个控制面板。

## 开放问题的决定

1. **chip 宽度 / 降级阈值**：见上表，纯函数并有单元测试。
2. **Live Activity / 灵动岛**：不做，见下节。
3. **启动反馈形式**：面板关闭 + 中等力度触觉（`UIImpactFeedbackGenerator`）+ 顶部 toast「已开始 N 分钟专注：标题」，2.5 秒后自动消失（**已过时**：顶部 toast 已被「提示锚定到卡片」一节取代）。放在面板的 `run(.pomodoro)` 里，Live 与 Demo runner 一致，runner 不改。toast 暂停 / 结束时也复用。toast 显示期间会盖住页眉（iPhone 上盖住标题和 AI 圆环），2.5 秒后恢复。
4. **结束专注确认**：提前结束一律用 `confirmationDialog` 确认：「提前结束并记录 N 分钟」（专注满 1 分钟才可用，即 `canFinishEarly`）、「放弃，不记录」、取消。暂停 / 继续不需要确认。
5. **结束通知的排定**：开始 / 继续时排一条 `UNTimeIntervalNotificationTrigger`，时间 = 剩余 + 1 秒，id `biandan.pomodoro.end`；暂停、取消、结束时取消，继续时重排。+1 秒是为了让前台时核心的通知（500ms 内触发）先到并取消它，避免重复。仅在系统通知可用且 `model.reminderStatus` 已授权时排，从不弹授权请求，失败静默。自然结束时前台补一次成功触觉和 toast「「标题」专注完成」。决策由纯函数 `IOSPomodoroAlert.plan(session:now:authorized:)` 给出并有测试。
6. **iPad chip 位置**：页眉工具栏的 `primaryAction` 组首位（AI 圆环左侧），不用右侧栏，沿用之前对 iPad 交互的决定。控制面板在 iPad 是 popover，iPhone 是半高 sheet（detent 300，`presentationCompactAdaptation(.sheet)`）。

控制面板内容：关联标题、剩余时钟、暂停 / 继续、结束、打开番茄钟页（iPhone 切到第 5 个 Tab，iPad 切侧栏「番茄钟」）。

## Live Activity：未做

需要新增 widget extension target、ActivityKit 与 `NSSupportsLiveActivities`、本地或推送更新通道，以及 project.yml 的签名调整。这些超出本次范围，也不做假入口。后续可作为单独功能。

## 模拟器无法验证的部分

- 触觉反馈（启动中等力度、结束成功）：模拟器没有 Taptic Engine，只能验证代码路径，感受需要真机。
- 真实的后台计时：App 被挂起后的行为、回到前台的时间补偿，需要真机锁屏 / 切后台测试。
- 通知投递：到点本地通知实际是否弹出、声音、静音 / 专注模式的影响。

## 演示预设与截图

Debug 构建，`BIANDAN_IOS_DEMO=1`，不使用任何真实账号：

- `BIANDAN_IOS_POMODORO=running|paused`：启动时有一个关联「整理季度汇报」的 25 分钟会话（已过 7 分钟，不启动 ticker，所以时钟随真实时间走）。
- `BIANDAN_IOS_SHEET=pomodoro-panel`：打开控制面板；`pomodoro-toast`：在关联卡片上显示启动提示；`pomodoro-toast-bottom`：强制显示底部横幅（锚点不可见时的落点）。
- `BIANDAN_IOS_TAB=0…4` 选 Tab。

截图在 `screenshots/ios-pomodoro-global/`（iPhone 17 Pro 与 iPad 13）：

| 内容 | iPhone | iPad |
|---|---|---|
| 清单 Tab 运行中 | ![](screenshots/ios-pomodoro-global/iphone-tab0-running.png) | ![](screenshots/ios-pomodoro-global/ipad-running.png) |
| 暂停（灰色 + 暂停符号） | ![](screenshots/ios-pomodoro-global/iphone-tab0-paused.png) | ![](screenshots/ios-pomodoro-global/ipad-paused.png) |
| 控制面板 | ![](screenshots/ios-pomodoro-global/iphone-panel.png) | ![](screenshots/ios-pomodoro-global/ipad-panel.png) |
| 启动 toast | ![](screenshots/ios-pomodoro-global/iphone-toast.png) | ![](screenshots/ios-pomodoro-global/ipad-toast.png) |

iPhone 其他 Tab（运行中）：[日历](screenshots/ios-pomodoro-global/iphone-tab1-running.png)（页眉 chip + 当日列表关联行 badge）、[四象限](screenshots/ios-pomodoro-global/iphone-tab2-running.png)、[四象限暂停](screenshots/ios-pomodoro-global/iphone-tab2-paused.png)、[打卡](screenshots/ios-pomodoro-global/iphone-tab3-running.png)、[番茄钟](screenshots/ios-pomodoro-global/iphone-tab4-running.png)。iPad 的四象限面板截图（ipad-panel）里关联行有圆环标记，其他 iPad 页面的 chip 位置相同，iPad 另有 [日历](screenshots/ios-pomodoro-global/ipad-calendar-running.png)、[四象限](screenshots/ios-pomodoro-global/ipad-quadrant-running.png)、[打卡](screenshots/ios-pomodoro-global/ipad-checkin-running.png)、[番茄钟](screenshots/ios-pomodoro-global/ipad-focus-running.png) 页的运行中截图，均可见页眉 chip，日历与四象限行可见 mm:ss 标记。

## 验证

- iOS：iPhone 17 Pro `xcodebuild test`，453 个测试 0 失败；iPad 13 `xcodebuild build` 成功。
- macOS：`swift build && swift test`，424 个测试，1 个跳过，0 失败。

## 一次只能进行一个番茄钟（FEAT-001）

- 所有启动入口统一走环境值 `iosStartPomodoro`，由根视图用纯函数 `IOSPomodoroStartGuard.decide` 判定：没有计时 → 开始；进行中/暂停的就是这一项 → 打开控制面板；其他情况（别的事项或自由专注）→ 弹出提示「已有番茄钟进行中：<标题>（剩余 mm:ss）。一次只能进行一个番茄钟，请先结束当前番茄钟。」，按钮「查看当前番茄钟」「取消」。暂停中的计时在标题后显示「已暂停」。
- 不提供「结束并开始新的」，避免多一条确认路径和误丢记录；用户在控制面板里自行结束。
- 执行器（Live/Demo `.pomodoro`）也调用 `decide`，只在 `.start` 时才调用 `model.startPomodoro`，因此任何入口都不能覆盖已有计时。
- 核心 `AppModel.startPomodoro` 会直接覆盖 `pomodoro`，macOS 菜单（CardQuickActions、PomodoroPanel）依赖该行为，所以不改核心，macOS 保持原样。

## 提示锚定到卡片（FEAT-002）

- 顶部不再显示任何番茄钟提示。启动、暂停/继续、自然结束的提示都带一个锚点（条目 id）：
  - 锚点卡片当前可见：在该卡片下沿内侧显示胶囊气泡（「已开始 25 分钟专注」），卡片加 1.5pt 橙色描边，番茄钟徽标弹一下；气泡盖住操作栏而不是标题，且不超出行边界（List 行会裁剪）。
  - 锚点不可见或没有锚点（番茄钟页、详情页启动）：落到底部横幅，iPhone 在悬浮标签栏上方，iPad 贴底部安全区。
- 落点由纯函数 `IOSToastPlacement.resolve(anchor:visible:)` 决定，卡片出现/消失时登记到 `IOSToastCenter`。提示显示期间卡片滚出屏幕，会自动改为底部横幅。
- 时长：启动、结束 2.5 秒；暂停/继续 1.8 秒。减少动态效果时只做淡入淡出。VoiceOver 播报由 `IOSToastCenter.show` 统一发出。
- 象限页的卡片只有徽标，没有 `IOSTodoCard`，因此始终落到底部横幅。
- 截图：`screenshots/ios-pomodoro-polish/iphone-pomodoro-toast.png`、`iphone-pomodoro-toast-bottom.png`。

## 控制面板与番茄钟页改版

- 控制面板：关联事项行（列表色点，点按关闭面板并打开详情；无关联显示「自由专注」）、大圆环 + mm:ss + 状态、橙色「暂停/继续」、红字描边「结束」（保留确认）、「今日 N 颗 · M 分钟」；右上角「番茄钟页」小按钮。iPhone 高度档位 `[.height(440), .large]`，内容可滚动。
- 番茄钟页：空闲 / 进行 / 暂停三种版式；时长快捷 15/25/45/60 加「专注」步进；开始专注走 `iosStartPomodoro`；结束同样需要确认；下方内嵌「今日记录」卡片。
- 移除了「休息」「暂停」时长步进：核心没有休息/暂停计时，保留的 `biandan.ios.breakMinutes` / `pauseMinutes` 存储值不再使用，也不会假装有这些功能。
## 一次只能一个番茄钟：规则表与截图（FEAT-004 补充）
| 当前状态 | 点开始（目标事项） | 结果 |
|---|---|---|
| 没有计时 | 任意 | 开始，提示「已开始 N 分钟专注」 |
| 进行中/暂停，且就是该事项 | 任意 | 打开控制面板 |
| 进行中/暂停，是别的事项或自由专注 | 任意 | 弹出 alert「无法开始番茄钟」：已有番茄钟进行中：<标题>（剩余 mm:ss）。一次只能进行一个番茄钟，请先结束当前番茄钟。按钮「查看当前番茄钟」「取消」 |
- 不做「结束并开始新的」：多一条确认路径，且容易误丢正在进行的记录。
- 核心 `AppModel.startPomodoro` 未改，仍会覆盖；macOS 菜单依赖该行为，保持不变。Android 有同样问题，由之后的工作流处理，本次不碰 Android 代码。
- 截图：`screenshots/ios-pomodoro-polish/pomodoro-blocked-iphone.png`、`pomodoro-blocked-ipad.png`。Debug 预置 `BIANDAN_IOS_POMODORO=running` + `BIANDAN_IOS_SHEET=pomodoro-blocked`（对另一条事项点开始）。

## ios-pomodoro-polish 汇总
- 提示：锚定在被启动的卡片内沿（气泡 + 1.5pt 橙描边），卡片不可见或无锚点时落到底部横幅（iPhone 在悬浮标签栏上方）。时长：启动/结束 2.5 秒，暂停/继续 1.8 秒。顶部提示不再使用。
- 控制面板 iPhone 高度档位 `[.height(440), .large]`：440pt 刚好放下关联行、圆环、两个按钮与今日统计，不需要半屏 medium 那样留一大片空白；内容超出时可滚动。iPad 为指向触发元素的 popover。
- 番茄钟页重做为空闲/进行/暂停三种版式；去掉「休息」「暂停」步进，因为核心没有休息或暂停时长的计时，留着是假功能。
- 新增 Debug 环境变量：`BIANDAN_IOS_SHEET=pomodoro-toast`（锚定提示）、`pomodoro-toast-bottom`（强制底部横幅）、`pomodoro-blocked`（拦截 alert）；`BIANDAN_IOS_POMODORO=running|paused`；`BIANDAN_IOS_WIDTH`（只覆盖布局模式宽度）。
- 截图（均在 `screenshots/ios-pomodoro-polish/`）：`panel-iphone-running/paused.png`、`panel-ipad-running/paused.png`、`focus-page-{iphone,ipad}-{idle,running,paused}.png`、`iphone-pomodoro-toast.png`、`iphone-pomodoro-toast-bottom.png`、`toast-ipad-anchored.png`、`pomodoro-blocked-{iphone,ipad}.png`、`rows-7icons-{iphone,ipad}.png`。
- 验证：iPhone 17 Pro 与 iPad 13 各 502 个测试（1 跳过）0 失败；macOS `swift test` 433 个测试（1 跳过）0 失败。
- 未验证：触觉反馈、系统 `Menu` 的真实点按、App 在后台时的真实计时与到点通知（只有规则单测）、窄宽度图标收纳的截图。
## 关联事项选择器与「只看今天」排查（ios-fields-and-dates）
### 问题
番茄钟页的关联选择器固定调用 `model.items(for: .today)`，用户在侧栏 / 日历里切到别的视图或日期后，打开番茄钟页只能选今天的事项。打开番茄钟页本身还会把 `sidebarSelection` 覆盖成番茄钟，原视图信息丢失。
### 设计
- `IOSViewContext`（`@Observable`，跨页保存，不持久化）记住日历选中日 `calendarDay` 和最近一次停留的清单类视图 `lastFilter`。
- 选择器 `IOSLinkPickerSheet`：顶部搜索（标题、备注、分类，不分大小写），下面一排范围胶囊，列表按日分组，每组标题是中文日期 + 橙色相对标签（`11月27日 周五 2天前`），第一行「不关联」。全天事项不显示 00:00。
- 范围：今天 / 近 7 天 / 当前视图（仅当最近停留的视图不是今天、近 7 天、全部时出现）/ 日历所选（选中日不是今天时出现）/ 全部待办。默认范围：最近视图是近 7 天或其他清单就沿用它，否则今天。
- 只列待完成事项（与原来一致，`canPomodoro`），按开始日、开始时刻升序，无日期排最后。范围内没有结果时显示空状态并提示换范围。
- 截图：`screenshots/ios-fields-and-dates/{iphone,ipad13}-focus-picker-next7.png`。启动：`BIANDAN_IOS_DEMO=1 BIANDAN_IOS_TAB=4 BIANDAN_IOS_SHEET=focus-picker BIANDAN_IOS_LINK_SCOPE=next7`（也可 `all`、`day` 配 `BIANDAN_IOS_CAL_DAY=YYYY-MM-DD`、`view` 配 `BIANDAN_IOS_SELECT`，`BIANDAN_IOS_LINK_SEARCH=文字`）。
### 「写死今天」排查表
| # | 位置 | 结论 | 处理 |
|---|---|---|---|
| 1 | 番茄钟关联选择器 | 缺陷 | 上面的新选择器 |
| 2 | 日历页选中日只存在页面 `@State` | 缺陷：切标签后重置 | 上移到 `IOSViewContext.calendarDay` |
| 3 | 日历页「+」预设日期 | 已跟随选中日 | 保持，加测试 |
| 4 | 其他页「+」、iPad 快捷键新建 | 清单页沿用 macOS（今天）；当前页是日历时用选中日 | `IOSNewTaskDefaults.preset` + 测试 |
| 5 | 四象限「+」与表头 | 今天正确（四象限没有日期选择） | 保持，仅换格式化 |
| 6 | 四象限「近 N 天」范围 | 从今天起算正确 | 保持 |
| 7 | 改期快捷项（今天 / 明天 / 下周一） | 相对今天正确 | 保持；新增「选日期…」自选绝对日期（zh_CN 图形选择器） |
| 8 | 时光轴 | 「从现在起」进度条，今天正确 | 保持 |
| 9 | 打卡页近 14 天、今日打卡 | 打卡按真实日期，今天正确 | 保持 |
| 10 | 智能添加默认日期 | 解析基准是真实今天；文字里没有日期时应取日历选中日 | 日历在屏幕上时用选中日，其余今天 |
| 11 | 新建面板文字没有日期 | 面板预设日期优先 | 保持并加测试 |
| 12 | 重复任务改规则 `fromDate` | 从今天起生效，与 macOS 一致 | 保持 |
| 13 | 番茄钟页「今日」记录与统计 | 标签就是今日 | 保持 |
| 14 | 统计页范围 | 以今天结束，正确 | 保持 |
| 15 | 设置里的备份 / 同步时间 | 显示时间戳，不是今天语义 | 只换成中文时间格式 |
| 16 | 重复规则选择器里的 `LocalDate.today()` | 有 model 时应用 `model.today` | 已改 |
| 17 | 导入页默认日期 | 没有 `Date()` / today 默认值 | 无需改 |
### 原则
**「今天」在事情由真实时钟定义时是对的**：今日统计、打卡、逾期判断、时光轴、四象限近 N 天、改期快捷项今天 / 明天 / 下周一、解析相对词、重复规则从今天起生效。**用户选了日期或视图时以用户的选择为准**：日历选中日决定新建默认日期和「+」；番茄钟关联选择器按当前视图 / 日期 / 搜索筛选。
