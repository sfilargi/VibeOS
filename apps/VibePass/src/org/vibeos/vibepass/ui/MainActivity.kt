// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.ui

import android.content.Intent
import android.graphics.Color
import android.nfc.NfcAdapter
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.credentials.CredentialManager
import com.vibeos.ui.theme.VibeTheme
import org.vibeos.vibepass.R

/**
 * Provider settings screen (no launcher icon): NFC state and a shortcut to the credential
 * provider settings. Reached from Settings > Passwords & passkeys through
 * `android:settingsActivity` in `res/xml/provider.xml` (`CredentialProviderInfo.getSettingsActivity`).
 */
class MainActivity : ComponentActivity() {

    private var nfc by mutableStateOf(NfcState.MISSING)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val text = settingsText()
        setContent {
            VibeTheme {
                VibePassSettingsScreen(
                    text = text,
                    nfc = nfc,
                    onBack = { finish() },
                    onOpenNfcSettings = { startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) },
                    onOpenProviderSettings = ::openProviderSettings,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val adapter = NfcAdapter.getDefaultAdapter(this)
        nfc = when {
            adapter == null -> NfcState.MISSING
            adapter.isEnabled -> NfcState.ON
            else -> NfcState.OFF
        }
    }

    /** androidx.credentials' own entry point to the system provider settings (Passwords & passkeys). */
    private fun openProviderSettings() {
        try {
            CredentialManager.create(this).createSettingsPendingIntent().send()
        } catch (e: android.app.PendingIntent.CanceledException) {
            Log.w(TAG, "provider settings intent cancelled", e)
        }
    }

    private fun settingsText() = SettingsText(
        title = getString(R.string.app_name),
        intro = getString(R.string.main_intro),
        nfcSection = getString(R.string.main_nfc_section),
        nfcTitle = getString(R.string.main_nfc_title),
        nfcOn = getString(R.string.main_nfc_on),
        nfcOff = getString(R.string.main_nfc_off),
        nfcMissing = getString(R.string.main_nfc_missing),
        providerSection = getString(R.string.main_provider_section),
        providerTitle = getString(R.string.open_provider_settings),
        providerSubtitle = getString(R.string.main_provider_subtitle),
    )

    private companion object {
        const val TAG = "VibePass"
    }
}
