#!/usr/bin/env python3
"""Smoke-test an installed Phone Guide build on a disposable Android emulator."""

import argparse
from pathlib import Path
import re
import subprocess
import sys
import time
from uuid import uuid4
import xml.etree.ElementTree as ET

APP = "app.phoneguide"
HOME = "How can I help?"
BOUNDS = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")
CAMERAS = {"com.android.camera", "com.android.camera2", "com.google.android.GoogleCamera"}
YOUTUBE = {"com.google.android.youtube"}
BROWSERS = {
    "com.android.browser", "com.android.chrome", "com.google.android.apps.chrome",
    "org.chromium.chrome", "org.mozilla.firefox",
}


class SmokeFailure(RuntimeError):
    pass


class SmokeSkip(RuntimeError):
    pass


class Emulator:
    def __init__(self, adb, serial, reports):
        self.command = [adb, "-s", serial]
        self.reports = reports
        self.dump_path = f"/data/local/tmp/phone-guide-smoke-{uuid4().hex}.xml"
        properties = [self.shell("getprop", name).strip() for name in
                      ("ro.kernel.qemu", "ro.boot.qemu")]
        if "1" not in properties:
            raise SmokeFailure("This device did not report an Android emulator property.")
        if not self.shell("pm", "path", APP).strip().startswith("package:"):
            raise SmokeFailure("Phone Guide is not installed on this emulator.")

    def adb(self, *args, timeout=20):
        command = [*self.command, *args]
        try:
            result = subprocess.run(command, capture_output=True, check=True, timeout=timeout)
        except subprocess.CalledProcessError as error:
            details = error.stderr.decode(errors="replace").strip()
            raise SmokeFailure(f"adb command failed: {' '.join(args[:2])}. {details}") from error
        except (OSError, subprocess.TimeoutExpired) as error:
            raise SmokeFailure(f"adb command did not complete: {' '.join(args[:2])}") from error
        return result.stdout

    def shell(self, *args):
        return self.adb("shell", *args).decode(errors="replace")

    def key(self, name):
        self.shell("input", "keyevent", name)

    def screen(self):
        self.shell("uiautomator", "dump", self.dump_path)
        try:
            return list(ET.fromstring(self.shell("cat", self.dump_path)).iter("node"))
        except ET.ParseError as error:
            raise SmokeFailure("UI Automator did not return a readable hierarchy.") from error

    def top_package(self):
        activities = self.shell("dumpsys", "activity", "activities")
        match = re.search(r"(?:topResumedActivity|mResumedActivity).*?\bu\d+\s+([\w.]+)/", activities)
        return match.group(1) if match else None

    def find(self, label, *, swipe=True, required=True):
        # Activity results arrive after the external app's close animation.
        deadline = time.monotonic() + 12
        while self.top_package() != APP and time.monotonic() < deadline:
            time.sleep(.25)
        for attempt in range(4 if swipe else 2):
            if self.top_package() != APP:
                if required:
                    raise SmokeFailure(f"Phone Guide lost focus while waiting for {label!r}.")
                return None
            for node in self.screen():
                if label in (node.get("text", "").strip(), node.get("content-desc", "").strip()):
                    if self.center(node):
                        return node
            if swipe and attempt == 1:
                self.scroll_down()
            time.sleep(.4)
        if required:
            raise SmokeFailure(f"Did not find {label!r} in Phone Guide.")
        return None

    def scroll_down(self):
        match = re.search(r"(\d+)x(\d+)\s*$", self.shell("wm", "size"))
        if match:
            width, height = map(int, match.groups())
            self.shell("input", "swipe", str(width // 3), str(3 * height // 4),
                       str(width // 3), str(height // 3), "400")

    @staticmethod
    def center(node):
        match = BOUNDS.fullmatch(node.get("bounds", ""))
        if match:
            x1, y1, x2, y2 = map(int, match.groups())
            if x2 > x1 and y2 > y1:
                return (x1 + x2) // 2, (y1 + y2) // 2
        return None

    def tap_node(self, node):
        center = self.center(node)
        if center is None:
            raise SmokeFailure("A UI control has no usable tap bounds.")
        self.shell("input", "tap", *map(str, center))

    def tap(self, label, **options):
        self.tap_node(self.find(label, **options))

    def restart(self):
        self.adb("shell", "am", "start", "-W", "-f", "0x10008000", "-n", f"{APP}/.MainActivity", timeout=60)
        time.sleep(.5)

    def edit(self, value):
        for node in self.screen():
            if node.get("class") == "android.widget.EditText":
                self.tap_node(node)
                self.shell("input", "text", value.replace(" ", "%s"))
                self.key("KEYCODE_ENTER")
                return
        raise SmokeFailure("The task had no editable input.")

    def screenshot(self, name):
        if self.reports and self.top_package() == APP:
            self.reports.mkdir(parents=True, exist_ok=True)
            (self.reports / f"{name}.png").write_bytes(self.adb("exec-out", "screencap", "-p"))

    def external(self, permitted, app_error):
        for _ in range(12):
            package = self.top_package()
            if package in permitted:
                return package
            if package and package != APP:
                raise SmokeSkip(f"Unexpected foreground app {package}. No controls were tapped.")
            time.sleep(.3)
        if self.find(app_error, swipe=False, required=False) is not None:
            raise SmokeSkip(app_error)
        raise SmokeFailure("No external handoff or unavailable-app message appeared.")

    def camera_control(self, expected, description_words):
        for _ in range(3):
            if self.top_package() not in CAMERAS:
                raise SmokeSkip("A supported camera screen is no longer in the foreground.")
            for node in self.screen():
                package = node.get("package")
                if package not in CAMERAS or node.get("clickable") != "true":
                    continue
                identifier = node.get("resource-id", "").split("/")[-1]
                label = node.get("content-desc", "").strip().lower()
                if (identifier in expected or label in description_words) and self.center(node):
                    self.tap_node(node)
                    return
            time.sleep(.4)
        raise SmokeSkip("The camera did not expose a recognized capture control.")

    def enter_task(self, name):
        self.restart()
        self.find(HOME)
        self.tap(name)


def languages(device):
    device.restart()
    supported = {"తెలుగు", "हिन्दी", "English"}
    for node in device.screen():
        if node.get("package") == APP and node.get("text") in supported:
            device.tap_node(node)
            break
    else:
        raise SmokeFailure("No language selector on the app's home screen.")
    for language, heading in [("తెలుగు", "ఏం చేద్దాం?"), ("हिन्दी", "क्या करना चाहेंगे?"),
                              ("English", HOME)]:
        nodes = device.screen()
        options = [node for node in nodes if node.get("text") == language and device.center(node)]
        if not options:
            raise SmokeFailure(f"The language dialog did not offer {language}.")
        device.tap_node(options[-1])
        device.find(heading, swipe=False)
        device.screenshot({"తెలుగు": "home-te", "हिन्दी": "home-hi", "English": "home-en"}[language])
        if language != "English":
            device.tap(language, swipe=False)
    return "English, Telugu, and Hindi headings verified."


def youtube(device, search):
    task = "Search YouTube" if search else "Watch YouTube"
    device.enter_task(task)
    if search:
        device.edit("Cooking")
        device.screenshot("youtube-search")
        device.tap("Open YouTube")
    package = device.external(YOUTUBE | BROWSERS, "Open YouTube with the YouTube app or a web browser.")
    return f"Foreground handoff to {package} verified. No external controls tapped."


def photo(device):
    device.enter_task("Take a photo")
    package = device.external(CAMERAS, "No camera app is available.")
    try:
        device.camera_control({"shutter_button", "photo_shutter_button"}, {"take photo", "take picture", "shutter"})
        if device.top_package() in CAMERAS:
            device.camera_control({"done_button", "confirm_button", "done", "btn_done"}, {"done", "save", "confirm", "ok"})
        device.find("Saved to your gallery.")
        device.screenshot("camera-saved")
        return f"{package} returned a saved capture."
    except SmokeSkip as error:
        if device.top_package() in CAMERAS:
            device.key("KEYCODE_BACK")
        raise SmokeSkip(f"Camera handoff to {package} passed. {error}") from error


def cancel_video(device):
    device.enter_task("Record a video")
    package = device.external(CAMERAS, "No camera app is available.")
    device.key("KEYCODE_BACK")
    device.find("Nothing was saved. You can try again.")
    return f"Video handoff to {package} and cancellation verified."


def whatsapp(device):
    device.enter_task("Message on WhatsApp")
    draft = "Phone Guide smoke draft"
    device.edit(draft)
    device.find(draft, swipe=False)
    device.find("Choose contact")
    device.screenshot("whatsapp-draft")
    return "Draft entered in Phone Guide. WhatsApp was never opened."


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial", help="Android emulator serial such as emulator-5554")
    parser.add_argument("--adb", default="adb", help="Path to adb")
    parser.add_argument("--screenshots", nargs="?", type=Path,
                        const=Path("app/build/reports/phone-guide"),
                        help="Save Phone Guide screenshots to the optional directory")
    args = parser.parse_args()
    if not re.fullmatch(r"emulator-\d+", args.serial):
        parser.error("Provide an Android emulator serial. Physical devices are refused.")

    try:
        device = Emulator(args.adb, args.serial, args.screenshots)
    except SmokeFailure as error:
        print(f"FAIL setup: {error}", file=sys.stderr)
        return 1

    checks = [
        ("Languages", languages),
        ("Photo capture", photo),
        ("Video cancellation", cancel_video),
        ("YouTube play", lambda device: youtube(device, False)),
        ("YouTube search", lambda device: youtube(device, True)),
        ("WhatsApp draft", whatsapp),
    ]
    failures = 0
    try:
        for name, check in checks:
            try:
                print(f"PASS {name}: {check(device)}", flush=True)
            except SmokeSkip as error:
                print(f"SKIP {name}: {error}", flush=True)
            except SmokeFailure as error:
                failures += 1
                print(f"FAIL {name}: {error}", flush=True)
    finally:
        device.shell("rm", "-f", device.dump_path)
    return int(failures > 0)


if __name__ == "__main__":
    sys.exit(main())
