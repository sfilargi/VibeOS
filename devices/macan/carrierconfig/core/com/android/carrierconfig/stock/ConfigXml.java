/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.carrierconfig.stock;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.util.Arrays;
import java.util.regex.Pattern;

/**
 * Stock's {@code DefaultCarrierConfigService.readConfigFromXml} and {@code checkFilters}, with
 * the {@code OplusCarrierConfigService.oemCheck*} helpers they call. A null SIM means "no
 * identity": the SIM filters pass and every matching block is taken.
 */
final class ConfigXml {
    private ConfigXml() {}

    static Config read(XmlPullParser parser, SimIdentity id, Config.Factory factory,
            StockProps props) throws IOException, XmlPullParserException {
        Config config = factory.create();
        if (parser == null) {
            return config;
        }
        while (true) {
            int event = parser.next();
            if (event == XmlPullParser.END_DOCUMENT) {
                break;
            }
            if (event == XmlPullParser.START_TAG && "carrier_config".equals(parser.getName())
                    && checkFilters(parser, id, props)) {
                Config fragment = factory.restoreFromXml(parser);
                if (id != null && mccmncMatch(fragment, id)
                        && fragment.getStringArray("mcc") == null) {
                    config.putAll(fragment);
                } else if (id != null && mccMatch(fragment, id)) {
                    config.putAll(fragment);
                } else if (id == null) {
                    config.putAll(fragment);
                }
            }
        }
        return config;
    }

    static boolean checkFilters(XmlPullParser parser, SimIdentity id, StockProps props) {
        for (int i = 0; i < parser.getAttributeCount(); i++) {
            String name = parser.getAttributeName(i);
            String value = parser.getAttributeValue(i);
            boolean ok = true;
            switch (name) {
                case "device":
                    ok = value.equalsIgnoreCase(StockProps.DEVICE);
                    break;
                case "vendorSku":
                    ok = value.equalsIgnoreCase(props.vendorSku);
                    break;
                case "hardwareSku":
                    ok = value.equalsIgnoreCase(props.hardwareSku);
                    break;
                case "cid":
                    if (id != null && Integer.parseInt(value) != id.carrierId
                            && Integer.parseInt(value) != id.specificCarrierId) {
                        ok = false;
                    }
                    break;
                case "mcc":
                    if (id != null && !value.equals(id.mcc)) {
                        ok = false;
                    }
                    break;
                case "mnc":
                    if (id != null && !value.equals(id.mnc)) {
                        ok = false;
                    }
                    break;
                case "sku":
                    ok = value.equalsIgnoreCase(StockProps.SKU_FILTER);
                    break;
                case "spn":
                    if (id != null && !matchOnSp(value, id)) {
                        ok = false;
                    }
                    break;
                case "gid1":
                    if (id != null && !prefixListMatch(value, id.gid1)) {
                        ok = false;
                    }
                    break;
                case "gid2":
                    if (id != null && !value.equalsIgnoreCase(id.gid2)) {
                        ok = false;
                    }
                    break;
                case "imsi":
                    if (id != null && !matchOnImsi(value, id)) {
                        ok = false;
                    }
                    break;
                case "name":
                    break;
                case "board":
                    ok = value.equalsIgnoreCase(StockProps.BOARD);
                    break;
                case "iccid":
                    if (id != null && !prefixListMatch(value, id.iccid)) {
                        ok = false;
                    }
                    break;
                default:
                    ok = oemCheckFilters(name, value);
                    break;
            }
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    /** OplusCarrierConfigService.oemCheckFilters. */
    static boolean oemCheckFilters(String name, String value) {
        switch (name) {
            case "oplusOperator": {
                String prop = StockProps.CONFIG_FOR_OPERATOR;
                return ("null".equalsIgnoreCase(value) && isEmpty(prop))
                        || value.equalsIgnoreCase(prop);
            }
            case "oplus5gPrefDefault":
            case "oplus4gPrefDefault":
            case "operator":
            case "oplus5gSupportRegion":
                return true;
            case "oplusRegion":
                return !isEmpty(value) && value.indexOf(StockProps.REGIONMARK + "-") != -1;
            default:
                return false;
        }
    }

    static boolean matchOnSp(String value, SimIdentity id) {
        if ("null".equalsIgnoreCase(value)) {
            return isEmpty(id.spn);
        }
        return id.spn != null
                && Pattern.compile(value, Pattern.CASE_INSENSITIVE).matcher(id.spn).matches();
    }

    static boolean matchOnImsi(String value, SimIdentity id) {
        if (id.imsi == null || isEmpty(value)) {
            return false;
        }
        return Pattern.compile("^" + value, Pattern.CASE_INSENSITIVE).matcher(id.imsi).find();
    }

    /** oemCheckGid1Match and matchOnIccid: "null" for empty, else comma-separated prefixes. */
    static boolean prefixListMatch(String value, String simValue) {
        if ("null".equalsIgnoreCase(value)) {
            return isEmpty(simValue);
        }
        if (simValue != null) {
            for (String prefix : value.split(",")) {
                if (simValue.startsWith(prefix)) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean mccmncMatch(Config fragment, SimIdentity id) {
        String[] list = fragment.getStringArray("mccmnc");
        String mccmnc = id.mccmnc();
        if (list != null) {
            return !isEmpty(mccmnc) && Arrays.asList(list).contains(mccmnc);
        }
        return true;
    }

    static boolean mccMatch(Config fragment, SimIdentity id) {
        String[] list = fragment.getStringArray("mcc");
        return list != null && !isEmpty(id.mcc) && Arrays.asList(list).contains(id.mcc);
    }

    static boolean isEmpty(String s) {
        return s == null || s.length() == 0;
    }
}
