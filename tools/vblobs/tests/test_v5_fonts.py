# SPDX-License-Identifier: Apache-2.0
"""Host tests for VibeOS v5 system font (Inter 4.1) pinning, config, and overlay."""

from __future__ import annotations

import hashlib
import pathlib
import struct
import tempfile
import unittest
import xml.etree.ElementTree as ET
import zipfile

from fonts.__main__ import fetch, parse, render_android_bp, verify

VIBEOS_ROOT = pathlib.Path(__file__).resolve().parents[3]
TREE_ROOT = VIBEOS_ROOT.parents[1]
FONTS_LOCK = VIBEOS_ROOT / "prebuilts" / "fonts.txt"
FONTS_STAGE = TREE_ROOT / "vendor" / "vibeos-fonts"
UI_FONTS_DIR = VIBEOS_ROOT / "ui" / "fonts"
FONTS_XML = UI_FONTS_DIR / "fonts_customization.xml"
FONTS_BP = UI_FONTS_DIR / "Android.bp"
FONTS_MK = UI_FONTS_DIR / "fonts.mk"
DESIGN_DIR = VIBEOS_ROOT / "ui" / "design"
FRAMEWORK_CONFIG = VIBEOS_ROOT / "ui" / "overlays" / "framework-res" / "res" / "values" / "config.xml"
VIBE_MK = VIBEOS_ROOT / "ui" / "vibe.mk"
VOS_SCRIPT = VIBEOS_ROOT / "vos"

EXPECTED_WEIGHTS = (100, 200, 300, 400, 500, 600, 700, 800, 900)
EXPECTED_STYLES = ("normal", "italic")


def _sha256_file(path: pathlib.Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def _parse_ttf_os2_and_ps(data: bytes) -> tuple[int, bool, str | None]:
    """Read (usWeightClass, italic_bit, postscript_name) from a static TTF."""
    sfnt_version, num_tables = struct.unpack(">IH", data[:6])
    if sfnt_version != 0x00010000:
        raise AssertionError(f"Expected TrueType sfnt 0x00010000, got 0x{sfnt_version:08x}")
    tables: dict[str, tuple[int, int]] = {}
    for i in range(num_tables):
        off = 12 + i * 16
        tag = data[off : off + 4].decode("ascii")
        t_off, t_len = struct.unpack(">II", data[off + 8 : off + 16])
        tables[tag] = (t_off, t_len)
    if "fvar" in tables:
        raise AssertionError("Expected static TTF, found variable font 'fvar' table")
    os2_off, _ = tables["OS/2"]
    weight_class = struct.unpack(">H", data[os2_off + 4 : os2_off + 6])[0]
    fs_selection = struct.unpack(">H", data[os2_off + 62 : os2_off + 64])[0]
    italic = bool(fs_selection & 0x0001)

    name_off, _ = tables["name"]
    count, str_off = struct.unpack(">HH", data[name_off + 2 : name_off + 6])
    ps_name: str | None = None
    for i in range(count):
        rec = name_off + 6 + i * 12
        pid, _eid, _lid, nid, length, offset = struct.unpack(">HHHHHH", data[rec : rec + 12])
        if nid == 6:
            raw = data[name_off + str_off + offset : name_off + str_off + offset + length]
            if pid == 3:
                ps_name = raw.decode("utf-16-be")
                break
            if pid == 1 and ps_name is None:
                ps_name = raw.decode("latin-1")
    return weight_class, italic, ps_name


class V5FontsPinningAndToolTests(unittest.TestCase):
    def test_lockfile_pins_all_18_static_weights_and_matches_design_handover(self) -> None:
        spec = parse(FONTS_LOCK.read_text(encoding="utf-8"))
        self.assertEqual(
            spec["archive"]["url"],
            "https://github.com/rsms/inter/releases/download/v4.1/Inter-4.1.zip",
        )
        self.assertEqual(
            spec["archive"]["sha256"],
            "9883fdd4a49d4fb66bd8177ba6625ef9a64aa45899767dde3d36aa425756b11e",
        )
        self.assertEqual(spec["license"]["spdx"], "OFL-1.1")
        self.assertEqual(
            spec["license"]["sha256"],
            _sha256_file(DESIGN_DIR / "INTER-LICENSE.txt"),
            "Inter 4.1 LICENSE.txt pin must match ui/design/INTER-LICENSE.txt byte for byte",
        )

        by_style = {(f["weight"], f["style"]): f for f in spec["fonts"]}
        expected_pairs = {(w, s) for w in EXPECTED_WEIGHTS for s in EXPECTED_STYLES}
        self.assertEqual(set(by_style.keys()), expected_pairs)

        # Prove the pinned upstream Inter 4.1 release matches the handover's 200/300 TTFs.
        self.assertEqual(
            by_style[(200, "normal")]["sha256"],
            _sha256_file(DESIGN_DIR / "res" / "font" / "inter_extralight.ttf"),
        )
        self.assertEqual(
            by_style[(300, "normal")]["sha256"],
            _sha256_file(DESIGN_DIR / "res" / "font" / "inter_light.ttf"),
        )

    def test_no_font_binaries_committed_in_git_dirs(self) -> None:
        for directory in (UI_FONTS_DIR, VIBEOS_ROOT / "prebuilts", VIBEOS_ROOT / "tools" / "fonts"):
            binaries = [
                p for p in directory.rglob("*")
                if p.is_file() and p.suffix.lower() in {".ttf", ".otf", ".ttc", ".zip"}
            ]
            self.assertEqual(binaries, [], f"Font binaries must not be committed under {directory}: {binaries}")

    def test_parser_rejects_invalid_lockfile_lines(self) -> None:
        bad_cases = [
            "archive Inter.zip short https://example.com/a.zip\n",
            f"archive Inter.zip {'a'*64} http://insecure.example.com/a.zip\n",
            f"font 450 normal a.ttf a.ttf {'a'*64}\n",
            f"font 400 oblique a.ttf a.ttf {'a'*64}\n",
            f"font 400 normal a.ttf sub/a.ttf {'a'*64}\n",
            "unknown x y z\n",
            "local verdana private-fonts not_a_kind\n",
            f"lfont 400 normal sub/v.ttf {'a'*64}\n",
            f"lfont 450 normal v.ttf {'a'*64}\n",
        ]
        for text in bad_cases:
            with self.assertRaises(SystemExit):
                parse(text)

    def test_fetch_and_verify_synthetic_archive_and_tamper_rejection(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            cache = root / "cache"
            stage = root / "stage"
            cache.mkdir()
            zip_path = cache / "Inter-test.zip"
            lic_bytes = b"SIL Open Font License 1.1\n"
            ttf_bytes = b"\x00\x01\x00\x00fake-ttf"
            with zipfile.ZipFile(zip_path, "w") as zf:
                zf.writestr("LICENSE.txt", lic_bytes)
                zf.writestr("extras/ttf/Inter-Regular.ttf", ttf_bytes)

            zip_sha = _sha256_file(zip_path)
            lic_sha = hashlib.sha256(lic_bytes).hexdigest()
            ttf_sha = hashlib.sha256(ttf_bytes).hexdigest()
            lock = root / "fonts.txt"
            lock.write_text(
                f"archive Inter-test.zip {zip_sha} https://example.invalid/Inter-test.zip\n"
                f"license OFL-1.1 LICENSE.txt LICENSE.txt {lic_sha}\n"
                f"font 400 normal extras/ttf/Inter-Regular.ttf Inter-Regular.ttf {ttf_sha}\n",
                encoding="utf-8",
            )

            self.assertTrue(fetch(str(lock), str(cache), str(stage)))
            self.assertTrue(verify(str(lock), str(stage)))
            bp = (stage / "Android.bp").read_text(encoding="utf-8")
            self.assertIn("SPDX-license-identifier-OFL-1.1", bp)
            self.assertIn('name: "Inter-Regular.ttf"', bp)
            self.assertIn("product_specific: true", bp)

            # Tampering with a staged font must fail verification.
            (stage / "Inter-Regular.ttf").write_bytes(b"tampered")
            self.assertFalse(verify(str(lock), str(stage)))

            # Tampering with expected member hash in lockfile must fail fetch.
            bad_lock = root / "bad-fonts.txt"
            bad_lock.write_text(
                f"archive Inter-test.zip {zip_sha} https://example.invalid/Inter-test.zip\n"
                f"license OFL-1.1 LICENSE.txt LICENSE.txt {lic_sha}\n"
                f"font 400 normal extras/ttf/Inter-Regular.ttf Inter-Regular.ttf {'0'*64}\n",
                encoding="utf-8",
            )
            self.assertFalse(fetch(str(bad_lock), str(cache), str(stage)))

    def test_staged_fonts_sha256_and_ttf_metadata(self) -> None:
        self.assertTrue(
            FONTS_STAGE.is_dir(),
            f"{FONTS_STAGE} not staged; run `./vos fonts fetch`",
        )
        self.assertTrue(verify(str(FONTS_LOCK), str(FONTS_STAGE)))

        spec = parse(FONTS_LOCK.read_text(encoding="utf-8"))
        for entry in spec["fonts"]:
            ttf_path = FONTS_STAGE / entry["file"]
            self.assertTrue(ttf_path.is_file(), f"Missing staged font {ttf_path}")
            self.assertEqual(_sha256_file(ttf_path), entry["sha256"])

            weight_class, is_italic, ps_name = _parse_ttf_os2_and_ps(ttf_path.read_bytes())
            self.assertEqual(
                weight_class,
                entry["weight"],
                f"{entry['file']} OS/2 usWeightClass={weight_class}, expected {entry['weight']}",
            )
            self.assertEqual(
                is_italic,
                entry["style"] == "italic",
                f"{entry['file']} OS/2 italic={is_italic}, expected {entry['style']}",
            )
            self.assertEqual(
                ps_name,
                entry["file"][:-4],
                f"{entry['file']} PostScript name={ps_name!r}, expected {entry['file'][:-4]!r}",
            )

        local = spec["local"]
        self.assertIsNotNone(local)
        expected_ps = {
            (400, "normal"): "Verdana",
            (400, "italic"): "Verdana-Italic",
            (700, "normal"): "Verdana-Bold",
            (700, "italic"): "Verdana-BoldItalic",
        }
        for entry in local["fonts"]:
            ttf_path = FONTS_STAGE / entry["file"]
            self.assertEqual(_sha256_file(ttf_path), entry["sha256"])
            weight_class, is_italic, ps_name = _parse_ttf_os2_and_ps(ttf_path.read_bytes())
            self.assertEqual(weight_class, entry["weight"], entry["file"])
            self.assertEqual(is_italic, entry["style"] == "italic", entry["file"])
            self.assertEqual(ps_name, expected_ps[(entry["weight"], entry["style"])], entry["file"])

        self.assertEqual(
            (FONTS_STAGE / "Android.bp").read_text(encoding="utf-8"),
            render_android_bp(spec),
        )


class V5FontsConfigAndOverlayTests(unittest.TestCase):
    def test_fonts_customization_xml_schema_and_weight_mappings(self) -> None:
        spec = parse(FONTS_LOCK.read_text(encoding="utf-8"))
        pinned_by_style = {(f["weight"], f["style"]): f["file"] for f in spec["fonts"]}
        pinned_files = {f["file"] for f in spec["fonts"]}

        root = ET.parse(FONTS_XML).getroot()
        self.assertEqual(root.tag, "fonts-modification")
        self.assertEqual(root.attrib.get("version"), "1")

        named_families: dict[str, ET.Element] = {}
        aliases: dict[str, tuple[str, int]] = {}

        for child in root:
            if child.tag == "family":
                self.assertEqual(
                    child.attrib.get("customizationType"),
                    "new-named-family",
                    f"Unexpected customizationType on {ET.tostring(child, encoding='unicode')}",
                )
                name = child.attrib.get("name")
                self.assertTrue(name, "Named family missing name attribute")
                assert name is not None
                self.assertNotIn(name, named_families, f"Duplicate named family {name}")
                # FontListParser.readNamedFamily forbids lang/variant/ignore on named families.
                for forbidden in ("lang", "variant", "ignore"):
                    self.assertNotIn(forbidden, child.attrib)
                named_families[name] = child
            elif child.tag == "alias":
                aname = child.attrib.get("name")
                target = child.attrib.get("to")
                weight = int(child.attrib.get("weight", "400"))
                self.assertTrue(aname and target)
                assert aname is not None and target is not None
                self.assertNotIn(aname, aliases, f"Duplicate alias {aname}")
                self.assertIn(weight, EXPECTED_WEIGHTS)
                aliases[aname] = (target, weight)
            else:
                self.fail(f"Unexpected tag <{child.tag}> in fonts_customization.xml")

        for required_family in ("sans-serif", "sans-serif-condensed", "inter"):
            self.assertIn(required_family, named_families)
        self.assertEqual(named_families["sans-serif"].attrib.get("preload"), "always")

        # The owner's Verdana (2026-12-19) is a system family (test_verdana_is_a_system_font_family),
        # not a product customization: Skia never reads fonts_customization.xml families' files.
        self.assertIsNotNone(spec["local"])
        self.assertNotIn(spec["local"]["family"], named_families)

        for fam_name, fam_elem in named_families.items():
            mapped: dict[tuple[int, str], str] = {}
            for font_elem in fam_elem.findall("font"):
                self.assertNotIn("supportedAxes", font_elem.attrib, "Static Inter fonts must not set supportedAxes")
                w = int(font_elem.attrib["weight"])
                s = font_elem.attrib["style"]
                fname = (font_elem.text or "").strip()
                self.assertIn(fname, pinned_files, f"{fam_name} references unpinned font {fname}")
                self.assertNotIn("Roboto", fname)
                mapped[(w, s)] = fname
            self.assertEqual(
                mapped,
                pinned_by_style,
                f"Family {fam_name} weight/style mapping must cover all 18 Inter 4.1 static TTFs",
            )

        # FontListParser.java:225-239 drops any alias whose target is not a named family.
        for aname, (target, _weight) in aliases.items():
            self.assertIn(
                target,
                named_families,
                f"Alias {aname!r} points to {target!r}, which is not a named family",
            )

        # Verify key Inter, generic, and AOSP 17 notification/expressive aliases.
        expected_aliases = {
            "inter-light": ("inter", 300),
            "inter-medium": ("inter", 500),
            "inter-semibold": ("inter", 600),
            "inter-bold": ("inter", 700),
            "sans-serif-bold": ("sans-serif", 700),
            "system-ui": ("sans-serif", 400),
            "variable-body-medium": ("inter", 400),
            "variable-body-small": ("inter", 400),
            "variable-title-small-emphasized": ("inter", 600),
            "variable-label-small-emphasized": ("inter", 600),
            "variable-label-large-emphasized": ("inter", 600),
            "variable-headline-small": ("inter", 400),
            "google-sans": ("inter", 400),
        }
        for aname, expected in expected_aliases.items():
            self.assertEqual(aliases.get(aname), expected, f"Mismatch for alias {aname}")

    def test_ui_fonts_bp_and_mk_wire_config_and_all_18_fonts(self) -> None:
        spec = parse(FONTS_LOCK.read_text(encoding="utf-8"))
        bp = FONTS_BP.read_text(encoding="utf-8")
        mk = FONTS_MK.read_text(encoding="utf-8")

        self.assertIn("prebuilt_etc", bp)
        self.assertIn('name: "fonts_customization.xml"', bp)
        self.assertIn("product_specific: true", bp)
        self.assertIn("fonts_customization.xml", mk)

        for entry in spec["fonts"] + spec["local"]["fonts"]:
            self.assertIn(f'"{entry["file"]}"', bp)
            self.assertIn(entry["file"], mk)

    def test_verdana_is_a_system_font_family(self) -> None:
        # Installed to /system/fonts and generated into /system/etc/fonts.xml + font_fallback.xml,
        # the way AOSP adds external/gf-fonts/velarium (owner 2026-12-19: Verdana as system font).
        import json

        spec = parse(FONTS_LOCK.read_text(encoding="utf-8"))
        local = spec["local"]
        cfg = json.loads((UI_FONTS_DIR / "verdana_font_config.json").read_text(encoding="utf-8"))
        self.assertEqual([fam["name"] for fam in cfg], [local["family"]])
        self.assertEqual(
            {(int(f["weight"]), f["style"]): f["file"] for f in cfg[0]["fonts"]},
            {(e["weight"], e["style"]): e["file"] for e in local["fonts"]},
        )

        bp = FONTS_BP.read_text(encoding="utf-8")
        group = bp[bp.index('name: "VibeOSVerdana"'):]
        self.assertIn('srcs: ["verdana_font_config.json"]', group)
        for e in local["fonts"]:
            self.assertIn(f'"{e["file"]}"', group)

        rendered = render_android_bp(spec)
        for e in local["fonts"]:
            block = rendered[rendered.index(f'name: "{e["file"]}"'):]
            block = block[: block.index("}")]
            self.assertNotIn("product_specific", block, f"{e['file']} must install to /system/fonts")

        product_mk = (VIBEOS_ROOT / "products" / "vibeos_macan.mk").read_text(encoding="utf-8")
        for e in local["fonts"]:
            self.assertIn(f"system/fonts/{e['file']}", product_mk)

        framework_bp = TREE_ROOT / "frameworks" / "base" / "data" / "fonts" / "Android.bp"
        if not framework_bp.is_file():
            self.skipTest(f"{framework_bp} not in this checkout")
        inputs = framework_bp.read_text(encoding="utf-8")
        inputs = inputs[inputs.index('name: "font_config_inputs"'):]
        self.assertIn('":VibeOSVerdana"', inputs[: inputs.index("})")])

    def test_framework_alias_does_not_shadow_verdana(self) -> None:
        # patches/frameworks/base 0088: Skia returns the first family with a name, so the
        # AOSP verdana -> sans-serif alias must not exist next to the product "verdana" family.
        alias_json = TREE_ROOT / "frameworks" / "base" / "data" / "fonts" / "alias.json"
        if not alias_json.is_file():
            self.skipTest(f"{alias_json} not in this checkout")
        self.assertNotIn('"name": "verdana"', alias_json.read_text(encoding="utf-8"))

    def test_framework_overlay_font_config_values(self) -> None:
        root = ET.parse(FRAMEWORK_CONFIG).getroot()
        strings = {
            elem.attrib["name"]: (elem.text or "").strip()
            for elem in root.findall("string")
            if "name" in elem.attrib
        }
        arrays = {
            elem.attrib["name"]: [(item.text or "").strip() for item in elem.findall("item")]
            for elem in root.findall("string-array")
            if "name" in elem.attrib
        }

        self.assertEqual(strings.get("config_headlineFontFamily"), "inter")
        self.assertEqual(strings.get("config_headlineFontFamilyMedium"), "inter-medium")
        self.assertEqual(strings.get("config_bodyFontFamily"), "inter")
        self.assertEqual(strings.get("config_bodyFontFamilyMedium"), "inter-medium")
        self.assertEqual(arrays.get("config_defaultGenericFamilies"), ["inter"])

        # Cross-check that every family/alias named by the overlay exists in fonts_customization.xml.
        xml_root = ET.parse(FONTS_XML).getroot()
        named = {e.attrib["name"] for e in xml_root.findall("family")}
        aliases = {e.attrib["name"] for e in xml_root.findall("alias")}
        all_families = named | aliases

        for key in (
            "config_headlineFontFamily",
            "config_headlineFontFamilyMedium",
            "config_bodyFontFamily",
            "config_bodyFontFamilyMedium",
        ):
            self.assertIn(strings[key], all_families, f"{key}={strings[key]!r} missing in fonts_customization.xml")

        # FontManagerShellCommand.java:699-708 requires generic-family targets to be named families.
        for generic in arrays["config_defaultGenericFamilies"]:
            self.assertIn(generic, named, f"config_defaultGenericFamilies item {generic!r} must be a named family")

    def test_vibe_mk_and_vos_wiring(self) -> None:
        vibe_text = VIBE_MK.read_text(encoding="utf-8")
        self.assertIn("$(call inherit-product, vendor/vibeos/ui/fonts/fonts.mk)", vibe_text)

        vos_text = VOS_SCRIPT.read_text(encoding="utf-8")
        self.assertIn("fonts)", vos_text)
        self.assertIn("from fonts.__main__ import main", vos_text)
        self.assertIn('die "fonts fetch failed"', vos_text)


if __name__ == "__main__":
    unittest.main()
