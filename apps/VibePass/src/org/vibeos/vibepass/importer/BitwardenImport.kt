// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.importer

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.util.hex
import org.vibeos.vibepass.util.sha256
import org.vibeos.vibepass.vault.Passkey
import org.vibeos.vibepass.vault.VaultItem
import org.vibeos.vibepass.webauthn.Cose
import java.security.KeyFactory
import java.security.interfaces.ECPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID

/**
 * Bitwarden exports (owner 2026-12-23: "2 yes", import with passkeys): the .json export (plain or password
 * protected, [BitwardenCrypto]) and the .csv export. The JSON layout is sdk-internal bitwarden-exporters json.rs
 * (what Bitwarden writes) and clients bitwarden-json-importer.ts (what Bitwarden reads back); the CSV columns are
 * clients bitwarden-csv-importer.ts.
 *
 * Mapping (README "Bitwarden import"):
 * - Logins only (type 1); secure notes, cards, identities and SSH keys are counted in [Skipped] (owner's choice).
 *   Items in the trash are skipped.
 * - name, username, password, code (otpauth://, steam:// or a bare key: VibePass reads the same forms), websites and
 *   apps (androidapp://, confirmed once on first fill like any app VibePass has not seen), notes, favourite,
 *   password history, created and changed dates.
 * - Custom fields go into the notes as "name: value" lines, as Bitwarden's own importers do (base-importer.ts
 *   processKvp); linked fields only point at the username or password and are left out.
 * - Passkeys (fido2Credentials): ES256 keys as PKCS#8, credential ids as bitwarden-fido string_to_guid_bytes reads
 *   them (a GUID, or "b64." + base64url), counter kept, backup eligible and backed up (Bitwarden's flags), no PRF
 *   secret (Bitwarden has none, so a site's PRF output could not stay the same anyway).
 * - The VibePass item id is derived from the Bitwarden id, so importing again updates the same logins.
 */
object BitwardenImport {

    /** What a chosen file is. */
    sealed interface Kind {
        data class Plain(val json: JSONObject) : Kind
        data class PasswordProtected(val json: JSONObject, val kdf: BitwardenCrypto.Kdf) : Kind
        /** Password protected, but with KDF settings Bitwarden itself would refuse. */
        data object UnsupportedKdf : Kind
        /** "Account restricted": encrypted with the Bitwarden account's key, which only Bitwarden has. */
        data object AccountRestricted : Kind
        data class Csv(val text: String) : Kind
        data object NotBitwarden : Kind
    }

    data class Skipped(
        val notes: Int = 0,
        val cards: Int = 0,
        val identities: Int = 0,
        val sshKeys: Int = 0,
        val other: Int = 0,
        val trashed: Int = 0,
        /** Passkeys VibePass cannot use (not ES256, or a key that does not read). */
        val passkeys: Int = 0,
    ) {
        val items: Int get() = notes + cards + identities + sshKeys + other
    }

    /** One login to import. [history] is replaced passwords with the time they were replaced (ms). */
    class Login(val item: VaultItem, val created: Long, val revised: Long, val history: List<Pair<String, Long>>)

    class Export(val logins: List<Login>, val skipped: Skipped) {
        val withCodes: Int get() = logins.count { it.item.totp.isNotBlank() }
        val passkeys: Int get() = logins.sumOf { it.item.passkeys.size }
    }

    class FormatException(message: String) : Exception(message)

    const val ID_PREFIX = "bitwarden-"

    fun kind(text: String): Kind {
        val t = text.trimStart('﻿', ' ', '\t', '\r', '\n')
        if (t.startsWith("{")) {
            val o = try {
                JSONObject(t)
            } catch (e: JSONException) {
                return Kind.NotBitwarden
            }
            if (!o.optBoolean("encrypted", false)) return if (o.has("items")) Kind.Plain(o) else Kind.NotBitwarden
            if (!o.optBoolean("passwordProtected", false)) return Kind.AccountRestricted
            for (k in listOf("salt", "encKeyValidation_DO_NOT_EDIT", "data")) if (o.optString(k).isEmpty()) return Kind.NotBitwarden
            return BitwardenCrypto.kdf(o)?.let { Kind.PasswordProtected(o, it) } ?: Kind.UnsupportedKdf
        }
        val header = Csv.parse(t).firstOrNull().orEmpty()
        return if ("name" in header && ("login_uri" in header || "login_username" in header)) Kind.Csv(t) else Kind.NotBitwarden
    }

    /** Reads a plain (or decrypted) .json export. [now] caps dates, so a bad clock in the file cannot win later edits. */
    fun readJson(o: JSONObject, now: Long): Export {
        val items = o.optJSONArray("items") ?: throw FormatException("no items")
        val logins = ArrayList<Login>()
        var s = Skipped()
        for (i in 0 until items.length()) {
            val it = items.optJSONObject(i) ?: continue
            if (str(it, "deletedDate") != null) { s = s.copy(trashed = s.trashed + 1); continue }
            when (it.optInt("type", 0)) {
                1 -> {
                    val (login, badPasskeys) = login(it, now)
                    logins += login
                    s = s.copy(passkeys = s.passkeys + badPasskeys)
                }
                2 -> s = s.copy(notes = s.notes + 1)
                3 -> s = s.copy(cards = s.cards + 1)
                4 -> s = s.copy(identities = s.identities + 1)
                5 -> s = s.copy(sshKeys = s.sshKeys + 1)
                else -> s = s.copy(other = s.other + 1)
            }
        }
        return Export(logins, s)
    }

    private fun login(o: JSONObject, now: Long): Pair<Login, Int> {
        val l = o.optJSONObject("login") ?: JSONObject()
        val revised = date(str(o, "revisionDate"))?.coerceAtMost(now) ?: now
        val created = date(str(o, "creationDate"))?.coerceAtMost(revised) ?: revised
        val passkeys = ArrayList<Passkey>()
        var bad = 0
        l.optJSONArray("fido2Credentials")?.let { a ->
            for (i in 0 until a.length()) {
                val p = a.optJSONObject(i)?.let { passkey(it, created) }
                if (p == null) bad++ else passkeys += p
            }
        }
        val uris = l.optJSONArray("uris")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let { u -> str(u, "uri") } }
        }.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
        val history = o.optJSONArray("passwordHistory")?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                val h = a.optJSONObject(i) ?: return@mapNotNull null
                val pw = str(h, "password") ?: return@mapNotNull null
                pw to (date(str(h, "lastUsedDate"))?.coerceAtMost(revised) ?: return@mapNotNull null)
            }
        }.orEmpty()
        val item = VaultItem(
            id = idFor(str(o, "id") ?: UUID.randomUUID().toString()),
            name = str(o, "name").orEmpty(),
            username = str(l, "username").orEmpty(),
            password = str(l, "password").orEmpty(),
            uris = uris,
            totp = str(l, "totp").orEmpty().trim(),
            notes = notes(str(o, "notes"), o.optJSONArray("fields")),
            favorite = o.optBoolean("favorite", false),
            passkeys = passkeys,
        )
        return Login(item, created, revised, history) to bad
    }

    /** Custom fields as "name: value" lines after the notes (Bitwarden base-importer.ts processKvp). */
    private fun notes(notes: String?, fields: JSONArray?): String {
        val lines = fields?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                val f = a.optJSONObject(i) ?: return@mapNotNull null
                if (f.optInt("type", 0) == FIELD_LINKED) return@mapNotNull null
                val name = str(f, "name").orEmpty()
                val value = str(f, "value").orEmpty()
                if (name.isEmpty() && value.isEmpty()) null else "$name: $value"
            }
        }.orEmpty()
        val base = notes.orEmpty().trimEnd()
        return when {
            lines.isEmpty() -> base
            base.isEmpty() -> lines.joinToString("\n")
            else -> base + "\n\n" + lines.joinToString("\n")
        }
    }

    /** A Bitwarden Fido2Credential, or null when VibePass cannot use it. */
    private fun passkey(c: JSONObject, fallbackCreated: Long): Passkey? {
        if (str(c, "keyType") != "public-key" || str(c, "keyAlgorithm") != "ECDSA" || str(c, "keyCurve") != "P-256") return null
        val key = str(c, "keyValue")?.let(::b64any) ?: return null
        val ec = try {
            KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(key)) as? ECPrivateKey
        } catch (e: Exception) {
            null
        } ?: return null
        if (ec.params.curve.field.fieldSize != 256) return null
        val credentialId = str(c, "credentialId")?.let(::credentialIdBytes) ?: return null
        val rpId = str(c, "rpId")?.takeIf { it.isNotBlank() } ?: return null
        return Passkey(
            credentialId = credentialId,
            alg = Cose.ES256,
            privateKey = key,
            rpId = rpId,
            rpName = str(c, "rpName")?.takeIf { it.isNotBlank() } ?: rpId,
            userHandle = str(c, "userHandle")?.let(::b64any) ?: ByteArray(0),
            userName = str(c, "userName").orEmpty(),
            userDisplayName = str(c, "userDisplayName").orEmpty(),
            counter = str(c, "counter")?.toLongOrNull()?.coerceIn(0, 0xFFFFFFFFL) ?: 0,
            discoverable = str(c, "discoverable") != "false",
            created = date(str(c, "creationDate")) ?: fallbackCreated,
            prfSecret = null,
            backupEligible = true,
            backupState = true,
        )
    }

    /** bitwarden-fido lib.rs string_to_guid_bytes: "b64." + base64url, else a GUID's 16 bytes. */
    fun credentialIdBytes(s: String): ByteArray? = try {
        if (s.startsWith("b64.")) {
            b64any(s.removePrefix("b64."))?.takeIf { it.isNotEmpty() }
        } else {
            val u = UUID.fromString(s)
            if (u.toString() != s.lowercase()) {
                null
            } else {
                java.nio.ByteBuffer.allocate(16).putLong(u.mostSignificantBits).putLong(u.leastSignificantBits).array()
            }
        }
    } catch (e: IllegalArgumentException) {
        null
    }

    /** Reads a .csv export (folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,...). */
    fun readCsv(text: String, now: Long): Export {
        val rows = Csv.parse(text)
        if (rows.isEmpty()) throw FormatException("empty")
        val header = rows.first()
        fun col(r: List<String>, vararg names: String): String =
            names.firstNotNullOfOrNull { n -> header.indexOf(n).takeIf { it >= 0 }?.let { r.getOrNull(it) }?.takeIf { it.isNotEmpty() } }.orEmpty()
        val logins = ArrayList<Login>()
        var s = Skipped()
        for (r in rows.drop(1)) {
            if (r.all { it.isEmpty() }) continue
            if (col(r, "type").lowercase() == "note") { s = s.copy(notes = s.notes + 1); continue }
            val fields = JSONArray()
            for (line in col(r, "fields").split(Regex("\r\n|\r|\n"))) {
                val d = line.lastIndexOf(": ")
                if (line.isBlank() || d < 0) continue
                fields.put(JSONObject().put("name", line.substring(0, d)).put("value", line.substring(d + 2)))
            }
            val name = col(r, "name").ifEmpty { "--" }
            val username = col(r, "login_username", "username")
            val uris = Csv.parse(col(r, "login_uri", "uri")).firstOrNull().orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
            // A .csv export has no ids: a stable one from the name, username and websites, so importing again
            // updates instead of duplicating.
            val id = "csv-" + sha256((listOf(name, username) + uris).joinToString("\u0000").toByteArray()).hex().take(32)
            val item = VaultItem(
                id = idFor(id),
                name = name,
                username = username,
                password = col(r, "login_password", "password"),
                uris = uris,
                totp = col(r, "login_totp", "totp").trim(),
                notes = notes(col(r, "notes"), fields),
                favorite = col(r, "favorite").let { it.isNotEmpty() && it != "0" },
            )
            logins += Login(item, now, now, emptyList())
        }
        return Export(logins, s)
    }

    fun idFor(bitwardenId: String) = ID_PREFIX + bitwardenId

    private const val FIELD_LINKED = 3

    /** org.json's optString turns JSON null into "null"; this does not. */
    private fun str(o: JSONObject, k: String): String? = if (!o.has(k) || o.isNull(k)) null else o.get(k).toString()

    private fun date(s: String?): Long? = s?.let {
        try {
            Instant.parse(it).toEpochMilli()
        } catch (e: DateTimeParseException) {
            null
        }
    }

    /** base64url or standard base64, with or without padding (exports have used both). */
    private fun b64any(s: String): ByteArray? = try {
        B64.dec(s.trim().replace('+', '-').replace('/', '_'))
    } catch (e: IllegalArgumentException) {
        null
    }
}

/**
 * RFC 4180 CSV (what papaparse, used by Bitwarden's importers, reads): comma-separated fields, double quotes around
 * fields with commas, quotes or line breaks, "" for a quote inside. CRLF, LF or CR end a record.
 */
object Csv {
    fun parse(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val f = StringBuilder()
        var quoted = false
        var i = 0
        var any = false
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { f.append('"'); i++ } else quoted = false
                } else {
                    f.append(c)
                }
            } else {
                when (c) {
                    '"' -> { quoted = true; any = true }
                    ',' -> { row += f.toString(); f.clear(); any = true }
                    '\r', '\n' -> {
                        if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                        row += f.toString(); f.clear()
                        rows += row; row = ArrayList(); any = false
                    }
                    else -> { f.append(c); any = true }
                }
            }
            i++
        }
        if (any || f.isNotEmpty() || row.isNotEmpty()) { row += f.toString(); rows += row }
        return rows
    }
}
