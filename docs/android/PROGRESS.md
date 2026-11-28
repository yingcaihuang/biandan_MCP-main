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
