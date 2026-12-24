// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.ui

import android.security.keystore.UserNotAuthenticatedException
import android.text.format.DateUtils
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.vibeos.vibepass.R
import org.vibeos.vibepass.core.FidoError
import org.vibeos.vibepass.sync.EnrolKeyTask
import org.vibeos.vibepass.sync.JoinKeyTask
import org.vibeos.vibepass.sync.KeyTasks
import org.vibeos.vibepass.sync.SyncApi
import org.vibeos.vibepass.sync.SyncApiException
import org.vibeos.vibepass.sync.SyncManager
import org.vibeos.vibepass.sync.SyncStatus
import org.vibeos.vibepass.vault.UnlockFailure
import org.vibeos.vibepass.vault.VaultUnlock
import java.io.IOException
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/** Settings → Sync, one state per step (README "Sync"). */
sealed interface SyncUi {
    /** A flow is running; [what] says which. */
    data class Working(val what: Int) : SyncUi

    /** Sync is off on this phone. */
    data object Off : SyncUi

    /** First phone: the setup code from the server's log. */
    data object SetupCode : SyncUi

    /** Sync is on. [devices]: null until this phone is signed in. */
    data class On(val devices: List<DeviceRow>?) : SyncUi

    /** One phone or key: its name (editable) and Remove. */
    data class Device(val row: DeviceRow) : SyncUi

    /** Adding a YubiKey: its name first. [count]: keys already there. */
    data class KeyName(val count: Int) : SyncUi
}

data class DeviceRow(val id: ByteArray, val name: String, val key: Boolean, val thisPhone: Boolean, val lastUsed: String?)

/**
 * The flows behind Settings → Sync (PROTOCOL.md §6), each after the owner's fingerprint or PIN: set up the first
 * phone, join with a YubiKey, add a YubiKey, remove a phone or key (then a new vault key), take a vault key replaced
 * elsewhere, sync now, turn sync off here.
 */
/** What Settings → Sync can ask for ([SyncController] does it; screen tests pass their own). */
interface SyncActions {
    /** Back inside Sync; false when already on the main page. */
    fun back(): Boolean
    fun setUp()
    fun submitCode()
    fun join()
    fun openDevice(d: DeviceRow)
    fun saveName(d: DeviceRow)
    fun nameNewKey(count: Int)
    fun addKey()
    fun remove(d: DeviceRow)
    fun replaceKey()
    fun takeNewKey()
    fun syncNow()
    fun turnOff()
}

/** The text fields of Settings → Sync. */
class SyncFields(
    val url: TextFieldState = TextFieldState(SyncApi.DEFAULT_URL),
    val code: TextFieldState = TextFieldState(),
    /** The name being edited ([SyncUi.Device], [SyncUi.KeyName]). */
    val name: TextFieldState = TextFieldState(),
)

class SyncController(private val activity: ComponentActivity) : SyncActions {
    var ui by mutableStateOf<SyncUi>(SyncUi.Off)
        private set
    /** The last problem, shown above everything else; null when there is none. */
    var problem by mutableStateOf<String?>(null)
        private set
    val fields = SyncFields()
    private val url get() = fields.url
    private val code get() = fields.code
    private val name get() = fields.name

    /** Back inside Sync: from a phone, a key or a set-up step to the main page; false when already there. */
    override fun back(): Boolean = when (ui) {
        is SyncUi.Device, is SyncUi.KeyName, SyncUi.SetupCode -> { open(); true }
        else -> false
    }

    override fun openDevice(d: DeviceRow) {
        problem = null
        name.setTextAndPlaceCursorAtEnd(d.name)
        ui = SyncUi.Device(d)
    }

    /** Saves the edited name; needs this phone signed in (a fingerprint or PIN first if its session ended). */
    override fun saveName(d: DeviceRow) = launch {
        problem = null
        val n = name.text.toString().trim()
        if (n == d.name) { open(); return@launch }
        if (!validName(n)) { problem = activity.getString(R.string.sync_problem_name); return@launch }
        val before = ui
        ui = SyncUi.Working(R.string.sync_working_rename)
        try {
            try {
                SyncManager.rename(d.id, n)
            } catch (e: UserNotAuthenticatedException) {
                ui = before
                confirm(R.string.sync_prompt_rename, encrypt = false) ?: return@launch
                ui = SyncUi.Working(R.string.sync_working_rename)
                SyncManager.rename(d.id, n)
            }
            open()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            ui = before
            report(e)
        }
    }

    override fun nameNewKey(count: Int) {
        problem = null
        name.setTextAndPlaceCursorAtEnd(activity.getString(R.string.sync_key_name, count + 1))
        ui = SyncUi.KeyName(count)
    }

    fun open() {
        problem = null
        if (!SyncManager.isOn()) {
            url.setTextAndPlaceCursorAtEnd(SyncManager.serverUrl())
            ui = SyncUi.Off
        } else {
            ui = SyncUi.On(null)
            loadDevices()
        }
    }

    private fun loadDevices() = launch {
        try {
            val mine = SyncManager.credentialId()
            val list = SyncManager.credentials()
            ui = SyncUi.On(
                list.credentials.map { c ->
                    DeviceRow(c.id, c.name, c.kind == SyncApi.KIND_KEY, mine != null && c.id.contentEquals(mine), c.lastUsed)
                }.sortedWith(compareBy({ !it.thisPhone }, { it.key }, { it.name.lowercase() })),
            )
        } catch (e: UserNotAuthenticatedException) {
            ui = SyncUi.On(null) // shown after Sync now
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            report(e)
        }
    }

    override fun setUp() { code.clearText(); problem = null; ui = SyncUi.SetupCode }

    override fun submitCode() = flow(R.string.sync_working_setup, encrypt = false, R.string.sync_prompt_setup) {
        val c = code.text.toString().trim()
        code.clearText()
        SyncManager.setUpFirstPhone(url.text.toString().trim(), c)
    }

    override fun join() = launch {
        problem = null
        val address = url.text.toString().trim()
        val task = JoinKeyTask(address, activity.getString(R.string.sync_tap_join), SyncManager.origin(activity), activity.packageName)
        if (!runKeyTask(task)) return@launch
        val key = task.result ?: return@launch
        val ok = confirm(R.string.sync_prompt_join, encrypt = true) ?: return@launch
        work(R.string.sync_working_join) { SyncManager.join(address, key, ok.cipher!!) }
    }

    override fun addKey() = launch {
        problem = null
        val keyName = name.text.toString().trim()
        if (!validName(keyName)) { problem = activity.getString(R.string.sync_problem_name); return@launch }
        confirm(R.string.sync_prompt_add_key, encrypt = false) ?: return@launch
        val task = EnrolKeyTask(keyName, activity.getString(R.string.sync_tap_add_key), SyncManager.origin(activity), activity.packageName)
        if (!runKeyTask(task)) return@launch
        val key = task.result ?: return@launch
        work(R.string.sync_working_add_key) { SyncManager.addKeySlot(key) }
    }

    override fun remove(d: DeviceRow) = flow(R.string.sync_working_remove, encrypt = true, R.string.sync_prompt_remove, d.name) {
        SyncManager.removeAndReplaceKey(d.id, it!!)
    }

    override fun replaceKey() = flow(R.string.sync_working_replace, encrypt = true, R.string.sync_prompt_replace) {
        SyncManager.removeAndReplaceKey(null, it!!)
    }

    override fun takeNewKey() = flow(R.string.sync_working_new_key, encrypt = true, R.string.sync_prompt_new_key) {
        SyncManager.takeNewVaultKey(it!!)
    }

    override fun syncNow() = flow(R.string.sync_working_sync, encrypt = false, R.string.sync_prompt_sync) { SyncManager.syncNow() }

    override fun turnOff() = flow(R.string.sync_working_off, encrypt = false, R.string.sync_prompt_off) { SyncManager.turnOff() }

    /** Prompt, then [block] with the screen showing [what]; then the screen as it is now. */
    private fun flow(what: Int, encrypt: Boolean, prompt: Int, arg: String? = null, block: suspend (Cipher?) -> Unit) =
        launch {
            problem = null
            val ok = confirm(prompt, encrypt, arg) ?: return@launch
            work(what) { block(ok.cipher) }
        }

    private suspend fun work(what: Int, block: suspend () -> Unit) {
        val before = ui
        ui = SyncUi.Working(what)
        try {
            block()
            open()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            ui = if (before is SyncUi.Working) SyncUi.Off else before
            report(e)
            if (SyncManager.isOn() && ui !is SyncUi.On) open()
        }
    }

    /** The owner confirmed; [cipher] is the authorized one for a new vault key when one was asked for. */
    private class Confirmed(val cipher: Cipher?)

    /** The owner's fingerprint or PIN; with [encrypt], the authorized cipher for a new vault key. Null if refused. */
    private suspend fun confirm(prompt: Int, encrypt: Boolean, arg: String? = null): Confirmed? = suspendCoroutine { cont ->
        val title = if (arg == null) activity.getString(prompt) else activity.getString(prompt, arg)
        VaultUnlock.confirm(activity, title, activity.getString(R.string.sync_prompt_subtitle), encrypt) { cipher, failure ->
            if (failure != null && failure != UnlockFailure.CANCELLED) problem = activity.getString(R.string.sync_problem_prompt)
            cont.resume(if (failure == null) Confirmed(cipher) else null)
        }
    }

    /** Runs a tap-screen task; false if it was cancelled or failed (the tap screen showed why). */
    private suspend fun runKeyTask(task: org.vibeos.vibepass.sync.KeyTask): Boolean = try {
        KeyTasks.run(activity, task)
        true
    } catch (e: FidoError) {
        false
    }

    private fun report(e: Exception) {
        Log.w(TAG, "sync flow failed: ${e.javaClass.simpleName}")
        problem = when (e) {
            is SyncApiException -> when (e.code) {
                "setup_code" -> activity.getString(R.string.sync_problem_setup_code)
                "setup_closed" -> activity.getString(R.string.sync_problem_setup_closed)
                "unauthorized" -> activity.getString(R.string.sync_problem_unauthorized)
                "last_credential" -> activity.getString(R.string.sync_problem_last)
                "stale" -> activity.getString(R.string.sync_problem_stale)
                "bad_request" -> activity.getString(R.string.sync_problem_name)
                else -> activity.getString(R.string.sync_problem_server, e.message)
            }
            is UserNotAuthenticatedException -> activity.getString(R.string.sync_problem_prompt)
            is IOException -> activity.getString(R.string.sync_problem_offline)
            is GeneralSecurityException -> activity.getString(R.string.sync_problem_crypto)
            else -> activity.getString(R.string.sync_problem_server, e.message ?: e.javaClass.simpleName)
        }
    }

    /** Runs a flow on the screen's lifecycle (it ends with the screen). */
    private fun launch(block: suspend CoroutineScope.() -> Unit) {
        activity.lifecycleScope.launch(block = block)
    }

    private companion object {
        const val TAG = "VibePassSync"

        /** The server's rule (PROTOCOL.md: 1 to 64 printable characters), checked here first. */
        fun validName(n: String) = n.isNotEmpty() && n.codePointCount(0, n.length) <= 64 &&
            n.codePoints().allMatch { !Character.isISOControl(it) }
    }
}

@Composable
fun SyncScreen(ui: SyncUi, problem: String?, status: SyncStatus, fields: SyncFields, c: SyncActions, onBack: () -> Unit) {
    val back = { if (!c.back()) onBack() }
    BackHandler(enabled = ui is SyncUi.Device || ui is SyncUi.KeyName || ui == SyncUi.SetupCode) { c.back() }
    val title = when (ui) {
        is SyncUi.Device -> stringResource(if (ui.row.key) R.string.sync_device_key else R.string.sync_device_phone)
        is SyncUi.KeyName -> stringResource(R.string.sync_add_key)
        else -> stringResource(R.string.sync_title)
    }
    ListScreen(
        header = { ScreenHeader(title = title, nav = HeaderNav.back(back)) },
        overlay = {
            when (ui) {
                SyncUi.SetupCode -> BottomFloating { PillButton(stringResource(R.string.sync_continue), c::submitCode, filled = true, icon = VibeIcons.Check) }
                is SyncUi.Device -> BottomFloating { PillButton(stringResource(R.string.sync_save_name), { c.saveName(ui.row) }, filled = true, icon = VibeIcons.Check) }
                is SyncUi.KeyName -> BottomFloating { PillButton(stringResource(R.string.sync_continue), { c.addKey() }, filled = true, icon = VibeIcons.Nfc) }
                is SyncUi.On -> BottomFloating { PillButton(stringResource(R.string.sync_now), c::syncNow, filled = true, icon = VibeIcons.RotateCw) }
                else -> Unit
            }
        },
    ) {
        problem?.let { Body(it, accent = true) }
        when (ui) {
            is SyncUi.Working -> Body(stringResource(ui.what))
            SyncUi.Off -> {
                Body(stringResource(R.string.sync_off_body))
                SectionLabel(stringResource(R.string.sync_server))
                Field(fields.url, stringResource(R.string.sync_server), KeyboardType.Uri)
                SectionLabel(stringResource(R.string.sync_start))
                ListRow(
                    title = stringResource(R.string.sync_setup),
                    subtitle = stringResource(R.string.sync_setup_subtitle),
                    onClick = c::setUp,
                    leading = { IconBadge(VibeIcons.HardDrive) },
                )
                ListRow(
                    title = stringResource(R.string.sync_join),
                    subtitle = stringResource(R.string.sync_join_subtitle),
                    onClick = { c.join() },
                    leading = { IconBadge(VibeIcons.Key) },
                )
            }
            SyncUi.SetupCode -> {
                Body(stringResource(R.string.sync_code_body))
                SectionLabel(stringResource(R.string.sync_code))
                Field(fields.code, stringResource(R.string.sync_code), KeyboardType.Ascii, onDone = c::submitCode)
            }
            is SyncUi.Device -> {
                if (ui.row.thisPhone) Body(stringResource(R.string.sync_this_phone_body))
                SectionLabel(stringResource(R.string.sync_name))
                Field(fields.name, stringResource(R.string.sync_name), KeyboardType.Text, onDone = { c.saveName(ui.row) })
                if (!ui.row.thisPhone) {
                    SectionLabel(stringResource(R.string.sync_remove_section))
                    ListRow(
                        title = stringResource(if (ui.row.key) R.string.sync_remove_key else R.string.sync_remove_phone),
                        subtitle = stringResource(if (ui.row.key) R.string.sync_remove_key_subtitle else R.string.sync_remove_phone_subtitle),
                        onClick = { c.remove(ui.row) },
                        leading = { IconBadge(VibeIcons.Trash) },
                    )
                }
            }
            is SyncUi.KeyName -> {
                Body(stringResource(R.string.sync_key_name_body))
                SectionLabel(stringResource(R.string.sync_name))
                Field(fields.name, stringResource(R.string.sync_name), KeyboardType.Text, onDone = { c.addKey() })
            }
            is SyncUi.On -> {
                StatusRow(status, c)
                SectionLabel(stringResource(R.string.sync_devices))
                val devices = ui.devices
                if (devices == null) {
                    Body(stringResource(R.string.sync_devices_after_sync))
                } else {
                    for (d in devices) {
                        ListRow(
                            title = d.name,
                            subtitle = stringResource(
                                when {
                                    d.thisPhone -> R.string.sync_this_phone
                                    d.key -> R.string.sync_kind_key
                                    else -> R.string.sync_kind_phone
                                },
                            ),
                            onClick = { c.openDevice(d) },
                            leading = { IconBadge(if (d.key) VibeIcons.Key else VibeIcons.Phone) },
                        )
                    }
                    ListRow(
                        title = stringResource(R.string.sync_add_key),
                        subtitle = stringResource(R.string.sync_add_key_subtitle),
                        onClick = { c.nameNewKey(devices.count { it.key }) },
                        leading = { IconBadge(VibeIcons.Plus) },
                    )
                }
                SectionLabel(stringResource(R.string.sync_this_phone))
                ListRow(
                    title = stringResource(R.string.sync_turn_off),
                    subtitle = stringResource(R.string.sync_turn_off_subtitle),
                    onClick = c::turnOff,
                    leading = { IconBadge(VibeIcons.Power) },
                )
            }
        }
    }
}

@Composable
private fun StatusRow(s: SyncStatus, c: SyncActions) {
    val last = if (s.lastSync > 0) DateUtils.getRelativeTimeSpanString(s.lastSync).toString() else stringResource(R.string.sync_never)
    val (title, action) = when (s.state) {
        SyncStatus.State.IDLE -> stringResource(R.string.sync_state_idle, last) to null
        SyncStatus.State.SYNCING -> stringResource(R.string.sync_state_syncing) to null
        SyncStatus.State.OFFLINE -> stringResource(R.string.sync_state_offline, last) to null
        SyncStatus.State.NEEDS_CONFIRMATION -> stringResource(R.string.sync_state_confirm) to null
        SyncStatus.State.NEW_VAULT_KEY -> stringResource(R.string.sync_state_new_key) to c::takeNewKey
        SyncStatus.State.REPLACE_VAULT_KEY -> stringResource(R.string.sync_state_replace) to c::replaceKey
        SyncStatus.State.REMOVED -> stringResource(R.string.sync_state_removed) to null
        SyncStatus.State.ERROR -> stringResource(R.string.sync_state_error, s.detail ?: "") to null
    }
    ListRow(
        title = title,
        subtitle = action?.let { stringResource(R.string.sync_state_tap) },
        onClick = action,
        leading = { IconBadge(VibeIcons.RotateCw) },
    )
}

@Composable
private fun Body(text: String, accent: Boolean = false) {
    VibeText(
        text,
        style = VibeTheme.type.body,
        alpha = if (accent) 1f else VibeAlpha.Quiet,
        color = if (accent) VibeTheme.colors.accent else VibeTheme.colors.content,
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun Field(state: TextFieldState, hint: String, type: KeyboardType, onDone: () -> Unit = {}) {
    val focus = remember { MutableInteractionSource() }
    BasicTextField(
        state = state,
        textStyle = VibeTheme.type.body.copy(color = VibeTheme.colors.content),
        cursorBrush = SolidColor(VibeTheme.colors.accent),
        keyboardOptions = KeyboardOptions(
            keyboardType = type, autoCorrectEnabled = false, imeAction = ImeAction.Done,
            capitalization = when (type) {
                KeyboardType.Ascii -> KeyboardCapitalization.Characters
                KeyboardType.Text -> KeyboardCapitalization.Sentences
                else -> KeyboardCapitalization.None
            },
        ),
        onKeyboardAction = { onDone() },
        lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
        interactionSource = focus,
        modifier = Modifier.fillMaxWidth().height(56.dp).formUnderline(focus).padding(top = 16.dp).semantics { contentDescription = hint },
    )
}
