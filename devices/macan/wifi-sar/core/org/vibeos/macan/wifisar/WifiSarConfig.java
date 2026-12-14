// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.macan.wifisar;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Configuration matching stock {@code /my_product/etc/wifisarconfig.xml}
 * (region table V2.18) on OnePlus 15R (CPH2771 / macan, firmware 17.0.1.200EX01).
 */
public final class WifiSarConfig {
    // Exact lists from /my_product/etc/wifisarconfig.xml (regions version V2.18)
    private static final String[] MACAN_EU_COUNTRIES = {
        "TR", "RU", "KZ", "UZ", "UA", "LI", "BG", "EE", "HR", "CY",
        "LV", "LT", "MT", "GR", "CZ", "SK", "PL", "RO", "HU", "MD",
        "CH", "RS", "BA", "KV", "MK", "ME", "GB", "NO", "IS", "DE",
        "IE", "IT", "ES", "PT", "NL", "DK", "SE", "FI", "LU", "BE",
        "AT", "SI", "FR", "AU", "NZ",
    };

    private static final String[] MACAN_CE_COUNTRIES = {
        "TW", "ID", "VN", "TH", "SG", "LK", "PK", "BD", "MM", "NP",
        "LA", "HK", "KH", "PH", "MY", "AE", "OM", "BH", "QA", "KW",
        "SA", "EG", "DZ", "TZ", "GH", "KE", "MA", "ZA", "NG", "TN",
        "ZM", "YE", "AF", "PS", "LB", "SY", "IQ", "JO", "IL", "JP",
        "BR",
    };

    private static final String[] MACAN_FCC_COUNTRIES = {
        "CA", "US", "DM", "DO", "CR", "CO", "HN", "SV", "GT", "VE",
        "EC", "BO", "PA", "PY", "UY", "AR", "PE", "MX", "CL",
    };

    private static final String[] MACAN_DC_SAR_REGIONS = {
        "CE", "EU", "FCC", "INDIA",
    };

    private static final long[] MACAN_DC_THRESHOLDS = {20L, 40L, 60L};
    private static final int MACAN_DC_THRESHOLD_OFFSET = 10;

    private final Set<String> mEuCountries;
    private final Set<String> mCeCountries;
    private final Set<String> mFccCountries;
    private final Set<String> mIndeCountries;
    private final boolean mDcSarEnabled;
    private final Set<String> mDcSarRegions;
    private final long[] mDcDutyThresholds;
    private final int mDcDutyThresholdOffset;

    public WifiSarConfig(
            Set<String> euCountries,
            Set<String> ceCountries,
            Set<String> fccCountries,
            Set<String> indeCountries,
            boolean dcSarEnabled,
            Set<String> dcSarRegions,
            long[] dcDutyThresholds,
            int dcDutyThresholdOffset) {
        mEuCountries = Collections.unmodifiableSet(new HashSet<>(euCountries));
        mCeCountries = Collections.unmodifiableSet(new HashSet<>(ceCountries));
        mFccCountries = Collections.unmodifiableSet(new HashSet<>(fccCountries));
        mIndeCountries = Collections.unmodifiableSet(new HashSet<>(indeCountries));
        mDcSarEnabled = dcSarEnabled;
        mDcSarRegions = Collections.unmodifiableSet(new HashSet<>(dcSarRegions));
        mDcDutyThresholds = Arrays.copyOf(dcDutyThresholds, dcDutyThresholds.length);
        mDcDutyThresholdOffset = dcDutyThresholdOffset;
    }

    /** Returns the stock CPH2771 configuration from {@code /my_product/etc/wifisarconfig.xml}. */
    public static WifiSarConfig macanDefault() {
        return new WifiSarConfig(
                new HashSet<>(Arrays.asList(MACAN_EU_COUNTRIES)),
                new HashSet<>(Arrays.asList(MACAN_CE_COUNTRIES)),
                new HashSet<>(Arrays.asList(MACAN_FCC_COUNTRIES)),
                Collections.emptySet(),
                true,
                new HashSet<>(Arrays.asList(MACAN_DC_SAR_REGIONS)),
                MACAN_DC_THRESHOLDS,
                MACAN_DC_THRESHOLD_OFFSET);
    }

    /**
     * Parses a stock OxygenOS {@code /my_product/etc/wifisarconfig.xml} stream.
     *
     * <p>Matches {@code com.oplus.server.wifi.sar.v2.ConfigParser}:
     * {@code <regions><region list="Region CE|EU|FCC|INDE">...</region></regions>}
     * and {@code <modules><module hardware="Oplus_DC_SAR_*">...</module></modules>}.
     */
    public static WifiSarConfig parseXml(InputStream in) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        DocumentBuilder builder = factory.newDocumentBuilder();
        Document doc = builder.parse(in);

        Set<String> eu = new HashSet<>();
        Set<String> ce = new HashSet<>();
        Set<String> fcc = new HashSet<>();
        Set<String> inde = new HashSet<>();
        boolean dcEnabled = false;
        Set<String> dcRegions = new HashSet<>();
        long[] dcThresholds = MACAN_DC_THRESHOLDS;
        int dcOffset = MACAN_DC_THRESHOLD_OFFSET;

        NodeList regions = doc.getElementsByTagName("region");
        for (int i = 0; i < regions.getLength(); i++) {
            Element region = (Element) regions.item(i);
            String listAttr = region.getAttribute("list");
            Set<String> codes = parseCsvUpper(region.getTextContent());
            if ("Region EU".equals(listAttr)) {
                eu.addAll(codes);
            } else if ("Region CE".equals(listAttr)) {
                ce.addAll(codes);
            } else if ("Region FCC".equals(listAttr)) {
                fcc.addAll(codes);
            } else if ("Region INDE".equals(listAttr)) {
                inde.addAll(codes);
            }
        }

        NodeList modules = doc.getElementsByTagName("module");
        for (int i = 0; i < modules.getLength(); i++) {
            Element module = (Element) modules.item(i);
            String hw = module.getAttribute("hardware");
            String val = module.getTextContent() == null ? "" : module.getTextContent().trim();
            if ("Oplus_DC_SAR_Enable".equals(hw)) {
                dcEnabled = "enable".equalsIgnoreCase(val);
            } else if ("Oplus_DC_SAR_Region".equals(hw)) {
                dcRegions.addAll(parseCsvUpper(val));
            } else if ("Oplus_DC_SAR_Duty_Thresholds".equals(hw)) {
                dcThresholds = parseLongCsv(val);
            } else if ("Oplus_DC_SAR_Duty_Threshold_Offset".equals(hw)) {
                dcOffset = Integer.parseInt(val);
            }
        }
        return new WifiSarConfig(eu, ce, fcc, inde, dcEnabled, dcRegions, dcThresholds, dcOffset);
    }

    /**
     * Maps an ISO-3166 alpha-2 country code to its stock {@link CountryGroup},
     * or {@code null} if unlisted (stock leaves the country bits unchanged and
     * sets {@code mCurRegion = ""}).
     */
    public CountryGroup mapCountry(String countryCode) {
        if (countryCode == null) {
            return null;
        }
        String cc = countryCode.trim().toUpperCase(Locale.ROOT);
        if (cc.isEmpty()) {
            return null;
        }
        if ("IN".equals(cc)) {
            return CountryGroup.INDIA;
        }
        if (mIndeCountries.contains(cc)) {
            return CountryGroup.INDE;
        }
        if (mEuCountries.contains(cc)) {
            return CountryGroup.EU;
        }
        if (mCeCountries.contains(cc)) {
            return CountryGroup.CE;
        }
        if (mFccCountries.contains(cc)) {
            return CountryGroup.FCC;
        }
        if ("CN".equals(cc)) {
            return CountryGroup.CN;
        }
        return null;
    }

    public Set<String> euCountries() {
        return mEuCountries;
    }

    public Set<String> ceCountries() {
        return mCeCountries;
    }

    public Set<String> fccCountries() {
        return mFccCountries;
    }

    public Set<String> indeCountries() {
        return mIndeCountries;
    }

    public boolean isDcSarEnabled() {
        return mDcSarEnabled;
    }

    public boolean isDcSarRegion(String regionName) {
        if (!mDcSarEnabled || regionName == null || regionName.isEmpty()) {
            return false;
        }
        return mDcSarRegions.contains(regionName.toUpperCase(Locale.ROOT));
    }

    public Set<String> dcSarRegions() {
        return mDcSarRegions;
    }

    public long[] dcDutyThresholds() {
        return Arrays.copyOf(mDcDutyThresholds, mDcDutyThresholds.length);
    }

    public int dcDutyThresholdOffset() {
        return mDcDutyThresholdOffset;
    }

    private static Set<String> parseCsvUpper(String csv) {
        Set<String> out = new HashSet<>();
        if (csv == null) {
            return out;
        }
        for (String part : csv.split(",")) {
            String trimmed = part.trim().toUpperCase(Locale.ROOT);
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return out;
    }

    private static long[] parseLongCsv(String csv) {
        String[] parts = csv.split(",");
        long[] values = new long[parts.length];
        int count = 0;
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                values[count++] = Long.parseLong(trimmed);
            }
        }
        return Arrays.copyOf(values, count);
    }
}
