/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.irremote.core;

/**
 * Samsung32 (NECx2) IR encoder.
 *
 * <p>Carrier: 38 kHz. Leader: 4500 us mark, 4500 us space. Payload is 32 bits LSB-first:
 * [addr, addr, cmd, ~cmd]. Bits: '0' = 560 us mark + 560 us space, '1' = 560 us mark + 1690 us
 * space. Stop mark 560 us + trailing space padded to 108 ms.
 */
public final class Samsung32Encoder {
    public static final int CARRIER_HZ = 38_000;
    public static final int HEADER_MARK_US = 4_500;
    public static final int HEADER_SPACE_US = 4_500;
    public static final int BIT_MARK_US = 560;
    public static final int ZERO_SPACE_US = 560;
    public static final int ONE_SPACE_US = 1_690;
    public static final int FRAME_PERIOD_US = 108_000;

    private Samsung32Encoder() {}

    /** Encodes Samsung32: [addr, addr, cmd, ~cmd] LSB-first. */
    public static IrSignal encode(int address, int command) {
        int a = address & 0xFF;
        int c = command & 0xFF;
        int[] bytes = {a, a, c, (~c) & 0xFF};
        int[] pattern = new int[2 + 32 * 2 + 2];
        int idx = 0;
        int elapsed = 0;

        pattern[idx++] = HEADER_MARK_US;
        pattern[idx++] = HEADER_SPACE_US;
        elapsed += HEADER_MARK_US + HEADER_SPACE_US;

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
