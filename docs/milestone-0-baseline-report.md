# SpeechBridge — Stage 1, Milestone 0 Baseline Report

Date: 2026-11-09  
Scope: baseline inspection only; no implementation work authorized  
Repository: `C:\Users\evara\AndroidStudioProjects\SpeechPractice`

## 1. Repository revision and environment

- Branch: `main`
- Commit: `e9034bac133a18b368827dcaddd2dab75161378a`
- Commit subject: `Complete SpeechBridge application, visual redesign, and research documentation`
- Commit date: 2026-11-09 01:23:48 +05:30
- Remote tracking: `main...origin/main`
- Host: Windows 11 x64 (PowerShell)
- JDK: OpenJDK 21.0.6, Android Studio bundled JBR
- Gradle wrapper: Gradle 8.11.1
- Android SDK: API 35 platform and build tools 35.0.0/35.0.1 installed
- Android Gradle Plugin: 8.9.2
- Java source/target compatibility: 11

The project is a single Android `:app` module plus a standalone portable C++17 firmware-core CMake project. The Android module uses compile/target SDK 35 and min SDK 26. Dependency versions are defined in `gradle/libs.versions.toml`.

## 2. Worktree status

The worktree was clean before validation and remained clean afterward:

- Unstaged changes: none
- Staged changes: none
- Untracked files: none
- Git history changed: no

Gradle generated or refreshed ignored files under `build/` and `app/build/`; these are build outputs, not source or tracked changes.

## 3. Build results and exact commands

### JVM unit tests

Authoritative fresh run (run sequentially to avoid concurrent Gradle writes):

```powershell
.\gradlew.bat :app:testDebugUnitTest --rerun-tasks --no-daemon --console=plain
```

Result: **PASS**. The task completed successfully.

Normal project command documented in `README.md`:

```powershell
.\gradlew.bat testDebugUnitTest
```

### Android application

```powershell
.\gradlew.bat :app:assembleDebug --rerun-tasks --no-daemon --console=plain
```

Result: **PASS**. A debug APK was produced at `app/build/outputs/apk/debug/app-debug.apk`.

The build reports that native libraries from dependencies cannot be symbol-stripped and are therefore packaged as-is (`libface_detector_v2_jni.so`, `libimage_processing_util_jni.so`, `libsurface_util_jni.so`, and `libvosk.so`). This is a packaging warning, not a build failure.

### Instrumentation tests

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest --no-daemon --console=plain
```

Result: **UNAVAILABLE**. The test APKs build, but the task fails with `DeviceException: No connected devices!`.

Available device configuration:

- AVD: `Pixel`
- Image: Google Play, Android 10/API 29, x86
- AVD path: `C:\Users\evara\.android\avd\Pixel.avd`
- Current connected devices: none

The existing instrumentation source contains one test class, `ExampleInstrumentedTest`; no instrumentation result can be treated as current because no device/emulator executed it.

### Portable firmware target

The repository defines the following documented commands:

```powershell
cmake -S firmware -B firmware/build
cmake --build firmware/build
ctest --test-dir firmware/build --output-on-failure
```

Result: **UNAVAILABLE** in this environment. `cmake`, `ctest`, `g++`, and `cl` are not available on PATH. No firmware build was attempted through a substitute compiler, and no board-specific ESP32-S3 toolchain or hardware is present.

## 4. Fresh test results

The fresh JVM run executed the current source at the commit above:

| Test scope | Test classes | Passed | Failed | Skipped | Unavailable |
|---|---:|---:|---:|---:|---:|
| `:app:testDebugUnitTest` | 20 | 77 | 0 | 0 | 0 |

The result XML files were regenerated at `app/build/test-results/testDebugUnitTest/` during this baseline run. No JVM test failures were observed.

Instrumentation tests: 0 executed, 0 passed, 0 failed, 0 skipped; unavailable because no connected device was present.

Firmware CTest: 0 executed; unavailable because the native build tools are absent.

## 5. Existing data stores and preservation requirements

No SQLite/Room database or migration was found. The application persists user/application state primarily in Android app-private `SharedPreferences` files:

- `speechbridge_onboarding` — onboarding completion state.
- `speechbridge_course_progress` — course progress and related practice state.
- `speech_practice_reviews` — review history.
- `speechbridge_practice_baselines` — practice baselines.
- `speechbridge_calibration_profiles` — calibration profiles and participant association.
- `speechbridge_research_sessions` — research-session records.

The Vosk model manager stores a downloaded model under the app's internal files directory and uses the app cache directory for the downloaded ZIP/staging material. The cache is disposable; the internal model files should not be deleted during baseline or future migration work without an explicit decision.

The manifest has `android:allowBackup="true"`, with backup-rule files currently containing only the template/default structure and no explicit include/exclude policy. Existing device data must therefore be treated as sensitive and preserved by avoiding uninstall, clear-data operations, preference deletion, migration, or schema/key changes without a separately approved data-preservation plan. Research exports may contain sensitive metadata and should be handled as private user data.

No raw audio/video persistence was identified in the application data-store scan; the documented research export is metadata/summary-oriented. This does not remove the need to preserve any user-created exported files outside the app sandbox.

## 6. Existing reports and revision correspondence

Generated Gradle test reports and XML results exist under `app/build/reports/tests/testDebugUnitTest/` and `app/build/test-results/testDebugUnitTest/`. They are build outputs, not tracked repository artifacts. The fresh reports were produced by the current baseline run and therefore correspond to commit `e9034bac133a18b368827dcaddd2dab75161378a` for this inspection.

Older generated reports had timestamps predating the current commit and did not contain a Git revision identifier. They must not be used as evidence for the current source revision. The report set used for the counts in this document is the freshly regenerated set only.

## 7. Known limitations and blockers

- Instrumentation execution is blocked until the `Pixel` AVD is started or a physical/emulated Android device is connected.
- Firmware compilation and CTest execution are blocked until CMake, CTest, and a C++17 compiler are installed and available. This baseline does not authorize installing hardware toolchains or purchasing hardware.
- The Android build was validated as a debug build only; release packaging/signing was not requested or performed.
- The baseline validates software tests and buildability, not camera/microphone behavior, BLE behavior with a wearable, sensor quality, clinical validity, or hardware integration.
- Build outputs are generated locally and are not revision-pinned artifacts; future reports should continue to record the Git commit explicitly.

## 8. Recommended safe starting point for Milestone 1

Do not begin Milestone 1 implementation until explicit approval is provided. Once approved, the safest starting point is a narrowly scoped, software-only task selected from the authorized plan, preceded by:

1. Reconfirming the Git revision and clean-worktree baseline.
2. Preserving the listed preference stores and internal model files; do not uninstall, clear app data, or alter existing keys.
3. Running the JVM suite before and after the single milestone change.
4. Starting the existing `Pixel` AVD (or attaching an approved device) before claiming instrumentation coverage.
5. Separately provisioning a non-hardware CMake/C++ test environment if firmware validation is required, without flashing or connecting hardware.

This report records Milestone 0 only. No Milestone 1 implementation, dependency change, configuration change, database operation, source edit, test edit, cleanup, or Git-history operation was performed.
