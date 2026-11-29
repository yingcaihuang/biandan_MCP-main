# Android progress

## M0 environment and scaffold (FEAT-001): done
- Toolchain installed without sudo (see BUILD_TOOLING.md). Env: `source BiandanAndroid/scripts/env.sh`.
- `./gradlew assembleDebug`: BUILD SUCCESSFUL (app-debug.apk ~13 MB).
- `scripts/test.sh` (`./gradlew test`): BUILD SUCCESSFUL; one placeholder test in `core` (CoreInfoTest).
- `scripts/run-emulator.sh`: biandan_phone booted, apk installed, MainActivity launched.
- Screenshot: `docs/android/android-screenshots/m0-scaffold/phone-empty-shell.png` (orange "便单" centered on light background).

## Build / run
`cd BiandanAndroid && scripts/build.sh && scripts/test.sh && scripts/run-emulator.sh`

## Assumptions (overridable)
Native Kotlin + Compose + Material3; Room; AMap as interface only; fake login; no HMS; no dark mode; no MCP; no Hilt; accent #FF8A1F; package ai.racore.biandan.

## Notes / open items
- The emulator `emulator-5554` may still be running.
- `biandan_tablet` AVD is deferred until after M1.
- Room has KSP applied in `data` but no entities yet; schema export directory is not configured yet.
## M1 theme and navigation shell (FEAT-002): done
- ui-theme: colors, shapes, typography, `WarmBackground`, `GlassSurface` (blur API31+, alpha 0.85 fallback). Shell in `app/.../shell/` (AppShell, ShellModels).
- `scripts/build.sh` and `scripts/test.sh`: BUILD SUCCESSFUL. Screenshots in `android-screenshots/m1-shell/` with README of differences.
- AVD `biandan_tablet` created (pixel_tablet, android-35 google_apis arm64).
- Added `material-icons-extended` to ui-theme (large; consider trimming later).
## M2 domain core and golden tests (FEAT-003): done
- Specs: `docs/android/spec/*.md` (models, codecs, recurrence, quick-add, views-and-counts, stats-timeline, pomodoro) with Swift source references.
- Core in `BiandanAndroid/core` (package `ai.racore.biandan.core`), pure Kotlin, time injected by caller.
- `./gradlew :core:test` and `./gradlew test`: BUILD SUCCESSFUL, 25 tests, 0 failures. `./gradlew assembleDebug`: BUILD SUCCESSFUL.
- Golden cases passing per key (golden.json copied to `core/src/test/resources`): content_decode 15/15, content_encode 5/5, occurrence_ids 4/4, progress 11/11, recurrence 32/32, rules 19/19, form 1/1, pkce 3/3. `source` is a provenance string (Python zip name), asserted non-empty only; Swift does not test it either.
- QuickAdd: 52 parse cases in `BiandanAndroid/tools/quickadd-cases.json` (hand-ported from QuickAddParsingTests/QuickAddTests) plus 6 input()/number() tests; all pass. Stats 3 tests (ported StatsTests) + 1 counts/overdue/drawer test; Pomodoro 4 tests.
- Unfinished (not needed by any golden case): HabitStats, ScheduleConflict, TimelineLayout/DayAgendaLayout, HolidayUpdater remote years, `RawRecord.normalize`, QuickAddAI, solar terms.
- Deviation: the counts/overdue/drawer test has no Swift counterpart; its expected values were derived by reading the Swift code, not run against Swift.
## M3 Room, demo data and screens (FEAT-004): done
- Data: Room v1 (`task`, `show_task`, `favorites`, `tomato`, `outbox`, `sync_meta`; cloud_id PK, business ids indexed non-unique), schema in `BiandanAndroid/data/schemas`. `DemoDataRepository` mirrors IOSDemoData (64 tasks, 6 lists, 3 focus records); debug builds seed an empty DB (`BuildConfig.SEED_DEMO`). `DataSource` interface + `RoomDataSource`; writes patch raw JSON and add outbox rows.
- UI in `app/.../ui`: list (cards, category tag, inline icons, left-swipe, search, progress card), calendar week/month/year, quadrant long-press drag, compose sheet with QuickAdd preview, detail sheet, pomodoro page + header chip + panel, habit page.
- Verification: `./gradlew test assembleDebug` BUILD SUCCESSFUL, 31 JVM tests, 0 failures (25 core + 3 data + app). `./gradlew :data:connectedDebugAndroidTest` (MigrationTest, schema v1 validated against entities) 1 test passed on biandan_phone. Emulator run with screenshots in `android-screenshots/m3-*`, comparison in `m3-comparison.md`.
- Bug found and fixed on emulator: `SidebarItem.views` stored in the companion produced null entries (init cycle), crashing the drawer. Now a getter.
### M3 未完成清单
- Only v1 exists, so the migration test validates v1 only; add 1→2 when the schema changes.
- Timeline dots card, quadrant-page progress card, 日程冲突 list (shows 0), 时光轴 settings.
- Compose creates one occurrence; repeat rules are parsed but not expanded; no reminders/notifications.
- Pomodoro: no foreground service/notification, no haptic on start; state is in memory (lost on process death).
- Quadrant shows all pending items, not month-filtered. Calendar day panel is a simple bar, not BottomSheetScaffold.
- import_* tables, settings, login screens (M4), smart-add ring menu, tablet-specific iPad layout polish, subtask/attachment editing.
- Photos on phone only for most pages; tablet only for list.
## M4 login/sync research and fakes (FEAT-005): done
- Docs: `spec/auth-oauth.md`, `spec/cloud-sync.md`, `research/login-sync.md` (protocol, PKCE, state prefix, WebView interception design (untested), risks, user decisions).
- Code (`core/.../Cloud.kt`, pure Kotlin): `OAuthConfig`, `OAuthRequest` (auth URL, token form, callback parsing), `AuthProvider`/`FakeAuthProvider`, `CloudApi`/`FakeCloudApi` (versioning, 409, pagination, one-shot failure injection), `listAll`, `RetryPolicy`, `ConflictMerge`. No HTTP client; no code path opens a socket (a test scans core sources for socket/URL/OkHttp use and for Huawei hosts outside Cloud.kt).
- Tests (`CloudTest.kt`): 10 new, all pass; PKCE golden 3/3 still in `GoldenPkceTest`.
- Not tested against Swift: `ConflictMerge` uses JSON equality, Swift uses `AttributeMatch`.

## M5 real login and read-only cloud sync: code done, real-account run pending
- Commits on `feature/android`: core callbacks/renewal model, `:network` module, Room v2 + sync engine + DB isolation, outbox replay behind the write switch, then app login/sync/diagnostics, then these docs.
- Login: WebView interception (main), browser + loopback, paste link/code; Keystore AES-GCM credential file in noBackupFilesDir; access token in memory only; `AuthController` consumes the pending request on first submit.
- Sync: full pull into `biandan-real.db` (all-or-nothing), first-sync progress overlay, resume sync if older than 5 min, `SyncWorker` every 15 min (network required). Demo data lives in `biandan-demo.db`; a debug-only "演示模式（假登录）" button pulls from an in-process `FakeCloudApi` (no network).
- Settings (tap the avatar): account, sync now, 诊断, sign out (keep cache / clear local data via `clearAllTables`). 诊断: sign-in state, nickname, version, last sync, re-login estimate, WorkManager state, per-kind cloud/local counts, pending outbox, last redacted error, `allowCloudWrites` switch (default off, confirm dialog), redacted log export via share sheet.
- Safety: write path off by default; with it off the real mirror refuses edits with a toast; `OkHttpCloudApi` additionally refuses writes itself; tests use MockWebServer on loopback and fakes only.
- Screenshots (emulator, fake data only): `android-screenshots/m5-login/` (login, synced list, settings, diagnostics). The first-sync overlay was not captured because the fake pull finishes instantly.
- Not verified: real Huawei login in a WebView (page may be blank or blocked; use the browser or paste path), real data decoding, token renewal against the real service, outbox replay against the real cloud, WorkManager on a real device over hours. The phone install is documented in `REAL_DATA_TESTING.md`; nobody logged in on the phone.
- Known gaps: no timeline/stat/import/settings pages beyond account and diagnostics; "你好，华为账号" greeting on the list is still static text; browser path needs the registered redirect to reach the loopback, which it does not by itself (the paste path covers it); process death while in the browser loses the pending request; edits in demo mode are overwritten by the next fake pull.
## Bug: 打卡 page repeated the same habit many times (real data): fixed
- Root cause: `HabitPage` listed every occurrence (showTask row) of every habit task. A daily habit has one occurrence per day, so it showed one card per day. The demo data has one occurrence per habit, which hid the bug. Swift groups by task (`AppModel.habitSummaries` -> `HabitStats.summaries`, grouped by `id1`).
- Storage was checked and is clean. The phone's real mirror was read with `run-as` (counts only): every table has as many rows as distinct cloud ids; there are no duplicate `id1` or `id2` values and no duplicate (`id1`, start date) pairs. Room rows are keyed by the cloud id, and each pull upserts and deletes missing rows, so repeated syncs cannot duplicate. No dedupe migration was needed.
- Fix: new `core/HabitStats.kt` (port of Swift `HabitStats`: one summary per task, the current occurrence, checked days, streak/best that skip today's open occurrence, unit). `HabitPage` renders summaries and checks in on the current occurrence ("今天无需打卡" when there is none).
- Same class of issue on other pages: 四象限 did not apply `OverdueFilter`, so past pending occurrences of repeating tasks piled up. It now uses the Swift 全部待办 scope (overdue items stay in 逾期). The list already applied the filter. The calendar shows one occurrence per day by design.
- Tests: `HabitStatsTest` (constructed 21-day habit: one summary per task, streak 14, open-today handling, quadrant overdue filter).
## Summary
### Done
M0 scaffold, M1 theme/shell, M2 core + golden tests, M3 Room/demo data/screens, M4 research docs + fakes.
### Unfinished
- Real login and sync: code complete (M5), awaiting a run with the real account.
- From M3: timeline dots, quadrant progress card, 日程冲突, 时光轴 settings, repeat expansion on compose, reminders, pomodoro service/persistence, import_* tables, settings screens, smart-add ring menu, tablet polish, subtask/attachment editing, Room migration 1→2 test.
- From M2: HabitStats, ScheduleConflict, timeline layouts, remote holiday years, QuickAddAI, solar terms.
### Known issues
- Counts/overdue/drawer test expectations derived by reading Swift, not run against it.
- `material-icons-extended` bloats the APK.
- Screenshots are phone-only except the list on tablet.
### Differences from iOS
- Accent #FF8A1F (iOS selectedOrange) used; macOS #F5B800 only secondary. Glass uses blur on API 31+, translucent fallback below. No dark mode. No import/stats/settings migration yet.
### Default assumptions (overridable)
Native Kotlin + Compose + Material3; Room; hand-written DI; AMap interface only; fake login; no HMS; no dark mode; no MCP; package `ai.racore.biandan`; minSdk 26.
### Questions for the user
See "Decisions needed from the user" in `research/login-sync.md` (login option, redirect registration, test account, HMS, conflict policy, read-only first release).
## M6 FEAT-001 domain core (pure Kotlin): done
- core: `HabitStats` 14-day dots + `streakTitle`; `ScheduleConflict` (drawer count via `ScheduleConflicts.upcoming`); `TimelineLayout`, `DayAgendaLayout`/`DayAgendaMetrics`, `CalendarAggregate`; `Holidays`/`HolidayUpdater` (parse/merge, `HolidaySource`), `SolarTerms`, lunar festival/cell labels; `RawRecord` created/edited time, `ConflictMerge.label/message`, `RenewalText`; `TaskPlanner` (new-task and repeat-rule expansion, `diffRecurrence`); `AiSchedule` + `DecisionGate` (prompt, parsing, candidates, quick-add merge, decision verdict). :network: `OkHttpHolidaySource`, `AiScheduleClient` (loopback MockWebServer tests only).
- Corrections to earlier notes: `AttributeMatch` already followed Swift (the M4 "JSON equality" gap was stale); `RawRecord.normalize` was already ported in M5. Specs: `habit-conflict-timeline.md`, `holidays-solar-lunar.md`, `raw-record-merge-repeat.md`, `ai-schedule.md`.
- Not ported: decision-model HTTP call and usage/savings stats, keyword scoring categorizer, rule-based sentence parser, PriorityCue.

## M6 / FEAT-005 提醒通知与番茄钟服务
- 本地提醒：core/ReminderPlanner（到点计算）+ notify/ReminderScheduler（精确 / 非精确闹钟，单槽位滚动）+ ReminderReceiver（到点、开机、更新、改时间、完成/放弃/稍后）。
- 番茄钟：PomodoroService 前台服务（倒计时通知，暂停/继续/结束），状态存 DataStore，进程被杀后恢复；全局顶部倒计时胶囊、关联事项「专注中」标记。
- 设置 › 通知与提醒：权限引导、测试通知、电池优化说明。截图：android-screenshots/m6-notify/、m6-pomodoro/。
## M6 / FEAT-007 导入日程与统计
- 导入：URL 订阅、CalDAV（密码在 Keystore 加密文件）、系统日历（READ_CALENDAR 运行时权限）、.ics 文件；每个来源单独的同步周期（仅手动 / 一次性 / 15 分 … 每天），周期是向导最后一步；来源列表可立即同步、编辑、看日志、移除。前台补同步 + WorkManager（15 分钟下限，已写明）。
- 统计：任务、AI 识别、导入同步三页，Canvas 自绘图表，AI 识别可导出 CSV。设置里「导入日程」「统计」已接通。
- 所有写入走 `DataSource`/WriteGuard；真实库开关关闭时拒绝并提示，不写任何东西。
- 修复：新建分类 id 超出 Int 导致往里加任务失败。
- 截图：`android-screenshots/m6-import/`、`m6-stats/`（模拟器，演示数据）。详见 `spec/import-stats.md`。
- 未做 / 未验证：AI 决策统计；真实服务与真机系统日历；写入真实云端的导入。
## M6 / FEAT-008 平板自适应壳与今日待办小组件
- 布局三档（`shell/AdaptiveLayout.kt`，按窗口宽度，对应 Swift IOSLayoutMode）：<600dp 手机（抽屉，不变）；600–1000dp 平板收起（顶栏菜单按钮 + 抽屉，底部标签栏限宽 520dp）；≥1000dp 平板常驻侧栏（300dp）。清单页 `GridCells.Adaptive(340.dp)` 卡片网格，日历/四象限随可用空间伸展。
- 新建 / 详情 / 智能添加在 ≥600dp 用居中对话框（最大 640dp 宽），手机仍是底部弹层；设置类二级页内容限宽 720dp 居中。
- 硬件键盘（Ctrl/Meta）：N 新建、Shift+N 智能添加、F 回到清单、, 设置、R 同步、1–5 切标签（`Shortcuts`，有单测）。
- 小组件「今日待办」（Glance 1.1.1，`widget/`）：只读当前 Session 所选库（演示库 / 真实镜像）的今日未完成事项，全天在前再按时间；点按打开 MainActivity；快照变化（含同步后）自动刷新；未登录显示提示。不写入，不联网。
- 未做：悬停高亮、Tab 焦点环、拖拽到分屏窗口；搜索快捷键只切到清单页，不聚焦搜索框；小组件内不能直接勾选完成；折叠屏铰链姿态未适配。
- 验证：tablet 模拟器 2560×1600（1280×800dp）与手机模拟器；截图 `android-screenshots/m6-tablet/`、`m6-widget/`（演示数据）。
## M6 / FEAT-009 细节对齐、文档与真机安装
- 新增：清单/打卡页下拉刷新（同「立即同步」）、`enableOnBackInvokedCallback`、刘海 inset、`rememberSaveable`（搜索词、日历、统计、番茄钟输入）、完成圈等 contentDescription、清单底部留白避开 + 按钮。逐项状态见 `UI_PARITY_CHECKLIST.md`。
- 截图：`android-screenshots/m6-final/{phone,tablet}`（模拟器，演示数据；手机图用 `wm size 1080x2400` 在平板 AVD 上拍，已 `wm size reset`）。字体 1.5 倍已测并恢复 1.0。
### 汇总（M6 结束时）
- 已做：登录与只读同步、真实库打卡去重修复、领域核心移植、Room v1→v3 迁移链、新建/编辑/删除（经 WriteGuard，默认不写云端）、提醒与番茄钟前台服务、智能添加与 AI 设置、导入日程（独立同步周期）与统计、平板自适应壳、Glance 今日待办小组件。
- 开放点的结论：
  - 地图：只有 `LocationPicker` 手动输入/列表兜底，AMap 仅留接口（`LOCATION.md`），未接 SDK。
  - 图表：统计页用 Canvas 自绘，没有引入图表库。
  - Glance 范围：只读今日待办，不能在小组件内勾选。
  - 精确闹钟：声明 USE_EXACT_ALARM（13+）与 SCHEDULE_EXACT_ALARM（≤12），未授权时退回非精确闹钟；真机未验证到点误差。
  - 华为电池优化：只有设置页文字指引（`REAL_DATA_TESTING.md`），无法代码绕过。
  - APK 大小：调试包 23.2 MB；`material-icons-extended` 未裁剪，原因见检查清单 C。
  - Room：v1→v2→v3，`MIGRATIONS` 链无破坏性回退；迁移测试在模拟器 instrumented 跑。
### 未完成 / 已知问题
- 写入真实云端的回放、真实 CalDAV/订阅、真机系统日历导入均未验证。
- 日历/四象限无下拉刷新；导入向导与编辑表单输入旋转会丢。
- AI 决策统计、小组件内勾选、悬停/焦点环、折叠屏铰链未做。
- 2.0 倍字体未测；Canvas 图表与日历格子无读屏描述。
- 真实数据下的通知、闹钟、前台服务、小组件需用户在真机逐项确认（见 `REAL_DATA_TESTING.md`）。
### 新假设
- 下拉刷新只在清单和打卡页启用；刘海横屏未实测。

## M7 Account avatar and nickname
- Root cause: the sign-in only kept the id_token nickname in memory and dropped `picture`; nothing was saved, and no avatar was ever requested. After a restart the account name fell back to the literal "华为账号", so the top-bar circle drew its first character "华" on the orange gradient. The avatar spot was text only and never loaded an image.
- Fix: `AccountProfiles`/`AccountProfileClient` (network) parse id_token and call the read-only `GOpen.User.getInfo` (POST form `access_token` + `getNickName=1`, same as macOS) through `HttpTransport`; https-only avatar URLs. `ProfileStore` persists nickname + avatar URL (no tokens), cleared on sign-out. `Session.refreshProfile` runs after login, on resume when nothing is saved, the avatar is missing, or the last lookup is over 24 h old; failures are silent. This also repairs accounts upgraded from older builds without a new login.
- Display: reusable `AccountAvatar` (circle, thin outline, OkHttp download + sampled `BitmapFactory` decode, memory + `cacheDir/avatars/<sha256(url)>` cache, cleared on sign-out; no new library). Fallback is the nickname's first character on orange, "便" if there is no account info. Used in the top bar (all tabs, tablet) and the settings account card. The drawer has no avatar.
- Tests: network `AccountProfilesTest` (MockWebServer), app `AvatarTest` (cache key, https rule, sample size, initial, refresh rule, persist/clear). Screenshots in `android-screenshots/m7-avatar/` (debug demo with a made-up local picture vs. fallback).

## M7b 头像真机根因（Android）

- 根因：`AvatarCache.download` 用 `BufferedSource.readByteArray(limit)` 做“最多读 limit 字节”。okio 里同名成员函数要求恰好读满 limit 字节，扩展函数被成员遮蔽，于是任何小于 4MB 的图片都抛 `EOFException`，被 `catch` 吞掉，头像永远回退为文字。
- 真机证据（脱敏日志 tag `BiandanAvatar`）：头像域名 HTTP 200、`image/jpeg`、约 5.6KB 无重定向，随后 `image failed EOFException`。getInfo 与 https 头像地址都正常，不是接口、令牌或节流问题。
- 修复：改为 `AvatarCache.readUpTo` 手动循环读取；修复后日志为 `bytes=5623 decoded=162x162`。
- 新增：仅 Debug 的脱敏诊断（`AvatarDiag`：阶段、状态码、JSON 键名、scheme+host、字节数、位图尺寸），失败写入诊断页“最近错误”；`refreshProfile` 不再吞异常。
- 测试：readUpTo 回归、AvatarDiag 脱敏、http 头像被丢弃且日志无昵称/令牌/路径。

## M7 一次只能进行一个番茄钟（与 iOS FEAT-001 同规则）
- 纯函数 `PomodoroStartGuard.decide(session, nowMillis, targetItemId)`（core/Pomodoro.kt）：无会话 → Start；进行中/暂停中的就是该项 → ShowCurrent（打开控制面板）；其他（别的事项、自由专注）→ Blocked(title, remaining, paused)。
- `AppState.startFocus` 是唯一启动入口并内置守卫，返回判定结果；被拦截时 `buzz()` 一次并弹出 `PomodoroBlockedDialog`（标题「无法开始番茄钟」，按钮「查看当前番茄钟」「取消」，暂停中显示「已暂停」）。不提供「结束并开始新的」。
- 全部启动入口（`git grep startFocus`）：快捷操作面板 15/25/45/60（QuickActions.kt）、详情页「专注 25 分钟」（Sheets.kt）、番茄钟页「开始专注」（FocusPages.kt，自由专注）。前台服务/通知只暂停与结束，没有启动入口。
- 测试：PomodoroTest 新增 6 条（无会话、进行中同项、暂停中同项、进行中别项、暂停中别项、自由专注、番茄钟页无关联开始、文案）。全量 477 个测试 0 失败。
- 模拟器（emulator-5554，演示数据）截图：`android-screenshots/m7-single-pomodoro/01-blocked-other-item.png`、`02-same-item-opens-panel.png`。

## M8 对齐 iOS/iPadOS 今天的改进（模拟器验证）
- 清单卡片行内图标：改期、分类、收藏、象限、番茄钟、删除、更多（对应 iOS 7 图标）。番茄钟只对待办中的事项显示；没有计时时点开选 15/25/45/60，就是该项时点一下打开控制面板，别的事项走守卫。删除前留 4dp 间隙并走现有确认对话框（重复待办选范围）。放不下时按 象限→改期→分类→收藏→番茄钟 收进「更多」，删除和更多不收（`InlineActions.layout`，有单测）。
- 启动提示贴在被启动的卡片下沿内侧（橙色描边），卡片不在屏幕上或番茄钟页/详情页启动时落到底部横幅，不再放顶部。
- 番茄钟页：新增「关联事项」行与选择器（今天 / 近 7 天 / 当前视图 / 日历所选 / 全部待办 + 标题搜索，按开始日期分组；可选自由专注）。开始走同一个守卫，成功后清除预选。
- 新建待办默认日期：在日历页取日历所选日，其余页取今天（`AppState.newTaskDate`）。
- 可拖动「+」：拖动超过触摸阈值才算拖动，松手吸附左/右边，垂直位置以相对比例保存（`FabPlacement`，SharedPreferences `biandan_ui`），设置 → 外观与显示 →「恢复「+」默认位置」。无障碍动作「移到左侧/右侧」。纯函数 `FabArea` 有单测。
- 删除确认：Android 本来就有（单条确认、重复待办选范围），无需改动。
- 未做：平板全屏设置（左分区右详情）、日历月/年视图里「+」避让日面板、智能添加单条兜底的默认日期、新建/详情的「完成目标」字段对照、番茄钟控制面板与番茄钟页的视觉改版（iOS 的大圆环 + 今日记录卡片等，本页已有圆环与今日统计）。
- 截图：`android-screenshots/m8-ios-parity/`。
