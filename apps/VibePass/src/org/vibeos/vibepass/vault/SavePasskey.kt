// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.vault

import java.net.URI

/**
 * Where a new passkey goes. As in Bitwarden, a passkey belongs to a login: the login for the same account on the
 * same site when there is one (its website is the rpId or a subdomain of it, same username), else a new login named
 * after the site. A passkey for the same account (rpId + user handle) in that login is replaced, as Google Password
 * Manager replaces it when a site registers the account again.
 */
object SavePasskey {

    fun save(vault: Vault, passkey: Passkey): VaultItem {
        val target = target(vault.items(), passkey)
        if (target == null) {
            return vault.put(
                VaultItem(
                    name = passkey.rpName.ifBlank { passkey.rpId },
                    username = passkey.userName,
                    uris = listOf("https://${passkey.rpId}"),
                    passkeys = listOf(passkey),
                ),
            )
        }
        for (old in target.passkeys) {
            if (old.rpId == passkey.rpId && old.userHandle.contentEquals(passkey.userHandle)) vault.removePasskey(target.id, old.credentialId)
        }
        return vault.put(target.copy(passkeys = listOf(passkey)))
    }

    fun target(items: List<VaultItem>, passkey: Passkey): VaultItem? = items.firstOrNull { item ->
        item.username.equals(passkey.userName, ignoreCase = true) && item.uris.any { siteOf(it, passkey.rpId) }
    }

    private fun siteOf(uri: String, rpId: String): Boolean {
        val host = try { URI(uri).takeIf { it.scheme == "https" }?.host?.lowercase() } catch (_: Exception) { null } ?: return false
        val rp = rpId.lowercase()
        return host == rp || host.endsWith(".$rp")
    }
}
