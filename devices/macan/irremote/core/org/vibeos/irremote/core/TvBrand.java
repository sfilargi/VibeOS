/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.irremote.core;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Built-in offline TV IR remote profiles for major TV brands.
 *
 * <p>All command codes are sourced from openly published protocol specifications and community
 * IR databases (probonopd/irdb under the irdb license, Philips RC5/RC6 public specifications,
 * Sony SIRC public specification, NEC uPD6121G, and Panasonic Kaseikyo-48). See README for full
 * attribution and licensing details.
 */
public enum TvBrand {
    SAMSUNG(
            "Samsung",
            IrProtocol.SAMSUNG32,
            0x07,
            0x00,
            buildMap(
                    IrButton.POWER, 0x02,
                    IrButton.INPUT, 0x01,
                    IrButton.MUTE, 0x0F,
                    IrButton.VOL_UP, 0x07,
                    IrButton.VOL_DOWN, 0x0B,
                    IrButton.CH_UP, 0x12,
                    IrButton.CH_DOWN, 0x10,
                    IrButton.UP, 0x60,
                    IrButton.DOWN, 0x61,
                    IrButton.LEFT, 0x65,
                    IrButton.RIGHT, 0x62,
                    IrButton.OK, 0x68,
                    IrButton.BACK, 0x58,
                    IrButton.MENU, 0x1A,
                    IrButton.NUM_0, 0x11,
                    IrButton.NUM_1, 0x04,
                    IrButton.NUM_2, 0x05,
                    IrButton.NUM_3, 0x06,
                    IrButton.NUM_4, 0x08,
                    IrButton.NUM_5, 0x09,
                    IrButton.NUM_6, 0x0A,
                    IrButton.NUM_7, 0x0C,
                    IrButton.NUM_8, 0x0D,
                    IrButton.NUM_9, 0x0E)),

    LG(
            "LG",
            IrProtocol.NEC,
            0x04,
            0x00,
            buildMap(
                    IrButton.POWER, 0x08,
                    IrButton.INPUT, 0x0B,
                    IrButton.MUTE, 0x09,
                    IrButton.VOL_UP, 0x02,
                    IrButton.VOL_DOWN, 0x03,
                    IrButton.CH_UP, 0x00,
                    IrButton.CH_DOWN, 0x01,
                    IrButton.UP, 0x40,
                    IrButton.DOWN, 0x41,
                    IrButton.LEFT, 0x07,
                    IrButton.RIGHT, 0x06,
                    IrButton.OK, 0x44,
                    IrButton.BACK, 0x28,
                    IrButton.MENU, 0x43,
                    IrButton.NUM_0, 0x10,
                    IrButton.NUM_1, 0x11,
                    IrButton.NUM_2, 0x12,
                    IrButton.NUM_3, 0x13,
                    IrButton.NUM_4, 0x14,
                    IrButton.NUM_5, 0x15,
                    IrButton.NUM_6, 0x16,
                    IrButton.NUM_7, 0x17,
                    IrButton.NUM_8, 0x18,
                    IrButton.NUM_9, 0x19)),

    SONY(
            "Sony",
            IrProtocol.SIRC12,
            0x01,
            0x00,
            buildMap(
                    IrButton.POWER, 0x15,
                    IrButton.INPUT, 0x25,
                    IrButton.MUTE, 0x14,
                    IrButton.VOL_UP, 0x12,
                    IrButton.VOL_DOWN, 0x13,
                    IrButton.CH_UP, 0x10,
                    IrButton.CH_DOWN, 0x11,
                    IrButton.UP, 0x74,
                    IrButton.DOWN, 0x75,
                    IrButton.LEFT, 0x34,
                    IrButton.RIGHT, 0x33,
                    IrButton.OK, 0x65,
                    IrButton.BACK, 0x62,
                    IrButton.MENU, 0x60,
                    IrButton.NUM_1, 0x00,
                    IrButton.NUM_2, 0x01,
                    IrButton.NUM_3, 0x02,
                    IrButton.NUM_4, 0x03,
                    IrButton.NUM_5, 0x04,
                    IrButton.NUM_6, 0x05,
                    IrButton.NUM_7, 0x06,
                    IrButton.NUM_8, 0x07,
                    IrButton.NUM_9, 0x08,
                    IrButton.NUM_0, 0x09)),

    PHILIPS(
            "Philips (RC6)",
            IrProtocol.RC6,
            0x00,
            0x00,
            buildMap(
                    IrButton.POWER, 0x0C,
                    IrButton.INPUT, 0x38,
                    IrButton.MUTE, 0x0D,
                    IrButton.VOL_UP, 0x10,
                    IrButton.VOL_DOWN, 0x11,
                    IrButton.CH_UP, 0x20,
                    IrButton.CH_DOWN, 0x21,
                    IrButton.UP, 0x58,
                    IrButton.DOWN, 0x59,
                    IrButton.LEFT, 0x5A,
                    IrButton.RIGHT, 0x5B,
                    IrButton.OK, 0x5C,
                    IrButton.BACK, 0x0A,
                    IrButton.MENU, 0x54,
                    IrButton.NUM_0, 0x00,
                    IrButton.NUM_1, 0x01,
                    IrButton.NUM_2, 0x02,
                    IrButton.NUM_3, 0x03,
                    IrButton.NUM_4, 0x04,
                    IrButton.NUM_5, 0x05,
                    IrButton.NUM_6, 0x06,
                    IrButton.NUM_7, 0x07,
                    IrButton.NUM_8, 0x08,
                    IrButton.NUM_9, 0x09)),

    PHILIPS_RC5(
            "Philips (Legacy RC5)",
            IrProtocol.RC5,
            0x00,
            0x00,
            buildMap(
                    IrButton.POWER, 0x0C,
                    IrButton.INPUT, 0x38,
                    IrButton.MUTE, 0x0D,
                    IrButton.VOL_UP, 0x10,
                    IrButton.VOL_DOWN, 0x11,
                    IrButton.CH_UP, 0x20,
                    IrButton.CH_DOWN, 0x21,
                    IrButton.UP, 0x50,
                    IrButton.DOWN, 0x51,
                    IrButton.LEFT, 0x55,
                    IrButton.RIGHT, 0x56,
                    IrButton.OK, 0x57,
                    IrButton.BACK, 0x22,
                    IrButton.MENU, 0x52,
                    IrButton.NUM_0, 0x00,
                    IrButton.NUM_1, 0x01,
                    IrButton.NUM_2, 0x02,
                    IrButton.NUM_3, 0x03,
                    IrButton.NUM_4, 0x04,
                    IrButton.NUM_5, 0x05,
                    IrButton.NUM_6, 0x06,
                    IrButton.NUM_7, 0x07,
                    IrButton.NUM_8, 0x08,
                    IrButton.NUM_9, 0x09)),

    PANASONIC(
            "Panasonic",
            IrProtocol.PANASONIC,
            PanasonicEncoder.TV_DEVICE,
            PanasonicEncoder.TV_SUBDEVICE,
            buildMap(
                    IrButton.POWER, 0x3D,
                    IrButton.INPUT, 0x05,
                    IrButton.MUTE, 0x32,
                    IrButton.VOL_UP, 0x20,
                    IrButton.VOL_DOWN, 0x21,
                    IrButton.CH_UP, 0x34,
                    IrButton.CH_DOWN, 0x35,
                    IrButton.UP, 0x4A,
                    IrButton.DOWN, 0x4B,
                    IrButton.LEFT, 0x4E,
                    IrButton.RIGHT, 0x4F,
                    IrButton.OK, 0x49,
                    IrButton.BACK, 0xD4,
                    IrButton.MENU, 0x52,
                    IrButton.NUM_1, 0x10,
                    IrButton.NUM_2, 0x11,
                    IrButton.NUM_3, 0x12,
                    IrButton.NUM_4, 0x13,
                    IrButton.NUM_5, 0x14,
                    IrButton.NUM_6, 0x15,
                    IrButton.NUM_7, 0x16,
                    IrButton.NUM_8, 0x17,
                    IrButton.NUM_9, 0x18,
                    IrButton.NUM_0, 0x19)),

    // TCL (NEC Extended, LSB-first address 0xEA, 0xC7 == 0x57E3 MSB-first).
    TCL(
            "TCL",
            IrProtocol.NEC_EXT,
            0xEA,
            0xC7,
            buildMap(
                    IrButton.POWER, 0x18,
                    IrButton.INPUT, 0x2E,
                    IrButton.MUTE, 0x20,
                    IrButton.VOL_UP, 0x0F,
                    IrButton.VOL_DOWN, 0x10,
                    IrButton.CH_UP, 0x19,
                    IrButton.CH_DOWN, 0x33,
                    IrButton.UP, 0x19,
                    IrButton.DOWN, 0x33,
                    IrButton.LEFT, 0x1E,
                    IrButton.RIGHT, 0x2D,
                    IrButton.OK, 0x2A,
                    IrButton.BACK, 0x66,
                    IrButton.MENU, 0x03,
                    IrButton.NUM_0, 0x62,
                    IrButton.NUM_1, 0xE2,
                    IrButton.NUM_2, 0x21,
                    IrButton.NUM_3, 0xA1,
                    IrButton.NUM_4, 0x22,
                    IrButton.NUM_5, 0xA2,
                    IrButton.NUM_6, 0x23,
                    IrButton.NUM_7, 0xA3,
                    IrButton.NUM_8, 0x63,
                    IrButton.NUM_9, 0xE3)),

    // Hisense (NEC Extended, LSB-first address 0x00, 0xBF).
    HISENSE(
            "Hisense",
            IrProtocol.NEC_EXT,
            0x00,
            0xBF,
            buildMap(
                    IrButton.POWER, 0x0D,
                    IrButton.INPUT, 0x12,
                    IrButton.MUTE, 0x0E,
                    IrButton.VOL_UP, 0x44,
                    IrButton.VOL_DOWN, 0x43,
                    IrButton.CH_UP, 0x48,
                    IrButton.CH_DOWN, 0x49,
                    IrButton.UP, 0x16,
                    IrButton.DOWN, 0x17,
                    IrButton.LEFT, 0x19,
                    IrButton.RIGHT, 0x18,
                    IrButton.OK, 0x15,
                    IrButton.BACK, 0x4F,
                    IrButton.MENU, 0x14,
                    IrButton.NUM_0, 0x00,
                    IrButton.NUM_1, 0x01,
                    IrButton.NUM_2, 0x02,
                    IrButton.NUM_3, 0x03,
                    IrButton.NUM_4, 0x04,
                    IrButton.NUM_5, 0x05,
                    IrButton.NUM_6, 0x06,
                    IrButton.NUM_7, 0x07,
                    IrButton.NUM_8, 0x08,
                    IrButton.NUM_9, 0x09));

    private final String displayName;
    private final IrProtocol protocol;
    private final int addrLo;
    private final int addrHi;
    private final Map<IrButton, Integer> commands;

    TvBrand(
            String displayName,
            IrProtocol protocol,
            int addrLo,
            int addrHi,
            Map<IrButton, Integer> commands) {
        this.displayName = displayName;
        this.protocol = protocol;
        this.addrLo = addrLo;
        this.addrHi = addrHi;
        this.commands = commands;
    }

    public String getDisplayName() {
        return displayName;
    }

    public IrProtocol getProtocol() {
        return protocol;
    }

    public boolean supports(IrButton button) {
        return commands.containsKey(button);
    }

    public int getCommand(IrButton button) {
        Integer cmd = commands.get(button);
        if (cmd == null) {
            throw new IllegalArgumentException(
                    "Button " + button + " not mapped for brand " + name());
        }
        return cmd;
    }

    /** Encodes the given button into a carrier frequency + microsecond pulse pattern. */
    public IrSignal encode(IrButton button, boolean toggle) {
        int cmd = getCommand(button);
        switch (protocol) {
            case NEC:
                return NecEncoder.encode(addrLo, cmd);
            case NEC_EXT:
                return NecEncoder.encodeExtended(addrLo, addrHi, cmd);
            case SAMSUNG32:
                return Samsung32Encoder.encode(addrLo, cmd);
            case SIRC12:
                return SircEncoder.encode12(addrLo, cmd);
            case RC5:
                return Rc5Encoder.encode(addrLo, cmd, toggle);
            case RC6:
                return Rc6Encoder.encodeMode0(addrLo, cmd, toggle);
            case PANASONIC:
                return PanasonicEncoder.encode(addrLo, addrHi, cmd);
            default:
                throw new IllegalStateException("Unhandled protocol: " + protocol);
        }
    }

    public static TvBrand fromNameOrDefault(String name) {
        if (name != null) {
            for (TvBrand b : values()) {
                if (b.name().equals(name)) {
                    return b;
                }
            }
        }
        return SAMSUNG;
    }

    private static Map<IrButton, Integer> buildMap(Object... pairs) {
        EnumMap<IrButton, Integer> map = new EnumMap<>(IrButton.class);
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((IrButton) pairs[i], (Integer) pairs[i + 1]);
        }
        return Collections.unmodifiableMap(map);
    }
}
