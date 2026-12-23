// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.vault

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import javax.crypto.SecretKey

/** A login as the screens and autofill see it. Kept in memory only while the vault is unlocked. */
data class VaultItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val username: String = "",
    val password: String = "",
    /** "https://example.com/…" for websites, "androidapp://<package>" for apps (Bitwarden's URI forms). */
    val uris: List<String> = emptyList(),
    /** Code setup as the user gave it: otpauth://…, steam://…, or a bare base32 secret (otp/Otp.kt). */
    val totp: String = "",
    val notes: String = "",
    val favorite: Boolean = false,
    /** package → SHA-256 of signing certificates confirmed for that app (lower-case hex), for anti-spoofing. */
    val appCerts: Map<String, Set<String>> = emptyMap(),
    val deleted: Boolean = false,
    /** Passkeys of this login (Bitwarden keeps them in the login too). Removed only with [Vault.removePasskey]. */
    val passkeys: List<Passkey> = emptyList(),
    /** Earliest and latest field timestamps (ms); 0 for an item not saved yet. */
    val created: Long = 0,
    val updated: Long = 0,
) {
    val title: String get() = name.ifBlank { username }
}

data class HistoryEntry(val field: String, val value: String, val millis: Long)

/** One stored field value: the unit of storage and of sync. [sealed] is [FieldCrypto] output. */
class Record(val item: String, val field: String, val hlc: String, val sealed: ByteArray)

/** Persistence for records. [VaultDb] on the phone; an in-memory one in the tests. */
interface RecordStore {
    fun records(): List<Record>
    fun put(record: Record)
    fun history(item: String): List<Record>
    fun addHistory(record: Record)
    fun <T> transaction(block: () -> T): T
}

/**
 * The unlocked vault. Each item is a map of last-writer-wins fields ([Hlc] order); a write stores only the fields
 * that changed. A replaced or losing password goes to the item's history (append-only, so merges keep it), as
 * Bitwarden keeps password history. Deletion is a tombstone field, so it syncs like any other edit.
 */
class Vault(private val store: RecordStore, private val key: SecretKey, private val clock: HlcClock) {

    private val values = HashMap<String, HashMap<String, String>>()
    private val stamps = HashMap<String, HashMap<String, Hlc>>()
    private var cache: Map<String, VaultItem>? = null

    init {
        for (r in store.records()) {
            val hlc = Hlc.decode(r.hlc)
            clock.observe(hlc)
            values.getOrPut(r.item) { HashMap() }[r.field] = FieldCrypto.open(key, r.item, r.field, r.hlc, r.sealed)
            stamps.getOrPut(r.item) { HashMap() }[r.field] = hlc
        }
    }

    @Synchronized
    fun items(): List<VaultItem> = all().values.filter { !it.deleted }.sortedWith(ORDER)

    @Synchronized
    fun item(id: String): VaultItem? = all()[id]?.takeIf { !it.deleted }

    /** Stores the fields of [item] that differ from what is stored. Returns the item as stored. */
    @Synchronized
    fun put(item: VaultItem): VaultItem {
        val now = values[item.id].orEmpty()
        val wanted = encode(item)
        store.transaction {
            for ((field, value) in wanted) {
                val old = now[field]
                if (old == value || (old == null && value.isEmpty())) continue
                if (field in HISTORY_FIELDS && !old.isNullOrEmpty()) {
                    val h = (stamps[item.id]?.get(field) ?: clock.tick()).encode()
                    store.addHistory(Record(item.id, field, h, FieldCrypto.seal(key, item.id, field, h, old)))
                }
                write(item.id, field, value, clock.tick())
            }
        }
        cache = null
        return all().getValue(item.id)
    }

    enum class Imported { NEW, UPDATED, UNCHANGED }

    /**
     * Stores an imported [item] as of [revised] (ms, the source's last change), the way [merge] takes a record from
     * another copy: each field is stamped [revised] and replaces the stored value only when that value is older, so
     * a change made here after the export was written stays. [created] is kept as the item's creation time;
     * [history] (password, ms replaced) goes to the password history. Importing the same export again changes nothing.
     */
    @Synchronized
    fun import(item: VaultItem, created: Long, revised: Long, history: List<Pair<String, Long>>): Imported {
        val hlc = clock.at(revised)
        clock.observe(hlc)
        val existed = values.containsKey(item.id)
        val now = values[item.id].orEmpty()
        val wanted = encode(item).apply { put(F_CREATED, created.toString()) }
        var changed = false
        store.transaction {
            for ((field, value) in wanted) {
                val old = now[field]
                if (old == value || (old == null && value.isEmpty())) continue
                val mine = stamps[item.id]?.get(field)
                if (mine != null && mine >= hlc) continue
                if (mine != null && field in HISTORY_FIELDS && !old.isNullOrEmpty()) {
                    val h = mine.encode()
                    store.addHistory(Record(item.id, field, h, FieldCrypto.seal(key, item.id, field, h, old)))
                }
                write(item.id, field, value, hlc)
                changed = true
            }
            for ((password, millis) in history) {
                if (password.isEmpty()) continue
                val h = clock.at(millis).encode()
                store.addHistory(Record(item.id, F_PASSWORD, h, FieldCrypto.seal(key, item.id, F_PASSWORD, h, password)))
            }
        }
        cache = null
        return when {
            !existed -> Imported.NEW
            changed -> Imported.UPDATED
            else -> Imported.UNCHANGED
        }
    }

    /** Deletes one passkey of [id]: its field becomes empty (a tombstone that syncs like an edit). */
    @Synchronized
    fun removePasskey(id: String, credentialId: ByteArray) {
        val field = Passkey.fieldFor(credentialId)
        if (values[id]?.get(field).isNullOrEmpty()) return
        store.transaction { write(id, field, "", clock.tick()) }
        cache = null
    }

    /** The live passkeys for [rpId], with their logins. */
    @Synchronized
    fun passkeys(rpId: String): List<Pair<VaultItem, Passkey>> =
        items().flatMap { i -> i.passkeys.filter { it.rpId == rpId }.map { i to it } }

    @Synchronized
    fun delete(id: String) {
        if (values[id] == null) return
        store.transaction { write(id, F_DELETED, "1", clock.tick()) }
        cache = null
    }

    @Synchronized
    fun history(id: String): List<HistoryEntry> = store.history(id).map {
        HistoryEntry(it.field, FieldCrypto.open(key, it.item, it.field, it.hlc, it.sealed), Hlc.decode(it.hlc).millis)
    }.sortedByDescending { it.millis }

    /**
     * Merges records from another copy of the vault (the sync step). Each record must open with the vault key;
     * the newer timestamp wins; a losing password is kept in history. Returns how many fields changed.
     */
    @Synchronized
    fun merge(remote: List<Record>): Int {
        var changed = 0
        store.transaction {
            for (r in remote) {
                val value = FieldCrypto.open(key, r.item, r.field, r.hlc, r.sealed)
                val hlc = Hlc.decode(r.hlc)
                clock.observe(hlc)
                val mine = stamps[r.item]?.get(r.field)
                if (mine != null && mine >= hlc) {
                    if (mine != hlc && r.field in HISTORY_FIELDS && value.isNotEmpty() && value != values[r.item]?.get(r.field)) {
                        store.addHistory(r)
                    }
                    continue
                }
                val old = values[r.item]?.get(r.field)
                if (mine != null && r.field in HISTORY_FIELDS && !old.isNullOrEmpty() && old != value) {
                    val h = mine.encode()
                    store.addHistory(Record(r.item, r.field, h, FieldCrypto.seal(key, r.item, r.field, h, old)))
                }
                store.put(r)
                values.getOrPut(r.item) { HashMap() }[r.field] = value
                stamps.getOrPut(r.item) { HashMap() }[r.field] = hlc
                changed++
            }
        }
        cache = null
        return changed
    }

    /** Every stored record, sealed (what a sync would upload). */
    fun records(): List<Record> = store.records()

    private fun write(id: String, field: String, value: String, hlc: Hlc) {
        val h = hlc.encode()
        store.put(Record(id, field, h, FieldCrypto.seal(key, id, field, h, value)))
        values.getOrPut(id) { HashMap() }[field] = value
        stamps.getOrPut(id) { HashMap() }[field] = hlc
    }

    private fun all(): Map<String, VaultItem> = cache ?: values.mapValues { (id, f) -> decode(id, f) }.also { cache = it }

    private fun decode(id: String, f: Map<String, String>): VaultItem {
        val times = stamps[id]?.values.orEmpty().map { it.millis }
        return VaultItem(
            id = id,
            name = f[F_NAME].orEmpty(),
            username = f[F_USERNAME].orEmpty(),
            password = f[F_PASSWORD].orEmpty(),
            uris = f[F_URIS]?.takeIf { it.isNotEmpty() }?.let { s ->
                JSONArray(s).let { a -> List(a.length()) { a.getString(it) } }
            }.orEmpty(),
            totp = f[F_TOTP].orEmpty(),
            notes = f[F_NOTES].orEmpty(),
            favorite = f[F_FAVORITE] == "1",
            appCerts = f[F_APPCERTS]?.takeIf { it.isNotEmpty() }?.let { s ->
                val o = JSONObject(s)
                o.keys().asSequence().map { it as String }.associateWith { k -> o.getJSONArray(k).let { a -> List(a.length()) { a.getString(it) }.toSet() } }
            }.orEmpty(),
            deleted = f[F_DELETED] == "1",
            passkeys = f.filter { (k, v) -> k.startsWith(Passkey.FIELD_PREFIX) && v.isNotEmpty() }.values
                .map { Passkey.fromJson(it) }.sortedBy { it.created },
            created = f[F_CREATED]?.toLongOrNull()?.takeIf { it > 0 } ?: times.minOrNull() ?: 0,
            updated = times.maxOrNull() ?: 0,
        )
    }

    /** Fields of [i]. Passkeys not in [i] are left alone ([removePasskey] deletes one), so an edit never drops one. */
    private fun encode(i: VaultItem): LinkedHashMap<String, String> = linkedMapOf(
        F_NAME to i.name,
        F_USERNAME to i.username,
        F_PASSWORD to i.password,
        F_URIS to if (i.uris.isEmpty()) "" else JSONArray(i.uris).toString(),
        F_TOTP to i.totp,
        F_NOTES to i.notes,
        F_FAVORITE to if (i.favorite) "1" else "",
        F_APPCERTS to if (i.appCerts.isEmpty()) "" else JSONObject().apply {
            for ((k, v) in i.appCerts.toSortedMap()) put(k, JSONArray(v.sorted()))
        }.toString(),
        F_DELETED to if (i.deleted) "1" else "",
    ).apply { for (p in i.passkeys) put(p.field, p.toJson()) }

    companion object {
        const val F_NAME = "name"
        const val F_USERNAME = "username"
        const val F_PASSWORD = "password"
        const val F_URIS = "uris"
        const val F_TOTP = "totp"
        const val F_NOTES = "notes"
        const val F_FAVORITE = "favorite"
        const val F_APPCERTS = "appcerts"
        const val F_DELETED = "deleted"
        /** Creation time (ms) kept from an import; otherwise the earliest field timestamp is the creation time. */
        const val F_CREATED = "created"

        /** Fields whose replaced values are kept (Bitwarden keeps password history; codes are secrets too). */
        val HISTORY_FIELDS = setOf(F_PASSWORD, F_TOTP)

        private val ORDER = compareBy<VaultItem>({ it.title.lowercase() }, { it.username.lowercase() }, { it.id })
    }
}

/** In-memory [RecordStore] (tests, and a staging copy for imports). */
class MemoryRecordStore : RecordStore {
    private val recs = LinkedHashMap<Pair<String, String>, Record>()
    private val hist = ArrayList<Record>()
    override fun records() = recs.values.toList()
    override fun put(record: Record) { recs[record.item to record.field] = record }
    override fun history(item: String) = hist.filter { it.item == item }
    override fun addHistory(record: Record) {
        if (hist.none { it.item == record.item && it.field == record.field && it.hlc == record.hlc }) hist += record
    }
    override fun <T> transaction(block: () -> T): T = block()
}
