"""Auto-brightness is on by default across VibeOS via shared SettingsProvider RRO."""
import os
import unittest
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
VIBEOS = os.path.normpath(os.path.join(HERE, "..", "..", ".."))
D = os.path.join(VIBEOS, "ui/overlays/settingsprovider-res")


class MacanBrightnessDefault(unittest.TestCase):
    def test_default_on(self):
        res = ET.parse(os.path.join(D, "res/values/defaults.xml")).getroot()
        vals = {e.attrib["name"]: e.text for e in res.findall("bool")}
        self.assertEqual(vals.get("def_screen_brightness_automatic_mode"), "true")

    def test_overlay_wins_and_is_shipped(self):
        ov = ET.parse(os.path.join(D, "AndroidManifest.xml")).getroot().find("overlay")
        ns = "{http://schemas.android.com/apk/res/android}"
        self.assertEqual(ov.attrib[ns + "targetPackage"], "com.android.providers.settings")
        self.assertGreaterEqual(int(ov.attrib[ns + "priority"]), 980)
        with open(os.path.join(VIBEOS, "ui/rams.mk")) as f:
            self.assertIn("VibeOSRamsSettingsProviderRes", f.read())


if __name__ == "__main__":
    unittest.main()
