/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsPrivacyControllerTest {

    private class FakeLocationSource : LocationSource {
        override var isListening: Boolean = false
        var startCalls: Int = 0
        var stopCalls: Int = 0
        var activeCallback: ((GeoPoint) -> Unit)? = null

        override fun startListening(onFix: (GeoPoint) -> Unit) {
            isListening = true
            startCalls++
            activeCallback = onFix
        }

        override fun stopListening() {
            isListening = false
            stopCalls++
            activeCallback = null
        }
    }

    @Test
    fun startsOffWithZeroGpsListeners() {
        val src = FakeLocationSource()
        val ctrl = GpsPrivacyController(src)

        assertFalse(ctrl.positionToggleOn)
        assertFalse(ctrl.directionsRunning)
        assertFalse(ctrl.isActivelyListening)
        assertEquals(0, src.startCalls)
        assertNull(ctrl.currentPosition)
    }

    @Test
    fun positionToggleBindsAndUnbindsImmediatelyAndForgetsFix() {
        val src = FakeLocationSource()
        val ctrl = GpsPrivacyController(src)

        ctrl.setPositionToggle(true)
        assertTrue(ctrl.isActivelyListening)
        assertEquals(1, src.startCalls)

        val fix = GeoPoint(37.7749, -122.4194)
        src.activeCallback?.invoke(fix)
        assertEquals(fix, ctrl.currentPosition)

        // Switching off stops listener immediately and discards fix (never kept)
        ctrl.setPositionToggle(false)
        assertFalse(ctrl.isActivelyListening)
        assertEquals(1, src.stopCalls)
        assertNull(ctrl.currentPosition)
    }

    @Test
    fun closeAndStopEndDirectionsAndStopGpsImmediately() {
        val src = FakeLocationSource()
        val ctrl = GpsPrivacyController(src)

        ctrl.startDirections()
        assertTrue(ctrl.isActivelyListening)
        val savedCallback = src.activeCallback
        savedCallback?.invoke(GeoPoint(37.78, -122.41))
        assertEquals(GeoPoint(37.78, -122.41), ctrl.currentPosition)

        // Stop ends directions and unregisters GPS
        ctrl.stopDirections()
        assertFalse(ctrl.directionsRunning)
        assertFalse(ctrl.positionToggleOn)
        assertFalse(ctrl.isActivelyListening)
        assertNull(ctrl.currentPosition)

        // Even a late callback after Stop/Close is ignored
        savedCallback?.invoke(GeoPoint(37.79, -122.40))
        assertNull(ctrl.currentPosition)

        // Close also tears down active toggle
        ctrl.setPositionToggle(true)
        assertTrue(ctrl.isActivelyListening)
        ctrl.onClose()
        assertFalse(ctrl.positionToggleOn)
        assertFalse(ctrl.isActivelyListening)
        assertNull(ctrl.currentPosition)
    }
}
