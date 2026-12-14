// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

/**
 * What stock's x8/k does when the kernel's notify code changes (x8/k.java:1721-1748): bit 28
 * shows the recommend dialog; otherwise bit 29 turns the limit on at 80 % and shows its
 * dialog. Both bits together give only the recommendation.
 */
final class NotifyCode {
    static final int BIT_LIMIT_RECOMMEND = 1 << 28;
    static final int BIT_LIMIT_OPENED = 1 << 29;

    enum Action { NONE, RECOMMEND, OPEN_LIMIT }

    private NotifyCode() {
    }

    static Action action(int code, int previous) {
        if (code == previous) {
            return Action.NONE;
        }
        if ((code & BIT_LIMIT_RECOMMEND) != 0) {
            return Action.RECOMMEND;
        }
        if ((code & BIT_LIMIT_OPENED) != 0) {
            return Action.OPEN_LIMIT;
        }
        return Action.NONE;
    }
}
