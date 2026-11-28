# iOS / iPadOS「添加待办」「待办详情」「设置」重做规划

分支 `feature/ios-ipados`。参考 6 张截图（添加半屏、添加展开、清单浮层、四象限气泡、待办详情、设置），
只做共享核心真正支持的功能：核心没有的能力不画成可点的假按钮，要么去掉，要么明确标注。
macOS 版（`Sources/BiandanMac/Views`）不改；共享的 macOS 样式视图只在 iOS 层包一层使用。

图例：**真实** = 接到核心；**换皮** = 核心已有能力，换成 iOS 交互；**去掉** = 不做。

## 功能映射表

| 参考图控件 | 核心能力 | 处理 | 理由 |
|---|---|---|---|
| 半屏/大弹层、拖拽条 | – | 真实 | `presentationDetents([.medium, .large])` + 拖拽条；iPad 用居中 form 尺寸 sheet |
| 收起/展开按钮 | – | 真实 | 在 medium 与 large 之间切换 |
| 复制类按钮 | 无 | 去掉 | 核心没有复制任务 |
| 橙色发送按钮 | `createTask` | 真实 | 标题为空时禁用 |
| 输入框「输入时间和事项…」 | `parseQuickAdd`（本机规则） | 真实，改词 | 占位「输入时间和事项，自动识别」。这是本机规则解析，不是端侧 AI，不能写成 AI；实时预览用 `quickAddHint`；解析出的日期/时刻/分类/象限/重复填入尚未手动改过的控件。AI 识别仍在「智能添加」 |
| 清单图标 + 浮层 | `snapshot.lists`、`moveTask` | 真实 | 未分类在最前，彩色文件夹，橙色勾选 / 空圆 |
| 四象限图标 + 气泡 | `Quadrant`、`isImportant/isUrgency` | 真实 | 2×2 圆点用 `Quadrant.tint`，标题显示当前象限 |
| 底部「拖拽到侧栏」提示卡 | 无（iOS 无清单拖拽） | 去掉原文案 | 改为一次性提示「点圆点切换重要/紧急」+「我知道了」，`UserDefaults biandan.ios.quadrantHintSeen` |
| 收藏星标 | `isCollectible` | 真实 | 新建没有 collected 字段，创建后再 `updateTask(collected:)` |
| 提醒铃铛 / 「提前2小时」 | `setTimeReminder`（绝对日期+时刻） | 换皮 | 预设 不提醒/准时/5分/15分/30分/1小时/2小时/1天，按开始时间换算成绝对时刻；读回时反推偏移，推不出来就显示绝对时间 |
| 日期「今天」胶囊 | startDate | 真实 | 菜单：今天/明天/下周一/选择日期…/无日期 |
| 子任务 0/1 | `subtasks`、`editGoal`、`setSubtask` | 真实 | 可展开列表，增删标题；详情里进度来自 `OccurrenceItem.progress` |
| 时间行「今天全天（仅一次）」+展开 | 起止日期/时刻、`RepeatRule` | 真实 | 展开后：全天开关、起止日期/时间、重复（不重复/每天/工作日/每周/每月/每年/自定义 → 共享 `RepeatRuleEditor`） |
| 地点 | `location`、经纬度、`LocationPickerSheet` | 真实 | 名称输入 + 「在地图上选点」+ 地点提醒开关；没有地点显示「无地点」 |
| 备注 | remark | 真实 | 右下角展开 = 多行行数切换 |
| 添加附件 / 添加图片（3 个胶囊） | 无上传 API | 去掉 | 核心只存文件名字符串；详情里已有附件名只读显示 |
| 待办详情全屏、保存 | 各编辑 API | 真实 | iPhone `fullScreenCover`；iPad 居中表单 sheet（原三栏内联详情已取消，见 `ios-ipad-redesign.md`）。保存按变化分组调用，登记为一步撤销 |
| 「碰一碰，抓一抓，分享待办」 | 无 | 去掉 | 无对应能力 |
| 更多（四点） | `toggleCompletion/abandon/deleteRequest` | 真实 | 标记完成/恢复、放弃本次、删除…（弹出 `DeleteTaskSheet`） |
| 设置：头像 + 昵称 | `profile.displayName`、`AccountAvatar` | 真实 | |
| 便单 VIP / 头像框 | 无 | 去掉 | |
| 便单小助手（小艺） | 无 | 去掉 | |
| 便单 MCP（beta） | iOS 不含 | 去掉入口 | 智能体分组里加一行灰色脚注「MCP 仅 Mac 版提供」，不可点 |
| 智能体分组（发光卡片） | AI 设置属性 | 换皮 | 一行「AI 智能识别」→ 弹层：模式、快速添加是否用 AI、密钥状态/保存；逻辑同 macOS `AISettingsSection` |
| 云备份和云同步 + 多设备协同 | `syncNow`、同步间隔、outbox | 换皮 | 合并为「账号与云同步」一行（多设备协同就是云同步） |
| 本地备份和导入 | `backupNow`、`exportData` | 换皮 | 「本地备份与导出」；导入去掉（没有恢复 API，见 `ui-redesign.md`） |
| 联动系统日历 | `SystemCalendarSheet`、EventKit | 换皮 | 仅登录后可用 |
| 数据清理 | `signOut(keepCache:false)` | 换皮 | 「清除本机数据」，破坏性确认；云端数据不动 |
| 外观与显示 → 语言与显示 | `weekStart`、`chinaMakeup`、`showCompletedInList`、`remindersEnabled` | 换皮 | 语言去掉 |
| 退出登录、版本 | `signOut`、bundle | 真实 | 沿用现有 |

## 交互流程

- **添加**：任意 FAB → `model.newTaskPreset` → 半屏 sheet。顶部输入框边打边解析，预览一行摘要；工具条 = 清单、四象限、收藏、提醒、日期；下方可展开：时间/重复、子任务、地点、备注。发送 → `IOSTaskWriter.create`。
- **详情/编辑**：点任务 → iPhone 全屏、iPad 居中表单 sheet。表单与添加共用同一套组件。点「保存」才写入：`IOSEditPlan` 只列出有变化的分组，按固定顺序调用核心（基本信息 → 清单 → 日程 → 重复 → 目标 → 地点 → 提醒最后，因为改期会平移提醒），合并为一步撤销。
- **设置**：分组卡片，每行对应一个真实属性或页面。

## 已知取舍

- 重复任务改日期只改「这一次」（`rescheduleOccurrence`）；改重复规则用 `updateRecurrence`，从今天起生效。同时改了日程和规则时只调用 `updateRecurrence`（它自带起止日期和时刻）。
- 核心的 `updateRecurrence` 不能把重复任务改回「仅一次」，已有重复的任务里不提供「不重复」。
- 现有 bug：`model.deleteRequest` 被设置但 iOS 没有弹出 `DeleteTaskSheet`，随详情改造一并补上。
- 保存路径经过 iOS 自己的 `IOSTaskWriting` 协议：Live 版调用核心；DEBUG 的 Demo 版只改内存快照。演示模式没有真实凭据，直接写会联网失败并触发 `expireSession`。

## iPhone / iPad 适配

| | iPhone | iPad |
|---|---|---|
| 添加 | 底部 sheet，medium/large 两档 | 居中 form 尺寸 sheet |
| 详情 | `fullScreenCover` | 居中表单 sheet（原三栏详情栏已取消） |
| 设置 | 全屏 sheet + 导航栏「完成」 | form sheet |
| 弹出的清单/象限气泡 | `popover`（iPhone 上自动为小气泡） | 同左 |

## 开放点结论

1. 「端侧 AI」：实际是本机规则解析，文案不称 AI；AI 解析仍走已有的「智能添加」。
2. 「碰一碰 / 复制 / 更多」：碰一碰和复制去掉；更多保留，对应完成/放弃/删除。
3. 地点：核心有名称 + 坐标 + 提醒，已有地图选点页，做真实。
4. 附件/图片：没有上传 API，去掉。
5. MCP：iOS 不含 MCP 服务，入口去掉，仅留脚注。

## 实现拆分

1. 本文档。
2. 纯逻辑：`IOSTaskDraft`、`IOSReminderOffset`、`IOSEditPlan`、`IOSTaskWriter`（Live + DEBUG Demo）+ `IOSComposeTests`。
3. 表单组件 `IOSFormParts`。
4. 添加弹层 `IOSComposeSheet`。
5. 详情编辑 `IOSTaskDetail` + 删除弹层。
6. 设置页 `IOSSettingsView` / `IOSSettingsRows`。
7. 截图与差异记录。

## 添加 / 详情实现与截图（FEAT-002）

截图在 `docs/ios/screenshots/compose-edit-settings/`（iPhone 17 Pro、iPad 13，演示数据；DEBUG 下用 `BIANDAN_IOS_DEMO=1 BIANDAN_IOS_SHEET=compose|compose-full|detail|list-popover|quadrant-popover` 启动）。

与参考图的差异：
- 输入框只做本地规则识别（日期、时刻、重复、@分类、#重要/#紧急），占位文字不写「AI」；没有复制按钮、附件和图片胶囊。
- 提醒是「准时 / 提前 N 分钟 / 提前 1 天」预设，换算成核心的绝对日期 + 时刻保存。
- 四象限气泡底部的提示是「点圆点切换重要 / 紧急」，不是「拖拽到侧栏」。
- 详情的删除确认挂在根视图；iPhone 全屏详情会先收起再弹出确认。
- 重复待办：改日期只影响本次，改重复规则从今天起生效，不能改回「仅一次」。
- iPad 弹层为表单式（iOS 18+），iOS 17 为普通弹层。

## 设置实现与截图（FEAT-003）

截图：`screenshots/compose-edit-settings/{iphone17pro,ipad13}-settings.png`（设置主页）和 `-settings-ai.png`（AI 智能识别二级页），DEBUG 下用 `BIANDAN_IOS_DEMO=1 BIANDAN_IOS_SHEET=settings|settings-ai` 启动。

结构：头像 + 昵称，右上角关闭按钮；分组卡片为「智能体 / 数据与同步 / 外观与显示 / 关于」。行表在 `IOSSettingsCatalog`，测试保证没有 VIP、头像框、小艺、语言、导入、MCP 入口，且每行对应一个 AppModel 能力。「账号与云同步」「本地备份与导出」「AI 智能识别」进入二级页；「联动系统日历」仅登录后显示，共享的固定 560×560 表单在 iOS 层按宽度等比缩放；「清除本机数据」二次确认。导出文件写入应用文档目录，已在 `project.yml` 打开 `UIFileSharingEnabled` 与 `LSSupportsOpeningDocumentsInPlace`，可在「文件」App 中看到。

## 剩余差异（与参考图）

- 没有便单 VIP、头像框、便单小助手（小艺）、语言设置：核心没有对应能力，未做。
- 便单 MCP 只有一行灰字「MCP 仅 Mac 版提供」，不可点击（iOS 上 MCP 被排除）。
- 「云备份和云同步」与「多设备协同」合并为「账号与云同步」；「本地备份和导入」改为「本地备份与导出」，没有恢复/导入接口。
- 添加待办没有复制按钮、附件、图片；详见上一节。
- 玻璃效果在 iOS 26 用 glassEffect，更低版本用 ultraThinMaterial，观感与参考图略有差别。
- 系统日历表单是 macOS 版共享视图，iPhone 上等比缩小显示，字号偏小。
