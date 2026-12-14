/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.irremote.core;

/**
 * Panasonic Kaseikyo-48 IR encoder.
 *
 * <p>Carrier: 36.7 kHz. Leader: 3480 us mark (8T), 1740 us space (4T) where T = 435 us.
 * Payload is 48 bits (6 bytes) LSB-first per byte: [0x02, 0x20, device, subdevice, command,
 * device ^ subdevice ^ command]. Bits: '0' = 435 us mark + 435 us space, '1' = 435 us mark +
 * 1305 us space. Stop mark 435 us + trailing space padded to 130 ms.
 */
public final class PanasonicEncoder {
    public static final int CARRIER_HZ = 36_700;
    public static final int UNIT_US = 435;
    public static final int HEADER_MARK_US = 8 * UNIT_US;  // 3480 us
    public static final int HEADER_SPACE_US = 4 * UNIT_US; // 1740 us
    public static final int ZERO_SPACE_US = UNIT_US;       // 435 us
    public static final int ONE_SPACE_US = 3 * UNIT_US;    // 1305 us
    public static final int FRAME_PERIOD_US = 130_000;

    /** Panasonic Kaseikyo manufacturer ID bytes (LSB-first; 0x4004 MSB-first). */
    public static final int VENDOR_LO = 0x02;
    public static final int VENDOR_HI = 0x20;
    /** Standard Panasonic TV device / subdevice bytes (LSB-first; 0x0100 MSB-first). */
    public static final int TV_DEVICE = 0x80;
    public static final int TV_SUBDEVICE = 0x00;

    private PanasonicEncoder() {}

    /** Encodes a standard Panasonic TV command (device 0x80, subdevice 0x00). */
    public static IrSignal encodeTv(int command) {
        return encode(TV_DEVICE, TV_SUBDEVICE, command);
    }

    /** Encodes a Panasonic Kaseikyo-48 frame with XOR checksum byte. */
    public static IrSignal encode(int device, int subdevice, int command) {
        int d = device & 0xFF;
        int s = subdevice & 0xFF;
        int c = command & 0xFF;
        int checksum = (d ^ s ^ c) & 0xFF;
        int[] bytes = {VENDOR_LO, VENDOR_HI, d, s, c, checksum};

        int[] pattern = new int[2 + 48 * 2 + 2];
        int idx = 0;
        int elapsed = 0;

        pattern[idx++] = HEADER_MARK_US;
        pattern[idx++] = HEADER_SPACE_US;
        elapsed += HEADER_MARK_US + HEADER_SPACE_US;

        for (int b : bytes) {
            for (int bit = 0; bit < 8; bit++) {
                boolean one = ((b >> bit) & 1) != 0;
                int space = one ? ONE_SPACE_US : ZERO_SPACE_US;
                pattern[idx++] = UNIT_US;
                pattern[idx++] = space;
                elapsed += UNIT_US + space;
            }
        }

        pattern[idx++] = UNIT_US;
        elapsed += UNIT_US;
        pattern[idx] = Math.max(UNIT_US, FRAME_PERIOD_US - elapsed);

        return new IrSignal(CARRIER_HZ, pattern);
    }
}
