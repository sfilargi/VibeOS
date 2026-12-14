// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.junit.Test;

/** Review of release 11, findings 1 and 6. */
public class ProtectionStartTest {
    @Test
    public void startReleasesSmartSlotBeforeAnythingElse() {
        List<ProtectionStart.Call> c = ProtectionStart.calls(true, 1, 80, true);
        assertEquals("5:4++0+80+0+80", c.get(0).toString());
        assertEquals("14:2++1+80", c.get(1).toString());
        assertEquals("13:3++1+95", c.get(2).toString());
        assertEquals(3, c.size());
    }

    @Test
    public void releaseIsFirstAndLimitStateStillFollowsAtDefault() {
        // The default limit (on, 80 %): flag 14 comes after the release, so the persistent
        // state is intact; the hold itself is re-applied by the first battery event.
        List<ProtectionStart.Call> c = ProtectionStart.calls(false, 1, 80, true);
        assertEquals(2, c.size());
        assertEquals(ChgConfig.SET_CHG_UP_LIMIT_VALUE, c.get(0).flag);
        assertEquals("4++0+80+0+80", c.get(0).extra);
        assertEquals(ChgConfig.SET_CHG_UP_LIMIT_STATE, c.get(1).flag);
        assertEquals("2++1+80", c.get(1).extra);
    }

    @Test
    public void notifyCodeBit28WinsOverBit29() {
        int both = NotifyCode.BIT_LIMIT_RECOMMEND | NotifyCode.BIT_LIMIT_OPENED;
        assertEquals(NotifyCode.Action.RECOMMEND, NotifyCode.action(both, 0));
        assertEquals(NotifyCode.Action.RECOMMEND, NotifyCode.action(NotifyCode.BIT_LIMIT_RECOMMEND, 0));
        assertEquals(NotifyCode.Action.OPEN_LIMIT, NotifyCode.action(NotifyCode.BIT_LIMIT_OPENED, 0));
    }

    @Test
    public void notifyCodeActsOnChangeOnly() {
        assertEquals(NotifyCode.Action.NONE,
                NotifyCode.action(NotifyCode.BIT_LIMIT_RECOMMEND, NotifyCode.BIT_LIMIT_RECOMMEND));
        assertEquals(NotifyCode.Action.NONE, NotifyCode.action(0, NotifyCode.BIT_LIMIT_OPENED));
        assertEquals(NotifyCode.Action.NONE, NotifyCode.action(5, 0));
    }
}
