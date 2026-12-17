// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nfcse.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class NfcSeCoreTest {

    // ---- NfcChipTable ----

    @Test
    public void chipTableMatchesStockIds() {
        assertEquals("NQ330", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_NQ330));
        assertEquals("NQ310", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_NQ310));
        assertEquals("SN100T", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_SN100T));
        assertEquals("SN100U", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_SN100U));
        assertEquals("ST21H", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_ST21H));
        assertEquals("ST54H", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_ST54H));
        assertEquals("ST54J", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_ST54J));
        assertEquals("PN557", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_PN557));
        assertEquals("SN110T", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_SN110T));
        assertEquals("PN560", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_PN560));
        assertEquals("SN220T", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_SN220T));
        assertEquals("THN31", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_THN31));
        assertEquals("GSN11", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_GSN11));
        assertEquals("SN220F", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_SN220F));
        assertEquals("SN220P", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_SN220P));
        assertEquals("SN220U", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_SN220U));
        assertEquals("SN300S", NfcChipTable.chipVersionByteToName(NfcChipTable.CHIP_SN300S));
        assertEquals("unknown", NfcChipTable.chipVersionByteToName((byte) 99));
        assertEquals("unknown", NfcChipTable.chipVersionByteToName((byte) -1));
    }

    @Test
    public void chipTableClassifiesFamilies() {
        assertTrue(NfcChipTable.isNxpChip(NfcChipTable.CHIP_SN220T));
        assertTrue(NfcChipTable.isSn100OrAbove(NfcChipTable.CHIP_SN220T));
        assertFalse(NfcChipTable.isTmsChip(NfcChipTable.CHIP_SN220T));

        assertTrue(NfcChipTable.isNxpChip(NfcChipTable.CHIP_PN557));
        assertFalse(NfcChipTable.isSn100OrAbove(NfcChipTable.CHIP_PN557));

        assertTrue(NfcChipTable.isTmsChip(NfcChipTable.CHIP_THN31));
        assertFalse(NfcChipTable.isNxpChip(NfcChipTable.CHIP_THN31));
        assertFalse(NfcChipTable.isSn100OrAbove(NfcChipTable.CHIP_THN31));

        assertFalse(NfcChipTable.isNxpChip(NfcChipTable.CHIP_ST54J));
        assertFalse(NfcChipTable.isTmsChip(NfcChipTable.CHIP_ST54J));
    }

    // ---- MultiSeRouter ----

    @Test
    public void buildSupportedSeListMatchesMacanDefaults() {
        List<String> list = MultiSeRouter.buildSupportedSeList(
                Arrays.asList("eSE1", "SIM1", "SIM2"),
                /* hasUiccFeature= */ true,
                /* isGpFelica= */ false,
                /* sim1NotReady= */ false);
        assertEquals(Arrays.asList("HCE", "Embedded SE", "SIM1", "SIM2"), list);
        assertEquals("HCE,Embedded SE,SIM1,SIM2", MultiSeRouter.formatSeList(list));
    }

    @Test
    public void buildSupportedSeListDropsSim1WhenNotReadyOrNoUiccOrFelica() {
        List<String> noSim1 = MultiSeRouter.buildSupportedSeList(
                Arrays.asList("eSE1", "SIM1"), true, false, true);
        assertEquals(Arrays.asList("HCE", "Embedded SE"), noSim1);

        List<String> noUicc = MultiSeRouter.buildSupportedSeList(
                Arrays.asList("eSE1", "SIM1"), false, false, false);
        assertEquals(Arrays.asList("HCE", "Embedded SE"), noUicc);

        List<String> felica = MultiSeRouter.buildSupportedSeList(
                Arrays.asList("eSE1", "SIM1"), true, true, false);
        assertEquals(Arrays.asList("HCE", "Embedded SE"), felica);

        List<String> empty = MultiSeRouter.buildSupportedSeList(
                Collections.emptyList(), true, false, false);
        assertEquals(Collections.singletonList("HCE"), empty);
    }

    @Test
    public void parseSeListDeduplicatesAndDefaultsToHce() {
        assertEquals(Collections.singletonList("HCE"), MultiSeRouter.parseSeList(null));
        assertEquals(Collections.singletonList("HCE"), MultiSeRouter.parseSeList("   "));
        assertEquals(Arrays.asList("HCE", "Embedded SE", "SIM1"),
                MultiSeRouter.parseSeList("HCE, Embedded SE , SIM1, HCE"));
    }

    @Test
    public void routeForActiveSeMatchesStockTable() {
        // HCE -> all DH (0)
        assertEquals(new MultiSeRouter.RouteConfig(0, 0, 0, 0, 0),
                MultiSeRouter.routeForActiveSe(MultiSeRouter.SE_HCE, false));
        // Embedded SE on NXP SN220T -> (1, 1, 1, 1, 0)
        assertEquals(new MultiSeRouter.RouteConfig(1, 1, 1, 1, 0),
                MultiSeRouter.routeForActiveSe(MultiSeRouter.SE_ESE, false));
        // Embedded SE on TMS THN31 -> techF routes to DH: (1, 1, 0, 1, 0)
        assertEquals(new MultiSeRouter.RouteConfig(1, 1, 0, 1, 0),
                MultiSeRouter.routeForActiveSe(MultiSeRouter.SE_ESE, true));
        // SIM1 / SIM2 -> all UICC (2)
        assertEquals(new MultiSeRouter.RouteConfig(2, 2, 2, 2, 2),
                MultiSeRouter.routeForActiveSe(MultiSeRouter.SE_SIM1, false));
        assertEquals(new MultiSeRouter.RouteConfig(2, 2, 2, 2, 2),
                MultiSeRouter.routeForActiveSe(MultiSeRouter.SE_SIM2, false));
    }

    @Test
    public void resolveEffectiveActiveSeAndSim1RestoreRules() {
        List<String> avail = Arrays.asList("HCE", "Embedded SE", "SIM1");

        // GP-FeliCa forces Embedded SE.
        assertEquals("Embedded SE", MultiSeRouter.resolveEffectiveActiveSe(
                "HCE", 0, "", avail, true));

        // No default payment app & not explicitly set by user -> picks SIM1 when present.
        assertEquals("SIM1", MultiSeRouter.resolveEffectiveActiveSe(
                "HCE", 0, "", avail, false));

        // User explicitly selected HCE -> respects HCE even with no default payment app.
        assertEquals("HCE", MultiSeRouter.resolveEffectiveActiveSe(
                "HCE", 1, "", avail, false));

        // Default payment app installed -> keeps currentActiveSe if available.
        assertEquals("Embedded SE", MultiSeRouter.resolveEffectiveActiveSe(
                "Embedded SE", 0, "com.example/.PayService", avail, false));

        // Stale selection (SIM2 not available) -> falls back to HCE.
        assertEquals("HCE", MultiSeRouter.resolveEffectiveActiveSe(
                "SIM2", 1, "com.example/.PayService", avail, false));

        // SIM1 restore after re-insertion.
        assertTrue(MultiSeRouter.shouldRestoreSim1(true, false, avail, "HCE", ""));
        assertFalse(MultiSeRouter.shouldRestoreSim1(false, false, avail, "HCE", ""));
        assertFalse(MultiSeRouter.shouldRestoreSim1(true, true, avail, "HCE", ""));
        assertFalse(MultiSeRouter.shouldRestoreSim1(true, false, avail, "Embedded SE", ""));
        assertFalse(MultiSeRouter.shouldRestoreSim1(true, false, avail, "HCE", "com.pay/.Svc"));
    }

    // ---- HceAccessCardCodec ----

    @Test
    public void nciHeaderConstantsUseUnshiftedFourBitGid() {
        assertEquals(1, HceAccessCardCodec.NCI_MT_CMD);
        assertEquals(0x00, HceAccessCardCodec.NCI_GID_CORE);
        assertEquals(0x02, HceAccessCardCodec.NCI_GID_NFCEE_CTRL);
        assertTrue(HceAccessCardCodec.NCI_GID_CORE >= 0 && HceAccessCardCodec.NCI_GID_CORE <= 15);
        assertTrue(HceAccessCardCodec.NCI_GID_NFCEE_CTRL >= 0
                && HceAccessCardCodec.NCI_GID_NFCEE_CTRL <= 15);
        assertEquals(0x20, (HceAccessCardCodec.NCI_MT_CMD << 5) | HceAccessCardCodec.NCI_GID_CORE);
        assertEquals(0x22,
                (HceAccessCardCodec.NCI_MT_CMD << 5) | HceAccessCardCodec.NCI_GID_NFCEE_CTRL);
    }

    @Test
    public void hceRegionGateHonorsCnPropAndUserToggle() {
        assertTrue(HceAccessCardCodec.isRegionSupported(true, false, true));
        assertTrue(HceAccessCardCodec.isRegionSupported(false, true, true));
        assertFalse(HceAccessCardCodec.isRegionSupported(false, false, true));
        assertFalse(HceAccessCardCodec.isRegionSupported(true, true, false));
        assertFalse(HceAccessCardCodec.isRegionSupported(false, true, false));
    }

    @Test
    public void hceTypeAPayloadDisableMatchesStockBytes() {
        byte[] expected = new byte[] {
                0x05,
                (byte) 0xA1, 0x1B, 0x01, 0x03,
                0x30, 0x01, 0x04,
                0x31, 0x01, 0x00,
                0x32, 0x01, 0x20,
                0x33, 0x00
        };
        assertArrayEquals(expected,
                HceAccessCardCodec.buildNxpTypeAConfigPayload(false, null, null, null));
    }

    @Test
    public void hceTypeAPayloadEncodesAllStockSakCases() {
        byte[] atqa = new byte[] {0x04, 0x00};
        byte[] uid4 = new byte[] {0x11, 0x22, 0x33, 0x44};

        int[][] cases = {
                {0x00, 0x02, 0x20},
                {0x08, 0x02, 0x28},
                {0x18, 0x02, 0x38},
                {0x20, 0x03, 0x20},
                {0x28, 0x03, 0x28},
                {0x38, 0x03, 0x38},
                {0x77, 0x03, 0x28}, // default fallback
        };
        for (int[] tc : cases) {
            byte[] payload = HceAccessCardCodec.buildNxpTypeAConfigPayload(
                    true, atqa, new byte[] {(byte) tc[0]}, uid4);
            assertEquals(20, payload.length);
            assertEquals(0x05, payload[0]);
            assertEquals((byte) 0xA1, payload[1]);
            assertEquals(0x1B, payload[2]);
            assertEquals(0x01, payload[3]);
            assertEquals((byte) tc[1], payload[4]);
            assertEquals(0x30, payload[5]);
            assertEquals(0x01, payload[6]);
            assertEquals(0x04, payload[7]);
            assertEquals(0x31, payload[8]);
            assertEquals(0x01, payload[9]);
            assertEquals(0x00, payload[10]);
            assertEquals(0x32, payload[11]);
            assertEquals(0x01, payload[12]);
            assertEquals((byte) tc[2], payload[13]);
            assertEquals(0x33, payload[14]);
            assertEquals(0x04, payload[15]);
            assertEquals(0x11, payload[16]);
            assertEquals(0x44, payload[19]);
        }

        // 7-byte and 10-byte UIDs are valid; 5-byte UID is rejected.
        assertTrue(HceAccessCardCodec.isValidTypeAParams(atqa, new byte[] {0x08}, new byte[7]));
        assertTrue(HceAccessCardCodec.isValidTypeAParams(atqa, new byte[] {0x08}, new byte[10]));
        assertFalse(HceAccessCardCodec.isValidTypeAParams(atqa, new byte[] {0x08}, new byte[5]));
        assertFalse(HceAccessCardCodec.isValidTypeAParams(new byte[1], new byte[] {0x08}, uid4));
    }

    @Test
    public void dh85AndHexCodecRoundTrip() {
        assertArrayEquals(new byte[] {0x01, (byte) 0x85, 0x01, 0x00},
                HceAccessCardCodec.buildDh85ConfigPayload(true));
        assertArrayEquals(new byte[] {0x01, (byte) 0x85, 0x01, 0x01},
                HceAccessCardCodec.buildDh85ConfigPayload(false));

        byte[] sample = new byte[] {0x0A, (byte) 0xFF, 0x00, 0x7E};
        String hex = HceAccessCardCodec.bytesToHex(sample);
        assertEquals("0AFF007E", hex);
        assertArrayEquals(sample, HceAccessCardCodec.hexToBytes("0aff007e"));
        assertNull(HceAccessCardCodec.hexToBytes("ABC"));
        assertNull(HceAccessCardCodec.hexToBytes("ZZ"));
        assertNull(HceAccessCardCodec.hexToBytes(""));
    }

    // ---- SeAccessPolicy ----

    @Test
    public void filterReadersAppliesStockEseAllowlistPolicy() {
        List<String> all = Arrays.asList("eSE1", "SIM1", "SIM2");

        // Unlisted app without permissions: eSE1 hidden, SIM1/SIM2 visible.
        assertEquals(Arrays.asList("SIM1", "SIM2"),
                SeAccessPolicy.filterReaders(all, "com.example.random", false, false, true, false));

        // Shipped VibeOS/AOSP allow-listed apps: eSE1 visible.
        assertEquals(all,
                SeAccessPolicy.filterReaders(all, "com.android.nfc", false, false, true, false));
        assertEquals(all,
                SeAccessPolicy.filterReaders(all, "com.android.se", false, false, true, false));
        assertEquals(all,
                SeAccessPolicy.filterReaders(all, "android.omapi.cts", false, false, true, false));
        assertEquals(all,
                SeAccessPolicy.filterReaders(all, "org.vibeos.macan.nfcse", false, false, true, false));

        // Unshipped stock OEM/GMS/China packages are pruned and do NOT bypass the allowlist.
        assertEquals(Arrays.asList("SIM1", "SIM2"),
                SeAccessPolicy.filterReaders(all, "com.finshell.wallet", false, false, true, false));
        assertEquals(Arrays.asList("SIM1", "SIM2"),
                SeAccessPolicy.filterReaders(all, "com.google.android.apps.walletnfcrel", false, false, true, false));
        assertEquals(Arrays.asList("SIM1", "SIM2"),
                SeAccessPolicy.filterReaders(all, "com.unionpay.tsmservice", false, false, true, false));

        // Caller holding ACCESS_ESE or SECURE_ELEMENT_PRIVILEGED_OPERATION: eSE1 visible.
        assertEquals(all,
                SeAccessPolicy.filterReaders(all, "com.example.random", true, false, true, false));
        assertEquals(all,
                SeAccessPolicy.filterReaders(all, "com.example.random", false, true, true, false));

        // Enforcement disabled (owner override) or GP-FeliCa: eSE1 visible.
        assertEquals(all,
                SeAccessPolicy.filterReaders(all, "com.example.random", false, false, false, false));
        assertEquals(all,
                SeAccessPolicy.filterReaders(all, "com.example.random", false, false, true, true));
    }

    @Test
    public void parseAndMatchNfceeAccessXml() {
        String xml = "<resources xmlns:android=\"http://schemas.android.com/apk/res/android\">\n"
                + "  <signer android:signature=\"AABBCC\">\n"
                + "    <package android:name=\"com.unionpay.tsmservice\" />\n"
                + "  </signer>\n"
                + "  <signer android:signature=\"DDEEFF\">\n"
                + "  </signer>\n"
                + "</resources>\n";
        Map<String, Set<String>> rules = SeAccessPolicy.parseNfceeAccessXml(xml);
        assertEquals(2, rules.size());
        assertTrue(SeAccessPolicy.matchesNfceeAccess(
                rules, "com.unionpay.tsmservice", Collections.singletonList("aabbcc")));
        assertFalse(SeAccessPolicy.matchesNfceeAccess(
                rules, "com.other.app", Collections.singletonList("aabbcc")));
        // Empty package list acts as signer wildcard (matches stock NfcAppAccessControl).
        assertTrue(SeAccessPolicy.matchesNfceeAccess(
                rules, "com.any.app", Collections.singletonList("ddeeff")));
        assertFalse(SeAccessPolicy.matchesNfceeAccess(
                rules, "com.any.app", Collections.singletonList("112233")));
    }

    @Test
    public void parseCplcResponses() {
        byte[] ok = new byte[] {
                (byte) 0x9F, 0x7F, 0x2A, 0x47, 0x50,
                0x01, 0x02, 0x03, 0x04, 0x05, 0x06,
                (byte) 0x90, 0x00
        };
        assertEquals("9F7F2A4750010203040506", SeAccessPolicy.parseFullCplcResponse(ok));
        assertEquals("9F7F2A4750040506", SeAccessPolicy.parseCompactCplcTag(ok));

        byte[] err = new byte[] {(byte) 0x9F, 0x7F, 0x2A, 0x47, 0x50, 0x01, 0x02, 0x03, 0x6A, (byte) 0x88};
        assertNull(SeAccessPolicy.parseFullCplcResponse(err));
        assertNull(SeAccessPolicy.parseCompactCplcTag(err));

        byte[] shortResp = new byte[] {(byte) 0x90, 0x00};
        assertNull(SeAccessPolicy.parseFullCplcResponse(shortResp));
        assertNull(SeAccessPolicy.parseCompactCplcTag(shortResp));
        assertNotNull(SeAccessPolicy.parseFullCplcResponse(new byte[] {0x01, 0x02, (byte) 0x90, 0x00}));
    }
}
