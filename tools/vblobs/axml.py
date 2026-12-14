# SPDX-License-Identifier: Apache-2.0
"""axml: Android binary XML (the res/xml files aapt2 compiles into an APK), to text.

Decodes the chunk format of frameworks/base/libs/androidfw (ResourceTypes.h:
ResStringPool, ResXMLTree_node and its extensions) and writes text XML that a
pull parser reads back as the same events and values the platform's XmlBlock
parser gives for the binary file:

- attribute values are what XmlBlock.Parser.getAttributeValue returns: the raw
  string when the attribute has one, else TypedValue.coerceToString of the typed
  value (decimal ints, 0x hex ints, true/false, #colours, @ and ? references);
- text is the string of each CDATA node, unchanged (aapt2 drops whitespace-only
  text, so the binary file has none between elements);
- no whitespace is added inside an element that has text, so the value readers
  (XmlUtils: <string>, <int>, ...) see exactly the stock text events.

Types that need float formatting (float, dimension, fraction) or an attribute
with neither a raw string nor a typed value are refused: XmlBlock would return
null or a Java float string, which text XML cannot carry faithfully.
"""

import struct

RES_STRING_POOL_TYPE = 0x0001
RES_XML_TYPE = 0x0003
RES_XML_START_NAMESPACE_TYPE = 0x0100
RES_XML_END_NAMESPACE_TYPE = 0x0101
RES_XML_START_ELEMENT_TYPE = 0x0102
RES_XML_END_ELEMENT_TYPE = 0x0103
RES_XML_CDATA_TYPE = 0x0104
RES_XML_RESOURCE_MAP_TYPE = 0x0180

UTF8_FLAG = 0x100
NO_INDEX = 0xFFFFFFFF

TYPE_NULL = 0x00
TYPE_REFERENCE = 0x01
TYPE_ATTRIBUTE = 0x02
TYPE_STRING = 0x03
TYPE_INT_DEC = 0x10
TYPE_INT_HEX = 0x11
TYPE_INT_BOOLEAN = 0x12
TYPE_FIRST_COLOR_INT = 0x1C
TYPE_LAST_COLOR_INT = 0x1F
TYPE_LAST_INT = 0x1F


class AxmlError(ValueError):
    pass


class Element:
    def __init__(self, ns, name, attrs, nsdecls):
        self.ns = ns            # namespace uri or None
        self.name = name
        self.attrs = attrs      # [(ns uri or None, name, value)]
        self.nsdecls = nsdecls  # [(prefix, uri)] declared on this element
        self.children = []      # Element or str (text)


def _string_pool(data: bytes, off: int) -> list:
    _, hsize, size = struct.unpack_from("<HHI", data, off)
    count, _styles, flags, strings_start, _ = struct.unpack_from("<IIIII", data, off + 8)
    offsets = struct.unpack_from(f"<{count}I", data, off + hsize)
    base = off + strings_start
    out = []
    for o in offsets:
        p = base + o
        if flags & UTF8_FLAG:
            # u16 length (1 or 2 bytes), then the UTF-8 byte length (1 or 2 bytes)
            n = data[p]
            p += 2 if n & 0x80 else 1
            n = data[p]
            if n & 0x80:
                n = ((n & 0x7F) << 8) | data[p + 1]
                p += 2
            else:
                p += 1
            out.append(data[p:p + n].decode("utf-8"))
        else:
            (n,) = struct.unpack_from("<H", data, p)
            p += 2
            if n & 0x8000:
                (lo,) = struct.unpack_from("<H", data, p)
                n = ((n & 0x7FFF) << 16) | lo
                p += 2
            out.append(data[p:p + 2 * n].decode("utf-16-le"))
    if off + size > len(data):
        raise AxmlError("string pool runs past the end of the file")
    return out


def _signed(v: int) -> int:
    return v - (1 << 32) if v & 0x80000000 else v


def attribute_value(raw: str | None, dtype: int, value: int) -> str:
    """XmlBlock.Parser.getAttributeValue for one attribute."""
    if raw is not None:
        return raw
    if dtype == TYPE_REFERENCE:
        return "@" + str(_signed(value))
    if dtype == TYPE_ATTRIBUTE:
        return "?" + str(_signed(value))
    if dtype == TYPE_INT_HEX:
        return "0x%x" % (value & 0xFFFFFFFF)
    if dtype == TYPE_INT_BOOLEAN:
        return "true" if value != 0 else "false"
    if TYPE_FIRST_COLOR_INT <= dtype <= TYPE_LAST_COLOR_INT:
        return "#%x" % (value & 0xFFFFFFFF)
    if TYPE_INT_DEC <= dtype <= TYPE_LAST_INT:
        return str(_signed(value))
    raise AxmlError(f"attribute without a raw string has value type 0x{dtype:02x}")


def parse(data: bytes) -> Element:
    """The root element of a binary XML file."""
    if len(data) < 8:
        raise AxmlError("too short")
    ctype, hsize, size = struct.unpack_from("<HHI", data, 0)
    if ctype != RES_XML_TYPE or size != len(data):
        raise AxmlError("not a binary XML file")
    strings = None
    off = hsize
    stack = [Element(None, "#document", [], [])]
    pending_ns = []

    def s(i):
        if i == NO_INDEX:
            return None
        if strings is None or i >= len(strings):
            raise AxmlError(f"string index {i} out of range")
        return strings[i]

    while off < size:
        ctype, chsize, csize = struct.unpack_from("<HHI", data, off)
        if csize < 8 or off + csize > size:
            raise AxmlError(f"bad chunk at {off}")
        ext = off + chsize
        if ctype == RES_STRING_POOL_TYPE:
            strings = _string_pool(data, off)
        elif ctype == RES_XML_RESOURCE_MAP_TYPE:
            pass
        elif ctype == RES_XML_START_NAMESPACE_TYPE:
            prefix, uri = struct.unpack_from("<II", data, ext)
            pending_ns.append((s(prefix), s(uri)))
        elif ctype == RES_XML_END_NAMESPACE_TYPE:
            pass
        elif ctype == RES_XML_START_ELEMENT_TYPE:
            ns, name, astart, asize, acount = struct.unpack_from("<IIHHH", data, ext)
            attrs = []
            for i in range(acount):
                a = ext + astart + i * asize
                ans, aname, araw, _vsize, _res0, dtype, dval = struct.unpack_from("<IIIHBBI", data, a)
                if aname == NO_INDEX:
                    raise AxmlError("attribute without a name")
                attrs.append((s(ans), s(aname), attribute_value(s(araw), dtype, dval)))
            el = Element(s(ns), s(name), attrs, pending_ns)
            pending_ns = []
            stack[-1].children.append(el)
            stack.append(el)
        elif ctype == RES_XML_END_ELEMENT_TYPE:
            ns, name = struct.unpack_from("<II", data, ext)
            if len(stack) < 2 or stack[-1].name != s(name):
                raise AxmlError(f"unbalanced end tag {s(name)}")
            stack.pop()
        elif ctype == RES_XML_CDATA_TYPE:
            (idx,) = struct.unpack_from("<I", data, ext)
            text = s(idx)
            if text is not None:
                stack[-1].children.append(text)
        else:
            raise AxmlError(f"unknown chunk type 0x{ctype:04x} at {off}")
        off += csize
    if len(stack) != 1:
        raise AxmlError("unclosed elements at the end")
    roots = [c for c in stack[0].children if isinstance(c, Element)]
    if len(roots) != 1:
        raise AxmlError(f"{len(roots)} root elements")
    return roots[0]


def _check_chars(s: str) -> str:
    for ch in s:
        o = ord(ch)
        if (o < 0x20 and ch not in "\t\n\r") or 0xD800 <= o <= 0xDFFF or o in (0xFFFE, 0xFFFF):
            raise AxmlError(f"character U+{o:04X} cannot be written in XML 1.0")
    return s


def escape_attr(s: str) -> str:
    return (_check_chars(s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace('"', "&quot;").replace("\t", "&#9;").replace("\n", "&#10;").replace("\r", "&#13;"))


def escape_text(s: str) -> str:
    return _check_chars(s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\r", "&#13;")


def _qname(ns: str | None, name: str, prefixes: dict) -> str:
    if ns is None:
        return name
    if ns not in prefixes:
        raise AxmlError(f"namespace {ns} has no prefix")
    return f"{prefixes[ns]}:{name}"


def _write(el: Element, out: list, depth: int, prefixes: dict, pretty: bool) -> None:
    prefixes = dict(prefixes)
    for prefix, uri in el.nsdecls:
        prefixes[uri] = prefix
    tag = _qname(el.ns, el.name, prefixes)
    parts = [tag]
    parts += [f'xmlns:{p}="{escape_attr(u)}"' for p, u in el.nsdecls]
    parts += [f'{_qname(ns, n, prefixes)}="{escape_attr(v)}"' for ns, n, v in el.attrs]
    if not el.children:
        out.append(f"<{' '.join(parts)} />")
        return
    out.append(f"<{' '.join(parts)}>")
    # Whitespace may only go between the children of an element that has no text.
    inner_pretty = pretty and not any(isinstance(c, str) for c in el.children)
    for c in el.children:
        if inner_pretty:
            out.append("\n" + "    " * (depth + 1))
        if isinstance(c, str):
            out.append(escape_text(c))
        else:
            _write(c, out, depth + 1, prefixes, inner_pretty)
    if inner_pretty:
        out.append("\n" + "    " * depth)
    out.append(f"</{tag}>")


def to_xml(root: Element, comment: str = "") -> str:
    out = ['<?xml version="1.0" encoding="utf-8"?>\n']
    if comment:
        if "--" in comment:
            raise AxmlError("comment contains --")
        out.append(f"<!-- {comment} -->\n")
    _write(root, out, 0, {}, True)
    out.append("\n")
    return "".join(out)


def decode(data: bytes, comment: str = "") -> str:
    """Binary XML bytes -> text XML."""
    return to_xml(parse(data), comment)


def has_namespaces(el: Element) -> bool:
    if el.ns is not None or el.nsdecls or any(ns is not None for ns, _, _ in el.attrs):
        return True
    return any(has_namespaces(c) for c in el.children if isinstance(c, Element))
