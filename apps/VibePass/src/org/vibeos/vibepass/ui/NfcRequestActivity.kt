// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.ui

import android.content.Intent
import android.graphics.Color
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.domerrors.InvalidStateError
import androidx.credentials.exceptions.domerrors.NotAllowedError
import androidx.credentials.exceptions.domerrors.NotSupportedError
import androidx.credentials.exceptions.domerrors.SecurityError
import androidx.credentials.exceptions.publickeycredential.CreatePublicKeyCredentialDomException
import androidx.credentials.exceptions.publickeycredential.GetPublicKeyCredentialDomException
import androidx.credentials.provider.PendingIntentHandler
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vibeos.vibepass.R
import org.vibeos.vibepass.core.FidoEngine
import org.vibeos.vibepass.core.FidoError
import org.vibeos.vibepass.core.KeyConnection
import org.vibeos.vibepass.core.Prompts
import org.vibeos.vibepass.ctap.AssertionResult
import org.vibeos.vibepass.ctap.CtapStatus
import org.vibeos.vibepass.nfc.NfcTransport
import org.vibeos.vibepass.provider.AssetLinks
import org.vibeos.vibepass.provider.Caller
import org.vibeos.vibepass.provider.CallerRejected
import org.vibeos.vibepass.provider.CallerVerifier
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.util.sha256
import org.vibeos.vibepass.webauthn.ClientData
import org.vibeos.vibepass.webauthn.CreateOptions
import org.vibeos.vibepass.webauthn.GetOptions
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Handles one Credential Manager request selected by the user: verifies the caller, waits for an NFC tap (reader mode),
 * runs [FidoEngine] (PIN / account prompts inline in [SecurityKeyRequestScreen]) and returns the WebAuthn response
 * JSON to the framework.
 */
class NfcRequestActivity : ComponentActivity(), Prompts {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val busy = AtomicBoolean(false)
    private val engine = FidoEngine(this)
    private var nfc: NfcAdapter? = null
    private var ready = false
    private var finished = false
    private var isCreate = false
    private var shownError: Pair<FidoError, Boolean>? = null
    /** Transport of the running operation; Cancel sends NFCCTAP_GETRESPONSE cancel through it. */
    @Volatile private var current: NfcTransport? = null

    private lateinit var rpId: String
    private lateinit var clientData: ClientData
    private var createOptions: CreateOptions? = null
    private var getOptions: GetOptions? = null

    /** Screen state; the PIN text lives only in [pinField] and is cleared as soon as it is read. */
    private var ui by mutableStateOf(RequestUi())
    private val pinField = TextFieldState()
    /** The engine's pending PIN / account question, answered from the screen (main thread only). */
    private var pendingPin: CancellableContinuation<String?>? = null
    private var pendingAccount: CancellableContinuation<Int?>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) // PIN entry
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val text = RequestText(
            title = getString(R.string.request_title),
            cancel = getString(R.string.cancel),
            close = getString(R.string.close),
            nfcSettings = getString(R.string.open_nfc_settings),
            pinHint = getString(R.string.pin_hint),
            pinContinue = getString(R.string.pin_continue),
        )
        setContent {
            VibeTheme {
                SecurityKeyRequestScreen(
                    state = ui,
                    text = text,
                    pin = pinField,
                    onClose = ::close,
                    onOpenNfcSettings = { startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) },
                    onPinEntered = ::answerPin,
                    onAccountChosen = ::answerAccount,
                )
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = close()
        })

        isCreate = intent.action == ACTION_CREATE
        try {
            parseRequest()
        } catch (e: CallerRejected) {
            Log.w(TAG, "caller rejected: ${e.message}")
            fail(FidoError.NotAllowed(e.message ?: "caller rejected"), security = true)
            return
        } catch (e: Exception) {
            Log.w(TAG, "bad request", e)
            fail(FidoError.NotSupported(getString(R.string.error_bad_request)))
            return
        }
        ui = ui.copy(heading = getString(if (isCreate) R.string.title_create else R.string.title_get, rpId))

        nfc = NfcAdapter.getDefaultAdapter(this)
        if (nfc == null) {
            fail(FidoError.NotSupported(getString(R.string.error_no_nfc)))
            return
        }
    }

    /** Reads the framework request, identifies the caller and prepares rpId / client data. */
    private fun parseRequest() {
        val requestJson: String
        val hash: ByteArray?
        val callingAppInfo = if (isCreate) {
            val req = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent) ?: throw IllegalArgumentException("no request")
            val pk = req.callingRequest as? CreatePublicKeyCredentialRequest ?: throw IllegalArgumentException("not a passkey request")
            requestJson = pk.requestJson
            hash = pk.clientDataHash
            req.callingAppInfo
        } else {
            val req = PendingIntentHandler.retrieveProviderGetCredentialRequest(intent) ?: throw IllegalArgumentException("no request")
            val option = req.credentialOptions.filterIsInstance<GetPublicKeyCredentialOption>().firstOrNull()
                ?: throw IllegalArgumentException("no passkey option")
            requestJson = option.requestJson
            hash = option.clientDataHash
            req.callingAppInfo
        }
        val json = JSONObject(requestJson)
        val caller = CallerVerifier.identify(this, callingAppInfo)
        // The appid extension is honoured only when a browser that hashes clientDataJSON itself (Chromium) passed it:
        // Chromium validates the AppID before calling Credential Manager (Fido2CredentialRequest.java L656–661). For
        // native apps and browsers without clientDataHash it is dropped (review round 1, F2).
        if (!(caller is Caller.Browser && hash != null)) json.optJSONObject("extensions")?.remove("appid")
        val type = if (isCreate) "webauthn.create" else "webauthn.get"
        val challenge: ByteArray
        val requestedRpId: String?
        if (isCreate) {
            val o = CreateOptions(json); createOptions = o; challenge = o.challenge; requestedRpId = o.rpId
        } else {
            val o = GetOptions(json); getOptions = o; challenge = o.challenge; requestedRpId = o.rpId
        }
        when (caller) {
            is Caller.Browser -> {
                rpId = requestedRpId ?: CallerVerifier.hostOf(caller.origin) ?: throw IllegalArgumentException("no rpId")
                // Browsers that hash clientDataJSON themselves (Chromium) pass the hash and have checked the rpId;
                // otherwise we are the WebAuthn client: rpId must be the origin's host or a parent domain of it
                // (WebAuthn L3 §5.1.3 step 8 / §5.1.4.1 step 7; review round 1, F1).
                if (hash == null && !CallerVerifier.rpIdAllowedForOrigin(rpId, caller.origin)) {
                    throw CallerRejected("rpId $rpId is not valid for ${caller.origin}")
                }
                clientData = if (hash != null) ClientData.fromBrowser(hash) else {
                    val cdj = JSONObject().put("type", type).put("challenge", B64.enc(challenge))
                        .put("origin", caller.origin).put("crossOrigin", false).toString().toByteArray()
                    ClientData(sha256(cdj), cdj)
                }
                ready = true
            }
            is Caller.App -> {
                rpId = requestedRpId ?: throw IllegalArgumentException("no rpId")
                clientData = ClientData.forApp(type, challenge, caller.origin, caller.packageName)
                verifyAppLink(caller)
            }
        }
    }

    private fun verifyAppLink(caller: Caller.App) {
        status(R.string.status_checking_app)
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try { AssetLinks.matches(AssetLinks.fetch(rpId), caller.packageName, caller.certSha256) } catch (e: IOException) {
                    Log.w(TAG, "assetlinks fetch failed", e); false
                }
            }
            if (!ok) {
                fail(FidoError.NotAllowed(getString(R.string.error_app_not_linked, caller.packageName, rpId)), security = true)
            } else {
                ready = true
                startReader()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        startReader()
    }

    override fun onPause() {
        super.onPause()
        try { nfc?.disableReaderMode(this) } catch (_: IllegalStateException) {}
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    private fun startReader() {
        val adapter = nfc ?: return
        if (!ready || finished || shownError != null) return
        if (!adapter.isEnabled) {
            status(R.string.status_nfc_off)
            ui = ui.copy(showNfcSettings = true)
            return
        }
        ui = ui.copy(showNfcSettings = false)
        if (!busy.get()) status(R.string.status_tap)
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
        adapter.enableReaderMode(this, { tag -> onTag(tag) }, flags, Bundle().apply {
            putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 1000)
        })
    }

    /** Reader-mode callback (binder thread). One operation at a time. */
    private fun onTag(tag: Tag) {
        if (finished || shownError != null || !busy.compareAndSet(false, true)) return
        scope.launch {
            status(R.string.status_working)
            var transport: NfcTransport? = null
            try {
                transport = withContext(Dispatchers.IO) { NfcTransport.open(tag) }
                current = transport
                // Keep-alive status 2 = STATUS_UPNEEDED, the key waits for a touch (CTAP 2.3 §11.3.5.2).
                transport.framer.onKeepAlive = { s -> if (s == 2) runOnUiThread { status(R.string.status_touch) } }
                val conn = KeyConnection(transport.framer, transport.selectReply)
                val json = runOnIo {
                    if (isCreate) engine.create(conn, createOptions!!, rpId, clientData)
                    else engine.get(conn, getOptions!!, rpId, clientData)
                }
                succeed(json)
            } catch (e: NfcTransport.Companion.NotFidoException) {
                status(R.string.status_not_fido)
            } catch (e: FidoError.PinAuthBlocked) {
                status(R.string.status_pin_auth_blocked)
            } catch (e: FidoError) {
                fail(e)
            } catch (e: IOException) {
                Log.i(TAG, "tag lost / IO error", e)
                status(if (engine.pinPending) R.string.status_tap_after_pin else R.string.status_tap_again)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Anything unexpected from a misbehaving tag must not crash the provider (review round 1, F3).
                Log.w(TAG, "unexpected error", e)
                fail(FidoError.KeyError(CtapStatus.OTHER))
            } finally {
                current = null
                try {
                    // NonCancellable: also close the tag when the activity is being destroyed (review round 1, F6).
                    transport?.let { t -> withContext(NonCancellable + Dispatchers.IO) { t.framer.deselect(); t.close() } }
                } catch (e: Exception) {
                    Log.w(TAG, "tag cleanup", e) // the key may be gone; never let cleanup end the request
                } finally {
                    busy.set(false)
                }
            }
        }
    }

    /** Runs engine code off the main thread; its prompts switch back to the main thread themselves. */
    private suspend fun <T> runOnIo(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun status(res: Int) { ui = ui.copy(status = getString(res)) }

    // ---------------------------------------------------------------- Prompts

    override suspend fun pin(retries: Int?, wrong: Boolean, tooShort: Boolean, minLength: Int): String? =
        withContext(Dispatchers.Main) {
            val msg = buildString {
                when {
                    tooShort -> append(resources.getQuantityString(R.plurals.pin_too_short, minLength, minLength))
                    wrong -> append(getString(R.string.pin_wrong))
                    else -> append(getString(R.string.pin_prompt))
                }
                if (retries != null) append(" ").append(getString(R.string.pin_retries, retries))
                append(" ").append(getString(R.string.pin_keep_key))
            }
            pinField.clearText()
            suspendCancellableCoroutine { cont ->
                pendingPin = cont
                ui = ui.copy(prompt = RequestPrompt.Pin(msg))
                cont.invokeOnCancellation { runOnUiThread { endPrompt() } }
            }
        }

    override suspend fun chooseAccount(accounts: List<AssertionResult>): Int? = withContext(Dispatchers.Main) {
        val labels = accounts.map { a ->
            val n = a.userName; val d = a.userDisplayName
            when {
                !d.isNullOrEmpty() && !n.isNullOrEmpty() && d != n -> "$d ($n)"
                !n.isNullOrEmpty() -> n
                !d.isNullOrEmpty() -> d
                else -> getString(R.string.account_unnamed)
            }
        }
        suspendCancellableCoroutine { cont ->
            pendingAccount = cont
            ui = ui.copy(status = getString(R.string.account_title), prompt = RequestPrompt.Account(labels))
            cont.invokeOnCancellation { runOnUiThread { endPrompt() } }
        }
    }

    /** Continue on the PIN prompt: hands the PIN to the engine and clears the field. */
    private fun answerPin() {
        val cont = pendingPin ?: return
        val entered = pinField.text.toString()
        endPrompt()
        if (cont.isActive) cont.resume(entered)
    }

    private fun answerAccount(index: Int) {
        val cont = pendingAccount ?: return
        endPrompt()
        if (cont.isActive) cont.resume(index)
    }

    /** Close / back while the engine waits for an answer: the engine reads null as "cancelled". */
    private fun cancelPrompt(): Boolean {
        val pin = pendingPin
        val account = pendingAccount
        if (pin == null && account == null) return false
        endPrompt()
        if (pin != null && pin.isActive) pin.resume(null)
        if (account != null && account.isActive) account.resume(null)
        return true
    }

    private fun endPrompt() {
        pendingPin = null
        pendingAccount = null
        pinField.clearText()
        if (ui.prompt != null) ui = ui.copy(prompt = null)
    }

    // ---------------------------------------------------------------- results

    private fun succeed(json: String) {
        if (finished) return
        finished = true
        val result = Intent()
        if (isCreate) PendingIntentHandler.setCreateCredentialResponse(result, CreatePublicKeyCredentialResponse(json))
        else PendingIntentHandler.setGetCredentialResponse(result, GetCredentialResponse(PublicKeyCredential(json)))
        setResult(RESULT_OK, result)
        finish()
    }

    /** Cancel / Close button and back: returns the error being shown, or a cancellation. */
    private fun close() {
        current?.framer?.cancelRequested = true
        if (cancelPrompt()) return // the engine ends the request with FidoError.Cancelled
        val e = shownError
        if (e != null) deliver(e.first, e.second) else fail(FidoError.Cancelled())
    }

    /** Cancellation is returned at once; other errors are shown until the user closes the screen. */
    private fun fail(e: FidoError, security: Boolean = false) {
        if (finished) return
        if (e is FidoError.Cancelled) { deliver(e, false); return }
        shownError = e to security
        ready = false
        try { nfc?.disableReaderMode(this) } catch (_: IllegalStateException) {}
        endPrompt()
        ui = ui.copy(status = getString(R.string.status_error, e.message), isError = true, showNfcSettings = false)
    }

    private fun deliver(e: FidoError, security: Boolean) {
        if (finished) return
        finished = true
        val msg = e.message
        val result = Intent()
        if (isCreate) {
            val ex: CreateCredentialException = when (e) {
                is FidoError.Cancelled -> CreateCredentialCancellationException(msg)
                is FidoError.Excluded -> CreatePublicKeyCredentialDomException(InvalidStateError(), msg)
                is FidoError.NotSupported -> CreatePublicKeyCredentialDomException(NotSupportedError(), msg)
                else -> CreatePublicKeyCredentialDomException(if (security) SecurityError() else NotAllowedError(), msg)
            }
            PendingIntentHandler.setCreateCredentialException(result, ex)
        } else {
            val ex: GetCredentialException = when (e) {
                is FidoError.Cancelled -> GetCredentialCancellationException(msg)
                is FidoError.NotSupported -> GetPublicKeyCredentialDomException(NotSupportedError(), msg)
                else -> GetPublicKeyCredentialDomException(if (security) SecurityError() else NotAllowedError(), msg)
            }
            PendingIntentHandler.setGetCredentialException(result, ex)
        }
        setResult(if (e is FidoError.Cancelled) RESULT_CANCELED else RESULT_OK, result)
        finish()
    }

    companion object {
        private const val TAG = "NfcRequestActivity"
        const val ACTION_CREATE = "org.vibeos.vibepass.CREATE"
        const val ACTION_GET = "org.vibeos.vibepass.GET"
    }
}
