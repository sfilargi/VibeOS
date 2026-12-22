# SPDX-License-Identifier: Apache-2.0
"""Host invariant tests for the VibeOS v5 notification design (G-01..G-14, DECISION-1..5)."""

from __future__ import annotations

import pathlib
import unittest
import xml.etree.ElementTree as ET


VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
TREE_ROOT = VIBEOS_ROOT.parents[1]
FW_RRO = VIBEOS_ROOT / "ui" / "overlays" / "framework-res"
SYSUI_RRO = VIBEOS_ROOT / "ui" / "overlays" / "systemui-res"
ACONFIG_SERVER = VIBEOS_ROOT / "release" / "aconfig" / "cp4a" / "android.server"
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


def _parse_values(res_dir: pathlib.Path, subdir: str) -> dict[tuple[str, str], str]:
    found: dict[tuple[str, str], str] = {}
    for xml_path in sorted((res_dir / subdir).glob("*.xml")):
        root = ET.parse(xml_path).getroot()
        if root.tag != "resources":
            continue
        for child in root:
            name = child.attrib.get("name")
            if not name:
                continue
            tag = child.attrib.get("type") if child.tag == "item" else child.tag
            if tag:
                found[(tag, name)] = (child.text or "").strip()
    return found


def _parse_styles(res_dir: pathlib.Path, subdir: str) -> dict[str, tuple[str | None, dict[str, str]]]:
    styles: dict[str, tuple[str | None, dict[str, str]]] = {}
    for xml_path in sorted((res_dir / subdir).glob("*.xml")):
        root = ET.parse(xml_path).getroot()
        if root.tag != "resources":
            continue
        for child in root:
            if child.tag != "style":
                continue
            name = child.attrib.get("name")
            if not name:
                continue
            items = {
                item.attrib["name"]: (item.text or "").strip()
                for item in child
                if item.tag == "item" and "name" in item.attrib
            }
            styles[name] = (child.attrib.get("parent"), items)
    return styles


class V5NotificationsHostTest(unittest.TestCase):
    def test_theme_service_disabled_in_cp4a_aconfig(self) -> None:
        """DECISION-5=A: ThemeManagerService is disabled so VibeOSFrameworkRes tokens hold."""
        bp = (ACONFIG_SERVER / "Android.bp").read_text(encoding="utf-8")
        self.assertIn('package: "android.server"', bp)
        self.assertIn("aconfig_values", bp)

        flag = (ACONFIG_SERVER / "enable_theme_service_flag_values.textproto").read_text(
            encoding="utf-8"
        )
        self.assertIn('package: "android.server"', flag)
        self.assertIn('name: "enable_theme_service"', flag)
        self.assertIn("state: DISABLED", flag)
        self.assertIn("permission: READ_ONLY", flag)

    def test_framework_res_v5_notification_tokens_and_typography(self) -> None:
        day = _parse_values(FW_RRO / "res", "values")
        styles = _parse_styles(FW_RRO / "res", "values")

        # Behavioral switches (G-01, G-02, DECISION-1=A).
        self.assertEqual(day[("bool", "config_vibeNotificationStyle")], "true")
        self.assertEqual(day[("bool", "config_useAppIconInNotifications")], "false")

        # Surface effect and fixed palette tokens (G-01, G-03, G-12).
        for suffix in ("light", "dark"):
            for i in range(5):
                self.assertEqual(day[("color", f"system_surface_effect_{i}_{suffix}")], "#FF000000")
            self.assertEqual(
                day[("color", f"system_surface_effect_0_fallback_{suffix}")], "#FF000000"
            )
            for role in ("primary", "secondary", "tertiary"):
                self.assertEqual(day[("color", f"system_{role}_fixed_{suffix}")], "#FFF4ECDB")
                self.assertEqual(day[("color", f"system_{role}_fixed_dim_{suffix}")], "#FFF4ECDB")
                self.assertEqual(day[("color", f"system_on_{role}_fixed_{suffix}")], "#FF000000")
        self.assertEqual(day[("color", "notification_progress_background_color")], "#59F4ECDB")

        # Typography & 18 dp card padding (G-05, G-14).
        self.assertEqual(day[("dimen", "notification_title_text_size")], "17sp")
        self.assertEqual(day[("dimen", "notification_text_size")], "15sp")
        self.assertEqual(day[("dimen", "notification_subtext_size")], "13sp")
        self.assertEqual(day[("dimen", "notification_margin")], "18dp")
        self.assertEqual(day[("dimen", "notification_header_height")], "76dp")
        self.assertEqual(day[("dimen", "notification_min_height")], "76dp")
        self.assertEqual(day[("dimen", "notification_icon_circle_padding")], "11dp")
        self.assertEqual(day[("dimen", "notification_expand_button_pill_height")], "24dp")
        self.assertEqual(day[("dimen", "notification_expand_button_pill_width")], "28dp")

        for style_name in (
            "TextAppearance.DeviceDefault.Notification",
            "TextAppearance.DeviceDefault.Notification.Title",
            "TextAppearance.DeviceDefault.Notification.Reply",
            "TextAppearance.DeviceDefault.Notification.Info",
            "TextAppearance.DeviceDefault.Notification.Label",
            "TextAppearance.DeviceDefault.Notification.Time",
            "NotificationAction",
            "NotificationEmphasizedAction",
        ):
            self.assertIn(style_name, styles)
            _, items = styles[style_name]
            self.assertEqual(
                items.get("android:fontFamily"),
                "inter-light",
                f"{style_name} must use inter-light (weight 300)",
            )
        self.assertEqual(
            styles["TextAppearance.DeviceDefault.Notification.Time"][1].get(
                "android:fontFeatureSettings"
            ),
            "tnum",
        )
        self.assertEqual(
            styles["TextAppearance.DeviceDefault.Notification.Label"][1].get(
                "android:fontFeatureSettings"
            ),
            "tnum",
        )

    def test_framework_res_v5_drawables(self) -> None:
        # G-02: hollow 40 dp circle with 1.5 dp cream outline.
        badge = ET.parse(FW_RRO / "res/drawable/notification_icon_circle.xml").getroot()
        self.assertEqual(badge.tag, "shape")
        self.assertEqual(badge.attrib.get(ANDROID_NS + "shape"), "oval")
        solid = badge.find("solid")
        stroke = badge.find("stroke")
        assert solid is not None and stroke is not None
        self.assertEqual(solid.attrib.get(ANDROID_NS + "color"), "@android:color/transparent")
        self.assertEqual(stroke.attrib.get(ANDROID_NS + "width"), "1.5dp")
        self.assertEqual(stroke.attrib.get(ANDROID_NS + "color"), "#FFF4ECDB")

        # G-03: outlined black expand pill with stroke-only colorized layer + Lucide chevrons.
        pill_xml = (FW_RRO / "res/drawable/notification_expand_button_pill_bg.xml").read_text(
            encoding="utf-8"
        )
        self.assertIn("expand_button_pill_colorized_layer", pill_xml)
        self.assertIn('android:width="1.5dp"', pill_xml)
        self.assertIn("#FF000000", pill_xml)

        for chevron in ("ic_notification_expand.xml", "ic_notification_collapse.xml"):
            vec = (FW_RRO / "res/drawable" / chevron).read_text(encoding="utf-8")
            self.assertIn('android:strokeWidth="1.5"', vec)
            self.assertIn('android:fillColor="@android:color/transparent"', vec)

        # G-09: standard action chip has no ripple and uses 1.5 dp cream outline on black.
        action_bg = (
            FW_RRO / "res/drawable/notification_material_action_background.xml"
        ).read_text(encoding="utf-8")
        self.assertNotIn("<ripple", action_bg)
        self.assertIn("#FF000000", action_bg)
        self.assertIn("#FFF4ECDB", action_bg)

    def test_systemui_res_v5_headers_groups_guts_and_smart_replies(self) -> None:
        day = _parse_values(SYSUI_RRO / "res", "values")
        night = _parse_values(SYSUI_RRO / "res", "values-night")
        styles = _parse_styles(SYSUI_RRO / "res", "values")

        # G-04 / DECISION-3=A: section header parity and typography.
        self.assertEqual(day[("color", "notification_section_header_label_color")], "#B3F4ECDB")
        self.assertEqual(night[("color", "notification_section_header_label_color")], "#B3F4ECDB")
        self.assertEqual(day[("dimen", "notification_section_header_height")], "42dp")
        self.assertEqual(day[("dimen", "notification_section_divider_height")], "0dp")
        parent, header_items = styles["TextAppearance.NotificationSectionHeaderLabel"]
        self.assertEqual(parent, "")
        self.assertEqual(header_items["android:fontFamily"], "inter-light")
        self.assertEqual(header_items["android:textSize"], "13sp")
        self.assertEqual(header_items["android:paddingStart"], "0dp")

        # G-10 / DECISION-4=A: single outer card expanded group with 1 dp divider.
        self.assertEqual(day[("bool", "config_showGroupNotificationBgWhenExpanded")], "true")
        self.assertEqual(day[("bool", "config_showDividersWhenGroupNotificationExpanded")], "true")
        self.assertEqual(day[("dimen", "notification_children_container_divider_height")], "1dp")

        # G-08, G-09, G-13: guts, swipe gear, smart replies, zero ripples.
        self.assertEqual(day[("color", "notification_gear_color")], "#FFF4ECDB")
        self.assertEqual(night[("color", "notification_gear_color")], "#FFF4ECDB")
        self.assertEqual(day[("color", "notification_ripple_untinted_color")], "#00000000")
        self.assertEqual(night[("color", "notification_ripple_untinted_color")], "#00000000")
        self.assertEqual(day[("color", "notification_ripple_tinted_color")], "#00000000")
        self.assertEqual(day[("color", "smart_reply_button_background")], "#FF000000")
        self.assertEqual(day[("color", "smart_reply_button_stroke")], "#FFF4ECDB")
        self.assertEqual(day[("color", "smart_reply_button_text")], "#FFF4ECDB")
        self.assertEqual(day[("dimen", "smart_reply_button_stroke_width")], "1.5dp")

        guts = ET.parse(SYSUI_RRO / "res/drawable/notification_guts_bg.xml").getroot()
        self.assertEqual(guts.find("solid").attrib.get(ANDROID_NS + "color"), "#FF000000")
        self.assertEqual(guts.find("stroke").attrib.get(ANDROID_NS + "color"), "#FFF4ECDB")
        self.assertEqual(guts.find("stroke").attrib.get(ANDROID_NS + "width"), "1.5dp")
        self.assertEqual(guts.find("corners").attrib.get(ANDROID_NS + "radius"), "24dp")

    def test_chrome_header_removes_floating_notifications_label_and_telecom_fixed(self) -> None:
        # DECISION-3=A: VibeNotificationsShadeHeader must not render a static Notifications label.
        chrome = (
            VIBEOS_ROOT
            / "ui/systemui/src/org/vibeos/systemui/notifications/VibeNotificationsShadeChrome.kt"
        ).read_text(encoding="utf-8")
        self.assertNotIn("showSectionLabel", chrome)

        style = (
            VIBEOS_ROOT
            / "ui/systemui/src/org/vibeos/systemui/notifications/VibeNotificationsStyle.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("FLOATING_HEADER_HEIGHT_DP: Float = 124f", style)
        self.assertIn("STACK_TOP_PADDING_DP: Float = 136f", style)

        # G-02: Telecom MissedCallNotifierImpl uses getColor() instead of getIdentifier().
        missed_call = (
            TREE_ROOT
            / "packages/services/Telecomm/src/com/android/server/telecom/ui/MissedCallNotifierImpl.java"
        ).read_text(encoding="utf-8")
        self.assertNotIn(
            '.setColor(TelecomResourceId.getIdentifier(mContext, "theme_color", "color"))',
            missed_call,
        )
        self.assertIn('.setColor(TelecomResourceId.getColor(mContext, "theme_color"))', missed_call)


if __name__ == "__main__":
    unittest.main()
