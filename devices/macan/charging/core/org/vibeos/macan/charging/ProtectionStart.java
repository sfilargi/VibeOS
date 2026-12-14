// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import java.util.ArrayList;
import java.util.List;

/**
 * The HAL writes of Protection.start(), in order, so that the order can be tested. Stock
 * releases the Smart charging slot (callname 2) first, at every start of its controller
 * (x8/f msg 0: X(false, 0) -> msg 8 -> n.T2(0, 0) -> K(5, "4++0+80+0+80")), before the
 * limit state of x8/k msg 100 is written. A hold that an earlier process left in the HAL's
 * arbiter is thereby gone; the limit's own hold (same slot, flag 5) is re-applied by the
 * first battery event (holdLimitIfDue) when it is due.
 */
final class ProtectionStart {
    static final class Call {
        final int flag;
        final String extra;

        Call(int flag, String extra) {
            this.flag = flag;
            this.extra = extra;
        }

        @Override
        public String toString() {
            return flag + ":" + extra;
        }
    }

    private ProtectionStart() {
    }

    static List<Call> calls(boolean eco, int limitSwitch, int limitLevel, boolean resumeOn) {
        List<Call> l = new ArrayList<>();
        l.add(new Call(ChgConfig.SET_CHG_UP_LIMIT_VALUE, ChgConfig.smartHold(false)));
        l.add(new Call(ChgConfig.SET_CHG_UP_LIMIT_STATE, ChgConfig.chgUpLimitState(limitSwitch, limitLevel)));
        if (eco) {
            l.add(new Call(ChgConfig.SET_RECHG_SOC_EN, ChgConfig.rechgSoc(resumeOn)));
        }
        return l;
    }
}
