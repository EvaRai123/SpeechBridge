# SpeechBridge — M2-T1 Session-Isolation Implementation Report

## 1. Objective and confirmed race

M2-T1 corrects the confirmed release/restart session-isolation race in microphone capture.

Before this correction, `AudioCaptureManager.release()` cleared shared recorder and worker fields, called `shutdownNow()`, and reset global microphone ownership without waiting for the old worker to finish. A new recording could then replace `terminalState`, `recorder`, `worker`, route metadata, and `routingListener` while the old worker still executed its `finally` block. The old worker could consequently release the new recorder or worker, reset global ownership, modify the new terminal state, interfere with route callbacks, or deliver stale PCM and terminal callbacks to the reused pipeline.

## 2. Final architecture and session ownership model

`AudioCaptureManager` now creates a `CaptureSession` for every accepted start. Each session owns:

- A monotonically generated session identity.
- Its `AudioRecord` instance.
- Its `ExecutorService` worker.
- Its `TerminalState`.
- Its stop and release flags.
- Its route metadata and route-failure flag.
- Its routing listener.
- Its callback target.

The manager retains only an `activeSession` reference for controlling the current session. Capture-loop code receives the complete session object and uses session-owned fields rather than replaceable manager-level recorder, worker, terminal, route, or stop fields.

Global microphone ownership is represented by the production `CaptureOwnership` identity registry. A session can release global ownership only if it is still the registered owner. A delayed A cleanup therefore cannot clear B's ownership.

The old session's cleanup uses its own recorder, worker, and route listener. It cannot release B's resources because B's resources are not stored in A's session object.

Resource cleanup now uses a synchronized `ResourceHandoff<T>` for each recorder, worker, and routing listener. A cleanup caller atomically takes the resource before releasing or shutting it down; a second cleanup caller receives null and cannot perform a duplicate release. The route listener is removed from the exact session recorder by the caller that takes the listener resource, including release-before-worker-start and release-during-startup paths.

## 3. Stale callback rejection

`AudioCaptureManager.Listener` callbacks now carry the manager session ID. `PcmPracticePipeline` creates a `CaptureContext` for each pipeline start. The context owns:

- The pipeline generation.
- The session's PCM buffer.
- The session's calibration window and calibration count.
- The session's Vosk transcriber reference.
- The terminal callback gate.
- The manager session ID binding and active state.

The pipeline accepts a callback only when:

1. Its context is still the current pipeline context.
2. The callback session ID matches the context's bound manager session ID.
3. The context is active and has not already claimed a terminal callback, where applicable.

All samples, started events, stopped events, errors, route notifications, input-level notifications, partial transcripts, final transcripts, audio-captured notifications, and measurement callbacks are tied to the context. A delayed A callback is therefore rejected after B becomes current.

## 4. Cleanup and global ownership protection

`stop()` obtains the current active session under the manager lock and signals only that session's stop flag and recorder.

`release()` detaches the current session under the manager lock, marks only that session cancelled, stops only its recorder, releases only its resources, and releases global ownership using identity comparison. It does not wait for or manipulate a future session.

The old worker's `finally` block removes its own routing listener, stops and releases its own recorder, shuts down its own worker, clears `activeSession` only if it is still the active session, and releases global ownership only if it is still the global owner. It cannot affect B's resources or ownership.

If release happens before the worker snapshots its recorder, the worker observes a null recorder, retains the already-established `CANCELLED` outcome, and safely reaches cleanup without dereferencing the recorder. It cannot publish a successful result.

The session's Vosk operations are serialized by a per-context lock. `accept()`, `finish()`, and `close()` cannot execute concurrently for the same session. A released context is inactive before its transcriber is closed, and a new context has its own callback and transcriber ownership.

Normal completion remains `COMPLETED`. Read errors and unexpected exceptions remain `FAILED`. Release remains `CANCELLED`. External-route failures remain `ROUTE_FAILED`.

## 5. Modified and added files

### Modified production files

- `app/src/main/java/com/example/speechpractice/AudioCaptureManager.java`
  - Introduced `CaptureSession` and `CaptureOwnership`.
  - Made recorder, worker, terminal, route, stop, release, and callback state session-owned.
  - Added session IDs to manager callbacks.
  - Added identity-safe cleanup and ownership release.
  - Preserved 16 kHz mono PCM16 configuration, permissions, routing, terminal outcomes, and cleanup behavior.

- `app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java`
  - Introduced `CaptureContext` for per-start PCM, calibration, Vosk, and terminal state.
  - Added session-bound callback wrappers and stale callback rejection.
  - Preserved existing measurement algorithms, Vosk sequencing, and listener-facing API.

### Modified test file

- `app/src/test/java/com/example/speechpractice/AudioCaptureTerminalStateTest.java`
  - Retained the original terminal outcome and capture eligibility tests.
  - Added production `CaptureOwnership` tests for delayed A cleanup versus B ownership.
  - Added production `CaptureSession` terminal isolation tests.
  - Added production `CaptureContext` tests for stale samples and duplicate/late callback gates.

### Added report

- `docs/stage-1-milestone-2-task-1-session-isolation-implementation-report.md`

No unrelated application files were changed.

## 6. Regression tests and what they prove

The focused test class contains 16 tests:

1. Buffered PCM after failure is not eligible for analysis.
2. Empty capture after failure is not eligible for analysis.
3. Repeated read errors are not eligible for analysis.
4. External-route failure is not eligible for analysis.
5. Normal successful stop is eligible for analysis.
6. A failed terminal outcome remains authoritative over a later stopped outcome.
7. A route failure remains authoritative against cancellation and duplicate callbacks.
8. Normal completion occurs exactly once.
9. Cancellation cannot become successful completion.
10. Delayed A ownership release cannot release B's ownership.
11. A's terminal state cannot complete B's terminal state.
12. A stale session context cannot accept samples after replacement.
13. Duplicate and late callbacks cannot claim a session's terminal gate.
14. Concurrent resource cleanup has exactly one handoff owner.
15. Release-before-worker-start remains cancelled and ineligible for successful capture.
16. Transcriber accept and close operations are serialized.

Tests 10–16 exercise the production `CaptureOwnership`, `CaptureSession`, `ResourceHandoff`, and `CaptureContext` mechanisms rather than only testing an unrelated helper. They are deterministic JVM tests and do not depend on sleeps, physical microphones, or Android `AudioRecord` hardware.

The JVM tests cannot instantiate the Android framework `AudioRecord` lifecycle in this repository's current unit-test setup. Actual Android verification remains necessary for recorder release timing, route callbacks, permission behavior, activity lifecycle interruption, and device-specific callback scheduling.

## 7. Exact verification commands and results

### JVM unit tests

Command:

```text
.\gradlew.bat :app:testDebugUnitTest --rerun-tasks --no-daemon --console=plain
```

Result:

```text
BUILD SUCCESSFUL in 29s
20 actionable tasks: 20 executed
```

Aggregated XML result:

```text
Test suites: 21
Tests: 93
Passed: 93
Failed: 0
Errors: 0
Skipped: 0
Unavailable: 0
```

The focused `AudioCaptureTerminalStateTest` suite reported 16 tests with zero failures, errors, or skips.

### Debug build

Command:

```text
.\gradlew.bat :app:assembleDebug --rerun-tasks --no-daemon --console=plain
```

Result:

```text
BUILD SUCCESSFUL in 32s
33 actionable tasks: 33 executed
```

The build emitted the existing native-library packaging notice for `libface_detector_v2_jni.so`, `libimage_processing_util_jni.so`, `libsurface_util_jni.so`, and `libvosk.so`; those libraries were packaged as-is and the build succeeded.

## 8. Remaining limitations and device verification

No Android device or emulator verification was performed during this implementation. The following remain outstanding:

- Permission denial and grant behavior.
- Normal stop and release callback ordering on Android.
- Actual `AudioRecord` behavior when released during a blocking read.
- External route selection, route loss, and route listener behavior.
- Device-specific worker interruption and handler scheduling.
- Activity background, foreground, recreation, and destruction during capture.
- Confirmation that failed and cancelled captures produce no available acoustic feature records through the full UI flow.
- Confirmation that normal successful recording still produces the existing transcript and measurement behavior on a device.
- Confirmation on Android that a route listener registered during startup is removed exactly once when release interrupts startup.
- Confirmation on Android that recorder release and worker interruption do not produce uncaught framework exceptions.

No physical microphone or controlled acoustic verification was performed. No firmware test was run.

## 9. Preservation and milestone boundary

No SharedPreferences keys or values, calibration profiles, application data, Vosk model, database, CSV export, dependency, firmware, or Git history were modified. No application data was cleared. No file was staged, committed, stashed, reverted, deleted, or reset.

The original completed software Phases 1–5 were preserved. M2-T2, M2-T3, M2-T4, and all later milestones were not started.

## 10. Final Git status

```text
## main...origin/main
 M app/src/main/java/com/example/speechpractice/AudioCaptureManager.java
 M app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java
?? app/src/test/java/com/example/speechpractice/AudioCaptureTerminalStateTest.java
?? docs/milestone-0-baseline-report.md
?? docs/stage-1-milestone-1-research-methodology-and-architecture.md
?? docs/stage-1-milestone-2-recording-integrity-and-calibration-audit.md
?? docs/stage-1-milestone-2-task-1-recording-integrity-report.md
?? docs/stage-1-milestone-2-task-1-session-isolation-audit.md
?? docs/stage-1-milestone-2-task-1-session-isolation-implementation-report.md
```

Implementation stopped after M2-T1. Await review and approval before any further milestone work.
