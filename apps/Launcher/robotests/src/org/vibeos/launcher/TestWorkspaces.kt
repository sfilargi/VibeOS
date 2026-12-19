/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import org.vibeos.launcher.workspace.WorkspaceGridEngine
import org.vibeos.launcher.workspace.WorkspaceState

/** Workspace fixtures for tests that need app icons on a home page. */
object TestWorkspaces {
    /** Apps a user might place on page 0, in order, from All apps. */
    private val PAGE_LABELS = listOf(
        "Mail", "Contacts", "Photos", "Listen", "Calendar", "Calculator", "Notes", "Clock", "Files",
    )

    /**
     * The first-run default (dock only) plus the [PAGE_LABELS] apps present in [apps], added to
     * page 0 with [WorkspaceGridEngine.addApp] as a drag from All apps would.
     */
    fun withPageApps(apps: List<AppEntrySpec>): WorkspaceState {
        var state = WorkspaceGridEngine.seedDefaultWorkspace(apps)
        for (label in PAGE_LABELS) {
            val app = apps.firstOrNull { it.label == label } ?: continue
            state = WorkspaceGridEngine.addApp(state, app)
        }
        return state
    }
}
