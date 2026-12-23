// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.vault

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * The vault key while unlocked, in this process only. Locks after [VaultSettings.lockMinutes] without use, when the
 * screen turns off (if [VaultSettings.lockOnScreenOff]), or when the process ends. Bitwarden and KeePassDX keep the
 * decrypted key in memory the same way; the timeout and screen-off choices match Bitwarden's "vault timeout".
 */
object VaultSession {

    private val handler = Handler(Looper.getMainLooper())
    private var vault: Vault? = null
    private var keyBytes: ByteArray? = null
    private var lastUse = 0L
    private var settings: VaultSettings? = null
    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked

    /** Increments on every change, so screens can refresh their lists. */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision

    private val lockRunnable = Runnable { lockIfExpired() }

    fun isSetUp(context: Context): Boolean = db(context).meta(VaultDb.META_WRAPPED) != null && VaultKeys.hasWrapKey()

    /** The unlocked vault, or null. Counts as use (pushes the timeout back). */
    @Synchronized
    fun vault(context: Context): Vault? {
        lockIfExpired()
        val v = vault ?: return null
        touch(context)
        return v
    }

    @Synchronized
    fun changed() { _revision.value++ }

    /** Setup, after the owner authenticated [cipher] (encrypt mode): makes and stores a new vault key. */
    @Synchronized
    fun finishSetup(context: Context, cipher: Cipher) {
        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val wrapped = cipher.doFinal(raw)
        val device = ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        db(context).putMeta(
            mapOf(VaultDb.META_WRAPPED to wrapped, VaultDb.META_IV to cipher.iv, VaultDb.META_DEVICE to device.toByteArray()),
        )
        open(context, raw)
    }

    /** Unlock, after the owner authenticated [cipher] (decrypt mode, from [VaultKeys.decryptCipher]). */
    @Synchronized
    fun finishUnlock(context: Context, cipher: Cipher) {
        open(context, cipher.doFinal(db(context).meta(VaultDb.META_WRAPPED)))
    }

    fun unlockCipher(context: Context): Cipher = VaultKeys.decryptCipher(db(context).meta(VaultDb.META_IV)!!)

    @Synchronized
    fun lock() {
        keyBytes?.fill(0)
        keyBytes = null
        vault = null
        handler.removeCallbacks(lockRunnable)
        _unlocked.value = false
        _revision.value++
    }

    fun onScreenOff(context: Context) {
        if (settings(context).lockOnScreenOff) lock()
    }

    private fun open(context: Context, raw: ByteArray) {
        val d = db(context)
        val device = String(d.meta(VaultDb.META_DEVICE)!!)
        keyBytes = raw
        vault = Vault(d, SecretKeySpec(raw, "AES"), HlcClock(device))
        _unlocked.value = true
        _revision.value++
        touch(context)
    }

    private fun touch(context: Context) {
        lastUse = SystemClock.elapsedRealtime()
        handler.removeCallbacks(lockRunnable)
        handler.postDelayed(lockRunnable, settings(context).lockMinutes * 60_000L)
    }

    @Synchronized
    private fun lockIfExpired() {
        val s = settings ?: return
        if (vault != null && SystemClock.elapsedRealtime() - lastUse >= s.lockMinutes * 60_000L) lock()
    }

    private fun settings(context: Context): VaultSettings = settings ?: VaultSettings(context.applicationContext).also { settings = it }

    @Volatile private var dbInstance: VaultDb? = null

    fun db(context: Context): VaultDb = dbInstance ?: synchronized(this) {
        dbInstance ?: VaultDb(context.applicationContext).also { dbInstance = it }
    }
}

/** Owner choices for locking (Settings screen). */
class VaultSettings(context: Context) {
    private val prefs = context.getSharedPreferences("vibepass", Context.MODE_PRIVATE)

    var lockMinutes: Int
        get() = prefs.getInt(KEY_LOCK_MINUTES, DEFAULT_LOCK_MINUTES)
        set(v) { prefs.edit().putInt(KEY_LOCK_MINUTES, v).apply() }

    var lockOnScreenOff: Boolean
        get() = prefs.getBoolean(KEY_SCREEN_OFF, true)
        set(v) { prefs.edit().putBoolean(KEY_SCREEN_OFF, v).apply() }

    companion object {
        private const val KEY_LOCK_MINUTES = "lock_minutes"
        private const val KEY_SCREEN_OFF = "lock_on_screen_off"
        const val DEFAULT_LOCK_MINUTES = 15
        val LOCK_CHOICES = listOf(1, 5, 15, 30, 60)
    }
}
