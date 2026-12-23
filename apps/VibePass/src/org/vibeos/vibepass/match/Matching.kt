// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.match

import com.google.common.net.InetAddresses
import com.google.common.net.InternetDomainName
import org.json.JSONObject
import org.vibeos.vibepass.vault.VaultItem
import java.util.Locale

/** Who a fill or save is for. */
sealed class Origin {
    /** A page in a browser on the verified list; [host] is the page's host. */
    data class Web(val host: String, val browser: String) : Origin()

    /** A native app (or a WebView inside one: its page is never trusted, the app is the origin). */
    data class App(val pkg: String, val certs: Set<String>) : Origin()
}

enum class Trust { VERIFIED, UNVERIFIED }

data class Match(val item: VaultItem, val trust: Trust)

/**
 * Login ↔ origin matching (README "Matching and spoofing"):
 *  - Websites: same registrable domain ("base domain", Bitwarden's default URI match), from the Public Suffix List
 *    in Guava's InternetDomainName. IP addresses and hosts without a public suffix must match exactly.
 *  - Apps: the login lists androidapp://<package> (Bitwarden's form) AND the app's signing certificate is one the
 *    user confirmed for it ([VaultItem.appCerts]). A package the login names but with no confirmed certificate yet
 *    is UNVERIFIED: offered only behind a confirmation screen, never filled directly. A package whose confirmed
 *    certificates all differ from the caller's is not offered at all (a look-alike app reusing the package name).
 *  - A browser's page host is believed only for browsers on the verified list ([BrowserList]).
 */
object Matching {
    const val ANDROID_APP = "androidapp://"

    fun matches(items: List<VaultItem>, origin: Origin): List<Match> = items.mapNotNull { item ->
        when (origin) {
            is Origin.Web -> if (item.uris.any { webMatches(it, origin.host) }) Match(item, Trust.VERIFIED) else null
            is Origin.App -> appTrust(item, origin)?.let { Match(item, it) }
        }
    }

    fun appTrust(item: VaultItem, app: Origin.App): Trust? {
        if (item.uris.none { appPackage(it) == app.pkg }) return null
        val pinned = item.appCerts[app.pkg] ?: return Trust.UNVERIFIED
        return if (pinned.any { it in app.certs }) Trust.VERIFIED else null
    }

    fun appPackage(uri: String): String? =
        if (uri.startsWith(ANDROID_APP, ignoreCase = true)) uri.substring(ANDROID_APP.length).trim().trimEnd('/').ifEmpty { null } else null

    fun webMatches(itemUri: String, requestHost: String): Boolean {
        val h = hostOf(itemUri) ?: return false
        val r = normalHost(requestHost) ?: return false
        return h == r || baseDomain(h) == baseDomain(r)
    }

    /** Host of a stored website entry: "https://a.example.com/x", "a.example.com", "http://1.2.3.4:8080". */
    fun hostOf(uri: String): String? {
        val s = uri.trim()
        if (s.isEmpty() || appPackage(s) != null) return null
        val scheme = s.indexOf("://")
        if (scheme >= 0) {
            val sc = s.substring(0, scheme).lowercase(Locale.ROOT)
            if (sc != "http" && sc != "https") return null
        }
        var rest = if (scheme >= 0) s.substring(scheme + 3) else s
        rest = rest.substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')
        if (rest.startsWith("[")) return normalHost(rest.substringBefore(']') + "]")
        return normalHost(rest.substringBefore(':'))
    }

    private fun normalHost(h: String): String? {
        val host = h.trim().trimEnd('.').lowercase(Locale.ROOT)
        if (host.isEmpty() || host.any { it.isWhitespace() }) return null
        return host
    }

    /** Registrable domain (eTLD+1); the host itself for IPs, single labels and hosts under no public suffix. */
    fun baseDomain(host: String): String {
        val h = host.removePrefix("[").removeSuffix("]")
        if (InetAddresses.isInetAddress(h)) return h
        return try {
            val d = InternetDomainName.from(h)
            if (d.isUnderPublicSuffix) d.topPrivateDomain().toString() else h
        } catch (e: IllegalArgumentException) {
            h
        } catch (e: IllegalStateException) {
            h
        }
    }

    /** The URI to store when saving a login for [origin]. */
    fun uriFor(origin: Origin): String = when (origin) {
        is Origin.Web -> "https://" + origin.host
        is Origin.App -> ANDROID_APP + origin.pkg
    }

    /** [item] with [origin] added to its URIs and, for apps, the caller's certificates confirmed. */
    fun remember(item: VaultItem, origin: Origin): VaultItem = when (origin) {
        is Origin.Web -> if (item.uris.any { webMatches(it, origin.host) }) item else item.copy(uris = item.uris + uriFor(origin))
        is Origin.App -> {
            val uris = if (item.uris.any { appPackage(it) == origin.pkg }) item.uris else item.uris + uriFor(origin)
            item.copy(uris = uris, appCerts = item.appCerts + (origin.pkg to (item.appCerts[origin.pkg].orEmpty() + origin.certs)))
        }
    }

    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }
}

/**
 * Browsers whose reported page address is believed: Google's privileged-apps list as bundled for Credential Manager
 * (res/raw/privileged_apps.json, the same file CallerVerifier uses), matched by package and certificate SHA-256.
 */
class BrowserList(json: String) {
    private val certs: Map<String, Set<String>> = buildMap {
        val apps = JSONObject(json).getJSONArray("apps")
        for (i in 0 until apps.length()) {
            val a = apps.getJSONObject(i)
            if (a.optString("type") != "android") continue
            val info = a.getJSONObject("info")
            val sigs = info.getJSONArray("signatures")
            val set = HashSet<String>()
            for (j in 0 until sigs.length()) {
                set += sigs.getJSONObject(j).getString("cert_fingerprint_sha256").replace(":", "").lowercase(Locale.ROOT)
            }
            put(info.getString("package_name"), set)
        }
    }

    fun isVerifiedBrowser(pkg: String, appCerts: Set<String>): Boolean = certs[pkg]?.any { it in appCerts } == true
}
