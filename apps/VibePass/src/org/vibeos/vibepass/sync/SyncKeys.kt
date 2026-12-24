// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.sync

import android.crypto.hpke.Hpke
import android.crypto.hpke.Message
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** X-Wing HPKE through Android's public HPKE API (Conscrypt underneath), PROTOCOL.md §3. */
class AndroidSlotKem : SlotKem {
    override fun generate(): Pair<ByteArray, ByteArray> {
        val kp = KeyPairGenerator.getInstance("XWING").generateKeyPair()
        return kp.public.encoded to kp.private.encoded
    }

    override fun seal(publicKey: ByteArray, info: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        val pk = KeyFactory.getInstance("XWING").generatePublic(X509EncodedKeySpec(publicKey))
        val m = Hpke.getInstance(SlotKem.SUITE).seal(pk, info, plaintext, aad)
        check(m.encapsulated.size == SlotKem.ENC_LENGTH)
        return m.encapsulated + m.ciphertext
    }

    override fun open(privateKey: ByteArray, info: ByteArray, sealed: ByteArray, aad: ByteArray): ByteArray {
        val sk = KeyFactory.getInstance("XWING").generatePrivate(PKCS8EncodedKeySpec(privateKey))
        val m = Message(sealed.copyOf(SlotKem.ENC_LENGTH), sealed.copyOfRange(SlotKem.ENC_LENGTH, sealed.size))
        return Hpke.getInstance(SlotKem.SUITE).open(sk, info, m, aad)
    }
}

/**
 * This phone's two sync keys in StrongBox (PROTOCOL.md §3, §5): the P-256 sign-in key and the AES-256-GCM key U_c
 * that seals this phone's slot private key. Both work only for [AUTH_SECONDS] after the owner's fingerprint or
 * screen-lock PIN (any VibePass prompt, the vault unlock included), only while the phone is unlocked; adding a
 * fingerprint keeps them. Same Keystore settings as the vault's own key ([org.vibeos.vibepass.vault.VaultKeys]),
 * with a time window instead of per-use authentication, so one prompt covers a sync.
 */
object SyncKeys {
    const val SIGN_ALIAS = "vibepass_sync_signin_v1"
    const val SLOT_ALIAS = "vibepass_sync_slot_v1"
    const val AUTH_SECONDS = 60
    private const val KEYSTORE = "AndroidKeyStore"

    private fun keyStore() = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private fun KeyGenParameterSpec.Builder.guarded() = setIsStrongBoxBacked(true)
        .setUserAuthenticationRequired(true)
        .setUserAuthenticationParameters(AUTH_SECONDS, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
        .setInvalidatedByBiometricEnrollment(false)
        .setUnlockedDeviceRequired(true)

    /** New keys for a phone that joins sync (any earlier ones are replaced). */
    fun create() {
        delete()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE).apply {
            initialize(
                KeyGenParameterSpec.Builder(SIGN_ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .guarded().build(),
            )
        }.generateKeyPair()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(SLOT_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .guarded().build(),
            )
        }.generateKey()
    }

    fun exist(): Boolean = keyStore().let { it.containsAlias(SIGN_ALIAS) && it.containsAlias(SLOT_ALIAS) }

    fun delete() {
        val ks = keyStore()
        ks.deleteEntry(SIGN_ALIAS)
        ks.deleteEntry(SLOT_ALIAS)
    }

    fun signer(credentialId: ByteArray): PhoneSigner = object : PhoneSigner {
        private val ks = keyStore()
        override val credentialId = credentialId
        override val publicKey = ks.getCertificate(SIGN_ALIAS).publicKey as ECPublicKey
        /** Throws UserNotAuthenticatedException outside the time window after the owner's fingerprint or PIN. */
        override fun sign(message: ByteArray): ByteArray = Signature.getInstance("SHA256withECDSA").run {
            initSign(ks.getKey(SIGN_ALIAS, null) as PrivateKey)
            update(message)
            sign()
        }
    }

    /** U_c of this phone: nonce ‖ AES-256-GCM, aad = credential id (the Keystore picks the nonce). */
    val sealer = object : SlotSealer {
        private fun key() = keyStore().getKey(SLOT_ALIAS, null) as SecretKey

        override fun seal(credential: ByteArray, privateKey: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key())
            c.updateAAD(credential)
            val out = c.doFinal(privateKey)
            check(c.iv.size == 12)
            return c.iv + out
        }

        override fun open(credential: ByteArray, sealed: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, 12))
            c.updateAAD(credential)
            return try {
                c.doFinal(sealed, 12, sealed.size - 12)
            } catch (e: javax.crypto.AEADBadTagException) {
                throw SyncCrypto.Tampered("slot private key does not open")
            }
        }
    }
}
