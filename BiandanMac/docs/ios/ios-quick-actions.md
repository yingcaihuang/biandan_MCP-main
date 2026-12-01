# iOS / iPadOS 待办快捷操作（行内图标、左右滑、快捷操作面板）
分支 `feature/ios-ipados`。需求：清单里每条待办（不论什么状态）都有一排小按钮方便快速操作；单条待办支持左滑出快捷操作，放不下的用「…」打开。
只改 iOS 目录（`BiandanMac/iOS`），macOS 界面、共享核心与 `BiandanAPI` 不动。

代码位置：
- `iOS/Sources/IOSQuickActions.swift`：操作枚举 `IOSQuickAction`、可用性规则 `IOSQuickActionRules`（纯函数，有单测）、执行器 `LiveQuickActionRunner` / `DemoQuickActionRunner`（Debug 演示模式只改本地快照）、环境值 `iosQuickActionRunner`。
- `iOS/Sources/IOSQuickActionViews.swift`：行内按钮条 `IOSRowActionBar`、面板 `IOSQuickActionPanel`、修饰器 `iosQuickActions(item, mode:)`。
- `iOS/Tests/IOSQuickActionTests.swift`：规则与演示执行器测试。

## 功能映射表
| 操作 | 核心 API | 放在哪里 | 说明 |
|---|---|---|---|
| 完成 / 撤销完成 / 恢复 | `AppModel.toggleCompletion` | 右滑（可整行滑到底）、面板 | 按状态三态切换；行首圆圈照旧可点 |
| 放弃本次 | `AppModel.abandon` | 右滑（仅待办中）、面板 | |
| 改期：今天 / 明天 / 下周一 | `AppModel.rescheduleKeepingSpan` | 行内日历图标（系统菜单）、面板 | 保留时长与时刻；重复任务只改这一次，标题带「（只改这一次）」；与当前开始日相同的选项不显示 |
| 清除日期（无日期） | `AppModel.clearSchedule` | 行内日历菜单、面板 | 仅非重复且已有日期 |
| 移到象限 | `AppModel.moveToQuadrant` | 面板（四色块，当前打勾） | |
| 移到分类 | `AppModel.moveTask` | 行内文件夹图标（系统菜单）、面板 | 当前分类打勾；面板末行「新建分类…」复用 `IOSAddListSheet` |
| 收藏 / 取消收藏 | `AppModel.updateTask(collected:)` | 行内星标、左滑、面板 | 已收藏显示实心橙色星 |
| 番茄钟 15/25/45/60 分钟 | `AppModel.startPomodoro(minutes:item:)` | 面板 | 仅待办中且已登录 |
| 重复规则 | 详情页「时间/重复」区（`updateRecurrence`） | 面板 | 打开详情并展开时间区（`IOSTaskDetailView(openTime:)`、环境值 `iosOpenRepeat`），不另写规则编辑器 |
| 复制标题 | `PlatformActions.copyToPasteboard` | 面板 | |
| 删除 | `model.deleteRequest` → 根视图 `DeleteTaskSheet` | 左滑（红色，不可整行滑到底）、面板 | 重复任务在删除弹窗里选范围 |
| 失败提示 | `model.operationError` | 根视图 alert；面板内 `.iosOperationAlert()` | |

## 行内 / 滑动 / 面板的分配
- **行内 7 个图标**（FEAT-002 起，卡片底部右对齐，可见 28pt 圆形，点击区 44×44）：改期、移到分类、收藏、移到象限、番茄钟、删除、更多（打开面板）。移到象限的图标位置与行为不变，象限页（四象限 tab）不变。点图标不会进入详情；点卡片其余地方照旧进详情。
  - 番茄钟只对「待办中且已登录」的事项出现，所以其他状态是 6 个。
  - 删除图标红色，走 `.delete` → `model.deleteRequest` → 根视图 `DeleteTaskSheet`（重复任务在弹窗里选范围）。删除与前一个图标之间留 4pt 间隙（`inlineDeleteGap`），防止误点；宽度不够时最先去掉这 4pt。
  - 窄宽度收纳：可用宽度除以 44 取整放不下时，按 `inlineHideOrder` 依次收进「更多」面板：象限 → 改期 → 分类 → 收藏 → 番茄钟。删除和更多永不收起。被收起的操作仍可在面板里做。规则是纯函数 `IOSQuickActionRules.inlineLayout`，有单元测试。
  - 番茄钟图标：没有计时时是选 15/25/45/60 分钟的系统 `Menu`；已有计时且就是这一项时点开控制面板；别的事项在计时时点一下弹出冲突提示（见 ios-pomodoro-global.md）。
- **右滑**：完成 / 撤销完成 / 恢复（绿色，可整行滑到底），待办中再加灰色「放弃」。
- **左滑**：删除（红）、收藏 / 取消收藏（橙）、更多（灰，打开面板）。删除不允许整行滑到底，避免误删。
- **面板**（参考图 2 的顺序）：标题 + 时间摘要 → 完成本次 / 放弃本次（已完成换成「撤销完成」，已放弃换成「恢复」）→ 改期 → 移到象限 → 移到分类 → 番茄钟 → 底部四钮（收藏、重复规则、复制标题、删除）。iPad 为 popover（箭头指向该行）；iPhone 自动变为半屏 sheet（`.presentationCompactAdaptation(.sheet)`，medium / large 两档）。

## 可用性规则
| 状态 | 状态操作 | 其余 |
|---|---|---|
| 待办中 | 完成、放弃 | 改期、象限、分类、收藏、重复规则、复制标题、删除、番茄钟（需登录） |
| 已完成 | 撤销完成 | 改期、象限、分类、收藏、重复规则、复制标题、删除 |
| 已放弃 | 恢复 | 同上 |

「清除日期」仅 `!isRepeating && !undated`。与 macOS 的差别：macOS 对非待办中的项隐藏改期 / 象限，iOS 按需求对所有状态都开放（核心 API 没有状态限制）。

## 每页取舍
| 页面 | 行内图标 | 左右滑 | 面板 | 说明 |
|---|---|---|---|---|
| iPhone 清单页 `IOSListPage` | 有 | 有 | sheet | 列表从 `ScrollView + LazyVStack` 改为 `List`（`swipeActions` 只在 `List` 里生效）；保留下拉刷新、FAB、底部留白 |
| iPhone 日历页当天列表 `IOSCalendarPage` | 有 | 有 | sheet | 同上改 `List` |
| iPad 内容栏 `IOSOccurrenceList` | 有 | 有 | popover | 行内按钮不影响 `List(selection:)` 点选 |
| iPad 日历 `IOSCalendarView` | 有 | 有 | popover | |
| 四象限 `IOSQuadrantPage` | 无 | 无 | 长按打开 | 象限格窄且是 ScrollView，只做长按 |

## 与 macOS 的剩余差异
- 没有「稍后 / 提醒延后」：核心没有这个操作。参考图里的时钟图标对应 macOS 的番茄钟，iOS 放在面板里。
- 象限、番茄钟不在行内，只在面板里。
- iOS 暂无撤销入口：各 API 内部会登记撤销，但 iOS 没有设置 `model.undoManager`，所以登记不生效。
- 任意日期改期走详情页；快捷操作只提供今天 / 明天 / 下周一 / 无日期。
- 重复规则通过详情页的时间区编辑，没有 macOS 的 `RecurrenceSheet` 大弹窗。

## 截图
演示数据（`BIANDAN_IOS_DEMO=1`），截图在 `docs/ios/screenshots/quick-actions/`：

| 文件 | 内容 |
|---|---|
| `iphone17pro-rows.png` | iPhone 17 Pro 日历页当天列表，每行底部 4 个图标 |
| `iphone17pro-panel.png` | iPhone 快捷操作面板（半屏 sheet，重复任务显示「只改这一次」） |
| `ipad13-rows.png` | iPad 13 日历栏，每行 4 个图标 |
| `ipad13-panel.png` | iPad 快捷操作面板（popover，含番茄钟与底部四钮） |

![iPhone 行内图标](screenshots/quick-actions/iphone17pro-rows.png)
![iPhone 面板](screenshots/quick-actions/iphone17pro-panel.png)
![iPad 行内图标](screenshots/quick-actions/ipad13-rows.png)
![iPad popover](screenshots/quick-actions/ipad13-panel.png)

截图用的 Debug 预置：`BIANDAN_IOS_SHEET=quick-panel` 时，第一个出现 `onAppear` 的行在 1 秒后自动打开面板（仅 `#if DEBUG` 且演示模式）。`List` 的行出现顺序不固定，所以打开的不一定是第一行。复现：

```sh
SIMCTL_CHILD_BIANDAN_IOS_DEMO=1 SIMCTL_CHILD_BIANDAN_IOS_TAB=1 xcrun simctl launch <udid> ai.racore.Biandan.ios
SIMCTL_CHILD_BIANDAN_IOS_DEMO=1 SIMCTL_CHILD_BIANDAN_IOS_TAB=0 SIMCTL_CHILD_BIANDAN_IOS_SHEET=quick-panel xcrun simctl launch <udid> ai.racore.Biandan.ios
xcrun simctl io <udid> screenshot out.png
```

## 验证记录
- `cd BiandanMac && swift build && swift test`：424 个测试，1 个跳过，0 失败（macOS 无回归）。
- `cd BiandanMac/iOS && xcodegen generate && xcodebuild … test`，iPhone 17 Pro（`3AC77839-…`）与 iPad 13（`6E62D45B-…`）同一次运行：每台 387 个测试通过、1 个跳过、0 失败，`TEST SUCCEEDED`。
- 两台模拟器演示模式截图已人工查看：行内 4 个图标在所有行显示；iPhone 面板为半屏 sheet，iPad 面板为指向行的 popover；重复任务改期标题带「只改这一次」，非重复任务显示「无日期」选项。

## 未做 / 未验证
- 没有左滑展开的截图：`simctl` 不能模拟手势，SwiftUI 也没有以代码展开 `swipeActions` 的接口；要截图需另加 XCUITest 目标，本次按计划不加。左滑 / 右滑按钮集合由 `IOSQuickActionTests` 的规则测试覆盖，实际手势需真机或模拟器手动确认。
- 四象限长按、行内系统菜单（改期 / 分类）的展开状态未截图，未经人工视觉确认。
- 演示模式下执行器只改本地快照，真实账号下的写入走核心 API，未在真实账号上手动验证。

## 变更：行内加「移到象限」，iPad 清单改回单列
- 行内图标顺序（`IOSQuickActionRules.inlineActions`）：改期、移到分类、收藏、移到象限、更多。iPhone 与 iPad 相同。
- 「移到象限」：四宫格 `square.grid.2x2.fill`，着该待办当前象限的颜色；点开系统 `Menu`，四个象限各一项（色点，当前象限显示打勾）。选非当前象限走 `.quadrant` 动作（`AppModel.moveToQuadrant`，演示模式只改本地快照，撤销与错误提示沿用执行器）；选当前象限不动作（`IOSQuickActionRules.quadrantChoice` 返回 nil）。无障碍标签「移到象限：<当前象限>」。
- 每个图标可见 28pt、点击区 44pt，5 个共 220pt，iPhone 卡片内宽（320pt 屏约 260pt）放得下，间距未改。
- iPad 清单改回 `List` 单列后，行也用 `.full` 模式（左右滑 + 行内图标 + 面板）。`IOSQuickActionMode.noSwipe` 与长按菜单已删除。
- 截图：`screenshots/ios-inline-quadrant/`（`iphone-list.png`、`ipad13-list.png`、`ipad13-calendar-day-panel.png`，`BIANDAN_IOS_DEMO=1`，iPad 用 `BIANDAN_IOS_TAB=0|1`）。
- 未验证：象限菜单展开态（simctl 不能点按）、菜单中色点的实际着色、较窄机型（iPhone SE）未在模拟器上看，只按宽度推算；iPad 上 List 的左右滑手势未实测。
## 变更：行内 7 图标、删除与番茄钟（ios-pomodoro-polish）
- 上面「行内 4 个图标」「行内加移到象限」两段中的图标数量和顺序已被本节取代，现行顺序见「行内 7 个图标」。
- 截图（`BIANDAN_IOS_DEMO=1`，`BIANDAN_IOS_TAB=0`）：`screenshots/ios-pomodoro-polish/rows-7icons-iphone.png`、`rows-7icons-ipad.png`。
- 未验证：窄宽度收纳只有单元测试，没有截图。`BIANDAN_IOS_WIDTH` 只覆盖根视图选布局模式的宽度，不改变卡片实际宽度，在 iPhone 17 Pro 与 iPad 13 上试过，画面与不加变量相同，所以没有可用的收纳截图（需 iPhone SE 级设备或分屏）。系统 `Menu`（番茄钟时长、改期、分类、象限）的展开态、触觉反馈无法用 `simctl` 点按，未验证。
## 变更：行内弹出改为选择块（ios-row-popovers）
行内「改期」「移到分类」「移到象限」「番茄钟」不再用系统 `Menu`（一个很大的磨砂纵向列表，离按钮远）。改为 `.popover` 锚定在被点的图标上，箭头指向该图标，iPhone 上用 `.presentationCompactAdaptation(.popover)` 保持 popover。收藏仍是一点即切换，删除仍直接走删除确认，「…」仍是快捷操作面板。
- 容器 `IOSPickerPopover`（`IOSRowPickers.swift`）：小标题 + 内容，12pt 内边距，宽 210–280pt，暖色毛玻璃底（`ultraThinMaterial` 叠 `backgroundTop`），选中态橙色描边加浅橙底。容器内挂 `iosOperationAlert`，执行失败时选择块保留并提示。
- 改期、象限、番茄钟三个弹层都是粒子特效，待办行的弹层和快捷操作面板共用同一个组件：改期 `IOSRescheduleSlider`（粒子滑杆 `ParticleStopSlider`，在 `Sources/BiandanMac/Views/ParticleSlider.swift`；档位规则 `QuickRescheduleChoice` 和 Mac 共用，在 `Sources/BiandanMac/App/QuickReschedule.swift`；在今天 / 明天 / 下周一之间选，滑块写着几号，再点「改到 X」，下面「选日期…」「无日期」）；象限 `IOSQuadrantChooser`（2×2 粒子面板 `QuadrantParticlePad`，和 Mac 卡片快捷操作共用，在 `Sources/BiandanMac/Views/QuadrantParticlePad.swift`；拖动或点选，再点「移到「X」」）；原来的 `IOSRescheduleBlocks` / `IOSQuadrantBlocks` 已删除。分类 `IOSListChooser`（色点星云胶囊 `ListParticleCloud`，和 Mac 卡片快捷操作共用，在 `Sources/BiandanMac/Views/ListParticleCloud.swift`；横向排、自动换行，超过 11 个先收起，最后「＋ 新建」，再点「移到「X」」）。选到当前日期 / 当前象限 / 当前分类时按钮变灰。「更多」面板（`IOSQuickActionPanel`）中间改为顶部分段「改期 | 象限 | 分类 | 番茄钟」（`IOSQuickPanelTab`，不能开番茄钟时没有这一段），一次只显示一个区，记住上次的区（`biandan.ios.quickPanelTab`）；高度 540，内容放得下时不滚动。番茄钟区和待办行的番茄钟弹层共用 `IOSPomodoroSliderStart`（暖色粒子时长滑杆 +「开始 N 分钟专注」，原来的 `IOSDurationBlocks` 四个时长块已删除）；
- 番茄钟（标题「开始专注」）：一行 4 个时长块 15 / 25 / 45 / 60（大数字 + 「分钟」），上次用的时长（默认 25）高亮，点即开始并给轻触感。本项正在进行：显示「本项正在专注，剩余 mm:ss」和「打开控制面板」。被其他事项占用：在选择块里直接显示「已有番茄钟进行中…」和「查看当前番茄钟」，不再弹 alert（比先收起再弹 alert 连贯，守卫规则不变，所有启动入口仍经过 `IOSPomodoroStartGuard`）。状态映射是纯函数 `IOSQuickActionRules.pomodoroPickerState`。
- 改期：今天 / 明天 / 下周一 / 无日期，每块带日期小字（如「11/30 周一」）；当前日期高亮，选当前日期只关闭；日期相同的选项只留一个（周日时明天就是下周一）；重复任务标题旁标「只改这一次」；不可清除日期时不显示「无日期」。快捷操作现有没有「选择日期…」入口，所以没有加。
- 移到分类：色点 + 名称，当前项勾选，最多约 190pt 高后滚动，末尾「新建分类…」先收起选择块，再弹现有 `IOSAddListSheet`。
- 移到象限：2×2 象限色块，当前象限勾选。
- 选择后：动作经 `iosQuickActionRunner`（撤销、演示模式只改本地快照、失败提示不变），成功才收起并给 light 触感；番茄钟开始、打开控制面板、新建分类要等 popover 收起 450ms 再触发（提示与 sheet 不能叠在 popover 上），开始后的提示仍锚定到该卡片。
- 每个 `IOSRowActionBar` 自己持有 `picker` 状态，popover 附在被点图标上，List 行复用时不会弹错行；卡片点击、左右滑不受影响（弹出只由图标按钮触发）。iPad 单列与日历页当天列表同样使用；窄屏被收进「…」的项仍走快捷操作面板。
- 演示模式预置（仅 Debug）：`BIANDAN_IOS_SHEET=row-pomodoro|row-date|row-list|row-quadrant`，目标行由 `BIANDAN_IOS_ROW`（如 `od1`）指定，不指定则取第一个出现的行；番茄钟三态配合 `BIANDAN_IOS_POMODORO=running`：`od1` 为本项进行中，`od3` 为被占用，不设为可开始。
- 截图：`screenshots/ios-row-popovers/`（`iphone-*`、`ipad-*`：`pomodoro-ready`、`pomodoro-running-here`、`pomodoro-blocked`、`date`、`list`、`quadrant`），已复制到 `docs/android/ui-reference/09-quick-actions/rowpop-*.png`。人工查看：选择块贴着被点图标，箭头指向它，宽度约 210–280pt，没有被屏幕边缘裁切，iPhone 上不是 sheet。
- 未验证：触感、真机点击、VoiceOver 实读、选择后真实账号写入、iPhone SE 等窄机型的位置。
- 添加待办（`IOSComposeView`）、任务详情（`IOSTaskDetailView`）、智能添加候选卡片（`IOSCandidateCard`）也用同一套：`IOSListPopover` / `IOSQuadrantPopover` 改成 `IOSPickerPopover` 包 `IOSListChooser` / `IOSQuadrantChooser`，`IOSDateMenu` 改成胶囊 + popover 里的 `IOSRescheduleSlider`（选项来自 `IOSQuickActionRules.dateOptions(current:today:)`）。这些地方改的是还没保存的草稿，确认按钮用「设为」（`verb: "设为"`），待办行、「更多」面板仍是「改到」「移到」。智能添加建议新建的分类做成临时 `TodoList`（id3 为「n:名称」）放进胶囊。原来的系统 `Menu` / `Picker`、四象限小圆点（和「点圆点切换」提示）已去掉。

