#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Score VibeOS v5 app captures (Robolectric PNGs) against headless-rendered HTML mockups.

Ported from the v5 handover's tools/pixelmatch.py and adapted to run offline inside the
vibeos-pixelmatch container (Debian Bookworm + headless Chromium + Pillow, --network=none):
  - Serves React 18.3.1, ReactDOM 18.3.1, and @babel/standalone 7.29.0 from local
    SRI-verified copies via CDP Fetch.enable / Fetch.fulfillRequest (zero network access).
  - Blocks external Google Fonts and injects the app's bundled Inter 4.1 static TTFs
    (vendor/vibeos/ui/design/res/font/inter_{extralight,light}.ttf) via @font-face data URIs.
  - Freezes window.Date and Emulation.setTimezoneOverride per screen to the capture epoch
    and timezone recorded in <Name>.meta.json (or --epoch / --timezone).
  - Masks system bar rectangles (loaded from devices/<codename>/device.json via
    --device, or default 1272 x 2800 px / DPR 3 reference profile) and scores
    % matching pixels (tolerance <= 24 per channel, PASS >= 99.00%).

Exit status: 0 all pass, 1 mismatch, 2 capture/render error.
"""

from __future__ import annotations

import argparse
import base64
import csv
import hashlib
import http.client
import io
import json
import math
import os
from pathlib import Path
import shutil
import socket
import struct
import subprocess
import sys
import tempfile
import time
from contextlib import contextmanager, suppress
from urllib.parse import urlsplit

try:
    from PIL import Image, ImageChops, ImageDraw
except ImportError:  # pragma: no cover - Pillow is installed in the pixelmatch container
    Image = ImageChops = ImageDraw = None


SCRIPT_DIR = Path(__file__).resolve().parent
VENDOR_JS_DIR = SCRIPT_DIR / "vendor"
DEFAULT_FONTS = Path("/src/vendor/vibeos/ui/design/res/font")
DEFAULT_MOCKUPS = Path("/mockups")

# Exact CDN URLs requested by design/mockups/support.js mapped to local SRI-verified copies.
OFFLINE_CDN_ASSETS = {
    "https://cdn.jsdelivr.net/npm/react@18.3.1/umd/react.production.min.js": (
        VENDOR_JS_DIR / "react.production.min.js"
    ),
    "https://cdn.jsdelivr.net/npm/react-dom@18.3.1/umd/react-dom.production.min.js": (
        VENDOR_JS_DIR / "react-dom.production.min.js"
    ),
    "https://cdn.jsdelivr.net/npm/@babel/standalone@7.29.0/babel.min.js": (
        VENDOR_JS_DIR / "babel.min.js"
    ),
}

# Default reference phone profile: 1272 x 2800 px @ 480 dpi (DPR 3).
# Override per target device via --device <codename> (reads devices/<codename>/device.json
# display.pixelmatch) or explicit --size / --dpr / --status-bar / --nav-bar flags.
DEVICES_DIR = SCRIPT_DIR.parent.parent / "devices"
DEFAULT_SIZE = (1272, 2800)
DEFAULT_DPR = 3.0
DEFAULT_STATUS_BAR = (0, 0, 1272, 141)
DEFAULT_NAV_BAR = (0, 2728, 1272, 2800)
DEFAULT_EPOCH = 1797500460  # 2026-12-17T09:41:00Z
DEFAULT_TIMEZONE = "UTC"


def load_device_profile(codename: str, devices_dir: Path = DEVICES_DIR) -> dict:
    """Load pixelmatch display geometry from devices/<codename>/device.json."""
    path = devices_dir / codename / "device.json"
    if not path.is_file():
        raise FileNotFoundError(f"Unknown device {codename!r}: missing {path}")
    raw = json.loads(path.read_text(encoding="utf-8"))
    pm = (raw.get("display") or {}).get("pixelmatch") or {}
    if not pm:
        raise ValueError(f"{path} has no display.pixelmatch section")
    size = tuple(int(v) for v in pm["size"])
    dpr = float(pm["dpr"])
    status_bar = tuple(int(v) for v in pm["status_bar"]) if pm.get("status_bar") else None
    nav_bar = tuple(int(v) for v in pm["nav_bar"]) if pm.get("nav_bar") else None
    return {
        "size": size,
        "dpr": dpr,
        "status_bar": status_bar,
        "nav_bar": nav_bar,
    }

TOLERANCE = 24
PASS_PERCENT = 99
RENDER_TIMEOUT = 45


def find_chromium() -> Path:
    for candidate in (
        os.environ.get("CHROMIUM_BIN"),
        shutil.which("chromium"),
        shutil.which("chromium-browser"),
        shutil.which("google-chrome"),
        "/usr/bin/chromium",
    ):
        if candidate and Path(candidate).is_file():
            return Path(candidate)
    raise RuntimeError("Chromium binary not found (set CHROMIUM_BIN or run in vibeos-pixelmatch container)")


def decode_png(data: bytes) -> Image.Image:
    with Image.open(io.BytesIO(data), formats=["PNG"]) as png:
        return png.convert("RGB")


def parse_rect(spec: str | None) -> list[tuple[int, int, int, int]]:
    if not spec or spec.lower() == "none":
        return []
    parts = [int(x.strip()) for x in spec.split(",")]
    if len(parts) != 4:
        raise ValueError(f"Expected 4 integers x0,y0,x1,y1 or 'none', got {spec!r}")
    x0, y0, x1, y1 = parts
    if x0 >= x1 or y0 >= y1:
        return []
    return [(x0, y0, x1, y1)]


class DevTools:
    """Synchronous JSON CDP client over Chromium's local WebSocket, using only stdlib."""

    def __init__(self, url: str, offline_assets: dict[str, bytes]):
        address = urlsplit(url)
        self.socket = socket.create_connection((address.hostname, address.port), timeout=RENDER_TIMEOUT)
        self.reader = self.socket.makefile("rb")
        self.sequence = 0
        self.errors: list[str] = []
        self.offline_assets = {
            asset_url: base64.b64encode(data).decode("ascii")
            for asset_url, data in offline_assets.items()
        }
        try:
            key = base64.b64encode(os.urandom(16)).decode("ascii")
            self.socket.sendall((
                f"GET {address.path} HTTP/1.1\r\nHost: {address.netloc}\r\n"
                "Upgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\n"
                f"Sec-WebSocket-Key: {key}\r\n\r\n"
            ).encode("ascii"))
            status = self.reader.readline().split()
            headers = {}
            while line := self.reader.readline().strip():
                name, value = line.split(b":", 1)
                headers[name.lower()] = value.strip()
            accept = base64.b64encode(hashlib.sha1(
                (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode("ascii"),
            ).digest())
            if status[1:2] != [b"101"] or headers.get(b"sec-websocket-accept") != accept:
                raise RuntimeError(f"Chromium rejected WebSocket upgrade: {status}")
        except BaseException:
            self.close()
            raise

    def close(self) -> None:
        self.reader.close()
        self.socket.close()

    def send_frame(self, opcode: int, payload: bytes) -> None:
        mask = os.urandom(4)
        size = len(payload)
        if size < 126:
            header = bytes((0x80 | size,))
        elif size < 65536:
            header = bytes((0x80 | 126,)) + struct.pack("!H", size)
        else:
            header = bytes((0x80 | 127,)) + struct.pack("!Q", size)
        masked = bytes(value ^ mask[index % 4] for index, value in enumerate(payload))
        self.socket.sendall(bytes((0x80 | opcode,)) + header + mask + masked)

    def read_exact(self, size: int) -> bytes:
        data = self.reader.read(size)
        if len(data) != size:
            raise ConnectionError("Chromium closed the DevTools connection")
        return data

    def receive(self) -> dict:
        message = bytearray()
        while True:
            flags, size = self.read_exact(2)
            opcode = flags & 0x0F
            if size == 126:
                size = struct.unpack("!H", self.read_exact(2))[0]
            elif size == 127:
                size = struct.unpack("!Q", self.read_exact(8))[0]
            payload = self.read_exact(size)
            if opcode == 8:
                raise ConnectionError("Chromium closed the DevTools WebSocket")
            if opcode == 9:
                self.send_frame(10, payload)
            if opcode in (0, 1):
                message.extend(payload)
                if flags & 0x80:
                    return json.loads(message)

    def _send_async(self, method: str, **params) -> None:
        self.sequence += 1
        self.send_frame(1, json.dumps({
            "id": self.sequence, "method": method, "params": params,
        }).encode("utf-8"))

    def _handle_event(self, message: dict) -> None:
        method = message.get("method")
        if method == "Runtime.exceptionThrown":
            details = message["params"]["exceptionDetails"]
            self.errors.append(details.get("exception", {}).get("description", details["text"]))
        elif method == "Fetch.requestPaused":
            params = message["params"]
            req_id = params["requestId"]
            url = params["request"]["url"]
            if url in self.offline_assets:
                self._send_async(
                    "Fetch.fulfillRequest",
                    requestId=req_id,
                    responseCode=200,
                    responseHeaders=[
                        {"name": "Content-Type", "value": "application/javascript; charset=utf-8"},
                        {"name": "Access-Control-Allow-Origin", "value": "*"},
                    ],
                    body=self.offline_assets[url],
                )
            elif "fonts.googleapis.com" in url or "fonts.gstatic.com" in url:
                self._send_async("Fetch.failRequest", requestId=req_id, errorReason="BlockedByClient")
            else:
                self.errors.append(f"Blocked unexpected network request: {url}")
                self._send_async("Fetch.failRequest", requestId=req_id, errorReason="BlockedByClient")

    def call(self, method: str, **params) -> dict:
        self.sequence += 1
        target_id = self.sequence
        self.send_frame(1, json.dumps({
            "id": target_id, "method": method, "params": params,
        }).encode("utf-8"))
        while True:
            message = self.receive()
            if "method" in message:
                self._handle_event(message)
            if message.get("id") == target_id:
                if "error" in message:
                    raise RuntimeError(f"{method}: {message['error']['message']}")
                return message["result"]

    def evaluate(self, expression: str, await_promise: bool = False):
        result = self.call(
            "Runtime.evaluate",
            expression=expression,
            returnByValue=True,
            awaitPromise=await_promise,
        )
        if "exceptionDetails" in result:
            raise RuntimeError(result["result"].get("description", result["exceptionDetails"]["text"]))
        return result["result"].get("value")


def get_page_socket(profile: Path, process: subprocess.Popen) -> str:
    port_file = profile / "DevToolsActivePort"
    deadline = time.monotonic() + RENDER_TIMEOUT
    while time.monotonic() < deadline and process.poll() is None:
        if port_file.is_file():
            port = port_file.read_text(encoding="utf-8").splitlines()
            if port:
                connection = http.client.HTTPConnection("127.0.0.1", int(port[0]), timeout=2)
                try:
                    connection.request("GET", "/json/list")
                    for target in json.load(connection.getresponse()):
                        if target["type"] == "page":
                            return target["webSocketDebuggerUrl"]
                except (OSError, http.client.HTTPException):
                    pass
                finally:
                    connection.close()
        time.sleep(0.1)
    raise RuntimeError(f"Chromium did not start its DevTools page (exit {process.poll()})")


def load_offline_assets() -> dict[str, bytes]:
    assets = {}
    for url, path in OFFLINE_CDN_ASSETS.items():
        if not path.is_file():
            raise RuntimeError(f"Missing local offline JS asset: {path}")
        assets[url] = path.read_bytes()
    return assets


def font_css(fonts_dir: Path) -> str:
    faces = []
    for weight, name in ((200, "inter_extralight.ttf"), (300, "inter_light.ttf")):
        font_path = fonts_dir / name
        if not font_path.is_file():
            raise RuntimeError(f"Missing bundled Inter font: {font_path}")
        data = base64.b64encode(font_path.read_bytes()).decode("ascii")
        faces.append(
            f'@font-face {{ font-family: Inter; font-weight: {weight}; font-style: normal; '
            f'src: url(data:font/ttf;base64,{data}) format("truetype"); }}'
        )
    return "\n".join(faces)


def date_script(epoch: int) -> str:
    return f"""
    (() => {{
        const NativeDate = Date;
        const time = {epoch} * 1000;
        window.Date = new Proxy(NativeDate, {{
            get(target, key, receiver) {{
                return key === "now" ? () => time : Reflect.get(target, key, receiver);
            }},
            apply() {{ return new NativeDate(time).toString(); }},
            construct(target, args, newTarget) {{
                return Reflect.construct(target, args.length ? args : [time], newTarget);
            }},
        }});
    }})();
    """


@contextmanager
def chromium_session(size: tuple[int, int], dpr: float, fonts_dir: Path):
    chromium = find_chromium()
    offline_assets = load_offline_assets()
    with tempfile.TemporaryDirectory(prefix="vibe-px-", ignore_cleanup_errors=True) as directory:
        profile = Path(directory) / "chromium"
        log = Path(directory) / "chromium.log"
        with log.open("wb") as stderr:
            process = subprocess.Popen([
                str(chromium),
                "--headless=new",
                "--no-sandbox",
                "--disable-setuid-sandbox",
                "--disable-dev-shm-usage",
                "--disable-gpu",
                "--hide-scrollbars",
                "--disable-background-networking",
                "--font-render-hinting=none",
                f"--force-device-scale-factor={dpr:g}",
                "--remote-debugging-port=0",
                f"--user-data-dir={profile}",
                "about:blank",
            ], stdout=subprocess.DEVNULL, stderr=stderr)
        devtools = None
        try:
            try:
                devtools = DevTools(get_page_socket(profile, process), offline_assets)
                renderer = MockupRenderer(devtools, size, dpr, fonts_dir)
            except (OSError, RuntimeError) as error:
                tail = log.read_text(encoding="utf-8", errors="replace").splitlines()[-12:]
                raise RuntimeError(f"{error}\n" + "\n".join(tail)) from error
            yield renderer
        finally:
            if devtools:
                with suppress(OSError, RuntimeError):
                    devtools._send_async("Browser.close")
                devtools.close()
            if process.poll() is None:
                try:
                    process.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    process.terminate()
                    process.wait(timeout=5)


class MockupRenderer:
    def __init__(self, cdp: DevTools, size: tuple[int, int], dpr: float, fonts_dir: Path):
        self.cdp = cdp
        self.size = size
        self.width, self.height = (pixels / dpr for pixels in size)
        self.viewport = math.ceil(self.width), math.ceil(self.height)
        self.dpr = dpr
        self.fonts = font_css(fonts_dir)
        self.script: str | None = None
        self.current_tz: str | None = None

        cdp.call("Page.enable")
        cdp.call("Runtime.enable")
        cdp.call("Network.enable")
        cdp.call("Network.setCacheDisabled", cacheDisabled=True)
        cdp.call("Fetch.enable", patterns=[
            {"urlPattern": "https://*"},
            {"urlPattern": "http://*"},
        ])
        cdp.call(
            "Emulation.setDeviceMetricsOverride",
            width=self.viewport[0],
            height=self.viewport[1],
            deviceScaleFactor=dpr,
            mobile=False,
        )

    def render(self, html: Path, board: dict, epoch: int, timezone: str) -> Image.Image:
        cdp = self.cdp
        if timezone != self.current_tz:
            cdp.call("Emulation.setTimezoneOverride", timezoneId=timezone)
            self.current_tz = timezone
        if self.script:
            cdp.call("Page.removeScriptToEvaluateOnNewDocument", identifier=self.script)
        self.script = cdp.call(
            "Page.addScriptToEvaluateOnNewDocument",
            source=date_script(epoch),
        )["identifier"]
        cdp.errors.clear()
        navigation = cdp.call("Page.navigate", url=html.as_uri())
        if "errorText" in navigation:
            raise RuntimeError(navigation["errorText"])

        selector = (
            f'#dc-root [style*="width: {board["w"]}px"]'
            f'[style*="height: {board["h"]}px"]'
        )
        ready = f"""
        location.href === {json.dumps(html.as_uri())} &&
        document.readyState === "complete" &&
        Boolean(window.ReactDOM && document.querySelector({json.dumps(selector)})?.childElementCount) &&
        !document.querySelector("#dc-root").innerText.includes("{{{{")
        """
        deadline = time.monotonic() + RENDER_TIMEOUT
        while not cdp.evaluate(ready):
            if time.monotonic() >= deadline:
                detail = cdp.errors[-1] if cdp.errors else "React frame missing or unresolved"
                raise RuntimeError(f"Mockup did not render: {detail}")
            time.sleep(0.1)

        cdp.evaluate(f"""
        (async () => {{
            const frame = document.querySelector({json.dumps(selector)});
            frame.style.width = "{self.width}px";
            frame.style.height = "{self.height}px";
            const style = document.createElement("style");
            style.textContent = {json.dumps(self.fonts)};
            document.head.append(style);
            for (const weight of [200, 300]) {{
                const faces = await document.fonts.load(weight + " 16px Inter");
                if (!faces.some(face => face.weight === String(weight) && face.status === "loaded")) {{
                    throw new Error("Bundled Inter did not load at weight " + weight);
                }}
            }}
            await document.fonts.ready;
            await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
            return true;
        }})();
        """, await_promise=True)
        png = cdp.call("Page.captureScreenshot", format="png", fromSurface=True)
        rendered = decode_png(base64.b64decode(png["data"]))
        width, height = self.size
        if any(
            actual < required or actual > math.ceil(viewport * self.dpr)
            for actual, required, viewport in zip(rendered.size, self.size, self.viewport)
        ):
            raise RuntimeError(f"Chromium capture is {rendered.size}, incompatible with target {self.size}")
        return rendered.crop((0, 0, width, height))


def load_app_capture(
    app_dir: Path,
    name: str,
    size: tuple[int, int],
    default_epoch: int,
    default_timezone: str,
    default_bars: dict[str, list[tuple[int, int, int, int]]],
) -> tuple[int, str, Image.Image, dict[str, list[tuple[int, int, int, int]]]]:
    png_path = app_dir / f"{name}.png"
    if not png_path.is_file():
        raise RuntimeError(f"App capture missing: {png_path}")
    app = decode_png(png_path.read_bytes())
    if app.size != size:
        raise RuntimeError(f"App capture {png_path.name} is {app.size}, expected {size}")

    epoch = default_epoch
    timezone = default_timezone
    bars = {
        "statusBars": list(default_bars["statusBars"]),
        "navigationBars": list(default_bars["navigationBars"]),
    }

    meta_path = app_dir / f"{name}.meta.json"
    if meta_path.is_file():
        meta = json.loads(meta_path.read_text(encoding="utf-8"))
        if "epoch" in meta:
            epoch = int(meta["epoch"])
        if meta.get("timezone"):
            timezone = str(meta["timezone"])
        if "statusBars" in meta:
            bars["statusBars"] = [tuple(int(v) for v in b) for b in meta["statusBars"]]
        if "navigationBars" in meta:
            bars["navigationBars"] = [tuple(int(v) for v in b) for b in meta["navigationBars"]]
    return epoch, timezone, app, bars


def compare_images(
    mockup: Image.Image,
    app: Image.Image,
    bars: dict[str, list[tuple[int, int, int, int]]],
    out: Path,
    name: str,
    save_images: bool = True,
) -> tuple[float, bool]:
    included = Image.new("L", app.size, 255)
    draw = ImageDraw.Draw(included)
    for boxes in bars.values():
        for left, top, right, bottom in boxes:
            l_clamped = max(0, left)
            t_clamped = max(0, top)
            r_clamped = min(app.width, right)
            b_clamped = min(app.height, bottom)
            if l_clamped < r_clamped and t_clamped < b_clamped:
                draw.rectangle((l_clamped, t_clamped, r_clamped - 1, b_clamped - 1), fill=0)

    red, green, blue = ImageChops.difference(mockup, app).split()
    largest = ImageChops.lighter(ImageChops.lighter(red, green), blue)
    mismatches = ImageChops.darker(largest.point(lambda delta: 255 if delta > TOLERANCE else 0), included)
    count = included.histogram()[255]
    if not count:
        raise RuntimeError("System bar masks cover the entire capture")
    matches = count - mismatches.histogram()[255]
    passed = 100 * matches >= PASS_PERCENT * count

    if save_images:
        side = Image.new("RGB", (app.width * 2, app.height))
        side.paste(mockup, (0, 0))
        side.paste(app, (app.width, 0))
        side.save(out / f"{name}_side.png")
        diff = app.point(lambda value: value // 3)
        diff.paste((255, 0, 0), (0, 0, app.width, app.height), mismatches)
        diff.save(out / f"{name}_diff.png")
    return 100 * matches / count, passed


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--app-dir", type=Path, required=True, help="Directory with Robolectric <Name>.png captures")
    parser.add_argument("--out", type=Path, required=True, help="Output directory for scores.csv and diff PNGs")
    parser.add_argument("--mockups", type=Path, default=DEFAULT_MOCKUPS, help="Directory containing *.dc.html and canvas.json")
    parser.add_argument("--fonts", type=Path, default=DEFAULT_FONTS, help="Directory containing inter_extralight.ttf and inter_light.ttf")
    parser.add_argument("--device", help="Load size/dpr/bar masks from devices/<codename>/device.json")
    parser.add_argument("--size", default=None, help="Target WxH in px (default from --device or 1272x2800)")
    parser.add_argument("--dpr", type=float, default=None, help="Device pixel ratio (default from --device or 3)")
    parser.add_argument("--epoch", type=int, default=DEFAULT_EPOCH, help="Fallback frozen UTC epoch if <Name>.meta.json omits it")
    parser.add_argument("--timezone", default=DEFAULT_TIMEZONE, help="Fallback timezone if <Name>.meta.json omits it")
    parser.add_argument(
        "--status-bar",
        default=None,
        help="Status bar mask rect x0,y0,x1,y1 or 'none' (default from --device or 0,0,1272,141)",
    )
    parser.add_argument(
        "--nav-bar",
        default=None,
        help="Navigation bar mask rect x0,y0,x1,y1 or 'none' (default from --device or 0,2728,1272,2800)",
    )
    parser.add_argument("--group", help="Score only screens in a canvas.json page group (e.g. clock, phone, settings)")
    parser.add_argument("--no-images", action="store_true", help="Skip saving *_side.png and *_diff.png")
    parser.add_argument("names", nargs="*", metavar="Name", help="Mockup screen names (default: all <Name>.png in --app-dir)")
    args = parser.parse_args()

    canvas = json.loads((args.mockups / "canvas.json").read_text(encoding="utf-8"))
    routes = {file.removesuffix(".dc.html"): file for file in canvas["order"]}

    if args.names:
        names = list(args.names)
        for name in names:
            if name not in routes:
                parser.error(f"Unknown mockup route: {name}")
    elif args.group:
        names = [
            file.removesuffix(".dc.html")
            for file in canvas["order"]
            if canvas["boards"][file].get("page") == args.group
        ]
        if not names:
            parser.error(f"Unknown canvas.json group: {args.group}")
    else:
        available = {p.stem for p in args.app_dir.glob("*.png")}
        names = [name for name in routes if name in available]
        if not names:
            parser.error(f"No matching <Name>.png captures found in {args.app_dir}")

    profile = (
        load_device_profile(args.device)
        if args.device
        else {
            "size": DEFAULT_SIZE,
            "dpr": DEFAULT_DPR,
            "status_bar": DEFAULT_STATUS_BAR,
            "nav_bar": DEFAULT_NAV_BAR,
        }
    )
    size = tuple(map(int, args.size.split("x"))) if args.size else profile["size"]
    if len(size) != 2:
        parser.error(f"Invalid --size: {args.size}")
    dpr = args.dpr if args.dpr is not None else profile["dpr"]
    status_rect = parse_rect(args.status_bar) if args.status_bar is not None else profile["status_bar"]
    nav_rect = parse_rect(args.nav_bar) if args.nav_bar is not None else profile["nav_bar"]
    default_bars = {
        "statusBars": status_rect,
        "navigationBars": nav_rect,
    }

    args.out.mkdir(parents=True, exist_ok=True)
    counts = {"PASS": 0, "FAIL": 0, "ERROR": 0}
    observed_bars = set()
    with chromium_session(size, dpr, args.fonts) as renderer, (args.out / "scores.csv").open(
        "w", newline="", encoding="utf-8",
    ) as report:
        writer = csv.writer(report)
        writer.writerow(("name", "score", "status", "capture_epoch", "timezone", "status_bars_px", "navigation_bars_px", "error"))
        for name in names:
            score, epoch_str, tz_str, error = "", "", "", ""
            bars: dict[str, list[tuple[int, int, int, int]]] = {}
            try:
                epoch, tz, app, bars = load_app_capture(
                    args.app_dir, name, size, args.epoch, args.timezone, default_bars,
                )
                epoch_str = str(epoch)
                tz_str = tz
                observed_bars.add((tuple(bars["statusBars"]), tuple(bars["navigationBars"])))
                file = routes[name]
                mockup = renderer.render(args.mockups / file, canvas["boards"][file], epoch, tz)
                percent, passed = compare_images(
                    mockup, app, bars, args.out, name, save_images=not args.no_images,
                )
                score = f"{percent:.2f}"
                status = "PASS" if passed else "FAIL"
            except (OSError, RuntimeError, ValueError, subprocess.SubprocessError) as exc:
                status = "ERROR"
                error = " ".join(str(exc).split())

            counts[status] += 1
            result = f"{score}% {status}" if score else f"ERROR {error}"
            print(f"{name:24s}  {result}", flush=True)
            writer.writerow((
                name, score, status, epoch_str, tz_str,
                bars.get("statusBars", ""), bars.get("navigationBars", ""), error,
            ))
            report.flush()

    print(f"Summary: {len(names)} screens, {counts['PASS']} PASS, {counts['FAIL']} FAIL, {counts['ERROR']} ERROR")
    print(f"Display: {size[0]} x {size[1]} px, DPR {args.dpr:g}")
    for status_rect, nav_rect in sorted(observed_bars):
        print(f"Masked pixel rectangles: status {status_rect}, navigation {nav_rect}")
    return 2 if counts["ERROR"] else int(counts["FAIL"] > 0)


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (OSError, RuntimeError, subprocess.SubprocessError) as error:
        print(f"pixelmatch: {error}", file=sys.stderr)
        raise SystemExit(2) from None
