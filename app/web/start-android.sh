#!/bin/sh
set -eu

# This provisions only the disposable emulator created inside this container.
mkdir -p /models
adb start-server
python3 /opt/project/web/server.py &
mirror_pid=$!
emulator -avd phone-guide -port 5554 -no-window -no-snapshot \
    -no-boot-anim -no-audio -gpu swiftshader -accel "${EMULATOR_ACCEL:-off}" \
    -memory 4096 -partition-size 8192 > /tmp/emulator.log 2>&1 &
emulator_pid=$!
trap 'kill "$mirror_pid" "$emulator_pid" 2>/dev/null || true' EXIT INT TERM

# The browser listener is up during boot; it reports actual connection state.
echo 'Waiting for real Android boot. Software emulation is experimental and may be extremely slow.'
while [ "$(adb -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" != 1 ]; do
    if ! kill -0 "$emulator_pid" 2>/dev/null; then
        cat /tmp/emulator.log
        echo 'Android emulator exited. The browser cannot show an APK without a running Android runtime.'
        wait "$mirror_pid"
        exit 1
    fi
    sleep 3
done
adb -s emulator-5554 install -r '/opt/project/build/outputs/apk/debug/Phone Guide-debug.apk'
adb -s emulator-5554 shell settings put secure enabled_accessibility_services app.phoneguide/.GuideService
adb -s emulator-5554 shell settings put secure accessibility_enabled 1
adb -s emulator-5554 shell pm grant app.phoneguide android.permission.RECORD_AUDIO
adb -s emulator-5554 shell am start -n app.phoneguide/.MainActivity

model=/models/guidemodel.litertlm
expected=2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8
if [ ! -f "$model" ]; then
    echo 'Downloading the actual Android guide model, 977 MB.'
    curl -fL --retry 3 'https://huggingface.co/litert-community/Qwen3-1.7B/resolve/87603f0/Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm' -o "$model.part"
    echo "$expected  $model.part" | sha256sum -c -
    mv "$model.part" "$model"
fi
echo "$expected  $model" | sha256sum -c -
adb -s emulator-5554 push "$model" /data/local/tmp/guidemodel.litertlm
adb -s emulator-5554 shell run-as app.phoneguide sh -c '"mkdir -p files && cp /data/local/tmp/guidemodel.litertlm files/guidemodel.litertlm"'
adb -s emulator-5554 shell rm /data/local/tmp/guidemodel.litertlm
adb -s emulator-5554 shell am force-stop app.phoneguide
adb -s emulator-5554 shell am start -n app.phoneguide/.MainActivity
echo 'Real APK and guide model installed. All teaching runs in Android; browser input is manual.'
wait "$mirror_pid"
