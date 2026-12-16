/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat

/**
 * Hardware GPS-only [LocationSource] backed directly by AOSP [LocationManager.GPS_PROVIDER].
 * Never queries network location providers, never stores fixes on disk, and only registers
 * a listener when [GpsPrivacyController] explicitly starts it.
 */
class AndroidLocationSource(private val context: Context) : LocationSource {

    private val locationManager: LocationManager? =
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private var activeListener: LocationListener? = null

    override val isListening: Boolean
        get() = activeListener != null

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    override fun startListening(onFix: (GeoPoint) -> Unit) {
        if (activeListener != null) return
        val lm = locationManager ?: return
        if (!hasLocationPermission()) return
        if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) return

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                onFix(GeoPoint(location.latitude, location.longitude))
            }
        }
        activeListener = listener
        lm.requestLocationUpdates(
            LocationManager.GPS_PROVIDER,
            1_500L,
            2.0f,
            listener,
            Looper.getMainLooper(),
        )
    }

    override fun stopListening() {
        val listener = activeListener ?: return
        activeListener = null
        locationManager?.removeUpdates(listener)
    }
}
