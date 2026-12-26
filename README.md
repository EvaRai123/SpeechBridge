# SpeechBridge


[![Android](https://img.shields.io/badge/Android-26%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![Java](https://img.shields.io/badge/Java-11-ED8B00?logo=openjdk&logoColor=white)](https://www.oracle.com/java/technologies/javase/jdk11-archive-downloads.html)
[![Status](https://img.shields.io/badge/status-engineering%20prototype-orange)](#project-status)


**SpeechBridge** is a multimodal speech-practice and biofeedback project exploring how technology could make phonation practice more personalised for people with post-stroke dysarthria.

The idea is simple: speech practice shouldn't be one-size-fits-all. A person's starting point, progress and difficulties are individual. SpeechBridge explores how a combination of speech analysis, personal baselines and wearable sensing could help make practice more measurable and responsive.

This project brings together an Android application, speech-processing software and a planned wearable sensing system built around an ESP32-S3.

> **The goal isn't to replace speech-language professionals. It's to explore better tools for practising, measuring and understanding progress.**

---

## Why I started building it

Speech is something most of us rarely think about until it becomes difficult.

For someone living with dysarthria after a stroke, even everyday communication can require considerable effort. Practice is important, but measuring small changes in performance isn't always straightforward.

I wanted to explore a technical question:

**Could a system combine information from different sensors to give a person more individualised feedback during speech practice?**

That question became SpeechBridge.

It has grown from an Android speech-practice application into a larger engineering project involving audio processing, signal analysis, wearable communication, calibration and research data management.

---

## What SpeechBridge does

The Android application is the starting point of the project. It brings learning, practice and progress tracking into one place.

### 1. Structured learning

SpeechBridge includes a curriculum organised into **9 learning areas and 60 lessons**.

The lessons are designed to guide users through structured practice rather than leaving them with an unorganised collection of exercises.

### 2. Speech practice

The application supports microphone-based practice and speech transcription using **Vosk**, an offline speech-recognition engine.

The audio-processing pipeline also extracts measurements such as:

- RMS audio level
- Peak amplitude
- Estimated noise level and signal-to-noise ratio
- Fundamental frequency estimates
- Voice activity estimates

These measurements are intended to help study aspects of a practice recording. They are not a clinical assessment of speech intelligibility or recovery.

### 3. Personal progress

SpeechBridge includes learning progress and practice-history features. It also has a foundation for storing individual measurement baselines.

The intention is to compare a person's practice against their own previous performance, rather than treating a single fixed value as the ideal for everyone.

### 4. Camera-based measurements

The project includes a camera-processing component using face detection and facial contour information.

It explores geometric measurements around visible facial and mouth contours. These are **visual proxies**, not direct measurements of tongue movement, vocal-fold movement or pronunciation accuracy.

### 5. Research workspace

The Research Workspace is intended to support more systematic experimentation.

The underlying software includes measurement records, research-session storage and data-export functionality. A key part of the ongoing work is improving how session data is preserved and exported so that experiments can be reproduced and examined later.

---

## The engineering behind it

SpeechBridge is not just an interface around a microphone. A large part of the work is in the processing pipeline and the way different sources of information are handled.

| Component | Purpose |
|---|---|
| Android application | Learning, practice, progress and research interface |
| Vosk | Offline speech transcription |
| Audio processing | Extracts acoustic measurements from recorded PCM audio |
| Camera processing | Extracts visible facial and mouth-contour geometry |
| Accelerometer processing | Analyses mechanical vibration measurements |
| sEMG processing | Provides a software foundation for analysing surface electromyography signals |
| BLE communication | Provides the foundation for receiving wearable sensor packets |
| ESP32-S3 | Planned wearable sensor acquisition and timestamping platform |

### Audio processing

The application captures mono PCM audio at 16 kHz.

The processing pipeline works with the captured samples to estimate acoustic features, including energy, noise, signal-to-noise ratio and fundamental frequency.

Recording integrity matters just as much as the measurements themselves. A recording that was interrupted or captured incorrectly should not be treated as a valid practice result.

That is why the project includes work on recording outcomes, session isolation, calibration and quality checks.

### Wearable sensing

The planned wearable system explores two additional measurement channels:

- **Neck-mounted accelerometer:** measures mechanical vibration transmitted through the skin. This is a vibration proxy, not a direct measurement of vocal-fold movement.
- **Surface EMG:** explores muscle-activity measurements using an appropriate biopotential analogue front end.

An ESP32-S3 is planned to acquire and timestamp sensor data before communicating with the Android application.

The software contains processing and communication foundations for these channels, but the physical wearable system has not yet been fully built and validated.

---

## How the system fits together

The project is being developed as two connected parts.

**The Android application** handles the user experience, audio capture, processing, storage and research interface.

**The planned wearable system** handles additional sensor acquisition and communication.

The longer-term aim is to bring these sources together using timestamp alignment, signal-quality checks and a transparent rule-based system.

Rather than relying on an unexplained AI-generated score, the adaptive exercise-selection approach is designed around explicit rules and measurable conditions.

<pre>
             ANDROID APPLICATION
        ┌──────────────────────────┐
        │ Learning and Practice    │
        │ Audio Capture            │
        │ Speech Processing        │
        │ Camera Measurements      │
        │ Progress and Research    │
        └────────────┬─────────────┘
                     │
                BLE communication
                     │
        ┌────────────▼─────────────┐
        │       ESP32-S3           │
        │ Sensor Acquisition       │
        │ Timestamping             │
        └────────────┬─────────────┘
                     │
           Planned wearable sensors
        ┌────────────┴─────────────┐
        │ Accelerometer            │
        │ Surface EMG              │
        └──────────────────────────┘
</pre>

*This diagram represents the intended architecture. The wearable hardware integration is still under development.*

---

## What makes this project interesting to me

There are several engineering problems I want to solve beyond simply recording speech.

- **Individual calibration:** Measurements should be interpreted in the context of an individual's own baseline.
- **Recording reliability:** Poor-quality or interrupted recordings should be identified rather than silently accepted.
- **Multimodal data:** Different sensors measure different physical phenomena, so their measurements need to be aligned and interpreted carefully.
- **Transparent adaptation:** Exercise selection should be explainable through explicit rules, not a black-box prediction.
- **Reproducible research:** Measurements and sessions need to be stored with enough context to make later analysis meaningful.

These are ongoing engineering challenges, not problems I consider solved.

---

## Current development status

SpeechBridge is being developed in stages. I am prioritising a reliable software foundation before investing in and integrating the physical wearable hardware.

| Area | Current status |
|---|---|
| Android learning and practice application | Implemented |
| Offline speech transcription | Integrated |
| Audio measurement pipeline | Implemented; further validation ongoing |
| Personal measurement baselines | Software foundation implemented |
| Camera-based facial geometry | Software component implemented; device validation needed |
| Accelerometer signal processing | Software foundation implemented |
| sEMG signal processing | Software foundation implemented |
| BLE communication | Software foundation implemented; physical integration pending |
| ESP32-S3 wearable | Planned |
| Multimodal experimental validation | Future work |

**Important:** Software implementation, automated testing and real-world validation are different stages. Passing a software test does not establish that a sensor works accurately on a person or that the system has clinical effectiveness.

---

## Technology

- **Android:** Java
- **Speech recognition:** Vosk
- **Camera processing:** CameraX and ML Kit
- **Data storage:** SQLite and SharedPreferences, depending on the feature
- **Wearable communication:** Bluetooth Low Energy
- **Microcontroller:** ESP32-S3 (planned hardware)
- **Signal processing:** Java and portable C++17 components
- **Testing:** JUnit and Gradle

---

## Screenshots

The following sections are intended for screenshots from the actual application.

| Screen | Screenshot |
|---|---|
| Home screen | `![SpeechBridge home screen](docs/images/home.png)` |
| Learning areas | `![SpeechBridge learning areas](docs/images/learning-areas.png)` |
| Practice screen | `![SpeechBridge practice screen](docs/images/practice.png)` |
| Progress dashboard | `![SpeechBridge progress](docs/images/progress.png)` |
| Research Workspace | `![SpeechBridge Research Workspace](docs/images/research-workspace.png)` |
| Camera measurement screen | `![SpeechBridge camera measurements](docs/images/camera.png)` |

*Replace these paths with screenshots committed to the repository. Remove any section for a screen that is not available in the current build.*

---

## Running the application

The Android application can be opened and built using Android Studio.

### Requirements

- Android Studio
- JDK 21 for the development environment
- Android SDK 35
- Gradle wrapper included in the repository

### Build

Clone the repository:

```bash
git clone https://github.com/EvaRai123/SpeechBridge.git
```

Open the project in Android Studio, allow Gradle to sync, and run the `app` configuration on a compatible Android device or emulator.

The exact repository URL and build requirements should be checked against the current repository before publishing this README.

---

## What's next?

The next stage is about making the existing software more dependable and preparing it for meaningful experiments.

Some of the work ahead includes:

- Improving recording-integrity checks and calibration.
- Completing research-session persistence and data export.
- Connecting wearable measurements to the normal practice pipeline.
- Building a deterministic simulated wearable source for software testing.
- Improving visualisation and comparison of measurements across sessions.
- Validating the measurement pipeline with real recordings and, later, physical sensors.
- Preparing a reproducible research dossier before hardware experimentation.

---

## A note on scope

SpeechBridge is an independent engineering and research project. It is a prototype, not a medically validated device, diagnostic tool or replacement for professional speech-language therapy.

Any future research involving people would require appropriate professional guidance, consent, privacy safeguards and any necessary institutional approvals.

---

**Built as an exploration of how software, signal processing and wearable technology could make personalised speech practice more measurable.**
