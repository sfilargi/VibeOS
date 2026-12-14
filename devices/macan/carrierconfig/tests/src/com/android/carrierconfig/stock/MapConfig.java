/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.carrierconfig.stock;

import org.kxml2.io.KXmlParser;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A host stand-in for PersistableBundle: restoreFromXml as XmlUtils.readThisArrayMapXml reads it
 * (frameworks/libs/modules-utils), with PersistableBundle's checks (a value of a type it cannot
 * hold is dropped; a nested map becomes a nested bundle).
 */
final class MapConfig implements Config {
    final Map<String, Object> map = new LinkedHashMap<>();

    static final Config.Factory FACTORY = new Config.Factory() {
        @Override
        public Config create() {
            return new MapConfig();
        }

        @Override
        public Config restoreFromXml(XmlPullParser parser)
                throws IOException, XmlPullParserException {
            return MapConfig.restoreFromXml(parser);
        }

        @Override
        public XmlPullParser newParser() {
            return new KXmlParser();
        }
    };

    @Override
    public boolean isEmpty() {
        return map.isEmpty();
    }

    @Override
    public void putAll(Config other) {
        map.putAll(((MapConfig) other).map);
    }

    @Override
    public boolean containsKey(String key) {
        return map.containsKey(key);
    }

    @Override
    public String[] getStringArray(String key) {
        Object o = map.get(key);
        return o instanceof String[] ? (String[]) o : null;
    }

    @Override
    public int getInt(String key, int defaultValue) {
        Object o = map.get(key);
        return o instanceof Integer ? (Integer) o : defaultValue;
    }

    @Override
    public boolean getBoolean(String key, boolean defaultValue) {
        Object o = map.get(key);
        return o instanceof Boolean ? (Boolean) o : defaultValue;
    }

    @Override
    public void putInt(String key, int value) {
        map.put(key, value);
    }

    @Override
    public void putBoolean(String key, boolean value) {
        map.put(key, value);
    }

    // PersistableBundle.restoreFromXml(TypedXmlPullParser)
    static MapConfig restoreFromXml(XmlPullParser in) throws IOException, XmlPullParserException {
        final int outerDepth = in.getDepth();
        final String startTag = in.getName();
        final String[] tagName = new String[1];
        int event;
        while (((event = in.next()) != XmlPullParser.END_DOCUMENT)
                && (event != XmlPullParser.END_TAG || in.getDepth() < outerDepth)) {
            if (event == XmlPullParser.START_TAG) {
                return fromMap(readThisArrayMapXml(in, startTag, tagName));
            }
        }
        return new MapConfig();
    }

    // The PersistableBundle(ArrayMap, throwException=false) constructor.
    @SuppressWarnings("unchecked")
    private static MapConfig fromMap(Map<String, Object> m) {
        MapConfig c = new MapConfig();
        for (Map.Entry<String, Object> e : m.entrySet()) {
            Object v = e.getValue();
            if (v instanceof Map) {
                c.map.put(e.getKey(), fromMap((Map<String, Object>) v));
            } else if (v == null || v instanceof Integer || v instanceof Long
                    || v instanceof Double || v instanceof String || v instanceof int[]
                    || v instanceof long[] || v instanceof double[] || v instanceof String[]
                    || v instanceof MapConfig || v instanceof Boolean
                    || v instanceof boolean[] || v instanceof byte[]) {
                c.map.put(e.getKey(), v);
            }  // else: dropped (Slog.wtf on Android)
        }
        return c;
    }

    private static Map<String, Object> readThisArrayMapXml(XmlPullParser parser, String endTag,
            String[] name) throws IOException, XmlPullParserException {
        Map<String, Object> map = new LinkedHashMap<>();
        int eventType = parser.getEventType();
        do {
            if (eventType == XmlPullParser.START_TAG) {
                Object val = readThisValueXml(parser, name);
                map.put(name[0], val);
            } else if (eventType == XmlPullParser.END_TAG) {
                if (parser.getName().equals(endTag)) {
                    return map;
                }
                throw new XmlPullParserException(
                        "Expected " + endTag + " end tag at: " + parser.getName());
            }
            eventType = parser.next();
        } while (eventType != XmlPullParser.END_DOCUMENT);
        throw new XmlPullParserException("Document ended before " + endTag + " end tag");
    }

    private static List<Object> readThisListXml(XmlPullParser parser, String endTag,
            String[] name) throws IOException, XmlPullParserException {
        List<Object> list = new ArrayList<>();
        int eventType = parser.getEventType();
        do {
            if (eventType == XmlPullParser.START_TAG) {
                list.add(readThisValueXml(parser, name));
            } else if (eventType == XmlPullParser.END_TAG) {
                if (parser.getName().equals(endTag)) {
                    return list;
                }
                throw new XmlPullParserException(
                        "Expected " + endTag + " end tag at: " + parser.getName());
            }
            eventType = parser.next();
        } while (eventType != XmlPullParser.END_DOCUMENT);
        throw new XmlPullParserException("Document ended before " + endTag + " end tag");
    }

    private static Object readThisValueXml(XmlPullParser parser, String[] name)
            throws IOException, XmlPullParserException {
        final String valueName = parser.getAttributeValue(null, "name");
        final String tagName = parser.getName();
        Object res;
        if (tagName.equals("null")) {
            res = null;
        } else if (tagName.equals("string")) {
            final StringBuilder value = new StringBuilder();
            int eventType;
            while ((eventType = parser.next()) != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.END_TAG) {
                    if (parser.getName().equals("string")) {
                        name[0] = valueName;
                        return value.toString();
                    }
                    throw new XmlPullParserException(
                            "Unexpected end tag in <string>: " + parser.getName());
                } else if (eventType == XmlPullParser.TEXT) {
                    value.append(parser.getText());
                } else if (eventType == XmlPullParser.START_TAG) {
                    throw new XmlPullParserException(
                            "Unexpected start tag in <string>: " + parser.getName());
                }
            }
            throw new XmlPullParserException("Unexpected end of document in <string>");
        } else if ((res = readThisPrimitiveValueXml(parser, tagName)) != null) {
            // read below to the end tag
        } else if (tagName.equals("int-array") || tagName.equals("long-array")
                || tagName.equals("double-array") || tagName.equals("string-array")
                || tagName.equals("boolean-array")) {
            res = readThisArrayXml(parser, tagName);
            name[0] = valueName;
            return res;
        } else if (tagName.equals("map")) {
            parser.next();
            res = readThisArrayMapXml(parser, "map", name);
            name[0] = valueName;
            return res;
        } else if (tagName.equals("list") || tagName.equals("set")) {
            parser.next();
            res = readThisListXml(parser, tagName, name);  // not a bundle type: dropped
            name[0] = valueName;
            return res;
        } else if (tagName.equals("pbundle_as_map")) {
            res = restoreFromXml(parser);
            name[0] = valueName;
            return res;
        } else {
            // byte-array is not in the data; the rest are unknown tags.
            throw new XmlPullParserException("Unknown tag=" + tagName);
        }

        int eventType;
        while ((eventType = parser.next()) != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.END_TAG) {
                if (parser.getName().equals(tagName)) {
                    name[0] = valueName;
                    return res;
                }
                throw new XmlPullParserException(
                        "Unexpected end tag in <" + tagName + ">: " + parser.getName());
            } else if (eventType == XmlPullParser.TEXT) {
                throw new XmlPullParserException(
                        "Unexpected text in <" + tagName + ">: " + parser.getName());
            } else if (eventType == XmlPullParser.START_TAG) {
                throw new XmlPullParserException(
                        "Unexpected start tag in <" + tagName + ">: " + parser.getName());
            }
        }
        throw new XmlPullParserException("Unexpected end of document in <" + tagName + ">");
    }

    private static Object readThisPrimitiveValueXml(XmlPullParser parser, String tagName)
            throws XmlPullParserException {
        switch (tagName) {
            case "int":
                return parseInt(attribute(parser, "value"));
            case "long":
                return parseLong(attribute(parser, "value"));
            case "float":
                try {
                    return Float.parseFloat(attribute(parser, "value"));
                } catch (NumberFormatException e) {
                    throw new XmlPullParserException("Invalid attribute value");
                }
            case "double":
                return parseDouble(attribute(parser, "value"));
            case "boolean":
                return parseBoolean(attribute(parser, "value"));
            default:
                return null;
        }
    }

    // readThis{Int,Long,Double,String,Boolean}ArrayXml
    private static Object readThisArrayXml(XmlPullParser parser, String endTag)
            throws IOException, XmlPullParserException {
        int num = parseInt(attribute(parser, "num"));
        parser.next();
        Object array;
        switch (endTag) {
            case "int-array": array = new int[num]; break;
            case "long-array": array = new long[num]; break;
            case "double-array": array = new double[num]; break;
            case "string-array": array = new String[num]; break;
            default: array = new boolean[num]; break;
        }
        int i = 0;
        int eventType = parser.getEventType();
        do {
            if (eventType == XmlPullParser.START_TAG) {
                if (!parser.getName().equals("item")) {
                    throw new XmlPullParserException("Expected item tag at: " + parser.getName());
                }
                switch (endTag) {
                    case "int-array":
                        ((int[]) array)[i] = parseInt(attribute(parser, "value"));
                        break;
                    case "long-array":
                        ((long[]) array)[i] = parseLong(attribute(parser, "value"));
                        break;
                    case "double-array":
                        ((double[]) array)[i] = parseDouble(attribute(parser, "value"));
                        break;
                    case "string-array":
                        ((String[]) array)[i] = parser.getAttributeValue(null, "value");
                        break;
                    default:
                        ((boolean[]) array)[i] = parseBoolean(attribute(parser, "value"));
                        break;
                }
            } else if (eventType == XmlPullParser.END_TAG) {
                if (parser.getName().equals(endTag)) {
                    return array;
                } else if (parser.getName().equals("item")) {
                    i++;
                } else {
                    throw new XmlPullParserException(
                            "Expected " + endTag + " end tag at: " + parser.getName());
                }
            }
            eventType = parser.next();
        } while (eventType != XmlPullParser.END_DOCUMENT);
        throw new XmlPullParserException("Document ended before " + endTag + " end tag");
    }

    // ForcedTypedXmlPullParser
    private static String attribute(XmlPullParser parser, String name)
            throws XmlPullParserException {
        for (int i = 0; i < parser.getAttributeCount(); i++) {
            if (name.equals(parser.getAttributeName(i))) {
                return parser.getAttributeValue(i);
            }
        }
        throw new XmlPullParserException("Missing attribute " + name);
    }

    private static int parseInt(String v) throws XmlPullParserException {
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            throw new XmlPullParserException("Invalid attribute: " + v);
        }
    }

    private static long parseLong(String v) throws XmlPullParserException {
        try {
            return Long.parseLong(v);
        } catch (NumberFormatException e) {
            throw new XmlPullParserException("Invalid attribute: " + v);
        }
    }

    private static double parseDouble(String v) throws XmlPullParserException {
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            throw new XmlPullParserException("Invalid attribute: " + v);
        }
    }

    private static boolean parseBoolean(String v) throws XmlPullParserException {
        if ("true".equalsIgnoreCase(v)) {
            return true;
        } else if ("false".equalsIgnoreCase(v)) {
            return false;
        }
        throw new XmlPullParserException("Invalid attribute: " + v);
    }
}
