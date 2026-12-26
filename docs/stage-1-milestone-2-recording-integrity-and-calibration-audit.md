# SpeechBridge — Stage 1, Milestone 2
# Recording Integrity and Calibration: Repository Audit and Implementation Proposal

**Status:** audit and planning only; no implementation performed  
**Repository revision audited:** `e9034bac133a18b368827dcaddd2dab75161378a` on `main`  
**Audit date:** 2026-11-09  
**Scope:** existing microphone capture, PCM analysis, calibration-related persistence, provenance/quality handling, tests, and a narrowly scoped proposal for a future Milestone 2 implementation.

## 1. Executive summary

**[Verified existing implementation]** SpeechBridge has a layered microphone path: `AudioCaptureManager` owns Android `AudioRecord`; `PcmPracticePipeline` buffers PCM, optionally forwards it to Vosk, collects a first-window calibration candidate, and invokes `AudioMeasurementEngine`; activities convert the result into measurement records and persisted practice/research sessions. Evidence: [`AudioCaptureManager.java`](../app/src/main/java/com/example/speechpractice/AudioCaptureManager.java), [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java), [`AudioMeasurementEngine.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementEngine.java), [`LessonActivity.java`](../app/src/main/java/com/example/speechpractice/LessonActivity.java), [`PracticeExerciseActivity.java`](../app/src/main/java/com/example/speechpractice/PracticeExerciseActivity.java).

**[Verified limitation]** The lower-level capture object reports read errors and always posts a stopped callback from its `finally` block. The pipeline’s generic `onError` callback sets `running` false, but its later `onStopped` callback still analyzes any buffered PCM. Therefore a failed capture can produce a valid-looking `AudioMeasurementResult` when buffered samples exist. This verifies the previously identified **G-01** concern.

**[Verified limitation]** All current microphone callers pass `null` for `quietCalibration`. When that happens, the pipeline treats the first 0.5 seconds of captured PCM as a calibration window without excluding speech. Immediate speech can therefore contaminate the noise baseline. This verifies the previously identified **G-10** concern for the current caller path. If no samples are captured at all, `AudioMeasurementEngine` instead falls back to `-60 dBFS`; that is a separate empty-input case.

**[Verified existing implementation]** Empty PCM is returned by `AudioMeasurementEngine` as `INVALID`, unavailable records are distinct from measured zero values, and activity-level callbacks generally mark failed or invalid analysis unavailable. However, the callback ordering described above allows a later stopped callback to overwrite failure state in some activity paths. Evidence: [`AudioMeasurementEngine.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementEngine.java), [`MeasurementRecord.java`](../app/src/main/java/com/example/speechpractice/MeasurementRecord.java), [`PracticeExerciseActivity.java`](../app/src/main/java/com/example/speechpractice/PracticeExerciseActivity.java), [`LessonActivity.java`](../app/src/main/java/com/example/speechpractice/LessonActivity.java).

**[Recommendation]** The smallest safe Milestone 2 implementation should introduce an explicit capture outcome/integrity gate between `AudioCaptureManager` and analysis. Only a normally completed capture with internally consistent sample metadata should reach measurement generation. Failed, cancelled, route-invalid, interrupted, truncated, and insufficient captures should produce an unavailable/invalid outcome with preserved failure detail, not a valid-looking measurement.

**[Recommendation]** Calibration should not silently promote the first 0.5 seconds to a quiet baseline. The narrow correction is to make calibration state explicit, reject or flag speech-contaminated candidate windows, retain the fallback as “calibration unavailable” rather than presenting it as measured room noise, and preserve the existing analysis architecture.

**[Recommendation]** Do not migrate existing preferences or alter existing calibration-profile data in Milestone 2. `CalibrationProfileStore` stores personal feature baselines, not the microphone noise-floor window used by `AudioMeasurementEngine`. Any future audio-calibration metadata should be additive and separately versioned.

**[Requires Android-device verification]** JVM tests can verify callback/state logic and deterministic PCM calculations, but they cannot establish actual `AudioRecord` lifecycle behaviour, runtime permission behavior, Android route behavior, or real microphone capture quality.

**[Requires physical microphone/acoustic verification]** Baseline contamination, noise-floor suitability, sample-rate fidelity, truncation, clipping, and acoustic repeatability require a real microphone and controlled acoustic scenarios after implementation approval.

## 2. Repository revision and Git status

**[Verified existing implementation]** The audited revision is branch `main` at commit `e9034bac133a18b368827dcaddd2dab75161378a`, tracking `origin/main`.

**[Verified existing implementation]** Before this report was created, the worktree contained two untracked documentation reports: [`docs/milestone-0-baseline-report.md`](milestone-0-baseline-report.md) and [`docs/stage-1-milestone-1-research-methodology-and-architecture.md`](stage-1-milestone-1-research-methodology-and-architecture.md). There were no staged or modified tracked files.

**[Verified existing implementation]** This audit did not run Gradle tests, install the app, start an emulator, access user data, inspect or alter preference contents, delete build outputs, or modify any implementation file. The final status after creating this report is recorded at the end of this document.

## 3. Existing recording architecture

### 3.1 `AudioCaptureManager`

**[Verified existing implementation]** `AudioCaptureManager.start()` first checks `RECORD_AUDIO`, prevents concurrent captures with a process-wide `AtomicBoolean`, creates a mono PCM16 `AudioRecord`, requires `STATE_INITIALIZED`, optionally selects a preferred external input, and starts a single-thread executor. Evidence: [`AudioCaptureManager.java`](../app/src/main/java/com/example/speechpractice/AudioCaptureManager.java), methods `start`, `createConfiguration`.

**[Verified existing implementation]** The configured stream is `VOICE_RECOGNITION`, `CHANNEL_IN_MONO`, `ENCODING_PCM_16BIT`, and 16,000 Hz for the current pipeline. The buffer is the larger of Android’s reported minimum buffer or 0.2 seconds of 16-bit mono samples. Evidence: [`AudioCaptureManager.java`](../app/src/main/java/com/example/speechpractice/AudioCaptureManager.java), `createConfiguration`; [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java), `startInternal`.

**[Verified existing implementation]** The capture loop allocates a short buffer sized from `bufferSizeBytes / 2`, starts recording, observes the routed device, verifies an explicitly required external route, and reads with `READ_BLOCKING`. Positive reads are copied into a new array and delivered with the count. Negative reads increment `readErrors`; after three negative reads an error is posted and the loop exits. Evidence: [`AudioCaptureManager.java`](../app/src/main/java/com/example/speechpractice/AudioCaptureManager.java), `captureLoop`.

**[Verified existing implementation]** `stop()` sets `stopRequested` and calls `AudioRecord.stop()` when present. `release()` calls `stop()`, releases the recorder, shuts down the worker, and clears the global capture flag. The capture loop’s `finally` block also stops/release-cleans and posts `onStopped`. Evidence: [`AudioCaptureManager.java`](../app/src/main/java/com/example/speechpractice/AudioCaptureManager.java), `stop`, `release`, `captureLoop`, `releaseLocked`.

**[Verified limitation]** `AudioCaptureResult` contains `samplesRead`, elapsed `durationMs`, `readErrors`, route requirement/verification, and route names, but `PcmPracticePipeline.onStopped()` uses only the route fields. The sample count, read-error count, and capture duration are not carried into `AudioMeasurementResult` or the activity’s persisted acoustic records. Evidence: [`AudioCaptureManager.java`](../app/src/main/java/com/example/speechpractice/AudioCaptureManager.java), `AudioCaptureResult`; [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java), `onStopped`; [`LessonActivity.java`](../app/src/main/java/com/example/speechpractice/LessonActivity.java), `recordingListener.onStopped`.

**[Verified limitation]** The manager does not expose a distinct cancellation outcome. A normal user stop, a repeated read error, a route loss, an unexpected exception, and an explicit release all converge on `onStopped` after any error callback, with the result differentiated only indirectly by read errors, route flags, or a preceding error message.

### 3.2 `PcmPracticePipeline`

**[Verified existing implementation]** `startInternal()` resets the PCM byte buffer, allocates a 0.5-second calibration window at 16 kHz, clears its sample count, optionally starts Vosk, and calls `AudioCaptureManager.start()`. It passes `quietCalibration` through unchanged. Evidence: [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java), `startInternal`.

**[Verified existing implementation]** On each positive PCM callback, the pipeline converts the frame to little-endian bytes, appends it to `ByteArrayOutputStream`, and, only when `quietCalibration == null`, copies the first samples into `calibrationWindow` until 8,000 samples have been collected. It also forwards samples to Vosk and posts input level updates. Evidence: [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java), `onSamples`.

**[Verified limitation — G-01]** `onError()` sets `running = false` and posts the error, but does not clear or invalidate the buffered PCM and does not mark the session as terminal. `onStopped()` can subsequently run, reconstruct buffered samples, choose a calibration array, call `measurements.analyze()`, emit `onAudioCaptured`, and post `onStopped(measurement)`. A generic capture failure after positive reads can therefore yield a non-`INVALID` result from partial PCM. Evidence: [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java), `onError`, `onStopped`.

**[Verified limitation]** If the caller supplies a non-null `quietCalibration`, the pipeline does not collect its own calibration window, but no provenance or validity metadata is attached to the supplied samples. The analysis result contains the computed noise value but not whether it was externally supplied, first-window-derived, empty, or fallback-derived.

**[Verified limitation]** `onStopped()` analyzes all buffered PCM regardless of whether the capture was too short, had read errors, was interrupted, or was cancelled. Empty PCM becomes `INVALID`, but a short or partial non-empty buffer can be analyzed as `USABLE` or `LIMITED` if its signal meets the current heuristics.

### 3.3 Activity consumers

**[Verified existing implementation]** `PracticeExerciseActivity` starts `PcmPracticePipeline.startForMeasurement(null)`, resets its latest measurement, and on `onStopped` accepts any non-null result whose quality is not `INVALID`. On `onError`, it clears `latestMeasurement`; however, the later stopped callback can assign a measurement again because the pipeline callback sequence is not guarded by a capture outcome token. Evidence: [`PracticeExerciseActivity.java`](../app/src/main/java/com/example/speechpractice/PracticeExerciseActivity.java), `startRecording`, `pipelineListener.onStopped`, `pipelineListener.onError`.

**[Verified limitation — G-01 impact]** In `PracticeExerciseActivity`, a failed capture with buffered samples can therefore replace the error-cleared state with a valid-looking result in `onStopped`. This can make an interrupted or failed recording appear usable to the practice workflow even though the preceding error said it was not used.

**[Verified existing implementation]** `LessonActivity` also starts `startForMeasurement(null)`. Its `onError` marks audio analysis unavailable, while its later `onStopped` always adds an attempt-duration record and, for any non-`INVALID` result, calls `captureMeasurementRecords`, marks the step prepared, and persists the attempt as in progress. Evidence: [`LessonActivity.java`](../app/src/main/java/com/example/speechpractice/LessonActivity.java), `startRecording`, `recordingListener.onError`, `recordingListener.onStopped`.

**[Verified limitation — G-01 impact]** The same callback-ordering issue can allow `LessonActivity` to add feature records and prepare the step after a generic capture error if the partial PCM produces a non-`INVALID` result. The external-route failure branch has an additional guard and returns before analysis, but generic read/exception failures do not have that guard.

**[Verified existing implementation]** `LessonActivity` stores an `ATTEMPT_DURATION` measurement using UI elapsed time and uses `MeasurementQuality.UNKNOWN` on error. For successful analysis, it uses UI elapsed time rather than `AudioCaptureResult.durationMs` and passes no acquisition timestamp. Evidence: [`LessonActivity.java`](../app/src/main/java/com/example/speechpractice/LessonActivity.java), `recordingListener.onStopped`, `recordingListener.onError`.

### 3.4 Recording integrity observations

**[Verified existing implementation]** The current pipeline preserves frame sample counts while forwarding each read, uses a fixed 16 kHz analysis rate, and reconstructs the concatenated PCM byte stream in order. It does not expose a dropped-frame counter, interruption marker, exact capture sample count in the final measurement, or a sample-count-to-duration consistency check.

**[Verified limitation]** The activity’s displayed/persisted duration is wall/elapsed UI time, while the actual PCM duration is `samples.length / 16,000`. These can diverge because of startup latency, route waiting, UI scheduling, stop latency, read blocking, errors, or post-stop callback timing. The system currently records both concepts only incompletely and does not compare them.

**[Verified limitation]** A non-empty but truncated recording is not necessarily invalidated. The audio engine validates non-empty input and sample-rate positivity, but it has no minimum duration requirement, no expected-sample-count input, and no capture-completion flag.

## 4. Existing calibration architecture

### 4.1 Acoustic noise-floor calibration

**[Verified existing implementation]** `AudioMeasurementEngine.analyze(samples, sampleRateHz, quietCalibration)` calculates the noise floor from the supplied calibration samples using RMS dBFS. If the calibration array is null or empty, it uses a fixed `-60.0 dBFS` fallback. SNR is `rmsDbfs - noiseDbfs`; speech detection thresholds are noise floor plus 10 dB onset and plus 6 dB offset, bounded below by -60 dBFS. Evidence: [`AudioMeasurementEngine.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementEngine.java), `analyze`, `detectSpeech`.

**[Verified limitation — G-10]** When no caller-provided calibration samples exist, `PcmPracticePipeline` fills the first 8,000 samples from the live recording into `calibrationWindow` before analysis. There is no speech detector, quietness gate, stability check, or explicit “calibration window was contaminated” flag during collection. Immediate speech is therefore eligible to become the noise baseline.

**[Verified existing implementation]** If capture ends before any first-window sample arrives, the pipeline passes null calibration and the engine uses the fixed `-60 dBFS` fallback. If capture ends after some but fewer than 8,000 samples, the partial calibration window is used. Evidence: [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java), `onStopped`; [`AudioMeasurementEngine.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementEngine.java), `analyze`.

**[Verified limitation]** The result exposes `noiseFloorDbfs`, SNR, quality flags, and quality category, but not calibration-source type, calibration sample count, calibration duration, calibration validity, or whether the fallback was used. Evidence: [`AudioMeasurementResult.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementResult.java).

**[Verified existing implementation]** The audio calculations are deterministic for the same PCM array, sample rate, and calibration array except for `computedAtWallClockMs`, which is populated from the current clock. The current tests use deterministic synthetic noise and sine fixtures. Evidence: [`AudioMeasurementEngine.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementEngine.java), [`AudioMeasurementEngineTest.java`](../app/src/test/java/com/example/speechpractice/AudioMeasurementEngineTest.java).

### 4.2 Persisted calibration profiles

**[Verified existing implementation]** `CalibrationProfileStore` persists `PersonalBaseline` records under the SharedPreferences file `speechbridge_calibration_profiles`, with a local participant ID and a JSON array named `profiles`. Evidence: [`CalibrationProfileStore.java`](../app/src/main/java/com/example/speechpractice/CalibrationProfileStore.java).

**[Verified existing implementation]** A personal baseline contains baseline ID, participant ID, source, task ID, configuration ID, creation/update/expiry wall-clock times, per-measurement-type values, sample counts, and update history containing measurement type, value, timestamp, and attempt ID. Evidence: [`PersonalBaseline.java`](../app/src/main/java/com/example/speechpractice/PersonalBaseline.java), [`CalibrationProfileStore.java`](../app/src/main/java/com/example/speechpractice/CalibrationProfileStore.java).

**[Verified limitation]** The profile has no explicit schema version, device model, Android version, microphone identity, AudioRecord configuration, room/noise context, calibration algorithm version, or noise-floor calibration state. Its `configurationId` is an application-supplied string and is not automatically bound to the actual microphone route or capture configuration.

**[Verified existing implementation]** Saving a profile parses the existing JSON array, replaces only a matching `baselineId` or appends a new object, and refuses to overwrite the preference value when the existing JSON is unreadable. A failed `commit()` raises an exception. Loading filters by participant ID and skips malformed individual entries. Evidence: [`CalibrationProfileStore.java`](../app/src/main/java/com/example/speechpractice/CalibrationProfileStore.java), `save`, `loadAll`.

**[Verified limitation]** The store rewrites the entire profiles JSON string on each save and has no backup, transaction across related keys, optimistic concurrency check, or schema migration mechanism. The existing save behavior is intentionally protective against unreadable history but is not a full atomic/versioned repository.

**[Verified existing implementation]** `BaselineIntegrationService` uses only completed attempts with available, finite, non-poor, non-unknown measurements and matching source/task/configuration. It requires at least two compatible attempts, deduplicates update history by attempt ID where possible, and saves through `CalibrationProfileStore`. Evidence: [`BaselineIntegrationService.java`](../app/src/main/java/com/example/speechpractice/BaselineIntegrationService.java), [`PersonalBaseline.java`](../app/src/main/java/com/example/speechpractice/PersonalBaseline.java).

**[Verified limitation]** This persisted baseline path is a personal comparison/calibration profile for derived measurements; it is not the live acoustic noise-floor calibration passed to `AudioMeasurementEngine`. Changing or migrating it would not by itself correct G-10.

## 5. Measurement provenance and quality

**[Verified existing implementation]** `MeasurementRecord` requires a source, type, status, and quality; available records require finite values, a unit, and a receipt timestamp; unavailable records must not contain a value or unit. It distinguishes a real zero from an unavailable null. Evidence: [`MeasurementRecord.java`](../app/src/main/java/com/example/speechpractice/MeasurementRecord.java), [`MeasurementStatus.java`](../app/src/main/java/com/example/speechpractice/MeasurementQuality.java).

**[Verified existing implementation]** Audio records in `LessonActivity` carry `MeasurementQuality` derived from result quality/flags, a wall-clock receipt timestamp, and explanatory detail. Acquisition time is intentionally absent because `AudioRecord` acquisition time is not exposed by the current pipeline. Evidence: [`LessonActivity.java`](../app/src/main/java/com/example/speechpractice/LessonActivity.java), `captureMeasurementRecords`; [`MeasurementRecord.java`](../app/src/main/java/com/example/speechpractice/MeasurementRecord.java).

**[Verified limitation]** A failed recording can still leave a valid-looking measurement if the callback race in G-01 occurs. The measurement model itself is strict, but it cannot tell whether its input came from a complete or failed capture because capture outcome is not part of `AudioMeasurementResult`.

**[Verified limitation]** Calibration provenance is incomplete: the export/measurement fields preserve noise-floor value and quality but not whether the baseline was caller-supplied, auto-collected, partial, fallback `-60 dBFS`, or rejected as speech-contaminated.

**[Recommendation]** Future recording integrity metadata should include capture outcome, sample count, sample rate, channel count, encoding, read-error count, interruption/cancellation state, requested/actual route, route verification, elapsed capture duration, PCM-derived duration, calibration source/state, calibration sample count, and analysis eligibility.

## 6. Existing test coverage

### Covered by current JVM tests

**[Verified existing implementation]** [`AudioMeasurementEngineTest.java`](../app/src/test/java/com/example/speechpractice/AudioMeasurementEngineTest.java) covers empty input as invalid, silence/no detected activity, low-amplitude synthetic speech, relative level ordering, clipping, and synthetic pitch estimation.

**[Verified existing implementation]** [`AudioInputDeviceManagerTest.java`](../app/src/test/java/com/example/speechpractice/AudioInputDeviceManagerTest.java) covers platform input-type classification and the pure route-verification predicate for selected IDs/types.

**[Verified existing implementation]** [`MeasurementContractTest.java`](../app/src/test/java/com/example/speechpractice/MeasurementContractTest.java) and [`MeasurementWindowContractTest.java`](../app/src/test/java/com/example/speechpractice/MeasurementWindowContractTest.java) cover finite values, source/type/unit compatibility, unavailable-vs-zero semantics, missing acquisition timestamps, ordered windows, and quality requirements.

**[Verified existing implementation]** [`CalibrationAndRecommendationTest.java`](../app/src/test/java/com/example/speechpractice/CalibrationAndRecommendationTest.java) covers `PersonalBaseline` task/configuration identity, validity, repeated-attempt deduplication, rejection of unavailable/poor data, and recommendation behavior. It does not exercise `CalibrationProfileStore` with Android preferences.

**[Verified existing implementation]** [`CsvResearchExporterTest.java`](../app/src/test/java/com/example/speechpractice/CsvResearchExporterTest.java) covers CSV escaping, status fields, unavailable source rows, and measured zero preservation. It does not prove that every `ResearchSessionStore` session is exported.

### Important untested edge cases

**[Verified limitation]** No JVM test directly exercises `AudioCaptureManager` lifecycle because its core behavior depends on Android `AudioRecord`, permission, routing, handler, and executor APIs.

**[Verified limitation]** No test covers the callback sequence `onError` followed by `onStopped` with buffered PCM. This is the direct regression test needed for G-01.

**[Verified limitation]** No test covers immediate speech in the first 0.5 seconds when `quietCalibration == null`, partial calibration windows, empty calibration, calibration fallback provenance, or calibration contamination flags. These are direct regression tests needed for G-10.

**[Verified limitation]** No test validates sample-count/duration consistency, short-but-non-empty recording rejection, read-error thresholds reaching the pipeline, cancellation versus normal stop, duplicate terminal callbacks, or late callbacks after `release()`.

**[Verified limitation]** No test covers `CalibrationProfileStore.save/loadAll` against real `SharedPreferences`, malformed profile history during save, duplicate baseline IDs, failed commits, participant isolation, or preservation of unrelated profile entries. These tests can be added with an Android-aware test strategy but must not use or overwrite a user’s real store.

### Verification levels

**[Verified existing implementation]** JVM tests can verify pure PCM calculations, deterministic calibration rules, capture-state transitions represented in pure helper logic, measurement contracts, profile serialization logic if extracted or tested with an Android test environment, and callback-order state machines if the state logic is made independently testable.

**[Requires Android-device verification]** Actual permission denial/grant, `AudioRecord` initialization, `STATE_INITIALIZED`, read behavior, route selection, route loss, stop/release ordering, main-thread callback ordering, and application UI acceptance require a device or running emulator. Milestone 0 had no connected device and did not establish these behaviors.

**[Requires physical microphone/acoustic verification]** Actual sample-rate fidelity, room-noise baseline contamination, microphone clipping, microphone route acoustics, background noise, speech onset timing, and repeatability require a physical microphone in a controlled acoustic environment. A JVM synthetic fixture cannot establish them.

## 7. Gap analysis

| Gap ID | Severity | Existing behaviour | Evidence | Risk | Proposed correction | Tests | Verification level | Data-safety impact |
|---|---|---|---|---|---|---|---|---|
| **G-01** | High | **[Verified limitation]** Generic capture errors call `onError`, then `finally` calls `onStopped`; the pipeline analyzes buffered PCM and activities can accept a non-`INVALID` result afterward. | [`AudioCaptureManager.java`](../app/src/main/java/com/example/speechpractice/AudioCaptureManager.java), `captureLoop`; [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java), `onError`, `onStopped`; [`LessonActivity.java`](../app/src/main/java/com/example/speechpractice/LessonActivity.java), `recordingListener`; [`PracticeExerciseActivity.java`](../app/src/main/java/com/example/speechpractice/PracticeExerciseActivity.java), `pipelineListener`. | A failed, interrupted, truncated, or read-error capture may appear to have produced a valid measurement and may advance a lesson or persist misleading audio features. | **[Proposed design]** Introduce one terminal capture outcome/token. Mark failure/cancel/route-invalid before callbacks; make `onStopped` report metadata but skip analysis unless the outcome is normal and integrity checks pass. Guard activities against late terminal callbacks. | Add callback-order regression tests with buffered PCM; assert failed capture cannot produce `onStopped(measurement)` or valid feature records. | JVM for state machine; **[Requires Android-device verification]** actual `AudioRecord` failures and callback ordering. | No preference migration. Existing saved attempts remain unchanged; new failed captures become explicit unavailable/incomplete records. |
| **G-02** | High | **[Verified limitation]** `AudioCaptureResult` reports sample count/read errors/duration, but the pipeline discards them before analysis and activity duration uses UI elapsed time. | [`AudioCaptureManager.java`](../app/src/main/java/com/example/speechpractice/AudioCaptureManager.java), `AudioCaptureResult`; [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java), `onStopped`; [`LessonActivity.java`](../app/src/main/java/com/example/speechpractice/LessonActivity.java), `onStopped`. | Persisted duration can disagree with PCM duration; short/truncated data can be accepted; later analysis cannot reconstruct capture integrity. | **[Proposed design]** Carry capture metadata into the pipeline result, calculate PCM duration from `samplesRead/sampleRate`, compare with elapsed duration using explicit tolerance, and record read errors/shortness/consistency. | Exact sample-count duration tests; zero/short/partial/read-error cases; successful tolerance boundaries. | JVM for arithmetic/state; **[Requires Android-device verification]** actual read timing and route behavior. | Additive fields only; no existing preference keys changed. |
| **G-03** | Medium | **[Verified limitation]** There is no explicit cancellation/interruption state; normal stop, release, exception, and repeated read failure converge on stopped/error callbacks. | [`AudioCaptureManager.java`](../app/src/main/java/com/example/speechpractice/AudioCaptureManager.java), `stop`, `release`, `captureLoop`; [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java). | A cancelled or lifecycle-interrupted recording may be treated as a completed recording if it has enough PCM. | **[Proposed design]** Add an internal terminal outcome enum/state, preserving current public architecture; classify user stop separately from failure and cancellation, and require normal completion for measurement acceptance. | State-transition tests for stop, release, error, route loss, duplicate terminal callbacks, and late callbacks. | JVM state tests; **[Requires Android-device verification]** lifecycle/background/permission behavior. | No data deletion; incomplete sessions remain auditable. |
| **M2-G04** | High | **[Verified limitation]** First 8,000 samples become auto-calibration when caller calibration is null, with no quietness/speech gate or contamination flag. Current callers pass null. | [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java), `startInternal`, `onSamples`, `onStopped`; [`PracticeActivity.java`](../app/src/main/java/com/example/speechpractice/PracticeActivity.java), `start`; [`PracticeExerciseActivity.java`](../app/src/main/java/com/example/speechpractice/PracticeExerciseActivity.java), `startRecording`; [`LessonActivity.java`](../app/src/main/java/com/example/speechpractice/LessonActivity.java), `startRecording`. | Immediate speech inflates noise floor, reduces SNR, shifts activity thresholds, and can misclassify the recording. | **[Proposed design]** Add explicit calibration state. Accept a caller-provided validated quiet window, or collect a candidate only when it passes a conservative quiet/stability gate; otherwise use a documented fallback marked unavailable/limited and preserve the reason. | Immediate-speech, silence, mixed speech, partial-window, empty-window, and deterministic-repeat tests. | JVM for algorithm/gating; **[Requires physical microphone/acoustic verification]** real room-noise and speech-onset behavior. | Do not alter persisted profiles; calibration metadata should be additive. |
| **G-05** | Medium | **[Verified limitation]** Null/empty calibration uses fixed `-60 dBFS`, but result provenance does not state fallback use, sample count, or calibration validity. | [`AudioMeasurementEngine.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementEngine.java), `analyze`; [`AudioMeasurementResult.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementResult.java). | Reviewers may interpret a fallback estimate as a measured room baseline; quality and SNR become difficult to audit. | **[Proposed design]** Add calibration source/state/count and a quality flag/detail; preserve numeric fallback only as an explicitly non-measured default or make the affected result limited/unavailable according to approved policy. | Result metadata tests for supplied, auto, partial, empty, and fallback calibration. | JVM; **[Requires physical microphone/acoustic verification]** threshold suitability. | Additive result/export metadata; no profile overwrite. |
| **G-06** | Medium | **[Verified limitation]** `CalibrationProfileStore` stores personal feature baselines in a JSON array, but has no schema version or automatic binding to device/microphone/AudioRecord configuration. | [`CalibrationProfileStore.java`](../app/src/main/java/com/example/speechpractice/CalibrationProfileStore.java); [`PersonalBaseline.java`](../app/src/main/java/com/example/speechpractice/PersonalBaseline.java). | A baseline may be reused across microphones, routes, app algorithms, or configurations that are not comparable. | **[Proposed design]** Keep existing profiles compatible; for new profiles, require a stable configuration identity and algorithm/schema metadata supplied by the caller. Defer migration until explicitly approved. | Isolated preference tests for profile round-trip, participant filtering, configuration mismatch, malformed history, duplicate replacement, and failed save. | JVM/Android test environment; **[Requires Android-device verification]** actual route identity and microphone configuration. | High preservation sensitivity: no existing keys, IDs, or stored profiles may be rewritten. |
| **G-07** | Medium | **[Verified limitation]** Profile save rewrites the entire JSON array and commits one preference value; it protects against unreadable input but lacks migration/backup/concurrency handling. | [`CalibrationProfileStore.java`](../app/src/main/java/com/example/speechpractice/CalibrationProfileStore.java), `save`. | A process interruption or concurrent writer could lose updates even though existing profiles are not intentionally overwritten on parse failure. | **[Proposed design]** If addressed, use a narrow additive integrity/version strategy around new writes; do not redesign persistence or migrate during the first implementation task. | Round-trip and fault-injection tests using a test context; verify unrelated profiles remain byte/semantically intact. | JVM with test doubles or Android test; actual commit reliability requires Android-device verification. | Must not touch live user data; test against isolated stores only. |
| **G-08** | Medium | **[Verified limitation]** Acoustic feature records omit acquisition timestamp because the current pipeline has no per-frame acquisition clock; they use receipt wall-clock time and UI elapsed duration. | [`LessonActivity.java`](../app/src/main/java/com/example/speechpractice/LessonActivity.java), `captureMeasurementRecords`; [`MeasurementRecord.java`](../app/src/main/java/com/example/speechpractice/MeasurementRecord.java). | Cross-source timing and duration comparisons may be overconfident; recording metadata is not fully reproducible. | **[Proposed design]** Preserve receipt time but add capture start/end/sample-window metadata and explicitly mark unavailable acquisition clock; do not invent a per-sample acquisition timestamp. | Timestamp/domain and duration consistency tests; verify unavailable acquisition time remains distinct from receipt time. | JVM; **[Requires Android-device verification]** actual timing behavior. | Additive metadata only; no rewrite of existing data. |
| **G-09** | Low | **[Verified existing implementation]** Available/unavailable and measured-zero semantics are strict in `MeasurementRecord`; activity code marks invalid/failed analysis unavailable in its intended path. | [`MeasurementRecord.java`](../app/src/main/java/com/example/speechpractice/MeasurementRecord.java), [`LessonActivity.java`](../app/src/main/java/com/example/speechpractice/LessonActivity.java), [`PracticeExerciseActivity.java`](../app/src/main/java/com/example/speechpractice/PracticeExerciseActivity.java). | Regression in the callback race could bypass the intended semantics at the activity/persistence boundary. | **[Proposed design]** Preserve the contract and add end-to-end callback tests proving failures cannot create available records; do not change zero semantics. | Failed/invalid/zero/unavailable tests and export assertions. | JVM; **[Requires Android-device verification]** full UI callback path. | No existing data changes. |
| **G-10** | High | **[Verified limitation]** Immediate speech can enter the first 0.5-second auto-calibration window whenever caller calibration is null. If no samples exist, fixed fallback is used instead. | [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java), `onSamples`, `onStopped`; [`AudioMeasurementEngine.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementEngine.java), `analyze`. | Noise floor and SNR become speech-dependent; activity and quality decisions can be wrong. | **[Proposed design]** Narrowly gate or reject contaminated auto-calibration, preserve calibration state, and require explicit fallback labeling. | Regression tests for immediate speech, quiet-then-speech, speech-then-quiet, partial calibration, and deterministic repeated input. | JVM for logic; **[Requires physical microphone/acoustic verification]** real speech/noise boundary. | No change to stored personal baselines; additive calibration metadata only. |

## 8. Prioritised Milestone 2 implementation proposal

**[Recommendation]** The following tasks are the smallest independently reviewable scope. They preserve the completed software Phases 1–5, use the existing Java/Android architecture, add no dependencies, and do not require a database migration.

### M2-T1 — Introduce an explicit capture terminal outcome

**[Proposed design]** Objective: prevent generic failures, cancellation, route loss, and late callbacks from entering the successful measurement path.

**[Proposed design]** Exact files likely to change: [`AudioCaptureManager.java`](../app/src/main/java/com/example/speechpractice/AudioCaptureManager.java), [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java), [`LessonActivity.java`](../app/src/main/java/com/example/speechpractice/LessonActivity.java), [`PracticeExerciseActivity.java`](../app/src/main/java/com/example/speechpractice/PracticeExerciseActivity.java), plus focused JVM tests or a new pure state helper test file if needed.

**[Recommendation]** Preserve current microphone ownership, permission checks, route verification, PCM16 format, Vosk sequencing, listener interfaces where compatibility permits, and existing unavailable/zero semantics.

**[Proposed design]** Add a single terminal outcome that is set exactly once. Make error/cancel/route-invalid outcomes authoritative; allow measurement analysis only for a normal completed capture. Keep `onStopped` useful for cleanup/metadata but do not let it override a failed outcome.

**[Proposed design]** Required tests: buffered PCM followed by error; error followed by stopped; empty failure; repeated read error; external route failure; explicit stop; release during capture; duplicate/late terminal callback; successful stop.

**[Recommendation]** Acceptance criterion: no failed, cancelled, route-invalid, or interrupted capture can invoke a successful measurement callback or persist available acoustic feature records.

**[Recommendation]** Data-preservation precaution: do not touch any preference store; failed attempts should be represented as new unavailable/incomplete state only.

**[Requires Android-device verification]** Verify permission denial, normal stop, route loss, activity recreation/background behavior, and actual callback ordering on the available emulator/device before calling the task complete.

### M2-T2 — Carry capture integrity metadata into analysis

**[Proposed design]** Objective: make sample-count, duration, read-error, and configuration consistency auditable.

**[Proposed design]** Exact files likely to change: [`AudioCaptureManager.java`](../app/src/main/java/com/example/speechpractice/AudioCaptureManager.java), [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java), [`AudioMeasurementResult.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementResult.java), [`LessonActivity.java`](../app/src/main/java/com/example/speechpractice/LessonActivity.java), [`PracticeExerciseActivity.java`](../app/src/main/java/com/example/speechpractice/PracticeExerciseActivity.java), and focused tests.

**[Recommendation]** Preserve 16 kHz mono PCM16 and the existing measurement algorithms. Do not synthesize an acquisition timestamp that Android does not provide.

**[Proposed design]** Carry samples read, sample rate, channel/encoding configuration, capture elapsed duration, PCM-derived duration, read errors, selected/actual route, and route verification into the result or a narrowly paired metadata object. Define an explicit minimum-duration/integrity policy before accepting a result.

**[Proposed design]** Required tests: exact 16 kHz sample-count duration; short recording; truncated recording; read-error metadata; route metadata; sample/elapsed tolerance; invalid sample rate; empty buffer.

**[Recommendation]** Acceptance criterion: every accepted acoustic measurement has enough metadata to explain how many samples were analyzed and whether capture integrity passed; a short or inconsistent capture is not presented as a normal successful recording.

**[Recommendation]** Data-preservation precaution: additive result/attempt metadata only; no rewrite of existing persisted attempts.

**[Requires Android-device verification]** Verify actual AudioRecord sample delivery, start/stop timing, route selection, and read errors on a device/emulator.

### M2-T3 — Make live acoustic calibration explicit and contamination-aware

**[Proposed design]** Objective: resolve G-10 without introducing a new persistence system or changing the meaning of existing personal baselines.

**[Proposed design]** Exact files likely to change: [`PcmPracticePipeline.java`](../app/src/main/java/com/example/speechpractice/PcmPracticePipeline.java), [`AudioMeasurementEngine.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementEngine.java), [`AudioMeasurementResult.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementResult.java), [`SignalQualityAssessment.java`](../app/src/main/java/com/example/speechpractice/SignalQualityAssessment.java), and focused JVM tests. Activity files should change only if they must display an already-defined calibration state.

**[Recommendation]** Preserve caller-supplied calibration compatibility and existing feature calculations. Do not silently reinterpret `CalibrationProfileStore` personal baselines as noise-floor calibration.

**[Proposed design]** Define calibration states such as `SUPPLIED_VALID`, `AUTO_VALID`, `AUTO_REJECTED_SPEECH`, `PARTIAL`, and `FALLBACK_UNAVAILABLE` in the result/provenance layer. For automatic calibration, require a conservative quiet/stability condition before accepting the first window; if the condition fails, do not use the contaminated window as measured noise. Use the approved fallback policy and mark it explicitly.

**[Proposed design]** Required tests: immediate high-amplitude speech; silence then speech; speech then silence; quiet background with low-level speech; fewer than 8,000 samples; empty calibration; supplied calibration; repeated deterministic input; calibration state/flag assertions.

**[Recommendation]** Acceptance criterion: an immediate-speech recording cannot silently report its speech-contaminated first window as a valid measured noise baseline.

**[Recommendation]** Data-preservation precaution: do not modify, migrate, expire, or overwrite existing calibration profiles; keep new live-calibration metadata attached to new measurements only.

**[Requires physical microphone/acoustic verification]** Verify candidate thresholds with controlled silence, background noise, immediate speech, and repeated microphone placement. JVM tests establish only algorithm behavior on supplied arrays.

### M2-T4 — Harden calibration-profile provenance without migrating existing data

**[Proposed design]** Objective: prevent future profile reuse across incompatible task/configuration contexts while preserving current profile contents.

**[Proposed design]** Exact files likely to change only if approved: [`PersonalBaseline.java`](../app/src/main/java/com/example/speechpractice/PersonalBaseline.java), [`CalibrationProfileStore.java`](../app/src/main/java/com/example/speechpractice/CalibrationProfileStore.java), [`BaselineIntegrationService.java`](../app/src/main/java/com/example/speechpractice/BaselineIntegrationService.java), and isolated persistence tests.

**[Recommendation]** This task is lower priority than M2-T1 through M2-T3 and should not be bundled automatically. Preserve existing keys, baseline IDs, participant IDs, task/configuration matching, expiry behavior, and unreadable-history protection.

**[Proposed design]** If approved, add only additive metadata for new profiles: schema/profile version, algorithm version, declared device/microphone configuration identity, and calibration provenance. Define compatibility behavior for old profiles without rewriting them.

**[Proposed design]** Required tests: old-profile load, new-profile round-trip, participant isolation, task/configuration mismatch, duplicate-ID replacement, malformed history, failed commit, and unrelated-profile preservation.

**[Recommendation]** Acceptance criterion: no existing profile is deleted or overwritten except the current documented same-ID replacement behavior, and old profiles remain readable.

**[Recommendation]** Data-preservation precaution: do not execute this task against the user’s live preferences; require isolated test storage and a separately approved migration plan before any schema upgrade.

**[Requires Android-device verification]** Verify actual SharedPreferences commit/load behavior and device/microphone identity reporting if those fields are introduced.

### M2-T5 — Regression and acceptance test gate

**[Proposed design]** Objective: make G-01 and G-10 regressions difficult to reintroduce and separate software evidence from device/acoustic evidence.

**[Proposed design]** Exact files likely to change: existing focused JVM test files such as [`AudioMeasurementEngineTest.java`](../app/src/test/java/com/example/speechpractice/AudioMeasurementEngineTest.java), [`CalibrationAndRecommendationTest.java`](../app/src/test/java/com/example/speechpractice/CalibrationAndRecommendationTest.java), and a new focused test file only if necessary; no production implementation is implied by this audit.

**[Recommendation]** Preserve the existing 77-test baseline and run it before and after any approved implementation task. Add only narrow tests for the accepted behavior; do not rewrite unrelated tests.

**[Proposed design]** Acceptance criterion: JVM tests cover all pure integrity/calibration rules; Android-device checks cover actual lifecycle and permissions; physical microphone checks cover acoustic baseline and recording quality; reports identify the verification level for every result.

**[Recommendation]** Data-preservation precaution: tests must use synthetic fixtures, isolated application contexts, or disposable test stores and must not read/write the user’s existing preferences or Vosk model.

## 9. Acceptance criteria for the eventual Milestone 2 implementation

**[Recommendation]** Milestone 2 should not be considered complete until all of the following are met:

1. **[Recommendation]** A capture error cannot produce an accepted acoustic measurement through a later stopped callback.
2. **[Recommendation]** Normal stop, cancellation, release, route loss, repeated read error, and unexpected exception have distinguishable terminal outcomes.
3. **[Recommendation]** Accepted measurements retain sample count, sample rate, configuration, read-error count, capture duration, PCM-derived duration, and analysis eligibility or an equivalent auditable representation.
4. **[Recommendation]** Empty, too-short, truncated, inconsistent, or failed captures are represented as invalid/unavailable according to the approved policy and do not become valid-looking features.
5. **[Recommendation]** Immediate speech cannot silently become a valid automatic noise-floor calibration window.
6. **[Recommendation]** Calibration provenance distinguishes supplied, auto-collected, partial, rejected, and fallback states.
7. **[Recommendation]** Existing unavailable-vs-zero semantics remain unchanged.
8. **[Recommendation]** Existing `CalibrationProfileStore` keys, IDs, records, and compatibility behavior remain readable and are not migrated or overwritten without explicit authorization.
9. **[Recommendation]** JVM tests pass and cover the new state/calibration rules.
10. **[Requires Android-device verification]** Permission, `AudioRecord`, lifecycle, route, and callback behavior is verified on an Android device or emulator.
11. **[Requires physical microphone/acoustic verification]** Noise-floor and recording-quality behavior is checked using a real microphone under controlled acoustic scenarios.
12. **[Recommendation]** No acceptance statement claims real-device or physical-microphone verification based solely on source inspection or JVM tests.

## 10. Device-testing requirements

**[Requires Android-device verification]** Use a known Android device/emulator with API 26+ and record device model, OS version, app build/revision, permission state, selected input, actual routed input, sample rate, and test outcome.

**[Requires Android-device verification]** Test at minimum: permission denied; permission granted; default microphone; external route selected and verified; external route unavailable; route loss during capture; normal stop; immediate stop; repeated read error if inducible; activity background/foreground; release during capture; and repeated start/stop.

**[Requires physical microphone/acoustic verification]** Use controlled silence, steady background noise, immediate speech at start, quiet-then-speech, speech-then-silence, clipping/near-clipping input, short utterance, long utterance, and repeated placement/distance. Record the acoustic setup and do not treat the results as clinical validation.

**[Requires physical microphone/acoustic verification]** Compare PCM-derived duration and sample count with the reported capture metadata, inspect clipping and SNR flags, and verify that a failed/interrupted recording is not exported as a successful measurement.

## 11. Data-preservation and regression risks

**[Recommendation]** Do not uninstall the app, clear app data, delete or rename SharedPreferences, alter existing calibration-profile keys, overwrite profile history, or remove the Vosk model during Milestone 2 implementation or testing.

**[Recommendation]** Use isolated test contexts and synthetic profile IDs for persistence tests. Do not point tests at the developer’s live application data directory.

**[Recommendation]** Keep the existing `speechbridge_calibration_profiles` format readable. Any additive metadata must tolerate old records and must not make old profiles disappear merely because new metadata is absent.

**[Recommendation]** Preserve the completed Phases 1–5 architecture and existing measurement contracts. The narrowest safe correction is to gate analysis on capture integrity and make calibration provenance explicit, not to redesign storage, introduce dependencies, or refactor unrelated activities.

**[Verified limitation]** Any change to callback ordering, activity acceptance, calibration thresholds, or profile compatibility can affect existing practice history, research-session status, baseline integration, and exports. Regression testing must therefore include the current JVM suite, focused measurement-contract tests, baseline tests, and CSV tests.

## 12. Explicit unresolved questions

**[Unverified assumption]** What minimum recording duration is sufficient for each current exercise and each acoustic feature? The code currently accepts any non-empty sample array at the engine boundary.

**[Unverified assumption]** What tolerance between PCM-derived duration and elapsed capture duration is acceptable across Android devices and routes?

**[Unverified assumption]** Should a fallback `-60 dBFS` baseline remain numerically usable with an explicit limited flag, or should analysis requiring a measured baseline become unavailable when calibration is not valid?

**[Unverified assumption]** What quietness/stability thresholds are safe across expected rooms, microphones, distances, and speech onset patterns?

**[Unverified assumption]** Should an interrupted recording be retained as an auditable incomplete attempt, or should the UI offer a discard path while preserving only a status record? Any discard policy requires explicit data-preservation approval.

**[Unverified assumption]** What stable device/microphone configuration identifier can be obtained on supported Android versions without misrepresenting a route label as a durable hardware identity?

**[Unverified assumption]** Is profile schema/version metadata required in Milestone 2, or should profile hardening remain a later milestone after G-01 and G-10 are corrected?

**[Recommendation]** Resolve these questions before implementation acceptance criteria are frozen. They are decisions, not facts established by the current repository.

## 13. Final planning boundary

**[Verified existing implementation]** The audit found a real G-01 recording-integrity limitation and a real G-10 calibration-contamination limitation in the current source path. It also found missing sample/duration propagation, incomplete calibration provenance, and limited persistence test coverage.

**[Recommendation]** Prioritise M2-T1, M2-T2, and M2-T3 as the narrowest integrity/calibration scope. Treat M2-T4 as separately approvable because it touches persisted profile schema and user-data compatibility.

**[Verified existing implementation]** This report does not implement any correction, modify any source/test/configuration/dependency/firmware/user-data file, migrate any preference, or begin Milestone 3.

**[Recommendation]** Stop pending review and explicit implementation approval.
