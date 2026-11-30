#!/usr/bin/env python3
"""ADB helpers for testing Phone Guide on a disposable Android emulator."""

import re
import subprocess
import time
from uuid import uuid4
import xml.etree.ElementTree as ET

APP = "app.phoneguide"
BOUNDS = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")


class SmokeFailure(RuntimeError):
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
        for _ in range(6):
            for node in self.screen():
                if node.get("class") == "android.widget.EditText":
                    self.tap_node(node)
                    self.shell("input", "text", value.replace(" ", "%s"))
                    self.key("KEYCODE_ENTER")
                    return
            time.sleep(.3)
        raise SmokeFailure("The task had no editable input.")
