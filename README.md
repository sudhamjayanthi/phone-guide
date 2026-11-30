# Phone Guide

Android phone helper for Telugu, Hindi and English. Native Kotlin and Jetpack Compose, with a small offline intent classifier and read-only accessibility guidance.

## Run

Open this directory in Android Studio with Android SDK 35 installed, or run `./gradlew :app:assembleDebug`. Minimum Android version is 10. Offline speech input requires an available Android on-device recognizer on Android 12 or later. Offline TTS depends on installed voices.

## Current scope

The home screen opens camera photo/video capture, YouTube watch/search and a WhatsApp draft recipient picker. The person performs consequential taps in the external application. YouTube and WhatsApp require those apps or a suitable browser where supported.

Type a request such as “The writing is too small” to select the text-size workflow. Enable Phone Guide in Android Accessibility settings to use the guide. It observes supported Display settings pages, highlights the relevant control, and checks the actual font scale after the person changes it.

The bundled classifier compares word and character features with 59 authored multilingual examples. Its small held-out evaluation accepted 6/6 English, 6/6 Telugu and 4/6 Hindi requests and abstained on 15 negative/ambiguous cases. This evaluation does not establish accuracy with real users. A generative LLM is not bundled.

## Verification

Run `./gradlew :app:testDebugUnitTest` for intent regression checks. `tools/emulator_smoke.py` checks languages and task handoffs. `tools/settings_smoke.py` checks typed intent and the Settings workflow on a disposable emulator. The Settings script restores the font scale and accessibility configuration after testing.

Build and five unit tests passed. English, Telugu and Hindi layouts, 150% text scaling, the YouTube launch and missing-WhatsApp recovery have been exercised on an emulator. The new Settings overlay and revised camera output flow still require a completed live regression run. Device/OEM compatibility, real speech accuracy, and physical-phone performance remain to be measured.
