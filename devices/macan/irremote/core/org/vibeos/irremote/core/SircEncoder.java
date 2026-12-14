/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.irremote.core;

/**
 * Sony SIRC (12-bit and 15-bit) IR encoder.
 *
 * <p>Carrier: 40 kHz. Leader: 2400 us mark, 600 us space. Bits are pulse-width encoded LSB-first:
 * '0' = 600 us mark + 600 us space, '1' = 1200 us mark + 600 us space. 12-bit frame sends 7-bit
 * command then 5-bit address; Sony receivers expect 3 consecutive frames at a 45 ms period.
 */
public final class SircEncoder {
    public static final int CARRIER_HZ = 40_000;
    public static final int HEADER_MARK_US = 2_400;
    public static final int UNIT_US = 600;
    public static final int ONE_MARK_US = 1_200;
    public static final int FRAME_PERIOD_US = 45_000;
    public static final int DEFAULT_REPEATS = 3;

    private SircEncoder() {}

    /** Encodes 12-bit SIRC (7-bit command + 5-bit address), repeated 3 times. */
    public static IrSignal encode12(int address, int command) {
        return encode(address & 0x1F, 5, command & 0x7F, DEFAULT_REPEATS);
    }

    /** Encodes 15-bit SIRC (7-bit command + 8-bit address), repeated 3 times. */
    public static IrSignal encode15(int address, int command) {
        return encode(address & 0xFF, 8, command & 0x7F, DEFAULT_REPEATS);
    }

    public static IrSignal encode(int address, int addressBits, int command, int repeats) {
        if (addressBits != 5 && addressBits != 8) {
            throw new IllegalArgumentException("addressBits must be 5 or 8: " + addressBits);
        }
        if (repeats < 1 || repeats > 10) {
            throw new IllegalArgumentException("repeats out of range: " + repeats);
        }
        int totalBits = 7 + addressBits;
        int entriesPerFrame = 2 + totalBits * 2;
        int[] pattern = new int[entriesPerFrame * repeats];
        int idx = 0;

        for (int r = 0; r < repeats; r++) {
            int elapsed = 0;
            pattern[idx++] = HEADER_MARK_US;
            pattern[idx++] = UNIT_US;
            elapsed += HEADER_MARK_US + UNIT_US;

            for (int bit = 0; bit < 7; bit++) {
                int mark = (((command >> bit) & 1) != 0) ? ONE_MARK_US : UNIT_US;
                pattern[idx++] = mark;
                pattern[idx++] = UNIT_US;
                elapsed += mark + UNIT_US;
            }
            for (int bit = 0; bit < addressBits; bit++) {
                int mark = (((address >> bit) & 1) != 0) ? ONE_MARK_US : UNIT_US;
                pattern[idx++] = mark;
                if (bit == addressBits - 1) {
                    int gap = Math.max(UNIT_US, FRAME_PERIOD_US - elapsed - mark);
                    pattern[idx++] = gap;
                } else {
                    pattern[idx++] = UNIT_US;
                    elapsed += mark + UNIT_US;
                }
            }
        }
        return new IrSignal(CARRIER_HZ, pattern);
    }
}
