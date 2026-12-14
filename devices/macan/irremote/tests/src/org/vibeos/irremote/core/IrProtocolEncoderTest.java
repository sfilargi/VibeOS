/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.irremote.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.Arrays;

/** Host unit tests for all IR protocol encoders and TV brand code tables. */
public class IrProtocolEncoderTest {

    @Test
    public void necStandardDecodesExactBytes() {
        // LG TV Power: address 0x04, command 0x08.
        IrSignal signal = NecEncoder.encode(0x04, 0x08);
        assertEquals(38_000, signal.getFrequencyHz());
        int[] p = signal.getPattern();
        assertEquals(68, p.length);
        assertEquals(NecEncoder.HEADER_MARK_US, p[0]);
        assertEquals(NecEncoder.HEADER_SPACE_US, p[1]);

        int[] decoded = decodePulseDistanceBytes(p, 2, 4, NecEncoder.BIT_MARK_US,
                NecEncoder.ZERO_SPACE_US, NecEncoder.ONE_SPACE_US);
        assertArrayEquals(new int[] {0x04, 0xFB, 0x08, 0xF7}, decoded);
        assertEquals(NecEncoder.BIT_MARK_US, p[66]);
        assertEquals(NecEncoder.FRAME_PERIOD_US, signal.getTotalDurationUs());
    }

    @Test
    public void necExtendedDecodes16BitAddress() {
        // Hisense TV Power: address 0x00, 0xBF, command 0x0D.
        IrSignal signal = NecEncoder.encodeExtended(0x00, 0xBF, 0x0D);
        assertEquals(38_000, signal.getFrequencyHz());
        int[] p = signal.getPattern();
        assertEquals(68, p.length);
        int[] decoded = decodePulseDistanceBytes(p, 2, 4, NecEncoder.BIT_MARK_US,
                NecEncoder.ZERO_SPACE_US, NecEncoder.ONE_SPACE_US);
        assertArrayEquals(new int[] {0x00, 0xBF, 0x0D, 0xF2}, decoded);
        assertEquals(NecEncoder.FRAME_PERIOD_US, signal.getTotalDurationUs());
    }

    @Test
    public void samsung32RepeatsAddressAndUses4500Leader() {
        // Samsung TV Power: address 0x07, command 0x02.
        IrSignal signal = Samsung32Encoder.encode(0x07, 0x02);
        assertEquals(38_000, signal.getFrequencyHz());
        int[] p = signal.getPattern();
        assertEquals(68, p.length);
        assertEquals(4_500, p[0]);
        assertEquals(4_500, p[1]);

        int[] decoded = decodePulseDistanceBytes(p, 2, 4, Samsung32Encoder.BIT_MARK_US,
                Samsung32Encoder.ZERO_SPACE_US, Samsung32Encoder.ONE_SPACE_US);
        assertArrayEquals(new int[] {0x07, 0x07, 0x02, 0xFD}, decoded);
        assertEquals(Samsung32Encoder.BIT_MARK_US, p[66]);
        assertEquals(Samsung32Encoder.FRAME_PERIOD_US, signal.getTotalDurationUs());
    }

    @Test
    public void sirc12RepeatsThreeTimesWith45MsPeriod() {
        // Sony TV Power: address 0x01, command 0x15.
        IrSignal signal = SircEncoder.encode12(0x01, 0x15);
        assertEquals(40_000, signal.getFrequencyHz());
        int[] p = signal.getPattern();
        int entriesPerFrame = 2 + 12 * 2;
        assertEquals(entriesPerFrame * 3, p.length);
        assertEquals(3 * SircEncoder.FRAME_PERIOD_US, signal.getTotalDurationUs());

        for (int frame = 0; frame < 3; frame++) {
            int base = frame * entriesPerFrame;
            assertEquals(SircEncoder.HEADER_MARK_US, p[base]);
            assertEquals(SircEncoder.UNIT_US, p[base + 1]);

            int cmd = 0;
            for (int bit = 0; bit < 7; bit++) {
                int mark = p[base + 2 + bit * 2];
                int space = p[base + 2 + bit * 2 + 1];
                assertEquals(SircEncoder.UNIT_US, space);
                if (mark == SircEncoder.ONE_MARK_US) {
                    cmd |= (1 << bit);
                } else {
                    assertEquals(SircEncoder.UNIT_US, mark);
                }
            }
            int addr = 0;
            for (int bit = 0; bit < 5; bit++) {
                int mark = p[base + 2 + (7 + bit) * 2];
                if (mark == SircEncoder.ONE_MARK_US) {
                    addr |= (1 << bit);
                } else {
                    assertEquals(SircEncoder.UNIT_US, mark);
                }
            }
            assertEquals(0x15, cmd);
            assertEquals(0x01, addr);
        }
    }

    @Test
    public void sirc15Decodes8BitAddress() {
        IrSignal signal = SircEncoder.encode15(0xA4, 0x2A);
        assertEquals(40_000, signal.getFrequencyHz());
        int[] p = signal.getPattern();
        int entriesPerFrame = 2 + 15 * 2;
        assertEquals(entriesPerFrame * 3, p.length);
        int addr = 0;
        for (int bit = 0; bit < 8; bit++) {
            if (p[2 + (7 + bit) * 2] == SircEncoder.ONE_MARK_US) {
                addr |= (1 << bit);
            }
        }
        assertEquals(0xA4, addr);
    }

    @Test
    public void rc5ManchesterDecodeAndToggle() {
        IrSignal sigFalse = Rc5Encoder.encode(0x00, 0x0C, false);
        IrSignal sigTrue = Rc5Encoder.encode(0x00, 0x0C, true);
        assertEquals(36_000, sigFalse.getFrequencyHz());
        assertEquals(Rc5Encoder.FRAME_PERIOD_US, sigFalse.getTotalDurationUs());
        assertEquals(Rc5Encoder.FRAME_PERIOD_US, sigTrue.getTotalDurationUs());
        assertFalse(Arrays.equals(sigFalse.getPattern(), sigTrue.getPattern()));

        assertEquals((1 << 13) | (1 << 12) | (0 << 11) | (0x00 << 6) | 0x0C,
                decodeRc5Bits(sigFalse.getPattern()));
        assertEquals((1 << 13) | (1 << 12) | (1 << 11) | (0x00 << 6) | 0x0C,
                decodeRc5Bits(sigTrue.getPattern()));

        // RC5X extended command (>= 64) clears S2.
        IrSignal ext = Rc5Encoder.encode(0x00, 0x50, false);
        assertEquals((1 << 13) | (0 << 12) | (0 << 11) | (0x00 << 6) | (0x50 & 0x3F),
                decodeRc5Bits(ext.getPattern()));
    }

    @Test
    public void rc6Mode0BiPhaseDecodeAndDoubleWidthToggle() {
        IrSignal sigFalse = Rc6Encoder.encodeMode0(0x00, 0x0C, false);
        IrSignal sigTrue = Rc6Encoder.encodeMode0(0x00, 0x58, true);
        assertEquals(36_000, sigFalse.getFrequencyHz());
        assertEquals(Rc6Encoder.FRAME_PERIOD_US, sigFalse.getTotalDurationUs());
        assertEquals(Rc6Encoder.FRAME_PERIOD_US, sigTrue.getTotalDurationUs());

        int[] decodedFalse = decodeRc6Mode0(sigFalse.getPattern());
        assertArrayEquals(new int[] {0, 0x00, 0x0C}, decodedFalse);

        int[] decodedTrue = decodeRc6Mode0(sigTrue.getPattern());
        assertArrayEquals(new int[] {1, 0x00, 0x58}, decodedTrue);
    }

    @Test
    public void panasonicKaseikyo48DecodesWithChecksum() {
        // Panasonic TV Power: command 0x3D -> checksum 0x80 ^ 0x00 ^ 0x3D = 0xBD.
        IrSignal signal = PanasonicEncoder.encodeTv(0x3D);
        assertEquals(36_700, signal.getFrequencyHz());
        int[] p = signal.getPattern();
        assertEquals(2 + 48 * 2 + 2, p.length);
        assertEquals(PanasonicEncoder.HEADER_MARK_US, p[0]);
        assertEquals(PanasonicEncoder.HEADER_SPACE_US, p[1]);

        int[] decoded = decodePulseDistanceBytes(p, 2, 6, PanasonicEncoder.UNIT_US,
                PanasonicEncoder.ZERO_SPACE_US, PanasonicEncoder.ONE_SPACE_US);
        assertArrayEquals(new int[] {0x02, 0x20, 0x80, 0x00, 0x3D, 0xBD}, decoded);
        assertEquals(PanasonicEncoder.FRAME_PERIOD_US, signal.getTotalDurationUs());
    }

    @Test
    public void allBrandsAndButtonsWithinMacanHalLimits() {
        for (TvBrand brand : TvBrand.values()) {
            for (IrButton button : IrButton.values()) {
                assertTrue(brand + " missing " + button, brand.supports(button));
                IrSignal s0 = brand.encode(button, false);
                IrSignal s1 = brand.encode(button, true);

                assertTrue(brand + " freq too low: " + s0.getFrequencyHz(),
                        s0.getFrequencyHz() >= IrSignal.MIN_CARRIER_HZ);
                assertTrue(brand + " freq too high: " + s0.getFrequencyHz(),
                        s0.getFrequencyHz() <= IrSignal.MAX_CARRIER_HZ);
                assertTrue(brand + " duration too long",
                        s0.getTotalDurationUs() <= IrSignal.MAX_DURATION_US);

                if (brand.getProtocol() == IrProtocol.RC5
                        || brand.getProtocol() == IrProtocol.RC6) {
                    assertFalse(brand + " " + button + " toggle had no effect",
                            Arrays.equals(s0.getPattern(), s1.getPattern()));
                }
            }
        }
    }

    @Test
    public void irSignalRejectsInvalidInputs() {
        try {
            new IrSignal(0, new int[] {500, 500});
            fail("Expected IllegalArgumentException for zero frequency");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        try {
            new IrSignal(38_000, new int[] {500, 0, 500});
            fail("Expected IllegalArgumentException for zero slice");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        try {
            new IrSignal(38_000, new int[] {1_500_000, 600_000});
            fail("Expected IllegalArgumentException for duration > 2s");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }

    private static int[] decodePulseDistanceBytes(
            int[] pattern, int offset, int numBytes, int markUs, int zeroSpaceUs, int oneSpaceUs) {
        int[] out = new int[numBytes];
        int idx = offset;
        for (int b = 0; b < numBytes; b++) {
            int val = 0;
            for (int bit = 0; bit < 8; bit++) {
                assertEquals(markUs, pattern[idx++]);
                int space = pattern[idx++];
                if (space == oneSpaceUs) {
                    val |= (1 << bit);
                } else {
                    assertEquals(zeroSpaceUs, space);
                }
            }
            out[b] = val;
        }
        return out;
    }

    /** Reconstructs the 14-bit RC5 word from coalesced Manchester mark/space durations. */
    private static int decodeRc5Bits(int[] pattern) {
        // Expand into half-bits (false = space, true = mark), prepending the omitted S1 space.
        boolean[] halves = new boolean[28];
        int pos = 0;
        halves[pos++] = false; // omitted leading space of S1=1
        boolean isMark = true;
        for (int d : pattern) {
            int count = d / Rc5Encoder.UNIT_US;
            for (int i = 0; i < count && pos < halves.length; i++) {
                halves[pos++] = isMark;
            }
            isMark = !isMark;
            if (pos >= halves.length) {
                break;
            }
        }
        assertEquals(28, pos);

        int word = 0;
        for (int bit = 0; bit < 14; bit++) {
            boolean first = halves[bit * 2];
            boolean second = halves[bit * 2 + 1];
            assertTrue("Invalid Manchester pair at bit " + bit, first != second);
            int val = (!first && second) ? 1 : 0;
            word = (word << 1) | val;
        }
        return word;
    }

    /** Reconstructs {toggle, address, command} from an RC6 Mode 0 pattern. */
    private static int[] decodeRc6Mode0(int[] pattern) {
        assertEquals(Rc6Encoder.LEADER_MARK_US, pattern[0]);
        assertEquals(Rc6Encoder.LEADER_SPACE_US, pattern[1]);

        // After leader: SB(2T) + 3 mode bits(6T) + trailer(4T) + addr(16T) + cmd(16T) = 44 half-bits.
        boolean[] halves = new boolean[44];
        int pos = 0;
        boolean isMark = true; // pattern[2] is mark
        for (int i = 2; i < pattern.length && pos < halves.length; i++) {
            int count = pattern[i] / Rc6Encoder.UNIT_US;
            for (int c = 0; c < count && pos < halves.length; c++) {
                halves[pos++] = isMark;
            }
            isMark = !isMark;
        }
        assertEquals(44, pos);

        // Start bit = 1 (mark, space).
        assertTrue(halves[0] && !halves[1]);
        // Mode = 000 (space, mark) x3.
        for (int m = 0; m < 3; m++) {
            assertTrue(!halves[2 + m * 2] && halves[2 + m * 2 + 1]);
        }
        // Trailer / toggle bit: 4 halves (2T + 2T).
        assertEquals(halves[8], halves[9]);
        assertEquals(halves[10], halves[11]);
        assertTrue(halves[8] != halves[10]);
        int toggle = halves[8] ? 1 : 0;

        int addr = 0;
        for (int b = 0; b < 8; b++) {
            boolean first = halves[12 + b * 2];
            boolean second = halves[12 + b * 2 + 1];
            assertTrue(first != second);
            addr = (addr << 1) | (first ? 1 : 0);
        }
        int cmd = 0;
        for (int b = 0; b < 8; b++) {
            boolean first = halves[28 + b * 2];
            boolean second = halves[28 + b * 2 + 1];
            assertTrue(first != second);
            cmd = (cmd << 1) | (first ? 1 : 0);
        }
        return new int[] {toggle, addr, cmd};
    }
}
