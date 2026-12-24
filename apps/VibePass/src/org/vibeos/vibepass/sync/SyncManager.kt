// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.sync

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.security.keystore.UserNotAuthenticatedException
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.util.sha256
import org.vibeos.vibepass.vault.VaultDb
import org.vibeos.vibepass.vault.VaultSession
import java.io.IOException
import java.net.URI
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import javax.crypto.Cipher

/** What sync is doing, for Settings → Sync. */
data class SyncStatus(
    val on: Boolean = false,
    val state: State = State.IDLE,
    /** Last successful sync (ms), 0 if none. */
    val lastSync: Long = 0,
    /** What went wrong, for [State.ERROR]. */
    val detail: String? = null,
) {
    enum class State {
        IDLE,
        SYNCING,
        /** The server cannot be reached (away from home without the VPN). */
        OFFLINE,
        /** The sign-in key needs the owner's fingerprint or PIN first (next unlock, or Sync now). */
        NEEDS_CONFIRMATION,
        /** Another phone replaced the vault key: this phone takes it with the owner's fingerprint or PIN. */
        NEW_VAULT_KEY,
        /** A phone or key was removed and the vault key is not replaced yet. */
        REPLACE_VAULT_KEY,
        /** This phone was removed from sync on another phone. */
        REMOVED,
        ERROR,
    }
}

/**
 * VibePass sync on the phone (PROTOCOL.md): state in the vault file's meta table, keys in StrongBox ([SyncKeys]),
 * the flows of [SyncClient]. Syncs while the vault is unlocked (the vault key is only in memory then): on unlock,
 * a few seconds after a change, and every few minutes. Flows that need the owner (set up, join, add a key, remove,
 * take a new vault key) are started from Settings → Sync after a fingerprint or PIN prompt.
 */
object SyncManager : VaultSession.Listener {
    private const val TAG = "VibePassSync"
    private const val META_URL = "sync_url"
    private const val META_CREDENTIAL = "sync_credential"
    private const val META_EPOCH = "sync_epoch"
    private const val META_SEQ = "sync_seq"
    private const val META_LAST = "sync_last"
    /** Set while a phone is registered but its slot or first upload is not done yet ([SyncClient.finishSetUp]). */
    private const val META_SETTING_UP = "sync_setting_up"
    private const val PERIOD_MS = 5 * 60_000L
    private const val AFTER_CHANGE_MS = 3_000L

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var loop: Job? = null
    private var pending: Job? = null
    @Volatile private var cached: SyncClient? = null

    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status

    fun init(context: Context) {
        app = context.applicationContext
        VaultSession.listener = this
        _status.value = SyncStatus(on = isOn(), lastSync = db().metaLong(META_LAST))
    }

    private fun db(): VaultDb = VaultSession.db(app)

    fun isOn(): Boolean = db().meta(META_CREDENTIAL) != null

    fun serverUrl(): String = db().meta(META_URL)?.let { String(it) } ?: SyncApi.DEFAULT_URL

    /** This phone's credential id, while sync is on. */
    fun credentialId(): ByteArray? = db().meta(META_CREDENTIAL)

    private val state = object : SyncState {
        override var epoch: Long
            get() = db().metaLong(META_EPOCH)
            set(v) = db().putMeta(mapOf(META_EPOCH to long(v)))
        override var seq: Long
            get() = db().metaLong(META_SEQ)
            set(v) = db().putMeta(mapOf(META_SEQ to long(v)))
    }

    private fun client(url: String = serverUrl()): SyncClient {
        cached?.takeIf { it.api.base == url.trimEnd('/') }?.let { return it }
        val rpId = URI(url).host ?: throw IllegalArgumentException("not a server address: $url")
        return SyncClient(SyncApi(url), rpId, AndroidSlotKem(), db(), state).also { cached = it }
    }

    /** android:apk-key-hash of this app's signing certificate: the WebAuthn origin the server accepts (PROTOCOL.md §5). */
    fun origin(context: Context): String {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val cert = info.signingInfo!!.apkContentsSigners.single().toByteArray()
        return "android:apk-key-hash:" + B64.enc(sha256(cert))
    }

    private fun phone(credentialId: ByteArray) = PhoneCredential(SyncKeys.signer(credentialId), origin(app), app.packageName)

    fun deviceName(context: Context): String =
        Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() } ?: Build.MODEL

    // ---------------------------------------------------------------- background sync

    override fun unlocked() {
        if (!isOn()) return
        loop?.cancel()
        loop = scope.launch {
            while (true) {
                syncOnce()
                delay(PERIOD_MS)
            }
        }
    }

    override fun locked() {
        loop?.cancel(); loop = null
        pending?.cancel(); pending = null
    }

    override fun changed() {
        if (!isOn()) return
        pending?.cancel()
        pending = scope.launch { delay(AFTER_CHANGE_MS); syncOnce() }
    }

    /** One sync round, if the vault is unlocked. Problems become [status]; nothing is thrown. */
    suspend fun syncOnce() = mutex.withLock {
        if (!isOn()) return@withLock
        val vault = VaultSession.vaultForSync() ?: return@withLock
        val k = VaultSession.keyBytes() ?: return@withLock
        val c = client()
        set(SyncStatus.State.SYNCING)
        try {
            val id = credentialId()!!
            if (db().meta(META_SETTING_UP) != null) {
                c.finishSetUp(phone(id), id, SyncKeys.sealer, k)
                db().deleteMeta(META_SETTING_UP)
            }
            if (c.api.token == null) c.signInPhone(phone(id), id)
            val r = c.engine.sync(vault, k)
            val now = System.currentTimeMillis()
            db().putMeta(mapOf(META_LAST to long(now)))
            if (r.changed > 0) VaultSession.refreshed()
            _status.value = SyncStatus(on = true, state = if (r.rotate) SyncStatus.State.REPLACE_VAULT_KEY else SyncStatus.State.IDLE, lastSync = now)
        } catch (e: EpochChanged) {
            set(SyncStatus.State.NEW_VAULT_KEY)
        } catch (e: UserNotAuthenticatedException) {
            set(SyncStatus.State.NEEDS_CONFIRMATION)
        } catch (e: SyncApiException) {
            Log.w(TAG, "sync refused: ${e.status} ${e.code}")
            when {
                e.status == 401 && e.code == "unauthorized" && c.api.token == null -> retrySignedOut(c)
                else -> set(SyncStatus.State.ERROR, e.message)
            }
        } catch (e: IOException) {
            Log.i(TAG, "server not reachable: ${e.javaClass.simpleName}")
            set(SyncStatus.State.OFFLINE)
        } catch (e: GeneralSecurityException) {
            Log.e(TAG, "sync data did not open", e)
            set(SyncStatus.State.ERROR, e.message)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "sync failed", e)
            set(SyncStatus.State.ERROR, e.message ?: e.javaClass.simpleName)
        } finally {
            k.fill(0)
        }
    }

    /** A 401 after the session ended: sign in again once; a refused sign-in means this phone was removed. */
    private fun retrySignedOut(c: SyncClient) {
        try {
            c.signInPhone(phone(credentialId()!!), credentialId()!!)
            set(SyncStatus.State.IDLE)
        } catch (e: UserNotAuthenticatedException) {
            set(SyncStatus.State.NEEDS_CONFIRMATION)
        } catch (e: SyncApiException) {
            set(SyncStatus.State.REMOVED)
        } catch (e: IOException) {
            set(SyncStatus.State.OFFLINE)
        }
    }

    private fun set(s: SyncStatus.State, detail: String? = null) {
        _status.value = _status.value.copy(on = isOn(), state = s, detail = detail)
    }

    // ---------------------------------------------------------------- flows (each right after a prompt)

    /** First phone: the setup code the server printed. The vault must be unlocked. */
    suspend fun setUpFirstPhone(url: String, setupCode: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val vault = VaultSession.vaultForSync() ?: throw IllegalStateException("the vault is locked")
            val k = VaultSession.keyBytes()!!
            val credential = newCredentialId()
            SyncKeys.create()
            val c = client(url)
            c.registerPhone(deviceName(app), phone(credential), setupCode)
            registered(url, credential)
            c.finishSetUp(phone(credential), credential, SyncKeys.sealer, k)
            setUpDone()
            c.engine.sync(vault, k)
        }
        afterFlow()
    }

    /** A YubiKey's registration options for the tap screen (called off the main thread; signs this phone in). */
    fun keyRegistrationBlocking(name: String): Ceremony {
        val c = client()
        if (c.api.token == null) c.signInPhone(phone(credentialId()!!), credentialId()!!)
        return c.keyRegistration(name)
    }

    fun finishKeyRegistration(ce: Ceremony, json: String) = client().finishKeyRegistration(ce, json)

    fun keySignIn(credential: ByteArray?, url: String = serverUrl()): Ceremony = client(url).keySignIn(credential)

    fun finishKeySignIn(ce: Ceremony, json: String, url: String = serverUrl()): KeySignIn = client(url).finishKeySignIn(ce, json)

    /** After a new key's PRF sign-in: its slot, then this phone signs in again. */
    suspend fun addKeySlot(key: KeySignIn) = withContext(Dispatchers.IO) {
        val k = VaultSession.keyBytes() ?: throw IllegalStateException("the vault is locked")
        val c = client()
        c.addKeySlot(key, k)
        c.signInPhone(phone(credentialId()!!), credentialId()!!)
    }

    /**
     * New or replacement phone, after a YubiKey sign-in: the vault key from the key's slot, the local vault stored
     * under it ([cipher] from the prompt), this phone registered with its own slot, everything synced.
     */
    suspend fun join(url: String, key: KeySignIn, cipher: Cipher) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val c = client(url)
            val (k, _) = c.vaultKeyFromKey(key)
            VaultSession.replaceKey(app, cipher, k)
            val credential = newCredentialId()
            SyncKeys.create()
            c.registerPhone(deviceName(app), phone(credential))
            registered(url, credential)
            c.finishSetUp(phone(credential), credential, SyncKeys.sealer, k)
            setUpDone()
            c.engine.sync(VaultSession.vaultForSync()!!, k)
        }
        afterFlow()
    }

    /** Another phone replaced the vault key: K' from this phone's slot, stored with [cipher] (from the prompt). */
    suspend fun takeNewVaultKey(cipher: Cipher) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val c = client()
            val id = credentialId()!!
            if (c.api.token == null) c.signInPhone(phone(id), id)
            val (k2, epoch) = c.vaultKeyFromOwnSlot(id, SyncKeys.sealer)
            VaultSession.replaceKey(app, cipher, k2)
            c.newEpoch(epoch)
        }
        afterFlow()
    }

    /** Removes a phone or key, then replaces the vault key ([cipher] from the prompt stores the new one here). */
    suspend fun removeAndReplaceKey(credential: ByteArray?, cipher: Cipher) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val c = client()
            val id = credentialId()!!
            if (c.api.token == null) c.signInPhone(phone(id), id)
            if (credential != null) c.remove(credential)
            val vault = VaultSession.vaultForSync() ?: throw IllegalStateException("the vault is locked")
            val k = VaultSession.keyBytes()!!
            val (k2, _) = c.engine.rotate(vault, k, AndroidSlotKem())
            VaultSession.replaceKey(app, cipher, k2)
        }
        afterFlow()
    }

    /** Renames a phone or key on the server (the name only lives there). */
    suspend fun rename(credential: ByteArray, name: String) = withContext(Dispatchers.IO) {
        val c = client()
        if (c.api.token == null) c.signInPhone(phone(credentialId()!!), credentialId()!!)
        c.api.renameCredential(credential, name)
    }

    suspend fun credentials(): CredentialList = withContext(Dispatchers.IO) {
        val c = client()
        if (c.api.token == null) c.signInPhone(phone(credentialId()!!), credentialId()!!)
        c.api.credentials()
    }

    /** Sync now (Settings → Sync), right after a prompt so the sign-in key works. */
    suspend fun syncNow() = withContext(Dispatchers.IO) { syncOnce() }

    /** Sync off on this phone only: its keys and sync state are deleted; the vault stays. */
    suspend fun turnOff() = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching { cached?.api?.signOut() }
            val d = db()
            d.transaction {
                d.queueing = false
                for (k in listOf(META_CREDENTIAL, META_EPOCH, META_SEQ, META_LAST, META_URL, META_SETTING_UP)) d.deleteMeta(k)
            }
            d.clearOutbox()
            SyncKeys.delete()
            cached = null
            _status.value = SyncStatus()
        }
    }

    /** After a flow: background sync (re)starts, with a sync right away. */
    private fun afterFlow() {
        if (VaultSession.vaultForSync() != null) unlocked()
    }

    /** The server knows this phone now: sync is on here, set-up finishes on the next sync if this one stops. */
    private fun registered(url: String, credential: ByteArray) {
        db().putMeta(mapOf(META_URL to url.trimEnd('/').toByteArray(), META_CREDENTIAL to credential, META_SETTING_UP to byteArrayOf(1)))
        _status.value = SyncStatus(on = true, state = SyncStatus.State.SYNCING)
    }

    private fun setUpDone() {
        val now = System.currentTimeMillis()
        db().putMeta(mapOf(META_LAST to long(now)))
        db().deleteMeta(META_SETTING_UP)
        _status.value = SyncStatus(on = true, state = SyncStatus.State.IDLE, lastSync = now)
    }

    private fun newCredentialId(): ByteArray = SyncCrypto.randomKey().copyOf(16)

    private fun long(v: Long) = ByteBuffer.allocate(8).putLong(v).array()

    private fun VaultDb.metaLong(k: String): Long = meta(k)?.let { ByteBuffer.wrap(it).long } ?: 0
}
