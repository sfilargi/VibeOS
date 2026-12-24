// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.sync

import org.vibeos.vibepass.core.FidoEngine
import org.vibeos.vibepass.core.KeyConnection
import org.vibeos.vibepass.webauthn.ClientData
import org.vibeos.vibepass.webauthn.CreateOptions
import org.vibeos.vibepass.webauthn.GetOptions
import java.io.IOException

/** Runs a server call of a key task; its failures end the task with a message (a lost tag is an IOException too). */
private inline fun <T> net(block: () -> T): T = try {
    block()
} catch (e: SyncApiException) {
    throw KeyTaskError(e.message ?: e.code)
} catch (e: PhoneCredential.WrongServer) {
    throw KeyTaskError(e.message ?: "wrong server")
} catch (e: IOException) {
    throw KeyTaskError("the sync server cannot be reached")
}

/**
 * Adds a YubiKey (PROTOCOL.md §6): registration with PRF (hmac-secret), then a sign-in that reads the slot's PRF
 * output, on one tap or more. [result] holds that sign-in; the caller stores the key's slot.
 */
class EnrolKeyTask(private val name: String, override val heading: String, private val origin: String, private val pkg: String) : KeyTask {
    private var registration: Ceremony? = null
    private var registered: ServerCredential? = null
    var result: KeySignIn? = null
        private set

    override suspend fun run(conn: KeyConnection, engine: FidoEngine) {
        val reg = registered ?: run {
            val ce = registration ?: net { SyncManager.keyRegistrationBlocking(name) }.also { registration = it }
            val o = CreateOptions(ce.publicKey)
            val json = engine.create(conn, o, o.rpId!!, ClientData.forApp("webauthn.create", o.challenge, origin, pkg))
            net { SyncManager.finishKeyRegistration(ce, json) }.also { registered = it }
        }
        val ce = net { SyncManager.keySignIn(reg.id) }
        val o = GetOptions(ce.publicKey)
        val json = engine.get(conn, o, o.rpId!!, ClientData.forApp("webauthn.get", o.challenge, origin, pkg))
        result = net { SyncManager.finishKeySignIn(ce, json) }
    }
}

/** Signs in with any registered YubiKey and reads its slot's PRF output (a phone joining, PROTOCOL.md §6). */
class JoinKeyTask(private val url: String, override val heading: String, private val origin: String, private val pkg: String) : KeyTask {
    var result: KeySignIn? = null
        private set

    override suspend fun run(conn: KeyConnection, engine: FidoEngine) {
        val ce = net { SyncManager.keySignIn(null, url) }
        val o = GetOptions(ce.publicKey)
        val json = engine.get(conn, o, o.rpId!!, ClientData.forApp("webauthn.get", o.challenge, origin, pkg))
        result = net { SyncManager.finishKeySignIn(ce, json, url) }
    }
}
