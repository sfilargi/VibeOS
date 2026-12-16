# SPDX-License-Identifier: Apache-2.0
"""Host verification tests for RamsOS PermissionController & IntentResolver reskin (P4.3)."""

from __future__ import annotations

import os
import pathlib
import subprocess
import unittest
import xml.etree.ElementTree as ET


VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
TREE_ROOT = VIBEOS_ROOT.parents[1]

PERM_DIR = TREE_ROOT / "packages" / "modules" / "Permission" / "PermissionController"
IR_DIR = TREE_ROOT / "packages" / "modules" / "IntentResolver"

PERM_RRO = VIBEOS_ROOT / "ui" / "overlays" / "permission-res"
IR_RRO = VIBEOS_ROOT / "ui" / "overlays" / "intentresolver-res"

PERM_PATCH = VIBEOS_ROOT / "patches" / "packages" / "modules" / "Permission" / "0001-rams-ui.patch"
IR_PATCH = VIBEOS_ROOT / "patches" / "packages" / "modules" / "IntentResolver" / "0001-rams-ui.patch"
IR_PATCH_0002 = (
    VIBEOS_ROOT / "patches" / "packages" / "modules" / "IntentResolver" / "0002-rams-row-textview.patch"
)

JAVA = TREE_ROOT / "prebuilts" / "jdk" / "jdk21" / "linux-x86" / "bin" / "java"
KOTLINC_JAR = TREE_ROOT / "external" / "kotlinc" / "lib" / "kotlin-compiler.jar"

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
SCALAR_TAGS = {"bool", "color", "dimen", "fraction", "integer", "string"}


def _collect_resources(res_dir: pathlib.Path, subdirs: tuple[str, ...]) -> tuple[dict[tuple[str, str], str], list[str]]:
    found: dict[tuple[str, str], str] = {}
    styles: list[str] = []
    for sub in subdirs:
        sub_path = res_dir / sub
        if not sub_path.is_dir():
            continue
        for xml_file in sorted(sub_path.glob("*.xml")):
            root = ET.parse(xml_file).getroot()
            if root.tag != "resources":
                continue
            for child in root:
                if child.tag == "style":
                    styles.append(child.attrib.get("name", "<unnamed>"))
                    continue
                if child.tag == "item":
                    res_type = child.attrib.get("type")
                elif child.tag in SCALAR_TAGS:
                    res_type = child.tag
                else:
                    continue
                name = child.attrib.get("name")
                if res_type and name:
                    found[(res_type, name)] = (child.text or "").strip()
    return found, styles


def _collect_overlayable_items(overlayable_xml: pathlib.Path, target_name: str) -> set[tuple[str, str]]:
    root = ET.parse(overlayable_xml).getroot()
    items: set[tuple[str, str]] = set()
    for ov in root.findall("overlayable"):
        if ov.attrib.get("name") != target_name:
            continue
        for policy in ov.findall("policy"):
            for item in policy.findall("item"):
                res_type = item.attrib.get("type")
                name = item.attrib.get("name")
                if res_type and name:
                    items.add((res_type, name))
    return items


class RamsPermissionIntentResolverTest(unittest.TestCase):
    @unittest.skipUnless(
        JAVA.exists() and KOTLINC_JAR.exists(),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_permission_prompt_formatter_junit(self) -> None:
        run_sh = PERM_RRO / "tests" / "run.sh"
        res = subprocess.run(["bash", str(run_sh)], capture_output=True, text=True)
        self.assertEqual(res.returncode, 0, res.stdout + res.stderr)
        self.assertIn("OK (", res.stdout)

    @unittest.skipUnless(
        JAVA.exists() and KOTLINC_JAR.exists(),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_intent_resolver_spec_junit(self) -> None:
        run_sh = IR_RRO / "tests" / "run.sh"
        res = subprocess.run(["bash", str(run_sh)], capture_output=True, text=True)
        self.assertEqual(res.returncode, 0, res.stdout + res.stderr)
        self.assertIn("OK (", res.stdout)

    def test_permission_rro_manifest_overlayable_no_styles_and_day_night_parity(self) -> None:
        bp = (PERM_RRO / "Android.bp").read_text(encoding="utf-8")
        self.assertIn('name: "VibeOSRamsPermissionRes"', bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn('certificate: "platform"', bp)

        manifest = ET.parse(PERM_RRO / "AndroidManifest.xml").getroot()
        self.assertEqual(manifest.attrib.get("package"), "org.vibeos.overlay.rams.permissionres")
        overlay = manifest.find("overlay")
        self.assertIsNotNone(overlay)
        self.assertEqual(overlay.attrib.get(ANDROID_NS + "targetPackage"), "com.android.permissioncontroller")
        self.assertEqual(overlay.attrib.get(ANDROID_NS + "targetName"), "PermissionControllerStyles")
        self.assertEqual(overlay.attrib.get(ANDROID_NS + "isStatic"), "true")
        self.assertEqual(overlay.attrib.get(ANDROID_NS + "priority"), "980")

        day_res, day_styles = _collect_resources(PERM_RRO / "res", ("values",))
        night_res, night_styles = _collect_resources(PERM_RRO / "res", ("values-night",))
        self.assertEqual(day_styles, [], "RRO must never override <style> bags (Release 15 lesson)")
        self.assertEqual(night_styles, [], "RRO must never override <style> bags (Release 15 lesson)")
        self.assertEqual(day_res.get(("bool", "config_ramsPermissionUiEnabled")), "true")

        day_colors = {k: v for k, v in day_res.items() if k[0] == "color"}
        night_colors = {k: v for k, v in night_res.items() if k[0] == "color"}
        self.assertTrue(day_colors)
        self.assertEqual(day_colors, night_colors, "values-night must match RamsOS Paper palette identically")

        overlayable = _collect_overlayable_items(
            PERM_DIR / "res" / "values" / "overlayable.xml", "PermissionControllerStyles"
        )
        missing = sorted(set(day_res.keys()) - overlayable)
        self.assertEqual(missing, [], f"PermissionController overlayable.xml missing: {missing}")

        # Base AOSP config must default to false so non-RamsOS targets are unaffected.
        base_res, _ = _collect_resources(PERM_DIR / "res", ("values",))
        self.assertEqual(base_res.get(("bool", "config_ramsPermissionUiEnabled")), "false")

    def test_permission_security_invariants_preserved(self) -> None:
        activity_src = (
            PERM_DIR
            / "src"
            / "com"
            / "android"
            / "permissioncontroller"
            / "permission"
            / "ui"
            / "GrantPermissionsActivity.java"
        ).read_text(encoding="utf-8")
        self.assertIn("SYSTEM_FLAG_HIDE_NON_SYSTEM_OVERLAY_WINDOWS", activity_src)
        self.assertIn("if (!mEnterAnimationCompleted)", activity_src)
        self.assertIn("blockRestrictedPermissions(icicle)", activity_src)
        self.assertIn("checkKgm(name, affectedForegroundPermissions, result)", activity_src)

        themes_xml = (PERM_DIR / "res" / "values" / "themes.xml").read_text(encoding="utf-8")
        self.assertIn('name="android:filterTouchesWhenObscured">true<', themes_xml)

        rams_layout = ET.parse(PERM_DIR / "res" / "layout" / "grant_permissions_rams.xml").getroot()
        # Every clickable permission grant/deny button in the RamsOS layout must be a SecureButton.
        secure_buttons = rams_layout.findall(
            ".//com.android.permissioncontroller.permission.ui.widget.SecureButton"
        )
        plain_buttons = rams_layout.findall(".//Button")
        self.assertEqual(plain_buttons, [], "All grant/deny buttons must use SecureButton")
        button_ids = {b.attrib.get(ANDROID_NS + "id") for b in secure_buttons}
        for required_id in (
            "@+id/permission_allow_button",
            "@+id/permission_allow_foreground_only_button",
            "@+id/permission_allow_one_time_button",
            "@+id/permission_allow_all_button",
            "@+id/permission_allow_selected_button",
            "@+id/permission_deny_button",
            "@+id/permission_deny_and_dont_ask_again_button",
            "@+id/permission_no_upgrade_button",
            "@+id/permission_no_upgrade_and_dont_ask_again_button",
            "@+id/permission_no_upgrade_one_time_button",
            "@+id/permission_no_upgrade_one_time_and_dont_ask_again_button",
            "@+id/permission_dont_allow_more_selected_button",
        ):
            self.assertIn(required_id, button_ids)

    def test_intentresolver_rro_manifest_overlayable_no_styles_and_day_night_parity(self) -> None:
        bp = (IR_RRO / "Android.bp").read_text(encoding="utf-8")
        self.assertIn('name: "VibeOSRamsIntentResolverRes"', bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn('certificate: "platform"', bp)

        manifest = ET.parse(IR_RRO / "AndroidManifest.xml").getroot()
        self.assertEqual(manifest.attrib.get("package"), "org.vibeos.overlay.rams.intentresolverres")
        overlay = manifest.find("overlay")
        self.assertIsNotNone(overlay)
        self.assertEqual(overlay.attrib.get(ANDROID_NS + "targetPackage"), "com.android.intentresolver")
        self.assertEqual(overlay.attrib.get(ANDROID_NS + "targetName"), "IntentResolver")
        self.assertEqual(overlay.attrib.get(ANDROID_NS + "isStatic"), "true")
        self.assertEqual(overlay.attrib.get(ANDROID_NS + "priority"), "980")

        day_res, day_styles = _collect_resources(IR_RRO / "res", ("values",))
        night_res, night_styles = _collect_resources(IR_RRO / "res", ("values-night",))
        self.assertEqual(day_styles, [], "RRO must never override <style> bags (Release 15 lesson)")
        self.assertEqual(night_styles, [], "RRO must never override <style> bags (Release 15 lesson)")
        self.assertEqual(day_res.get(("bool", "config_ramsIntentResolverEnabled")), "true")
        self.assertEqual(day_res.get(("integer", "config_chooser_max_targets_per_row")), "1")
        self.assertEqual(day_res.get(("dimen", "chooser_row_height")), "64dp")
        self.assertEqual(day_res.get(("dimen", "chooser_icon_size")), "44dp")

        day_colors = {k: v for k, v in day_res.items() if k[0] == "color"}
        night_colors = {k: v for k, v in night_res.items() if k[0] == "color"}
        self.assertTrue(day_colors)
        self.assertEqual(day_colors, night_colors, "values-night must match RamsOS Paper palette identically")
        self.assertEqual(day_colors.get(("color", "chooser_grid_layout_background")), "#FFF2F2F0")
        self.assertEqual(day_colors.get(("color", "chooser_grid_item_text1_color")), "#FF262626")

        overlayable = _collect_overlayable_items(
            IR_DIR / "java" / "res" / "values" / "overlayable.xml", "IntentResolver"
        )
        missing = sorted(set(day_res.keys()) - overlayable)
        self.assertEqual(missing, [], f"IntentResolver overlayable.xml missing: {missing}")

        base_res, _ = _collect_resources(IR_DIR / "java" / "res", ("values",))
        self.assertEqual(base_res.get(("bool", "config_ramsIntentResolverEnabled")), "false")

    def test_chooser_rams_row_layout_avoids_badge_text_view_gravity_crash(self) -> None:
        layout_dir = IR_DIR / "java" / "res" / "layout"
        rams_row_path = layout_dir / "chooser_rams_row.xml"
        rams_row = ET.parse(rams_row_path).getroot()

        # Verify required ViewHolder view IDs exist in chooser_rams_row.xml.
        views_by_id = {
            elem.attrib.get(ANDROID_NS + "id"): elem
            for elem in rams_row.iter()
            if ANDROID_NS + "id" in elem.attrib
        }
        self.assertIn("@android:id/icon", views_by_id)
        self.assertIn("@android:id/text1", views_by_id)
        self.assertIn("@android:id/text2", views_by_id)

        # text1 must be a standard TextView (not BadgeTextView) so android:gravity="start" works.
        text1 = views_by_id["@android:id/text1"]
        self.assertEqual(text1.tag, "TextView")
        self.assertEqual(text1.attrib.get(ANDROID_NS + "gravity"), "start")

        # BadgeTextView.setGravity() unconditionally throws IllegalStateException("Not supported").
        # Ensure no IntentResolver layout sets android:gravity on any BadgeTextView.
        for xml_file in sorted(layout_dir.glob("*.xml")):
            root = ET.parse(xml_file).getroot()
            for elem in root.iter():
                if elem.tag.endswith("BadgeTextView"):
                    self.assertNotIn(
                        ANDROID_NS + "gravity",
                        elem.attrib,
                        f"{xml_file.name} sets android:gravity on BadgeTextView (crashes on inflate)",
                    )

        # ChooserListAdapter must guard BadgeTextView casts so plain TextView in chooser_rams_row works.
        adapter_src = (
            IR_DIR / "java" / "src" / "com" / "android" / "intentresolver" / "ChooserListAdapter.java"
        ).read_text(encoding="utf-8")
        self.assertIn("if (holder.text instanceof BadgeTextView)", adapter_src)
        self.assertGreaterEqual(
            adapter_src.count("if (holder.text instanceof BadgeTextView)"),
            2,
            "Both resetViewHolder and bindGroupIndicator must guard BadgeTextView casts",
        )

    def test_exported_module_patches_exist_and_are_hygienic(self) -> None:
        for patch_path in (PERM_PATCH, IR_PATCH, IR_PATCH_0002):
            self.assertTrue(patch_path.is_file(), f"Missing exported patch: {patch_path}")
            text = patch_path.read_text(encoding="utf-8")
            self.assertTrue(
                text.startswith("From 0000000000000000000000000000000000000000 "),
                f"Patch must be exported with --zero-commit: {patch_path}",
            )
            self.assertIn("From: VibeOS <vibeos@users.noreply.github.com>", text)
            self.assertNotIn("Co-authored-by:", text)
            self.assertNotIn("Co-Authored-By:", text)
