/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.irremote.core;

import java.util.Arrays;

/** Immutable IR carrier frequency and mark/space duration pattern (microseconds). */
public final class IrSignal {
    /** AOSP ConsumerIrService and stock macan IR HAL maximum total duration (2.0 s). */
    public static final int MAX_DURATION_US = 2_000_000;
    /** Stock macan IR HAL supported carrier frequency range (Hz). */
    public static final int MIN_CARRIER_HZ = 20_000;
    public static final int MAX_CARRIER_HZ = 60_000;

    private final int frequencyHz;
    private final int[] pattern;

    public IrSignal(int frequencyHz, int[] pattern) {
        if (frequencyHz <= 0) {
            throw new IllegalArgumentException("frequencyHz must be positive: " + frequencyHz);
        }
        if (pattern == null || pattern.length == 0) {
            throw new IllegalArgumentException("pattern must be non-empty");
        }
        long total = 0;
        for (int i = 0; i < pattern.length; i++) {
            if (pattern[i] <= 0) {
                throw new IllegalArgumentException(
                        "pattern[" + i + "] must be positive: " + pattern[i]);
            }
            total += pattern[i];
        }
        if (total > MAX_DURATION_US) {
            throw new IllegalArgumentException(
                    "total duration exceeds " + MAX_DURATION_US + " us: " + total);
        }
        this.frequencyHz = frequencyHz;
        this.pattern = Arrays.copyOf(pattern, pattern.length);
    }

    public int getFrequencyHz() {
        return frequencyHz;
    }

    public int[] getPattern() {
        return Arrays.copyOf(pattern, pattern.length);
    }

    public int getPatternLength() {
        return pattern.length;
    }

    public long getTotalDurationUs() {
        long total = 0;
        for (int d : pattern) {
            total += d;
        }
        return total;
    }
}
