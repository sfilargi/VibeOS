# SPDX-License-Identifier: Apache-2.0
import struct
import unittest
import xml.etree.ElementTree as ET

from vblobs import axml

NO = 0xFFFFFFFF


def _pool(strings: list, utf8: bool) -> bytes:
    data = b""
    offsets = []
    for s in strings:
        offsets.append(len(data))
        if utf8:
            b = s.encode("utf-8")
            assert len(s) < 0x80 and len(b) < 0x80
            data += bytes([len(s), len(b)]) + b + b"\0"
        else:
            data += struct.pack("<H", len(s)) + s.encode("utf-16-le") + b"\0\0"
    data += b"\0" * (-len(data) % 4)
    start = 28 + 4 * len(strings)
    return (struct.pack("<HHIIIIII", 0x0001, 28, start + len(data), len(strings), 0,
                        0x100 if utf8 else 0, start, 0)
            + struct.pack(f"<{len(strings)}I", *offsets) + data)


def encode(events: list, utf8: bool = True) -> bytes:
    """A binary XML file as aapt2 lays it out. events: ("start", name, [(name, raw or None,
    type, data)]), ("text", s), ("end", name), ("ns", prefix, uri)."""
    strings = []

    def idx(s):
        if s is None:
            return NO
        if s not in strings:
            strings.append(s)
        return strings.index(s)

    def node(ctype, ext):
        return struct.pack("<HHIII", ctype, 16, 16 + len(ext), 1, NO) + ext

    chunks = []
    for ev in events:
        if ev[0] == "start":
            attrs = b"".join(struct.pack("<IIIHBBI", NO, idx(n), idx(raw), 8, 0, t, d)
                             for n, raw, t, d in ev[2])
            chunks.append(node(0x0102, struct.pack("<IIHHHHHH", NO, idx(ev[1]), 20, 20,
                                                   len(ev[2]), 0, 0, 0) + attrs))
        elif ev[0] == "end":
            chunks.append(node(0x0103, struct.pack("<II", NO, idx(ev[1]))))
        elif ev[0] == "text":
            chunks.append(node(0x0104, struct.pack("<IHBBI", idx(ev[1]), 8, 0, 0, 0)))
        elif ev[0] == "ns":
            chunks.append(node(0x0100, struct.pack("<II", idx(ev[1]), idx(ev[2]))))
    body = _pool(strings, utf8) + b"".join(chunks)
    return struct.pack("<HHI", 0x0003, 8, 8 + len(body)) + body


def carrier_config_xml(utf8: bool = True) -> bytes:
    return encode([
        ("start", "carrier_config_list", []),
        ("start", "carrier_config", [("mcc", "001", 3, 0), ("mnc", "01", 3, 0)]),
        ("start", "int", [("name", "a_int", 3, 0), ("value", None, 0x10, 0xFFFFFFFE)]),
        ("end", "int"),
        ("start", "boolean", [("name", "b_bool", 3, 0), ("value", None, 0x12, 0xFFFFFFFF)]),
        ("end", "boolean"),
        ("start", "string", [("name", "s_string", 3, 0)]),
        ("text", 'a & <b> "c"'),
        ("end", "string"),
        ("start", "string-array", [("name", "x_string_array", 3, 0), ("num", None, 0x10, 1)]),
        ("start", "item", [("value", "v\t1", 3, 0)]),
        ("end", "item"),
        ("end", "string-array"),
        ("end", "carrier_config"),
        ("end", "carrier_config_list"),
    ], utf8)


class Axml(unittest.TestCase):
    def test_attribute_value_is_xmlblocks(self):
        self.assertEqual(axml.attribute_value("raw", 0x10, 5), "raw")
        self.assertEqual(axml.attribute_value(None, 0x10, 0xFFFFFFFF), "-1")
        self.assertEqual(axml.attribute_value(None, 0x11, 0x1F), "0x1f")
        self.assertEqual(axml.attribute_value(None, 0x12, 0), "false")
        self.assertEqual(axml.attribute_value(None, 0x12, 1), "true")
        self.assertEqual(axml.attribute_value(None, 0x1C, 0xFF00FF00), "#ff00ff00")
        self.assertEqual(axml.attribute_value(None, 0x01, 0x7F010001), "@2130771969")
        self.assertEqual(axml.attribute_value(None, 0x02, 0x01010000), "?16842752")
        for t in (0x00, 0x03, 0x04, 0x05, 0x06):  # null, string without raw, float, dimension, fraction
            with self.assertRaises(axml.AxmlError):
                axml.attribute_value(None, t, 0)

    def test_decode_utf8_and_utf16(self):
        for utf8 in (True, False):
            text = axml.decode(carrier_config_xml(utf8), "from x")
            self.assertIn("<!-- from x -->", text)
            # Text stays exactly the node's text; no whitespace added around it.
            self.assertIn('<string name="s_string">a &amp; &lt;b&gt; "c"</string>', text)
            self.assertIn('<int name="a_int" value="-2" />', text)
            self.assertIn('<item value="v&#9;1" />', text)
            root = ET.fromstring(text.encode())
            cc = root.find("carrier_config")
            self.assertEqual(cc.attrib, {"mcc": "001", "mnc": "01"})
            self.assertEqual(cc.find("string").text, 'a & <b> "c"')
            self.assertEqual(cc.find("boolean").get("value"), "true")
            self.assertEqual(cc.find("string-array/item").get("value"), "v\t1")
            self.assertFalse(axml.has_namespaces(axml.parse(carrier_config_xml(utf8))))

    def test_namespaces_are_kept_and_reported(self):
        data = encode([("ns", "a", "http://x"), ("start", "r", []), ("end", "r")])
        self.assertTrue(axml.has_namespaces(axml.parse(data)))
        self.assertIn('xmlns:a="http://x"', axml.decode(data))

    def test_refuses_bad_input(self):
        with self.assertRaises(axml.AxmlError):
            axml.parse(b"<?xml version")
        good = carrier_config_xml()
        with self.assertRaises(axml.AxmlError):
            axml.parse(good[:-16])  # size field no longer matches
        with self.assertRaises(axml.AxmlError):
            axml.parse(encode([("start", "a", []), ("start", "b", []), ("end", "a"), ("end", "b")]))
        with self.assertRaises(axml.AxmlError):
            axml.parse(encode([("start", "a", [])]))
        with self.assertRaises(axml.AxmlError):
            axml.decode(encode([("start", "a", []), ("text", "\x01"), ("end", "a")]))
        with self.assertRaises(axml.AxmlError):
            axml.decode(carrier_config_xml(), "a -- b")


if __name__ == "__main__":
    unittest.main()
