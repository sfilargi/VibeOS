/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.alarm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class OplusAlarmAlignmentPolicyTest {

    private static final long MIN = 60_000L;
    private static final long HOUR = 60L * MIN;

    private static OplusAlarmAlignmentPolicy.Config sStockConfig;

    private static File stagedStockXml() {
        final String top = System.getProperty("vibeos.top", ".");
        return new File(top,
                "vendor/oneplus/macan/ports/my_stock/oplus/sys_alarm_filterpackages_list.xml");
    }

    @BeforeClass
    public static void loadStockConfig() throws IOException {
        final File staged = stagedStockXml();
        if (staged.isFile()) {
            sStockConfig = OplusAlarmAlignmentPolicy.loadConfig(staged);
        } else {
            // Minimal fixture if running before `vos blobs ports` stages the stock XML.
            final String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                    + "<filter-conf>\n"
                    + "  <version>20260114</version>\n"
                    + "  <AlignInterval>5</AlignInterval>\n"
                    + "  <UidWhiteArray>1000</UidWhiteArray>\n"
                    + "  <UidWhiteArray>1001</UidWhiteArray>\n"
                    + "  <KeyArray>clock</KeyArray>\n"
                    + "  <KeyArray>alarm</KeyArray>\n"
                    + "  <KeyArray>calendar</KeyArray>\n"
                    + "  <PkgWhiteArray>com.android.cts.app</PkgWhiteArray>\n"
                    + "  <PkgWhiteArray>com.android.cts.stub</PkgWhiteArray>\n"
                    + "  <PkgWhiteArray>com.android.mms</PkgWhiteArray>\n"
                    + "  <PkgWhiteArray>com.android.systemui</PkgWhiteArray>\n"
                    + "  <PkgPlusWhiteArray>com.oplus.metis#timer.service.alarm.is.exact</PkgPlusWhiteArray>\n"
                    + "  <AlignWhiteArray>org.telegram.messenger</AlignWhiteArray>\n"
                    + "  <AlignWhiteArray>com.spotify.mobile.android.ui</AlignWhiteArray>\n"
                    + "  <AlignWhiteArray>com.google.android.gm</AlignWhiteArray>\n"
                    + "  <AlignEnforcedWhiteArray>com.android.bluetooth</AlignEnforcedWhiteArray>\n"
                    + "  <AlignEnforcedWhiteArray>com.android.bluetooth.services</AlignEnforcedWhiteArray>\n"
                    + "  <AlignEnforcedWhiteArray>org.thoughtcrime.securesms</AlignEnforcedWhiteArray>\n"
                    + "</filter-conf>\n";
            sStockConfig = OplusAlarmAlignmentPolicy.parseConfig(
                    new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        }
    }

    @Test
    public void parsesStockAlarmFilterXmlCompletely() throws IOException {
        final File staged = stagedStockXml();
        org.junit.Assume.assumeTrue(
                "Staged stock XML not present (run `./vos blobs ports macan`)",
                staged.isFile());
        final OplusAlarmAlignmentPolicy.Config cfg = OplusAlarmAlignmentPolicy.loadConfig(staged);

        assertEquals(20260114L, cfg.version);
        assertEquals(5L * MIN, cfg.alignIntervalMs);
        assertEquals(15L * MIN, cfg.acmeAlignIntervalMs);
        assertEquals(30L * MIN, cfg.acmeScreenOffDelayMs);
        assertEquals(2, cfg.uidWhiteList.size());
        assertTrue(cfg.uidWhiteList.contains(1000));
        assertTrue(cfg.uidWhiteList.contains(1001));
        assertEquals(3, cfg.keyList.size());
        assertTrue(cfg.keyList.contains("clock"));
        assertTrue(cfg.keyList.contains("alarm"));
        assertTrue(cfg.keyList.contains("calendar"));
        assertEquals(64, cfg.pkgWhiteList.size());
        assertTrue(cfg.pkgWhiteList.contains("com.android.cts.app"));
        assertTrue(cfg.pkgWhiteList.contains("com.android.cts.stub"));
        assertTrue(cfg.pkgWhiteList.contains("com.android.mms"));
        assertTrue(cfg.pkgWhiteList.contains("com.android.systemui"));
        assertTrue(cfg.pkgWhiteList.contains("com.android.providers.calendar"));
        assertTrue(cfg.pkgWhiteList.contains("com.google.android.networkstack"));
        assertEquals(2, cfg.pkgPlusWhiteList.size());
        assertTrue(OplusAlarmAlignmentPolicy.isPkgPlusExempt(
                cfg, "com.oplus.metis", "timer.service.alarm.is.exact"));
        assertFalse(OplusAlarmAlignmentPolicy.isPkgPlusExempt(
                cfg, "com.oplus.metis", "unrelated.action"));
        assertEquals(114, cfg.alignWhiteList.size());
        assertTrue(cfg.alignWhiteList.contains("org.telegram.messenger"));
        assertTrue(cfg.alignWhiteList.contains("com.spotify.mobile.android.ui"));
        assertTrue(cfg.alignWhiteList.contains("com.snapchat.android"));
        assertTrue(cfg.alignWhiteList.contains("com.twitter.android"));
        assertTrue(cfg.alignWhiteList.contains("com.ubercab"));
        assertTrue(cfg.alignWhiteList.contains("com.google.android.gm"));
        assertTrue(cfg.alignWhiteList.contains("com.truecaller"));
        assertFalse("com.whatsapp is not in stock AlignWhiteArray",
                cfg.alignWhiteList.contains("com.whatsapp"));
        assertEquals(3, cfg.alignEnforcedWhiteList.size());
        assertTrue(cfg.alignEnforcedWhiteList.contains("com.android.bluetooth"));
        assertTrue(cfg.alignEnforcedWhiteList.contains("com.android.bluetooth.services"));
        assertTrue(cfg.alignEnforcedWhiteList.contains("org.thoughtcrime.securesms"));
    }

    @Test
    public void parseRejectsMissingFileOrMissingInterval() {
        try {
            OplusAlarmAlignmentPolicy.loadConfig(new File("/nonexistent/sys_alarm_filter.xml"));
            fail("Expected IOException for missing file");
        } catch (IOException expected) {
            // expected
        }
        try {
            OplusAlarmAlignmentPolicy.parseConfig(new ByteArrayInputStream(
                    "<filter-conf><version>1</version></filter-conf>"
                            .getBytes(StandardCharsets.UTF_8)));
            fail("Expected IOException when <AlignInterval> is missing");
        } catch (IOException expected) {
            // expected
        }
    }

    @Test
    public void extractAlarmTagStripsAlarmPrefixes() {
        assertEquals("my.listener",
                OplusAlarmAlignmentPolicy.extractAlarmTag("my.listener", "*walarm*:other"));
        assertEquals("timer.service.alarm.is.exact",
                OplusAlarmAlignmentPolicy.extractAlarmTag(null, "*walarm*:timer.service.alarm.is.exact"));
        assertEquals("com.example.ACTION",
                OplusAlarmAlignmentPolicy.extractAlarmTag("", "*alarm*:com.example.ACTION"));
        assertEquals("plain.tag",
                OplusAlarmAlignmentPolicy.extractAlarmTag(null, "plain.tag"));
    }

    @Test
    public void wakeFromIdleDowngradedOnlyForThirdPartyApps() {
        final int wakeFlags = OplusAlarmAlignmentPolicy.FLAG_WAKE_FROM_IDLE
                | OplusAlarmAlignmentPolicy.FLAG_STANDALONE;

        // Third-party app: stripped FLAG_WAKE_FROM_IDLE, added FLAG_ALLOW_WHILE_IDLE_UNRESTRICTED.
        final int adjusted = OplusAlarmAlignmentPolicy.adjustWakeFromIdleFlags(
                wakeFlags, 10234, false);
        assertEquals(0, adjusted & OplusAlarmAlignmentPolicy.FLAG_WAKE_FROM_IDLE);
        assertTrue((adjusted & OplusAlarmAlignmentPolicy.FLAG_ALLOW_WHILE_IDLE_UNRESTRICTED) != 0);
        assertTrue((adjusted & OplusAlarmAlignmentPolicy.FLAG_STANDALONE) != 0);

        // System app and core UID keep FLAG_WAKE_FROM_IDLE untouched.
        assertEquals(wakeFlags, OplusAlarmAlignmentPolicy.adjustWakeFromIdleFlags(
                wakeFlags, 10050, true));
        assertEquals(wakeFlags, OplusAlarmAlignmentPolicy.adjustWakeFromIdleFlags(
                wakeFlags, 1000, false));
        assertEquals(wakeFlags, OplusAlarmAlignmentPolicy.adjustWakeFromIdleFlags(
                wakeFlags, 1001, false));

        // Alarms without FLAG_WAKE_FROM_IDLE are untouched.
        assertEquals(0, OplusAlarmAlignmentPolicy.adjustWakeFromIdleFlags(0, 10234, false));
    }

    @Test
    public void alignCeilingSnapsToNextGridWithoutFiringEarly() {
        final long fiveMin = sStockConfig.alignIntervalMs;
        final long fifteenMin = sStockConfig.acmeAlignIntervalMs;

        // Exact boundary stays unchanged.
        assertEquals(10 * MIN, OplusAlarmAlignmentPolicy.alignCeiling(10 * MIN, 2 * MIN, fiveMin));
        // Mid-window snaps up to next 5-minute tick (never earlier than requested).
        assertEquals(10 * MIN, OplusAlarmAlignmentPolicy.alignCeiling(5 * MIN + 1, 2 * MIN, fiveMin));
        assertEquals(10 * MIN, OplusAlarmAlignmentPolicy.alignCeiling(9 * MIN + 59_000L, 2 * MIN, fiveMin));
        // Requested time in the past snaps forward relative to nowElapsed.
        assertEquals(15 * MIN, OplusAlarmAlignmentPolicy.alignCeiling(3 * MIN, 12 * MIN + 1, fiveMin));
        // ACME 15-minute grid.
        assertEquals(30 * MIN, OplusAlarmAlignmentPolicy.alignCeiling(16 * MIN, 15 * MIN, fifteenMin));
        // Overflow safety.
        assertEquals(Long.MAX_VALUE, OplusAlarmAlignmentPolicy.alignCeiling(
                Long.MAX_VALUE - 10L, 0L, fiveMin));
        // Invalid interval.
        assertEquals(0L, OplusAlarmAlignmentPolicy.alignCeiling(10 * MIN, 0L, 0L));
    }

    @Test
    public void normalModeAlignsThirdPartyInexactAlarmsWhenScreenOffUnplugged() {
        final long now = 10 * MIN;
        final long req = 11 * MIN + 12_000L;

        // Screen off, unplugged -> aligns to 15 min boundary.
        assertEquals(15 * MIN, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, /* screenInteractive */ false, /* charging */ false,
                /* acmeActive */ false, 10200, /* isSystemApp */ false,
                "com.example.news", null, /* flags */ 0, /* hasAlarmClock */ false,
                /* isPowerSaveWhitelisted */ false, /* alreadyAligned */ false));

        // Null config -> fail safe, no alignment.
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                null, req, now, false, false, false, 10200, false,
                "com.example.news", null, 0, false, false, false));

        // Screen on -> cleared (0).
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, /* screenInteractive */ true, /* charging */ false,
                false, 10200, false, "com.example.news", null, 0, false, false, false));

        // Charging -> cleared (0).
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, /* screenInteractive */ false, /* charging */ true,
                false, 10200, false, "com.example.news", null, 0, false, false, false));
    }

    @Test
    public void exemptionsAreRespectedInNormalAndAcmeModes() {
        final long now = 10 * MIN;
        final long req = 11 * MIN;

        // Alarm clock is always exempt (even in ACME).
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, true, 10200, false, "com.example.app",
                null, 0, /* hasAlarmClock */ true, false, false));

        // FLAG_IDLE_UNTIL is always exempt.
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, true, 10200, false, "com.example.app",
                null, OplusAlarmAlignmentPolicy.FLAG_IDLE_UNTIL, false, false, false));

        // Core UIDs (1000, 1001) are always exempt.
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, true, 1000, true, "android",
                null, 0, false, false, false));

        // Keyword packages (clock/alarm/calendar) & enforced whitelist (Bluetooth/Signal) exempt even in ACME.
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, true, 10200, false, "com.my.AlarmClock",
                null, 0, false, false, false));
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, true, 10201, false, "org.thoughtcrime.securesms",
                null, 0, false, false, false));
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, true, 10202, true, "com.android.bluetooth",
                null, 0, false, false, false));

        // Normal mode spares FLAG_STANDALONE, Doze-whitelisted, PkgWhiteArray (CTS, mms),
        // PkgPlusWhiteArray (matching action), and AlignWhiteArray (Spotify, Telegram, Gmail).
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, false, 10203, false, "com.example.exact",
                null, OplusAlarmAlignmentPolicy.FLAG_STANDALONE, false, false, false));
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, false, 10204, false, "com.example.exempt",
                null, 0, false, /* isPowerSaveWhitelisted */ true, false));
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, false, 10205, false, "com.android.cts.app",
                null, 0, false, false, false));
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, false, 10206, false,
                "com.spotify.mobile.android.ui", null, 0, false, false, false));
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, false, 10207, false, "com.oplus.metis",
                "timer.service.alarm.is.exact", 0, false, false, false));
        // Non-matching PkgPlusWhiteArray action is aligned.
        assertEquals(15 * MIN, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, false, 10207, false, "com.oplus.metis",
                "other.action", 0, false, false, false));

        // ACME mode aligns third-party exact & whitelisted alarms onto 15-min grid,
        // while still sparing system exact/whitelisted alarms.
        assertEquals(15 * MIN, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, /* acmeActive */ true, 10203,
                /* isSystemApp */ false, "com.example.exact", null,
                OplusAlarmAlignmentPolicy.FLAG_STANDALONE, false, true, false));
        assertEquals(15 * MIN, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, /* acmeActive */ true, 10206,
                /* isSystemApp */ false, "com.spotify.mobile.android.ui", null,
                0, false, false, false));
        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, /* acmeActive */ true, 10050,
                /* isSystemApp */ true, "com.android.systemui", null,
                OplusAlarmAlignmentPolicy.FLAG_STANDALONE, false, true, false));
    }

    @Test
    public void horizonCutoffSkipsAlarmsBeyond24HoursUnlessAlreadyAligned() {
        final long now = 10 * MIN;
        final long farReq = now + 24 * HOUR + MIN;

        assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, farReq, now, false, false, false, 10200, false, "com.example.news",
                null, 0, false, false, /* alreadyAligned */ false));

        final long aligned = OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, farReq, now, false, false, false, 10200, false, "com.example.news",
                null, 0, false, false, /* alreadyAligned */ true);
        assertTrue(aligned >= farReq);
        assertEquals(0L, aligned % sStockConfig.alignIntervalMs);
    }

    @Test
    public void acmeRequiresScreenOffUnpluggedOfflineFor30Minutes() {
        assertFalse(OplusAlarmAlignmentPolicy.shouldActivateAcme(
                sStockConfig, false, false, false, 29 * MIN));
        assertTrue(OplusAlarmAlignmentPolicy.shouldActivateAcme(
                sStockConfig, false, false, false, 30 * MIN));
        assertFalse(OplusAlarmAlignmentPolicy.shouldActivateAcme(
                sStockConfig, true, false, false, 60 * MIN));
        assertFalse(OplusAlarmAlignmentPolicy.shouldActivateAcme(
                sStockConfig, false, true, false, 60 * MIN));
        assertFalse(OplusAlarmAlignmentPolicy.shouldActivateAcme(
                sStockConfig, false, false, true, 60 * MIN));
        assertFalse(OplusAlarmAlignmentPolicy.shouldActivateAcme(
                null, false, false, false, 60 * MIN));
    }

    @Test
    public void multiUserCoreUidsAreExemptWhileSecondaryUserAppsAreAligned() {
        final long now = 10 * MIN;
        final long req = 11 * MIN;
        final int wakeFlags = OplusAlarmAlignmentPolicy.FLAG_WAKE_FROM_IDLE
                | OplusAlarmAlignmentPolicy.FLAG_STANDALONE;

        // Secondary user (user 10) core UIDs: system=1001000, phone=1001001, bluetooth=1001002.
        for (int coreUid : new int[] {1001000, 1001001, 1001002}) {
            assertTrue(OplusAlarmAlignmentPolicy.isCoreUid(coreUid));
            assertEquals(wakeFlags, OplusAlarmAlignmentPolicy.adjustWakeFromIdleFlags(
                    wakeFlags, coreUid, false));
            assertEquals(0L, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                    sStockConfig, req, now, false, false, true, coreUid, false,
                    "com.android.phone", null, 0, false, false, false));
        }

        // Secondary user third-party app (user 10, appId 10200 -> uid 1010200) is NOT core.
        final int user10AppUid = 1010200;
        assertFalse(OplusAlarmAlignmentPolicy.isCoreUid(user10AppUid));
        final int adjusted = OplusAlarmAlignmentPolicy.adjustWakeFromIdleFlags(
                wakeFlags, user10AppUid, false);
        assertEquals(0, adjusted & OplusAlarmAlignmentPolicy.FLAG_WAKE_FROM_IDLE);
        assertEquals(15 * MIN, OplusAlarmAlignmentPolicy.computeAlignedElapsed(
                sStockConfig, req, now, false, false, false, user10AppUid, false,
                "com.example.news", null, 0, false, false, false));
    }
}
