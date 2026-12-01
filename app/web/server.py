"""Display the real Android emulator. Forward only actions made by the user."""

from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import shlex
import struct
import subprocess
import threading
import time

HERE = Path(__file__).resolve().parent
ADB = os.environ.get("ADB", "adb")
SERIAL = os.environ.get("ADB_SERIAL", "emulator-5582")
PORT = int(os.environ.get("PORT", "3000"))
BIND_HOST = os.environ.get("BIND_HOST", "127.0.0.1")
lock = threading.Lock()
frame = None
dimensions = (0, 0)
status = "Waiting for the Android emulator to boot."


def adb(*args, timeout=20):
    return subprocess.run([ADB, "-s", SERIAL, *args], check=True,
                          stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=timeout).stdout


def capture():
    global frame, dimensions, status
    while True:
        try:
            image = adb("exec-out", "screencap", "-p")
            if not image.startswith(b"\x89PNG\r\n\x1a\n") or len(image) < 24:
                raise ValueError("Android has not produced a screen yet.")
            size = struct.unpack(">II", image[16:24])
            with lock:
                frame = image
                dimensions = size
                status = "Connected to the real Android emulator."
        except (OSError, subprocess.SubprocessError, ValueError):
            with lock:
                frame = None
                status = "Android is starting or disconnected. The first software-emulated boot can be very slow."
        time.sleep(.5)


def coordinate(value, limit):
    if type(value) is not int or not 0 <= value < limit:
        raise ValueError("Touch is outside the Android screen")
    return str(value)


class Handler(BaseHTTPRequestHandler):
    def send(self, code, body, kind="application/json; charset=utf-8"):
        if isinstance(body, dict):
            body = json.dumps(body).encode()
        self.send_response(code)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        route = self.path.split("?", 1)[0]
        if route == "/api/status":
            with lock:
                result = {"connected": frame is not None, "message": status,
                          "width": dimensions[0], "height": dimensions[1]}
            self.send(200, result)
        elif route == "/frame.png":
            with lock:
                image = frame
            if image is None:
                self.send(503, {"message": "Android screen is not ready"})
            else:
                self.send(200, image, "image/png")
        elif route in ("/", "/app.js", "/style.css"):
            name, kind = {"/": ("index.html", "text/html; charset=utf-8"),
                          "/app.js": ("app.js", "text/javascript; charset=utf-8"),
                          "/style.css": ("style.css", "text/css; charset=utf-8")}[route]
            self.send(200, (HERE / name).read_bytes(), kind)
        else:
            self.send(404, {"message": "Not found"})

    def do_POST(self):
        if self.path != "/api/input":
            return self.send(404, {"message": "Not found"})
        # The bridge is local, but reject browser requests from another origin.
        origin = self.headers.get("Origin")
        if origin and origin not in (f"http://{self.headers.get('Host')}", f"https://{self.headers.get('Host')}"):
            return self.send(403, {"message": "Use the local mirror page"})
        try:
            length = int(self.headers.get("Content-Length", 0))
            if not 0 < length <= 4096:
                raise ValueError("Input is empty or too large")
            data = json.loads(self.rfile.read(length))
            if not isinstance(data, dict):
                raise ValueError("Expected an input object")
            with lock:
                width, height = dimensions
                connected = frame is not None
            if not connected:
                return self.send(503, {"message": "Wait for Android to boot"})
            action = data.get("action")
            if action in ("tap", "swipe"):
                x = coordinate(data.get("x"), width)
                y = coordinate(data.get("y"), height)
                if action == "tap":
                    adb("shell", "input", "tap", x, y)
                else:
                    end_x = coordinate(data.get("endX"), width)
                    end_y = coordinate(data.get("endY"), height)
                    duration = data.get("duration", 300)
                    if type(duration) is not int or not 50 <= duration <= 1000:
                        raise ValueError("Invalid swipe duration")
                    adb("shell", "input", "swipe", x, y, end_x, end_y, str(duration))
            elif action == "key":
                key = data.get("key")
                if key not in ("HOME", "BACK", "ENTER", "DEL", "APP_SWITCH"):
                    raise ValueError("Unsupported key")
                adb("shell", "input", "keyevent", "KEYCODE_" + key)
            elif action == "text":
                text = data.get("text")
                if not isinstance(text, str) or not 1 <= len(text) <= 500 or not text.isascii() or any(ord(c) < 32 for c in text):
                    raise ValueError("Direct text entry supports 1 to 500 printable English characters. Use Android's keyboard for other languages.")
                adb("shell", "input", "text", shlex.quote(text.replace(" ", "%s")))
            else:
                raise ValueError("Unsupported input")
            self.send(200, {"ok": True})
        except (ValueError, TypeError) as error:
            self.send(400, {"message": str(error)})
        except (OSError, subprocess.SubprocessError):
            self.send(503, {"message": "Android did not accept this input. Wait for the emulator and try again."})


if __name__ == "__main__":
    threading.Thread(target=capture, daemon=True).start()
    server = ThreadingHTTPServer((BIND_HOST, PORT), Handler)
    print(f"Real Android mirror on port {PORT}, device {SERIAL}", flush=True)
    server.serve_forever()
