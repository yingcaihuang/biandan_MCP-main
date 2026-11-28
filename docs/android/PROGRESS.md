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

## Summary
### Done
M0 scaffold, M1 theme/shell, M2 core + golden tests, M3 Room/demo data/screens, M4 research docs + fakes.
### Unfinished
- Real login and sync (no HTTP client, Keystore storage, WorkManager, outbox replay); `RawRecord.normalize`, `AttributeMatch`, `RenewalStatus`.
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
