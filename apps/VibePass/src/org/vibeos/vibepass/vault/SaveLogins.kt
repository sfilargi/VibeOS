// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.vault

import android.os.SystemClock
import org.vibeos.vibepass.match.Matching
import org.vibeos.vibepass.match.Origin
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Saving a login typed into an app or site (autofill save, Credential Manager "create password").
 * Same rule as Bitwarden's save flow: a login for this origin with the same username gets the new password
 * (the old one goes to history); otherwise a new login is added, named after the site's domain or the app.
 */
object SaveLogins {

    data class Pending(val origin: Origin, val username: String, val password: String, val name: String = "")

    enum class Outcome { ADDED, UPDATED, UNCHANGED }

    fun save(vault: Vault, p: Pending): Outcome {
        val same = Matching.matches(vault.items(), p.origin).map { it.item }
            .firstOrNull { it.username.equals(p.username, ignoreCase = true) }
        if (same != null) {
            val updated = Matching.remember(same.copy(password = p.password), p.origin)
            if (updated == same) return Outcome.UNCHANGED
            vault.put(updated)
            return Outcome.UPDATED
        }
        val name = p.name.ifBlank {
            when (val o = p.origin) {
                is Origin.Web -> Matching.baseDomain(o.host)
                is Origin.App -> o.pkg
            }
        }
        vault.put(Matching.remember(VaultItem(name = name, username = p.username, password = p.password), p.origin))
        return Outcome.ADDED
    }

    private class Held(val pending: Pending, val at: Long)

    private val held = ConcurrentHashMap<String, Held>()
    private const val HOLD_MS = 10 * 60_000L

    /** Keeps a save in memory while the vault is unlocked by the owner; returns its token. */
    fun hold(p: Pending): String {
        val now = SystemClock.elapsedRealtime()
        held.entries.removeIf { now - it.value.at > HOLD_MS }
        return UUID.randomUUID().toString().also { held[it] = Held(p, now) }
    }

    fun take(token: String?): Pending? {
        token ?: return null
        val h = held.remove(token) ?: return null
        return h.pending.takeIf { SystemClock.elapsedRealtime() - h.at <= HOLD_MS }
    }
}
