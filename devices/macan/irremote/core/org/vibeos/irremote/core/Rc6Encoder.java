/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.irremote.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Philips RC6 Mode 0 bi-phase IR encoder.
 *
 * <p>Carrier: 36 kHz. Half-bit time T = 444 us. Leader: 6T mark (2664 us) + 2T space (888 us),
 * followed by start bit (1), 3 mode bits (000), double-width trailer/toggle bit (2T per half),
 * 8-bit address (MSB-first), and 8-bit command (MSB-first). RC6 bit polarity: '1' = mark + space,
 * '0' = space + mark.
 */
public final class Rc6Encoder {
    public static final int CARRIER_HZ = 36_000;
    public static final int UNIT_US = 444;
    public static final int LEADER_MARK_US = 6 * UNIT_US;  // 2664 us
    public static final int LEADER_SPACE_US = 2 * UNIT_US; // 888 us
    public static final int FRAME_PERIOD_US = 107_000;

    private Rc6Encoder() {}

    public static IrSignal encodeMode0(int address, int command, boolean toggle) {
        List<Integer> durations = new ArrayList<>(48);
        durations.add(LEADER_MARK_US);
        durations.add(LEADER_SPACE_US);
        boolean[] lastLevel = {false}; // leader ends on space

        // Start bit = 1 (normal width).
        appendBit(durations, lastLevel, true, UNIT_US);
        // Mode 0 = 0, 0, 0 (normal width).
        appendBit(durations, lastLevel, false, UNIT_US);
        appendBit(durations, lastLevel, false, UNIT_US);
        appendBit(durations, lastLevel, false, UNIT_US);
        // Trailer / toggle bit (double width: 2T mark/space).
        appendBit(durations, lastLevel, toggle, 2 * UNIT_US);

        // 8-bit address MSB-first.
        int addr = address & 0xFF;
        for (int bit = 7; bit >= 0; bit--) {
            appendBit(durations, lastLevel, ((addr >> bit) & 1) != 0, UNIT_US);
        }
        // 8-bit command MSB-first.
        int cmd = command & 0xFF;
        for (int bit = 7; bit >= 0; bit--) {
            appendBit(durations, lastLevel, ((cmd >> bit) & 1) != 0, UNIT_US);
        }

        int elapsed = 0;
        for (int d : durations) {
            elapsed += d;
        }
        int pad = Math.max(6 * UNIT_US, FRAME_PERIOD_US - elapsed);
        if (lastLevel[0]) {
            durations.add(pad);
        } else {
            int last = durations.size() - 1;
            durations.set(last, durations.get(last) + pad);
        }

        int[] pattern = new int[durations.size()];
        for (int i = 0; i < durations.size(); i++) {
            pattern[i] = durations.get(i);
        }
        return new IrSignal(CARRIER_HZ, pattern);
    }

    private static void appendBit(
            List<Integer> durations, boolean[] lastLevel, boolean one, int halfUs) {
        // RC6: '1' = mark -> space; '0' = space -> mark.
        appendHalf(durations, lastLevel, one, halfUs);
        appendHalf(durations, lastLevel, !one, halfUs);
    }

    private static void appendHalf(
            List<Integer> durations, boolean[] lastLevel, boolean isMark, int halfUs) {
        if (isMark == lastLevel[0]) {
            int last = durations.size() - 1;
            durations.set(last, durations.get(last) + halfUs);
        } else {
            lastLevel[0] = isMark;
            durations.add(halfUs);
        }
    }
}
