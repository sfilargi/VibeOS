// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.macan.wifisar;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/** Host tests for the macan Wi-Fi SAR v2 state machine and stock compatibility. */
public final class WifiSarEngineTest {

    @Test
    public void wifiBandClassificationMatchesStockRanges() {
        assertFalse(WifiBand.is2g(2411));
        assertTrue(WifiBand.is2g(2412));
        assertTrue(WifiBand.is2g(2437));
        assertTrue(WifiBand.is2g(2484));
        assertFalse(WifiBand.is2g(2485));

        assertEquals(WifiBand.WIFI_5G_DISABLE, WifiBand.classify5g(5179));
        assertEquals(WifiBand.WIFI_5G_BAND1, WifiBand.classify5g(5180));
        assertEquals(WifiBand.WIFI_5G_BAND1, WifiBand.classify5g(5240));
        assertEquals(WifiBand.WIFI_5G_DISABLE, WifiBand.classify5g(5250));
        assertEquals(WifiBand.WIFI_5G_BAND2, WifiBand.classify5g(5260));
        assertEquals(WifiBand.WIFI_5G_BAND2, WifiBand.classify5g(5320));
        assertEquals(WifiBand.WIFI_5G_BAND3, WifiBand.classify5g(5500));
        assertEquals(WifiBand.WIFI_5G_BAND3, WifiBand.classify5g(5700));
        assertEquals(WifiBand.WIFI_5G_BAND4, WifiBand.classify5g(5745));
        assertEquals(WifiBand.WIFI_5G_BAND4, WifiBand.classify5g(5825));
        assertEquals(WifiBand.WIFI_5G_DISABLE, WifiBand.classify5g(5826));

        assertEquals(WifiBand.WIFI_5G_DISABLE, WifiBand.classify6g(5954));
        assertEquals(WifiBand.WIFI_6G_BAND1, WifiBand.classify6g(5955));
        assertEquals(WifiBand.WIFI_6G_BAND1, WifiBand.classify6g(6415));
        assertEquals(WifiBand.WIFI_6G_BAND2, WifiBand.classify6g(6435));
        assertEquals(WifiBand.WIFI_6G_BAND2, WifiBand.classify6g(6515));
        assertEquals(WifiBand.WIFI_6G_BAND3, WifiBand.classify6g(6535));
        assertEquals(WifiBand.WIFI_6G_BAND3, WifiBand.classify6g(6855));
        assertEquals(WifiBand.WIFI_6G_BAND4, WifiBand.classify6g(6875));
        assertEquals(WifiBand.WIFI_6G_BAND4, WifiBand.classify6g(7115));
        assertEquals(WifiBand.WIFI_5G_DISABLE, WifiBand.classify6g(7116));

        assertEquals(0, WifiBand.WIFI_5G_DISABLE.code());
        assertEquals(1, WifiBand.WIFI_5G_BAND1.code());
        assertEquals(4, WifiBand.WIFI_5G_BAND4.code());
        assertEquals(5, WifiBand.WIFI_6G_BAND1.code());
        assertEquals(8, WifiBand.WIFI_6G_BAND4.code());
    }

    @Test
    public void countryMappingMatchesStockXml() {
        WifiSarConfig cfg = WifiSarConfig.macanDefault();
        assertEquals(45, cfg.euCountries().size());
        assertEquals(41, cfg.ceCountries().size());
        assertEquals(19, cfg.fccCountries().size());
        assertEquals(0, cfg.indeCountries().size());
        assertTrue(cfg.isDcSarEnabled());
        assertArrayEquals(new long[] {20L, 40L, 60L}, cfg.dcDutyThresholds());
        assertEquals(10, cfg.dcDutyThresholdOffset());

        assertEquals(CountryGroup.INDIA, cfg.mapCountry("IN"));
        assertEquals(CountryGroup.INDIA, cfg.mapCountry("in"));
        assertEquals(CountryGroup.EU, cfg.mapCountry("DE"));
        assertEquals(CountryGroup.EU, cfg.mapCountry("GB"));
        assertEquals(CountryGroup.EU, cfg.mapCountry("AU"));
        assertEquals(CountryGroup.EU, cfg.mapCountry("NZ"));
        assertEquals(CountryGroup.CE, cfg.mapCountry("JP"));
        assertEquals(CountryGroup.CE, cfg.mapCountry("BR"));
        assertEquals(CountryGroup.CE, cfg.mapCountry("NP"));
        assertEquals(CountryGroup.FCC, cfg.mapCountry("US"));
        assertEquals(CountryGroup.FCC, cfg.mapCountry("CA"));
        assertEquals(CountryGroup.FCC, cfg.mapCountry("VE"));
        assertEquals(CountryGroup.CN, cfg.mapCountry("CN"));
        assertNull(cfg.mapCountry("ZZ"));
        assertNull(cfg.mapCountry(""));
        assertNull(cfg.mapCountry(null));
    }

    @Test
    public void xmlParserMatchesMacanDefaultSchema() throws Exception {
        String xml = "<configs>"
                + "<SarVersion>2.0</SarVersion>"
                + "<regions>"
                + "  <version>V2.18</version>"
                + "  <region list=\"Region CE\">JP,BR</region>"
                + "  <region list=\"Region EU\">DE,AU</region>"
                + "  <region list=\"Region FCC\">US,CA</region>"
                + "</regions>"
                + "<modules>"
                + "  <module hardware=\"Oplus_DC_SAR_Enable\">enable</module>"
                + "  <module hardware=\"Oplus_DC_SAR_Region\">CE,EU,FCC,INDIA</module>"
                + "  <module hardware=\"Oplus_DC_SAR_Duty_Thresholds\">20,40,60</module>"
                + "  <module hardware=\"Oplus_DC_SAR_Duty_Threshold_Offset\">10</module>"
                + "</modules>"
                + "</configs>";
        WifiSarConfig parsed = WifiSarConfig.parseXml(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        assertEquals(CountryGroup.EU, parsed.mapCountry("DE"));
        assertEquals(CountryGroup.EU, parsed.mapCountry("AU"));
        assertEquals(CountryGroup.CE, parsed.mapCountry("BR"));
        assertEquals(CountryGroup.FCC, parsed.mapCountry("US"));
        assertTrue(parsed.isDcSarRegion("EU"));
        assertTrue(parsed.isDcSarRegion("INDIA"));
        assertFalse(parsed.isDcSarRegion("CN"));
        assertArrayEquals(new long[] {20L, 40L, 60L}, parsed.dcDutyThresholds());
        assertEquals(10, parsed.dcDutyThresholdOffset());
    }

    @Test
    public void dcSarHysteresisMatchesStockOplusWifiTxStats() {
        DcSarTracker dc = new DcSarTracker(WifiSarConfig.macanDefault());
        assertEquals(3, dc.getRawDutyState());

        // Ascending below T[0]+offset (30): stays 3
        assertFalse(dc.updateFromDuty(29));
        assertEquals(3, dc.getRawDutyState());

        // Cross 30 -> state 2
        assertTrue(dc.updateFromDuty(30));
        assertEquals(2, dc.getRawDutyState());

        // Drop to 25 (inside hysteresis band 21..29): stays 2
        assertFalse(dc.updateFromDuty(25));
        assertEquals(2, dc.getRawDutyState());

        // Drop to 20 (<= T[0]): recovers to state 3
        assertTrue(dc.updateFromDuty(20));
        assertEquals(3, dc.getRawDutyState());

        // Jump straight to 75 (>= T[2]+10=70): state 0
        assertTrue(dc.updateFromDuty(75));
        assertEquals(0, dc.getRawDutyState());

        // Drop to 65 (inside 61..69 hysteresis band): stays 0
        assertFalse(dc.updateFromDuty(65));
        assertEquals(0, dc.getRawDutyState());

        // Drop to 60 (<= T[2]): state 1
        assertTrue(dc.updateFromDuty(60));
        assertEquals(1, dc.getRawDutyState());

        // Drop to 40 (<= T[1]): state 2
        assertTrue(dc.updateFromDuty(40));
        assertEquals(2, dc.getRawDutyState());

        // Rise to 50 (>= T[1]+10): state 1
        assertTrue(dc.updateFromDuty(50));
        assertEquals(1, dc.getRawDutyState());

        // Rise to 69 (< T[2]+10=70): stays 1
        assertFalse(dc.updateFromDuty(69));
        assertEquals(1, dc.getRawDutyState());

        // Rise to 70 (>= T[2]+10): state 0
        assertTrue(dc.updateFromDuty(70));
        assertEquals(0, dc.getRawDutyState());
    }

    @Test
    public void dcSarRadioDeltaComputationAndGating() {
        DcSarTracker dc = new DcSarTracker(WifiSarConfig.macanDefault());

        // First sample establishes baseline only
        assertFalse(dc.onRadioStatsSample(new DcSarTracker.RadioCounter[] {
            new DcSarTracker.RadioCounter(0, 1000, 100),
            new DcSarTracker.RadioCounter(1, 1000, 100),
        }));
        assertEquals(3, dc.getRawDutyState());

        // Radio 0: 10% duty; Radio 1: 75% duty -> max is 75% -> state 0
        assertTrue(dc.onRadioStatsSample(new DcSarTracker.RadioCounter[] {
            new DcSarTracker.RadioCounter(0, 2000, 200),
            new DcSarTracker.RadioCounter(1, 2000, 850),
        }));
        assertEquals(0, dc.getRawDutyState());

        // Gating checks
        assertEquals(0, dc.getEffectiveDutyState(true, true, false, "EU"));
        assertTrue(dc.updateFromDuty(10)); // back to state 3
        assertEquals(3, dc.getEffectiveDutyState(true, true, false, "EU"));
        assertEquals(0, dc.getEffectiveDutyState(false, true, false, "EU"));
        assertEquals(0, dc.getEffectiveDutyState(true, false, false, "EU"));
        assertEquals(0, dc.getEffectiveDutyState(true, true, true, "EU")); // P2P active -> 0
        assertEquals(0, dc.getEffectiveDutyState(true, true, false, "CN")); // not DC region -> 0
        assertEquals(0, dc.getEffectiveDutyState(true, true, false, ""));

        // Stats unavailable -> safe fallback 00
        dc.setStatsAvailable(false);
        assertEquals(0, dc.getEffectiveDutyState(true, true, false, "EU"));

        // Test config overrides everything
        dc.setTestConfig(true, 2);
        assertEquals(2, dc.getEffectiveDutyState(false, false, true, "CN"));
    }

    @Test
    public void individualBitPositionsMatchStockWifisarCfg() {
        WifiSarEngine engine = new WifiSarEngine(WifiSarConfig.macanDefault());

        // Inactive Wi-Fi -> "0:0:0"
        assertEquals("0", engine.computeIndexBits());
        assertEquals("0:0:0", engine.computePropertyValue());

        // Base active case: EU (010), 2.4G STA, no head/modem/BT, DC stats unavailable (00)
        engine.dcTracker().setStatsAvailable(false);
        engine.setCountryCode("DE");
        engine.setWifiEnabled(true);
        engine.setStaState(true, 2412);
        // Bits: 1 | DC=00 | BT=0 | 6G=0 5G=0 2G=1 | 5GM=0 4GM=0 | HEAD=0 | CC=010
        assertEquals("1000001000010", engine.computeIndexBits());
        assertEquals("1000001000010:1:0", engine.computePropertyValue());

        // Bit 3: ISHEADSAR via AudioManager earpiece
        engine.setAudioManagerHeadSar(true);
        assertEquals("1000001001010", engine.computeIndexBits());
        engine.setAudioManagerHeadSar(false);

        // Bit 3: ISHEADSAR via Settings.Global audio_device_route
        engine.setSettingsHeadSar(true);
        assertEquals("1000001001010", engine.computeIndexBits());
        engine.setSettingsHeadSar(false);

        // Bit 4: ISMODEM4G via data activity, suppressed from clearing during call
        engine.setDataActivity(WifiSarEngine.DATA_ACTIVITY_INOUT);
        assertEquals("1000001010010", engine.computeIndexBits());
        engine.setCallState(WifiSarEngine.CALL_STATE_OFFHOOK);
        engine.setDataActivity(WifiSarEngine.DATA_ACTIVITY_NONE); // ignored while in call
        assertEquals("1000001010010", engine.computeIndexBits());
        engine.setCallState(WifiSarEngine.CALL_STATE_IDLE);
        assertEquals("1000001010010", engine.computeIndexBits()); // mDataOn stayed true
        engine.setDataActivity(WifiSarEngine.DATA_ACTIVITY_NONE);
        assertEquals("1000001000010", engine.computeIndexBits());

        // Bit 5: ISMODEM5G via NR_STATE_CONNECTED
        engine.setNrState(WifiSarEngine.NR_STATE_CONNECTED);
        assertEquals("1000001100010", engine.computeIndexBits());
        engine.setNrState(WifiSarEngine.NR_STATE_RESTRICTED);
        assertEquals("1000001000010", engine.computeIndexBits());

        // Bit 7: ISWIFI5G (Band 3: 5500 MHz) + SoftAP 2G -> DBS enabled
        engine.setStaState(true, 5500);
        engine.setSoftApFrequencies(new int[] {2437});
        assertTrue(engine.isDbsEnabled());
        assertEquals("1000011000010", engine.computeIndexBits());
        assertEquals("1000011000010:1:3", engine.computePropertyValue());

        // Bit 8: ISWIFI6G (Band 2: 6435 MHz) -> 4-field QCOM format
        engine.setStaState(true, 6435);
        engine.setSoftApFrequencies(new int[0]);
        assertFalse(engine.isDbsEnabled());
        assertEquals("1000100000010", engine.computeIndexBits());
        assertEquals("1000100000010:0:0:6", engine.computePropertyValue());

        // Bit 9: ISBTTXING adapter fallback and broadcast override
        engine.setBluetoothAdapterOn(true);
        assertEquals("1001100000010", engine.computeIndexBits());
        engine.setBluetoothTxBroadcast(false);
        assertEquals("1000100000010", engine.computeIndexBits());
        engine.setBluetoothTxBroadcast(true);
        assertEquals("1001100000010", engine.computeIndexBits());
        engine.setBluetoothAdapterOn(false);
        assertEquals("1000100000010", engine.computeIndexBits());

        // Bits 10..11: DCSAR (state 3 = 11, state 1 = 01, state 2 = 10)
        assertFalse(engine.dcTracker().isStatsAvailable());
        assertTrue(engine.describeState().contains("statsOk=false"));
        engine.dcTracker().setStatsAvailable(true);
        assertTrue(engine.dcTracker().isStatsAvailable());
        assertTrue(engine.describeState().contains("statsOk=true"));
        assertEquals("1110100000010", engine.computeIndexBits());
        engine.dcTracker().updateFromDuty(55); // state 1 -> 01
        assertEquals("1010100000010", engine.computeIndexBits());
        engine.dcTracker().updateFromDuty(35); // state 2 -> 10
        assertEquals("1100100000010", engine.computeIndexBits());

        // Unlisted country keeps previous country bits (010) but clears DC region -> DC=00
        engine.setCountryCode("ZZ");
        assertEquals("1000100000010", engine.computeIndexBits());

        // FCC country (US -> 100) + DC active again (state 2 -> 10)
        engine.setCountryCode("US");
        assertEquals("1100100000100", engine.computeIndexBits());

        // Kill switch oplus_wifi_disable_sar == 1 -> index "0"
        engine.setTestModeSarDisabled(true);
        assertEquals("0", engine.computeIndexBits());
    }

    @Test
    public void exhaustiveActiveBitStringsCoverAll960StockWifisarCombinations() {
        // Stock wifisar.cfg has 321 rows per region (IN=000, EU=010, CE=011):
        //   320 active Wi-Fi combos + 1 no-Wi-Fi fallback row = 963 total rows.
        // Active Wi-Fi band masks in wifisar.cfg: 5 combos (2G, 5G, 2G+5G, 6G, 2G+6G).
        // 3 regions x 4 DC x 2 BT x 5 Wi-Fi x 4 Modem x 2 Head = 960 unique active 13-bit strings.
        String[] countries = {"IN", "DE", "JP"}; // 000, 010, 011
        int[][] wifiBandCases = {
            {2412, 0},     // 2G only (001)
            {5180, 0},     // 5G only (010)
            {2412, 5180},  // 2G + 5G (011)
            {5955, 0},     // 6G only (100)
            {2412, 5955},  // 2G + 6G (101)
        };

        Set<String> generated = new HashSet<>();
        for (String cc : countries) {
            for (int dc = 0; dc < 4; dc++) {
                for (int bt = 0; bt < 2; bt++) {
                    for (int[] bands : wifiBandCases) {
                        for (int m5 = 0; m5 < 2; m5++) {
                            for (int m4 = 0; m4 < 2; m4++) {
                                for (int head = 0; head < 2; head++) {
                                    WifiSarEngine e = new WifiSarEngine(
                                            WifiSarConfig.macanDefault());
                                    e.setCountryCode(cc);
                                    e.setWifiEnabled(true);
                                    e.setStaState(true, bands[0]);
                                    e.setSoftApFrequencies(
                                            bands[1] != 0 ? new int[] {bands[1]} : new int[0]);
                                    e.dcTracker().setTestConfig(true, dc);
                                    e.setBluetoothAdapterOn(bt == 1);
                                    e.setNrState(m5 == 1
                                            ? WifiSarEngine.NR_STATE_CONNECTED
                                            : WifiSarEngine.NR_STATE_NONE);
                                    e.setCallState(m4 == 1
                                            ? WifiSarEngine.CALL_STATE_OFFHOOK
                                            : WifiSarEngine.CALL_STATE_IDLE);
                                    e.setAudioManagerHeadSar(head == 1);

                                    String bits = e.computeIndexBits();
                                    assertEquals(13, bits.length());
                                    assertEquals('1', bits.charAt(0));
                                    generated.add(bits);
                                }
                            }
                        }
                    }
                }
            }
        }
        assertEquals(960, generated.size());
    }
}
