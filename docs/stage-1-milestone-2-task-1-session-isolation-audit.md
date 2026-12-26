# SpeechBridge — M2-T1 Session-Isolation Audit

## Executive verdict

**Race confirmed.** The current M2-T1 implementation protects individual terminal-state transitions, but it does not make the terminal state, recorder, worker, routing listener, or callback generation session-scoped.

The exact sequence in the review request is possible:

1. Session A enters `captureLoop`.
2. `PcmPracticePipeline.release()` marks its callback gate closed, then `AudioCaptureManager.release()` marks the shared `terminalState` cancelled, stops A, releases the shared `recorder`, calls `shutdownNow()` on the shared `worker`, and immediately resets `ANY_CAPTURE_RUNNING`.
3. Session B can start before A's worker has returned from `captureLoop` because `shutdownNow()` does not join or await the running task.
4. B replaces shared fields, including `terminalState`, `recorder`, `worker`, route metadata, and the shared `routingListener` slot.
5. A's old worker reaches `finally` and reads or mutates those shared fields.

Therefore, the existing `TerminalState` helper is not sufficient to establish session isolation. A narrowly scoped correction is required before M2-T1 can be considered fully safe under release-then-immediate-restart lifecycle behavior.

## 1. Repository revision and worktree

Read-only checks recorded:

```text
Branch: main
Commit: e9034bac133a18b368827dcaddd2dab75161378a
git status --short --branch:
## main...origin/main
 M app/src/main/java/com/example/speechpractice/AudioCaptureManager.java
 M app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java
?? app/src/test/java/com/example/speechpractice/AudioCaptureTerminalStateTest.java
?? docs/milestone-0-baseline-report.md
?? docs/stage-1-milestone-1-research-methodology-and-architecture.md
?? docs/stage-1-milestone-2-recording-integrity-and-calibration-audit.md
?? docs/stage-1-milestone-2-task-1-recording-integrity-report.md
```

Modified tracked files:

- `app/src/main/java/com/example/speechpractice/AudioCaptureManager.java`
- `app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java`

Untracked files:

- `app/src/test/java/com/example/speechpractice/AudioCaptureTerminalStateTest.java`
- `docs/milestone-0-baseline-report.md`
- `docs/stage-1-milestone-1-research-methodology-and-architecture.md`
- `docs/stage-1-milestone-2-recording-integrity-and-calibration-audit.md`
- `docs/stage-1-milestone-2-task-1-recording-integrity-report.md`

The source and test changes are within the previously authorised M2-T1 scope. The existing untracked documentation predates this audit and was preserved. This audit adds only the requested audit report; no other file was modified, deleted, staged, committed, formatted, or reverted during this audit.

## 2. Relevant current implementation

### `AudioCaptureManager`

**Verified existing implementation.** `ANY_CAPTURE_RUNNING` is a process-wide static `AtomicBoolean` at `AudioCaptureManager.java:28`. The manager stores the active session's `AudioRecord` in the instance field `recorder` at line 101 and its `ExecutorService` in `worker` at line 102. The terminal state is the replaceable volatile instance field `terminalState` at line 110. `routingListener` is another replaceable instance field at line 113.

**Verified existing implementation.** `start()` uses `ANY_CAPTURE_RUNNING.compareAndSet(false, true)` at line 135, then enters `synchronized (lock)` and rejects a start only when the shared `worker` is non-null and not shut down at lines 139–143. It resets shared session fields at lines 145–153, creates the recorder at lines 155–160, creates the worker at line 169, captures the recorder into local variable `localRecorder` at line 170, and submits `captureLoop(localRecorder, configuration, listener)` at line 171.

The local `localRecorder` protects the old worker's direct `AudioRecord` reference, but the rest of the capture state is read from shared manager fields.

**Verified existing implementation.** `stop()` at lines 182–188 synchronizes on `lock`, sets shared `stopRequested`, and calls the current shared `recorder.stop()`.

**Verified existing implementation.** `release()` at lines 191–198 sets shared `releaseRequested`, marks the current shared `terminalState` cancelled, calls `stop()`, then under `lock` calls `releaseLocked()` and sets `ANY_CAPTURE_RUNNING` false. It does not wait for the old worker to finish.

**Verified existing implementation.** `releaseLocked()` at lines 325–333 releases the current shared `recorder`, sets it null, calls `shutdownNow()` on the current shared `worker`, and sets it null. `ExecutorService.shutdownNow()` interrupts queued/running tasks but does not wait for a running task's `finally` block to finish.

### `PcmPracticePipeline`

**Verified existing implementation.** `startInternal()` at lines 78–93 resets the shared pipeline PCM buffer, calibration state, and `terminalCallbackDelivered`, then starts the same `AudioCaptureManager` instance.

**Verified existing implementation.** `release()` at lines 100–106 sets the pipeline callback gate true, calls the manager's `release()`, closes Vosk, and sets `running` false. A later new start resets the same callback gate false at line 83 and reuses the same `pcm`, calibration, listener, and pipeline instance.

**Verified existing implementation.** `onStopped()` at lines 147–179 claims the one-shot callback gate and, if the result outcome is `COMPLETED`, analyses the pipeline's current shared `pcm` and posts the current pipeline listener callbacks. The gate is generation-less; it cannot tell whether a callback belongs to the current start or an earlier start.

**Verified existing implementation.** `onSamples()` at lines 116–142 checks only the shared `running` boolean and writes into the shared `pcm` and calibration buffers. An old manager worker calling the same pipeline listener after B starts can therefore be accepted as B input because B has set `running` true again.

## 3. Exact lifecycle trace for release followed by a second start

Assume the same `AudioCaptureManager` and `PcmPracticePipeline` objects are reused, which is the current architecture.

### Step A — A is running

`startInternal()` creates A's pipeline buffer and resets `terminalCallbackDelivered` false. `AudioCaptureManager.start()` stores A's recorder and worker in the shared fields, creates a new A `TerminalState`, and submits A's `captureLoop`.

### Step B — A is released

`PcmPracticePipeline.release()` first sets its callback gate true. `AudioCaptureManager.release()` sets `releaseRequested = true` and calls `terminalState.tryComplete(CANCELLED)` on A's currently shared state. It then calls `stop()`, which sets shared `stopRequested = true` and stops shared recorder A.

Still without waiting for A's worker, `release()` enters `releaseLocked()`, releases recorder A, calls `worker.shutdownNow()` on A's executor, clears both fields, and sets `ANY_CAPTURE_RUNNING` false.

### Step C — B starts before A finishes

Because `ANY_CAPTURE_RUNNING` is now false and `worker` is null, B can pass the checks in `start()`. Under the same lock it sets `stopRequested = false`, `releaseRequested = false`, replaces `terminalState` with B's new state, resets route fields, stores recorder B and worker B, and submits B's `captureLoop`.

### Step D — A reaches `finally`

The old A worker still has `localRecorder` A, but at `captureLoop` lines 254–270 it accesses shared fields:

- It reads the current shared `terminalState`, which may now be B's state.
- If B is active, A can call `tryComplete(COMPLETED)` or `tryComplete(CANCELLED)` on B's state using the current shared `releaseRequested`, which B reset false.
- It reads shared route and input names when constructing A's `AudioCaptureResult`, so the result can contain B metadata.
- It uses the shared `routingListener` field for cleanup and then sets that field null.
- It calls `releaseLocked()`, which releases the current shared recorder B and shuts down the current shared worker B.
- It unconditionally sets the global `ANY_CAPTURE_RUNNING` false, even though B may be active.

This is a concrete cross-session ownership violation, not only a theoretical callback-order concern.

## 4. Race questions requested in the review

### Can an old worker complete or modify a newer session's terminal state?

**Yes.** A's `finally` reads the replaceable shared `terminalState` at line 254. If B has replaced it and B is still `ACTIVE`, A's `tryComplete()` can establish B's state as `COMPLETED` or `CANCELLED`. A's error and route paths also call `reportTerminalError()` through the shared field at lines 228, 244, 251, and 316; an old route/error callback can therefore attempt to fail B's state.

### Can an old worker release a newer session's recorder or worker?

**Yes.** A's `finally` calls the instance method `releaseLocked()` at line 269. That method releases whichever recorder and worker are in the shared fields at that moment. If B has replaced them, A releases B's recorder and shuts down B's executor.

### Can an old worker reset global microphone ownership while a newer session is active?

**Yes.** A's `finally` executes `ANY_CAPTURE_RUNNING.set(false)` at line 270 without checking ownership or generation. B can still be active when this occurs, allowing a third start to pass the global ownership check.

### Can an old worker post a successful result for the wrong session?

**Yes.** A's `postStopped()` at lines 265–267 uses A's listener argument but reads shared terminal state and route metadata. With the shared pipeline listener, B may have reset `terminalCallbackDelivered` false and the pipeline's shared PCM buffer. A's result can be treated as `COMPLETED`, causing the pipeline to analyse B's current buffer or a mixture of A and B samples and post success callbacks. A's `onSamples()` can also append late A samples to B's shared pipeline buffer because it checks only the shared `running` flag.

### Can route listeners from an earlier session affect a newer session?

**Yes.** `registerRouteListener()` stores the listener in the single shared `routingListener` field at line 308, while the callback closes over the manager's mutable fields such as `preferredExternalDeviceId`, `externalRouteVerified`, and `stopRequested`. A's listener remains registered on A until A's `finally`, but after B starts the shared field may point to B's listener. A's callback can call `reportTerminalError()` against B's shared terminal state, set shared `stopRequested`, mutate shared route metadata, and stop local recorder A. A's `finally` can then remove the wrong listener reference from A and null the shared field, leaving B's listener bookkeeping inconsistent.

### Is callback ordering safe during release, stop, read failure, and route failure?

**Within one uninterrupted session, partially.** For a read or unexpected error, `reportTerminalError()` posts `onError`, and `finally` subsequently posts `onStopped`; Android `Handler` FIFO ordering normally preserves that posting order. The pipeline gate then ignores the later stop callback after the error callback. For normal stop, `finally` marks `COMPLETED` and posts one stop callback. For route failure, the error is posted before `finally` posts the route-failed stop result.

**Across release followed by restart, no.** The pipeline gate is set true during release but reset false by B's `startInternal()`. A's already queued error or stopped callback can then claim B's gate. The manager has no session token on callbacks, and manager callbacks carry the same pipeline listener object. Thus per-session callback ordering does not provide cross-session isolation.

## 5. Existing test coverage

### Pure `TerminalState` helper coverage

`AudioCaptureTerminalStateTest.java` directly constructs `AudioCaptureManager.TerminalState` and tests:

- `FAILED` remains authoritative when a later `COMPLETED` transition is attempted.
- `ROUTE_FAILED` rejects cancellation and duplicate route-failure transitions.
- `COMPLETED` can be established only once.
- `CANCELLED` rejects a later `COMPLETED` transition.

These tests prove the compare-and-set helper's isolated behavior only.

### Pure capture-eligibility predicate coverage

The same test class calls `PcmPracticePipeline.isSuccessfulCapture()` with synthetic `AudioCaptureResult` values. It verifies that buffered PCM after failure, empty capture after failure, repeated read errors, and route failure are ineligible, while a completed result is eligible.

These tests prove the predicate's value-based behavior only.

### Production callback coverage

**None.** The current test class does not instantiate `PcmPracticePipeline`, inject a fake `AudioCaptureManager`, invoke `onError()`/`onStopped()` against a listener, or verify that callbacks are posted or suppressed. It does not test Vosk finalisation, PCM buffer handling, or activity callbacks.

### Worker, release, and session lifecycle coverage

**None.** No test creates a real or fake worker, controls `AudioRecord`, calls `release()` and immediately starts a second session, waits for an old worker to finish, verifies ownership of `ANY_CAPTURE_RUNNING`, or checks route-listener cleanup. No test can currently prove that an old worker cannot touch B's fields.

### Important missing regression test

The highest-value missing test is a deterministic release/restart test:

1. Start A with a controllable fake capture worker.
2. Block A immediately before `captureLoop` `finally`.
3. Release A.
4. Start B and record B's recorder, worker, terminal state, listener, and global ownership.
5. Unblock A.
6. Assert that A cannot change B's terminal outcome, stop B, release B's recorder/worker, clear B's global ownership, mutate B's PCM, or deliver a B-success callback.

The current classes do not expose injection seams for this test, so a narrow ownership/session abstraction or test seam would be needed as part of the correction.

## 6. Smallest safe correction proposal

**Proposed design — do not implement in this audit.** Make capture resources and mutable terminal data session-scoped, while retaining the existing public manager/pipeline architecture and audio algorithms.

### Recommended manager change

Add a private immutable/session-owned capture object, for example `CaptureSession`, containing:

- A unique session generation/token.
- The session's `AudioRecord`.
- The session's `ExecutorService`.
- The session's `TerminalState`.
- The session's `stopRequested` and `releaseRequested` state.
- The session's route metadata and route-failure flag.
- The session's routing listener.
- The session's listener callback target.

Keep one `activeSession` reference under `lock`. `start()` creates a new session and publishes it only after ownership is acquired. `captureLoop(session)` must use only that session object, not replaceable manager fields.

`stop()` and `release()` should capture the current session under `lock`, then signal only that session's recorder/state. `release()` may mark that session cancelled and request shutdown, but must not clear global ownership until the session's worker has performed its own final cleanup or an ownership-checked cleanup path has completed.

### Ownership-safe cleanup

The old worker's `finally` should release its own recorder, remove its own route listener, shut down its own executor, and clear `ANY_CAPTURE_RUNNING` only if it still owns the global capture token. A compare-and-set ownership token or an `activeSession == session` check under `lock` is required before clearing global ownership or publishing an idle manager state.

If immediate restart is intentionally supported, old-session cleanup must not release B's resources. If immediate restart is not supported, `release()` may instead synchronously wait for A's worker to finish, but that has Android lifecycle/deadlock risks and is less robust than session-owned resources plus ownership-checked cleanup.

### Stale callback rejection

Pass the session token with manager callbacks or bind the callback target to a session-specific pipeline capture context. `PcmPracticePipeline` should accept samples, errors, and stopped callbacks only when their token matches the current pipeline session. A callback from A must be ignored after B starts, even if the pipeline's one-shot gate has been reset for B.

The pipeline's PCM buffer, calibration window, terminal callback gate, and listener-generation state should likewise be tied to the active capture session. This prevents A samples or A terminal results from being written into B's buffers.

### Route-listener handling

Store the route listener in the session object and remove that exact listener from that session's recorder. The route callback must validate its session token before changing terminal state or stopping anything. It must not read B's mutable route fields.

### Preserved behavior

The correction should preserve 16 kHz mono PCM16 capture, existing permission and route verification rules, normal stop success, failure/cancellation outcomes, Vosk sequencing, existing cleanup intent, and the unavailable-versus-zero measurement contract. No persistence, calibration profile, database, dependency, UI, or feature algorithm change is required.

## 7. Proposed regression tests after approval

The following tests should be added only in a separately approved implementation change:

1. A failed A capture with buffered PCM cannot trigger a successful measurement callback.
2. A's `onError` followed by A's `onStopped` is ignored after the error.
3. An empty A capture followed by failure remains unavailable.
4. Repeated read errors from A cannot complete A or B successfully.
5. A required external-route failure cannot affect B.
6. A normal successful stop still delivers exactly one success path.
7. Release during A cannot deliver a success callback after B starts.
8. Duplicate A terminal callbacks do not change A's established outcome.
9. A late A callback after B starts is rejected by the session token.
10. A's old worker cannot release B's recorder or worker.
11. A's old worker cannot reset global ownership while B is active.
12. A route callback cannot stop or fail B.
13. A samples cannot enter B's PCM or calibration buffers.
14. B still completes normally after A's delayed cleanup.

At least one deterministic JVM test should use injected fake recorder/worker/session seams. Android-device tests should additionally cover actual `AudioRecord` release, route changes, lifecycle interruption, and callback scheduling.

## 8. Preservation checks

No application data, SharedPreferences, calibration profile, Vosk model, database, dependency, configuration, firmware, or Git history was changed. No file was staged, committed, reverted, deleted, or reformatted.

The only file created during this audit is this requested report:

`docs/stage-1-milestone-2-task-1-session-isolation-audit.md`

No existing source or test file was modified during this audit.

## 9. Final recommendation

**Implementation is needed before treating M2-T1 as lifecycle-complete.** The current terminal outcome logic fixes the original failure-to-stop callback problem within a single uninterrupted session, but release followed immediately by a second start can allow an old worker to operate on the new session's shared state and resources.

The smallest reliable correction is session-scoped capture state/resources with ownership-checked cleanup and session-token validation for samples, terminal callbacks, and route callbacks. This should be implemented as a narrowly scoped follow-up to M2-T1, with no M2-T2 or later work bundled into it.

**Audit stop condition:** no correction was implemented. Await explicit approval.
