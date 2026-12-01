# 便单 for macOS：动效与动画开关规划 v0.1

> 状态：**P0–P4 全部写完，待编译验证**（2026-11-30）。
> 依据：[DESIGN.md](../../BiandanMac/DESIGN.md) 界面规范、`SettingsView.swift`、`GlassSurface.swift`、`OccurrenceCard.swift`、`SummaryProgressRing.swift`，以及工程里现有动画的统计（2026-11-30）。
> 效果原型：`~/Downloads/myquickwork/GlassSpringDemo`（毛玻璃 + 弹簧卡片、液体小瓶、星空档位滑杆、像素小猫）。原型代码和像素素材都是原创，可以直接搬进来，没有许可证问题。

---

## 0. 目标

1. 把原型里适合便单的动效用进来，提升日常操作的手感。
2. 新增一个**全局**动画开关：选「关闭」后整个应用真的没有动画，包括现有的动画。
3. 不破坏 DESIGN.md 的米色主题和组件规范，不影响性能。

---

## 1. 原型效果的取舍

| 原型效果 | 在便单里的用法 | 原因 |
| --- | --- | --- |
| 毛玻璃 + 弹簧卡片 | **只用弹簧手感，不用毛玻璃**：任务卡片悬停时轻轻抬起，完成圆圈按下时弹一下 | 规范要求任务卡片保持米色，玻璃只用在浮层（见 `GlassSurface.swift`）。卡片已经能拖到侧栏、象限、日历，**不加拖动回弹**，否则两个手势冲突。3D 倾斜在密集列表里太晃，不用 |
| 液体小瓶 | **放进「今日完成率」圆环里**：外圈不变，圈内加一层液面，完成一项液面上涨并晃一下 | 液面颜色直接用 `ProgressPalette` 现有的红到绿渐变，不另起配色 |
| 像素小猫 | **番茄钟伙伴**：没在计时时睡觉，专注时醒着，休息时伸懒腰，今天全部完成时开心跳一下 | 有明确用途，不只是装饰。**默认关闭** |
| 星空档位滑杆 | **先不做** | 深空背景和米色主题冲突，便单里也没有适合「档位」的地方。以后要做的话改成暖色光点版本 |
| 极光背景 | **不做** | 和米色页面背景冲突 |

---

## 2. 动画开关

### 2.1 位置

**设置 → 高级**，在现有「显示」分区下面新增「动画」分区。不新开设置页：现有五个分区各有固定颜色（四象限色 + 紫色），再加一个会打乱配色。

```
动画
  界面动画          [ 完整 | 精简 | 关闭 ]        ← ThemedSegmented
                    系统开了「减弱动态效果」时，最多按「精简」
  卡片弹簧手感       ●   默认开
  完成时的庆祝效果    ●   默认开
  完成率液面         ●   默认开
  番茄钟像素小猫      ○   默认关
```

选「关闭」时，下面四行变灰（`.disabled`）。

> P0 实际只放了「界面动画」一行和脚注（`Views/MotionSettingsSection.swift`）。四个功能开关已经在 `MotionSettings` 里保存，等对应效果上线（P1–P3）时再逐行加到设置页，避免先出现一排还没有效果的开关。控件全部用 `ThemedRow` + `ThemedSwitch` / `ThemedSegmented`，不用系统 `Toggle` / `Picker`。

### 2.2 三个档位

| 档位 | 效果 |
| --- | --- |
| **完整** | 全部效果：弹簧回弹、粒子、液面波浪、小猫待机动作 |
| **精简** | 只保留 0.2 秒以内的淡入淡出（转场一律换成淡入淡出，不做位移）；没有回弹、没有循环动画、没有粒子、不做滚动动画；液面静止，小猫显示静态图。进度条、倒计时圆环这类跟着数据走的平滑过渡保持原样 |
| **关闭** | 所有变化立即生效，不播放任何动画。**倒计时、时钟这类每秒更新的数据照常刷新**（那是数据，不是动画） |

### 2.3 最终档位的计算

取下面几项里**最低**的那个：

- 设置里选的档位
- 系统开了「减弱动态效果」（`accessibilityReduceMotion`）时，最高「精简」
- 窗口在后台 / 被遮住（`controlActiveState`、`NSWindow.occlusionState`）或 Mac 开了低电量模式（`ProcessInfo.isLowPowerModeEnabled`）时，**循环动画**暂停（一次性动画不受影响）

### 2.4 保存

~~在 `AppModel` 的 `DefaultsKey` 里新增键~~ → 实际做法：放在单独的 `@Observable` 单例 `MotionSettings.shared`（`App/Motion.swift`），键名写在 `MotionDefaultsKey`，属性同样用 `didSet` 写进 UserDefaults。
原因：浮窗球、快速添加面板、新手引导等单独创建的 `NSPanel` 不一定带着 `AppModel` 的 Environment；读同一个全局单例，设置改了所有窗口都会实时刷新，不需要逐个注入。

| 键 | 类型 | 默认值 |
| --- | --- | --- |
| `biandan.motionLevel` | String（`full` / `reduced` / `off`） | `full` |
| `biandan.motionCardSpring` | Bool | `true` |
| `biandan.motionCelebrate` | Bool | `true` |
| `biandan.motionLiquidRing` | Bool | `true` |
| `biandan.motionPixelCat` | Bool | `false` |

---

## 3. 技术架构

### 3.1 统一的动画开关：`App/Motion.swift`

负责三件事：

1. **档位和开关**：`MotionLevel` 枚举 + 2.3 的计算规则，结果通过 `Environment` 往下传（例如 `\.motion`）。
2. **统一的弹簧参数**：全项目只用三档，不再到处写数字。

   | 名称 | response | dampingFraction | 用途 |
   | --- | --- | --- | --- |
   | 灵动 `snappy` | 0.35 | 0.60 | 悬停、按压、小元素 |
   | 柔和 `gentle` | 0.60 | 0.88 | 面板展开、卡片移位 |
   | Q弹 `bouncy` | 0.50 | 0.42 | 庆祝、小猫 |

3. **替换现有写法**：提供包装函数代替 `withAnimation` 和 `.animation(...)`，档位不够时自动降级为无动画或短淡入淡出。P0 实际提供：
   - `withMotion(.gentle) { … }` 代替 `withAnimation(...)`
   - `.motionAnimation(.snappy, value: x)` 代替 `.animation(..., value:)`
   - `.motionTransition(...)` 代替 `.transition(...)`
   - `.motionLoop($phase, animation:, autoreverses:)` 代替 `onAppear { withAnimation(….repeatForever) }`
   - `MotionTimeline { date, running in … }` 代替 `TimelineView(.animation)`，自动处理暂停
   - 曲线修饰：`.scroll(d)`（只在完整档）、`.steady(…)`（精简档保持原样）、`.fullOnly(…)`（只在完整档）
   - 窗口是否可见用遮挡状态（`NSWindow.occlusionState`）判断，不用「是否为前台窗口」：浮窗球、引导浮层平时就不是 key window

### 3.2 现有动画必须全部接入

不接入的话，开关关了也没用。现有约 55 处，分布在约 25 个文件：

| 类型 | 数量 | 主要位置 |
| --- | --- | --- |
| `withAnimation` | 14 | `SettingsView`、`OccurrenceListView`、`UpdatePanel`、`TourOverlay` |
| `.animation(...)` | 23 | `FloatingBall`、`TourOverlay`、`QuadrantView`、`UpdatePanel`、`MainView`、`OperationBanner` |
| `.transition` | 12 | `UpdatePanel`、`MainView`、`BatchActionBar`、`OperationBanner` |
| `repeatForever` | 4 | `UpdatePanel`（转圈、波纹）、`TourOverlay`（脉冲） |
| `symbolEffect` | 3 | `UpdatePanel` |

`TimelineView(.periodic(...))` 用于倒计时和时钟（`PomodoroPanel`、`PomodoroDial`、`CardQuickActions`、`CalendarDayTimeline` 等），属于数据刷新，**保持不变**。

**P0 接入结果**：20 个文件全部替换完，`Sources/BiandanMac` 里除 `Motion.swift` 外不再直接写 `withAnimation` / `.animation` / `.transition` / `repeatForever`。浮窗球的 `TimelineView` 改为读 `MotionSettings.shared.allowsLoops`；更新面板的 SF Symbols 循环效果加了 `isActive`，一次性弹跳加了 `symbolEffectsRemoved`。iOS 自己的 `iOS/Sources` 留到 P4。

**容易漏的地方**（单例方案下已不需要逐个注入）：

- 快速添加面板（`GlobalQuickAddPanel`）、浮窗球（`FloatingBall`）、截图识别预览（`SchedulePreviewView`）是单独创建的 `NSPanel` / `NSHostingView`，**不会继承主窗口的 Environment**，要分别把动画开关注入进去。
- `FloatingBall` 现在直接读系统的 `accessibilityReduceMotion`，改成读统一的开关。
- 菜单栏面板（`MenuBarView`）同样要注入。

### 3.3 性能与交互的约束（来自原型卡顿的排查）

- 点击和悬停区域不跟着缩放、倾斜变化，只改画面（变换加在内层视图上）。
- 按下状态用 `@GestureState` 保存，手势被打断时自动复位。
- 循环动画最高 30fps；滚出屏幕、窗口不在前面时暂停。
- 不每帧重画大面积模糊；阴影用固定模糊半径的形状，只变透明度和位移。
- 列表很长时（例如超过 200 条）跳过插入和移除动画。本地可能有几千条任务。

### 3.4 和现有功能的交互

| 场景 | 处理方式 |
| --- | --- |
| 完成任务后写云端失败，状态退回 | 液面平滑退回。庆祝效果在点击时就播放了（它是点击的反馈，不等云端结果）；退回时对勾直接消失，**不再播放第二次** |
| 批量完成 50 条 | P1 不播放（庆祝只在点完成圆圈时触发）；以后要加的话，只在批量操作栏播放一次 |
| ⌘ 点击多选、右键菜单、拖放 | 悬停抬起只改画面，不加任何新手势 |
| 撤销（⌘Z） | 状态直接切换，不播放庆祝效果 |
| outbox 离线重放 | 不触发任何动画 |

---

## 4. iOS 与小组件

- iOS 工程（`iOS/project.yml`）直接编译 `Sources/BiandanMac` 的共享代码，新代码**必须两个平台都能编译**。
- 触控板震动（`NSHapticFeedbackManager`）放进 `PlatformShims.swift`，iOS 上换成 `UIImpactFeedbackGenerator`。
- iOS 设置页（`IOSSettingsView`）加同样的开关，放在最后一个阶段；在那之前 iOS 用默认值。
- 小组件不受影响（系统不允许小组件播放这类动画）。

---

## 5. 规范与测试

### 5.1 DESIGN.md 新增「动效」一节

- 三档弹簧参数（见 3.1）。
- 动画时长上限：一次性动画不超过 0.6 秒，「精简」档不超过 0.2 秒。
- 不能加动画的地方：表单输入时、检查器编辑字段时、拖放进行中。
- 规则：**新加的动画必须通过 `Motion.swift` 的包装函数**，禁止直接写 `withAnimation` / `.animation`。
- 新颜色（液面高光、小猫配色等）先加到 `Theme`，再写进规范。

### 5.2 单元测试：`Tests/BiandanMacTests/MotionTests.swift`

- 档位组合：设置档位 × 系统「减弱动态效果」× 后台 / 低电量 → 最终档位是否正确。
- 设置能否正确保存和读取（含默认值）。
- 批量完成只触发一次庆祝效果；云端失败退回、撤销不触发庆祝。

### 5.3 人工检查

- 三个档位各过一遍主要页面（列表、四象限、日历、设置、番茄钟、快速添加面板、浮窗球）。
- 用 Instruments 确认主窗口空闲时 CPU 接近 0。
- 浅色模式下查看效果（DESIGN.md 自查第 4 条）。

---

## 6. 分阶段计划

| 阶段 | 内容 | 涉及文件 | 完成后的效果 |
| --- | --- | --- | --- |
| **P0 基础** | `Motion.swift` + 设置页「动画」分区 + 现有约 55 处动画全部接入 + 单独窗口注入 + DESIGN.md + `MotionTests` | 新增 `App/Motion.swift`、`MotionTests.swift`；修改 `AppModel`、`SettingsView`、`BiandanApp`、各 `NSPanel`，以及约 25 个有动画的文件 | 还没有新效果，但选「关闭」后整个应用真的没有动画 |
| **P1 卡片手感** | 卡片悬停抬起；完成圆圈按下弹一下、打勾画出勾；完成后卡片弹簧滑走；拖到象限时目标区域高亮回弹 | `OccurrenceCard`、`StatusCircle`、`QuadrantView`、`OccurrenceListView` | 日常操作手感明显提升 |
| **P2 完成率液面** | 圆环内加液面，完成一项上涨并晃一下，满 100% 时轻轻冒一圈 | 新增 `Views/LiquidFill.swift`；修改 `SummaryProgressRing`、`TodaySummaryCard` | 一眼看出今天的进度 |
| **P3 像素小猫** | 番茄钟伙伴：睡觉、专注、伸懒腰、开心几种状态，可拖动 | 新增 `Views/PixelArt.swift`、`Views/PixelCat.swift`；修改 `PomodoroPanel` | 趣味功能，默认关闭 |
| **P4 iOS** | iOS 设置页开关、手机震动反馈，P1 / P2 效果用到 iOS 卡片 | `IOSSettingsView`、`IOSTimelineCard` 等 | 两个平台一致 |

- 顺序：**P0 → P1 → P2 → P3 → P4**。P0 必须先做，否则后面每加一个效果都要单独处理开关。
- 每个阶段单独发一个版本，写进 `CHANGELOG.md`。

---

## 7. 待定问题

- 「精简」档是否保留卡片完成后的滑走动画（目前计划保留为 0.2 秒淡出）。
- 像素小猫是否也出现在菜单栏面板或浮窗球上（目前只在番茄钟面板）。
- 庆祝效果是否带声音（可复用 `ReminderSound`，目前计划不带）。

---

## 8. P1 实现记录（2026-11-30）

- 新增 `Views/CompletionEffects.swift`：`CompletionFeedback`（点圆圈时播放哪种反馈和停多久）、`CheckmarkShape`、`CompletionBurst`、`CirclePressStyle`、`CardPlate`。
- `OccurrenceCard`：悬停时只放大底板（1.02）并加深阴影，文字和点击区域不动；底板放大后悬停区域只会变大不会变小，不会出现进进出出的闪烁。原来加在整张卡片（含文字）上的阴影移到了底板上。
- `StatusCircle`：已完成的对勾从 SF Symbol 换成自己画的路径，这样「正在画的对勾」和「已完成的对勾」长得一样，完成后不会跳一下。
- 完成圆圈的按下回弹用 `ButtonStyle` 的 `isPressed`，手势被打断时自动复位；点击区域固定为原来大小。
- 庆祝效果只在点完成圆圈时触发。键盘、右键菜单、批量、⌘Z、同步、离线补发都不播放。
- `motionRows`（`Motion.swift`）：加在四象限格子和列表的容器上，行的增减用 `.gentle` 弹簧；变化前后任一边超过 200 行时不做动画。卡片用 `.cardRemoval` 转场：往右滑出 + 淡出，新卡片淡入。
- 四象限拖放：停在象限上时底板和描边放大 1.015、发光加强，松手后用 `.snappy` 弹回。
- 设置页新增「卡片弹簧手感」「完成时的庆祝效果」两行；非「完整」档时前者变灰，「关闭」档时后者变灰。
- `PlatformShims.swift` 新增 `PlatformActions.hapticTap()`（Mac 触控板 / iOS 轻震动）。
- 日历视图的卡片（compact）不抬起；日历格子的拖放高亮本阶段没改。

---

## 9. P2 实现记录（2026-11-30）

- 新增 `Views/LiquidFill.swift`：`RingSample`、`LiquidRingReaction`（什么时候晃、什么时候冒圈）、`LiquidWave`（正弦波液面形状）、`LiquidFill`（两层波浪，圆形裁切）、`RingRipple`（全部完成时的光环）。
- `SummaryProgressRing`：圈内原来的浅色底换成液面；液面关闭、档位为「关闭」或没有任务时保持原样。外圈渐变圆弧和百分比文字不变。液位跟着原有的 0.35 秒过渡一起升降。
- **省电**：波浪平时静止，只在完成率刚变化后的 2.5 秒内、或者鼠标停在圆环上时才动（`MotionTimeline` 新增 `active` 参数）。这样主窗口空闲时 CPU 仍接近 0（见 5.3）。
- **什么时候晃**：同一统计维度下完成率变化，并且是「完整」档、液面开关打开。切换「今天 / 近 7 天 / 本月」或切换左侧视图时（`label` 变了）不晃，液面直接升降。晃动用 `.bouncy` 弹簧衰减。
- **什么时候冒圈**：总数不变、完成数增加、正好全部完成。删掉未完成任务导致变成 100% 不算。
- 设置页新增「完成率液面」一行，「关闭」档时变灰；脚注说明液面平时静止。
- iOS 的 `IOSTimelineCard` 也用这个圆环，所以液面在 iOS 上同样生效（使用默认设置，开关留到 P4）。
- 新增 6 个测试（`MotionTests`）。

---

## 10. P3 实现记录（2026-11-30）

- 新增 `Views/PixelArt.swift`：像素图（`PixelSprite`、`PixelArtView`）、小猫的 12 种画面（`CatSprites`，第一次用到时一次性生成）、爱心。像素图从 GlassSpringDemo 原型精简而来，原创素材。
- 新增 `Views/PixelCat.swift`：`PixelCatMood`（四种状态）、`PixelCatPose`（某一时刻的样子，纯函数便于测试）、`PomodoroCatStrip`（面板里的小窝）。
- **和规划的差别**：便单的番茄钟没有「休息」阶段，所以「伸懒腰」改为**暂停时**出现。「今天全部完成时开心跳一下」这次没做，改成**计满一个番茄**时开心（`AppModel.lastPomodoroCompletedAt`，结束后 1 分钟内打开面板也会开心）。以后要加，可以读 `progressSummary(for: .today)`。
- 位置：番茄钟面板标题下面，计时前后都显示。60pt 高的白卡片小窝，地面一条细线加几簇小草。
- 动画时钟 12fps（像素画足够），只在面板打开、「完整」档、不是低电量、窗口没被遮住时运行；其余情况是每种状态的静态图。
- 拖动只在「完整」档开启：按下状态用 `@GestureState`，手势被打断时自动复位；缩放和倾斜只加在内层画面上，拖动区域不变；用全局坐标避免抖动。松手后 0.18 秒落地，再用 `.bouncy` 压扁回弹。
- 颜色加进 `Theme.Pixel`，并写进 DESIGN.md「颜色」一节。
- 设置页新增「番茄钟像素小猫」一行（默认关），「关闭」档时变灰。
- iOS：`PomodoroPanel` 是共享代码，但 iOS 用自己的番茄钟界面（`IOSPomodoroViews`），所以 iOS 上暂时看不到小猫，留到 P4。
- 新增 4 个测试（`MotionTests`）。

---

## 11. P4 实现记录（2026-11-30）

- **设置**：`IOSSettingsCatalog` 新增「动画」分组（5 行，新增 5 个 `IOSSettingsCapability`）。新增 `iOS/Sources/IOSMotionSettings.swift`（`IOSMotionSettingsCard`），iPhone 设置页放在「外观与显示」和「关于」之间，iPad 全屏设置放在「外观与显示」页最下面（没有新开左栏分区，`IOSSettingsSection` 不变）。iOS 沿用自己的系统 `Toggle` / 分段 `Picker` 写法。和 Mac 读写同一个 `MotionSettings.shared`。
- **现有动画接入**：`iOS/Sources` 里 26 处动画全部改为 `withMotion` / `.motionAnimation` / `.motionTransition`，涉及 13 个文件。原来直接读 `accessibilityReduceMotion` 的 4 处（卡片提示条、全局提示条、悬浮「+」、番茄钟行标记）改为按档位处理（统一开关已经包含系统「减弱动态效果」）。SwiftUI 自带的 `.snappy` 换成 `.gentle` 或 `.easeOut`，时长接近。`.sensoryFeedback`（触感）不是动画，保持不变。
- **卡片（`IOSTodoCard`）**：完成圆圈用 `CirclePressStyle`（按下缩小、松开回弹）；点完成时内圈圆点从小弹到正常大小、冒一圈小光点、`IOSHaptics.success()`，停 0.38 秒再完成。iOS 的已完成样式是实心圆点、没有对勾，所以这里只弹圆点、不画对勾，完成后不会跳一下。iOS 的 `onToggle` 是同步闭包，圆点在 `item.status` 变化后才收起；1.5 秒内状态没变（例如写入失败）也会收起，不再播放第二次。iPhone 没有悬停，卡片不做「抬起」。
- **清单页**：`List` 加 `.motionRows`，完成、新建、改期时其余卡片用弹簧补位。
- **完成率液面**：时光轴卡片（`IOSTimelineCard`）用的就是共享的 `SummaryProgressRing`，P2 已生效。
- **像素小猫**：放在「番茄钟」页（`IOSFocusPage`）的大圆环下面，以及点顶栏倒计时弹出的控制面板（`IOSPomodoroControlPanel`，关联事项下面、大圆环上面），和 Mac 共用 `PomodoroCatStrip`。显示小猫时控制面板的初始高度从 440 改为 520。小猫放在滚动视图和可下拉关闭的面板里，拖动时会不会和页面滚动、面板下拉冲突，需要真机确认。
- **其余完成按钮（补充）**：新增 `iOS/Sources/IOSCompletionCircle.swift`，把完成圆圈的按下回弹和庆祝效果抽成公用组件，待办卡片（`IOSTodoCard`）、四象限（`IOSQuadrantPage`）、打卡页（`IOSHabitPage`，SF Symbol 样式，已打卡时视为撤销、不播放）都改用它。任务详情的「标记完成」在「…」菜单里，没有圆圈可弹：完成成功后轻震一下，标题上方的「已完成」标签用 `.bouncy` 弹出。
- 仍然直接完成、不播放的：长按快捷菜单（`IOSQuickActions`）、批量操作，和 Mac 的规则一致。
- 测试：`IOSSettingsTests` 更新分组标题，新增「动画」分组的测试。

---

## 12. 番茄钟倒计时样式（2026-11-30）

- 新增 `Views/PomodoroDialStyles.swift`：`PomodoroDialStyle`（经典 / 液体 / 星点）、`PomodoroLiquidDial`、`PomodoroStarDial`、`PomodoroStars`（纯函数）。设置保存在 `MotionSettings.pomodoroDialStyle`（键 `biandan.pomodoroDialStyle`，默认液体），Mac「设置 → 高级 → 动画」和 iOS「动画」分组各加一行（iOS 新增 `IOSSettingsCapability.pomodoroStyle`）。
- 所有倒计时圆环都走 `PomodoroDial`，所以样式在这些地方同时生效：Mac 工具栏、卡片上的番茄钟标记、卡片快捷操作；iOS 顶栏、待办行标记、控制面板、番茄钟页。Mac 番茄钟面板的大圆环原来是自己画的，经典样式保持原样，其余样式改用 `PomodoroDial`。
- **液体**：水位 = 剩余比例，复用完成率液面的 `LiquidWave`；颜色沿用 `PomodoroPalette`（绿 → 蓝 → 黄 → 红，暂停灰色）。大圆环两层波浪（前层波高约为直径的 4.5%，后层 4%，波长不同、反向摇）、水面一条高光线、平时左右轻轻摇（约 7 秒一个来回），颜色换段时用 `.bouncy` 再晃一下；小圆环一层静止的波浪。画出来的水位 = 0.06 + 0.82 × 剩余比例（`visualLevel`），刚开始时水面在 88% 高处，水面够宽，波浪看得清。
- **星点**：大圆环 48 颗、小圆环 12 颗，从 12 点钟顺时针排；剩余比例覆盖到的全亮，边界那颗按比例半亮，配合 `PomodoroDial` 原有的 0.9 秒线性过渡，熄灭是渐变的。最前面那颗更大，大圆环里还有光晕和十字星芒；亮着的星轻轻闪。没有用深色星空背景，不和米色主题冲突。
- **性能**：水位、星点数是数据，任何档位都显示；波浪、闪烁、晃动只在大圆环（≥ 60pt）、「完整」档、页面正在显示（`pageVisible`）、没有暂停时运行。小标记只跟着原来的每秒刷新变化，不额外加动画时钟。
- 新样式的大圆环中间不再叠暂停符号（中间已有倒计时和「已暂停」文字）；经典样式保持原样。
- 测试：`MotionTests` 新增 4 个，`IOSSettingsTests` 更新「动画」分组。

---

## 13. 番茄钟时长滑杆（2026-11-30）

- 新增 `Views/PomodoroDurationSlider.swift`（Mac 和 iOS 共用）：`PomodoroDurationScale`（分钟 ↔ 位置换算、吸附，纯函数）、`PomodoroWarmth`（黄 #F5B800 → 橙 #F08A24 → 番茄红 #E5483A，都是已有颜色）、`PomodoroDurationSlider`、`PomodoroDurationPicker`；轨道后来抽成通用的 `ParticleStopTrack`（见第 14 节）。
- 第 1 节说星空滑杆「深空背景和米色主题冲突，先不做」，这里按当时说的改成暖色版：米色轨道（`Theme.panel`），已选部分是暖色渐变，42 个往上飘的光点，时长越长亮着的越多、越亮，靠近滑块的偏白像火星；滑块是白色圆形，写着分钟数。
- 四档 15 / 25 / 45 / 60（`PomodoroSession.presets`），档位等距；「其他时长」里调出来的非档位值按相邻两档线性插值显示。拖动用 `@GestureState`，手势被打断自动复位；松手 `.snappy` 吸附；跨档 `PlatformActions.hapticTap()`；Mac 可以 ← → 换档；VoiceOver 可调节。
- 光点飘动、闪烁、滑块光晕呼吸走 `MotionTimeline`：只在「完整」档、页面正在显示时动；其余档位静止显示。滑块按下放大跟「卡片弹簧手感」。
- 入口：Mac `PomodoroPanel` 原来的 4 个时长按钮 + Stepper 换成一行「时长 N 分钟」，点开 popover；iPhone `IOSFocusPage` 原来的 4 个按钮 + Stepper 换成一行「专注时长 N 分钟」，点它或空闲时的大圆环弹出 sheet（高 340），sheet 里可以直接「开始 N 分钟专注」。
- 默认时长 25 → 15 分钟（`AppModel.pomodoroMinutes`、`IOSQuickActionRules.defaultPomodoroMinutes` 的兜底值）。
- iPhone 待办行的番茄钟图标（`IOSPomodoroPicker`，清单、日历、冲突列表、iPad 列表共用）和「更多」面板（`IOSQuickActionPanel.pomodoroSection`）改用 `IOSPomodoroSliderStart`（`IOSRowPickers.swift`）：滑杆 +「开始 N 分钟专注」，弹层宽 320。只有「可以开始」时显示滑杆；本项进行中 / 被其他事项占用仍是原来的状态说明，按秒刷新；滑杆不放进每秒刷新的 TimelineView，拖动不会被打断。原来的 `IOSDurationBlocks`（四个时长块）已删除。
- Mac 卡片快捷操作（`CardQuickActions.pomodoroPresets`）也改成 `PomodoroDurationPicker` +「开始 N 分钟」（`.themedPrimary`），没在计时时弹层宽 330，计时中仍是原来的 290 和暂停 / 提前结束 / 放弃。滑杆不在每秒刷新的 TimelineView 里。至此所有开番茄钟的入口都用同一个滑杆。
- 测试：`MotionTests` 新增 4 个；`IOSRowPickerTests` 兜底值改为 15。

---

## 14. iPhone 改期、象限弹层改成粒子特效（2026-11-30）

- `PomodoroDurationSlider.swift` 里的轨道抽成通用组件：`ParticlePalette`（`.warm` 黄 → 橙 → 番茄红；`.days` 黄 → 绿 → 蓝，都是已有颜色）、`ParticleStopTrack`（原 `PomodoroDurationTrack`，参数化配色、档位数、滑块文字）、`ParticleStopSlider`（任意几档的粒子滑杆）。番茄钟时长滑杆改用 `ParticleStopTrack`，外观不变。
- **改期**（`IOSRescheduleSlider`，`IOSRowPickers.swift`）：`ParticleStopSlider` 在 `rescheduleOptions` 的几档之间选（今天 / 明天 / 下周一，日期相同只留一个），滑块写着几号，档位下小点标出任务当前日期；默认停在第一个不是当前日期的档（`defaultRescheduleIndex`）；上面大字「明天 12月1日 周二」，下面「选日期…」「无日期」，最下面「改到明天（12月1日）」，选到当前日期时变灰「已在这天」。弹层宽 320。
- **象限**（`IOSQuadrantChooser` + `IOSQuadrantParticlePad`）：2×2 色块，排列同四象限页（`IOSQuadrantPad`）；每块飘着自己颜色的光点，选中的 16 颗、亮、放大 1.03，其余 6 颗、淡；发光滑块停在选中块中间，拖到别的块（跨中线轻震），松手 `.snappy` 吸到中间；点一下也能选。下面「移到「X」」，按钮用象限的标题色，选到当前象限时变灰。弹层宽 300，面板高 170（「更多」面板里 160）。
- 都改成「先选，再点确认」，和番茄钟一致；原来点一下就生效。
- 原来的 `IOSRescheduleBlocks` / `IOSQuadrantBlocks` 已删除。
- 动画：光点、光晕只在「完整」档、页面正在显示时动；按下放大、色块放大跟「卡片弹簧手感」。
- 已知：「更多」面板是 ScrollView，在滑杆或象限面板上开始的拖动会被它们接住，不会滚动面板（番茄钟滑杆同样）。
- 测试：`IOSRowPickerTests` 新增 2 个，`MotionTests` 新增 1 个。

---

## 15. Mac 卡片改期、象限换成粒子特效（2026-11-30）

- `IOSQuadrantPad` / `IOSQuadrantParticlePad` 从 `iOS/Sources/IOSRowPickers.swift` 移到共用的 `Sources/BiandanMac/Views/PomodoroDurationSlider.swift`，改名 `QuadrantPadLayout` / `QuadrantParticlePad`；iPhone 的 `IOSQuadrantChooser` 改用它，外观不变。放进已有文件而不是新建，是为了 iOS 不用重新 `xcodegen generate`；以后要整理可以拆成单独的 `ParticlePickers.swift`。
- 新增共用的 `QuickRescheduleChoice`（今天 / 明天 / 下周一，去重，当前日期标出来；`defaultIndex` 跳过当前日期），规则和 iPhone 的 `IOSQuickActionRules.rescheduleOptions` 一致。
- `CardQuickActions`：`reschedulePanel` 改用 `CardReschedulePanel`（大字日期 + `ParticleStopSlider`（`.days` 配色，滑块写几号）+「无日期」chip +「改到 X」`.themedPrimary`，宽 330）；`quadrantPanel` 改用 `CardQuadrantPanel`（`QuadrantParticlePad` 高 150 +「移到「X」」`.themedPrimary`，宽 320）。都改成先选再确认，选到当前日期 / 当前象限时按钮禁用。原来改期会把当前日期从选项里去掉，现在保留并标小点。没用的 `QuickDate` 已删除。
- 键盘：`ParticleStopSlider` 加了和番茄钟时长滑杆一样的 ← →；`QuadrantParticlePad` 在 Mac 上可以用方向键（↑↓ 重要 / 不重要，←→ 紧急 / 不紧急）。iOS 不受影响。
- Mac 确认按钮按 DESIGN.md 用黄色 `.themedPrimary`（iPhone 用象限标题色）。
- 右键菜单（`OccurrenceContextMenu`）里的改期、`QuadrantMiniGrid` 没改。
- 测试：象限面板布局测试从 `IOSRowPickerTests` 移到 `MotionTests`（Mac 和 iOS 都会跑），新增 `testQuickRescheduleChoices`。

---

## 16. 粒子组件拆文件（2026-11-30）

只是整理代码，界面和行为不变。原来都挤在 `PomodoroDurationSlider.swift`（778 行）里，现在拆成：

| 文件 | 内容 |
| --- | --- |
| `Views/ParticleSlider.swift`（新） | `ParticlePalette`（`.warm` / `.days`）、`ParticleStopTrack`、`ParticleStop`、`ParticleStopSlider`、`ParticleSliderKeyboard`（原 `PomodoroSliderKeyboard`，改为模块内可见） |
| `Views/QuadrantParticlePad.swift`（新） | `QuadrantPadLayout`、`QuadrantParticlePad`、`QuadrantPadKeyboard` |
| `App/QuickReschedule.swift`（新） | `QuickRescheduleChoice` |
| `Views/PomodoroDurationSlider.swift`（剩约 200 行） | `PomodoroDurationScale`、`PomodoroWarmth`、`PomodoroDurationSlider`、`PomodoroDurationPicker` |

顺带去掉两处重复：
- `PomodoroWarmth` 原来自己存一份颜色和插值，和 `ParticlePalette.warm` 重复；现在颜色写在 `ParticlePalette.warm`，`PomodoroWarmth` 只是转发（番茄钟面板、番茄钟页、测试照常用这个名字）。
- iPhone 的 `IOSQuickActionRules.rescheduleOptions` 原来自己写了一遍今天 / 明天 / 下周一的去重规则，现在改为基于 `QuickRescheduleChoice.make` 加日期小字，和 Mac 卡片快捷操作是同一份规则。

DESIGN.md「动效」一节加了「粒子选择器」一条：新的档位选择 / 象限选择要复用这两个组件，配色只从 `ParticlePalette` 取。

新增了 3 个文件，iOS 需要重新 `xcodegen generate`；Mac 是 SwiftPM，自动收录。

---

## 17. 移到分类改成色点星云胶囊；iPhone「更多」面板分段（2026-11-30）

- 新增 `Views/ListParticleCloud.swift`（Mac 和 iOS 共用）：`ChipFlowLayout`（SwiftUI `Layout`，按内容宽度排、放不下换行，`rows` 是纯函数）、`ListCloudVisibility`（超过 11 个先收起，当前分类和正在选的一定显示）、`ListParticleCloud`、`ListChipBackground`。
- 胶囊：色点 + 分类名 + 待办数（`SidebarCounts.perList`）；选中的底色换成分类色（`list.swatch`），10 颗同色 / 偏白光点、光晕、放大 1.05（跟「卡片弹簧手感」）；当前分类打 ✓。只有选中的胶囊有 `MotionTimeline`，其余静止。最后是「全部 N 个」/「收起」和虚线「＋ 新建」。
- 为什么不用滑杆或色块：分类数量不定、名字长短不一，滑杆最多放 5 个左右、滑块也写不下名字；2～3 列色块风格最统一，但高度约是胶囊的两倍。胶囊一行 3～4 个，10 个分类约 3 行、110pt，原来竖排列表要 370pt 左右。
- Mac `CardQuickActions.listPanel` → `CardListPanel`（宽 330，和改期、象限一致；「＋ 新建」先收起弹窗再打开 `ListEditorSheet`；确认按钮 `.themedPrimary`）；原来的 `listRows` 删除。右键菜单的移到分类不变。
- iPhone `IOSListPicker`（弹层宽 210 → 320）和「更多」面板的分类区改用 `IOSListChooser`；原来的竖排列表和网格 chip 删除。
- iPhone「更多」面板（`IOSQuickActionPanel`）：中间四个区改成顶部分段（`IOSQuickPanelTab`，系统分段控件，iOS 上允许），一次只显示一个，`@AppStorage` 记住上次的区；象限、分类、番茄钟不再重复小标题，改期保留（重复任务提示「只改这一次」）；`presentationDetents` 从 `.medium` 改为 `.height(540)`，加 `.scrollBounceBehavior(.basedOnSize)`：放得下时不滚动，第 14 节说的「拖动和面板滚动抢手势」也就没有了。
- 测试：`MotionTests` 新增流式分行、收起规则 2 个；`IOSRowPickerTests` 新增分段 1 个。
- 新增 1 个文件，iOS 需要重新 `xcodegen generate`。

---

## 18. Mac 任务右键面板统一成粒子选择器 + 分段（2026-11-30）

- `OccurrenceContextMenu`（`App/ThemedContextMenu.swift`）：中间原来平铺的改期 chip、`QuadrantMiniGrid`、分类竖排列表（超过 5 个滚动），改成 `ThemedSegmented`「改期 | 象限 | 分类」（`ContextMenuTab`，已完成 / 已放弃的任务没有改期，`@AppStorage("biandan.contextMenuTab")` 记住上次的区），一次只显示一个区。面板宽 270 → 330（`ThemedMenuPanel` 新增 `width` 参数，其他右键面板仍是 270）。
- 三个区直接复用卡片快捷操作的 `CardReschedulePanel` / `CardQuadrantPanel` / `CardListPanel`：从 `private` 改为模块内可见，新增 `framed`（右键面板里不要自己的内边距 / 宽度 / 背景）和 `showsCaption`（分段上已经写了区名）参数；改期的小标题改为可选，重复任务显示「只改这一次」。
- 改期改用 `model.rescheduleKeepingSpan`（原来右键面板自己算持续天数的 `moveDate` 删除，行为相同）；原来的 `DateChoice`、`listRows` 删除。「＋ 新建」先收起面板再打开 `ListEditorSheet`。
- 状态区（完成 / 放弃 / 清零进度 / 撤销 / 恢复）和底部图标栏（收藏、重复规则、复制标题、删除）不变。
- `QuadrantMiniGrid`、`ThemedMenuListRow` 保留：批量操作栏（`BatchActionBar`）、截图识别预览（`SchedulePreviewView`）还在用。
- 测试：`MotionTests` 新增 `testContextMenuTabs`；`MenuRenderTests` 的渲染样例改成新布局（分段 + 改期区）。
- 没有新增文件，iOS 不用重新 `xcodegen generate`。

---

## 19. 批量操作栏统一成粒子选择器（2026-11-30）

- `BatchActionBar`：「改期」弹层改用 `CardReschedulePanel`（`framed: false`，不显示「无日期」）；「移动」弹层改成 `ThemedSegmented`「象限 | 分类」（复用 `ContextMenuTab`，`@AppStorage("biandan.batchMoveTab")` 记住上次的区），内容是 `CardQuadrantPanel` / `CardListPanel`。弹层宽 270 → 330。
- 多选时没有单一的「当前值」：`QuadrantParticlePad.current`、`ListParticleCloud.current`、`CardQuadrantPanel.current`、`CardListPanel.current` 改为可选。批量面板传选中任务共同的值（`BatchCount.shared`）：都相同时标出来、选到它时按钮禁用；各不相同时传 nil，滑块先停在第一项（象限「重要且紧急」、第一个分类），按钮不禁用。改期只看待完成的任务，都在同一天时标出那一天。
- 三个面板新增 `itemCount`：批量时确认按钮写成「3 项改到明天」「3 项移到「工作」」（`BatchCount.prefix`）。改期用待完成的件数，移动用全部选中的件数，和 `batchReschedule` / `batchMove` 实际处理的范围一致。
- 批量移动的分类里也能「＋ 新建」（原来没有）：先收起弹层再打开 `ListEditorSheet`。
- 删除：`BatchDateChoice`、`listRows`、已无调用的 `ThemedMenuListRow`。`QuadrantMiniGrid` 保留（截图识别预览 `SchedulePreviewView` 还在用）。
- 测试：`MotionTests` 新增 `testBatchShared`、`testBatchPrefix`、`testListVisibilityWithoutCurrent`。
- 没有新增文件，iOS 不用重新 `xcodegen generate`。

---

## 20. 截图识别预览选象限统一（2026-11-30）

- `SchedulePreviewView` 候选卡片的象限标签：弹层从 `QuadrantMiniGrid`（点一下就改）换成 `CardQuadrantPanel`（2×2 粒子面板，先选再点确认），宽 270 → 320。
- `CardQuadrantPanel` 新增 `verb` 参数（默认「移到」）：预览里改的是还没添加的候选、不写云端，按钮写「设为「X」」。手动改了象限后清空 `quadrantReason`，和原来一样。
- `QuadrantMiniGrid` 已无调用，从 `ThemedContextMenu.swift` 删除。至此 Mac 和 iPhone 上所有选改期、象限、分类、番茄钟时长的地方都是粒子选择器。
- 没有新增文件；截图识别是 macOS 专属功能，iOS 不受影响。

---

## 21. 规划：Mac 清单单选卡片、四象限的毛玻璃 + 弹簧效果（2026-11-30，G0–G2 已写完待编译）

> 参考：GlassSpringDemo 的「毛玻璃 + 弹簧卡片」。已定：选中卡片的玻璃垫底颜色**跟分类颜色走**。

### 21.1 前提：米色背景上的毛玻璃要先垫色

示例好看是因为玻璃后面有大片紫 / 蓝 / 粉的极光色块；便单背景是纯米色（`Theme.background`），直接加系统材质只会模糊一片米色，像一层发灰的薄膜，几乎看不出效果。

做法：**玻璃下面先垫一层柔光色块**（卡片用分类色，象限用象限色，都是已有颜色，不新增），再盖毛玻璃 + 上亮下暗的高光描边。

规范调整：DESIGN.md 现在写「任务卡片保持米色，玻璃只用在浮层」，改为「**选中 / 悬停状态可以用玻璃**，平时仍是米色」，并写明下面的用法。

### 21.2 清单列表：单选卡片

| 状态 | 效果 |
| --- | --- |
| 未选中 | 不变，米色卡片 |
| 鼠标悬停 | 保留现在的轻轻抬起（P1），另加一块跟着鼠标走的柔和高光 |
| **单选选中** | 底板换成毛玻璃：底下垫一层淡淡的**分类色**（`model.checkboxTint(for:)`，分类没设颜色时用 `Theme.accent` 黄），盖毛玻璃，边缘上亮下暗的高光描边，阴影加深。原来 2pt 的黄色选中描边保留，改成 1.5pt，不和玻璃边抢 |
| **选中的那一下** | 弹簧「弹一下」：1 → 1.03 → 停在 1.01（`.bouncy`），取消选中时 `.gentle` 落回 |
| ⌘ 多选 | **不用玻璃**，保持现在的浅黄底（`Theme.selectionFill`），单选和多选一眼分得清 |
| 方向键连续切换 | 0.15 秒内连续换选中不弹，只切换玻璃，按住方向键时整列不会一直抖 |

范围：`OccurrenceCard`（清单列表和四象限里的卡片是同一个组件，两处都生效）。日历小卡片（`compact`）、日程冲突列表不加。

### 21.3 四象限：悬停、选中、单击

| 状态 | 效果 |
| --- | --- |
| 默认 | 不变 |
| **鼠标移进象限** | 淡入一层毛玻璃（0.2 秒）；玻璃下面 2～3 团这个象限颜色（`quadrant.tint`）的柔光慢慢漂动，像示例的极光缩在一个象限里；描边加粗一点 |
| **选中这个象限**（点空白处，或选中的任务在里面，即现在的 `highlighted`） | 毛玻璃常驻、更亮一些；「当前象限」标签不变 |
| 悬停 + 选中 | 再加一块跟着鼠标走的高光 |
| **空白处按下** | 画面层缩到 0.985、稍微压暗，有按下去的感觉 |
| **松开（单击）** | 从点击位置扩散一圈象限色涟漪，象限 `.snappy` 弹回，同时选中这个象限（现在的 `onFocus()`） |
| 拖着卡片进来 | 保留现在的放大和发光（P1），再加玻璃 |

实现约束（吸取 GlassSpringDemo 卡顿排查的经验）：
- 按下 / 涟漪的手势只放在象限的**背景层**上，卡片盖在上面：点卡片、拖卡片、右键菜单都不受影响，只有点在空白处才触发。
- 缩放只加在画面层上，点击区域保持原大小。
- 按下状态用 `@GestureState`，手势被打断时自动复位。

### 21.4 共用组件 `FrostedSurface`

新建 `Views/FrostedSurface.swift`（Mac 和 iOS 共用目录，iOS 这次不用它，但需要重新 `xcodegen generate`）：

- 参数：形状、垫底颜色、强度（悬停 / 选中）、是否漂动柔光、跟手高光的位置。
- **macOS 26+**：系统液态玻璃（参考 `GlassSurface.swift` 里 `#if compiler(>=6.2)` + `#available(macOS 26, *)` 的写法）。
- **macOS 14～15**：`.ultraThinMaterial` + 色块垫底 + 高光描边自己拼。
- 系统开了「**降低透明度**」（`accessibilityReduceTransparency`）：实心浅色底（垫底色 12% 透明度叠在 `Theme.card` 上）+ 描边，不画玻璃。
- 跟随动画档位：

| 档位 | 玻璃 | 弹一下、涟漪 | 漂动的柔光 |
| --- | --- | --- | --- |
| 完整 | 有 | 有 | 有 |
| 精简 | 有 | 改成 0.2 秒淡入淡出 | 静止 |
| 关闭 | 有 | 没有 | 静止 |

  玻璃是外观、不算动画，「关闭」档也保留，只是不动。

- 性能：同一时间最多 1 张卡片 + 2 个象限（一个悬停、一个选中）在画玻璃；漂动柔光只在悬停 / 选中时用 `MotionTimeline` 动，30fps，窗口被遮住、页面不显示时暂停。

### 21.5 设置

「设置 → 高级 → 动画」加一个开关「**选中时的毛玻璃效果**」（`MotionSettings.frostedSelection`，键 `biandan.motionFrostedSelection`，默认开）。关掉后完全恢复成现在的样子。弹一下、涟漪另外还跟「卡片弹簧手感」走。

### 21.6 分阶段

| 阶段 | 内容 | 涉及文件 |
| --- | --- | --- |
| **G0** | `FrostedSurface`、设置开关、DESIGN.md 规则调整、测试 | 新增 `Views/FrostedSurface.swift`；改 `App/Motion.swift`、`Views/MotionSettingsSection.swift`、`DESIGN.md` |
| **G1** | 清单 / 四象限里的单选卡片：分类色玻璃底、选中弹一下、跟手高光、连续切换不弹 | `Views/OccurrenceCard.swift`、`Views/CompletionEffects.swift`（`CardPlate`） |
| **G2** | 四象限：悬停玻璃、漂动柔光、空白处按下和涟漪 | `Views/QuadrantView.swift` |

测试（`MotionTests`，纯函数）：什么时候弹、什么时候不弹（单选 / 多选 / 0.15 秒内连续切换）；各档位 + 降低透明度下玻璃怎么显示；涟漪的起点（点击位置换算成象限内的比例）和时长。

### 21.7 待定

- 象限悬停玻璃要不要加一点 3D 倾斜（示例卡片有）。暂定**不加**：象限面积大，倾斜会让里面的卡片文字跟着晃。
- iOS 要不要跟进（iPhone 没有悬停，只有选中和点击）。暂定 G0–G2 只做 Mac。

### 21.8 G0 实现记录（2026-11-30）

- 新增 `Views/FrostedSurface.swift`：`FrostedIntensity`（`.hover` / `.selected` 的柔光、淡色、描边、实心底浓度）、`FrostedRendering`（`.off` / `.solid` / `.glass`）、`FrostedSurfaceRules`（`rendering`、`blobCenter`、`highlightPoint`，纯函数）、`FrostedSurface<S: InsettableShape>`。
- 画法（从下到上）：3 团柔光色块（基准位置左上 / 右上 / 下方，直径 = 短边 × 0.95，模糊 = 直径 × 0.32；`drifting` 时用 `MotionTimeline` 慢慢漂 ±0.1）→ 玻璃（macOS 26+ `glassEffect(.clear.tint)`，更早 `.ultraThinMaterial`）→ 左上往右下的同色淡层 → 可选的跟手高光（`highlight`，`plusLighter`）→ 上亮下暗的描边。整体 `allowsHitTesting(false)`。
- 系统「降低透明度」（`accessibilityReduceTransparency`）→ `.solid`：`Theme.card` + 垫底色浅层 + 描边。设置关掉 → `.off`：画 `Color.clear`，调用方保持原样。
- `MotionSettings.frostedSelection`（键 `biandan.motionFrostedSelection`，默认开）。**设置页这一行留到 G1 再加**：G0 还没有地方用它，先出现一个没效果的开关会让人困惑（和 P0 的做法一致）。
- `GlassSurface.swift` 注释、DESIGN.md「动效」一节更新（选中 / 悬停可以用玻璃，平时米色）。
- 测试：`MotionTests` 新增 4 个（默认值与保存、渲染方式、柔光位置、跟手高光换算）。
- 新增 1 个文件在共用目录，iOS 需要重新 `xcodegen generate`（iOS 暂时没用它）。

### 21.9 G1 实现记录（2026-11-30）

- `CompletionEffects.swift`：`CardPlate` 新增 `borderWidth`、`frostedTint`（不为 nil 时底板换成 `FrostedSurface(intensity: .selected)`）、`raised`（选中浮起）、`popping`（弹一下）、`highlight` / `highlightTint`（跟手高光：毛玻璃上用白光 `plusLighter`，米色卡片上用分类色 13% 的淡光，白光在米色上看不出来）。毛玻璃底的阴影用分类色。新增 `CardPlateScale`（1 / 悬停 1.02 / 选中 1.01 / 弹一下 1.03，纯函数）、`CardSelectionPulse`（两次单选间隔 < 0.15 秒不弹；所有卡片共用一个 `lastSelection`）。
- `OccurrenceCard`：
  - 「单选」= 没有 ⌘ 多选、不在选择模式、`selectedOccurrenceID == item.id`。只有单选才用毛玻璃；多选仍是 `Theme.selectionFill`，选择模式里点过的卡片也不会变玻璃。
  - 垫底色 = `model.checkboxTint(for:)`（分类色），没有时 `Theme.accent`。选中描边 2pt → 1.5pt。
  - `onHover` 换成 `onContinuousHover`：照样设 `hovering`，另外记 `hoverPoint`（移动 < 0.02 不更新）；卡片大小用 `onGeometryChange` 取。高光只跟「选中时的毛玻璃效果」开关走，不受档位影响（跟手反馈，不算动画）。
  - `onChange(of: single)` 变成 true 时 `pop()`：`.snappy` 到 1.03，120ms 后 `.bouncy` 落到 1.01。浮起和弹一下都跟「卡片弹簧手感」（`cardSpringActive`）；玻璃出现 / 消失 `.easeOut(0.15)`。
  - 只放大底板，文字、按钮、点击区域不动（和 P1 悬停抬起一样）。
  - 新增 `glassSelection` 参数（默认 true）；`ConflictListView`、日历某天「显示全部」弹层（`CalendarView`）传 false。日历小卡片（`compact`）一律不加。
- 设置页加「选中时的毛玻璃效果」一行，不受档位限制。
- 测试：`MotionTests` 新增 `testCardPlateScale`、`testCardSelectionPulse`。
- 没有新增文件，iOS 不用重新 `xcodegen generate`（G0 新增的 `FrostedSurface.swift` 如果还没 generate，要先跑一次）。

### 21.10 G2 实现记录（2026-11-30）

- `QuadrantView.swift`：新增 `QuadrantTapFeedback`（`.ripple` / `.flash` / `.none`）、`QuadrantCellEffects`（`glassIntensity`、`backdropScale`、`rippleRadius`，纯函数）、`QuadrantRipple`、`QuadrantRippleView`。没有新建文件。
- `QuadrantCell` 底板改成：象限底色 + 发光 → `FrostedSurface`（`glassIntensity`：选中 / 拖入 `.selected`，只悬停 `.hover`，都不是不画；出现 / 消失 `.easeOut(0.2)`）→ 压暗层 → 闪色层 → 涟漪。缩放（拖入 1.015、单击 0.985）只加在底板和描边上，整个底板 `allowsHitTesting(false)`，里面的卡片、点击区域不动。
- **和规划的差别 1：柔光只在鼠标在象限上时漂动**（`drifting: hovering`）。选中但鼠标不在上面时毛玻璃常驻、柔光静止。原因：选中一个任务后它所在的象限一直是「选中」，柔光一直漂会让主窗口空闲时也在每帧重画（违反 5.3「空闲 CPU 接近 0」）。
- ~~**和规划的差别 2：没有单独的「按住时压下去」**~~（已补上，见 21.11）。按住 → 松开分两步需要在象限上接管按下手势，会和里面卡片的拖动（`.draggable`）、`ScrollView` 滚动抢手势。现在只用 `onTapGesture { location in }`（只在点到空白处时触发，点卡片由卡片自己处理）：单击时先 `.easeOut(0.08)` 压到 0.985 并压暗，90ms 后 `.snappy` 弹回，同时从点击位置扩散涟漪（0.55 秒，半径 = 到最远角的距离）。
- 档位：`.ripple` 要「完整」档 +「卡片弹簧手感」；「精简」档（或弹簧手感关了）`.flash`：闪一下象限色 12%；「关闭」档没有反馈。全部还要「选中时的毛玻璃效果」打开。
- 鼠标跟踪：`onHover` 换成 `onContinuousHover`（照样设 `hovering`，另外记 `hoverPoint`，移动 < 0.02 不更新），大小用 `onGeometryChange` 取。
- **G1 一处修正**：选中卡片的浮起和弹一下原来只看「卡片弹簧手感」，关掉「选中时的毛玻璃效果」后还会弹，不符合 21.5「关掉后完全恢复原样」；现在也跟这个开关（`frosted && cardSpringActive`）。
- 设置页「选中时的毛玻璃效果」说明加上四象限。
- 测试：`MotionTests` 新增 4 个。
- 没有新增文件。QuadrantView 也会编进 iOS 工程，用到的 `onContinuousHover`、`onTapGesture { location in }` 在 iOS 17 都有；iOS 不用 `QuadrantView`，不受影响。

### 21.11 补上「按住时压下去」（2026-11-30）

- `QuadrantCell` 加 `.simultaneousGesture(DragGesture(minimumDistance: 0))`，用 `@GestureState holding` 记按下状态：按住空白处时底板压到 0.985、压暗 5%（`.easeOut(0.08)`），松开或拖出 8pt 以上用 `.snappy` 弹回；手势结束或被打断自动复位。单击时涟漪照旧，原来单击里「压一下再弹回」的定时代码去掉（按多久压多久）。
- **为什么用 simultaneousGesture**：它只在旁边「看着」，不接管按下，象限里卡片的点击、`.draggable` 拖动、`dropDestination` 拖入、滚动都照常。代价是按在卡片上时它也会收到，所以自己判断：
  - 每张卡片用 `onGeometryChange` 把位置（象限自己的命名坐标 `quadrant-cell-N`）写进 `QuadrantCardFrames`，滚动区域露出来的范围也记下；`QuadrantCellEffects.isBlank` 判断按下的起点在不在卡片上（被滚动区域裁掉的部分不算）。在卡片上就不压。
  - `QuadrantCardFrames` 是普通的类（放在 `@State` 里保持同一个实例）：滚动时卡片位置每帧都变，写进去不会让象限重绘。卡片消失（滚出 LazyVStack、被移走）时删掉。
- 只在 `.ripple` 档（「完整」档 +「卡片弹簧手感」+「选中时的毛玻璃效果」）时压。
- 测试：`MotionTests` 新增 `testQuadrantBlankPress`。
- **需要实测**：拖卡片到别的象限、在象限里滚动、按在卡片上，象限都不应该压下去，拖放也不应该受影响。

---

## 22. 毛玻璃与弹簧：单独的设置分区和可调参数（2026-11-30）

用户反馈「弹簧特效没有用上」。原因：① 点击时卡片已经悬停抬到 1.02，弹一下固定 1.03，只差 1%；② 象限按下只缩 1.5%；③ 示例里最明显的跟手倾斜、拖动回弹没搬（拖动回弹和卡片拖放冲突，不做）；④ 弹簧参数写死。

- **修复**：`CardPlateScale.value(…, popExtra:)` 改为「当前大小 + popExtra」（默认 0.06），悬停时一样明显；`QuadrantCellEffects.backdropScale(…, depth:)` 默认 0.03。弹一下改成 `.easeOut(0.09)` 弹出、110ms 后 `glassSpring` 落回。
- **设置拆分**（`MotionSettings`）：`frostedSelection` → `frostedCards`（沿用原来的键）+ `frostedQuadrants`（新键，没设过时沿用旧开关的值）；`cardSpring` 改名「弹簧效果」移到新分区（iOS 仍叫「卡片弹簧手感」，同一个值）；新增 `cardTilt`（默认关，`cardTiltActive` 只在「完整」档）、`springResponse`（0.15…1.0，默认 0.35）、`springDamping`（0.25…1.0，默认 0.55）、`popAmount`（小 / 中 / 大：卡片 +3% / 6% / 9%，象限 −1.5% / 3% / 4.5%）、`glassStrength`（淡 / 标准 / 浓：×0.7 / 1 / 1.35）、`glassSpring`、`applyPreset`、`resetGlassSpring`。预设 `GlassSpringPreset`：灵动 0.35/0.55、柔和 0.60/0.88、Q弹 0.50/0.42。读出的滑杆值超出范围时夹回。
- **开关的分工变了**：选中卡片的浮起和弹一下、象限按住压下去，跟「弹簧效果」走，不再跟毛玻璃开关（21.10 的 G1 修正是在只有一个毛玻璃开关时做的，现在两者分开）。涟漪 / 闪色跟「四象限毛玻璃」走。
- **可调弹簧只用在**：卡片悬停抬起、选中浮起、弹一下落回，象限拖入放大、按住后回弹。完成圆圈、液面、粒子滑杆等不变。
- `FrostedSurface` 不再自己读开关（调用方判断），各层不透明度乘 `glassStrength.multiplier`（最多到 1）。
- **倾斜**：`CardTilt.angles`（最多 4°，鼠标在左上角时 x = +4、y = −4），`OccurrenceCard` 在快捷操作条之后加两层 `rotation3DEffect`（perspective 0.4），`.spring(0.25, 0.8)` 跟手；只倾斜画面，`contentShape` 在外层，点击区域不变。鼠标位置在「选中卡片毛玻璃」或倾斜打开时才跟踪。
- **设置页**：`MotionSettingsSection` 去掉两行；新增 `GlassSpringSettingsSection`（同一个文件，`SettingsView` 高级页在「动画」下面）：4 个开关、预设（`PresetChip`，滑杆不是任何预设时显示「自定义」）、两个滑杆（系统 `Slider`，`Theme.accent`）、弹起幅度、玻璃浓度（两个毛玻璃都关时变灰）、「试一下」示例卡片（`GlassSpringPreview`，用同一个 `CardPlate`，每次点都弹）、「恢复默认」、两条脚注。弹簧相关的行在非「完整」档或「弹簧效果」关闭时变灰。
- 测试：`MotionTests` 更新 3 个、新增 7 个。没有新增文件。

