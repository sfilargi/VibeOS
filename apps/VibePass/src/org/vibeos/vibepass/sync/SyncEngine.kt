// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.sync

import org.vibeos.vibepass.vault.RecordStore
import org.vibeos.vibepass.vault.Vault
import javax.crypto.spec.SecretKeySpec

/** Where this phone is in the server's history: the vault-key epoch and the last sequence number merged. */
interface SyncState {
    var epoch: Long
    var seq: Long
}

/** The server has a newer vault key than this phone: open this phone's slot for it, then sync again. */
class EpochChanged : Exception("the vault key was replaced on another device")

class SyncResult(val changed: Int, val pushed: Int, val rotate: Boolean)

/**
 * One sync round (PROTOCOL.md §2, §4, §7): pull everything after [SyncState.seq] and merge it (newest HLC wins per
 * field, history kept), then upload the outbox. A different epoch on the server stops the round with [EpochChanged].
 * Like Etebase and Standard Notes clients: a sync token for pulls and an outbox for pushes.
 */
class SyncEngine(
    private val api: SyncApi,
    private val store: RecordStore,
    private val state: SyncState,
    private val pageEntries: Int = PAGE,
) {

    fun sync(vault: Vault, k: ByteArray): SyncResult {
        val keys = SyncCrypto.Keys(k)
        val (changed, rotate) = pull(vault, keys)
        val pushed = push(keys)
        return SyncResult(changed, pushed, rotate)
    }

    private fun pull(vault: Vault, keys: SyncCrypto.Keys): Pair<Int, Boolean> {
        var changed = 0
        var rotate: Boolean
        do {
            val ch = try {
                api.pull(state.seq)
            } catch (e: SyncApiException) {
                // The server was reset or restored from an older backup: start over from 0.
                if (e.code == "since_ahead") { state.seq = 0; api.pull(0) } else throw e
            }
            if (ch.epoch != state.epoch) throw EpochChanged()
            val records = ch.records.map { SyncCrypto.open(keys, SyncCrypto.KIND_RECORD, it) }
            val history = ch.history.map { SyncCrypto.open(keys, SyncCrypto.KIND_HISTORY, it) }
            changed += vault.merge(records)
            vault.mergeHistory(history)
            state.seq = ch.seq
            rotate = ch.rotate
        } while (ch.more)
        return changed to rotate
    }

    /** Uploads the outbox in pages. A record replaced since it was queued goes up with its own, newer entry. */
    private fun push(keys: SyncCrypto.Keys): Int {
        var pushed = 0
        while (true) {
            val batch = store.outbox(pageEntries)
            if (batch.isEmpty()) return pushed
            val records = ArrayList<Entry>()
            val history = ArrayList<Entry>()
            for (o in batch) {
                if (o.history) {
                    store.historyEntry(o.item, o.field, o.hlc)?.let { history += SyncCrypto.seal(keys, SyncCrypto.KIND_HISTORY, it) }
                } else {
                    store.record(o.item, o.field)?.takeIf { it.hlc == o.hlc }?.let { records += SyncCrypto.seal(keys, SyncCrypto.KIND_RECORD, it) }
                }
            }
            if (records.isNotEmpty() || history.isNotEmpty()) {
                try {
                    api.push(state.epoch, records, history)
                } catch (e: SyncApiException) {
                    if (e.code == "epoch") throw EpochChanged()
                    throw e
                }
            }
            store.sent(batch)
            pushed += records.size + history.size
        }
    }

    /**
     * Replaces the vault key (PROTOCOL.md §4): pulls first, seals every record and history entry under a new key K',
     * gives every slot holder K' (their public keys open with the current K, so the server cannot add one of its own),
     * and sends it all as one rotation. Returns K' and the new epoch; the caller stores K' locally
     * ([org.vibeos.vibepass.vault.VaultSession.replaceKey]). The server refuses it ("stale") if another phone pushed
     * after the pull: then pull and try again.
     */
    fun rotate(vault: Vault, k: ByteArray, kem: SlotKem): Pair<ByteArray, Long> {
        val keys = SyncCrypto.Keys(k)
        pull(vault, keys)
        val k2 = SyncCrypto.randomKey()
        val keys2 = SyncCrypto.Keys(k2)
        val (records, history) = vault.resealed(SecretKeySpec(k2, "AES"))
        val (epoch, slots) = api.slots()
        if (epoch != state.epoch) throw EpochChanged()
        val next = epoch + 1
        val newSlots = slots.map { s ->
            val pk = SyncCrypto.openPublicKey(keys, s.credential, s.encryptedPublicKey)
            SyncCrypto.slot(kem, k2, s.credential, next, pk, s.encryptedPrivateKey)
        }
        val (newEpoch, seq) = api.rotate(
            epoch, state.seq,
            records.map { SyncCrypto.seal(keys2, SyncCrypto.KIND_RECORD, it) },
            history.map { SyncCrypto.seal(keys2, SyncCrypto.KIND_HISTORY, it) },
            newSlots,
        )
        state.epoch = newEpoch
        state.seq = seq
        return k2 to newEpoch
    }

    companion object {
        /** Entries per push request (the server takes up to 100 000). */
        const val PAGE = 2000

        /** Opens this credential's slot at the server's current epoch: K' and its epoch. */
        fun openOwnSlot(api: SyncApi, kem: SlotKem, credential: ByteArray, unseal: (ByteArray) -> ByteArray): Pair<ByteArray, Long> {
            val (epoch, slots) = api.slots()
            val slot = slots.firstOrNull { it.credential.contentEquals(credential) }
                ?: throw SyncApiException(404, "not_found", "this device has no key slot")
            val privateKey = unseal(slot.encryptedPrivateKey)
            return SyncCrypto.openSlot(kem, slot, privateKey) to epoch
        }
    }
}
