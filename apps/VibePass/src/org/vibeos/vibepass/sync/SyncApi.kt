// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.sync

import org.json.JSONArray
import org.json.JSONObject
import org.vibeos.vibepass.util.B64
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** An answer of the server other than success: HTTP [status] and the protocol's error [code] (PROTOCOL.md §7). */
class SyncApiException(val status: Int, val code: String, message: String) : IOException("$status $code: $message")

class ServerStatus(val service: String, val version: String, val rpId: String, val setup: Boolean, val epoch: Long)

class Ceremony(val id: String, val publicKey: JSONObject)

class SignIn(val token: String, val expires: String, val credential: ByteArray, val kind: String)

class ServerCredential(
    val id: ByteArray,
    val kind: String,
    val name: String,
    val created: String,
    val lastUsed: String?,
    val hasSlot: Boolean,
)

class CredentialList(val credentials: List<ServerCredential>, val epoch: Long, val rotate: Boolean)

class Changes(val epoch: Long, val seq: Long, val more: Boolean, val rotate: Boolean, val records: List<Entry>, val history: List<Entry>)

/**
 * The HTTP API of the sync server (services/vibepass-sync/PROTOCOL.md §7): JSON, binary as unpadded base64url, the
 * bearer token of a sign-in. Plain [HttpURLConnection] (the platform's TLS and trust store), so the host tests drive
 * the real server with the same code.
 */
class SyncApi(baseUrl: String, private val timeoutMs: Int = 30_000) {
    val base = baseUrl.trimEnd('/')

    /** Bearer token of the current sign-in, kept in memory only. */
    @Volatile var token: String? = null

    fun status(): ServerStatus = call("GET", "/v1/status", auth = false).let {
        ServerStatus(it.getString("service"), it.getString("version"), it.getString("rp_id"), it.getBoolean("setup"), it.getLong("epoch"))
    }

    fun registerBegin(kind: String, name: String, setupCode: String? = null): Ceremony {
        val body = JSONObject().put("kind", kind).put("name", name)
        setupCode?.let { body.put("setup_code", it) }
        return ceremony(call("POST", "/v1/register/begin", body, auth = setupCode == null))
    }

    fun registerFinish(ceremony: String, credentialJson: String): ServerCredential =
        credential(call("POST", "/v1/register/finish", JSONObject().put("ceremony", ceremony).put("credential", JSONObject(credentialJson)), auth = false)
            .getJSONObject("credential"))

    fun signInBegin(credential: ByteArray? = null, kind: String? = null): Ceremony {
        val body = JSONObject()
        credential?.let { body.put("credential", B64.enc(it)) }
        kind?.let { body.put("kind", it) }
        return ceremony(call("POST", "/v1/signin/begin", body, auth = false))
    }

    /** Finishes a sign-in and keeps its token for the calls that follow. */
    fun signInFinish(ceremony: String, credentialJson: String): SignIn {
        val r = call("POST", "/v1/signin/finish", JSONObject().put("ceremony", ceremony).put("credential", JSONObject(credentialJson)), auth = false)
        return SignIn(r.getString("token"), r.getString("expires"), B64.dec(r.getString("credential")), r.getString("kind"))
            .also { token = it.token }
    }

    fun signOut() {
        if (token == null) return
        try { call("POST", "/v1/signout") } finally { token = null }
    }

    fun credentials(): CredentialList {
        val r = call("GET", "/v1/credentials")
        val a = r.getJSONArray("credentials")
        return CredentialList(List(a.length()) { credential(a.getJSONObject(it)) }, r.getLong("epoch"), r.getBoolean("rotate"))
    }

    fun deleteCredential(id: ByteArray) { call("DELETE", "/v1/credentials/${B64.enc(id)}") }

    /** A new name for a phone or key (1 to 64 printable characters, checked by the server). */
    fun renameCredential(id: ByteArray, name: String) {
        call("PUT", "/v1/credentials/${B64.enc(id)}/name", JSONObject().put("name", name))
    }

    fun slots(): Pair<Long, List<Slot>> {
        val r = call("GET", "/v1/slots")
        val a = r.getJSONArray("slots")
        return r.getLong("epoch") to List(a.length()) { slot(a.getJSONObject(it)) }
    }

    fun putSlot(s: Slot) { call("PUT", "/v1/slots/${B64.enc(s.credential)}", slotJson(s)) }

    fun pull(since: Long, limit: Int? = null): Changes {
        val q = "since=$since" + (limit?.let { "&limit=$it" } ?: "")
        val r = call("GET", "/v1/sync?$q")
        return Changes(
            r.getLong("epoch"), r.getLong("seq"), r.getBoolean("more"), r.getBoolean("rotate"),
            entries(r.optJSONArray("records")), entries(r.optJSONArray("history")),
        )
    }

    /** Returns the server's sequence number after the push. */
    fun push(epoch: Long, records: List<Entry>, history: List<Entry>): Long =
        call("POST", "/v1/sync", JSONObject().put("epoch", epoch).put("records", entriesJson(records)).put("history", entriesJson(history)))
            .getLong("seq")

    /** Replaces the vault key (PROTOCOL.md §4). Returns the new (epoch, seq). */
    fun rotate(fromEpoch: Long, seq: Long, records: List<Entry>, history: List<Entry>, slots: List<Slot>): Pair<Long, Long> {
        val body = JSONObject().put("from_epoch", fromEpoch).put("seq", seq).put("records", entriesJson(records))
            .put("history", entriesJson(history)).put("slots", JSONArray().apply { slots.forEach { put(slotJson(it)) } })
        val r = call("POST", "/v1/rotate", body)
        return r.getLong("epoch") to r.getLong("seq")
    }

    // ---------------------------------------------------------------- JSON

    private fun ceremony(o: JSONObject) = Ceremony(o.getString("ceremony"), o.getJSONObject("publicKey"))

    private fun credential(o: JSONObject) = ServerCredential(
        B64.dec(o.getString("id")), o.getString("kind"), o.getString("name"), o.getString("created"),
        o.optString("last_used").ifEmpty { null }, o.optBoolean("has_slot"),
    )

    private fun slot(o: JSONObject) = Slot(
        B64.dec(o.getString("credential")), o.getLong("epoch"), B64.dec(o.getString("encapsulated_key")),
        B64.dec(o.getString("encrypted_public_key")), B64.dec(o.getString("encrypted_private_key")),
    )

    private fun slotJson(s: Slot) = JSONObject()
        .put("credential", B64.enc(s.credential)).put("epoch", s.epoch)
        .put("encapsulated_key", B64.enc(s.encapsulatedKey))
        .put("encrypted_public_key", B64.enc(s.encryptedPublicKey))
        .put("encrypted_private_key", B64.enc(s.encryptedPrivateKey))

    private fun entries(a: JSONArray?): List<Entry> = if (a == null) emptyList() else List(a.length()) {
        val o = a.getJSONObject(it)
        Entry(B64.dec(o.getString("t")), o.getString("h"), B64.dec(o.getString("b")))
    }

    private fun entriesJson(list: List<Entry>) = JSONArray().apply {
        list.forEach { put(JSONObject().put("t", B64.enc(it.tag)).put("h", it.hlc).put("b", B64.enc(it.blob))) }
    }

    // ---------------------------------------------------------------- HTTP

    private fun call(method: String, path: String, body: JSONObject? = null, auth: Boolean = true): JSONObject {
        val c = URL(base + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.useCaches = false
            c.setRequestProperty("Accept", "application/json")
            if (auth) {
                val t = token ?: throw SyncApiException(401, "unauthorized", "not signed in")
                c.setRequestProperty("Authorization", "Bearer $t")
            }
            if (body != null) {
                val bytes = body.toString().toByteArray()
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(bytes) }
            }
            val status = c.responseCode
            val text = (if (status >= 400) c.errorStream else c.inputStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            if (status >= 400) {
                val e = runCatching { JSONObject(text) }.getOrNull()
                if (status == 401) token = null
                throw SyncApiException(status, e?.optString("error").orEmpty().ifEmpty { "http" }, e?.optString("message").orEmpty().ifEmpty { "HTTP $status" })
            }
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            c.disconnect()
        }
    }

    companion object {
        const val DEFAULT_URL = "https://vault.lan.stavros.fi"
        const val KIND_PHONE = "phone"
        const val KIND_KEY = "key"
    }
}
