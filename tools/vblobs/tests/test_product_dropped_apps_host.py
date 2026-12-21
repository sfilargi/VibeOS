"""Host test: Camera2, Gallery2, and LatinIME (and their orphan JNI .so symlinks) are omitted.

Soong `overrides:` removes the APK of an overridden app, but if the overridden module
remains in `PRODUCT_PACKAGES` (inherited from AOSP's `handheld_product.mk`), Soong still
installs the app's JNI library symlinks under `/product/app/{Camera2,Gallery2,LatinIME}/lib/arm64/`.
VibeOS phone products instead inherit `vendor/vibeos/config/vibeos_product.mk` (which inherits
`media_product.mk` and `telephony_product.mk` directly, following
`device/google/cuttlefish/vsoc_arm64_only/slim/aosp_cf.mk:34`).
"""
from __future__ import annotations

import pathlib
import re
import unittest

REPO_ROOT = pathlib.Path(__file__).resolve().parents[3]
VIBEOS_PRODUCT_MK = REPO_ROOT / "config" / "vibeos_product.mk"
MACAN_MK = REPO_ROOT / "products" / "vibeos_macan.mk"
DROPPED_APPS = ("Camera2", "Gallery2", "LatinIME")


def _strip_comments(text: str) -> str:
    return "\n".join(line.split("#", 1)[0] for line in text.splitlines())


class ProductDroppedAppsHostTest(unittest.TestCase):
    def test_vibeos_product_mk_omits_replaced_apps_and_handheld_product(self) -> None:
        self.assertTrue(VIBEOS_PRODUCT_MK.is_file(), f"Missing {VIBEOS_PRODUCT_MK}")
        code = _strip_comments(VIBEOS_PRODUCT_MK.read_text(encoding="utf-8"))
        self.assertIn("media_product.mk", code)
        self.assertIn("telephony_product.mk", code)
        self.assertNotIn("handheld_product.mk", code)
        self.assertNotIn("aosp_product.mk", code)
        for mod in DROPPED_APPS:
            self.assertIsNone(
                re.search(rf"\b{re.escape(mod)}\b", code),
                f"{VIBEOS_PRODUCT_MK} must not add {mod} to PRODUCT_PACKAGES",
            )

    def test_vibeos_macan_uses_vibeos_product_mk(self) -> None:
        code = _strip_comments(MACAN_MK.read_text(encoding="utf-8"))
        self.assertIn("vendor/vibeos/config/vibeos_product.mk", code)
        self.assertNotIn("aosp_product.mk", code)
        self.assertNotIn("handheld_product.mk", code)


if __name__ == "__main__":
    unittest.main()
