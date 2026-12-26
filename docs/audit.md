# Phase 0 audit

Date: 2026-12-26  
Repository: `C:\Users\evara\AndroidStudioProjects\SpeechPractice`  
Baseline commit: `e9034bac133a18b368827dcaddd2dab75161378a` (`Complete SpeechBridge application, visual redesign, and research documentation`)

## Scope and worktree state

This is a Phase 0 inspection only. No application source, test source, resources, build configuration, or existing documentation was changed as part of this audit. The worktree was already modified before the audit:

- Staged modifications: `AudioCaptureManager.java`, `PcmPracticePipeline.java`, `LessonActivity.java`, three practice layouts, and `CameraMeasurementBufferTest.java`.
- Staged additions: `AudioCaptureTerminalStateTest.java` and several existing milestone documents.
- Unstaged modifications: `PracticeActivity.java`, `PracticeExerciseActivity.java`, and their related layouts.
- Untracked files: `LiveRecordingFeedback.java` and `LiveRecordingFeedbackTest.java`.

The results below describe the current worktree, not a clean checkout of the baseline commit. Existing user changes were preserved.

## Commands and results

### Android unit tests

Command:

```powershell
.\gradlew.bat :app:testDebugUnitTest --rerun-tasks --no-daemon --console=plain
```

Result: **PASS**. 22 test classes ran, with 96 test cases passed, 0 failed, 0 errored, and 0 skipped. The compiler emitted deprecation notes for some source files. Gradle also generated its standard incubating problems report.

### Debug application build

Command:

```powershell
.\gradlew.bat :app:assembleDebug --rerun-tasks --no-daemon --console=plain
```

Result: **PASS**. The debug APK was produced at `app/build/outputs/apk/debug/app-debug.apk`. The packaging task warned that native libraries from ML Kit and Vosk could not be symbol-stripped and were packaged as-is: `libface_detector_v2_jni.so`, `libimage_processing_util_jni.so`, `libsurface_util_jni.so`, and `libvosk.so`.

### Android Lint

Command:

```powershell
.\gradlew.bat :app:lintDebug --no-daemon --console=plain
```

Result: **FAIL**: 6 errors and 546 warnings.

Errors:

1. `WearableBleManager.java:256` and `:576`: Bluetooth permission is not explicitly checked or handled before `requestMtu` / GATT operations (`MissingPermission`).
2. `WearableBleManager.java:378` and `:515`: `BluetoothGatt.GATT_SUCCESS` is compared where lint expects `BluetoothStatusCodes` constants (`WrongConstant`).
3. `CameraMeasurementProvider.java:152`: `ImageProxy.getImage()` uses CameraX's experimental API without the required opt-in annotation.
4. `AndroidManifest.xml:7`: `CAMERA` permission has no matching optional camera `<uses-feature>` declaration (`PermissionImpliesUnsupportedChromeOsHardware`).

Warnings that matter for later phases include many locale-sensitive `toLowerCase` calls, API-level annotations in layouts and audio-device code, accessibility-heading attributes below their supported API level, hard-coded UI strings, oversized vector drawables, dependency-update notices, a pluralization candidate, and the native-library strip warnings noted above. The full generated report is at `app/build/reports/lint-results-debug.html`.

### Firmware packet-codec test

The repository documents these commands:

```powershell
cmake -S firmware -B firmware/build
cmake --build firmware/build
ctest --test-dir firmware/build --output-on-failure
```

They were not executable in this environment: `cmake`, `ctest`, `g++`, `clang++`, and `cl` were all unavailable on `PATH`. Therefore no firmware test was run and no pass/fail result is claimed. The test source exists at `firmware/tests/PacketCodecTest.cpp`, and the CMake target is defined in `firmware/CMakeLists.txt`.

Instrumentation tests were not run because no connected Android device or emulator was available. The source currently contains only the template `ExampleInstrumentedTest` under `app/src/androidTest`.

## Advertised feature status

Status meanings: **works end to end** means the repository contains a connected application path with passing software tests; **works only in tests** means there is no demonstrated user-facing path; **partly connected** means some path or UI exists but a required dependency, hardware, or validation step is missing; **planned** means the repository describes it as future work.

| Advertised feature | Status | Evidence and limitation |
| --- | --- | --- |
| Guided lessons and curriculum | works end to end (software scope) | `LessonCatalog.java`, activity navigation, and `LessonCatalogTest.java` cover 9 areas and 60 lessons. Real-user usability was not tested. |
| Microphone practice capture | partly connected | `PracticeExerciseActivity.java`, `AudioCaptureManager.java`, and `PcmPracticePipeline.java` connect capture to analysis and local saving; no device run was available, and current worktree changes are part of this result. |
| Audio quality and acoustic measurements | works only in tests | `AudioMeasurementEngine.java` is exercised by unit tests, but the audit found no real-phone measurement evidence or validation against external audio analysis. |
| On-device Vosk transcription | partly connected | `VoskModelManager.java` and `VoskPcmTranscriber.java` exist and the UI offers model download, but no model-download or transcription run was demonstrated in this audit. |
| Camera mouth-movement proxies | partly connected | `LessonActivity.java`, `CameraMeasurementProvider.java`, `CameraMouthGeometry.java`, and camera tests provide a software path; no camera execution was observed, and lint reports an experimental API error. |
| Personal baselines and comparisons | partly connected | `PracticeBaselineStore.java`, `BaselineIntegrationService.java`, and related tests exist; real saved attempts across app restart and configuration matching were not demonstrated. |
| Research workspace and CSV export | partly connected | `ResearchWorkspaceActivity.java`, `ResearchSessionStore.java`, and `CsvResearchExporter.java` are present and tested for basic behavior; no end-to-end export from a device session was run. |
| BLE wearable client | partly connected | `WearableBleManager.java` and packet/sequence classes implement Android-side protocol foundations; no wearable was connected, lint has four BLE errors, and hardware behavior is unverified. |
| Accelerometer and sEMG processing | works only in tests | `AccelerometerProcessor.java` and `SemgProcessor.java` provide processing code and synthetic tests, but README and source state that no external sensor hardware is connected. |
| Portable firmware packet codec | works only in tests | `firmware/CMakeLists.txt` and `firmware/tests/PacketCodecTest.cpp` define a host test, but native tools were unavailable so it did not run here. |
| Persistence of practice/research state | partly connected | `ReviewStore.java`, `PracticeBaselineStore.java`, `ResearchSessionStore.java`, and preference-backed code exist; restart behavior was not tested on a device. |
| Accessibility and real-phone interaction | planned / unverified | Layouts and content descriptions exist in places, but no TalkBack, large-font, contrast, touch-target, or motor-accessibility test was performed. |
| Clinical, intelligibility, recovery, or hardware validation | planned | README and docs explicitly state that these claims are not established; this audit collected no human or clinical evidence. |

## Five largest Java classes

Line counts were measured across Java source outside build directories.

| Class | Lines | Mixed responsibilities |
| --- | ---: | --- |
| `LessonActivity.java` | 1,093 | Lesson rendering and navigation, microphone recording, camera permission/lifecycle, camera measurement buffering, audio-route reporting, measurement display, and persistence. |
| `WearableBleManager.java` | 585 | BLE scanning, permission-sensitive connection lifecycle, GATT service discovery, notification setup, control writes, packet decoding, sequence tracking, reconnection, and user-facing error reporting. |
| `CourseProgressStore.java` | 528 | Preference serialization, course-progress migration/compatibility, lesson completion, recommendations, and formatting/normalization. |
| `ResearchWorkspaceActivity.java` | 511 | Research UI, condition selection, session history rendering, channel status, export initiation, and user-facing limitations. |
| `PracticeExerciseActivity.java` | 500 | Exercise UI, recording state, PCM pipeline callbacks, measurement presentation, baseline saving, research-session creation, and error messaging. |

The size itself is not proof that refactoring is required; the responsibility mixing is the reason these classes are candidates for later, separately approved extractions.

## Highest-value findings for Phase 1 planning

1. The clean commit is not the current source state, so future phase baselines must record both commit and worktree status.
2. Lint currently fails on BLE permission/status handling, camera experimental API use, and the camera manifest feature declaration.
3. Unit coverage is healthy for the tested models and algorithms, but there is no device execution evidence for the main record-to-review path.
4. Firmware validation is blocked by missing host build tools, not by a test failure.
5. The project has many connected-looking surfaces; the most important next audit is whether one microphone attempt truly flows through quality checking, measurement, persistence, baseline comparison, display, and export without dropping configuration or unavailable values.

## Phase estimates and risk

These are planning estimates, not commitments or implementation authorization.

| Phase | Estimate | Main risk |
| --- | --- | --- |
| Phase 1: measurement correctness | 1–3 focused sessions | Changing algorithms can invalidate stored values and make synthetic tests look better without matching real recordings. |
| Phase 2: recording reliability | 2–4 focused sessions plus device time | Android lifecycle, permissions, and late callbacks require real-device evidence. |
| Phase 3: personal baselines | 2–4 focused sessions | Existing preference data and missing configuration IDs can cause silent misclassification. |
| Phase 4: storage/export | 1–3 focused sessions | Data migration, backup behavior, and CSV safety affect user data and are easy to regress. |
| Phase 5: structure/readability | 3–6 focused sessions | Large UI extractions can change behavior while still passing JVM tests. |
| Phase 6: accessibility/UX | 2–4 focused sessions plus real-phone review | Code inspection cannot verify TalkBack, touch comfort, contrast, or large-font behavior. |
| Phase 7: camera/sensors/BLE audit | 2–5 focused sessions, hardware-dependent | Optional hardware paths may appear functional without a real sensor or robust permissions. |
| Phase 8: validation evidence | 2–5 focused sessions plus data collection | Synthetic signals and Praat comparisons do not establish clinical usefulness. |
| Phase 9: tests/automation | 1–3 focused sessions | CI toolchain pinning and emulator availability can diverge from the local setup. |
| Phase 10: repository/docs | 1–3 focused sessions | Documentation can overstate behavior unless every claim is traced back to code or evidence. |

