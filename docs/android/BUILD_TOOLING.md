# Android build tooling (M0)

## Verdict
Gradle (Kotlin DSL) + AGP is the primary build. Kotlin CLI 0.14.1 is auxiliary only.

## Kotlin CLI evaluation (commands actually run, in /tmp/kcli, outside the repo)
- `kotlin new /tmp/kcli/probe --target-platform=android --target-platform=desktop --no-git --no-ai --project-id=ai.racore.probe` -> "Project successfully generated" (modules androidApp, desktopApp, shared; `project.yaml`, `module.yaml`, Compose Multiplatform template).
- `./kotlin build` in the probe -> "Build successful" (shared jvm+android, desktopApp, androidApp compiled). It downloaded its own Gradle 9.8.0, build-tools 37, platform 37, cmdline-tools and JDK 25 into `~/Library/Caches/JetBrains/Kotlin` and also added `build-tools;37.0.0`, `platforms;android-37.0` and a `package.xml` for cmdline-tools in `~/Library/Android/sdk`.
- `kotlin show --help` lists modules/settings/dependencies/tasks/checks/commands.
- Not evaluated: Room/KSP support. The generated templates contain no KSP or Room dependency, and I did not try to add one. This is the main reason to keep Gradle for the app. Template is Compose Multiplatform, not the module layout planned here (core / data / ui-theme / app).

## Gradle setup that works
- JDK: `brew install openjdk@21` (21.0.13.1), no sudo. The system java wrapper link needs sudo and is not used; `scripts/env.sh` sets JAVA_HOME.
- SDK: command-line tools zip from dl.google.com unpacked to `~/Library/Android/sdk/cmdline-tools/latest`; installed platform-tools 37.0.3, build-tools 35.0.0, platforms;android-35, emulator 37.3.10, system-images;android-35;google_apis;arm64-v8a. AVD `biandan_phone` (pixel_8).
- Wrapper: Gradle 8.14.3 (generated with brew `gradle` 9.9.2 from a scratch dir; running `gradle wrapper` inside the project failed because the project config did not load under 9.9.2).
- Versions: AGP 8.13.2, Kotlin 2.2.21, KSP 2.3.14, Compose BOM 2025.10.01, Room 2.8.5. compileSdk/targetSdk 35, minSdk 26.
- Pin note: Compose BOM 2026.11.01 pulled `androidx.core:core:1.19.0`, which needs AGP 9.1+ and compileSdk 37, so the BOM was pinned to 2025.10.01. Moving to AGP 9 is a later option.
- JVM target 21 for both Java and Kotlin (mixed 17/21 failed with "Inconsistent JVM Target").

## Commands
`scripts/build.sh`, `scripts/test.sh`, `scripts/run-emulator.sh [avd]`, `scripts/screenshot.sh out.png`; all source `scripts/env.sh`.
