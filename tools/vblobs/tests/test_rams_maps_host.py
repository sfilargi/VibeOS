# SPDX-License-Identifier: Apache-2.0
"""Host tests for RamsMaps (vendor/vibeos/apps/Maps) and ./vos maps pack builder."""
import os
import struct
import subprocess
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
TOP = os.path.abspath(os.path.join(HERE, "../../../../.."))
TOOLS_DIR = os.path.abspath(os.path.join(HERE, "../.."))
MAPS_DIR = os.path.join(TOP, "vendor/vibeos/apps/Maps")
MAPS_TOOLS_DIR = os.path.join(TOP, "vendor/vibeos/tools/maps")
RUN = os.path.join(MAPS_DIR, "tests/run.sh")
JAVA = os.path.join(TOP, "prebuilts/jdk/jdk21/linux-x86/bin/java")
KOTLINC_JAR = os.path.join(TOP, "external/kotlinc/lib/kotlin-compiler.jar")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


def _pb_varint(v: int) -> bytes:
    out = bytearray()
    while v >= 0x80:
        out.append((v & 0x7F) | 0x80)
        v >>= 7
    out.append(v)
    return bytes(out)


def _pb_zigzag(v: int) -> int:
    return (v << 1) ^ (v >> 63) if v < 0 else (v << 1)


def _pb_field_bytes(field: int, payload: bytes) -> bytes:
    return _pb_varint((field << 3) | 2) + _pb_varint(len(payload)) + payload


def _pb_field_varint(field: int, val: int) -> bytes:
    return _pb_varint((field << 3) | 0) + _pb_varint(val)


def _write_synthetic_osm_pbf(path: str) -> None:
    """Create a tiny valid OSM PBF in San Francisco with streets, water, rail, and places."""
    strings = [
        "", "highway", "primary", "secondary", "name",
        "Market Street", "Polk Street", "Valencia Street",
        "waterway", "canal", "Mission Creek",
        "place", "city", "San Francisco",
        "railway", "light_rail", "Muni Metro",
        "amenity", "library", "Civic Center Library",
    ]
    sid = {s: i for i, s in enumerate(strings)}

    str_tbl = b"".join(_pb_field_bytes(1, s.encode("utf-8")) for s in strings)

    # Nodes around San Francisco (37.770..37.776, -122.422..-122.414)
    nodes = [
        (1, 37.7700, -122.4200, []),
        (2, 37.7720, -122.4200, []),
        (3, 37.7740, -122.4200, []),
        (4, 37.7740, -122.4160, [("amenity", "library"), ("name", "Civic Center Library")]),
        (5, 37.7700, -122.4140, []),
        (6, 37.7720, -122.4140, []),
        (7, 37.7760, -122.4220, []),
        (8, 37.7760, -122.4120, []),
        (9, 37.7749, -122.4194, [("place", "city"), ("name", "San Francisco")]),
        (10, 37.7701, -122.4199, []),
        (11, 37.7741, -122.4161, []),
    ]

    # DenseNodes
    ids_b, lats_b, lons_b, kvs_b = bytearray(), bytearray(), bytearray(), bytearray()
    prev_id = prev_lat = prev_lon = 0
    for nid, lat, lon, tags in nodes:
        la = int(round(lat * 1e7))
        lo = int(round(lon * 1e7))
        ids_b += _pb_varint(_pb_zigzag(nid - prev_id))
        lats_b += _pb_varint(_pb_zigzag(la - prev_lat))
        lons_b += _pb_varint(_pb_zigzag(lo - prev_lon))
        prev_id, prev_lat, prev_lon = nid, la, lo
        for k, v in tags:
            kvs_b += _pb_varint(sid[k]) + _pb_varint(sid[v])
        kvs_b += _pb_varint(0)

    dense = (
        _pb_field_bytes(1, bytes(ids_b))
        + _pb_field_bytes(8, bytes(lats_b))
        + _pb_field_bytes(9, bytes(lons_b))
        + _pb_field_bytes(10, bytes(kvs_b))
    )
    node_group = _pb_field_bytes(2, dense)

    def mk_way(wid: int, nids: list[int], tags: list[tuple[str, str]]) -> bytes:
        ks = b"".join(_pb_varint(sid[k]) for k, _ in tags)
        vs = b"".join(_pb_varint(sid[v]) for _, v in tags)
        refs = bytearray()
        prev = 0
        for nid in nids:
            refs += _pb_varint(_pb_zigzag(nid - prev))
            prev = nid
        return (
            _pb_field_varint(1, wid)
            + _pb_field_bytes(2, ks)
            + _pb_field_bytes(3, vs)
            + _pb_field_bytes(8, bytes(refs))
        )

    ways_group = (
        _pb_field_bytes(3, mk_way(101, [1, 2, 3], [("highway", "primary"), ("name", "Market Street")]))
        + _pb_field_bytes(3, mk_way(102, [3, 4], [("highway", "primary"), ("name", "Polk Street")]))
        + _pb_field_bytes(3, mk_way(103, [1, 5, 6, 4], [("highway", "secondary"), ("name", "Valencia Street")]))
        + _pb_field_bytes(3, mk_way(104, [7, 8], [("waterway", "canal"), ("name", "Mission Creek")]))
        + _pb_field_bytes(3, mk_way(105, [10, 11], [("railway", "light_rail"), ("name", "Muni Metro")]))
    )

    prim_block = (
        _pb_field_bytes(1, str_tbl)
        + _pb_field_bytes(2, node_group)
        + _pb_field_bytes(2, ways_group)
    )
    zdata = zlib.compress(prim_block)
    blob = _pb_field_varint(2, len(prim_block)) + _pb_field_bytes(3, zdata)
    header = _pb_field_bytes(1, b"OSMData") + _pb_field_varint(3, len(blob))
    with open(path, "wb") as f:
        f.write(struct.pack(">I", len(header)))
        f.write(header)
        f.write(blob)


class RamsMapsHostTests(unittest.TestCase):
    @unittest.skipUnless(
        os.path.exists(JAVA) and os.path.exists(KOTLINC_JAR) and os.path.exists(RUN),
        "needs the source tree's JDK and kotlinc",
    )
    def test_jvm_geodesy_pmtiles_router_and_privacy_junit(self):
        r = subprocess.run(["bash", RUN], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("OK (", r.stdout)

    def test_zero_material_or_google_or_telemetry_deps(self):
        forbidden = (
            "androidx.compose.material",
            "com.google.android.material",
            "Theme.Material",
            "com.google.android.gms",
            "FusedLocationProvider",
            "mapbox.maps",
        )
        for root, _, files in os.walk(MAPS_DIR):
            for name in files:
                if not name.endswith((".kt", ".bp", ".xml")):
                    continue
                path = os.path.join(root, name)
                with open(path, encoding="utf-8") as f:
                    text = f.read()
                for token in forbidden:
                    self.assertNotIn(token, text, f"Forbidden token {token!r} in {path}")

    def test_android_bp_and_manifest_privacy_invariants(self):
        with open(os.path.join(MAPS_DIR, "Android.bp"), encoding="utf-8") as f:
            bp = f.read()
        for expected in (
            'name: "RamsMapsLib"',
            'name: "RamsMaps"',
            'defaults: ["RamsCompose-defaults"]',
            'sdk_version: "current"',
            'min_sdk_version: "35"',
            'certificate: "platform"',
            "product_specific: true",
        ):
            self.assertIn(expected, bp)

        root = ET.parse(os.path.join(MAPS_DIR, "AndroidManifest.xml")).getroot()
        self.assertEqual(root.attrib.get("package"), "org.vibeos.maps")

        perms = {p.attrib.get(f"{ANDROID_NS}name") for p in root.findall("uses-permission")}
        # Never background location or boot polling
        for forbidden_perm in (
            "android.permission.ACCESS_BACKGROUND_LOCATION",
            "android.permission.RECEIVE_BOOT_COMPLETED",
            "android.permission.SCHEDULE_EXACT_ALARM",
        ):
            self.assertNotIn(forbidden_perm, perms)

        app = root.find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}theme"), "@style/Theme.VibeOS")
        self.assertEqual(app.attrib.get(f"{ANDROID_NS}forceDarkAllowed"), "false")
        # Zero background services or receivers
        self.assertEqual(app.findall("service"), [])
        self.assertEqual(app.findall("receiver"), [])

        acts = app.findall("activity")
        self.assertEqual(len(acts), 1)
        act = acts[0]
        self.assertEqual(act.attrib.get(f"{ANDROID_NS}name"), ".MapsActivity")
        has_launcher = False
        has_geo = False
        for flt in act.findall("intent-filter"):
            actions = {a.attrib.get(f"{ANDROID_NS}name") for a in flt.findall("action")}
            cats = {c.attrib.get(f"{ANDROID_NS}name") for c in flt.findall("category")}
            schemes = {d.attrib.get(f"{ANDROID_NS}scheme") for d in flt.findall("data")}
            if "android.intent.action.MAIN" in actions and "android.intent.category.LAUNCHER" in cats:
                has_launcher = True
            if "android.intent.action.VIEW" in actions and "geo" in schemes:
                has_geo = True
        self.assertTrue(has_launcher)
        self.assertTrue(has_geo)

        # Must not hijack generic application/zip or application/octet-stream VIEW intents.
        all_mimes = {
            d.attrib.get(f"{ANDROID_NS}mimeType")
            for flt in act.findall("intent-filter")
            for d in flt.findall("data")
        }
        self.assertNotIn("application/zip", all_mimes)
        self.assertNotIn("application/octet-stream", all_mimes)
        self.assertIn("application/vnd.vibeos.map-pack", all_mimes)

    def test_no_stale_fts5_references_and_cli_arg_bounds(self):
        for base in (MAPS_DIR, MAPS_TOOLS_DIR):
            for root, _, files in os.walk(base):
                for name in files:
                    if not name.endswith((".kt", ".bp", ".py", ".cpp")):
                        continue
                    path = os.path.join(root, name)
                    with open(path, encoding="utf-8") as f:
                        text = f.read()
                    self.assertNotIn("FTS5", text, f"Stale FTS5 reference in {path}")
                    self.assertNotIn("fts5", text, f"Stale fts5 reference in {path}")

        if TOOLS_DIR not in sys.path:
            sys.path.insert(0, TOOLS_DIR)
        from maps import __main__ as maps_tool

        for bad_argv in (
            ["build", "california", "--pbf"],
            ["build", "california", "--out-dir"],
            ["build", "california", "--zooms"],
            ["build", "california", "--threads"],
            ["build", "california", "--threads", "0"],
            ["verify", "california", "--out-dir"],
        ):
            with self.assertRaises(SystemExit):
                maps_tool.main(bad_argv)

    def test_robotests_configured_for_rng_sdk36_and_docs(self):
        with open(os.path.join(MAPS_DIR, "robotests/config/robolectric.properties"), encoding="utf-8") as f:
            props = f.read()
        self.assertIn("sdk=36", props)
        self.assertIn("graphicsMode=NATIVE", props)
        self.assertTrue(os.path.isfile(os.path.join(MAPS_DIR, "README.md")))
        self.assertTrue(os.access(os.path.join(MAPS_DIR, "tests/run.sh"), os.X_OK))
        self.assertTrue(os.access(os.path.join(MAPS_DIR, "robotests/run.sh"), os.X_OK))

    def test_pack_builder_end_to_end_synthetic_osm_pbf(self):
        if TOOLS_DIR not in sys.path:
            sys.path.insert(0, TOOLS_DIR)
        from maps import __main__ as maps_tool

        regions = maps_tool.load_regions()
        self.assertIn("california", regions)

        with tempfile.TemporaryDirectory(prefix="vibeos-maps-test-") as tmp:
            pbf = os.path.join(tmp, "mini.osm.pbf")
            out_dir = os.path.join(tmp, "out")
            _write_synthetic_osm_pbf(pbf)

            reg = {
                "id": "mini-sf",
                "name": "Mini SF",
                "country": "United States",
                "source_url": "synthetic://mini-sf",
                "bbox": [-122.43, 37.76, -122.41, 37.78],
                "center": [-122.4194, 37.7749],
                "center_zoom": 14,
                "verify_queries": ["Market Street", "San Francisco", "Civic Center"],
                "verify_route": {
                    "from_lat": 37.7700,
                    "from_lon": -122.4200,
                    "to_lat": 37.7740,
                    "to_lon": -122.4160,
                },
            }
            vmap = maps_tool.build_pack(
                "mini-sf",
                pbf_override=pbf,
                out_dir=out_dir,
                zooms="12,14",
                threads=2,
                region_override=reg,
            )
            self.assertTrue(os.path.isfile(vmap))
            res = maps_tool.verify_pack("mini-sf", out_dir=out_dir, region_override=reg)
            self.assertGreater(res["tiles"], 0)
            self.assertGreaterEqual(res["places"], 4)
            self.assertIn("foot", res["routes"])
            self.assertIn("bicycle", res["routes"])
            self.assertIn("car", res["routes"])
            self.assertIn("transit", res["routes"])

            top_notice = open(os.path.join(out_dir, "NOTICE.txt"), encoding="utf-8").read()
            self.assertIn("Contains information from OpenStreetMap", top_notice)
            self.assertIn("Derivative Database", top_notice)
            self.assertIn("https://github.com/sfilargi/VibeOS", top_notice)
            self.assertIn("tools/maps/builder.cpp", top_notice)
            self.assertEqual(
                maps_tool._dated_source_filename(
                    "https://download.geofabrik.de/north-america/us/california-latest.osm.pbf",
                    "2026-12-15",
                ),
                "california-261215.osm.pbf",
            )

    def test_odbl_attribution_and_notice_ui_wired(self):
        canvas_kt = open(os.path.join(MAPS_DIR, "src/org/vibeos/maps/MapCanvas.kt"), encoding="utf-8").read()
        self.assertIn("© OpenStreetMap", canvas_kt)
        self.assertIn("drawMapAttribution", canvas_kt)

        offline_kt = open(os.path.join(MAPS_DIR, "src/org/vibeos/maps/OfflineMapsScreen.kt"), encoding="utf-8").read()
        self.assertIn("noticeText", offline_kt)
        self.assertIn("https://www.openstreetmap.org/copyright", offline_kt)
        self.assertIn("https://opendatacommons.org/licenses/odbl/1-0/", offline_kt)
        self.assertIn("Derivative Databases", offline_kt)
        self.assertIn("https://github.com/sfilargi/VibeOS", offline_kt)
