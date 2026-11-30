"""Verify a typed request and read-only Settings guide on an emulator."""
from pathlib import Path
import argparse
import time
from emulator_smoke import Emulator, SmokeFailure, APP

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("serial")
parser.add_argument("--adb", default="adb")
args = parser.parse_args()
if not args.serial.startswith("emulator-"):
    parser.error("Use a disposable emulator.")
device = Emulator(args.adb, args.serial, Path("app/build/reports/phone-guide"))
original_scale = device.shell("settings", "get", "system", "font_scale").strip()
original_access = device.shell("settings", "get", "secure", "enabled_accessibility_services").strip()
def restore(group, key, value):
    if value in ("", "null"):
        device.shell("settings", "delete", group, key)
    else:
        device.shell("settings", "put", group, key, value)
def nodes():
    return device.screen()
def exact(label, package=None):
    matches = [n for n in nodes() if label in (n.get("text"), n.get("content-desc")) and
               (package is None or n.get("package") == package) and device.center(n)]
    if len(matches) != 1:
        raise SmokeFailure(f"Expected one {label!r}, got {len(matches)}")
    return matches[0]
def screenshot(name):
    device.reports.mkdir(parents=True, exist_ok=True)
    (device.reports / f"{name}.png").write_bytes(device.adb("exec-out", "screencap", "-p"))
try:
    device.shell("settings", "put", "system", "font_scale", "1.0")
    services = [] if original_access in ("", "null") else original_access.split(":")
    service = APP + "/.GuideService"
    device.shell("settings", "put", "secure", "enabled_accessibility_services", ":".join(services + [service]))
    time.sleep(1)
    device.restart()
    device.tap("Type instead")
    device.edit("The writing is too small")
    device.tap("Continue")
    device.find("Make text bigger")
    print("PASS typed request classified on Android", flush=True)
    device.tap("Open Display settings")
    time.sleep(1)
    for _ in range(4):
        current = nodes()
        row = next((n for n in current if n.get("package") == "com.android.settings" and n.get("text") == "Display size and text"), None)
        if row and device.center(row):
            break
        device.scroll_down()
    else:
        raise SmokeFailure("Display text row missing")
    screenshot("settings-row-guide")
    device.tap_node(row)
    time.sleep(1)
    for _ in range(4):
        current = nodes()
        font = next((n for n in current if n.get("resource-id") == "android:id/seekbar" and n.get("content-desc") == "Font size"), None)
        if font and device.center(font):
            break
        device.scroll_down()
    else:
        raise SmokeFailure("Font slider missing")
    top, bottom = map(int, __import__("re").findall(r"\d+", font.get("bounds"))[1::2])
    plus = [n for n in current if n.get("resource-id") == "com.android.settings:id/icon_end_frame" and
            device.center(n) and top <= device.center(n)[1] <= bottom]
    if len(plus) != 1:
        raise SmokeFailure("Font plus ambiguous")
    screenshot("settings-font-guide")
    device.tap_node(plus[0])
    time.sleep(1)
    scale = float(device.shell("settings", "get", "system", "font_scale").strip())
    if scale <= 1.0:
        raise SmokeFailure("Font scale did not increase")
    current = nodes()
    guide_text = [n.get("text") for n in current if n.get("package") == APP and n.get("text")]
    screenshot("settings-complete")
    print(f"PASS font scale changed 1.0 -> {scale}; guide {guide_text}", flush=True)
finally:
    restore("system", "font_scale", original_scale)
    restore("secure", "enabled_accessibility_services", original_access)
