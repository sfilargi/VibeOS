// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.vault

import android.app.Activity
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.StrongBoxUnavailableException
import android.util.Log
import org.vibeos.vibepass.R
import java.security.GeneralSecurityException
import javax.crypto.Cipher

/** Why an unlock did not happen. */
enum class UnlockFailure {
    /** The owner closed the prompt. Nothing to show. */
    CANCELLED,
    /** The phone has no screen lock; the vault key needs one. */
    NO_SCREEN_LOCK,
    /** The screen lock was removed after setup, so Android deleted the vault's key. */
    KEY_LOST,
    /** This phone has no StrongBox. */
    NO_STRONGBOX,
    /** Too many attempts, or another error the prompt reported. */
    ERROR,
}

/**
 * Runs the system authentication prompt (fingerprint, or the screen-lock PIN) for the vault's StrongBox key and
 * then sets up or unlocks [VaultSession]. Used by the app and by the autofill and Credential Manager screens.
 */
object VaultUnlock {
    private const val TAG = "VibePassUnlock"

    /**
     * The owner's fingerprint or PIN for a sync step: opens the time window of the sync keys
     * ([org.vibeos.vibepass.sync.SyncKeys.AUTH_SECONDS]) and, with [encrypt] = true, also authorizes a fresh
     * [VaultKeys.encryptCipher] for one use (a new vault key to store). [onResult] gets that cipher, or the failure.
     */
    fun confirm(activity: Activity, title: String, subtitle: String, encrypt: Boolean, onResult: (Cipher?, UnlockFailure?) -> Unit) {
        val cipher = if (!encrypt) null else try {
            VaultKeys.encryptCipher()
        } catch (e: KeyPermanentlyInvalidatedException) {
            Log.w(TAG, "vault key invalidated", e)
            onResult(null, UnlockFailure.KEY_LOST)
            return
        } catch (e: GeneralSecurityException) {
            Log.e(TAG, "cannot prepare the vault key", e)
            onResult(null, UnlockFailure.ERROR)
            return
        }
        val prompt = BiometricPrompt.Builder(activity)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onResult(result.cryptoObject?.cipher ?: cipher, null)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                Log.i(TAG, "prompt ended: $errorCode")
                onResult(
                    null,
                    when (errorCode) {
                        BiometricPrompt.BIOMETRIC_ERROR_CANCELED, BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED -> UnlockFailure.CANCELLED
                        else -> UnlockFailure.ERROR
                    },
                )
            }
        }
        if (cipher != null) prompt.authenticate(BiometricPrompt.CryptoObject(cipher), CancellationSignal(), activity.mainExecutor, callback)
        else prompt.authenticate(CancellationSignal(), activity.mainExecutor, callback)
    }

    /**
     * [title] / [subtitle] replace the unlock wording when the prompt also confirms something else, such as signing in
     * with a passkey (each passkey use asks for the fingerprint or PIN: user verification).
     */
    fun start(activity: Activity, title: String? = null, subtitle: String? = null, onResult: (UnlockFailure?) -> Unit) {
        val setUp = VaultSession.isSetUp(activity)
        if (!activity.getSystemService(KeyguardManager::class.java).isDeviceSecure) {
            onResult(UnlockFailure.NO_SCREEN_LOCK)
            return
        }
        val cipher: Cipher = try {
            if (setUp) VaultSession.unlockCipher(activity) else { VaultKeys.createWrapKey(); VaultKeys.encryptCipher() }
        } catch (e: KeyPermanentlyInvalidatedException) {
            Log.w(TAG, "vault key invalidated", e)
            onResult(UnlockFailure.KEY_LOST)
            return
        } catch (e: StrongBoxUnavailableException) {
            Log.e(TAG, "no StrongBox", e)
            onResult(UnlockFailure.NO_STRONGBOX)
            return
        } catch (e: GeneralSecurityException) {
            Log.e(TAG, "cannot prepare the vault key", e)
            onResult(UnlockFailure.ERROR)
            return
        }
        val prompt = BiometricPrompt.Builder(activity)
            .setTitle(title ?: activity.getString(if (setUp) R.string.unlock_prompt_title else R.string.setup_prompt_title))
            .setSubtitle(subtitle ?: activity.getString(R.string.unlock_prompt_subtitle))
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
        prompt.authenticate(
            BiometricPrompt.CryptoObject(cipher),
            CancellationSignal(),
            activity.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val c = result.cryptoObject?.cipher ?: cipher
                    try {
                        if (setUp) VaultSession.finishUnlock(activity, c) else VaultSession.finishSetup(activity, c)
                        onResult(null)
                    } catch (e: GeneralSecurityException) {
                        Log.e(TAG, "vault key operation failed", e)
                        onResult(UnlockFailure.ERROR)
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    Log.i(TAG, "prompt ended: $errorCode")
                    onResult(
                        when (errorCode) {
                            BiometricPrompt.BIOMETRIC_ERROR_CANCELED, BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED -> UnlockFailure.CANCELLED
                            else -> UnlockFailure.ERROR
                        },
                    )
                }
            },
        )
    }
}
