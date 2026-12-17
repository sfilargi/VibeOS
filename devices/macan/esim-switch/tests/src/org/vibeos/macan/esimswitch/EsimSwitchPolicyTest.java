// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.esimswitch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

public class EsimSwitchPolicyTest {
    private static final class FakeOps implements EsimSwitchPolicy.SwitchOps {
        final List<String> log = new ArrayList<>();
        int gpio = EsimSwitchContract.GPIO_ESIM;
        int setting = EsimSwitchContract.GPIO_ESIM;
        boolean seOpenResult = true;
        boolean modemNotifySucceeds = true;
        boolean halSetSucceeds = true;
        boolean slotMappingSucceeds = true;
        boolean disableProfileSucceeds = true;
        int sim2ReadyAfterPolls = 1;
        int polls = 0;
        Collection<SlotMappingSpec.Entry> currentMapping = SlotMappingSpec.SEP_PSIM_AND_EUICC;
        List<EsimSwitchPolicy.ActiveProfile> activeProfiles = Collections.emptyList();

        @Override
        public int getEsimGpio() {
            log.add("getEsimGpio");
            return gpio;
        }

        @Override
        public int setEsimGpio(int value) {
            log.add("setEsimGpio:" + value);
            if (!halSetSucceeds) {
                return -1;
            }
            gpio = value;
            return value;
        }

        @Override
        public boolean notifyModemEsimStatus(int value) {
            log.add("notifyModem:" + value);
            return modemNotifySucceeds;
        }

        @Override
        public boolean openEseWakeChannel() {
            log.add("openEse");
            return seOpenResult;
        }

        @Override
        public void closeEseWakeChannel() {
            log.add("closeEse");
        }

        @Override
        public Collection<SlotMappingSpec.Entry> getSimSlotMapping() {
            log.add("getSlotMapping");
            return currentMapping;
        }

        @Override
        public boolean setSimSlotMapping(List<SlotMappingSpec.Entry> mapping) {
            int g = SlotMappingSpec.gpioForMapping(mapping);
            log.add("setSlotMapping:" + g);
            if (slotMappingSucceeds) {
                currentMapping = mapping;
            }
            return slotMappingSucceeds;
        }

        @Override
        public List<EsimSwitchPolicy.ActiveProfile> getActiveEmbeddedSubscriptions() {
            log.add("getActiveEmbedded");
            return activeProfiles;
        }

        @Override
        public boolean disableEmbeddedSubscription(int subscriptionId, int portIndex) {
            log.add("disableSub:" + subscriptionId + ":" + portIndex);
            return disableProfileSucceeds;
        }

        @Override
        public boolean isPhysicalSim2Ready() {
            polls++;
            log.add("pollSim2:" + polls);
            return polls >= sim2ReadyAfterPolls;
        }

        @Override
        public int readSwitchStatusSetting() {
            return setting;
        }

        @Override
        public void writeSwitchStatusSetting(int value) {
            log.add("writeSetting:" + value);
            setting = value;
        }

        @Override
        public void sleepMs(long millis) {
            log.add("sleep:" + millis);
        }
    }

    @Test
    public void supportCheckMatchesMacanAndRejectsSingleSim() {
        assertTrue(EsimSwitchPolicy.isSwitchSupported("2", 2, 2));
        assertFalse(EsimSwitchPolicy.isSwitchSupported("1", 2, 2));
        assertFalse(EsimSwitchPolicy.isSwitchSupported("2", 1, 2));
        assertFalse(EsimSwitchPolicy.isSwitchSupported("2", 2, 1));
        assertFalse(EsimSwitchPolicy.isSwitchSupported("", 2, 2));
    }

    @Test
    public void resolveCurrentGpioPrefersHalThenSettingThenDefault() {
        assertEquals(0, EsimSwitchPolicy.resolveCurrentGpio(0, 1));
        assertEquals(1, EsimSwitchPolicy.resolveCurrentGpio(1, 0));
        assertEquals(0, EsimSwitchPolicy.resolveCurrentGpio(-1, 0));
        assertEquals(1, EsimSwitchPolicy.resolveCurrentGpio(-1, -1));
    }

    @Test
    public void preSwitchGuardsOrderAndBehavior() {
        assertEquals(EsimSwitchPolicy.GuardResult.BLOCKED_NOT_SYSTEM_USER,
                EsimSwitchPolicy.checkCanSwitch(false, false, false, false, 1000, 0, 1, 0));
        assertEquals(EsimSwitchPolicy.GuardResult.BLOCKED_FAST_CLICK,
                EsimSwitchPolicy.checkCanSwitch(true, false, false, false, 1400, 1000, 1, 0));
        assertEquals(EsimSwitchPolicy.GuardResult.BLOCKED_BUSY,
                EsimSwitchPolicy.checkCanSwitch(true, false, false, true, 2000, 1000, 1, 0));
        assertEquals(EsimSwitchPolicy.GuardResult.BLOCKED_IN_CALL,
                EsimSwitchPolicy.checkCanSwitch(true, true, false, false, 2000, 1000, 1, 0));
        assertEquals(EsimSwitchPolicy.GuardResult.BLOCKED_AIRPLANE_MODE,
                EsimSwitchPolicy.checkCanSwitch(true, false, true, false, 2000, 1000, 1, 0));
        assertEquals(EsimSwitchPolicy.GuardResult.NO_OP_ALREADY_IN_STATE,
                EsimSwitchPolicy.checkCanSwitch(true, false, false, false, 2000, 1000, 1, 1));
        assertEquals(EsimSwitchPolicy.GuardResult.ALLOWED,
                EsimSwitchPolicy.checkCanSwitch(true, false, false, false, 2000, 1000, 1, 0));
    }

    @Test
    public void enableConfirmationDialogChoosesMigrationTipOnlyWhenSlot2PresentAndSlot1Empty() {
        assertEquals(EsimSwitchPolicy.EnableDialogVariant.MIGRATION_TIP,
                EsimSwitchPolicy.chooseEnableDialog(false, true));
        assertEquals(EsimSwitchPolicy.EnableDialogVariant.SIM2_UNAVAILABLE,
                EsimSwitchPolicy.chooseEnableDialog(true, true));
        assertEquals(EsimSwitchPolicy.EnableDialogVariant.SIM2_UNAVAILABLE,
                EsimSwitchPolicy.chooseEnableDialog(true, false));
        assertEquals(EsimSwitchPolicy.EnableDialogVariant.SIM2_UNAVAILABLE,
                EsimSwitchPolicy.chooseEnableDialog(false, false));
    }

    @Test
    public void profileDisableTimeoutExceedsOpenEuiccSwitchTimeout() {
        assertTrue(EsimSwitchContract.PROFILE_DISABLE_TIMEOUT_MS >= 35000L);
    }

    @Test
    public void preExecuteGuardsCatchInCallAndAirplaneMode() {
        assertEquals(EsimSwitchPolicy.SwitchResult.BLOCKED_IN_CALL,
                EsimSwitchPolicy.checkPreExecuteGuards(true, false));
        assertEquals(EsimSwitchPolicy.SwitchResult.BLOCKED_IN_CALL,
                EsimSwitchPolicy.checkPreExecuteGuards(true, true));
        assertEquals(EsimSwitchPolicy.SwitchResult.BLOCKED_AIRPLANE_MODE,
                EsimSwitchPolicy.checkPreExecuteGuards(false, true));
        assertNull(EsimSwitchPolicy.checkPreExecuteGuards(false, false));
    }

    @Test
    public void disableEsimDeactivatesActiveProfileThenSwitchesGpioAndMapping() {
        FakeOps ops = new FakeOps();
        ops.gpio = EsimSwitchContract.GPIO_ESIM;
        ops.activeProfiles = List.of(new EsimSwitchPolicy.ActiveProfile(42, 0));
        ops.sim2ReadyAfterPolls = 2;

        EsimSwitchPolicy.SwitchResult res =
                EsimSwitchPolicy.executeSwitch(EsimSwitchContract.GPIO_PSIM2, ops);

        assertEquals(EsimSwitchPolicy.SwitchResult.SUCCESS, res);
        assertEquals(0, ops.gpio);
        assertEquals(0, ops.setting);
        assertEquals(List.of(
                "getEsimGpio",
                "getActiveEmbedded",
                "disableSub:42:0",
                "openEse",
                "notifyModem:0",
                "setEsimGpio:0",
                "setSlotMapping:0",
                "closeEse",
                "writeSetting:0",
                "pollSim2:1",
                "sleep:500",
                "pollSim2:2"
        ), ops.log);
    }

    @Test
    public void disableEsimAbortsBeforeHardwareTouchIfProfileDisableFails() {
        FakeOps ops = new FakeOps();
        ops.gpio = EsimSwitchContract.GPIO_ESIM;
        ops.setting = EsimSwitchContract.GPIO_ESIM;
        ops.activeProfiles = List.of(new EsimSwitchPolicy.ActiveProfile(42, 0));
        ops.disableProfileSucceeds = false;

        EsimSwitchPolicy.SwitchResult res =
                EsimSwitchPolicy.executeSwitch(EsimSwitchContract.GPIO_PSIM2, ops);

        assertEquals(EsimSwitchPolicy.SwitchResult.FAILED_DISABLE_PROFILE, res);
        assertEquals(1, ops.gpio);
        assertEquals(1, ops.setting);
        assertEquals(List.of(
                "getEsimGpio",
                "getActiveEmbedded",
                "disableSub:42:0"
        ), ops.log);
    }

    @Test
    public void unknownInitialGpioFailsBeforeDisablingActiveProfile() {
        FakeOps ops = new FakeOps();
        ops.gpio = EsimSwitchContract.GPIO_UNKNOWN;
        ops.activeProfiles = List.of(new EsimSwitchPolicy.ActiveProfile(42, 0));

        EsimSwitchPolicy.SwitchResult res =
                EsimSwitchPolicy.executeSwitch(EsimSwitchContract.GPIO_PSIM2, ops);

        assertEquals(EsimSwitchPolicy.SwitchResult.FAILED_HAL_GPIO, res);
        assertEquals(List.of("getEsimGpio"), ops.log);
    }

    @Test
    public void enableEsimRunsSn220uWakeGpioAndSlotMapping() {
        FakeOps ops = new FakeOps();
        ops.gpio = EsimSwitchContract.GPIO_PSIM2;
        ops.setting = EsimSwitchContract.GPIO_PSIM2;
        ops.currentMapping = SlotMappingSpec.SEP_TWO_PSIM;

        EsimSwitchPolicy.SwitchResult res =
                EsimSwitchPolicy.executeSwitch(EsimSwitchContract.GPIO_ESIM, ops);

        assertEquals(EsimSwitchPolicy.SwitchResult.SUCCESS, res);
        assertEquals(1, ops.gpio);
        assertEquals(1, ops.setting);
        assertEquals(List.of(
                "getEsimGpio",
                "openEse",
                "notifyModem:1",
                "setEsimGpio:1",
                "setSlotMapping:1",
                "closeEse",
                "writeSetting:1"
        ), ops.log);
    }

    @Test
    public void enableEsimAbortsIfSn220uWakeFails() {
        FakeOps ops = new FakeOps();
        ops.gpio = EsimSwitchContract.GPIO_PSIM2;
        ops.setting = EsimSwitchContract.GPIO_PSIM2;
        ops.seOpenResult = false;

        EsimSwitchPolicy.SwitchResult res =
                EsimSwitchPolicy.executeSwitch(EsimSwitchContract.GPIO_ESIM, ops);

        assertEquals(EsimSwitchPolicy.SwitchResult.FAILED_SE_WAKE, res);
        assertEquals(0, ops.gpio);
        assertEquals(0, ops.setting);
        assertFalse(ops.log.contains("setEsimGpio:1"));
    }

    @Test
    public void disableEsimStillProceedsIfSn220uWakeFails() {
        FakeOps ops = new FakeOps();
        ops.gpio = EsimSwitchContract.GPIO_ESIM;
        ops.seOpenResult = false;
        ops.sim2ReadyAfterPolls = 1;

        EsimSwitchPolicy.SwitchResult res =
                EsimSwitchPolicy.executeSwitch(EsimSwitchContract.GPIO_PSIM2, ops);

        assertEquals(EsimSwitchPolicy.SwitchResult.SUCCESS, res);
        assertEquals(0, ops.gpio);
        assertFalse(ops.log.contains("closeEse"));
    }

    @Test
    public void slotMappingFailureRollsBackGpioAndModemWhileWakeChannelOpen() {
        FakeOps ops = new FakeOps();
        ops.gpio = EsimSwitchContract.GPIO_PSIM2;
        ops.setting = EsimSwitchContract.GPIO_PSIM2;
        ops.currentMapping = SlotMappingSpec.SEP_TWO_PSIM;
        ops.slotMappingSucceeds = false;

        EsimSwitchPolicy.SwitchResult res =
                EsimSwitchPolicy.executeSwitch(EsimSwitchContract.GPIO_ESIM, ops);

        assertEquals(EsimSwitchPolicy.SwitchResult.FAILED_SLOT_MAPPING, res);
        assertEquals(EsimSwitchContract.GPIO_PSIM2, ops.gpio);
        assertEquals(EsimSwitchContract.GPIO_PSIM2, ops.setting);
        assertEquals(List.of(
                "getEsimGpio",
                "openEse",
                "notifyModem:1",
                "setEsimGpio:1",
                "setSlotMapping:1",
                "setEsimGpio:0",
                "notifyModem:0",
                "closeEse"
        ), ops.log);
    }

    @Test
    public void modemNotifyFailureAbortsBeforeGpioAndClosesWakeChannel() {
        FakeOps ops = new FakeOps();
        ops.gpio = EsimSwitchContract.GPIO_PSIM2;
        ops.setting = EsimSwitchContract.GPIO_PSIM2;
        ops.modemNotifySucceeds = false;

        EsimSwitchPolicy.SwitchResult res =
                EsimSwitchPolicy.executeSwitch(EsimSwitchContract.GPIO_ESIM, ops);

        assertEquals(EsimSwitchPolicy.SwitchResult.FAILED_MODEM_NOTIFY, res);
        assertEquals(EsimSwitchContract.GPIO_PSIM2, ops.gpio);
        assertEquals(EsimSwitchContract.GPIO_PSIM2, ops.setting);
        assertEquals(List.of(
                "getEsimGpio",
                "openEse",
                "notifyModem:1",
                "closeEse"
        ), ops.log);
    }

    @Test
    public void halGpioFailureRollsBackModemNotificationAndStopsBeforeSlotMapping() {
        FakeOps ops = new FakeOps();
        ops.gpio = EsimSwitchContract.GPIO_PSIM2;
        ops.setting = EsimSwitchContract.GPIO_PSIM2;
        ops.halSetSucceeds = false;

        EsimSwitchPolicy.SwitchResult res =
                EsimSwitchPolicy.executeSwitch(EsimSwitchContract.GPIO_ESIM, ops);

        assertEquals(EsimSwitchPolicy.SwitchResult.FAILED_HAL_GPIO, res);
        assertEquals(EsimSwitchContract.GPIO_PSIM2, ops.setting);
        assertEquals(List.of(
                "getEsimGpio",
                "openEse",
                "notifyModem:1",
                "setEsimGpio:1",
                "notifyModem:0",
                "closeEse"
        ), ops.log);
    }

    @Test
    public void bootReconciliationSyncsSettingAndRealignsMismatchedModem() {
        FakeOps ops = new FakeOps();
        ops.gpio = EsimSwitchContract.GPIO_PSIM2;
        ops.setting = EsimSwitchContract.GPIO_ESIM;
        ops.currentMapping = SlotMappingSpec.SEP_PSIM_AND_EUICC;

        assertTrue(EsimSwitchPolicy.reconcileAtBoot(ops));
        assertEquals(0, ops.setting);
        assertEquals(SlotMappingSpec.SEP_TWO_PSIM, ops.currentMapping);

        // Second call is a no-op once aligned.
        ops.log.clear();
        assertFalse(EsimSwitchPolicy.reconcileAtBoot(ops));
        assertFalse(ops.log.contains("setSlotMapping:0"));
    }
}
