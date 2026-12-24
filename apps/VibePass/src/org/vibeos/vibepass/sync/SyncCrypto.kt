// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.sync

import org.vibeos.vibepass.util.sha256
import org.vibeos.vibepass.vault.Record
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** One entry as the server stores it (services/vibepass-sync/PROTOCOL.md §2): tag, HLC, sealed envelope. */
class Entry(val tag: ByteArray, val hlc: String, val blob: ByteArray)

/** One key slot (PROTOCOL.md §3), as `PUT /v1/slots/{id}` takes it and `GET /v1/slots` returns it. */
class Slot(
    val credential: ByteArray,
    val epoch: Long,
    val encapsulatedKey: ByteArray,
    val encryptedPublicKey: ByteArray,
    val encryptedPrivateKey: ByteArray,
)

/**
 * The KEM of the key slots: X-Wing (ML-KEM-768 + X25519) HPKE, base mode, HKDF-SHA256, AES-256-GCM (RFC 9180,
 * draft-connolly-cfrg-xwing-kem). The phone uses `android.crypto.hpke.Hpke` ([AndroidSlotKem]); the host tests use
 * Conscrypt's HPKE directly, which is what that API runs on.
 */
interface SlotKem {
    /** A new key pair: public key (X.509 SubjectPublicKeyInfo) and private key (PKCS#8, holds the 32-byte seed). */
    fun generate(): Pair<ByteArray, ByteArray>
    /** Single-shot seal to [publicKey]: encapsulated key ‖ ciphertext. */
    fun seal(publicKey: ByteArray, info: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray
    fun open(privateKey: ByteArray, info: ByteArray, sealed: ByteArray, aad: ByteArray): ByteArray

    companion object {
        const val SUITE = "XWING/HKDF_SHA256/AES_256_GCM"
        /** X-Wing encapsulated key length (draft-connolly-cfrg-xwing-kem §5: ML-KEM-768 ciphertext + X25519 share). */
        const val ENC_LENGTH = 1120
    }
}

/**
 * The sync format of PROTOCOL.md §2–3: keys derived from the vault key K, record tags and envelopes, key-slot parts.
 * Everything here is pure JCA, so the host tests run the same code as the phone.
 */
object SyncCrypto {
    private const val NONCE = 12
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    const val KIND_RECORD = "record"
    const val KIND_HISTORY = "history"

    /** HPKE info of every slot. */
    val SLOT_INFO = "vibepass/sync/v1 slot".toByteArray()
    /** The PRF input of a YubiKey slot; the hmac-secret salt is SHA-256("WebAuthn PRF" 0 input) (WebAuthn L3 §10.1.4). */
    val PRF_INPUT = "vibepass/sync/v1 slot".toByteArray()

    class Tampered(message: String) : GeneralSecurityException(message)

    /** HKDF-Expand (RFC 5869 §2.3) for one block; K is uniformly random, so Extract is skipped (§3.3). */
    fun expand(prk: ByteArray, info: String, length: Int = 32): ByteArray {
        require(length <= 32)
        return hmac(prk, info.toByteArray() + byteArrayOf(1)).copyOf(length)
    }

    /** Keys derived from one vault key. */
    class Keys(k: ByteArray) {
        init { require(k.size == 32) { "vault key must be 32 bytes" } }
        internal val tagKey = expand(k, "vibepass/sync/v1 tag")
        internal val envKey = expand(k, "vibepass/sync/v1 envelope")
        internal val publicKeyKey = expand(k, "vibepass/sync/v1 slot public key")
    }

    fun tag(keys: Keys, item: String, field: String): ByteArray =
        hmac(keys.tagKey, item.toByteArray() + byteArrayOf(0) + field.toByteArray())

    /** Envelope of one record or history entry (PROTOCOL.md §2). */
    fun seal(keys: Keys, kind: String, r: Record): Entry {
        val tag = tag(keys, r.item, r.field)
        val payload = ByteArrayOutputStream().also { b ->
            DataOutputStream(b).apply { writeLengthPrefixed(r.item); writeLengthPrefixed(r.field); write(r.sealed) }
        }.toByteArray()
        return Entry(tag, r.hlc, gcmSeal(keys.envKey, payload, aad(kind, tag, r.hlc)))
    }

    /** Opens an envelope and checks that its tag is the one of the item and field inside. */
    fun open(keys: Keys, kind: String, e: Entry): Record {
        val payload = try {
            gcmOpen(keys.envKey, e.blob, aad(kind, e.tag, e.hlc))
        } catch (x: GeneralSecurityException) {
            throw Tampered("envelope does not open")
        }
        val r = try {
            DataInputStream(payload.inputStream()).run {
                val item = readLengthPrefixed(); val field = readLengthPrefixed()
                Record(item, field, e.hlc, readBytes())
            }
        } catch (x: java.io.IOException) {
            throw Tampered("envelope payload is malformed")
        }
        if (!MessageDigest.isEqual(tag(keys, r.item, r.field), e.tag)) throw Tampered("tag does not match the envelope")
        return r
    }

    /** `encrypted_public_key`: the credential's slot public key sealed with K, so the server cannot swap it. */
    fun sealPublicKey(keys: Keys, credential: ByteArray, publicKey: ByteArray): ByteArray =
        gcmSeal(keys.publicKeyKey, publicKey, credential)

    fun openPublicKey(keys: Keys, credential: ByteArray, sealed: ByteArray): ByteArray = try {
        gcmOpen(keys.publicKeyKey, sealed, credential)
    } catch (x: GeneralSecurityException) {
        throw Tampered("slot public key does not open")
    }

    /** `encrypted_private_key`: the slot private key sealed with the credential's own key U_c. */
    fun sealPrivateKey(u: ByteArray, credential: ByteArray, privateKey: ByteArray): ByteArray = gcmSeal(u, privateKey, credential)

    fun openPrivateKey(u: ByteArray, credential: ByteArray, sealed: ByteArray): ByteArray = try {
        gcmOpen(u, sealed, credential)
    } catch (x: GeneralSecurityException) {
        throw Tampered("slot private key does not open")
    }

    /** `encapsulated_key` aad: credential id ‖ u64(epoch). */
    fun slotAad(credential: ByteArray, epoch: Long): ByteArray =
        credential + ByteBuffer.allocate(8).putLong(epoch).array()

    /** A full slot for [credential] holding [k] at [epoch]; [privateKeySealed] is kept from the credential's set-up. */
    fun slot(kem: SlotKem, k: ByteArray, credential: ByteArray, epoch: Long, publicKey: ByteArray, privateKeySealed: ByteArray): Slot {
        val keys = Keys(k)
        return Slot(
            credential = credential,
            epoch = epoch,
            encapsulatedKey = kem.seal(publicKey, SLOT_INFO, k, slotAad(credential, epoch)),
            encryptedPublicKey = sealPublicKey(keys, credential, publicKey),
            encryptedPrivateKey = privateKeySealed,
        )
    }

    /** K from a slot, given the slot's private key. */
    fun openSlot(kem: SlotKem, slot: Slot, privateKey: ByteArray): ByteArray {
        val k = try {
            kem.open(privateKey, SLOT_INFO, slot.encapsulatedKey, slotAad(slot.credential, slot.epoch))
        } catch (x: GeneralSecurityException) {
            throw Tampered("slot does not open")
        }
        if (k.size != 32) throw Tampered("slot holds no vault key")
        // The slot's own public key must open with this K: a slot from someone without K is refused.
        openPublicKey(Keys(k), slot.credential, slot.encryptedPublicKey)
        return k
    }

    /** U_c of a YubiKey: from its PRF (hmac-secret) output for [PRF_INPUT]. */
    fun yubiKeySlotKey(prfOutput: ByteArray): ByteArray = expand(prfOutput, "vibepass/sync/v1 key slot")

    /** The hmac-secret salt the PRF input becomes; documented in PROTOCOL.md §3. */
    fun prfSalt(): ByteArray = sha256("WebAuthn PRF".toByteArray() + byteArrayOf(0) + PRF_INPUT)

    fun randomKey(): ByteArray = ByteArray(32).also(random::nextBytes)

    private fun aad(kind: String, tag: ByteArray, hlc: String): ByteArray =
        "vibepass/sync/v1 $kind".toByteArray() + byteArrayOf(0) + tag + byteArrayOf(0) + hlc.toByteArray()

    private fun gcmSeal(key: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE).also(random::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        c.updateAAD(aad)
        return nonce + c.doFinal(plaintext)
    }

    private fun gcmOpen(key: ByteArray, sealed: ByteArray, aad: ByteArray): ByteArray {
        if (sealed.size < NONCE + TAG_BITS / 8) throw Tampered("too short")
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, sealed, 0, NONCE))
        c.updateAAD(aad)
        return c.doFinal(sealed, NONCE, sealed.size - NONCE)
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }

    private fun DataOutputStream.writeLengthPrefixed(s: String) {
        val b = s.toByteArray()
        require(b.size <= 0xFFFF)
        writeShort(b.size); write(b)
    }

    private fun DataInputStream.readLengthPrefixed(): String {
        val n = readUnsignedShort()
        return String(ByteArray(n).also { readFully(it) })
    }
}
