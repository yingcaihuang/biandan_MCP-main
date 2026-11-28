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
