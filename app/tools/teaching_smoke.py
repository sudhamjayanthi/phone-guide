#!/usr/bin/env python3
"""Verify model-guided font sizing on a disposable Pixel Android emulator."""

import argparse
from pathlib import Path
import re
import time

from emulator_smoke import APP, BOUNDS, Emulator, SmokeFailure


SETTINGS = "com.android.settings"
LAUNCHER = "com.google.android.apps.nexuslauncher"
GUIDE = APP + "/.GuideService"


def wait_for(description, probe, timeout=60):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        result = probe()
        if result:
            return result
        time.sleep(0.4)
    raise SmokeFailure(f"Timed out waiting for {description}.")


def find_control(device, package, labels, *, resource=None):
    matches = [
        node for node in device.screen()
        if node.get("package") == package
        and (not labels or labels & {node.get("text"), node.get("content-desc")})
        and (resource is None or node.get("resource-id") == resource)
        and device.center(node)
    ]
    return matches[0] if len(matches) == 1 else None


def screenshot(device, label):
    device.reports.mkdir(parents=True, exist_ok=True)
    (device.reports / f"teaching-{label}.png").write_bytes(
        device.adb("exec-out", "screencap", "-p")
    )


def guided_tap(device, control, label):
    x, y = device.center(control)

    def highlight_covers_target():
        windows = device.shell("dumpsys", "window", "windows")
        for block in re.split(r"\n\s*Window #\d+", windows):
            if "Phone Guide highlight" not in block.partition("\n")[0]:
                continue
            frame = re.search(r"\b(?:mFrame|frame)=(" + BOUNDS.pattern + r")", block)
            if frame:
                left, top, right, bottom = map(int, frame.groups()[1:])
                if left <= x < right and top <= y < bottom:
                    return True
        return False

    wait_for(f"the guide to highlight {label}", highlight_covers_target)
    screenshot(device, label)
    device.tap_node(control)
    print(f"PASS highlighted and user tapped {label}", flush=True)


def font_plus(device):
    nodes = [
        node for node in device.screen()
        if node.get("package") == SETTINGS and device.center(node)
    ]
    font = [
        node for node in nodes
        if node.get("resource-id") == "android:id/seekbar"
        and node.get("content-desc") == "Font size"
    ]
    if len(font) != 1:
        return None
    _, top, _, bottom = map(int, BOUNDS.fullmatch(font[0].get("bounds")).groups())
    buttons = [
        node for node in nodes
        if node.get("resource-id") == SETTINGS + ":id/icon_end_frame"
        and top <= device.center(node)[1] <= bottom
    ]
    return buttons[0] if len(buttons) == 1 else None


def smoke(device):
    device.shell("run-as", APP, "test", "-s", "files/guidemodel.litertlm")
    device.restart()
    edit = find_control(device, APP, {"Your request", "What do you want to do?"})
    if edit is None and device.find("Type instead", swipe=False, required=False):
        device.tap("Type instead")
    device.edit("The writing is too small")
    proceed = device.find("Continue", swipe=False, required=False)
    if proceed is not None:
        device.tap_node(proceed)
    device.tap("Teach me", swipe=False)
    if device.top_package() == APP:
        device.key("KEYCODE_HOME")
    wait_for("Pixel Launcher", lambda: device.top_package() == LAUNCHER)
    settings = find_control(device, LAUNCHER, {"Settings"})
    if settings is None:
        device.scroll_down()
        settings = wait_for("Settings icon", lambda: find_control(device, LAUNCHER, {"Settings"}))
    guided_tap(device, settings, "settings")
    wait_for("Settings to open", lambda: device.top_package() == SETTINGS)

    display = wait_for("Display row", lambda: find_control(device, SETTINGS, {"Display", "Display & touch"}))
    guided_tap(device, display, "display")
    label = {"Display size and text"}
    size = find_control(device, SETTINGS, label)
    if size is None:
        device.scroll_down()
        size = wait_for("Display size and text", lambda: find_control(device, SETTINGS, label))
    guided_tap(device, size, "display-size-and-text")

    plus = wait_for("Font size plus", lambda: font_plus(device))
    if float(device.shell("settings", "get", "system", "font_scale").strip()) != 1.0:
        raise SmokeFailure("Font size changed before the user tapped the font control.")
    guided_tap(device, plus, "font-plus")
    scale = wait_for("font scale increase", lambda: read_increased_scale(device))
    screenshot(device, "complete")
    print(f"PASS font scale changed from 1.0 to {scale}", flush=True)


def read_increased_scale(device):
    scale = float(device.shell("settings", "get", "system", "font_scale").strip())
    return scale if scale > 1.0 else None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial")
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--screenshots", type=Path,
                        default=Path(__file__).resolve().parents[1] / "build/reports/phone-guide")
    args = parser.parse_args()
    if not re.fullmatch(r"emulator-\d+", args.serial):
        parser.error("Use a disposable emulator. Physical devices are refused.")
    device = Emulator(args.adb, args.serial, args.screenshots)
    original = {
        ("system", "font_scale"): None,
        ("secure", "enabled_accessibility_services"): None,
        ("secure", "accessibility_enabled"): None,
    }
    for group, name in original:
        original[group, name] = device.shell("settings", "get", group, name).strip()
    try:
        services = original["secure", "enabled_accessibility_services"]
        enabled = [] if services in ("", "null") else services.split(":")
        device.shell("settings", "put", "secure", "enabled_accessibility_services",
                     ":".join(dict.fromkeys([*enabled, GUIDE])))
        device.shell("settings", "put", "secure", "accessibility_enabled", "1")
        device.shell("settings", "put", "system", "font_scale", "1.0")
        smoke(device)
    finally:
        for (group, name), value in original.items():
            if value in ("", "null"):
                device.shell("settings", "delete", group, name)
            else:
                device.shell("settings", "put", group, name, value)
        device.shell("rm", "-f", device.dump_path)


if __name__ == "__main__":
    main()
