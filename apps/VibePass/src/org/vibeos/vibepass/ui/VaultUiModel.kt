// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.PersistableBundle
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.vibeos.vibepass.match.Matching
import org.vibeos.vibepass.otp.OtpFormatException
import org.vibeos.vibepass.otp.OtpMigration
import org.vibeos.vibepass.otp.OtpParams
import org.vibeos.vibepass.otp.OtpType
import org.vibeos.vibepass.vault.HistoryEntry
import org.vibeos.vibepass.vault.VaultItem
import java.text.DateFormat
import java.util.Date

/** Vault items → screen rows, shared by the app and the autofill picker. */
object VaultUiModel {

    fun loginRows(items: List<VaultItem>, query: String): List<LoginRow> {
        val q = query.trim()
        return items.filter { i ->
            q.isEmpty() || i.title.contains(q, true) || i.username.contains(q, true) || i.uris.any { it.contains(q, true) }
        }.map { LoginRow(it.id, it.title, it.username) }
    }

    fun codeRow(item: VaultItem, nowSeconds: Long): CodeRow? {
        if (item.totp.isBlank()) return null
        return try {
            val p = OtpParams.parse(item.totp)
            CodeRow(item.id, item.title, p.account ?: item.username, p.code(nowSeconds), p.secondsLeft(nowSeconds), p.type == OtpType.HOTP)
        } catch (e: OtpFormatException) {
            CodeRow(item.id, item.title, item.username, "", 0, counterBased = false, unreadable = true)
        }
    }

    fun itemUi(item: VaultItem, history: List<HistoryEntry>, nowSeconds: Long): ItemUi {
        val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        return ItemUi(
            id = item.id,
            title = item.title,
            username = item.username,
            password = item.password,
            code = codeRow(item, nowSeconds),
            links = item.uris.map { u ->
                val pkg = Matching.appPackage(u)
                when {
                    pkg == null -> LinkRow(u, LinkKind.WEBSITE)
                    item.appCerts[pkg].isNullOrEmpty() -> LinkRow(pkg, LinkKind.APP_UNCONFIRMED)
                    else -> LinkRow(pkg, LinkKind.APP_CONFIRMED)
                }
            },
            notes = item.notes,
            history = history.filter { it.field == "password" }.map { HistoryRow(it.value, fmt.format(Date(it.millis))) },
        )
    }

    /** The next HOTP code: stores the counter after the one just shown (RFC 4226 §7.2, the counter only moves on use). */
    fun nextCounter(item: VaultItem): VaultItem {
        val p = OtpParams.parse(item.totp)
        return item.copy(totp = p.copy(counter = p.counter + 1).toUri())
    }

    /** Copies a secret; flagged sensitive so the system's clipboard preview hides it (ClipDescription.EXTRA_IS_SENSITIVE). */
    fun copySecret(context: Context, label: String, text: String) {
        val clip = ClipData.newPlainText(label, text)
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }
}

/** What a scanned or opened code turned into. */
sealed interface ScannedCode {
    data class One(val uri: String, val params: OtpParams) : ScannedCode
    data class Many(val entries: List<OtpParams>) : ScannedCode
}

object CodeImport {
    /** Reads an otpauth:// or otpauth-migration:// text. Throws [OtpFormatException] for anything else. */
    fun read(text: String): ScannedCode {
        val t = text.trim()
        if (OtpMigration.isMigrationUri(t)) return ScannedCode.Many(OtpMigration.parse(t).entries)
        if (!t.lowercase().startsWith("otpauth://")) throw OtpFormatException("not a code QR")
        return ScannedCode.One(t, OtpParams.parse(t))
    }

    /** A new login for a code (name from the issuer, username from the account), as Aegis adds scanned entries. */
    fun itemFor(p: OtpParams, uri: String = p.toUri()): VaultItem =
        VaultItem(name = p.issuer ?: p.account.orEmpty(), username = p.account.orEmpty(), totp = uri)

    /** QR in a picture (a screenshot of the setup page), decoded with zxing-core as Aegis' QrCodeHelper does. */
    fun decodeImage(context: Context, uri: Uri): String? {
        val src = ImageDecoder.createSource(context.contentResolver, uri)
        val bmp = ImageDecoder.decodeBitmap(src) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
            .copy(Bitmap.Config.ARGB_8888, false)
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(bmp.width, bmp.height, px)))
        return try {
            MultiFormatReader().decode(
                bitmap,
                mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true),
            ).text
        } catch (e: NotFoundException) {
            null
        }
    }
}
