# M3 对照（Android 模拟器 biandan_phone 1080×2400 / biandan_tablet）vs ui-reference

数据为 Debug 演示数据（`DemoDataRepository`，对应 `IOSDemoData.swift`，今天 = 设备日期）。

| 页面 | 截图 | ui-reference | 结果与差异 |
|---|---|---|---|
| 清单 | m3-list/phone-list.png, tablet-list.png | 02-list/iphone-list-default | 卡片、分类标签（始终可见）、重要/提醒图标、行内 4 个按钮（改期、分类、收藏、更多）、进度条一致。差异：进度卡未画圆点时光轴，仅圆环 + 文案；平板用 2 列网格 + 常驻侧栏。 |
| 清单左滑 | m3-list/phone-list-swipe.png | 同上 | 左滑露出 完成/收藏/更多，更多打开详情面板。 |
| 日历月 | m3-calendar/phone-month.png, phone-month-panel.png | 03-calendar/iphone-cal-month-* | 日期格内直接显示彩色标题条，放不下显示 +n，网格占满高度；底部 44dp 日面板可展开。无 iOS 已知的遮挡问题。 |
| 日历年 | m3-calendar/phone-year.png | iphone-cal-year-default | 12 个迷你月，四档热度色。演示数据只覆盖 11、12 月，其余月份为空。 |
| 日历周 | m3-calendar/phone-week.png | iphone-cal-week-default | 周条带 + 当日卡片列表。 |
| 四象限 | m3-quadrant/phone-quadrant*.png | 04-quadrant/iphone-quadrant-default | 2×2 四色。长按行拖到其他象限松手即移动（adb draganddrop 实测：周会准备 不重要但紧急→重要且紧急，重启后保留），点按打开详情，不冲突。差异：未画象限页顶部时光轴；象限数量含全部未完成（未按本月过滤）。 |
| 新建 | m3-sheets/phone-compose-typed.png | 07-compose | 底部面板 + QuickAddParser 实时预览（标题/日期/时间/重复/分类）。差异：只创建单个日程，重复规则暂不展开成多个 occurrence。 |
| 详情/快捷操作 | m3-sheets/phone-detail-sheet.png | 08/09 | 标题、备注可编辑，象限、分类、完成/收藏/改期/放弃/专注。 |
| 番茄钟 | m3-pomodoro/phone-running.png | 06-pomodoro | 圆环 + 倒计时 + 暂停/结束，顶部在所有 Tab 显示倒计时 chip，点击打开控制面板，顶部提示条。差异：前台服务/通知未做。 |
| 打卡 | m3-pomodoro/phone-habit.png | 05-habit | 卡片 + 连续天数 + 近 14 天圆点 + 今日打卡。 |
| 抽屉 | m3-list/tablet-list.png | 12-drawer-sidebar | 数量来自 core 的 counts，逾期 26 与 iOS 一致。 |
