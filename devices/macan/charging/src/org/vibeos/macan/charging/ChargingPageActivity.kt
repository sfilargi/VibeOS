/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.charging

import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Base activity for VibeOS v5 charging pages (`HealthActivity`, `ChargeSettingsActivity`,
 * `BatteryInfoActivity`), replacing `SettingsPage` (`CollapsingToolbarBaseActivity` +
 * `PreferenceFragmentCompat`). Runs in the persistent process for user 0 only, with HAL reads
 * off the main thread and user-0 `Settings.System` observers while visible.
 */
abstract class ChargingPageActivity : ComponentActivity() {

    protected val mainHandler = Handler(Looper.getMainLooper())
    private var active = false

    private val observer = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            if (active) {
                refresh()
            }
        }
    }

    /** Settings.System keys whose changes trigger [refresh] while the page is visible. */
    protected abstract fun watched(): Array<String>

    /** Re-reads settings and kicks off asynchronous HAL reads. */
    protected abstract fun refresh()

    protected open fun onCreatePage(savedInstanceState: Bundle?) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Charging.get() == null) {
            finish()
            return
        }
        onCreatePage(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        if (Charging.get() == null) {
            return
        }
        active = true
        for (key in watched()) {
            contentResolver.registerContentObserver(Keys.uri(key), false, observer, Keys.USER)
        }
        refresh()
    }

    override fun onPause() {
        active = false
        contentResolver.unregisterContentObserver(observer)
        super.onPause()
    }

    /** Runs a HAL read on the shared IO thread and delivers the result on the main thread. */
    protected fun <T> load(read: () -> T, show: (T) -> Unit) {
        IO.execute {
            val value = read()
            mainHandler.post {
                if (!isFinishing && !isDestroyed) {
                    show(value)
                }
            }
        }
    }

    internal fun charging(): Charging = Charging.get()

    companion object {
        private val IO: ExecutorService = Executors.newSingleThreadExecutor()
    }
}
