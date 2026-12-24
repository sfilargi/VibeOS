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

/** A change waiting for upload (sync outbox): the record of (item, field) written at [hlc], or a history entry. */
data class Outgoing(val history: Boolean, val item: String, val field: String, val hlc: String)

/**
 * Persistence for records. [VaultDb] on the phone; an in-memory one in the tests. While [queueing] (sync is set up),
 * every write with `outgoing = true` also goes to the outbox in the same transaction, so nothing written is lost
 * before it is uploaded (an outbox as Standard Notes and Etebase clients keep one).
 */
interface RecordStore {
    fun records(): List<Record>
    fun record(item: String, field: String): Record?
    fun put(record: Record, outgoing: Boolean = true)
    fun history(item: String): List<Record>
    fun allHistory(): List<Record>
    fun historyEntry(item: String, field: String, hlc: String): Record?
    fun addHistory(record: Record, outgoing: Boolean = true)
    /** Replaces every record and history entry (the vault under a new key); the outbox stays. */
    fun replaceAll(records: List<Record>, history: List<Record>)
    var queueing: Boolean
    fun outbox(limit: Int): List<Outgoing>
    /** Removes uploaded entries from the outbox. */
    fun sent(done: List<Outgoing>)
    /** Queues every record and history entry (a vault that starts syncing). */
    fun queueAll()
    fun <T> transaction(block: () -> T): T
}

/**
 * The unlocked vault. Each item is a map of last-writer-wins fields ([Hlc] order); a write stores only the fields
 * that changed. A replaced or losing password goes to the item's history (append-only, so merges keep it), as
 * Bitwarden keeps password history. Deletion is a tombstone field, so it syncs like any other edit.
 */
class Vault(private val store: RecordStore, private var key: SecretKey, private val clock: HlcClock) {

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
                store.put(r, outgoing = false)
                values.getOrPut(r.item) { HashMap() }[r.field] = value
                stamps.getOrPut(r.item) { HashMap() }[r.field] = hlc
                changed++
            }
        }
        cache = null
        return changed
    }

    /**
     * Adds history entries from another copy. Each must open with the vault key (so nothing foreign is stored);
     * entries already held are ignored. Returns how many were checked.
     */
    @Synchronized
    fun mergeHistory(remote: List<Record>): Int {
        for (r in remote) FieldCrypto.open(key, r.item, r.field, r.hlc, r.sealed)
        store.transaction { for (r in remote) store.addHistory(r, outgoing = false) }
        return remote.size
    }

    /** Every stored record, sealed (what a sync would upload). */
    fun records(): List<Record> = store.records()

    /** Every record and history entry sealed again under [newKey], same timestamps (a vault-key replacement). */
    @Synchronized
    fun resealed(newKey: SecretKey): Pair<List<Record>, List<Record>> {
        fun again(r: Record) = Record(r.item, r.field, r.hlc, FieldCrypto.seal(newKey, r.item, r.field, r.hlc, FieldCrypto.open(key, r.item, r.field, r.hlc, r.sealed)))
        return store.records().map(::again) to store.allHistory().map(::again)
    }

    /**
     * Stores the vault under [newKey] from now on: every record and history entry is sealed again in one transaction.
     * The caller stores the new wrapped key in the same transaction ([VaultSession.replaceKey]).
     */
    @Synchronized
    fun rekey(newKey: SecretKey) {
        val (records, history) = resealed(newKey)
        store.transaction { store.replaceAll(records, history) }
        key = newKey
        cache = null
    }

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
    private val out = LinkedHashSet<Outgoing>()
    override var queueing = false
    override fun records() = recs.values.toList()
    override fun record(item: String, field: String) = recs[item to field]
    override fun put(record: Record, outgoing: Boolean) {
        recs[record.item to record.field] = record
        if (outgoing && queueing) out += Outgoing(false, record.item, record.field, record.hlc)
    }
    override fun history(item: String) = hist.filter { it.item == item }
    override fun allHistory() = hist.toList()
    override fun historyEntry(item: String, field: String, hlc: String) =
        hist.firstOrNull { it.item == item && it.field == field && it.hlc == hlc }
    override fun addHistory(record: Record, outgoing: Boolean) {
        if (historyEntry(record.item, record.field, record.hlc) != null) return
        hist += record
        if (outgoing && queueing) out += Outgoing(true, record.item, record.field, record.hlc)
    }
    override fun replaceAll(records: List<Record>, history: List<Record>) {
        recs.clear(); hist.clear()
        for (r in records) recs[r.item to r.field] = r
        hist += history
    }
    override fun outbox(limit: Int) = out.take(limit)
    override fun sent(done: List<Outgoing>) { out.removeAll(done.toSet()) }
    override fun queueAll() {
        for (r in recs.values) out += Outgoing(false, r.item, r.field, r.hlc)
        for (r in hist) out += Outgoing(true, r.item, r.field, r.hlc)
    }
    override fun <T> transaction(block: () -> T): T = block()
}
