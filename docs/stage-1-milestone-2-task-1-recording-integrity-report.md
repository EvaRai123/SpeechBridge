# SpeechBridge — Stage 1, Milestone 2, Task 1
## Recording Integrity Implementation Report (G-01)

Status: **Implemented and verified with the JVM suite and debug build. Android-device verification remains outstanding.**

Scope: M2-T1 only — failed, interrupted, cancelled, route-invalid, and otherwise unsuccessful microphone captures must not produce successful-looking acoustic measurements.

No M2-T2, M2-T3, M2-T4, or later milestone work was started.

## 1. Root cause

**Verified before implementation.** `AudioCaptureManager.captureLoop` called `onError` for repeated read errors, route failure, or an unexpected exception, but its `finally` block always posted `onStopped` with the PCM accumulated before the failure.

**Verified before implementation.** `PcmPracticePipeline.onStopped` set `running` false, reconstructed all buffered PCM, analysed it, and posted `onAudioCaptured` and `onStopped` without knowing whether the capture had previously failed.

**Resulting risk.** A failed or interrupted capture containing some buffered samples could generate a non-`INVALID` `AudioMeasurementResult`. Activity listeners could then display or persist data that appeared to be a successful acoustic measurement. A later stopped callback could also arrive after an error callback and overwrite the failure path.

## 2. Before-and-after callback/state flow

### Before

```text
AudioRecord read error / route failure / exception
        |
        +--> listener.onError(...)
        |
        +--> finally: listener.onStopped(AudioCaptureResult)
                         |
                         +--> pipeline analyses buffered PCM
                         +--> pipeline posts onAudioCaptured/onStopped(measurement)
                         +--> activity may accept available acoustic features
```

### After

```text
capture starts: ACTIVE
        |
        +--> first terminal event wins exactly once:
        |      COMPLETED / FAILED / CANCELLED / ROUTE_FAILED
        |
        +--> failure/route error:
        |      post onError once
        |      later onStopped carries non-COMPLETED outcome
        |      pipeline ignores it and performs no analysis callback
        |
        +--> normal stop:
               outcome becomes COMPLETED
               pipeline analyses buffered PCM once
               pipeline posts the existing success callbacks

Any duplicate or late terminal callback is ignored by the pipeline gate.
```

## 3. Repository revision and initial worktree

The required pre-change check recorded:

```text
Branch: main
Commit: e9034bac133a18b368827dcaddd2dab75161378a
Status: ## main...origin/main
```

Pre-existing untracked documentation was preserved:

```text
docs/milestone-0-baseline-report.md
docs/stage-1-milestone-1-research-methodology-and-architecture.md
docs/stage-1-milestone-2-recording-integrity-and-calibration-audit.md
```

There were no staged or modified tracked files before implementation.

## 4. Terminal outcome design

**Implemented.** `AudioCaptureManager` now owns an atomic terminal state with these outcomes:

- `ACTIVE` — capture has not reached a terminal outcome.
- `COMPLETED` — the capture loop ended through the normal stop path.
- `FAILED` — a repeated read error or unexpected exception occurred.
- `CANCELLED` — release interrupted the capture.
- `ROUTE_FAILED` — the required external route was unavailable or subsequently lost.

The state uses compare-and-set semantics. Only the first terminal transition succeeds. Error reporting is coupled to that transition, so duplicate route/error notifications do not create multiple authoritative terminal events.

`AudioCaptureResult` now carries the terminal outcome. Existing sample rate, mono PCM16 configuration, route information, sample counts, duration, and read-error reporting are preserved unchanged.

`PcmPracticePipeline` resets a one-shot terminal callback gate for each start. The first error or stop callback claims that gate. It analyses PCM only when the result outcome is `COMPLETED`; all other outcomes return without posting `onAudioCaptured` or `onStopped(measurement)`. A pure `isSuccessfulCapture` predicate makes this invariant JVM-testable.

Existing cleanup remains in place: `AudioRecord.stop`, routing-listener removal, recorder release, worker shutdown, global capture release, and Vosk closure continue through the existing lifecycle.

## 5. Exact files changed

### Production files

- `app/src/main/java/com/example/speechpractice/AudioCaptureManager.java`
  - Added terminal outcome/state types.
  - Added exactly-once terminal transitions for normal completion, failure, cancellation, and route failure.
  - Added the outcome to `AudioCaptureResult`.
  - Preserved the existing recording configuration and cleanup path.

- `app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java`
  - Added one-shot terminal callback handling.
  - Added the successful-capture eligibility predicate.
  - Prevented non-completed results from entering Vosk finalisation, PCM analysis, audio-captured callbacks, or measurement callbacks.
  - Preserved existing transcription, PCM buffering, calibration input, and feature algorithms for successful captures.

### Test file

- `app/src/test/java/com/example/speechpractice/AudioCaptureTerminalStateTest.java`
  - Added pure JVM tests for terminal precedence, exactly-once transitions, failed buffered/empty captures, repeated read errors, route failure, release cancellation, late callbacks, and normal completion eligibility.

### Activities

`LessonActivity.java` and `PracticeExerciseActivity.java` were inspected but not modified. Their existing error paths remain responsible for unavailable/error presentation; the pipeline now guarantees that their success callbacks are not invoked for failed terminal outcomes.

## 6. Tests added and results

The focused test class contains 9 passing tests:

- Buffered PCM after failure is not eligible for analysis.
- Empty capture after failure is not eligible for analysis.
- Repeated read errors are not eligible for analysis.
- External route failure is not eligible for analysis.
- Normal successful stop is eligible for analysis.
- Failed capture remains authoritative when stopped arrives.
- Route failure remains authoritative against late callbacks.
- Normal stop completes exactly once.
- Release during capture cannot become successful.

These are JVM tests of the terminal state and eligibility rules. They do not establish real `AudioRecord`, Android lifecycle, microphone routing, or acoustic behavior.

## 7. Full existing JVM suite

Exact command executed:

```text
.\gradlew.bat :app:testDebugUnitTest --rerun-tasks --no-daemon --console=plain
```

Final result:

```text
BUILD SUCCESSFUL in 29s
20 actionable tasks: 20 executed
```

The generated XML reports contain 21 test suites and the following aggregate result:

```text
Tests: 86
Passed: 86
Failed: 0
Errors: 0
Skipped: 0
Unavailable: 0
```

The suite includes the new 9-test terminal-state class and all previously discovered JVM test classes. No test was disabled or skipped by this change.

## 8. Debug build

Exact command executed:

```text
.\gradlew.bat :app:assembleDebug --rerun-tasks --no-daemon --console=plain
```

Final result:

```text
BUILD SUCCESSFUL in 33s
33 actionable tasks: 33 executed
```

The build emitted the existing native-library packaging notice that the following libraries could not be stripped and were packaged as-is:

```text
libface_detector_v2_jni.so
libimage_processing_util_jni.so
libsurface_util_jni.so
libvosk.so
```

This notice did not fail the build and was not caused by M2-T1.

## 9. Regression analysis

Preserved behavior:

- 16 kHz mono PCM16 `AudioRecord` configuration.
- Existing permission handling and one-capture ownership guard.
- Existing route selection and verification behavior.
- Existing PCM buffering and Vosk sequencing for successful captures.
- Existing acoustic feature algorithms and calibration inputs.
- Existing cleanup and resource-release behavior.
- Existing unavailable-versus-zero measurement contract.
- Existing activity UI and persistence code.

Changed behavior:

- Failure, cancellation, release interruption, route failure, repeated read errors, and unexpected exceptions are no longer eligible for acoustic analysis.
- Duplicate or late terminal callbacks cannot replace an established terminal outcome.
- `onAudioCaptured` and successful `onStopped(measurement)` callbacks occur only for a normal completed capture.

Known verification boundary: the JVM suite verifies the state rules and pure eligibility predicate, but cannot prove callback ordering under Android `AudioRecord`, route changes, permission transitions, activity lifecycle events, or real microphone failures.

## 10. Data preservation and compatibility confirmation

No SharedPreferences key or stored value was modified. No application data was cleared. No calibration profile was read for modification, migrated, overwritten, or deleted. The Vosk model was not modified. No database, export, session, or user-data file was changed.

The implementation adds only an in-memory terminal outcome to the capture result and does not introduce persistence, dependencies, migrations, or schema changes.

## 11. Remaining Android-device verification

The following remains outstanding and must be verified on an Android device or emulator before claiming full recording-integrity validation:

- Permission denial and grant behavior.
- Normal stop callback ordering.
- Release/activity destruction during capture.
- Actual repeated `AudioRecord.read` errors.
- External microphone route unavailable and route loss during capture.
- Unexpected `AudioRecord` initialization/read exceptions.
- Duplicate/late callback behavior under Android handler and executor scheduling.
- Confirmation that failed captures produce no available acoustic feature records in the real application flow.
- Confirmation that a normal successful capture still displays and persists its existing results.

No physical microphone or controlled acoustic verification was performed. JVM results must not be interpreted as real microphone verification.

## 12. Final implementation boundary

M2-T1 is complete at the source and JVM/build verification level. M2-T2, M2-T3, M2-T4, calibration changes, persistence changes, UI redesign, hardware work, and later milestones were not started.

The implementation is awaiting review and any separately authorised Android-device verification or follow-on milestone work.
