/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.carrierconfig.stock;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Stock OxygenOS's carrier-config merge (CPH2771 17.0.1.200EX01: CarrierConfig.apk's
 * DefaultCarrierConfigService and OplusCarrierConfigService, OplusCfgFilePolicy's level list),
 * over the stock data that {@code vos blobs carrierconfig} extracts (see its layout there), by
 * path relative to the data's root.
 *
 * <p>With a SIM, the bundle is, each layer overriding the one before:
 * <ol>
 * <li>stock's AOSP-format assets (aosp/): the carrier-id file of the specific carrier id, else of
 *     the carrier id, else of the MCC-MNC's carrier id, read without SIM filters; if none has
 *     values, carrier_config_mccmnc_MCCMNC.xml;
 * <li>res/vendor.xml (QTI's overlay);
 * <li>the Oplus layers: for each directory of the level list, its oplus_carrier_config.xml, with
 *     the "system" layers inserted before the first my_region/global file and the "vendor" layer
 *     before the first file after those. System: res/vendor_oplus_common.xml, then
 *     my_product/etc/vendor_oplus_carriername.xml, then the Oplus carrier-id assets (oplus/), then
 *     res/vendor_oplus_platform.xml. Vendor: res/vendor_oplus.xml.
 * </ol>
 * Stock's last layer, an over-the-air rus.xml in the app's data, is not reproduced.
 */
public final class StockCarrierConfig {
    /** The CUST_LEVEL_LIST roots that hold etc/extension carrier config on this device. */
    static final String[] LEVEL_ROOTS = {"my_region/global", "my_product", "my_region"};
    static final String EXTENSION = "etc/extension";

    /** Logging, so the core stays plain Java. */
    public interface Log {
        void i(String msg);

        void e(String msg, Throwable t);
    }

    private final StockData mData;
    private final Config.Factory mFactory;
    private final StockProps mProps;
    private final Log mLog;
    private OplusCarrierList mCarrierList;

    public StockCarrierConfig(StockData data, Config.Factory factory, StockProps props, Log log) {
        mData = data;
        mFactory = factory;
        mProps = props;
        mLog = log;
    }

    /** The no-SIM bundle (DefaultCarrierConfigService.getNoSimConfig). */
    public Config loadNoSim() {
        Config config = mFactory.create();
        try {
            config = readFile("aosp/carrier_config_no_sim.xml", null);
            config.putAll(readFile("res/vendor_no_sim.xml", null));
        } catch (IOException | XmlPullParserException e) {
            mLog.e("Failed to load config for no SIM", e);
        }
        for (String dir : levelList(null)) {
            config.putAll(fileConfig(dir + "/oplus_carrier_config_no_sim.xml", null));
        }
        return config;
    }

    /** The bundle for a SIM, before {@link OplusVoiceKeys}. */
    public Config load(SimIdentity id) {
        String oplusId = oplusCarrierId(id);
        List<String> levels = levelList(oplusId);
        mLog.i("carrier id " + id.carrierId + "/" + id.specificCarrierId + " (mccmnc "
                + id.mccmnc() + ": " + id.mccmncCarrierId + "), Oplus carrier id " + oplusId
                + ", levels " + levels);
        Config config = mFactory.create();
        config.putAll(aospAssets(id));
        config.putAll(resConfig("vendor", id));
        config.putAll(oplusConfig(id, levels));
        return config;
    }

    /** The SIM's Oplus carrier id (oplus_carrier_list.xml), "UNKNOWN" when none matches. */
    public synchronized String oplusCarrierId(SimIdentity id) {
        if (mCarrierList == null) {
            try (InputStream in = mData.open("my_region/global/oplus_carrier_list.xml")) {
                XmlPullParser parser = mFactory.newParser();
                parser.setInput(in, "utf-8");
                mCarrierList = OplusCarrierList.parse(parser);
            } catch (IOException | XmlPullParserException e) {
                mLog.e("Failed to read the Oplus carrier list", e);
                return "UNKNOWN";
            }
        }
        String cid = mCarrierList.resolve(id);
        return cid != null ? cid : "UNKNOWN";
    }

    /** OplusCfgFilePolicy.getCfgLevelList("/etc/extension", phone). */
    List<String> levelList(String carrierId) {
        List<String> out = new ArrayList<>();
        String parent = OplusCarrierList.parentOf(carrierId);
        for (String root : LEVEL_ROOTS) {
            String ext = root + "/" + EXTENSION;
            if (!mData.isDirectory(ext)) {
                continue;
            }
            out.add(ext);
            if (carrierId == null || carrierId.isEmpty()) {
                continue;
            }
            for (String cid : parent != null ? new String[] {parent, carrierId}
                    : new String[] {carrierId}) {
                String ready = ext + "/" + cid + "/carrierReady";
                if (mData.isDirectory(ready)) {
                    out.add(ready);
                }
            }
        }
        return out;
    }

    /** DefaultCarrierConfigService.getMatchedCarrierConfig. */
    private Config aospAssets(SimIdentity id) {
        try {
            Config config = mFactory.create();
            if (id.carrierId != -1) {
                Config byCarrier = mFactory.create();
                Config bySpecific = mFactory.create();
                Config byMccmnc = mFactory.create();
                for (String name : list("aosp")) {
                    if (name.startsWith("carrier_config_carrierid_" + id.specificCarrierId + "_")) {
                        bySpecific = readFile("aosp/" + name, null);
                        break;
                    }
                    if (name.startsWith("carrier_config_carrierid_" + id.carrierId + "_")) {
                        byCarrier = readFile("aosp/" + name, null);
                    } else if (name.startsWith(
                            "carrier_config_carrierid_" + id.mccmncCarrierId + "_")) {
                        byMccmnc = readFile("aosp/" + name, null);
                    }
                }
                if (!bySpecific.isEmpty()) {
                    config = bySpecific;
                } else if (!byCarrier.isEmpty()) {
                    config = byCarrier;
                } else if (!byMccmnc.isEmpty()) {
                    config = byMccmnc;
                }
            }
            if (!config.isEmpty()) {
                return config;
            }
            return readFile("aosp/carrier_config_mccmnc_" + id.mccmnc() + ".xml", id);
        } catch (IOException | XmlPullParserException e) {
            return mFactory.create();
        }
    }

    /** OplusCarrierConfigService.onLoadConfig, without the rus.xml step. */
    private Config oplusConfig(SimIdentity id, List<String> levels) {
        Config config = mFactory.create();
        boolean system = false;
        boolean vendor = false;
        for (String dir : levels) {
            String path = dir + "/oplus_carrier_config.xml";
            if (path.contains("my_region/global/") && !system) {
                config.putAll(systemConfig(id));
                system = true;
            } else if (!path.contains("my_region/global/") && system && !vendor) {
                config.putAll(resConfig("vendor_oplus", id));
                vendor = true;
            }
            config.putAll(fileConfig(path, id));
        }
        if (!system) {
            config.putAll(systemConfig(id));
        }
        if (!vendor) {
            config.putAll(resConfig("vendor_oplus", id));
        }
        return config;
    }

    /** onLoadSystemConfig: vendor_ex (no such resource on this device), common, carrier names,
     * carrier-id assets, platform. */
    private Config systemConfig(SimIdentity id) {
        Config config = mFactory.create();
        config.putAll(resConfig("vendor_oplus_common", id));
        config.putAll(carrierNameConfig(id));
        config.putAll(oplusCarrierIdConfig(id));
        config.putAll(resConfig("vendor_oplus_platform", id));
        return config;
    }

    /** onLoadCarrierNameConfig: the top-priority etc/vendor_oplus_carriername.xml (my_product's;
     * stock falls back to the overlay's copy of it, which our data leaves out, only without). */
    private Config carrierNameConfig(SimIdentity id) {
        String path = "my_product/etc/vendor_oplus_carriername.xml";
        if (!mData.exists(path)) {
            mLog.e("no " + path, null);
            return mFactory.create();
        }
        return fileConfig(path, id);
    }

    /** onLoadCarrierIdConfig: the OplusCarrierConfig overlay's assets, with SIM filters. */
    private Config oplusCarrierIdConfig(SimIdentity id) {
        Config config = mFactory.create();
        try {
            boolean byCarrierFound = false;
            boolean bySpecificFound = false;
            boolean byMccmncFound = false;
            if (id.carrierId != -1) {
                Config byCarrier = mFactory.create();
                Config bySpecific = mFactory.create();
                Config byMccmnc = mFactory.create();
                for (String name : list("oplus")) {
                    String prefix = "oplus_carrier_config_carrierid_";
                    if (name.startsWith(prefix + id.specificCarrierId + "_")) {
                        bySpecific = readFile("oplus/" + name, id);
                        bySpecificFound = true;
                        break;
                    }
                    if (name.startsWith(prefix + id.carrierId + "_")) {
                        byCarrier = readFile("oplus/" + name, id);
                        byCarrierFound = true;
                    } else if (name.startsWith(prefix + id.mccmncCarrierId + "_")) {
                        byMccmnc = readFile("oplus/" + name, id);
                        byMccmncFound = true;
                    }
                }
                if (!bySpecific.isEmpty()) {
                    config.putAll(bySpecific);
                } else if (!byCarrier.isEmpty()) {
                    config.putAll(byCarrier);
                } else if (!byMccmnc.isEmpty()) {
                    config.putAll(byMccmnc);
                }
            }
            if (!byCarrierFound && !bySpecificFound && !byMccmncFound) {
                String path = "oplus/oplus_carrier_config_mccmnc_" + id.mccmnc() + ".xml";
                if (mData.exists(path)) {
                    Config c = readFile(path, id);
                    if (!c.isEmpty()) {
                        config.putAll(c);
                    }
                }
            }
        } catch (IOException | XmlPullParserException e) {
            mLog.e("Oplus carrier-id assets", e);
        }
        return config;
    }

    /** R.xml.NAME, as stock reads it: a parse error leaves the layer empty. */
    private Config resConfig(String name, SimIdentity id) {
        try {
            return readFile("res/" + name + ".xml", id);
        } catch (IOException | XmlPullParserException e) {
            mLog.e("res/" + name + ".xml", e);
            return mFactory.create();
        }
    }

    /** onLoadFileConfig: a missing file or a parse error gives an empty layer. */
    private Config fileConfig(String path, SimIdentity id) {
        if (!mData.exists(path)) {
            return mFactory.create();
        }
        try {
            return readFile(path, id);
        } catch (IOException | XmlPullParserException e) {
            mLog.e(path, e);
            return mFactory.create();
        }
    }

    private Config readFile(String path, SimIdentity id)
            throws IOException, XmlPullParserException {
        try (InputStream in = mData.open(path)) {
            XmlPullParser parser = mFactory.newParser();
            parser.setInput(in, "utf-8");
            return ConfigXml.read(parser, id, mFactory, mProps);
        }
    }

    /** An asset directory listing, sorted by bytes as AssetManager.list returns it. */
    private String[] list(String dir) throws IOException {
        String[] names = mData.list(dir);
        if (names.length == 0) {
            mLog.e("no " + dir, null);
        }
        Arrays.sort(names, (a, b) -> OplusCarrierList.compareText(a, b));
        return names;
    }
}
