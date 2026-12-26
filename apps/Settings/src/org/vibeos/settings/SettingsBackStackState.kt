/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.os.Bundle

/**
 * Saves the VibeSettings back stack across activity recreation (font or display size, language,
 * process death), as AOSP SettingsLib Spa's NavHost saves its back stack in the saved state.
 *
 * Routes that run inside this activity's confirmed-credential session (PIN/pattern entry, screen
 * lock change, fingerprint enrollment) are not restored, nor anything above them: the session
 * and its drafts live only in memory, the same rule [SettingsActivity] applies when the user
 * leaves those routes. The restored stack then ends on the page that opened them.
 */
object SettingsBackStackState {
    const val KEY_BACK_STACK = "org.vibeos.settings.BACK_STACK"
    const val KEY_LAUNCHED_DIRECTLY = "org.vibeos.settings.LAUNCHED_DIRECTLY"

    /** The part of [stack] that may be restored: everything below the first session route. */
    fun restorable(
        stack: List<SettingsRoute>,
        needsSession: (SettingsRoute) -> Boolean,
    ): List<SettingsRoute> = stack.takeWhile { !needsSession(it) }

    fun save(
        outState: Bundle,
        stack: List<SettingsRoute>,
        launchedDirectly: Boolean,
        needsSession: (SettingsRoute) -> Boolean,
    ) {
        outState.putParcelableArrayList(KEY_BACK_STACK, ArrayList(restorable(stack, needsSession)))
        outState.putBoolean(KEY_LAUNCHED_DIRECTLY, launchedDirectly)
    }

    /** The saved stack, or null when there is none to restore (start from the intent then). */
    fun restore(savedState: Bundle?): Restored? {
        val routes = savedState
            ?.getParcelableArrayList(KEY_BACK_STACK, SettingsRoute::class.java)
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return Restored(routes.toList(), savedState.getBoolean(KEY_LAUNCHED_DIRECTLY))
    }

    data class Restored(val routes: List<SettingsRoute>, val launchedDirectly: Boolean)
}
