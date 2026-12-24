// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import org.vibeos.vibepass.sync.SyncManager
import org.vibeos.vibepass.vault.VaultSession

/**
 * Locks the vault when the screen turns off (VaultSettings.lockOnScreenOff); SCREEN_OFF is only sent to receivers
 * registered at run time. Starts sync's listener ([SyncManager]).
 */
class VibePassApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SyncManager.init(this)
        registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = VaultSession.onScreenOff(context)
            },
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            Context.RECEIVER_NOT_EXPORTED,
        )
    }
}
