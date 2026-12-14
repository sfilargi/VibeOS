/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.irremote.core;

/**
 * Standard NEC (uPD6121G) and NEC-Extended IR encoder.
 *
 * <p>Carrier: 38 kHz. Leader: 9000 us mark, 4500 us space. Bits are pulse-distance encoded
 * LSB-first: '0' = 562 us mark + 562 us space, '1' = 562 us mark + 1687 us space. Frame ends
 * with a 562 us stop mark and trailing space padded to 108 ms.
 */
public final class NecEncoder {
    public static final int CARRIER_HZ = 38_000;
    public static final int HEADER_MARK_US = 9_000;
    public static final int HEADER_SPACE_US = 4_500;
    public static final int BIT_MARK_US = 562;
    public static final int ZERO_SPACE_US = 562;
    public static final int ONE_SPACE_US = 1_687;
    public static final int FRAME_PERIOD_US = 108_000;

    private NecEncoder() {}

    /** Encodes standard 8-bit address NEC: [addr, ~addr, cmd, ~cmd] LSB-first. */
    public static IrSignal encode(int address, int command) {
        int a = address & 0xFF;
        int c = command & 0xFF;
        return encodeBytes(a, (~a) & 0xFF, c, (~c) & 0xFF);
    }

    /** Encodes extended 16-bit address NEC: [addrLo, addrHi, cmd, ~cmd] LSB-first. */
    public static IrSignal encodeExtended(int addrLo, int addrHi, int command) {
        int c = command & 0xFF;
        return encodeBytes(addrLo & 0xFF, addrHi & 0xFF, c, (~c) & 0xFF);
    }

    private static IrSignal encodeBytes(int b0, int b1, int b2, int b3) {
        int[] pattern = new int[2 + 32 * 2 + 2];
        int idx = 0;
        int elapsed = 0;

        pattern[idx++] = HEADER_MARK_US;
        pattern[idx++] = HEADER_SPACE_US;
        elapsed += HEADER_MARK_US + HEADER_SPACE_US;

        int[] bytes = {b0, b1, b2, b3};
        for (int b : bytes) {
            for (int bit = 0; bit < 8; bit++) {
                boolean one = ((b >> bit) & 1) != 0;
                int space = one ? ONE_SPACE_US : ZERO_SPACE_US;
                pattern[idx++] = BIT_MARK_US;
                pattern[idx++] = space;
                elapsed += BIT_MARK_US + space;
            }
        }

        pattern[idx++] = BIT_MARK_US;
        elapsed += BIT_MARK_US;
        pattern[idx] = Math.max(BIT_MARK_US, FRAME_PERIOD_US - elapsed);

        return new IrSignal(CARRIER_HZ, pattern);
    }
}
