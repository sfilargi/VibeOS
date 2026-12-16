/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.notes

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * Standalone RamsOS Notes activity (`org.vibeos.notes/.NotesActivity`).
 * Handles normal launch (`ACTION_MAIN`) and plain-text sharing (`ACTION_SEND`, `text/plain`).
 */
class NotesActivity : ComponentActivity() {

    lateinit var repository: NotesRepository
        private set

    private var route by mutableStateOf<NotesRoute>(NotesRoute.List)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        repository = NotesRepository(this)
        handleIncomingIntent(intent)

        setContent {
            val activeNotes by repository.activeNotes.collectAsState()
            val deletedNotes by repository.deletedNotes.collectAsState()
            var nowMillis by rememberNowMillis()

            NotesApp(
                activeNotes = activeNotes,
                deletedNotes = deletedNotes,
                route = route,
                nowMillis = nowMillis,
                onRouteChange = { next ->
                    nowMillis = System.currentTimeMillis()
                    route = next
                },
                onCreateNote = { repository.createNote() },
                onUpdateNote = { id, text -> repository.updateNote(id, text) },
                onDiscardIfEmpty = { id -> repository.discardIfEmpty(id) },
                onSoftDelete = { id -> repository.softDelete(id) },
                onPutBack = { id -> repository.putBack(id) },
                onEraseAllDeleted = { repository.eraseAllDeleted() },
                onCloseApp = { finish() },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        repository.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onDestroy() {
        val current = route
        if (current is NotesRoute.Editor && ::repository.isInitialized) {
            repository.discardIfEmpty(current.noteId)
        }
        if (::repository.isInitialized) {
            repository.close()
        }
        super.onDestroy()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val mime = intent.type
        if (mime != null && !mime.startsWith("text/")) return
        val combined = SharedTextParser.combine(
            subject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
            text = intent.getStringExtra(Intent.EXTRA_TEXT),
        ) ?: return
        val created = repository.createNote(initialText = combined)
        route = NotesRoute.Editor(noteId = created.id, autoFocus = false)
    }

    @androidx.compose.runtime.Composable
    private fun rememberNowMillis() = androidx.compose.runtime.remember {
        mutableLongStateOf(System.currentTimeMillis())
    }.also { state ->
        LaunchedEffect(Unit) {
            while (true) {
                delay(30_000L)
                state.longValue = System.currentTimeMillis()
            }
        }
    }
}
