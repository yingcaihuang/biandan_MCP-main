# iOS / iPadOS 界面改版（便单风格）

对照 5 张参考截图（抽屉、清单、日历、四象限、番茄钟）重做 iPhone 外壳，iPad 保留分栏并复用同一批页面。
截图在 `docs/ios/screenshots/{iphone,ipad}-{list,drawer,calendar,quadrant,habit,focus}.png`，全部来自 DEBUG 示例数据（`BIANDAN_IOS_DEMO=1`，不使用真实账号）。iPad 没有抽屉截图（用侧栏）。

## 结构
- iPhone：悬浮胶囊底栏 5 个标签（清单 / 日历 / 四象限 / 打卡 / 番茄钟），选中为橙色；左侧抽屉（宽约 80%）；头部为菜单按钮、大标题、AI 彩环、头像。
- iPad：当时为 `IOSSplitView` 三栏（已废弃，见 `ios-ipad-redesign.md`；现为侧栏 + 全宽内容两栏，无详情栏）。
- iOS 26 使用 `glassEffect`（`#available(iOS 26, *)`），其余系统退回 `.ultraThinMaterial`。

## 开放问题的决定
- 打卡：核心已有 `AppModel.habitSummaries`，做成真实标签页（标题、连续天数、近 14 天圆点、今日打卡按钮 `toggleCompletion`）。
- 番茄钟：使用核心 `PomodoroSession`（开始 / 暂停 / 继续 / 结束，关联事项选择，今日 `× N 颗` 来自 `snapshot.focus`）。锁按钮切换 `isIdleTimerDisabled`（保持常亮），铃铛打开今日专注记录。计时基于墙钟，回到前台后显示恢复；未新增后台计时或通知。
- 抽屉 全部 / 单日 / 浏览：映射到现有 `SidebarItem`。全部 = 全部待办、未分类、收藏、重要 + 各待办单；单日 = 今天、已逾期、未来 7 天、无日期；浏览 = 已完成、已放弃、日程冲突。导入器不在 iOS 移植。「添加待办单」使用 `model.createList`。
- AI 彩环：打开共享 `QuickAddBar`（「智能添加」）。
- 头像：打开 `IOSSettingsView` 弹窗（设置不再占用标签）。
- 日历筛选：仅在视图内按 全部 / 待完成 / 已完成 与「仅重要」过滤，iOS 专有，核心无改动。
- 四象限「近 3 天」：真实菜单，绑定持久化的 `quadrantRange`。
- 农历 / 节气：农历用 `LunarCalendar`（仅 2024–2027，范围外不显示）；节气核心没有，新增 `SolarTerm`（天文近似公式，带单元测试），节气日用节气名替代农历日。
- 年 / 月 / 周：周和月为完整视图；年为月份选择列表。

## 占位 / 未实现
- 番茄钟的「休息」「暂停」时长只是本机设置（`biandan.ios.breakMinutes` / `pauseMinutes`），没有对应计时行为。
- 日历的「单日 / 浏览」不是独立模式，只是抽屉的筛选入口。
- 抽屉里的待办单行不显示数量。

## 与参考图的差异
- 字体、图标为系统 SF Symbols，不是鸿蒙原图标；间距和圆角为近似。
- 周起始为周一；底栏与抽屉的玻璃效果因系统版本而异。
- 未通过自动化点击验证番茄钟 开始→暂停→结束（simctl 无点击），依赖已测试的共享模型 API。

## macOS
未改动 macOS 界面行为与 BiandanAPI。仅新增一处 `#if DEBUG` 的 iPad 演示预选（`BIANDAN_IOS_TAB` 映射侧栏），位于 iOS 目录。

## 最终验证（截图对照）
截图目录：`docs/screenshots/ios-redesign/`（iPhone 17 Pro 与 iPad 13，`BIANDAN_IOS_DEMO=1` + `BIANDAN_IOS_TAB=0–4` / `BIANDAN_IOS_DRAWER=1`，`xcrun simctl io screenshot`）。包含 list / calendar / quadrant / habit / focus / drawer。
验证：iOS `xcodebuild test`（iPhone 17 Pro 与 iPad 13）357 个测试，1 跳过，0 失败；macOS `swift build` 通过，`swift test` 424 个测试，1 跳过，0 失败。
### 对照后记录的差异
- 打卡页示例数据没有历史记录，连续天数为 0、近 14 天圆点全空，参考图有已打卡的填充圆点。
- 清单页滚动内容会从悬浮底栏下方透出（玻璃效果下可见），参考图底栏下方有纯色遮罩。
- 彩色圆环为本地绘制的静态渐变环，不是参考图的动态 AI 图标。
- 日历「今」按钮显示单字，年视图为月份列表而非年历网格。
- iPad 在 BIANDAN_IOS_TAB 预选时侧栏列为单栏，右侧详情栏空白时为白底，不带暖色渐变；iPad 没有抽屉，`ipad-drawer.png` 为侧栏默认状态。
- 其余已知差异见上文「与参考图的差异」。

添加待办、待办详情、设置页的重做见 [ios-compose-edit-settings.md](ios-compose-edit-settings.md)。
清单 / 日历 / 四象限的修复与智能添加见 [ios-fixes-and-smart-add.md](ios-fixes-and-smart-add.md)。
