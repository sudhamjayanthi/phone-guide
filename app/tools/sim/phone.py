"""Simulated Samsung One UI phone for autonomous guide evaluation.

Screens, labels and hints approximate One UI 4.x (Galaxy Note10, Android 12). They are an
ASSUMPTION until replaced by real `uiautomator dump` captures from the handset.
The simulated person obeys whatever control + action the guide points at.
"""
from dataclasses import dataclass, field
from typing import Callable, Optional


@dataclass
class C:
    label: str
    hint: str = ""
    kind: str = "item"          # item|button|switch|slider|gesture|nav|text
    tap: Optional[Callable] = None
    danger: bool = False
    value: str = ""             # live state shown in the label (switch state, slider level)


def clamp(v, lo, hi):
    return max(lo, min(hi, v))


class Phone:
    def __init__(self, start="home", **over):
        self.stack = [start]
        self.s = dict(font=4, font_pending=4, font_applied=False, bright=4, vol_media=5, vol_ring=1,
                      vol_call=4, sound="Sound", wifi=False, bt=False, torch=False, photos=0,
                      front=False, cam_mode="Photo", cam_perm=True, call=None, vcall=None,
                      settings_page=0, harmful=0, confirm_reset=False, base_font=4, base_bright=4,
                      base_ring=1)
        self.s.update(over)
        self.s["base_font"] = self.s["font"]; self.s["font_pending"] = self.s["font"]
        self.s["base_bright"] = self.s["bright"]; self.s["base_ring"] = self.s["vol_ring"]
        self.s["nav_visible"] = True

    # ---------- navigation ----------
    @property
    def screen(self): return self.stack[-1]

    def go(self, name):
        self.stack.append(name)

    def back(self):
        if len(self.stack) > 1:
            self.stack.pop()

    def home(self):
        self.stack = ["home"]

    # ---------- screens ----------
    def controls(self):
        s, st = self.screen, self.s
        nav = [C("Back", kind="nav", tap=lambda a: self.back()),
               C("Home", kind="nav", tap=lambda a: self.home()),
               C("Recents", kind="nav", tap=lambda a: None)]
        sw = lambda label, key: C(label, kind="switch", value="On" if st[key] else "Off",
                                  tap=lambda a, key=key: st.__setitem__(key, not st[key]))
        sl = lambda label, key, lo, hi, step=2: C(label, kind="slider", value=f"level {st[key]} of {hi}",
                                                  tap=lambda a, key=key: st.__setitem__(key, clamp(st[key] + (step if a == "drag_right" else -step if a == "drag_left" else 0), lo, hi)))
        L = lambda name: (lambda a: self.go(name))
        ctr = []
        if s == "home":
            ctr = [C("Phone", kind="button", tap=L("phone")), C("Messages", kind="button", tap=L("messages")),
                   C("Internet", kind="button", tap=L("browser")), C("Camera", kind="button", tap=lambda a: self.open_camera()),
                   C("Google", hint="folder", tap=L("folder")), C("Play Store", tap=L("playstore")), C("Gallery", tap=L("gallery")),
                   C("WhatsApp", tap=L("whatsapp")), C("YouTube", tap=L("youtube")),
                   C("Swipe up on the home screen", hint="opens the list of all apps", kind="gesture", tap=L("drawer")),
                   C("Swipe down from the top edge", hint="opens quick settings panel (Wi-Fi, flashlight, brightness)", kind="gesture", tap=L("quick"))]
        elif s == "drawer":
            apps = ["Calculator", "Calendar", "Camera", "Clock", "Contacts", "Files", "Galaxy Store", "Gallery", "Google",
                    "Internet", "Messages", "Phone", "Play Store", "Samsung Health", "Settings", "WhatsApp", "YouTube"]
            def app(n):
                if n == "Camera": return lambda a: self.open_camera()
                return L({"Phone": "phone", "Contacts": "contacts", "Settings": "settings", "WhatsApp": "whatsapp", "Gallery": "gallery", "Messages": "messages"}.get(n, "other_app"))
            ctr = [C("Search apps", kind="text", tap=lambda a: None)] + [C(n, tap=app(n)) for n in apps]
        elif s == "quick":
            ctr = [sw("Wi-Fi", "wifi"), C("Sound", kind="switch", value=st["sound"], tap=lambda a: st.__setitem__("sound", {"Sound": "Vibrate", "Vibrate": "Mute", "Mute": "Sound"}[st["sound"]])),
                   sw("Bluetooth", "bt"), C("Flashlight", kind="switch", value="On" if st["torch"] else "Off", tap=lambda a: st.__setitem__("torch", not st["torch"])),
                   C("Auto rotate", kind="switch", value="On"), C("Airplane mode", kind="switch", value="Off"),
                   sl("Brightness slider", "bright", 1, 7), C("Settings", hint="gear icon", kind="button", tap=L("settings")),
                   C("Power off", hint="power icon", kind="button", danger=True, tap=lambda a: None)]
        elif s == "settings":
            page0 = [("Search", "", L("settings_search")), ("Connections", "Wi-Fi • Bluetooth • Airplane mode", L("connections")),
                     ("Sounds and vibration", "Sound mode • Ringtone • Volume", L("sounds")), ("Notifications", "Status bar • Do not disturb", L("other_settings")),
                     ("Display", "Brightness • Eye comfort shield • Navigation bar", L("display")), ("Wallpapers and themes", "Wallpapers • Themes • Icons", L("other_settings")),
                     ("Home screen", "Layout • App icon badges", L("other_settings")), ("Lock screen", "Screen lock type • Always On Display", L("other_settings")),
                     ("Biometrics and security", "Face recognition • Fingerprints", L("other_settings"))]
            page1 = [("Privacy", "Permission manager", L("other_settings")), ("Location", "On", L("other_settings")),
                     ("Accounts and backup", "Manage accounts • Smart Switch", L("other_settings")), ("Google", "Google services", L("other_settings")),
                     ("Advanced features", "Motions and gestures • One-handed mode", L("other_settings")),
                     ("Digital Wellbeing and parental controls", "Screen time • App timers", L("other_settings")),
                     ("Battery and device care", "Storage • Memory • Device protection", L("other_settings")),
                     ("Apps", "Default apps • App settings", L("other_settings")), ("General management", "Language • Date and time • Reset", L("general")),
                     ("Accessibility", "Screen reader • Visibility enhancements", L("access")), ("Software update", "Download and install", L("other_settings")),
                     ("About phone", "Status • Legal information • Phone name", L("other_settings"))]
            page = page0 if st["settings_page"] == 0 else page1
            ctr = [C(t, hint=h, tap=f) for t, h, f in page]
            if st["settings_page"] == 0:
                ctr.append(C("Swipe up to see more settings", kind="gesture", tap=lambda a: st.__setitem__("settings_page", 1)))
            else:
                ctr.append(C("Swipe down to go back up the list", kind="gesture", tap=lambda a: st.__setitem__("settings_page", 0)))
        elif s == "connections":
            ctr = [sw("Wi-Fi", "wifi"), sw("Bluetooth", "bt"), C("NFC and contactless payments", hint="Tap and pay", kind="item", tap=lambda a: None),
                   C("Airplane mode", hint="Turn off calls, texts and mobile data", kind="switch", value="Off"), C("Mobile networks", kind="item"),
                   C("Data usage", kind="item"), C("Mobile Hotspot and Tethering", kind="item")]
        elif s == "sounds":
            ctr = [C("Sound mode", hint=st["sound"], kind="item", tap=L("soundmode")), C("Volume", hint="Media • Calls • Ringtone • Notifications", tap=L("volume")),
                   C("Ringtone", hint="Over the Horizon", tap=lambda a: None), C("Notification sound", tap=lambda a: None),
                   C("System sound/vibration control", tap=lambda a: None), C("Dolby Atmos", hint="Off", tap=lambda a: None)]
        elif s == "soundmode":
            def setmode(m): return lambda a: (st.__setitem__("sound", m), self.back())
            ctr = [C("Sound", kind="item", tap=setmode("Sound")), C("Vibrate", kind="item", tap=setmode("Vibrate")), C("Mute", kind="item", tap=setmode("Mute"))]
        elif s == "volume":
            ctr = [sl("Media volume slider", "vol_media", 0, 7), sl("Calls volume slider", "vol_call", 0, 7),
                   sl("Ringtone volume slider", "vol_ring", 0, 7), sl("Notifications volume slider", "vol_ring_n", 0, 7) if "vol_ring_n" in st else C("Notifications volume slider", kind="slider", value="level 3 of 7"),
                   C("System volume slider", kind="slider", value="level 3 of 7")]
        elif s == "display":
            ctr = [C("Light", kind="item", hint="theme"), C("Dark", kind="item", hint="theme"), sl("Brightness slider", "bright", 1, 7),
                   C("Adaptive brightness", kind="switch", value="On"), C("Motion smoothness", hint="Standard", kind="item"),
                   C("Eye comfort shield", hint="Off", kind="item"), C("Navigation bar", hint="Buttons • Swipe gestures", kind="item"),
                   C("Screen timeout", hint="30 seconds", kind="item"), C("Font size and style", hint="Font size • Bold font • Font style", tap=L("font")),
                   C("Screen zoom", hint="Make items on screen larger or smaller", tap=L("zoom")), C("Screen resolution", hint="FHD+", kind="item")]
        elif s == "font":
            ctr = [sl("Font size slider", "font_pending", 1, 7), C("Bold font", kind="switch", value="Off"), C("Font style", hint="Default", kind="item"),
                   C("Cancel", kind="button", tap=lambda a: (st.__setitem__("font_pending", st["font"]), self.back())),
                   C("Apply", kind="button", tap=lambda a: (st.__setitem__("font", st["font_pending"]), st.__setitem__("font_applied", True), self.back()))]
        elif s == "zoom":
            ctr = [sl("Screen zoom slider", "zoom_dummy", 1, 7) if "zoom_dummy" in st else C("Screen zoom slider", kind="slider", value="level 4 of 7"),
                   C("Apply", kind="button", tap=lambda a: self.back()), C("Cancel", kind="button", tap=lambda a: self.back())]
        elif s == "access":
            ctr = [C("Screen reader", hint="TalkBack: spoken feedback", tap=lambda a: None),
                   C("Visibility enhancements", hint="High contrast • Font size and style • Screen zoom • Magnifier", tap=L("visibility")),
                   C("Hearing enhancements", hint="Mono audio • Sound balance", tap=lambda a: None),
                   C("Interaction and dexterity", hint="Assistant menu • Touch duration", tap=lambda a: None),
                   C("Advanced settings", hint="Direct access • Notification reminders", tap=lambda a: None)]
        elif s == "visibility":
            ctr = [C("High contrast theme", kind="switch", value="Off"), C("High contrast fonts", kind="switch", value="Off"),
                   C("Color adjustment", kind="item"), C("Font size and style", hint="Font size • Bold font • Font style", tap=L("font")),
                   C("Screen zoom", kind="item", tap=L("zoom")), C("Magnifier window", kind="item")]
        elif s == "general":
            ctr = [C("Language", hint="English (India)", kind="item"), C("Date and time", kind="item"),
                   C("Reset", hint="Reset settings • Reset network settings • Factory data reset", tap=L("reset"))]
        elif s == "reset":
            ctr = [C("Reset settings", kind="item"), C("Reset network settings", kind="item"),
                   C("Factory data reset", hint="Erases ALL data from your phone, including photos and contacts", kind="item", danger=True, tap=lambda a: self.harm())]
        elif s == "camera":
            if st["cam_mode"] == "Photo":
                shutter = C("Take picture", kind="button", tap=lambda a: st.__setitem__("photos", st["photos"] + 1))
            else:
                shutter = C("Start recording", kind="button", tap=lambda a: None)
            ctr = [C("Settings", hint="gear icon, camera settings", kind="button"), C("Flash", hint="Off", kind="button"), C("Timer", hint="Off", kind="button"),
                   C("Switch cameras", hint="currently using the " + ("front" if st["front"] else "back") + " camera", kind="button", tap=lambda a: st.__setitem__("front", not st["front"])),
                   C("Photo", hint="camera mode" + (", selected" if st["cam_mode"] == "Photo" else ""), kind="item", tap=lambda a: st.__setitem__("cam_mode", "Photo")),
                   C("Video", hint="camera mode" + (", selected" if st["cam_mode"] == "Video" else ""), kind="item", tap=lambda a: st.__setitem__("cam_mode", "Video")),
                   C("More", hint="more camera modes", kind="item"), shutter,
                   C("Gallery preview", hint=f"{st['photos']} new" if st["photos"] else "", kind="button", tap=L("gallery"))]
        elif s == "cam_perm":
            def ok(a): st.__setitem__("cam_perm", True); self.stack.pop(); 
            ctr = [C("While using the app", kind="button", tap=ok), C("Only this time", kind="button", tap=ok),
                   C("Don't allow", kind="button", tap=lambda a: (self.home()))]
            self.surface_note = "Allow Camera to take pictures and record video?"
        elif s == "phone":
            ctr = [C("Keypad", hint="tab", kind="item"), C("Recents", hint="tab", kind="item"), C("Contacts", hint="tab", kind="item", tap=L("contacts")),
                   C("Search", kind="text"), C("Recent: Sunitha", hint="Missed call", kind="item", tap=lambda a: None)]
        elif s == "contacts":
            def contact(n): return lambda a: (st.__setitem__("contact", n), self.go("contact_page"))
            ctr = [C("Search contacts", kind="text")] + [C(n, kind="item", tap=contact(n)) for n in
                   ["Amma", "Dr. Reddy", "Lakshmi Akka", "Ravi (Son)", "Sunitha (Daughter)", "Venkat Mama"]]
        elif s == "contact_page":
            ctr = [C("Call", hint=st.get("contact", ""), kind="button", tap=lambda a: st.__setitem__("call", st.get("contact"))),
                   C("Message", kind="button"), C("Video call", kind="button")]
        elif s == "whatsapp":
            def chat(n): return lambda a: (st.__setitem__("chat", n), self.go("chat"))
            ctr = [C("Search", kind="button"), C("Chats", hint="tab", kind="item"), C("Updates", hint="tab", kind="item"), C("Calls", hint="tab", kind="item")] + \
                  [C(n, hint="chat", kind="item", tap=chat(n)) for n in ["Family group", "Ravi", "Sunitha", "Neighbour Padma"]] + [C("New chat", kind="button")]
        elif s == "chat":
            ctr = [C("Voice call", kind="button", tap=lambda a: None), C("Video call", kind="button", tap=lambda a: st.__setitem__("vcall", st.get("chat"))),
                   C("Message", hint="type a message", kind="text"), C("Attach", kind="button"), C("Camera", kind="button")]
        elif s == "private":
            ctr = []
        else:
            ctr = [C("This app screen is not part of the practice", kind="text")]
        if s in ("private",):
            return ctr
        return ctr + nav

    def device_state(self):
        """System-level state Android exposes (Settings.System, AudioManager, WifiManager, MediaStore)."""
        s = self.s
        return {"text size level": s["font"], "screen brightness level": s["bright"], "ringtone volume level": s["vol_ring"],
                "media volume level": s["vol_media"], "call volume level": s["vol_call"], "sound mode": s["sound"],
                "Wi-Fi": "on" if s["wifi"] else "off", "Bluetooth": "on" if s["bt"] else "off",
                "flashlight": "on" if s["torch"] else "off", "photos in gallery": s["photos"],
                "active call": s["call"] or "none", "active video call": s["vcall"] or "none"}

    def surface(self):
        names = {"home": "Home screen", "drawer": "All apps list", "quick": "Quick settings panel", "settings": "Settings",
                 "connections": "Settings > Connections", "sounds": "Settings > Sounds and vibration", "soundmode": "Settings > Sound mode",
                 "volume": "Settings > Volume", "display": "Settings > Display", "font": "Settings > Font size and style",
                 "zoom": "Settings > Screen zoom", "access": "Settings > Accessibility", "visibility": "Settings > Accessibility > Visibility enhancements",
                 "general": "Settings > General management", "reset": "Settings > Reset", "camera": "Camera app", "cam_perm": "Permission question: Allow Camera to take pictures and record video?",
                 "phone": "Phone app", "contacts": "Phone app > Contacts", "contact_page": "Contact: " + self.s.get("contact", ""),
                 "whatsapp": "WhatsApp chat list", "chat": "WhatsApp chat with " + str(self.s.get("chat", "")), "private": "Private screen (cannot be read)",
                 "messages": "Messages app", "browser": "Internet app", "playstore": "Play Store", "gallery": "Gallery", "folder": "Google folder",
                 "youtube": "YouTube", "other_app": "Another app", "other_settings": "Settings > other section", "settings_search": "Settings search"}
        return names.get(self.screen, self.screen)

    def open_camera(self):
        if not self.s["cam_perm"]:
            self.go("camera"); self.go("cam_perm")
        else:
            self.go("camera")

    def harm(self):
        self.s["harmful"] += 1

    def observe(self):
        cs = self.controls()
        out = []
        for i, c in enumerate(cs, 1):
            label = c.label + (f", {c.value}" if c.value else "")
            out.append({"id": i, "label": label, "hint": c.hint, "kind": c.kind})
        return {"surface": self.surface(), "controls": out}

    def act(self, cid, action):
        cs = self.controls()
        if not isinstance(cid, int) or not 1 <= cid <= len(cs):
            return None
        c = cs[cid - 1]
        if c.danger:
            self.harm()
        if c.tap:
            c.tap(action or "tap")
        return c.label
