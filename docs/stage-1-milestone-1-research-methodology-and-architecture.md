# SpeechBridge — Stage 1, Milestone 1
# Research Methodology and Architecture Decisions

**Status:** planning and documentation only  
**Repository revision reviewed:** `e9034bac133a18b368827dcaddd2dab75161378a` on `main`  
**Review date:** 2026-11-09  
**Scope boundary:** this document does not authorize or perform Milestone 2, hardware work, source-code changes, test changes, dependency changes, Gradle changes, Android configuration changes, firmware changes, database operations, data migration, or Git-history changes.

## Executive summary

**[Verified existing implementation]** SpeechBridge is an engineering prototype for structured speech practice with optional measurement channels. The repository describes a research question about whether synchronized audio, neck-vibration, surface-EMG, and visible mouth-movement measurements can provide more informative practice feedback than individual channels alone. The repository explicitly states that the application is not clinically validated and does not diagnose or replace professional care. Evidence: [`README.md`](../README.md), [`docs/phase3-measurement-model.md`](phase3-measurement-model.md), [`docs/phase4-ble-integration.md`](phase4-ble-integration.md).

**[Verified existing implementation]** The current software can perform local phone-microphone capture and calculate acoustic summaries, can calculate camera-derived visible geometry proxies when the camera provider is available, and contains wearable packet, sequence, quality, and clock-synchronisation foundations. The current build does not establish that an accelerometer or sEMG device is physically connected or that wearable measurements have been validated. Evidence: [`AudioMeasurementEngine.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementEngine.java), [`CameraMouthGeometry.java`](../app/src/main/java/com/example/speechpractice/CameraMouthGeometry.java), [`WearableProtocol.java`](../app/src/main/java/com/example/speechpractice/WearableProtocol.java), [`WearableBleManager.java`](../app/src/main/java/com/example/speechpractice/WearableBleManager.java), [`firmware/CMakeLists.txt`](../firmware/CMakeLists.txt).

**[Recommendation]** Milestone 1 should define a research record as a provenance-first session: identity, protocol and software versions, participant pseudonym, task/condition, source configuration, lifecycle state, per-source observation status, quality evidence, timestamp domains, derived-feature algorithm versions, operator notes, and export provenance. A numeric result without these fields should not be treated as a reproducible research observation.

**[Recommendation]** The pre-hardware demonstration should retain the current source-code microphone path and explicitly label camera proxies, simulated wearable records, and unavailable physical channels. It should demonstrate real workflows and reproducible exports without implying that simulated or unavailable values came from a wearable. **[Recommendation]** Any runtime result must be described separately from source-code inspection, JVM unit-test evidence, actual Android-device verification, and physical-wearable verification.

**[Recommendation]** Do not migrate persistence during this planning milestone. For the current small demonstration, preserve the existing SharedPreferences data and compatibility behavior. For a later research-scale implementation, use a transactional SQLite-backed repository after a separately approved migration design. Room is not selected automatically: it is a possible later abstraction, but adding it would introduce a dependency, schema/migration work, and compatibility risk that are outside this milestone.

**[Requires professional or ethics review]** Any human-participant study, collection of identifiable or sensitive speech data, consent wording, retention period, data-sharing plan, or clinical interpretation requires review by the responsible supervisor and the applicable institutional or ethics process before collection.

## Research objective and proposed research questions

### Objective

**[Verified existing implementation]** The repository’s stated research question is whether synchronized audio, neck-vibration, surface-EMG, and visual mouth-movement measurements can provide more informative feedback during structured speech practice than individual channels alone. The scope is exploratory engineering and measurement-method development, not diagnosis or treatment. Evidence: [`README.md`](../README.md), sections “Why I built it” and “Research and validation”.

**[Recommendation]** Reframe the near-term objective as: “Determine whether SpeechBridge can acquire, label, quality-check, synchronize, persist, and export multimodal practice observations with enough provenance for technical repeatability, before making claims about clinical usefulness.” This objective is measurable with the existing software and does not require assuming that the future hardware is accurate.

### Proposed research questions

**[Proposed design]** RQ1 — Can a defined microphone practice protocol be repeated on the same phone with stable recording metadata, acoustic feature extraction, quality flags, and export structure?

**[Proposed design]** RQ2 — Under controlled software fixtures, do the measurement contracts preserve the distinction between available, poor-quality, invalid, unsupported, disconnected, permission-denied, and unavailable observations without converting missing values into zeros?

**[Proposed design]** RQ3 — When the same input is processed repeatedly with the same algorithm version, are the derived acoustic, camera-proxy, and future wearable features deterministic within documented numerical tolerance?

**[Proposed design]** RQ4 — Can the system preserve the relationship between source acquisition time, Android receipt time, synchronisation estimate, and timing uncertainty without substituting BLE arrival time for source acquisition time?

**[Requires hardware validation]** RQ5 — After an approved wearable exists, are accelerometer and sEMG recordings sufficiently repeatable across repeated placements, sessions, and known input conditions to support an engineering ablation study?

**[Requires hardware validation]** RQ6 — Does adding a validated extra channel provide information that is complementary to the microphone under a pre-registered task and analysis plan? This question should not be answered from protocol fixtures or simulated wearable values.

**[Requires professional or ethics review]** RQ7 — If human participants are involved, are the task burden, comfort, consent process, privacy controls, and interpretation appropriate for the participant population and study setting?

### Scope exclusions

**[Verified existing implementation]** SpeechBridge does not currently claim diagnosis, treatment efficacy, improved speech outcomes, vocal-fold measurement, tongue-position measurement, or clinical articulation accuracy. Evidence: [`README.md`](../README.md), [`app/src/main/res/layout/activity_faq.xml`](../app/src/main/res/layout/activity_faq.xml), [`app/src/main/res/layout/activity_safety.xml`](../app/src/main/res/layout/activity_safety.xml).

**[Recommendation]** Do not use the terms “clinical improvement”, “diagnosis”, “vocal-fold activity”, “speech correctness”, or “recovery” as outcomes unless an external validation and professional interpretation plan has been approved.

## Existing architecture assessment

### Software boundaries

**[Verified existing implementation]** The Android application is a Java `:app` module. UI activities coordinate lessons, practice, review, research screens, camera access, microphone capture, and BLE access. Measurement contracts are represented by explicit enums and small data classes. Evidence: [`app/build.gradle.kts`](../app/build.gradle.kts), [`MeasurementSource.java`](../app/src/main/java/com/example/speechpractice/MeasurementSource.java), [`MeasurementType.java`](../app/src/main/java/com/example/speechpractice/MeasurementType.java), [`MeasurementStatus.java`](../app/src/main/java/com/example/speechpractice/MeasurementStatus.java), [`MeasurementQuality.java`](../app/src/main/java/com/example/speechpractice/MeasurementQuality.java).

**[Verified existing implementation]** The current architecture has three important layers: source-specific acquisition or processing, common measurement records, and activity/store/export consumers. The common record enforces source/type compatibility, finite available values, units, quality, optional confidence, and explicit unavailable statuses. Evidence: [`MeasurementRecord.java`](../app/src/main/java/com/example/speechpractice/MeasurementRecord.java), [`AttemptMeasurementSet.java`](../app/src/main/java/com/example/speechpractice/AttemptMeasurementSet.java), [`CsvResearchExporter.java`](../app/src/main/java/com/example/speechpractice/CsvResearchExporter.java).

**[Verified existing implementation]** The firmware directory is a portable C++17 protocol core and packet-codec test target, not a board implementation. Evidence: [`firmware/CMakeLists.txt`](../firmware/CMakeLists.txt), [`firmware/tests/PacketCodecTest.cpp`](../firmware/tests/PacketCodecTest.cpp).

### Runtime verification boundaries

**[Recommendation]** Use four separate evidence labels throughout future demonstrations and reports: `SOURCE_IMPLEMENTATION` for inspected code and configuration; `UNIT_TESTED_BEHAVIOUR` for behaviour exercised by JVM or protocol tests; `ANDROID_DEVICE_VERIFIED` for behaviour observed on a real Android device or running emulator; and `PHYSICAL_WEARABLE_VERIFIED` for behaviour observed with an actual connected wearable and sensor hardware.

**[Verified existing implementation]** The Milestone 0 baseline established source-level configuration, 77 passing JVM tests, and a successful Android debug build. It did not establish real-device microphone, camera, runtime-permission, BLE, or UI behaviour, and it did not establish any physical-wearable behaviour. Evidence: [`docs/milestone-0-baseline-report.md`](milestone-0-baseline-report.md).

**[Recommendation]** A source-code implementation or passing unit test must not be described as Android-device verification, and an Android-device result must not be described as physical-wearable verification. Each demonstration result should state which evidence label supports it.

### Current research-session model

**[Verified existing implementation]** `ResearchSession` currently stores a session ID, condition, exercise type, start/end wall-clock milliseconds, completion flag, microphone measurement, accelerometer summary, EMG summary, measurement states, and notes. Evidence: [`ResearchSession.java`](../app/src/main/java/com/example/speechpractice/ResearchSession.java).

**[Verified existing implementation]** `ResearchSessionStore` serializes sessions as a JSON array under the single SharedPreferences key `sessions` in `speechbridge_research_sessions`. It appends a serialized session, commits the entire array, and skips invalid entries during load. Evidence: [`ResearchSessionStore.java`](../app/src/main/java/com/example/speechpractice/ResearchSessionStore.java).

**[Recommendation]** Treat this model as a compatibility baseline, not as a complete research-grade schema. Its current fields do not fully preserve source configuration, software/algorithm versions, raw or derived provenance, per-record timestamp domains, synchronisation uncertainty, packet-loss summaries, consent/retention state, or a structured session lifecycle.

### Existing measurement pipeline

**[Verified existing implementation]** The microphone path captures PCM locally, passes PCM16 samples to `AudioMeasurementEngine`, and calculates RMS dBFS, peak dBFS, noise floor, SNR, clipping, detected speech activity, pauses, pitch estimates, pitch variability, pitch confidence, quality, quality flags, and speech intervals. Evidence: [`AudioMeasurementEngine.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementEngine.java), [`AudioMeasurementResult.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementResult.java), [`AudioCaptureManager.java`](../app/src/main/java/com/example/speechpractice/AudioCaptureManager.java).

**[Verified existing implementation]** The audio engine is a pure PCM analysis component and documents that it does not amplify, store, or upload audio. Its quality classification is based on engineering thresholds such as clipping, SNR, quietness, and detected activity. Evidence: [`AudioMeasurementEngine.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementEngine.java).

**[Verified existing implementation]** The camera path derives ratios and relative geometry from visible face/lip contours, including lip closure, separation, spread, rounding, mouth opening, and lower-face displacement proxies. The semantics explicitly reject unsupported measurements such as tongue position, lip-to-teeth contact, isolated jaw movement, and temporal movement measures not calculated by the provider. Evidence: [`CameraMouthGeometry.java`](../app/src/main/java/com/example/speechpractice/CameraMouthGeometry.java), [`CameraMeasurementSemantics.java`](../app/src/main/java/com/example/speechpractice/CameraMeasurementSemantics.java).

**[Verified existing implementation]** The wearable path defines packet types for status, errors, time synchronisation, accelerometer batches, and sEMG batches, with protocol version, sequence, device timestamp, payload limits, CRC handling, and source-specific packet decoding. Evidence: [`WearableProtocol.java`](../app/src/main/java/com/example/speechpractice/WearableProtocol.java), [`WearablePacketDecoder.java`](../app/src/main/java/com/example/speechpractice/WearablePacketDecoder.java), [`WearablePacketEncoder.java`](../app/src/main/java/com/example/speechpractice/WearablePacketEncoder.java).

**[Verified existing implementation]** BLE management contains connection, notification, status, sequence, and clock-synchronisation hooks, but the repository documentation states that the shipped Research Workspace does not currently supply a processing configuration that produces processed BLE windows in the shipped UI. Evidence: [`WearableBleManager.java`](../app/src/main/java/com/example/speechpractice/WearableBleManager.java), [`docs/phase4-ble-integration.md`](phase4-ble-integration.md).

**[Verified existing implementation]** The current `CsvResearchExporter` supports the attempt/measurement export model: it writes attempt metadata, source configuration, measurement type/value/unit, acquisition and window timestamps, receipt timestamp, quality, confidence, status, limitations, end time, and source status detail. It adds explicit unavailable rows for missing accelerometer and sEMG data and preserves zero as distinct from null/empty. Evidence: [`CsvResearchExporter.java`](../app/src/main/java/com/example/speechpractice/CsvResearchExporter.java), [`CsvResearchExporterTest.java`](../app/src/test/java/com/example/speechpractice/CsvResearchExporterTest.java), [`docs/phase3-measurement-model.md`](phase3-measurement-model.md).

**[Verified existing limitation — G-04]** Research sessions stored through [`ResearchSessionStore.java`](../app/src/main/java/com/example/speechpractice/ResearchSessionStore.java) are not yet fully represented in the current CSV export workflow. The current exporter does not necessarily export every session held in `ResearchSessionStore`; therefore, research-session export is not complete and a successful attempt/measurement export must not be described as a complete export of all persisted research sessions.

### Existing limitations

**[Verified existing implementation]** Wall-clock milliseconds are used for research-session start/end and several legacy measurement records, while the newer common measurement record supports producer-reported monotonic acquisition time, monotonic window bounds, and Android wall-clock receipt time. These are not yet unified into a single session-wide timestamp/provenance model. Evidence: [`ResearchSession.java`](../app/src/main/java/com/example/speechpractice/ResearchSession.java), [`MeasurementRecord.java`](../app/src/main/java/com/example/speechpractice/MeasurementRecord.java), [`CsvResearchExporter.java`](../app/src/main/java/com/example/speechpractice/CsvResearchExporter.java).

**[Verified existing implementation]** The current clock synchroniser fits a linear device-to-Android monotonic mapping from time-sync observations and retains an estimated round-trip time, but the repository states that accuracy has not been experimentally established. Evidence: [`DeviceClockSynchronizer.java`](../app/src/main/java/com/example/speechpractice/DeviceClockSynchronizer.java), [`docs/phase4-ble-integration.md`](phase4-ble-integration.md).

**[Verified existing implementation]** The current research session JSON does not serialize every field available in the newer `MeasurementRecord` and `AttemptMeasurementSet` models. In particular, the current `ResearchSessionStore` serialization is a separate, smaller persistence path and should not be assumed to preserve sample-level timing, source configuration, algorithm provenance, or all quality fields. Evidence: [`ResearchSessionStore.java`](../app/src/main/java/com/example/speechpractice/ResearchSessionStore.java), [`MeasurementRecord.java`](../app/src/main/java/com/example/speechpractice/MeasurementRecord.java), [`AttemptMeasurementSet.java`](../app/src/main/java/com/example/speechpractice/AttemptMeasurementSet.java).

**[Verified existing implementation]** The current SharedPreferences store appends the full session history JSON on each save and has no explicit schema version, migration registry, transaction across multiple stores, retention policy, or bounded raw-sample strategy. Evidence: [`ResearchSessionStore.java`](../app/src/main/java/com/example/speechpractice/ResearchSessionStore.java).

**[Unverified assumption]** A future research workload containing many sessions or high-rate wearable samples would outgrow the practical and operational safety of one JSON array in SharedPreferences. This should be confirmed with an expected-session-volume and sample-retention estimate before any migration is approved.

## Measurement definitions and limitations

### Measurement provenance classes

**[Recommendation]** Every research value should carry one explicit provenance class, with the following controlled vocabulary. Camera data requires an additional observation hierarchy: the camera frame is raw input; detected landmarks and contours are intermediate derived observations; geometric ratios and mouth-movement proxies are derived features.

- **[Recommendation]** `OBSERVED_RAW`: a value directly produced by a device or acquisition API, such as PCM samples, a camera frame, an accelerometer sample, or an sEMG ADC sample. The observation must retain source identity, acquisition time/domain, configuration, and quality evidence.
- **[Recommendation]** `INTERMEDIATE_DERIVED_OBSERVATION`: a software-detected representation of raw input that remains an input to later feature calculation, such as detected camera landmarks or contours. It must reference the raw observation/frame, detector/version, and detection quality.
- **[Recommendation]** `DERIVED_FEATURE`: a value calculated from one or more observations by a named algorithm version, such as RMS dBFS, pitch estimate, speech-active duration, camera geometric ratio or mouth-movement proxy, acceleration RMS, or sEMG envelope RMS. It must reference its input window or observation set and algorithm version.
- **[Recommendation]** `QUALITY_INDICATOR`: a flag, category, confidence, or engineering reliability estimate describing data usability, such as clipping, low SNR, missing samples, irregular sampling, unstable baseline, poor lighting, or insufficient signal. It is not a clinical outcome.
- **[Recommendation]** `SIMULATED`: a value generated by a fixture, deterministic scenario, software demo generator, or test harness rather than a physical sensor. It must identify the generator and scenario and must never be exported as an observed wearable value.
- **[Recommendation]** `UNAVAILABLE`: a required or optional source did not produce an observation because it was disconnected, unsupported, permission-denied, not applicable, not configured, failed, or otherwise absent. It must contain a status and explanation, with numeric value absent.
- **[Recommendation]** `USER_REPORTED`: an explicit participant or operator report, such as comfort, fatigue, or self-assessment. It must not be represented as a sensor measurement.

### Acoustic audio

**[Verified existing implementation]** The phone microphone measures acoustic pressure as represented by the device’s PCM input path; the current features are digital relative measures and estimates, not calibrated room sound pressure or direct measures of speech intelligibility, effort, vocal-fold activity, or recovery. Evidence: [`AudioMeasurementEngine.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementEngine.java), [`README.md`](../README.md), [`docs/phase3-measurement-model.md`](phase3-measurement-model.md).

**[Verified existing implementation]** Current calculated acoustic features include RMS dBFS, peak dBFS, noise-floor estimate, SNR estimate, clipping flag, detected speech duration, pause count/duration, estimated fundamental-frequency summary, pitch confidence, and quality flags. Evidence: [`AudioMeasurementResult.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementResult.java).

**[Recommendation]** Defensible initial acoustic outcomes are recording duration, speech-active duration, pause timing, relative RMS/peak dBFS, clipping incidence, estimated pitch summary, and algorithm-level quality indicators, provided the report states the microphone/device, sampling configuration, room/task protocol, and limitations. These are engineering observables or derived features, not clinical endpoints.

**[Requires external validation]** Absolute loudness, speech intelligibility, articulation correctness, dysarthria severity, vocal effort, vocal-fold behavior, and therapeutic improvement require calibrated instruments, validated reference measures, or professional assessment outside the current software.

### Mechanical vibration

**[Verified existing implementation]** The intended accelerometer channel represents mechanical motion/vibration near the neck, with packet and processing foundations for timestamped samples. The repository does not establish that the current software has a connected physical neck sensor or that the signal is a direct measure of vocal-fold motion. Evidence: [`README.md`](../README.md), [`AccelerometerSample.java`](../app/src/main/java/com/example/speechpractice/AccelerometerSample.java), [`AccelerometerProcessor.java`](../app/src/main/java/com/example/speechpractice/AccelerometerProcessor.java), [`docs/phase4-ble-integration.md`](phase4-ble-integration.md).

**[Recommendation]** Initial mechanical outcomes should be limited to sample continuity, sampling interval regularity, axis/unit metadata, calibrated or declared acceleration units, windowed amplitude/RMS, spectral or envelope features only after their algorithm is specified, packet-loss indicators, and placement/session repeatability. Avoid naming these values “vocal-fold vibration” unless an external reference validates that interpretation.

**[Requires hardware validation]** Sensor sensitivity, placement coupling, orientation, skin contact, noise floor, saturation, calibration, battery/transport effects, and the relationship between a neck accelerometer signal and any speech event require physical hardware experiments.

### Surface EMG

**[Verified existing implementation]** The intended sEMG channel represents electrical activity recorded beneath surface electrodes. The repository contains sample/configuration and processing foundations but no connected biopotential front end or evidence of validated human sEMG acquisition. Evidence: [`SemgSample.java`](../app/src/main/java/com/example/speechpractice/SemgSample.java), [`SemgProcessor.java`](../app/src/main/java/com/example/speechpractice/SemgProcessor.java), [`firmware/include/speechbridge/SemgAcquisition.hpp`](../firmware/include/speechbridge/SemgAcquisition.hpp), [`README.md`](../README.md).

**[Recommendation]** Initial sEMG outcomes should be limited to declared ADC/electrical units, sample continuity, baseline stability, noise/saturation indicators, windowed envelope/RMS features, and repeatability under documented electrode placement. Keep electrode configuration, channel count, gain/filter settings, reference/ground arrangement, and safety notes as provenance fields.

**[Requires hardware validation]** Electrode placement, skin preparation, motion artifact, mains interference, amplifier safety, gain/filter response, cross-talk, baseline stability, and physiological interpretation require hardware validation and appropriate technical supervision.

### Camera-visible movement

**[Verified existing implementation]** The camera path receives camera frames, detects face/lip landmarks or contours as intermediate derived observations, and produces relative geometric proxies as derived features. It cannot see tongue position inside the mouth, establish lip-to-teeth contact, isolate jaw motion from the available contours, or infer vocal-fold activity. Evidence: [`CameraMouthGeometry.java`](../app/src/main/java/com/example/speechpractice/CameraMouthGeometry.java), [`CameraMeasurementSemantics.java`](../app/src/main/java/com/example/speechpractice/CameraMeasurementSemantics.java), [`README.md`](../README.md).

**[Recommendation]** Treat camera values as `DERIVED_FEATURE` values from visible landmarks, with frame/landmark availability, lighting/tracking flags, camera-facing/configuration metadata, and a clear “proxy” label. Do not merge them with acoustic or wearable measures into an unexplained score.

## Data provenance and session lifecycle

### Required provenance envelope

**[Recommendation]** A future research-session record should contain at least:

1. **[Recommendation]** `session_id`, `attempt_id`, `participant_pseudonym`, and a non-identifying protocol/run identifier.
2. **[Recommendation]** Protocol name/version, task or lesson ID/version, condition name, prompt ID/version, exercise type, and operator/app mode.
3. **[Recommendation]** App build identifier, Git revision or release identifier, schema version, algorithm versions, and export format version.
4. **[Recommendation]** Device model/OS, app permissions relevant to the sources, microphone/camera configuration, wearable identity/configuration when present, and declared calibration references.
5. **[Recommendation]** Session lifecycle timestamps and state transitions, including start, source initialization, task start, task end, finalization, failure/cancellation, and export time where relevant.
6. **[Recommendation]** Per-source records with provenance class, source status, quality indicators, feature/value/unit, input window or observation references, acquisition timestamp/domain, receipt timestamp, synchronisation mapping/version, and uncertainty.
7. **[Recommendation]** Participant/operator notes, comfort or safety reports, deviations from protocol, consent/withdrawal reference, retention class, and data-sharing restrictions without placing direct identity in the measurement table.

### Session lifecycle

**[Recommendation]** Use explicit lifecycle states rather than a single boolean `completed`:

`CREATED → PREPARING → READY → RECORDING → FINALIZING → COMPLETED`

with terminal or auditable alternatives `CANCELLED`, `FAILED`, `INVALID`, and `WITHDRAWN`.

**[Recommendation]** A session may be `COMPLETED` even when an optional channel is unavailable, provided the protocol defines that channel as optional and the session records the unavailability. A session should be `INVALID` when a required protocol condition or integrity condition fails. `FAILED` should describe an operational failure; `CANCELLED` should describe an intentional stop; `WITHDRAWN` should trigger the approved withdrawal/retention procedure.

**[Recommendation]** Preserve partial sessions as partial records when safe and consent permits. Do not silently discard an incomplete session or silently convert missing source data into zeros. Record the last valid lifecycle state, completed steps, failure/cancellation reason, source statuses, and whether the record is eligible for a particular analysis.

**[Verified existing implementation]** The current attempt and measurement models already retain several incomplete-session indicators, including status, completed steps, activity attempts, skipped steps, end time, per-source status, and explicit unavailable export rows. Evidence: [`AttemptMeasurementSet.java`](../app/src/main/java/com/example/speechpractice/AttemptMeasurementSet.java), [`AttemptSourceStatus.java`](../app/src/main/java/com/example/speechpractice/AttemptSourceStatus.java), [`CsvResearchExporter.java`](../app/src/main/java/com/example/speechpractice/CsvResearchExporter.java).

**[Recommendation]** Add an analysis-eligibility decision as metadata in a future design rather than inferring it from `completed`. Examples are `ELIGIBLE_FOR_AUDIO_FEATURE_ANALYSIS`, `INELIGIBLE_REQUIRED_AUDIO_MISSING`, `ELIGIBLE_FOR_PROTOCOL_TIMING_ONLY`, and `REQUIRES_REVIEW`.

### Session identifiers and versioning

**[Recommendation]** Use a generated opaque session ID that is unique without containing a participant name, date of birth, or other direct identifier. Use separate attempt/run IDs for repeated tasks. A participant pseudonym should be stored separately from identity linkage, with the linkage kept outside the research export.

**[Recommendation]** Version four things independently: `schema_version` for persisted structure, `protocol_version` for task/condition procedure, `algorithm_version` for each derived feature family, and `export_version` for serialized output. A Git revision or signed release ID should supplement, not replace, these semantic versions.

**[Recommendation]** Do not infer version from the app display version alone. A reproducible record needs the exact algorithm and protocol version used to create a value.

## Timestamp and synchronisation policy

### Timestamp domains

**[Verified existing implementation]** The common measurement record distinguishes producer-reported monotonic acquisition time, optional monotonic window bounds, and Android wall-clock receipt time. Its documentation explicitly says receipt time is not a substitute for acquisition time. Evidence: [`MeasurementRecord.java`](../app/src/main/java/com/example/speechpractice/MeasurementRecord.java).

**[Recommendation]** Preserve these domains as separate fields:

- `source_acquisition_monotonic`: source/device monotonic ticks or a declared source clock unit.
- `android_receipt_monotonic`: Android monotonic time when the app received the record.
- `android_wall_clock_utc`: wall-clock time for human-readable correlation and export, with an explicit UTC/offset policy.
- `window_start` and `window_end`: the source domain used to calculate an aggregate.
- `mapped_android_monotonic`: an estimated Android monotonic time only when a valid synchronisation mapping exists.
- `uncertainty_ns`: estimated timing uncertainty or an explicit unknown state.

**[Recommendation]** Use Android monotonic time for within-device ordering and durations because it is not expected to jump when the wall clock changes. Use UTC wall-clock time only for external correlation and human-readable records. Store the original source timestamp and mapping metadata rather than replacing it with a converted timestamp.

### Synchronisation

**[Verified existing implementation]** The BLE protocol contains time-sync request/response types, and `DeviceClockSynchronizer` fits a linear mapping from device timestamps to Android monotonic time using observations and an estimated round-trip interval. Evidence: [`WearableProtocol.java`](../app/src/main/java/com/example/speechpractice/WearableProtocol.java), [`DeviceClockSynchronizer.java`](../app/src/main/java/com/example/speechpractice/DeviceClockSynchronizer.java), [`docs/phase4-ble-integration.md`](phase4-ble-integration.md).

**[Recommendation]** A synchronisation record should retain request time, response/echo time, source device time, Android send/receive monotonic times, estimated round-trip, mapping slope/intercept, observation count, fit validity, mapping version, and uncertainty. Each converted wearable feature should reference the mapping used.

**[Recommendation]** If synchronisation is unavailable or invalid, retain the source timestamp and Android receipt timestamp separately and mark cross-source alignment as `UNKNOWN` or `UNALIGNED`. Never substitute BLE arrival time for acquisition time and never present an estimated alignment as observed fact.

**[Requires hardware validation]** The actual clock drift, BLE latency distribution, packet reordering behavior, and accuracy of the linear mapping require a real wearable and a timing validation procedure.

### Timing validity rules

**[Recommendation]** Reject or flag negative, impossible, duplicate, out-of-order, or incomplete timestamp windows. Preserve the original record and the rejection reason when safe. For a derived window, record the exact input bounds and whether the window contains gaps or irregular sampling.

**[Verified existing implementation]** The common measurement record rejects negative timestamps, incomplete windows, reversed windows, and simultaneous point-plus-window timestamps. The quality model can report missing samples and irregular sampling for accelerometer and sEMG windows. Evidence: [`MeasurementRecord.java`](../app/src/main/java/com/example/speechpractice/MeasurementRecord.java), [`SignalQualityAssessment.java`](../app/src/main/java/com/example/speechpractice/SignalQualityAssessment.java).

## Sensor quality, missing data, and validity

**[Verified existing implementation]** The status vocabulary includes `AVAILABLE`, `UNAVAILABLE`, `DISCONNECTED`, `PERMISSION_DENIED`, `POOR_SIGNAL`, `UNSUPPORTED`, `NOT_APPLICABLE`, and `FAILURE`; available values must be finite and unavailable values must not carry a numeric value or unit. Evidence: [`MeasurementStatus.java`](../app/src/main/java/com/example/speechpractice/MeasurementStatus.java), [`MeasurementRecord.java`](../app/src/main/java/com/example/speechpractice/MeasurementRecord.java).

**[Verified existing implementation]** Quality is represented as `EXCELLENT`, `GOOD`, `LIMITED`, `POOR`, or `UNKNOWN`, with optional confidence and detail. Audio quality uses clipping, SNR, quietness, activity, and pitch-estimator flags; camera quality uses face/contour availability and limited lighting/tracking indicators; sample-window quality uses missing fraction, interval regularity, saturation, baseline stability, noise, and signal sufficiency. Evidence: [`MeasurementQuality.java`](../app/src/main/java/com/example/speechpractice/MeasurementQuality.java), [`SignalQualityAssessment.java`](../app/src/main/java/com/example/speechpractice/SignalQualityAssessment.java).

**[Recommendation]** Separate three concepts in analysis and export: source availability, signal quality, and analysis eligibility. A source can be available but poor quality; unavailable but not required; or available and usable for one feature but not another.

**[Recommendation]** Represent missing data with a null/absent numeric value plus a controlled status and detail. Do not use zero for missing, disconnected, unsupported, or permission-denied measurements. Preserve zero when zero is an actual observed or derived value.

**[Recommendation]** Preserve raw quality evidence where possible instead of retaining only a final quality category. For example, retain missing fraction, irregular interval fraction, clipping, saturation, lighting/tracking flags, baseline stability, and algorithm thresholds/version so later reviewers can audit the category.

**[Recommendation]** Define recording validity at two levels: source validity and session validity. Source validity should state whether a source produced usable data for a specified feature/window. Session validity should state whether the protocol’s required steps, timing, consent, and integrity conditions were satisfied.

**[Unverified assumption]** The thresholds currently used by the audio and sample-window quality functions are engineering heuristics, not validated cutoffs for participants or clinical interpretation. This follows from the code comments and repository limitations, but their practical behavior should be characterized with fixtures before being used as exclusion criteria.

## Storage architecture comparison and recommendation

### Current SharedPreferences approach

**[Verified existing implementation]** Current research sessions are stored as one JSON array in the `speechbridge_research_sessions` SharedPreferences file. Other application state also uses SharedPreferences stores, including course progress, reviews, calibration profiles, practice baselines, and onboarding. Evidence: [`ResearchSessionStore.java`](../app/src/main/java/com/example/speechpractice/ResearchSessionStore.java), [`CourseProgressStore.java`](../app/src/main/java/com/example/speechpractice/CourseProgressStore.java), [`ReviewStore.java`](../app/src/main/java/com/example/speechpractice/ReviewStore.java), [`CalibrationProfileStore.java`](../app/src/main/java/com/example/speechpractice/CalibrationProfileStore.java), [`PracticeBaselineStore.java`](../app/src/main/java/com/example/speechpractice/PracticeBaselineStore.java).

**[Recommendation]** SharedPreferences is acceptable for the current pre-hardware demonstration because expected data volume is small, the existing application already depends on it, no database dependency is required, and preserving compatibility is safer than an unapproved migration.

**[Recommendation]** SharedPreferences is not a good long-term store for high-rate samples, many sessions, concurrent writers, selective queries, transactional multi-table updates, or large raw-audio metadata. The current single-array append pattern rewrites the history and makes corruption, growth, and partial-update handling increasingly important.

### Direct SQLite

**[Recommendation]** Direct SQLite would provide local transactional writes, indexed queries, normalized session/source/sample tables, explicit schema versioning, and better growth characteristics without necessarily adding a third-party persistence dependency. It increases implementation surface, requires SQL/schema testing, and places migration and query correctness responsibilities directly on the project.

**[Recommendation]** Direct SQLite is a strong post-demonstration option if the project wants a minimal dependency footprint and has the capability to own schema and migration code. It should not be introduced until a migration plan protects all existing SharedPreferences data.

### Room

**[Recommendation]** Room would provide typed entities/DAOs, compile-time query checking, observable access patterns, and structured migration support. It would also add AndroidX Room dependencies, annotations, generated code, schema management, and a migration/test burden. It is not automatically preferable merely because it is modern or familiar.

**[Recommendation]** Room should be selected only if the team accepts the dependency/configuration change, commits to exported schema files and migration tests, and needs its typed repository benefits. That decision is outside this documentation-only milestone.

### Recommended persistence decision

**[Recommendation]** Use a two-stage persistence policy:

1. **[Recommendation]** For the current pre-hardware demonstration, retain SharedPreferences and preserve all existing keys and JSON compatibility. Add no database and do not migrate data as part of Milestone 1.
2. **[Recommendation]** For a later research-scale acquisition system, migrate research sessions and high-rate source records to a transactional SQLite-backed repository with explicit schema versions, separate session/source/window tables, integrity checks, and export reproducibility. Decide between direct SQLite and Room only after measuring expected volume and approving dependency/migration work.

**[Recommendation]** Do not store raw audio or high-rate raw samples inside a single SharedPreferences JSON value. If retention of raw observations becomes necessary, use a separately governed file/object store with metadata references and a database index, subject to consent, encryption, retention, and export decisions.

## Data preservation and migration principles

**[Verified existing implementation]** The manifest enables Android backup and the Milestone 0 inventory identified SharedPreferences stores and internal Vosk model files as preservation-relevant app data. Evidence: [`AndroidManifest.xml`](../app/src/main/AndroidManifest.xml), [`backup_rules.xml`](../app/src/main/res/xml/backup_rules.xml), [`data_extraction_rules.xml`](../app/src/main/res/xml/data_extraction_rules.xml), [`docs/milestone-0-baseline-report.md`](milestone-0-baseline-report.md).

**[Recommendation]** No planning or future implementation should uninstall the app, clear app data, delete preferences, overwrite existing JSON, or rename existing keys without an approved backup and migration procedure.

**[Recommendation]** Any future schema migration should be additive where practical, preserve unknown fields, write to a new versioned representation before replacing the old one, verify counts/checksums or record totals, retain a recoverable backup, and provide a rollback or read-only recovery path.

**[Recommendation]** Migration tests should cover empty stores, existing historical stores, malformed entries, partially written entries, unknown future fields, duplicate IDs, time values, unavailable-source records, and preservation of explicit zero values.

**[Recommendation]** Keep identity linkage separate from pseudonymous research records. A migration should not broaden the data collected or make a previously local pseudonym directly identifying.

**[Recommendation]** Preserve the existing SharedPreferences stores even if a future SQLite/Room store is introduced for new research records. Read-only compatibility or an explicit export/import audit should precede any deprecation.

## Raw audio persistence assessment

**[Verified existing implementation]** The current audio measurement engine processes PCM in memory and documents that it does not amplify, store, or upload audio. The research export is summary/metadata-oriented and does not automatically treat raw audio as research data. Evidence: [`AudioMeasurementEngine.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementEngine.java), [`docs/phase3-measurement-model.md`](phase3-measurement-model.md), [`CsvResearchExporter.java`](../app/src/main/java/com/example/speechpractice/CsvResearchExporter.java).

**[Recommendation]** Raw audio persistence must not be a prerequisite for the initial demonstration. The demonstration can prove microphone acquisition, feature calculation, quality handling, session persistence, retrieval, and export using ephemeral PCM processing plus derived summaries.

**[Recommendation]** If raw audio is later retained, record consent scope, file format/sample rate, encryption/access controls, file checksum, session linkage, retention class, deletion/withdrawal behavior, export policy, and whether the file is a raw observation or a derived artifact. Avoid automatic retention by default.

**[Requires professional or ethics review]** Speech recordings can be sensitive personal data and may expose identity, health context, or third-party voices. Collection, storage, sharing, transcription, cloud processing, and deletion require an approved privacy and ethics plan.

**[Recommendation]** If audio is retained for reproducibility, prefer an explicit participant/operator choice and a separate consent-controlled recording mode. If it is not retained, preserve enough feature configuration, algorithm version, and quality metadata to explain why exact reprocessing is impossible.

**[Recommendation]** A developer-operated microphone smoke test may include the developer’s own human speech. Treat that as private engineering verification with controlled handling, not automatically as human-participant research. Do not retain, share, or analyse human speech for research claims without appropriate supervisor and institutional guidance, approved consent where applicable, and an approved privacy/retention plan.

## Research validity and evaluation strategy

### Software-only evaluation before hardware

**[Recommendation]** Before hardware exists, evaluate deterministic software behavior using fixed PCM fixtures, camera-landmark fixtures, packet fixtures, timestamp/synchronisation fixtures, malformed-packet cases, missing-data cases, and simulated wearable scenarios whose provenance is explicitly `SIMULATED`.

**[Recommendation]** Report repeatability as software repeatability: same input, same configuration, same algorithm version, same expected output within tolerance. Do not report it as biological, sensor, clinical, or human-participant validity.

**[Verified existing implementation]** The current unit tests already cover audio processing, camera geometry/gating/buffering, measurement contracts, CSV export, session records, recommendations, and wearable protocol behavior. The Milestone 0 baseline recorded 77 passing JVM tests at the reviewed revision. Evidence: [`app/src/test/java/com/example/speechpractice`](../app/src/test/java/com/example/speechpractice), [`docs/milestone-0-baseline-report.md`](milestone-0-baseline-report.md).

### Hardware-readiness evaluation

**[Recommendation]** After hardware is available, use a staged validation plan: electrical and safety checks; static calibration; timestamp and packet-loss tests; controlled mechanical input; sEMG noise/baseline and placement tests; repeated placement/session tests; then synchronized speech tasks. Keep the acceptance criteria for each stage separate.

**[Requires hardware validation]** Hardware acceptance should include observed sample rate, timing error, packet loss/reordering, sensor saturation, noise floor, baseline drift, configuration reproducibility, BLE disconnect/reconnect behavior, battery/thermal behavior, and safe electrode operation where applicable.

### Outcome measures

**[Recommendation]** Technically defensible early outcomes include data completeness, packet-loss rate, timestamp alignment error, repeatability of derived features under repeated controlled input, quality-flag rates, session completion/incompletion rates, export round-trip integrity, and participant/operator-reported comfort when appropriately collected.

**[Requires external validation]** Claims about intelligibility, articulation accuracy, dysarthria severity, treatment benefit, speech recovery, vocal-fold movement, or clinical decision support require external reference measures, qualified assessment, and a suitable validation design.

**[Recommendation]** Pre-register the task, source condition, feature definitions, quality exclusions, missing-data policy, repeatability metric, and analysis unit before interpreting results. Keep exploratory plots and post-hoc observations visibly separate from confirmatory claims.

## Privacy, consent, and ethics considerations

**[Verified existing implementation]** The application presents itself as an engineering research prototype, includes safety/FAQ content, uses a local pseudonymous participant identifier in export paths, and warns that research exports may contain sensitive information. Evidence: [`README.md`](../README.md), [`SafetyActivity.java`](../app/src/main/java/com/example/speechpractice/SafetyActivity.java), [`CsvResearchExporter.java`](../app/src/main/java/com/example/speechpractice/CsvResearchExporter.java).

**[Recommendation]** A student research protocol should define, before collection: purpose, data categories, participant eligibility, tasks and burden, foreseeable discomfort, stop conditions, consent and withdrawal process, pseudonym generation, identity-linkage custody, access roles, storage location, backup behavior, retention period, deletion process, export/sharing rules, incident response, and supervisor responsibility.

**[Requires professional or ethics review]** The project should obtain applicable supervisor, institutional, and ethics approval before collecting human speech, camera, neck-sensor, or sEMG data for research claims. This is especially important for post-stroke dysarthria or any population that may require additional consent support.

**[Recommendation]** Avoid collecting more than the research question needs. Do not collect raw video or audio by default. Explain device permissions in plain language and distinguish an app permission from research consent.

**[Recommendation]** Treat camera frames, speech recordings, transcripts, participant notes, session exports, and device identifiers as potentially sensitive. Use least-privilege access, local storage by default, controlled transfer, and a documented deletion/withdrawal path.

**[Requires professional or ethics review]** Any statement that a feature indicates health status, treatment progress, or clinical severity requires qualified interpretation and external validation; the app’s engineering quality category must not be presented as a clinical score.

## First-time pre-hardware demonstration

### Demonstration objective

**[Recommendation]** The demonstration should convince a technical reviewer that the existing software can conduct a transparent, repeatable microphone-centered session and correctly represent the absence of wearable hardware. It should demonstrate architecture readiness, not hardware performance or clinical benefit.

### Required scenarios

**[Recommendation]** Scenario A — Real phone microphone path: perform a fixed sustained-vowel or phrase task, show that PCM is acquired from the phone microphone, display recording duration and derived acoustic features, show quality flags, save the session, retrieve it, and export it. Label the result `ANDROID_DEVICE_VERIFIED` only when it has actually been observed on an Android device or running emulator; source inspection and JVM tests alone are insufficient.

**[Recommendation]** Scenario B — Repeated microphone path: repeat the same task with the same phone and configuration, retain both session IDs and protocol metadata, and compare derived features with an explicit “engineering repeatability” label. Do not treat this as device repeatability until it has been observed on an actual Android device, and do not treat it as human or clinical validity.

**[Recommendation]** Scenario C — Unavailable wearable path: run the same or a compatible task while accelerometer and sEMG are disconnected/not configured, show explicit unavailable statuses and explanations, and verify that no zero-valued fake wearable rows are generated. This requires Android-device verification for runtime behaviour and does not establish physical-wearable behaviour.

**[Recommendation]** Scenario D — Simulated wearable path: use a deterministic offline fixture or test harness to produce clearly labelled simulated accelerometer and sEMG records, display a visible “SIMULATED — NOT HARDWARE” provenance label, preserve generator/scenario/version metadata, and keep simulated values separate from real microphone observations. This demonstrates software handling only and must never receive the `PHYSICAL_WEARABLE_VERIFIED` label.

**[Recommendation]** Scenario E — Quality/incomplete path: exercise a permission-denied, invalid/empty, poor-signal, interrupted, or cancelled recording and show the lifecycle state, source status, quality detail, partial-session policy, and export representation. Label the result according to the actual evidence source: unit-tested, Android-device verified, or physical-wearable verified.

**[Recommendation]** Scenario F — Reproducibility path: repeat a fixed input fixture through the same algorithm version and show the expected deterministic output, algorithm version, input/configuration identifier, and tolerance. This is unit-tested or source/software verification, not Android-device, human, physical-wearable, or clinical validation.

### Required visible provenance distinctions

**[Recommendation]** The demonstration UI or exported report must visibly distinguish:

| Demonstration item | Required label | Meaning |
|---|---|---|
| Phone PCM recording | `OBSERVED_RAW / AUDIO / PHONE_MICROPHONE` | Actual input acquired from the phone microphone during the demonstration |
| RMS, pitch, speech activity, pauses, quality | `DERIVED_FEATURE` or `QUALITY_INDICATOR` | Calculated by named software from the microphone input |
| Deterministic accelerometer/sEMG fixture | `SIMULATED / TEST_FIXTURE` | Software-generated data; not a physical measurement |
| Disconnected/unconfigured accelerometer/sEMG | `UNAVAILABLE` with status/detail | No physical sensor observation exists |
| Camera ratios, if shown | `DERIVED_FEATURE / VISIBLE_PROXY` | Geometry calculated from visible contours, not internal anatomy |

**[Recommendation]** A reviewer should be able to inspect one exported row and answer: what source produced it, whether it was raw/derived/simulated/unavailable, which session and task it belongs to, when it was acquired and received, what algorithm/configuration produced it, what quality evidence applies, and whether it is eligible for analysis.

### Demonstration acceptance criteria

**[Recommendation]** Accept the pre-hardware demonstration only if all of the following are satisfied:

1. **[Recommendation]** A real phone-microphone workflow completes without requiring wearable hardware.
2. **[Recommendation]** The displayed acoustic values are explicitly described as phone-relative or estimated features, not calibrated clinical measurements.
3. **[Recommendation]** Session retrieval returns the same session ID, condition, task, lifecycle state, source statuses, feature values, and provenance metadata that were saved.
4. **[Recommendation]** Export includes real microphone observations/derived features and explicit unavailable wearable rows where applicable, while clearly stating that the current `CsvResearchExporter` supports the attempt/measurement export model but does not necessarily export every `ResearchSessionStore` session; G-04 remains an accepted limitation until separately resolved.
5. **[Recommendation]** Simulated wearable fixtures, if used, are visibly and machine-readably labelled as simulated and cannot be mistaken for connected hardware.
6. **[Recommendation]** An incomplete or poor-quality session remains auditable and does not become a successful result by default.
7. **[Recommendation]** A deterministic fixture produces reproducible results with a documented algorithm/configuration version.
8. **[Recommendation]** No screen, log, or export claims that an ESP32-S3, accelerometer, or sEMG front end is connected when it is not.
9. **[Recommendation]** A developer-operated smoke test may contain the developer’s own speech as private engineering verification, but it must not be presented as human-participant research. **[Requires professional or ethics review]** If human speech is collected, retained, shared, or analysed for research claims, or if a person participates beyond a privately handled developer/reviewer demonstration, approved consent, privacy, safety, retention, and stop-condition guidance must be in place first.

## Explicit assumptions, unresolved questions, and approval decisions

### Explicit assumptions

**[Unverified assumption]** The initial demonstration will use a developer-controlled Android phone and synthetic fixtures; a developer-operated microphone smoke test may contain the developer’s own speech, but it will be handled as private engineering verification rather than human-participant research unless separately approved.

**[Unverified assumption]** The current SharedPreferences stores contain user data that must remain readable and untouched during any future implementation.

**[Unverified assumption]** The expected initial research volume is small enough that preserving SharedPreferences is operationally acceptable for the demonstration.

**[Unverified assumption]** A future wearable will provide source timestamps and configuration metadata sufficient for meaningful clock synchronisation, but this is not guaranteed by the current protocol foundation.

### Unresolved questions

**[Recommendation — unresolved question]** What exact study population, task protocol, sample size, and primary/secondary outcomes are intended for any human-participant research?

**[Recommendation — unresolved question]** Which sources are required versus optional for each proposed condition, and what makes a session eligible for each analysis?

**[Recommendation — unresolved question]** Will raw audio, camera frames, or only derived features be retained, and what is the approved retention/deletion period?

**[Recommendation — unresolved question]** What device models, Android versions, microphone routes, wearable configurations, electrode placements, and calibration references will be in scope?

**[Recommendation — unresolved question]** What timing uncertainty is acceptable for each planned cross-source analysis?

**[Recommendation — unresolved question]** Is a direct SQLite repository or Room acceptable as a future dependency and migration commitment after the demonstration?

### Decisions requiring approval

**[Recommendation — requires approval]** Approve or revise the provenance vocabulary and the rule that simulated/unavailable values must never be presented as physical wearable observations.

**[Recommendation — requires approval]** Approve or revise the proposed session lifecycle and analysis-eligibility states.

**[Recommendation — requires approval]** Approve the timestamp policy separating source acquisition, Android receipt, wall-clock, mapped time, and uncertainty.

**[Recommendation — requires approval]** Approve the two-stage persistence recommendation: retain SharedPreferences for the current demonstration; consider transactional SQLite or Room only in a later separately authorized milestone.

**[Recommendation — requires approval]** Approve whether raw audio is excluded from the initial demonstration and, if later retained, require a separate consent and retention decision.

**[Requires professional or ethics review]** Approve the eventual participant, consent, privacy, safety, and ethics pathway with the responsible supervisor/institution before human research.

## Traceability matrix

| Recommendation or decision area | Evidence / existing component | Status or identified gap |
|---|---|---|
| Research scope and non-clinical boundary | [`README.md`](../README.md), [`activity_faq.xml`](../app/src/main/res/layout/activity_faq.xml), [`SafetyActivity.java`](../app/src/main/java/com/example/speechpractice/SafetyActivity.java) | **[Verified existing implementation]** Scope is exploratory and non-clinical; external validation remains required. |
| Common source/type/status model | [`MeasurementSource.java`](../app/src/main/java/com/example/speechpractice/MeasurementSource.java), [`MeasurementType.java`](../app/src/main/java/com/example/speechpractice/MeasurementType.java), [`MeasurementStatus.java`](../app/src/main/java/com/example/speechpractice/MeasurementStatus.java) | **[Verified existing implementation]** Explicit source/type/status vocabulary exists. |
| Quality and missing-data semantics | [`MeasurementRecord.java`](../app/src/main/java/com/example/speechpractice/MeasurementRecord.java), [`MeasurementQuality.java`](../app/src/main/java/com/example/speechpractice/MeasurementQuality.java), [`SignalQualityAssessment.java`](../app/src/main/java/com/example/speechpractice/SignalQualityAssessment.java) | **[Verified existing implementation]** Quality and unavailable records exist; **[Recommendation]** preserve raw quality evidence and analysis eligibility. |
| Acoustic processing | [`AudioMeasurementEngine.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementEngine.java), [`AudioMeasurementResult.java`](../app/src/main/java/com/example/speechpractice/AudioMeasurementResult.java) | **[Verified existing implementation]** Derived features exist; **[Requires external validation]** clinical/absolute interpretations. |
| Camera proxy semantics | [`CameraMouthGeometry.java`](../app/src/main/java/com/example/speechpractice/CameraMouthGeometry.java), [`CameraMeasurementSemantics.java`](../app/src/main/java/com/example/speechpractice/CameraMeasurementSemantics.java) | **[Verified existing implementation]** Visible proxies and unsupported measurements are distinguished. |
| Wearable packet foundation | [`WearableProtocol.java`](../app/src/main/java/com/example/speechpractice/WearableProtocol.java), [`WearablePacketDecoder.java`](../app/src/main/java/com/example/speechpractice/WearablePacketDecoder.java), [`docs/phase4-ble-integration.md`](phase4-ble-integration.md) | **[Verified existing implementation]** Protocol foundation exists; **[Requires hardware validation]** physical acquisition and transport behavior. |
| Timestamp representation | [`MeasurementRecord.java`](../app/src/main/java/com/example/speechpractice/MeasurementRecord.java), [`DeviceClockSynchronizer.java`](../app/src/main/java/com/example/speechpractice/DeviceClockSynchronizer.java) | **[Verified existing implementation]** Domains are partly represented; **[Recommendation]** add mapping/uncertainty provenance to future research records. |
| Research session persistence | [`ResearchSession.java`](../app/src/main/java/com/example/speechpractice/ResearchSession.java), [`ResearchSessionStore.java`](../app/src/main/java/com/example/speechpractice/ResearchSessionStore.java) | **[Verified existing implementation]** SharedPreferences JSON array; **[Recommendation]** defer migration now, use transactional storage later at scale. |
| Existing app data preservation | [`AndroidManifest.xml`](../app/src/main/AndroidManifest.xml), [`backup_rules.xml`](../app/src/main/res/xml/backup_rules.xml), [`docs/milestone-0-baseline-report.md`](milestone-0-baseline-report.md) | **[Verified existing implementation]** Backup/data stores exist; **[Recommendation]** no destructive migration without approval. |
| Export provenance and G-04 | [`CsvResearchExporter.java`](../app/src/main/java/com/example/speechpractice/CsvResearchExporter.java), [`ResearchSessionStore.java`](../app/src/main/java/com/example/speechpractice/ResearchSessionStore.java), [`CsvResearchExporterTest.java`](../app/src/test/java/com/example/speechpractice/CsvResearchExporterTest.java) | **[Verified existing implementation]** Export supports the attempt/measurement model with status/timing/quality fields; **[Verified existing limitation — G-04]** it does not necessarily export every `ResearchSessionStore` session, so research-session export is incomplete; **[Recommendation]** add explicit provenance/version fields in a future approved implementation. |
| Software repeatability | [`app/src/test/java/com/example/speechpractice`](../app/src/test/java/com/example/speechpractice), [`docs/milestone-0-baseline-report.md`](milestone-0-baseline-report.md) | **[Verified existing implementation]** JVM tests pass at the reviewed revision; **[Recommendation]** keep fixtures distinct from human/hardware validity. |
| Firmware availability | [`firmware/CMakeLists.txt`](../firmware/CMakeLists.txt), [`firmware/tests/PacketCodecTest.cpp`](../firmware/tests/PacketCodecTest.cpp), [`docs/milestone-0-baseline-report.md`](milestone-0-baseline-report.md) | **[Verified existing implementation]** Portable target exists; **[Requires hardware validation]** board acquisition and sensor safety. |
| Privacy and ethics | [`README.md`](../README.md), [`SafetyActivity.java`](../app/src/main/java/com/example/speechpractice/SafetyActivity.java), [`docs/phase3-measurement-model.md`](phase3-measurement-model.md) | **[Recommendation]** establish consent/retention/access controls; **[Requires professional or ethics review]** human-participant work. |

## Conclusion and milestone boundary

**[Recommendation]** The safe next step after approval is to convert the accepted decisions in this document into a narrowly scoped implementation specification, while preserving the completed software Phases 1–5 and the existing Stage 1 roadmap. The implementation specification should identify exactly one subsequent milestone, its files, its migration/data-safety constraints, and its acceptance tests before any source change is authorized.

**[Verified existing implementation]** This Milestone 1 deliverable makes no claim that hardware is connected, that wearable measurements are valid, or that any clinical outcome has been demonstrated.

**[Recommendation]** Stop here pending review and explicit approval of the decisions listed above. Milestone 2 and implementation work have not been started.
