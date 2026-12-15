// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nfcse.core;

import java.util.Locale;

/**
 * Pure-Java NCI payload builder and region-control gate for HCE Type-A access card emulation.
 * Matches stock {@code NfcNci.apk/com/oplus/nfc/hceaccesscard/HceAccessCard.java} and
 * {@code NfcFeatureFetcher.isSupportHceAccessCardByRegion()}.
 */
public final class HceAccessCardCodec {
    public static final String FEATURE_REGION_CONTROL = "com.oplus.nfc.HceAccesscardRegionControl";
    public static final String PROP_HCE_ACCESSCARD = "ro.oplus.nfc.hce_accesscard";

    public static final String SETTING_MODE = "hce_access_card_mode";
    public static final String SETTING_ATQA = "hce_access_card_atqa";
    public static final String SETTING_SAK = "hce_access_card_sak";
    public static final String SETTING_UID = "hce_access_card_uid";
    public static final String SETTING_DH85_MODE = "set_85_config_mode";

    /** NCI CORE_SET_CONFIG_CMD header parameters for sendVendorNciMessage(mt, gid, oid, payload). */
    public static final int NCI_MT_CMD = 1;
    public static final int NCI_GID_CORE = 0x20;
    public static final int NCI_OID_SET_CONFIG = 0x02;

    /** NXP NFCEE_MODE_SET / power-link control vendor NCI command constants (UtilsHandler). */
    public static final int NCI_GID_NFCEE_CTRL = 0x22;
    public static final int NCI_OID_NFCEE_POWER_LINK = 0x03;
    public static final int NCI_OID_NFCEE_MODE_SET = 0x01;
    public static final byte NXP_ESE1_NFCEE_ID = (byte) 0xC0;

    private HceAccessCardCodec() {}

    /**
     * Stock {@code NfcFeatureFetcher.isSupportHceAccessCardByRegion}: always true in CN;
     * outside CN controlled by {@code ro.oplus.nfc.hce_accesscard} (default true) and optional
     * user region-control override.
     */
    public static boolean isRegionSupported(boolean isRegionCn, boolean propEnabled,
            boolean userEnabled) {
        if (!userEnabled) {
            return false;
        }
        return isRegionCn || propEnabled;
    }

    public static boolean isValidTypeAParams(byte[] atqa, byte[] sak, byte[] uid) {
        if (atqa == null || sak == null || uid == null) {
            return false;
        }
        if (atqa.length != 2 || sak.length != 1) {
            return false;
        }
        return uid.length == 4 || uid.length == 7 || uid.length == 10;
    }

    /**
     * Encodes the NCI CORE_SET_CONFIG_CMD payload for NXP SN100+/SN220T chips, matching
     * {@code HceAccessCard.doSetHceTypeAConfig} line for line.
     */
    public static byte[] buildNxpTypeAConfigPayload(
            boolean enabled, byte[] atqa, byte[] sak, byte[] uid) {
        if (!enabled) {
            return new byte[] {
                    0x05,
                    (byte) 0xA1, 0x1B, 0x01, 0x03,
                    0x30, 0x01, 0x04,
                    0x31, 0x01, 0x00,
                    0x32, 0x01, 0x20,
                    0x33, 0x00
            };
        }
        if (!isValidTypeAParams(atqa, sak, uid)) {
            throw new IllegalArgumentException("Invalid ATQA/SAK/UID lengths");
        }
        int sakIn = sak[0] & 0xFF;
        byte modeByte;
        byte sakOut;
        switch (sakIn) {
            case 0x00:
                modeByte = 0x02;
                sakOut = 0x20;
                break;
            case 0x08:
                modeByte = 0x02;
                sakOut = 0x28;
                break;
            case 0x18:
                modeByte = 0x02;
                sakOut = 0x38;
                break;
            case 0x20:
                modeByte = 0x03;
                sakOut = 0x20;
                break;
            case 0x28:
                modeByte = 0x03;
                sakOut = 0x28;
                break;
            case 0x38:
                modeByte = 0x03;
                sakOut = 0x38;
                break;
            default:
                modeByte = 0x03;
                sakOut = 0x28;
                break;
        }
        byte[] payload = new byte[16 + uid.length];
        payload[0] = 0x05;
        payload[1] = (byte) 0xA1;
        payload[2] = 0x1B;
        payload[3] = 0x01;
        payload[4] = modeByte;
        payload[5] = 0x30;
        payload[6] = 0x01;
        payload[7] = atqa[0];
        payload[8] = 0x31;
        payload[9] = 0x01;
        payload[10] = atqa[1];
        payload[11] = 0x32;
        payload[12] = 0x01;
        payload[13] = sakOut;
        payload[14] = 0x33;
        payload[15] = (byte) uid.length;
        System.arraycopy(uid, 0, payload, 16, uid.length);
        return payload;
    }

    /** Encodes the NCI CORE_SET_CONFIG_CMD payload for {@code doSetDH85Config}. */
    public static byte[] buildDh85ConfigPayload(boolean enabled) {
        return new byte[] {0x01, (byte) 0x85, 0x01, enabled ? (byte) 0x00 : (byte) 0x01};
    }

    public static String bytesToHex(byte[] data) {
        if (data == null || data.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder(data.length * 2);
        for (byte b : data) {
            sb.append(String.format(Locale.ROOT, "%02X", b & 0xFF));
        }
        return sb.toString();
    }

    public static byte[] hexToBytes(String hex) {
        if (hex == null) {
            return null;
        }
        String clean = hex.trim();
        if (clean.isEmpty() || (clean.length() & 1) != 0) {
            return null;
        }
        byte[] out = new byte[clean.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(clean.charAt(i * 2), 16);
            int lo = Character.digit(clean.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) {
                return null;
            }
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }
}
