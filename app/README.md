# Phone Guide for Android

Open this directory in Android Studio with Android SDK 35, NDK 27, CMake 3.22.1 and Java 17. The app requires Android 10 or later. Offline voice input uses a separate whisper.cpp model. Text input works without a speech model.

The APK includes ARM64 libraries for phones and x86_64 libraries for an Android emulator. Both variants use the same native application and local model adapter.

```sh
cd app
./gradlew assembleDebug testDebugUnitTest
```

The debug APK is `build/outputs/apk/debug/Phone Guide-debug.apk`. Enable Phone Guide in Android Accessibility settings before starting a teaching session.

## Docker Compose build and unit tests

Docker builds the native Android APK and runs JVM unit tests. Install the APK on an Android phone or emulator to use its interface. Docker does not run the phone interface, accessibility service, or on-device inference.

From this directory, with Docker Engine or Docker Desktop running:

```sh
mkdir -p artifacts
HOST_UID=$(id -u) HOST_GID=$(id -g) docker compose run --build --rm android
```

The APK is `artifacts/apk/debug/Phone Guide-debug.apk`; test reports and XML results are in `artifacts/reports/` and `artifacts/test-results/`. The host UID/GID keeps Linux output files owned by the caller. The builder uses Linux AMD64 because the Android NDK host tools require it; Apple Silicon uses emulation. Allow several GB of disk space and network access for SDK, Gradle, Maven, and whisper.cpp downloads. The build accepts the Android SDK licenses.

The JDK image version, SDK platform, build tools, NDK, CMake, Gradle, and app dependencies are pinned. Google's [command-line tools](https://developer.android.com/studio) download is SHA-256 checked, as is whisper.cpp. This is a repeatable build entrypoint, not a byte-for-byte reproducible or offline build: OS packages and platform-tools can change. No model weights or signing credentials enter the build context. This host has a Docker CLI but no running daemon, so Compose configuration and the shell script were checked; the container build itself remains unverified.

## Stage the offline model

The app uses LiteRT-LM 0.19.0 on the CPU with thinking disabled. Download the pinned [Qwen3-1.7B INT4 model](https://huggingface.co/litert-community/Qwen3-1.7B/blob/87603f0/Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm) (977,184,032 bytes) before provisioning a debug installation. The model weights are supplied separately from the APK. The default `Qwen3_1.7B.litertlm` file is a different, larger export.

SHA-256 `2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8`

```sh
adb -s SERIAL install -r "build/outputs/apk/debug/Phone Guide-debug.apk"
adb -s SERIAL shell -T "run-as app.phoneguide sh -c 'mkdir -p files && cat > files/guidemodel.litertlm.part'" < Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm
adb -s SERIAL shell run-as app.phoneguide wc -c files/guidemodel.litertlm.part
adb -s SERIAL shell run-as app.phoneguide sha256sum files/guidemodel.litertlm.part
```

After the byte count and SHA-256 match the values above, activate the staged file:

```sh
adb -s SERIAL shell run-as app.phoneguide mv files/guidemodel.litertlm.part files/guidemodel.litertlm
```

Use `adb shell -T` for a streamed copy, or `adb push` followed by an app-private copy when device storage permits. The legacy `adb exec-in ... dd` transfer used in an earlier trial lost the final partial 512-byte block. A model with a mismatched hash must stay inactive.

Keep downloaded models in the ignored `app/.local-models/` directory when working from the repository root. Temporary host directories may be cleared between sessions.

The adapter asks the model for one instruction, verifies any returned control ID against the current screen, and draws a non-touchable highlight. The person taps the control. The model sees structured labels from supported screens.

The engine stays loaded during the session. Persistent CPU weight caching is disabled with LiteRT-LM's `:nocache` setting to avoid a second model-sized file on phones with little free storage. A fresh process still needs to prepare the model in memory.

## Verification

The current phone teaching flow is not verified working. The reported handset behavior returns to the home screen and shows no available step. An APK build and passing unit tests do not establish successful phone guidance. Device inference, screen grounding, and recovery from this failure remain pending.

`tools/teaching_smoke.py emulator-SERIAL` tests a typed font-size request through the launcher and Settings on a disposable Pixel emulator. It restores accessibility configuration and font scale. It requires an installed APK and model. Physical Galaxy Note10 compatibility, latency, and multilingual instruction accuracy require device testing.

The [host benchmark](tools/benchmark_guide_model.py) runs the same prompts against synthetic screens using LiteRT-LM 0.19.0. Use `--normalize` to match the app's once-per-request interpretation of the desired outcome. This corrected a font direction failure and made an ambiguous request ask a question instead of guessing a control. Three initial Qwen3 navigation checks also passed. [Model evaluation](docs/MODEL_EVALUATION.md) records the outputs, earlier failures, and remaining completion limitations. Android discards malformed responses and stale control IDs. Handset latency and the full teaching flow still need verification.

The prompt uses separate instructions and screen data, brief examples, and a checked output schema. The app checks the returned object after generation. [Google prompt design guidance](https://aistudio.google.com/docs/prompting-strategies)

See the [product handoff](docs/PHONE_GUIDE_CODEX_HANDOFF.md) for the longer design and product scope.
