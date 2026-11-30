# Phone Guide for Android

Open this directory in Android Studio with Android SDK 35, NDK 27, CMake 3.22.1 and Java 17. The app requires Android 10 or later. Offline voice input uses a separate whisper.cpp model. Text input works without a speech model.

```sh
cd app
./gradlew assembleDebug testDebugUnitTest
```

The debug APK is `build/outputs/apk/debug/Phone Guide-debug.apk`. Enable Phone Guide in Android Accessibility settings before starting a teaching session.

## Stage the offline model

The app uses LiteRT-LM 0.16.1 on the CPU. Download the pinned [LFM2.5-1.2B-Instruct INT4 model](https://huggingface.co/litert-community/LFM2.5-1.2B-Instruct/blob/d23bed4d8871e970d9d4d7de087377a90ecb1b4e/LFM2.5-1.2B-Instruct_int4.litertlm) (736,015,744 bytes) before provisioning a debug installation. The model weights are supplied separately from the APK.

SHA-256 `e904729a8a8a0160658cb7cd22992e270a0547c05cc45b08c47ece5c0e29425b`

```sh
adb -s SERIAL install -r "build/outputs/apk/debug/Phone Guide-debug.apk"
adb -s SERIAL shell -T "run-as app.phoneguide sh -c 'mkdir -p files && cat > files/guidemodel.litertlm.part && mv files/guidemodel.litertlm.part files/guidemodel.litertlm'" < LFM2.5-1.2B-Instruct_int4.litertlm
```

The adapter asks the model for one instruction, verifies any returned control ID against the current screen, and draws a non-touchable highlight. The person taps the control. The model sees structured labels from supported screens.

## Verification

`tools/teaching_smoke.py emulator-SERIAL` tests a typed font-size request through the launcher and Settings on a disposable Pixel emulator. It restores accessibility configuration and font scale. It requires an installed APK and model. Physical Galaxy Note10 compatibility, latency, and multilingual instruction accuracy require device testing.

The [host benchmark](tools/benchmark_guide_model.py) runs the same prompt against synthetic screens using LiteRT-LM 0.16.1. The downloaded model initialized on a Mac CPU, but two prompt versions each failed three critical fixtures for target grounding, ambiguity, and misleading labels. The model returned prose or invalid targets. Android discards malformed responses and stale control IDs. The guide is a prototype and the current model requires further evaluation before a live teaching demo.

The prompt uses separate instructions and screen data, brief examples, and a checked output schema. The runtime rejects native constrained decoding for this model, so the app checks the returned object after generation. [Google prompt design guidance](https://aistudio.google.com/docs/prompting-strategies)

See the [product handoff](docs/PHONE_GUIDE_CODEX_HANDOFF.md) for the longer design and product scope.
