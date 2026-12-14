/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.irremote.core;

/** Supported consumer IR modulation protocols. */
public enum IrProtocol {
    NEC("NEC (38 kHz)"),
    NEC_EXT("NEC Extended (38 kHz)"),
    SAMSUNG32("Samsung32 (38 kHz)"),
    SIRC12("Sony SIRC-12 (40 kHz)"),
    RC5("Philips RC5 (36 kHz)"),
    RC6("Philips RC6 (36 kHz)"),
    PANASONIC("Panasonic Kaseikyo (36.7 kHz)");

    private final String displayName;

    IrProtocol(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
