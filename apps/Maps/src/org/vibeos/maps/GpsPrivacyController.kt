/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

/**
 * Abstract platform location listener source so GPS privacy invariants are verified
 * in pure-JVM and Robolectric tests without touching hardware or Google Play Services.
 */
interface LocationSource {
    val isListening: Boolean
    fun startListening(onFix: (GeoPoint) -> Unit)
    fun stopListening()
}

/**
 * Enforces RamsMaps' strict GPS privacy contract (DESIGN-RULES.md & Maps.kt):
 *  - "Your position" starts OFF by default (`positionToggleOn == false`).
 *  - `LocationManager.GPS_PROVIDER` is bound ONLY while `positionToggleOn == true`
 *    OR `directionsRunning == true`.
 *  - Switching "Your position" off, tapping `Stop`, or tapping `Close` immediately
 *    unregisters the listener, forgets the in-memory fix, and persists ZERO history.
 */
class GpsPrivacyController(
    private val source: LocationSource,
    private val onStateChanged: (positionToggleOn: Boolean, directionsRunning: Boolean, position: GeoPoint?) -> Unit = { _, _, _ -> },
) {
    var positionToggleOn: Boolean = false
        private set

    var directionsRunning: Boolean = false
        private set

    var currentPosition: GeoPoint? = null
        private set

    val isActivelyListening: Boolean
        get() = source.isListening

    fun setPositionToggle(enabled: Boolean) {
        if (positionToggleOn == enabled) return
        positionToggleOn = enabled
        syncListener()
        if (!positionToggleOn && !directionsRunning) {
            currentPosition = null
        }
        notifyChanged()
    }

    fun startDirections() {
        if (directionsRunning) return
        directionsRunning = true
        syncListener()
        notifyChanged()
    }

    /** Called on Stop during directions: ends directions and stops GPS unless user toggle is on. */
    fun stopDirections(alsoTurnOffToggle: Boolean = true) {
        directionsRunning = false
        if (alsoTurnOffToggle) {
            positionToggleOn = false
        }
        syncListener()
        if (!positionToggleOn) {
            currentPosition = null
        }
        notifyChanged()
    }

    /** Called on Close or Activity stop/destroy: immediately stops all GPS access and forgets fix. */
    fun onClose() {
        positionToggleOn = false
        directionsRunning = false
        currentPosition = null
        if (source.isListening) {
            source.stopListening()
        }
        notifyChanged()
    }

    private fun syncListener() {
        val shouldListen = positionToggleOn || directionsRunning
        if (shouldListen && !source.isListening) {
            source.startListening { fix ->
                // Ignore any late callback arriving after stop/close
                if (positionToggleOn || directionsRunning) {
                    currentPosition = fix
                    notifyChanged()
                }
            }
        } else if (!shouldListen && source.isListening) {
            source.stopListening()
        }
    }

    private fun notifyChanged() {
        onStateChanged(positionToggleOn, directionsRunning, currentPosition)
    }
}
