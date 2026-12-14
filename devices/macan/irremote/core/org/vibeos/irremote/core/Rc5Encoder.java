/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.irremote.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Philips RC5 (and RC5X) Manchester bi-phase IR encoder.
 *
 * <p>Carrier: 36 kHz. Half-bit time T = 889 us. 14 bits MSB-first: S1 (1), S2 (1 for cmd 0..63,
 * 0 for cmd 64..127), Toggle (0/1), 5-bit address, 6-bit command. Bit '1' = space + mark;
 * bit '0' = mark + space. The leading space of S1 is omitted so transmission starts on a mark.
 */
public final class Rc5Encoder {
    public static final int CARRIER_HZ = 36_000;
    public static final int UNIT_US = 889;
    public static final int FRAME_PERIOD_US = 114_000;

    private Rc5Encoder() {}

    public static IrSignal encode(int address, int command, boolean toggle) {
        int addr = address & 0x1F;
        int cmd = command & 0x7F;
        // S1 = 1, S2 = inverted bit 6 of command (RC5X extension).
        int s1 = 1;
        int s2 = ((cmd >> 6) & 1) == 0 ? 1 : 0;
        int t = toggle ? 1 : 0;

        int frame = (s1 << 13) | (s2 << 12) | (t << 11) | (addr << 6) | (cmd & 0x3F);

        List<Integer> durations = new ArrayList<>(32);
        boolean currentLevel = false; // false = space, true = mark
        boolean started = false;

        for (int bit = 13; bit >= 0; bit--) {
            boolean one = ((frame >> bit) & 1) != 0;
            // RC5: '1' = space -> mark; '0' = mark -> space.
            boolean firstHalf = !one;
            boolean secondHalf = one;

            for (int half = 0; half < 2; half++) {
                boolean level = (half == 0) ? firstHalf : secondHalf;
                if (!started) {
                    if (!level) {
                        // Drop the initial leading space of S1 so pattern begins with a mark.
                        continue;
                    }
                    started = true;
                    currentLevel = true;
                    durations.add(UNIT_US);
                } else if (level == currentLevel) {
                    int last = durations.size() - 1;
                    durations.set(last, durations.get(last) + UNIT_US);
                } else {
                    currentLevel = level;
                    durations.add(UNIT_US);
                }
            }
        }

        int elapsed = 0;
        for (int d : durations) {
            elapsed += d;
        }
        int pad = Math.max(UNIT_US, FRAME_PERIOD_US - elapsed);
        if (currentLevel) {
            // Pattern ended on a mark; append trailing space.
            durations.add(pad);
        } else {
            // Pattern ended on a space; extend it.
            int last = durations.size() - 1;
            durations.set(last, durations.get(last) + pad);
        }

        int[] pattern = new int[durations.size()];
        for (int i = 0; i < durations.size(); i++) {
            pattern[i] = durations.get(i);
        }
        return new IrSignal(CARRIER_HZ, pattern);
    }
}
