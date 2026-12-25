# SPDX-License-Identifier: Apache-2.0
"""Host tests for the phone sounds (tools/sounds, prebuilts/sounds.txt) and the sound themes.

The owner's Samsung Galaxy S26 sounds (owner decision 2026-12-24) are pinned in sounds.txt and
named in four other places that must agree with it: sounds/sounds.mk (default ringtone and
notification sound), the theme overlays' audio_assets.xml (touch and keyboard sounds), and
Settings' SoundThemes.kt (ringtone, notification, charging and low-battery sound per theme).
"""

from __future__ import annotations

import hashlib
import pathlib
import re
import tempfile
import unittest
import xml.etree.ElementTree as ET

from sounds.__main__ import directories, fetch, module_name, parse, render_android_bp, verify

VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
TREE_ROOT = VIBEOS_ROOT.parents[1]
SOUNDS_LOCK = VIBEOS_ROOT / "prebuilts" / "sounds.txt"
SOUNDS_STAGE = TREE_ROOT / "vendor" / "vibeos-sounds"
SOUNDS_DIR = VIBEOS_ROOT / "sounds"
SOUNDS_MK = SOUNDS_DIR / "sounds.mk"
THEMES_DIR = SOUNDS_DIR / "themes"
SOUND_THEMES_KT = VIBEOS_ROOT / "apps" / "Settings" / "src" / "org" / "vibeos" / "settings" / "SoundThemes.kt"
PRODUCT_MK = VIBEOS_ROOT / "config" / "vibeos_product.mk"
COMMON_MK = VIBEOS_ROOT / "config" / "common.mk"

THEMES = ("Galaxy", "Calm", "Fun", "Retro")
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
# SoundEffectsHelper's asset ids (frameworks/base/core/res/res/xml/audio_assets.xml).
ASSET_IDS = {
    "FX_KEY_CLICK",
    "FX_FOCUS_NAVIGATION_UP",
    "FX_FOCUS_NAVIGATION_DOWN",
    "FX_FOCUS_NAVIGATION_LEFT",
    "FX_FOCUS_NAVIGATION_RIGHT",
    "FX_KEYPRESS_STANDARD",
    "FX_KEYPRESS_SPACEBAR",
    "FX_KEYPRESS_DELETE",
    "FX_KEYPRESS_RETURN",
    "FX_KEYPRESS_INVALID",
    "FX_BACK",
}


def _pinned() -> set[str]:
    return {e["path"] for e in parse(SOUNDS_LOCK.read_text(encoding="utf-8"))["sounds"]}


def _aosp_ui_copies() -> set[str]:
    """UI sound names sounds.mk copies from AOSP (frameworks/base/data/sounds)."""
    text = SOUNDS_MK.read_text(encoding="utf-8")
    return set(re.findall(r"/media/audio/ui/([A-Za-z0-9_]+\.ogg)", text))


def _sound_themes_kt() -> list[dict]:
    """The SoundTheme(...) entries of Settings' SoundThemes.kt, in declaration order."""
    text = SOUND_THEMES_KT.read_text(encoding="utf-8")
    entries = re.findall(
        r'SoundTheme\(\s*"(\w+)",\s*"([\w.]+)",\s*"([\w.]+)",\s*"([\w.]+)",\s*"(\w*)",\s*\)',
        text,
    )
    return [
        {"name": n, "overlay": o, "ringtone": r, "notification": no, "suffix": s}
        for n, o, r, no, s in entries
    ]


class SoundsPinningAndToolTests(unittest.TestCase):
    def test_lockfile_pins_samsung_ringtones_and_notifications_per_theme(self) -> None:
        pinned = _pinned()
        for top in ("ringtones", "notifications"):
            for theme in THEMES:
                files = [p for p in pinned if p.startswith(f"{top}/SoundTheme/{theme}/")]
                self.assertTrue(files, f"no {top} pinned for theme {theme}")
        # Alarms stay AOSP (owner decision): none pinned.
        self.assertFalse([p for p in pinned if p.startswith("alarms/")])
        # Every sound is in a theme folder or the shared ui folder.
        for path in pinned:
            self.assertTrue(
                path.startswith("ui/") or "/SoundTheme/" in path,
                f"{path} is neither a UI sound nor in a theme folder",
            )

    def test_no_sound_binaries_committed_in_git_dirs(self) -> None:
        for directory in (SOUNDS_DIR, VIBEOS_ROOT / "prebuilts", VIBEOS_ROOT / "tools" / "sounds"):
            binaries = [
                p for p in directory.rglob("*")
                if p.is_file() and p.suffix.lower() in {".ogg", ".mp3", ".wav", ".zip"}
            ]
            self.assertEqual(binaries, [], f"sound binaries must not be committed under {directory}")

    def test_parser_rejects_invalid_lockfile_lines(self) -> None:
        sha = "a" * 64
        bad_cases = [
            f"sound ui/a.ogg {sha}\n",  # no source
            "source private-sounds legacy_by_exception_only\n",  # no sounds
            "source private-sounds not_a_kind\n" + f"sound ui/a.ogg {sha}\n",
            "source ../x legacy_by_exception_only\n" + f"sound ui/a.ogg {sha}\n",
            "source private-sounds legacy_by_exception_only\n" + "sound ui/a.ogg short\n",
            "source private-sounds legacy_by_exception_only\n" + f"sound a.ogg {sha}\n",
            "source private-sounds legacy_by_exception_only\n" + f"sound media/a.ogg {sha}\n",
            "source private-sounds legacy_by_exception_only\n" + f"sound ui/../a.ogg {sha}\n",
            "source private-sounds legacy_by_exception_only\n" + f"sound ui/a.mp3 {sha}\n",
            "source private-sounds legacy_by_exception_only\n"
            + f"sound ui/a.ogg {sha}\n" + f"sound ui/a.ogg {sha}\n",
            "source private-sounds legacy_by_exception_only\n" + f"tone ui/a.ogg {sha}\n",
        ]
        for text in bad_cases:
            with self.assertRaises(SystemExit, msg=text):
                parse(text)

    def test_fetch_and_verify_synthetic_sources_and_tamper_rejection(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            home = root / "home"
            stage = root / "stage"
            ring = b"OggS fake ringtone"
            ui = b"OggS fake touch"
            (home / "snd" / "ringtones" / "SoundTheme" / "Calm").mkdir(parents=True)
            (home / "snd" / "ui").mkdir(parents=True)
            (home / "snd" / "ringtones" / "SoundTheme" / "Calm" / "Ring.ogg").write_bytes(ring)
            (home / "snd" / "ui" / "TW_Touch.ogg").write_bytes(ui)
            lock = root / "sounds.txt"
            lock.write_text(
                "source snd legacy_by_exception_only\n"
                f"sound ringtones/SoundTheme/Calm/Ring.ogg {hashlib.sha256(ring).hexdigest()}\n"
                f"sound ui/TW_Touch.ogg {hashlib.sha256(ui).hexdigest()}\n",
                encoding="utf-8",
            )

            self.assertTrue(fetch(str(lock), str(stage), str(home)))
            self.assertTrue(verify(str(lock), str(stage)))
            bp = (stage / "Android.bp").read_text(encoding="utf-8")
            self.assertIn('"legacy_by_exception_only"', bp)
            self.assertIn('name: "VibeOSSounds"', bp)
            self.assertIn('relative_install_path: "audio/ringtones/SoundTheme/Calm"', bp)
            self.assertIn('relative_install_path: "audio/ui"', bp)
            self.assertIn("product_specific: true", bp)
            self.assertEqual(bp.count("prebuilt_media {"), 2)
            # A list of srcs, so Soong installs each file under its own name (a single `src`
            # installs it under the module name, without .ogg: release 2026122404).
            self.assertNotIn("    src:", bp)
            self.assertIn('        "ui/TW_Touch.ogg",', bp)

            # A changed staged sound fails verification.
            (stage / "ui" / "TW_Touch.ogg").write_bytes(b"tampered")
            self.assertFalse(verify(str(lock), str(stage)))

            # A source that differs from its pin fails fetch and leaves the stage alone.
            (home / "snd" / "ui" / "TW_Touch.ogg").write_bytes(b"other")
            self.assertFalse(fetch(str(lock), str(stage), str(home)))
            self.assertEqual((stage / "ui" / "TW_Touch.ogg").read_bytes(), b"tampered")

            # A missing source fails fetch.
            (home / "snd" / "ui" / "TW_Touch.ogg").unlink()
            self.assertFalse(fetch(str(lock), str(stage), str(home)))

    def test_one_module_per_directory_listing_every_sound(self) -> None:
        spec = parse(SOUNDS_LOCK.read_text(encoding="utf-8"))
        by_dir = directories(spec)
        names = [module_name(d) for d in by_dir]
        self.assertEqual(len(names), len(set(names)))
        bp = render_android_bp(spec)
        self.assertEqual(bp.count("prebuilt_media {"), len(by_dir))
        self.assertNotIn("    src:", bp)
        for e in spec["sounds"]:
            self.assertEqual(bp.count(f'        "{e["path"]}",'), 1, e["path"])

    def test_staged_sounds_match_pins(self) -> None:
        self.assertTrue(SOUNDS_STAGE.is_dir(), f"{SOUNDS_STAGE} not staged; run `./vos sounds fetch`")
        self.assertTrue(verify(str(SOUNDS_LOCK), str(SOUNDS_STAGE)))


class SoundThemesConsistencyTests(unittest.TestCase):
    def test_new_setup_defaults_are_pinned_galaxy_sounds(self) -> None:
        text = SOUNDS_MK.read_text(encoding="utf-8")
        ringtone = re.search(r"ro\.config\.ringtone=(\S+)", text).group(1)
        notification = re.search(r"ro\.config\.notification_sound=(\S+)", text).group(1)
        self.assertEqual(ringtone, "ACH_Over_the_Horizon_2026.ogg")
        self.assertEqual(notification, "ACH_Signal.ogg")
        pinned = _pinned()
        self.assertIn(f"ringtones/SoundTheme/Galaxy/{ringtone}", pinned)
        self.assertIn(f"notifications/SoundTheme/Galaxy/{notification}", pinned)

    def test_products_inherit_sounds_mk_and_galaxy_is_a_default_overlay(self) -> None:
        product = PRODUCT_MK.read_text(encoding="utf-8")
        self.assertIn("$(call inherit-product, vendor/vibeos/sounds/sounds.mk)", product)
        self.assertIsNone(re.search(r"^[^#]*AllAudio\.mk", product, re.M), "AOSP sounds still inherited")
        text = SOUNDS_MK.read_text(encoding="utf-8")
        prop = re.search(r"ro\.boot\.vendor\.overlay\.theme=(\S+)", text).group(1).split(";")
        self.assertIn("org.vibeos.overlay.soundtheme.galaxy", prop)
        # The navigation default of common.mk stays in the list, and common.mk only sets it
        # when a product has not (?=), since a missing overlay name is an error at every boot.
        self.assertIn("com.android.internal.systemui.navbar.gestural", prop)
        self.assertIn(
            "ro.boot.vendor.overlay.theme?=com.android.internal.systemui.navbar.gestural",
            COMMON_MK.read_text(encoding="utf-8"),
        )
        for theme in THEMES:
            self.assertIn(f"VibeOSSoundTheme{theme}", text)

    def test_theme_overlays_target_android_in_the_sound_category(self) -> None:
        bp = (THEMES_DIR / "Android.bp").read_text(encoding="utf-8")
        for theme in THEMES:
            self.assertIn(f'name: "VibeOSSoundTheme{theme}"', bp)
            manifest = ET.parse(THEMES_DIR / theme / "AndroidManifest.xml").getroot()
            self.assertEqual(manifest.get("package"), f"org.vibeos.overlay.soundtheme.{theme.lower()}")
            overlay = manifest.find("overlay")
            self.assertEqual(overlay.get(f"{ANDROID_NS}targetPackage"), "android")
            self.assertEqual(overlay.get(f"{ANDROID_NS}category"), "org.vibeos.theme.sound")
            self.assertNotEqual(overlay.get(f"{ANDROID_NS}isStatic"), "true")

    def test_theme_overlays_name_every_effect_with_a_shipped_ui_sound(self) -> None:
        shipped = {p.split("/", 1)[1] for p in _pinned() if p.startswith("ui/")} | _aosp_ui_copies()
        for theme in THEMES:
            assets = ET.parse(THEMES_DIR / theme / "res" / "xml" / "audio_assets.xml").getroot()
            ids = {}
            for asset in assets.findall("asset"):
                ids[asset.get("id")] = asset.get("file")
            self.assertEqual(set(ids), ASSET_IDS, theme)
            for asset_id, file in ids.items():
                self.assertIn(file, shipped, f"{theme} {asset_id}: {file} is not on the phone")
            suffix = "" if theme == "Galaxy" else f"_{theme}"
            self.assertEqual(ids["FX_KEY_CLICK"], f"TW_Touch{suffix}.ogg")

    def test_settings_themes_match_the_pinned_sounds_and_overlays(self) -> None:
        themes = _sound_themes_kt()
        self.assertEqual([t["name"] for t in themes], list(THEMES))
        pinned = _pinned()
        ui = {p.split("/", 1)[1] for p in pinned if p.startswith("ui/")}
        for t in themes:
            name = t["name"]
            self.assertEqual(t["overlay"], f"org.vibeos.overlay.soundtheme.{name.lower()}")
            self.assertIn(f"ringtones/SoundTheme/{name}/{t['ringtone']}", pinned)
            self.assertIn(f"notifications/SoundTheme/{name}/{t['notification']}", pinned)
            self.assertEqual(t["suffix"], "" if name == "Galaxy" else f"_{name}")
            for base in ("LowBattery", "ChargingStarted"):
                self.assertIn(f"{base}{t['suffix']}.ogg", ui, f"{name} {base}")
        # The owner's 2026-12-24 picks.
        self.assertEqual(
            [(t["ringtone"], t["notification"]) for t in themes],
            [
                ("ACH_Over_the_Horizon_2026.ogg", "ACH_Signal.ogg"),
                ("ACH_Bach_Siciliano.ogg", "ACH_Gentle_Bells.ogg"),
                ("ACH_Lalala.ogg", "ACH_Bright.ogg"),
                ("ACH_80s_Phone.ogg", "ACH_90s_Text.ogg"),
            ],
        )

    def test_settings_provider_default_ui_sounds_are_shipped(self) -> None:
        # SettingsProvider's defaults (defaults.xml) for the charging, dock and lock sounds.
        defaults = (
            TREE_ROOT / "frameworks" / "base" / "packages" / "SettingsProvider" / "res"
            / "values" / "defaults.xml"
        ).read_text(encoding="utf-8")
        shipped = {p.split("/", 1)[1] for p in _pinned() if p.startswith("ui/")} | _aosp_ui_copies()
        names = set(re.findall(r"/product/media/audio/ui/([A-Za-z0-9_]+\.ogg)", defaults))
        self.assertTrue(names)
        for name in sorted(names):
            self.assertIn(name, shipped, f"SettingsProvider default {name} is not on the phone")


if __name__ == "__main__":
    unittest.main()
