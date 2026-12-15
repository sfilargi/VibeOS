// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nfcse.core;

/**
 * Stock {@code NfcChipManager} chip-version byte to name mapping and chip-family helpers.
 * Verified against stock {@code NfcNci.apk/com/oplus/nfc/util/NfcChipManager.java}.
 */
public final class NfcChipTable {
    public static final byte CHIP_NQ330 = 0;
    public static final byte CHIP_NQ310 = 1;
    public static final byte CHIP_SN100T = 2;
    public static final byte CHIP_SN100U = 4;
    public static final byte CHIP_ST21H = 5;
    public static final byte CHIP_ST54H = 6;
    public static final byte CHIP_ST54J = 7;
    public static final byte CHIP_PN557 = 10;
    public static final byte CHIP_SN110T = 11;
    public static final byte CHIP_PN560 = 12;
    public static final byte CHIP_SN220T = 13;
    public static final byte CHIP_THN31 = 14;
    public static final byte CHIP_GSN11 = 15;
    public static final byte CHIP_SN220F = 18;
    public static final byte CHIP_SN220P = 19;
    public static final byte CHIP_SN220U = 20;
    public static final byte CHIP_SN300S = 21;

    private NfcChipTable() {}

    public static String chipVersionByteToName(byte version) {
        switch (version) {
            case CHIP_NQ330:
                return "NQ330";
            case CHIP_NQ310:
                return "NQ310";
            case CHIP_SN100T:
                return "SN100T";
            case CHIP_SN100U:
                return "SN100U";
            case CHIP_ST21H:
                return "ST21H";
            case CHIP_ST54H:
                return "ST54H";
            case CHIP_ST54J:
                return "ST54J";
            case CHIP_PN557:
                return "PN557";
            case CHIP_SN110T:
                return "SN110T";
            case CHIP_PN560:
                return "PN560";
            case CHIP_SN220T:
                return "SN220T";
            case CHIP_THN31:
                return "THN31";
            case CHIP_GSN11:
                return "GSN11";
            case CHIP_SN220F:
                return "SN220F";
            case CHIP_SN220P:
                return "SN220P";
            case CHIP_SN220U:
                return "SN220U";
            case CHIP_SN300S:
                return "SN300S";
            default:
                return "unknown";
        }
    }

    public static boolean isNxpChip(byte version) {
        switch (version) {
            case CHIP_NQ330:
            case CHIP_NQ310:
            case CHIP_SN100T:
            case 3:
            case CHIP_SN100U:
            case CHIP_PN557:
            case CHIP_SN110T:
            case CHIP_PN560:
            case CHIP_SN220T:
            case CHIP_SN220F:
            case CHIP_SN220P:
            case CHIP_SN220U:
            case CHIP_SN300S:
                return true;
            default:
                return false;
        }
    }

    public static boolean isSn100OrAbove(byte version) {
        switch (version) {
            case CHIP_SN100T:
            case 3:
            case CHIP_SN100U:
            case CHIP_SN110T:
            case CHIP_SN220T:
            case CHIP_SN220F:
            case CHIP_SN220P:
            case CHIP_SN220U:
            case CHIP_SN300S:
                return true;
            default:
                return false;
        }
    }

    public static boolean isTmsChip(byte version) {
        return version == CHIP_THN31;
    }
}
