// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.autofill

import android.app.assist.AssistStructure
import android.content.Context
import android.content.pm.PackageManager
import android.view.View
import android.view.autofill.AutofillId
import android.widget.EditText
import org.vibeos.vibepass.R
import org.vibeos.vibepass.match.BrowserList
import org.vibeos.vibepass.match.Matching
import org.vibeos.vibepass.match.Origin
import java.security.MessageDigest

/** A parsed fill or save request: the classified fields and who they belong to. */
class ParsedRequest(val origin: Origin, val fields: List<Classified<AutofillId>>) {
    fun ids(vararg kinds: FieldKind) = fields.filter { it.kind in kinds }.map { it.node.id }
    fun has(vararg kinds: FieldKind) = fields.any { it.kind in kinds }
    fun value(vararg kinds: FieldKind): String? = fields.firstOrNull { it.kind in kinds && !it.node.text.isNullOrEmpty() }?.node?.text
    val allIds: List<AutofillId> get() = fields.map { it.node.id }
}

/**
 * Reads an AssistStructure into [FieldNode]s (traversal as in Bitwarden's AutofillParserImpl / ViewNodeExtensions:
 * every node with an autofill id that is an EditText, an HTML input, or carries an autofill hint; the web domain
 * inherited from the nearest ancestor that reports one) and works out the [Origin]:
 *  - the app that owns the window, identified by package and signing-certificate SHA-256;
 *  - a web page only when that app is a browser on the verified list ([BrowserList]); a page in any other app's
 *    WebView is treated as that app, since the app can read what is typed into its own WebView.
 */
object AutofillParse {

    fun parse(context: Context, structure: AssistStructure): ParsedRequest? {
        val pkg = structure.activityComponent?.packageName ?: return null
        if (pkg == context.packageName) return null
        val nodes = ArrayList<FieldNode<AutofillId>>()
        var webDomain: String? = null
        fun walk(n: AssistStructure.ViewNode, parentDomain: String?) {
            val domain = n.webDomain?.takeIf { it.isNotBlank() } ?: parentDomain
            toField(n, domain)?.let {
                nodes += it
                if (domain != null && (webDomain == null || n.isFocused)) webDomain = domain
            }
            for (i in 0 until n.childCount) walk(n.getChildAt(i), domain)
        }
        for (w in 0 until structure.windowNodeCount) walk(structure.getWindowNodeAt(w).rootViewNode, null)
        val fields = FieldParser.classify(nodes)
        if (fields.isEmpty()) return null
        val certs = certs(context, pkg)
        if (certs.isEmpty()) return null
        val host = webDomain
        val origin = if (host != null && browsers(context).isVerifiedBrowser(pkg, certs)) {
            Origin.Web(host.lowercase(), pkg)
        } else {
            Origin.App(pkg, certs)
        }
        return ParsedRequest(origin, fields)
    }

    private fun toField(n: AssistStructure.ViewNode, domain: String?): FieldNode<AutofillId>? {
        val id = n.autofillId ?: return null
        if (n.visibility != View.VISIBLE) return null
        val html = n.htmlInfo
        val isEditText = n.className?.let { cls ->
            try { EditText::class.java.isAssignableFrom(Class.forName(cls)) } catch (e: ClassNotFoundException) { false }
        } == true
        val isInput = html?.tag == "input"
        if (!isEditText && !isInput && n.autofillHints.isNullOrEmpty()) return null
        if (n.autofillType != View.AUTOFILL_TYPE_TEXT) return null
        return FieldNode(
            id = id,
            isTextField = isEditText,
            inputType = n.inputType,
            autofillHints = n.autofillHints?.toList().orEmpty(),
            idEntry = n.idEntry,
            hint = n.hint,
            htmlTag = html?.tag,
            htmlAttributes = html?.attributes.orEmpty().filter { it.first != null && it.second != null }
                .associate { it.first.lowercase() to it.second },
            webDomain = domain,
            focused = n.isFocused,
            text = n.autofillValue?.takeIf { it.isText }?.textValue?.toString(),
        )
    }

    /** SHA-256 (lower-case hex) of the package's current signing certificates; empty if it cannot be read. */
    fun certs(context: Context, pkg: String): Set<String> = try {
        val info = context.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
        val signers = when {
            info == null -> emptyArray()
            info.hasMultipleSigners() -> info.apkContentsSigners
            else -> info.signingCertificateHistory?.takeLast(1)?.toTypedArray() ?: emptyArray()
        }
        signers.map { Matching.hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet()
    } catch (e: PackageManager.NameNotFoundException) {
        emptySet()
    }

    /** Name for a new login: the app's label; empty for websites (SaveLogins names those by domain). */
    fun label(context: Context, origin: Origin): String = when (origin) {
        is Origin.Web -> ""
        is Origin.App -> try {
            context.packageManager.getApplicationInfo(origin.pkg, 0).loadLabel(context.packageManager).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            ""
        }
    }

    @Volatile private var browserList: BrowserList? = null

    fun browsers(context: Context): BrowserList = browserList ?: BrowserList(
        context.resources.openRawResource(R.raw.privileged_apps).use { it.readBytes().toString(Charsets.UTF_8) },
    ).also { browserList = it }
}
