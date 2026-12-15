/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.runtime.Composable

/** Every app storybook screen, by key. Each app keeps its own map in its own file. */
val AppMockups: Map<String, @Composable () -> Unit>
    get() = phoneMockups +
        peopleMockups +
        mailMockups +
        calendarMockups +
        clockMockups +
        settingsMockups +
        ledgerMockups +
        keyboardMockups +
        cameraMockups +
        photosMockups +
        listenMockups +
        mapsMockups +
        calculatorMockups +
        filesMockups +
        browserMockups +
        appStoreMockups
