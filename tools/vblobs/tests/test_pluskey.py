# SPDX-License-Identifier: Apache-2.0
"""Host tests for the Plus key: Java logic/timing (JUnit) and Android keylayout matching."""
import os
import re
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
PLUSKEY_DIR = os.path.join(TOP, "vendor/vibeos/devices/macan/pluskey")
RUN = os.path.join(PLUSKEY_DIR, "tests/run.sh")
JAVAC = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/javac")
GPIO_KEYS_KL = os.path.join(PLUSKEY_DIR, "keylayout/gpio-keys.kl")
GENERIC_KL = os.path.join(TOP, "frameworks/base/data/keyboards/Generic.kl")
KEYBOARDS_DIR = os.path.join(TOP, "frameworks/base/data/keyboards")
OVERLAY_CONFIG = os.path.join(PLUSKEY_DIR, "overlay/res/values/config.xml")
HINT_OVERLAY_JAVA = os.path.join(
    PLUSKEY_DIR, "src/org/vibeos/macan/pluskey/HintOverlay.java"
)
HINT_OVERLAY_UI_KT = os.path.join(
    PLUSKEY_DIR, "src/org/vibeos/macan/pluskey/PlusKeyHintOverlayUi.kt"
)
SETTINGS_SCREEN_KT = os.path.join(
    PLUSKEY_DIR, "src/org/vibeos/macan/pluskey/PlusKeySettingsScreen.kt"
)
SETTINGS_ACTIVITY_KT = os.path.join(
    PLUSKEY_DIR, "src/org/vibeos/macan/pluskey/PlusKeySettingsActivity.kt"
)
PLUSKEY_MANIFEST = os.path.join(PLUSKEY_DIR, "AndroidManifest.xml")


def _canonical_name(name: str) -> str:
    """Matches frameworks/native/libs/input/InputDevice.cpp getCanonicalName()."""
    return "".join(
        ch if (ch.isascii() and (ch.isalnum() or ch in "-_")) else "_"
        for ch in name
    )


def _resolve_kl(device_name: str, vendor: int, product: int, version: int,
                search_dirs: list[str]) -> str | None:
    """Mirrors InputDevice.cpp getInputDeviceConfigurationFilePathByDeviceIdentifier()."""
    candidates: list[str] = []
    if vendor != 0 and product != 0:
        if version != 0:
            candidates.append(
                f"Vendor_{vendor:04x}_Product_{product:04x}_Version_{version:04x}.kl"
            )
        candidates.append(f"Vendor_{vendor:04x}_Product_{product:04x}.kl")
    candidates.append(f"{_canonical_name(device_name)}.kl")
    candidates.append("Generic.kl")

    for filename in candidates:
        for d in search_dirs:
            path = os.path.join(d, filename)
            if os.path.isfile(path):
                return path
    return None


def _parse_kl(path: str) -> dict[int, tuple[str, tuple[str, ...]]]:
    """Parses `key <scan_code> <LABEL> [FLAGS...]` entries from an Android .kl file."""
    mapping: dict[int, tuple[str, tuple[str, ...]]] = {}
    with open(path, encoding="utf-8") as f:
        for raw in f:
            line = raw.split("#", 1)[0].strip()
            if not line:
                continue
            parts = line.split()
            if parts[0] == "key" and len(parts) >= 3 and parts[1].isdigit():
                mapping[int(parts[1])] = (parts[2], tuple(parts[3:]))
    return mapping


class PlusKeyJavaTests(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(JAVAC) and os.path.exists(RUN),
                         "needs the source tree's JDK")
    def test_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)


class PlusKeyLayoutMatchingTests(unittest.TestCase):
    """Proves gpio-keys.kl maps Plus key (735) while leaving volume-down (114) unaffected."""

    @unittest.skipUnless(os.path.exists(GENERIC_KL), "needs frameworks/base keyboards")
    def test_no_vendor_0001_shadowing_layout_in_tree(self):
        # Linux gpio_keys uses vendor=0x0001, product=0x0001, version=0x0100.
        # InputDevice.cpp checks Vendor_0001_Product_0001[_Version_0100].kl before gpio-keys.kl.
        for name in (
            "Vendor_0001_Product_0001_Version_0100.kl",
            "Vendor_0001_Product_0001.kl",
        ):
            self.assertFalse(
                os.path.exists(os.path.join(KEYBOARDS_DIR, name)),
                f"{name} would shadow /product/usr/keylayout/gpio-keys.kl",
            )

    @unittest.skipUnless(os.path.exists(GENERIC_KL), "needs frameworks/base keyboards")
    def test_device_resolution_and_volume_down_unaffected(self):
        # Mirrors Android search priority: /product/usr/keylayout before /system/usr/keylayout.
        search_dirs = [os.path.dirname(GPIO_KEYS_KL), KEYBOARDS_DIR]

        # 1. Plus key: /dev/input/event0 "gpio-keys" (gpio_keys driver: 0001:0001 v0100), key 735.
        plus_kl = _resolve_kl("gpio-keys", 0x0001, 0x0001, 0x0100, search_dirs)
        self.assertEqual(plus_kl, GPIO_KEYS_KL)

        # 2. Volume down: /dev/input/event2 "gpio-keys" (same driver: 0001:0001 v0100), key 114.
        voldown_kl = _resolve_kl("gpio-keys", 0x0001, 0x0001, 0x0100, search_dirs)
        self.assertEqual(voldown_kl, GPIO_KEYS_KL)

        # 3. Volume up & Power on pmic_resin / pmic_pwrkey stay on Generic.kl (unaffected).
        self.assertEqual(
            _resolve_kl("pmic_resin", 0x0000, 0x0000, 0x0000, search_dirs),
            GENERIC_KL,
        )
        self.assertEqual(
            _resolve_kl("pmic_pwrkey", 0x0000, 0x0000, 0x0000, search_dirs),
            GENERIC_KL,
        )

        gpio_map = _parse_kl(GPIO_KEYS_KL)
        generic_map = _parse_kl(GENERIC_KL)

        # Scan code 735 maps to MACRO_1 with no WAKE flag (stock leaves waking to the handler).
        self.assertEqual(gpio_map.get(735), ("MACRO_1", ()))
        # Scan code 114 (volume-down gpio-keys) and 115 (volume-up) match Generic.kl identically.
        self.assertEqual(gpio_map.get(114), generic_map.get(114))
        self.assertEqual(gpio_map.get(114), ("VOLUME_DOWN", ()))
        self.assertEqual(gpio_map.get(115), generic_map.get(115))
        self.assertEqual(gpio_map.get(115), ("VOLUME_UP", ()))
        # No extra unintended scan codes mapped.
        self.assertEqual(set(gpio_map.keys()), {114, 115, 735})

    def test_overlay_targets_macro1_on_gpio_keys(self):
        with open(OVERLAY_CONFIG, encoding="utf-8") as f:
            xml = f.read()
        self.assertIn('<integer name="config_actionKeyCode">313</integer>', xml)
        self.assertIn('>gpio-keys</string>', xml)
        self.assertIn('>org.vibeos.macan.pluskey</string>', xml)
        self.assertIn('>vibeos_action_key_action</string>', xml)

    def test_v5_ui_uses_vibe_theme_and_no_material_or_legacy_vibe_colors(self):
        with open(HINT_OVERLAY_JAVA, encoding="utf-8") as f:
            overlay_java = f.read()
        with open(HINT_OVERLAY_UI_KT, encoding="utf-8") as f:
            overlay_ui = f.read()
        with open(SETTINGS_SCREEN_KT, encoding="utf-8") as f:
            settings_screen = f.read()
        with open(SETTINGS_ACTIVITY_KT, encoding="utf-8") as f:
            settings_activity = f.read()
        with open(PLUSKEY_MANIFEST, encoding="utf-8") as f:
            manifest = f.read()

        # HintOverlay delegates drawing to VibeTheme + ComposeViewOwner with zero hard-coded colours.
        self.assertIn("PlusKeyHintViewFactory", overlay_java)
        self.assertIn("VibeTheme", overlay_ui)
        self.assertIn("ComposeViewOwner", overlay_ui)
        self.assertIn("VibeTheme.colors.background", overlay_ui)
        self.assertIn("VibeTheme.colors.accent", overlay_ui)
        self.assertIn("vibeOutline", overlay_ui)
        self.assertIsNotNone(re.search(r"MIN_TOP_OFFSET_DP\s*=\s*56", overlay_java))

        # PlusKeySettingsActivity + PlusKeySettingsScreen use VibeTheme / Theme.VibeOS (no PreferenceActivity).
        self.assertIn("VibeTheme", settings_activity)
        self.assertIn("ListScreen", settings_screen)
        self.assertIn("ScreenHeader", settings_screen)
        self.assertIn("@style/Theme.VibeOS", manifest)
        self.assertNotIn("Theme.DeviceDefault.Settings", manifest)

        for src in (overlay_java, overlay_ui, settings_screen, settings_activity):
            self.assertNotIn("0xFFF2F2F0", src)
            self.assertNotIn("0xFF262626", src)
            self.assertNotIn("0xFF6B6B6B", src)
            self.assertNotIn("0xFFF08A1D", src)
            self.assertNotIn("com.google.android.material", src)
            self.assertNotIn("androidx.compose.material", src)
            self.assertNotIn("RadialGradient", src)
            self.assertNotIn("setShadowLayer", src)
            self.assertNotIn("PreferenceActivity", src)

    def test_torch_strength_aosp_haptics_and_pocket_guard_gating(self):
        actions_src = open(
            os.path.join(PLUSKEY_DIR, "src/org/vibeos/macan/pluskey/Actions.java"),
            encoding="utf-8",
        ).read()
        self.assertNotIn("flashlight_hide_icon", actions_src)
        self.assertNotIn("linearmotor", actions_src)
        self.assertIn("VibrationEffect.createPredefined", actions_src)
        self.assertIn("flashlight_strength_level", actions_src)
        self.assertIn("turnOnTorchWithStrengthLevel(", actions_src)

        pocket_src = open(
            os.path.join(PLUSKEY_DIR, "src/org/vibeos/macan/pluskey/PocketGuard.java"),
            encoding="utf-8",
        ).read()
        self.assertIn("void setEnabled(boolean enabled)", pocket_src)
        self.assertIn("if (locked && mEnabled)", pocket_src)

        controller_src = open(
            os.path.join(PLUSKEY_DIR, "src/org/vibeos/macan/pluskey/ActionKeyController.java"),
            encoding="utf-8",
        ).read()
        self.assertIn("shouldUsePocketGuard(", controller_src)
        self.assertIn("registerContentObserver(", controller_src)
        self.assertIn("ACTION_USER_SWITCHED", controller_src)

        pwm_path = os.path.join(
            TOP,
            "frameworks/base/services/core/java/com/android/server/policy/PhoneWindowManager.java",
        )
        if os.path.isfile(pwm_path):
            pwm_src = open(pwm_path, encoding="utf-8").read()
            self.assertIn("mActionKeyEnabled", pwm_src)
            # isActionKeyActive() must read cached volatile boolean, not query Settings synchronously.
            m = re.search(r"private boolean isActionKeyActive\(\)\s*\{([^}]+)\}", pwm_src)
            self.assertIsNotNone(m)
            self.assertNotIn("Settings.System.getStringForUser", m.group(1))
            self.assertIn("mActionKeyEnabled", m.group(1))
