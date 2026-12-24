// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.sync

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CompletableDeferred
import org.vibeos.vibepass.core.FidoEngine
import org.vibeos.vibepass.core.KeyConnection
import org.vibeos.vibepass.ui.NfcRequestActivity

/** A security-key operation of VibePass's own (sync), run on [NfcRequestActivity]'s tap screen. */
interface KeyTask {
    /** Heading of the tap screen. */
    val heading: String

    /** One tap. Runs again after the key was lifted (an IOException), so it keeps its own progress between taps. */
    suspend fun run(conn: KeyConnection, engine: FidoEngine)
}

/** A problem other than the key (the server refused, no network): shown on the tap screen; ends the task. */
class KeyTaskError(message: String) : Exception(message)

/** Hands a [KeyTask] to the tap screen and waits for it (same process: the screen is not exported). */
object KeyTasks {
    class Pending(val task: KeyTask, val done: CompletableDeferred<Unit>)

    private var pending: Pending? = null

    /** Shows the tap screen for [task]; returns when it succeeded, throws its error or FidoError.Cancelled. */
    suspend fun run(context: Context, task: KeyTask) {
        val p = Pending(task, CompletableDeferred())
        synchronized(this) { pending = p }
        context.startActivity(Intent(context, NfcRequestActivity::class.java).setAction(NfcRequestActivity.ACTION_KEY_TASK))
        p.done.await()
    }

    fun take(): Pending? = synchronized(this) { pending.also { pending = null } }
}
