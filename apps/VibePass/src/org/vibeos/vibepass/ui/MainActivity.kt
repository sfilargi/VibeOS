// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import android.view.autofill.AutofillManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.credentials.CredentialManager
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeView
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.lifecycleScope
import org.vibeos.vibepass.R
import org.vibeos.vibepass.autofill.VibePassAutofillService
import org.vibeos.vibepass.gen.Generator
import org.vibeos.vibepass.otp.OtpFormatException
import org.vibeos.vibepass.otp.OtpParams
import org.vibeos.vibepass.vault.UnlockFailure
import org.vibeos.vibepass.vault.Vault
import org.vibeos.vibepass.vault.VaultItem
import org.vibeos.vibepass.vault.VaultKeys
import org.vibeos.vibepass.vault.VaultSession
import org.vibeos.vibepass.vault.VaultSettings
import org.vibeos.vibepass.vault.VaultUnlock
import java.security.KeyStore

/**
 * The VibePass app: lock screen, then Logins / Codes / Generator, a login's screen, add and edit, settings, and
 * the QR scanner. Also the provider's settings screen (android:settingsActivity in res/xml/provider.xml) and the
 * handler for otpauth:// links and shared QR pictures. FLAG_SECURE keeps secrets out of screenshots and Recents.
 */
class MainActivity : ComponentActivity() {

    private sealed interface Screen {
        data object Home : Screen
        data class Item(val id: String) : Screen
        data class Edit(val id: String?) : Screen
        data object Settings : Screen
        data object Scan : Screen
    }

    private val stack = mutableStateListOf<Screen>(Screen.Home)
    private var tab by mutableStateOf(HomeTab.LOGINS)
    private var searchOpen by mutableStateOf(false)
    private val search = TextFieldState()
    private var failure by mutableStateOf<UnlockFailure?>(null)
    private var nfc by mutableStateOf(NfcState.MISSING)
    private var autofillOn by mutableStateOf(false)
    private var now by mutableLongStateOf(System.currentTimeMillis() / 1000)
    private var generator by mutableStateOf(GeneratorUi())
    private var fields = EditFields()
    private var codeError by mutableStateOf(false)
    private var scanStatus by mutableStateOf<String?>(null)
    private var generatorForEdit by mutableStateOf(false)
    private lateinit var settings: VaultSettings
    private var settingsUi by mutableStateOf(VaultSettingsUi(false, VaultSettings.DEFAULT_LOCK_MINUTES, true, NfcState.MISSING))
    private val words by lazy { resources.openRawResource(R.raw.eff_large_wordlist).bufferedReader().readLines() }
    private var scanView: BarcodeView? = null

    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) scanStatus = getString(R.string.scan_no_camera)
    }
    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) handleImage(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        settings = VaultSettings(this)
        regenerate()
        setContent { VibeTheme { Root() } }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        val adapter = NfcAdapter.getDefaultAdapter(this)
        nfc = when {
            adapter == null -> NfcState.MISSING
            adapter.isEnabled -> NfcState.ON
            else -> NfcState.OFF
        }
        autofillOn = getSystemService(AutofillManager::class.java)?.hasEnabledAutofillServices() == true
        refreshSettings()
        scanView?.resume()
    }

    override fun onPause() {
        super.onPause()
        scanView?.pause()
    }

    @Composable
    private fun Root() {
        val unlocked by VaultSession.unlocked.collectAsState()
        val revision by VaultSession.revision.collectAsState()
        val top = stack.last()
        LaunchedEffect(unlocked, tab, top) {
            while (unlocked && (tab == HomeTab.CODES || top is Screen.Item)) {
                now = System.currentTimeMillis() / 1000
                delay(1000 - System.currentTimeMillis() % 1000)
            }
        }
        BackHandler(enabled = stack.size > 1) { pop() }
        if (top == Screen.Settings) {
            SettingsScreen(
                s = settingsUi.copy(autofillOn = autofillOn, nfc = nfc),
                onBack = ::pop,
                onAutofill = ::openAutofillSettings,
                onProviderSettings = ::openProviderSettings,
                onLockMinutes = {
                    val c = VaultSettings.LOCK_CHOICES
                    settings.lockMinutes = c[(c.indexOf(settings.lockMinutes) + 1) % c.size]
                    refreshSettings()
                },
                onLockOnScreenOff = { settings.lockOnScreenOff = it; refreshSettings() },
                onNfcSettings = { startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) },
            )
            return
        }
        val vault = if (unlocked) VaultSession.vault(this) else null
        if (vault == null) {
            LockedScreen(
                setUp = VaultSession.isSetUp(this),
                failure = failure,
                onUnlock = ::unlock,
                onClose = ::finish,
                onOpenSecuritySettings = { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) },
                onErase = ::erase,
            )
            return
        }
        revision // read so lists refresh after every vault change
        when (val s = top) {
            Screen.Home -> HomeScreen(
                tab = tab,
                onTab = { tab = it },
                onClose = ::finish,
                onSettings = { push(Screen.Settings) },
                onLock = { VaultSession.lock() },
                logins = VaultUiModel.loginRows(vault.items(), search.text.toString()),
                search = search,
                searchOpen = searchOpen,
                onToggleSearch = { searchOpen = !searchOpen; if (!searchOpen) search.setTextAndPlaceCursorAtEnd("") },
                onOpenLogin = { push(Screen.Item(it)) },
                onAddLogin = { startEdit(null) },
                codes = vault.items().mapNotNull { VaultUiModel.codeRow(it, now) },
                onCopyCode = { VaultUiModel.copySecret(this, getString(R.string.field_code), it.code) },
                onNextCode = { c -> vault.item(c.id)?.let { nextCode(vault, it) } },
                generator = generator,
                onGenerator = { generator = it; regenerate() },
                onRegenerate = ::regenerate,
                onCopyGenerated = { VaultUiModel.copySecret(this, getString(R.string.field_password), generator.value) },
            )
            is Screen.Item -> {
                val item = vault.item(s.id)
                if (item == null) {
                    pop()
                    return
                }
                val history = vault.history(item.id)
                val ui = VaultUiModel.itemUi(item, history, now)
                ItemScreen(
                    item = ui,
                    onBack = ::pop,
                    onEdit = { startEdit(item) },
                    onDelete = { vault.delete(item.id); VaultSession.changed(); pop() },
                    onCopyUsername = { VaultUiModel.copySecret(this, getString(R.string.field_username), item.username) },
                    onCopyPassword = { VaultUiModel.copySecret(this, getString(R.string.field_password), item.password) },
                    onCopyCode = { ui.code?.let { VaultUiModel.copySecret(this, getString(R.string.field_code), it.code) } },
                    onNextCode = { nextCode(vault, item) },
                    onCopyHistory = { i -> VaultUiModel.copySecret(this, getString(R.string.field_password), ui.history[i].value) },
                    onDeletePasskey = { id ->
                        vault.removePasskey(item.id, org.vibeos.vibepass.util.B64.dec(id))
                        VaultSession.changed()
                    },
                )
            }
            is Screen.Edit -> if (generatorForEdit) {
                GeneratorEditPane()
            } else {
                EditScreen(
                    isNew = s.id == null,
                    fields = fields,
                    codeError = codeError,
                    onCancel = ::pop,
                    onSave = { save(vault, s.id) },
                    onGenerate = { regenerate(); generatorForEdit = true },
                    onScan = { openScanner() },
                )
            }
            Screen.Scan -> {
              // As zxing-android-embedded's CaptureManager / InactivityTimer: the screen stays on while scanning,
              // and the scanner closes itself after 5 minutes without a code.
              LaunchedEffect(Unit) {
                  delay(SCAN_INACTIVITY_MS)
                  if (stack.lastOrNull() == Screen.Scan) pop()
              }
              ScanScreen(
                status = scanStatus,
                onClose = ::pop,
                onPickImage = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                camera = {
                    AndroidView(factory = { ctx ->
                        BarcodeView(ctx).also { v ->
                            v.keepScreenOn = true
                            v.decoderFactory = DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE))
                            v.decodeSingle { r -> handleScanned(r.text) }
                            v.resume()
                            scanView = v
                        }
                    }, onRelease = { it.pause(); scanView = null })
                },
              )
            }
            Screen.Settings -> Unit
        }
    }

    @Composable
    private fun GeneratorEditPane() {
        BackHandler { generatorForEdit = false }
        com.vibeos.ui.components.ListScreen(
            header = {
                com.vibeos.ui.components.ScreenHeader(
                    title = getString(R.string.tab_generator),
                    nav = com.vibeos.ui.components.HeaderNav.back({ generatorForEdit = false }),
                )
            },
        ) {
            GeneratorPane(generator, { generator = it; regenerate() }, ::regenerate, {}, onUse = {
                fields.password.setTextAndPlaceCursorAtEnd(generator.value)
                generatorForEdit = false
            })
        }
    }

    private fun push(s: Screen) { stack.add(s) }

    private fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex) else finish()
        generatorForEdit = false
    }

    private fun unlock() {
        VaultUnlock.start(this) { f -> failure = f?.takeIf { it != UnlockFailure.CANCELLED } }
    }

    /** After the screen lock was removed the vault cannot be opened again; the owner can start over. */
    private fun erase() {
        VaultSession.lock()
        VaultSession.db(this).close()
        deleteDatabase(org.vibeos.vibepass.vault.VaultDb.NAME)
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(VaultKeys.ALIAS)
        failure = null
        recreate()
    }

    private fun startEdit(item: VaultItem?) {
        fields = EditFields().also { f ->
            if (item != null) {
                f.name.setTextAndPlaceCursorAtEnd(item.name)
                f.username.setTextAndPlaceCursorAtEnd(item.username)
                f.password.setTextAndPlaceCursorAtEnd(item.password)
                f.code.setTextAndPlaceCursorAtEnd(item.totp)
                f.links.setTextAndPlaceCursorAtEnd(item.uris.joinToString("\n"))
                f.notes.setTextAndPlaceCursorAtEnd(item.notes)
            }
        }
        codeError = false
        push(Screen.Edit(item?.id))
    }

    private fun save(vault: Vault, id: String?) {
        val code = fields.code.text.toString().trim()
        if (code.isNotEmpty()) {
            try {
                OtpParams.parse(code)
            } catch (e: OtpFormatException) {
                codeError = true
                return
            }
        }
        val links = fields.links.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val base = id?.let { vault.item(it) } ?: VaultItem()
        val keptCerts = base.appCerts.filterKeys { pkg -> links.any { org.vibeos.vibepass.match.Matching.appPackage(it) == pkg } }
        val saved = vault.put(
            base.copy(
                name = fields.name.text.toString().trim(),
                username = fields.username.text.toString().trim(),
                password = fields.password.text.toString(),
                totp = code,
                uris = links,
                notes = fields.notes.text.toString(),
                appCerts = keptCerts,
            ),
        )
        VaultSession.changed()
        pop()
        if (id == null) push(Screen.Item(saved.id))
    }

    private fun nextCode(vault: Vault, item: VaultItem) {
        try {
            vault.put(VaultUiModel.nextCounter(item))
            VaultSession.changed()
        } catch (e: OtpFormatException) {
            Log.w(TAG, "code setup unreadable", e)
        }
    }

    private fun regenerate() {
        val g = generator
        val value = try {
            if (g.passphrase) {
                Generator.passphrase(Generator.PassphraseOptions(g.words, g.separator, g.capitalize, g.includeNumber), words)
            } else {
                Generator.password(Generator.PasswordOptions(g.length, g.upper, g.lower, g.numbers, g.special, g.avoidAmbiguous))
            }
        } catch (e: IllegalArgumentException) {
            getString(R.string.generator_no_set)
        }
        generator = g.copy(value = value)
    }

    private fun openScanner() {
        scanStatus = null
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
        push(Screen.Scan)
    }

    private fun handleImage(uri: Uri) {
        lifecycleScope.launch {
            val text = withContext(Dispatchers.Default) {
                try {
                    CodeImport.decodeImage(this@MainActivity, uri)
                } catch (e: java.io.IOException) {
                    Log.w(TAG, "image unreadable", e)
                    null
                }
            }
            if (text == null) scanStatus = getString(R.string.scan_none_in_image) else handleScanned(text)
        }
    }

    /** A QR or link with a code: into the open edit screen, or as new logins. */
    private fun handleScanned(text: String) {
        val scanned = try {
            CodeImport.read(text)
        } catch (e: OtpFormatException) {
            scanStatus = getString(R.string.scan_not_a_code)
            scanView?.decodeSingle { r -> handleScanned(r.text) }
            return
        }
        if (stack.lastOrNull() == Screen.Scan) pop()
        val editing = stack.lastOrNull() is Screen.Edit
        when (scanned) {
            is ScannedCode.One -> if (editing) {
                fields.code.setTextAndPlaceCursorAtEnd(scanned.uri)
                if (fields.name.text.isEmpty()) fields.name.setTextAndPlaceCursorAtEnd(scanned.params.issuer.orEmpty())
                if (fields.username.text.isEmpty()) fields.username.setTextAndPlaceCursorAtEnd(scanned.params.account.orEmpty())
                codeError = false
            } else {
                addCodes(listOf(CodeImport.itemFor(scanned.params, scanned.uri)))
            }
            is ScannedCode.Many -> addCodes(scanned.entries.map { CodeImport.itemFor(it) })
        }
    }

    private fun addCodes(items: List<VaultItem>) {
        val vault = VaultSession.vault(this)
        if (vault == null) {
            pendingCodes = items
            return
        }
        items.forEach { vault.put(it) }
        VaultSession.changed()
        tab = HomeTab.CODES
        stack.clear()
        stack.add(Screen.Home)
    }

    private var pendingCodes: List<VaultItem> = emptyList()

    /** otpauth:// links (VIEW) and QR pictures (screenshots, photos) shared to VibePass (SEND image). */
    private fun handleIntent(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString?.let(::handleScanned)
            Intent.ACTION_SEND -> intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)?.let(::handleImage)
        }
        if (pendingCodes.isNotEmpty() && VaultSession.vault(this) == null) {
            VaultUnlock.start(this) { f ->
                failure = f?.takeIf { it != UnlockFailure.CANCELLED }
                if (f == null) { val p = pendingCodes; pendingCodes = emptyList(); addCodes(p) }
            }
        }
    }

    private fun refreshSettings() {
        settingsUi = VaultSettingsUi(autofillOn, settings.lockMinutes, settings.lockOnScreenOff, nfc)
    }

    /** The system screen that picks the autofill service, pre-selecting VibePass (AutofillManager docs). */
    private fun openAutofillSettings() {
        val component = ComponentName(this, VibePassAutofillService::class.java)
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:$packageName")))
        } catch (e: android.content.ActivityNotFoundException) {
            Log.e(TAG, "no autofill settings screen for $component", e)
        }
    }

    /** androidx.credentials' own entry point to the system provider settings (Passwords & passkeys). */
    private fun openProviderSettings() {
        try {
            CredentialManager.create(this).createSettingsPendingIntent().send()
        } catch (e: android.app.PendingIntent.CanceledException) {
            Log.w(TAG, "provider settings intent cancelled", e)
        }
    }

    private companion object {
        const val TAG = "VibePass"
        /** InactivityTimer.INACTIVITY_DELAY_MS in zxing-android-embedded. */
        const val SCAN_INACTIVITY_MS = 5 * 60 * 1000L
    }
}
