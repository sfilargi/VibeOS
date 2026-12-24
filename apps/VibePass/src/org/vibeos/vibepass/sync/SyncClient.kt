// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.sync

import org.json.JSONObject
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.vault.RecordStore
import org.vibeos.vibepass.vault.Vault

/**
 * Seals a credential's slot private key with the credential's own key U_c (PROTOCOL.md §3): a StrongBox key on a
 * phone, the PRF output of a YubiKey.
 */
interface SlotSealer {
    fun seal(credential: ByteArray, privateKey: ByteArray): ByteArray
    fun open(credential: ByteArray, sealed: ByteArray): ByteArray
}

/** U_c held as bytes: a YubiKey's, derived from its PRF output. */
class PrfSlotSealer(prfOutput: ByteArray) : SlotSealer {
    private val u = SyncCrypto.yubiKeySlotKey(prfOutput)
    override fun seal(credential: ByteArray, privateKey: ByteArray) = SyncCrypto.sealPrivateKey(u, credential, privateKey)
    override fun open(credential: ByteArray, sealed: ByteArray) = SyncCrypto.openPrivateKey(u, credential, sealed)
}

/** A YubiKey sign-in: the server session and the key's PRF output for the slot input. */
class KeySignIn(val signIn: SignIn, val prfOutput: ByteArray)

/**
 * The sync flows of PROTOCOL.md §6, without the platform: the phone's signer and slot key, the NFC taps, the
 * owner's fingerprint for a new local vault key and the screens are given by the caller. Each flow leaves the
 * server and [state] consistent when a step fails; a flow can be run again.
 */
class SyncClient(
    val api: SyncApi,
    val rpId: String,
    private val kem: SlotKem,
    private val store: RecordStore,
    private val state: SyncState,
) {
    val engine = SyncEngine(api, store, state)

    fun signInPhone(phone: PhoneCredential, credentialId: ByteArray): SignIn {
        val c = api.signInBegin(credentialId, SyncApi.KIND_PHONE)
        return api.signInFinish(c.id, phone.signIn(c.publicKey, rpId))
    }

    /**
     * Registers this phone (§6): with the server's setup code on the first phone, else with the current session (a
     * YubiKey's, when joining). The caller records [credentialId] right after this returns, so that
     * [finishSetUp] can run again if anything after it fails.
     */
    fun registerPhone(name: String, phone: PhoneCredential, setupCode: String? = null) {
        val c = api.registerBegin(SyncApi.KIND_PHONE, name, setupCode)
        api.registerFinish(c.id, phone.register(c.publicKey, rpId))
    }

    /**
     * The rest of a phone's set-up, safe to repeat: signs it in, stores its slot for the vault key [k] if the server
     * has none for it yet, and queues the local vault for upload if that has not started. Returns the epoch.
     */
    fun finishSetUp(phone: PhoneCredential, credentialId: ByteArray, sealer: SlotSealer, k: ByteArray): Long {
        signInPhone(phone, credentialId)
        val (epoch, slots) = api.slots()
        if (slots.none { it.credential.contentEquals(credentialId) }) addSlot(credentialId, sealer, k, epoch)
        if (!store.queueing) start(epoch)
        return epoch
    }

    /** First phone (§6): registers it with the setup code, stores its slot, then uploads the whole vault. */
    fun setUpFirstPhone(setupCode: String, name: String, phone: PhoneCredential, credentialId: ByteArray, sealer: SlotSealer, vault: Vault, k: ByteArray) {
        registerPhone(name, phone, setupCode)
        finishSetUp(phone, credentialId, sealer, k)
        engine.sync(vault, k)
    }

    /** A phone joining with a YubiKey's session ([KeySignIn]): registered, its slot stored, its vault queued. */
    fun addThisPhone(name: String, phone: PhoneCredential, credentialId: ByteArray, sealer: SlotSealer, k: ByteArray): Long {
        registerPhone(name, phone)
        return finishSetUp(phone, credentialId, sealer, k)
    }

    /** A phone that has the vault key now (first set-up or joined): its local vault is queued for upload. */
    fun start(epoch: Long) {
        state.epoch = epoch
        state.seq = 0
        store.transaction {
            store.queueing = true
            store.queueAll()
        }
    }

    fun addSlot(credential: ByteArray, sealer: SlotSealer, k: ByteArray, epoch: Long) {
        val (publicKey, privateKey) = kem.generate()
        api.putSlot(SyncCrypto.slot(kem, k, credential, epoch, publicKey, sealer.seal(credential, privateKey)))
    }

    // ---------------------------------------------------------------- YubiKeys (§6)

    /** Creation options for a new YubiKey, with PRF (CTAP hmac-secret) asked for. Needs a signed-in session. */
    fun keyRegistration(name: String): Ceremony {
        val c = api.registerBegin(SyncApi.KIND_KEY, name)
        checkRp(c.publicKey.optJSONObject("rp")?.optString("id"))
        val o = JSONObject(c.publicKey.toString())
        o.put("extensions", (o.optJSONObject("extensions") ?: JSONObject()).put("prf", JSONObject()))
        return Ceremony(c.id, o)
    }

    /** A security key signs only for this server's relying party (the server cannot borrow it for another site). */
    private fun checkRp(id: String?) {
        if (id != rpId) throw PhoneCredential.WrongServer("the server asked for $id, not $rpId")
    }

    /** Stores the new key's credential; refuses a key that cannot give a PRF (it could not hold a slot). */
    fun finishKeyRegistration(c: Ceremony, credentialJson: String): ServerCredential {
        val enabled = JSONObject(credentialJson).optJSONObject("clientExtensionResults")?.optJSONObject("prf")?.optBoolean("enabled") == true
        if (!enabled) throw SyncApiException(400, "prf", "this security key has no hmac-secret, so it cannot hold the vault key")
        return api.registerFinish(c.id, withoutPrf(credentialJson))
    }

    /** Request options for a YubiKey sign-in ([credential] for one key, null for any), with the slot's PRF input. */
    fun keySignIn(credential: ByteArray?): Ceremony {
        val c = api.signInBegin(credential, SyncApi.KIND_KEY)
        checkRp(c.publicKey.optString("rpId"))
        val o = JSONObject(c.publicKey.toString())
        val prf = JSONObject().put("eval", JSONObject().put("first", B64.enc(SyncCrypto.PRF_INPUT)))
        o.put("extensions", (o.optJSONObject("extensions") ?: JSONObject()).put("prf", prf))
        return Ceremony(c.id, o)
    }

    fun finishKeySignIn(c: Ceremony, credentialJson: String): KeySignIn {
        val prf = JSONObject(credentialJson).optJSONObject("clientExtensionResults")?.optJSONObject("prf")
            ?.optJSONObject("results")?.optString("first")?.takeIf { it.isNotEmpty() }
            ?: throw SyncApiException(400, "prf", "the security key gave no PRF output")
        return KeySignIn(api.signInFinish(c.id, withoutPrf(credentialJson)), B64.dec(prf))
    }

    /** After a new key's registration and its first sign-in: its slot for [k]. */
    fun addKeySlot(key: KeySignIn, k: ByteArray) {
        addSlot(key.signIn.credential, PrfSlotSealer(key.prfOutput), k, state.epoch)
    }

    /** New or replacement phone: the vault key from a YubiKey's slot, and its epoch. */
    fun vaultKeyFromKey(key: KeySignIn): Pair<ByteArray, Long> =
        SyncEngine.openOwnSlot(api, kem, key.signIn.credential) { PrfSlotSealer(key.prfOutput).open(key.signIn.credential, it) }

    // ---------------------------------------------------------------- removing, new epochs (§4, §6)

    companion object {
        /**
         * The response as the server may see it: the PRF results open the key's slot, so they never leave the phone.
         * (The authenticator data keeps the key's hmac-secret output, encrypted to this phone's key agreement only.)
         */
        fun withoutPrf(credentialJson: String): String {
            val o = JSONObject(credentialJson)
            o.optJSONObject("clientExtensionResults")?.remove("prf")
            return o.toString()
        }
    }

    /** Removes a phone or key; the vault key must then be replaced ([SyncEngine.rotate]). */
    fun remove(credential: ByteArray) = api.deleteCredential(credential)

    /** Another phone replaced the vault key: K' from this phone's slot. The caller stores it, then calls [newEpoch]. */
    fun vaultKeyFromOwnSlot(credentialId: ByteArray, sealer: SlotSealer): Pair<ByteArray, Long> =
        SyncEngine.openOwnSlot(api, kem, credentialId) { sealer.open(credentialId, it) }

    /** This phone stores the vault under K' of [epoch] now: everything is pulled again under the new tags. */
    fun newEpoch(epoch: Long) {
        state.epoch = epoch
        state.seq = 0
    }
}
