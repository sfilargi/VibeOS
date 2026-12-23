// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.provider

import android.content.Context
import androidx.credentials.provider.CallingAppInfo
import org.json.JSONArray
import org.vibeos.vibepass.R
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.util.sha256
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Who is asking, and on behalf of which origin. */
sealed class Caller {
    /** A browser on the privileged allowlist, acting for web [origin] (e.g. https://example.com). */
    class Browser(val packageName: String, val origin: String) : Caller()

    /** A native app; [origin] = `android:apk-key-hash:<b64url SHA-256(signing cert)>`. */
    class App(val packageName: String, val origin: String, val certSha256: ByteArray) : Caller()
}

class CallerRejected(message: String) : Exception(message)

/**
 * Caller checks (README "Decisions": origin trust, native apps).
 *  - Origin set by the framework → only accepted via [CallingAppInfo.getOrigin] with the bundled Google privileged-apps
 *    list (res/raw/privileged_apps.json = ref/specs/gpm-privileged-apps.json of 2026-12-05). Not on the list → rejected.
 *  - No origin → native app; the rpId must be confirmed by Digital Asset Links ([AssetLinks]).
 */
object CallerVerifier {

    private var allowlist: String? = null

    private fun allowlist(context: Context): String = allowlist
        ?: context.resources.openRawResource(R.raw.privileged_apps).use { it.readBytes().toString(Charsets.UTF_8) }.also { allowlist = it }

    fun identify(context: Context, info: CallingAppInfo): Caller {
        val origin = try {
            info.getOrigin(allowlist(context))
        } catch (e: IllegalStateException) {
            throw CallerRejected("${info.packageName} is not a recognised browser")
        }
        if (origin != null) return Caller.Browser(info.packageName, origin.trimEnd('/'))
        val cert = currentSigner(info) ?: throw CallerRejected("cannot read the signing certificate of ${info.packageName}")
        return Caller.App(info.packageName, "android:apk-key-hash:" + B64.enc(cert), cert)
    }

    /** SHA-256 of the current signing certificate; null with multiple signers (not supported). */
    private fun currentSigner(info: CallingAppInfo): ByteArray? {
        val si = info.signingInfo
        if (si.hasMultipleSigners()) return null
        val signers = si.apkContentsSigners
        if (signers.isNullOrEmpty()) return null
        return sha256(signers[0].toByteArray())
    }

    /**
     * rpId valid for an https origin: equal to its host or a parent domain of it with at least one dot
     * (WebAuthn L3 §5.1.3 step 8, "registrable domain suffix"). Own simplification: no public-suffix list, so a bare
     * public suffix with a dot (e.g. "co.uk") is not rejected; such an rpId is not one any relying party can use.
     */
    fun rpIdAllowedForOrigin(rpId: String, origin: String): Boolean {
        val host = hostOf(origin)?.lowercase() ?: return false
        val rp = rpId.lowercase()
        if (rp.isEmpty() || !rp.contains('.') || rp.startsWith(".") || rp.endsWith(".")) return false
        return host == rp || host.endsWith(".$rp")
    }

    /** Host of an https origin, used as rpId when the request omits it (WebAuthn L3 §5.1.3 step 7). */
    fun hostOf(origin: String): String? = try {
        URI(origin).takeIf { it.scheme == "https" }?.host
    } catch (_: Exception) { null }
}

/**
 * Digital Asset Links check for native apps: https://<rpId>/.well-known/assetlinks.json must contain a statement with
 * relation `delegate_permission/common.get_login_creds` or `delegate_permission/common.handle_all_urls` for the
 * calling package and SHA-256 certificate fingerprint (microG RequestHandling.kt L106–133, 185–192;
 * https://developer.android.com/identity/sign-in/credential-provider).
 */
object AssetLinks {
    private const val MAX_BYTES = 512 * 1024
    private val HOST = Regex("^[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+$")
    private val RELATIONS = setOf("delegate_permission/common.get_login_creds", "delegate_permission/common.handle_all_urls")

    @Throws(IOException::class)
    fun fetch(rpId: String): String {
        if (!HOST.matches(rpId)) throw IOException("invalid rpId")
        val conn = URL("https://$rpId/.well-known/assetlinks.json").openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("assetlinks.json: HTTP ${conn.responseCode}")
            val bytes = conn.inputStream.use { s ->
                val buf = s.readNBytes(MAX_BYTES + 1)
                if (buf.size > MAX_BYTES) throw IOException("assetlinks.json too large")
                buf
            }
            return bytes.toString(Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }

    /** True when [json] (assetlinks.json content) links [packageName] with [certSha256]. */
    fun matches(json: String, packageName: String, certSha256: ByteArray): Boolean {
        val fp = certSha256.joinToString(":") { "%02X".format(it) }
        val statements = try { JSONArray(json) } catch (_: Exception) { return false }
        for (i in 0 until statements.length()) {
            val st = statements.optJSONObject(i) ?: continue
            val rel = st.optJSONArray("relation") ?: continue
            if ((0 until rel.length()).none { rel.optString(it) in RELATIONS }) continue
            val target = st.optJSONObject("target") ?: continue
            if (target.optString("namespace") != "android_app" || target.optString("package_name") != packageName) continue
            val fps = target.optJSONArray("sha256_cert_fingerprints") ?: continue
            if ((0 until fps.length()).any { fps.optString(it).equals(fp, ignoreCase = true) }) return true
        }
        return false
    }
}
