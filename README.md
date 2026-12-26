# SpeechBridge

An Android speech-practice prototype exploring how technology could make phonation practice more personal for people with post-stroke dysarthria.

It is an engineering prototype. It is not a medical device and does not replace a speech-language therapist.

## What is in the app
- Structured speech-practice lessons and progress tracking
- Microphone recording (offline transcription with Vosk is in the code, but was unavailable in the demo)
- Audio measurements: level, noise estimate, voiced time and pitch
- Camera-based mouth and face geometry (visible estimates only; needs more device testing)
- A research workspace with data export

## Screenshots
Running in an Android emulator.

<img src="docs/images/home.png" alt="Home screen" width="200"> <img src="docs/images/lessons.png" alt="Lessons screen" width="200"> <img src="docs/images/practice.png" alt="Practice screen" width="200">
<img src="docs/images/result.png" alt="Recording result" width="200"> <img src="docs/images/progress.png" alt="Progress screen" width="200"> <img src="docs/images/baseline.png" alt="Personal baseline comparison" width="200">

[Watch the 40-second demo](docs/demo.mp4) (emulator, no sound)

## Partly built or planned
- Personal baselines: normal practice compares microphone level (RMS dBFS) with earlier good takes of the same task and the same observed settings; it needs 3 earlier takes and is not a clinical measure
- Bluetooth and sensor signal processing: software only, not tested with real hardware
- ESP32-S3 wearable with accelerometer and surface EMG: planned, not built

## Build and test
You need Android Studio, JDK 21 and Android SDK 35. The app needs Android 8.0 (API 26) or newer.

```
git clone https://github.com/EvaRai123/SpeechBridge.git
cd SpeechBridge
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

On Windows, use `.\gradlew.bat`.

Latest local run: 105 unit tests passed with 0 failures or errors. The debug build succeeded, and Lint reported 0 errors and 546 warnings.

## Limitations
- Pitch has been tested with generated tones, not yet validated against real voices
- No testing with people who have dysarthria
- Measurements do not show clinical improvement or recovery

See [BUGS.md](BUGS.md) for bugs found and fixed.

## AI assistance
This project was developed with substantial AI assistance.
