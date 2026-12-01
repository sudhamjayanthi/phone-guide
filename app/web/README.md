# Actual Android app in the browser

The browser displays screenshots from the real Android emulator and forwards your taps, swipes, navigation keys, and explicitly submitted text through ADB. Phone Guide's UI, model inference, accessibility observations, and highlights run inside the actual APK. There is no browser tutorial or simulated phone interface.

## Docker

From the repository root:

```sh
docker compose up --build
```

Open [localhost:3000](http://localhost:3000). No API key or `.env` file is required. The image builds the APK and runs its unit tests, then starts a disposable Android 35 x86-64 emulator. Startup installs the APK, enables its accessibility service in that emulator, and downloads the pinned 977 MB Qwen3 model into a persistent Docker volume. Model size and SHA-256 are checked before Android installation. The model runs in Android, including its real loading states, errors, and current guidance limitations.

Allow at least 12 GB of free disk and substantial free RAM. The emulator requests 4 GB. Android SDK, system image, Gradle, Maven, whisper.cpp, and model downloads require network access on the first run. Later model downloads reuse the `guide-models` volume. The Android SDK licenses are accepted during image build.

The default uses Linux AMD64 plus `ANDROID_I_WANT_MY_TCG=yes` and `-accel off`. Google's [emulator command-line documentation](https://developer.android.com/studio/run/emulator-commandline) describes this software mode as unsupported and very slow. On Apple Silicon, Docker additionally translates the AMD64 emulator executable. This configuration is experimental; boot time and inference usability are not established. A waiting page is not evidence that the APK booted.

For Linux x86-64 with working `/dev/kvm`, use acceleration:

```sh
docker compose -f docker-compose.yml -f app/web/compose.kvm.yaml up --build
```

The [Google emulator-container requirements](https://github.com/google/android-emulator-container-scripts#requirements) describe Linux KVM and nested virtualization requirements. Docker Desktop on macOS does not supply Linux KVM acceleration.

## Existing host emulator

An actual ARM64 host emulator was separately verified to show the APK through this mirror, and the ADB manual-input route changed the Android screen. This establishes the host mirror, not a successful container boot or complete teaching session.

With an already running disposable emulator containing the installed APK:

```sh
ADB="$HOME/Library/Android/sdk/platform-tools/adb" ADB_SERIAL=emulator-5584 PORT=3001 python3 app/web/server.py
```

Open [localhost:3001](http://localhost:3001). Host binding defaults to `127.0.0.1`. The server selects only the explicit emulator serial, never an arbitrary attached physical phone. The Docker image explicitly binds inside its container to `0.0.0.0` for the published port. API status is `/api/status`; the actual Android PNG is `/frame.png`.

## Input and verification limits

Click the Android image to tap and drag to swipe. Select a real Android text field before using Send text. Direct text injection supports printable English characters; Android's `input text` does not reliably support Hindi or Telugu. Other languages require the Android on-screen keyboard. The mirror does not forward your microphone, so browser voice input is currently unsupported. The native app's offline speech implementation is separate.

Model grounding, completion, multilingual instruction quality, and a full manual teaching session remain under evaluation. See [the recorded model checks](../docs/MODEL_EVALUATION.md). Android screenshot and manual input were verified on the host emulator. Python/JavaScript/shell syntax and both Compose variants were checked. The Docker image build and emulator boot remain unverified until an actual container run succeeds.
