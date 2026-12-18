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
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.delay
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Standalone VibeOS v5 Notes activity (`org.vibeos.notes/.NotesActivity`).
 * Handles normal launch (`ACTION_MAIN`) and plain-text sharing (`ACTION_SEND`, `text/plain`).
 */
class NotesActivity : ComponentActivity() {

    lateinit var repository: NotesRepository
        private set

    private val ioExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var route by mutableStateOf<NotesRoute>(NotesRoute.List)
    private var isLoaded by mutableStateOf(false)
    private var pendingEditorFlush: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        repository = NotesRepository(this, preload = false)
        if (savedInstanceState != null) {
            route = restoreRoute(savedInstanceState)
        } else {
            handleIncomingIntent(intent)
        }

        setContent {
            val activeNotes by repository.activeNotes.collectAsState()
            val deletedNotes by repository.deletedNotes.collectAsState()
            var nowMillis by rememberNowMillis()

            VibeTheme {
                NotesApp(
                    activeNotes = activeNotes,
                    deletedNotes = deletedNotes,
                    route = route,
                    nowMillis = nowMillis,
                    isLoaded = isLoaded,
                    onRouteChange = { next ->
                        nowMillis = System.currentTimeMillis()
                        route = next
                    },
                    onCreateNote = { text, onCreated ->
                        ioExecutor.execute {
                            val created = repository.createNote(text)
                            runOnUiThread {
                                if (!isFinishing && !isDestroyed) {
                                    onCreated(created.id)
                                }
                            }
                        }
                    },
                    onUpdateNote = { id, text ->
                        ioExecutor.execute { repository.updateNote(id, text) }
                    },
                    onSoftDelete = { id ->
                        ioExecutor.execute { repository.softDelete(id) }
                    },
                    onPutBack = { id ->
                        ioExecutor.execute { repository.putBack(id) }
                    },
                    onEraseAllDeleted = {
                        ioExecutor.execute { repository.eraseAllDeleted() }
                    },
                    onShareNote = { text ->
                        sharePlainText(text)
                    },
                    onRegisterEditorFlush = { flush -> pendingEditorFlush = flush },
                    onCloseApp = { finish() },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        ioExecutor.execute {
            repository.refresh()
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    isLoaded = true
                }
            }
        }
    }

    override fun onStop() {
        pendingEditorFlush?.invoke()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingEditorFlush?.invoke()
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        when (val current = route) {
            NotesRoute.List -> outState.putString(KEY_ROUTE_KIND, ROUTE_LIST)
            NotesRoute.Search -> outState.putString(KEY_ROUTE_KIND, ROUTE_SEARCH)
            is NotesRoute.Editor -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_EDITOR)
                outState.putLong(KEY_ROUTE_NOTE_ID, current.noteId)
            }
            NotesRoute.DeletedList -> outState.putString(KEY_ROUTE_KIND, ROUTE_DELETED_LIST)
            is NotesRoute.DeletedDetail -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_DELETED_DETAIL)
                outState.putLong(KEY_ROUTE_NOTE_ID, current.noteId)
            }
            NotesRoute.EraseConfirm -> outState.putString(KEY_ROUTE_KIND, ROUTE_ERASE_CONFIRM)
        }
    }

    override fun onDestroy() {
        pendingEditorFlush?.invoke()
        if (::repository.isInitialized) {
            ioExecutor.execute { repository.close() }
        }
        ioExecutor.shutdown()
        super.onDestroy()
    }

    fun awaitPendingIoForTest() {
        val future = ioExecutor.submit { }
        future.get(5, TimeUnit.SECONDS)
    }

    private fun sharePlainText(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val (title, _) = Note.splitTitleAndBody(clean)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            if (title.isNotBlank()) {
                putExtra(Intent.EXTRA_SUBJECT, title.trim())
            }
            putExtra(Intent.EXTRA_TEXT, clean)
        }
        startActivity(Intent.createChooser(sendIntent, "Share note"))
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val mime = intent.type
        if (mime != null && !mime.startsWith("text/")) return
        val combined = SharedTextParser.combine(
            subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT),
            text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT),
        ) ?: return
        ioExecutor.execute {
            val created = repository.createNote(initialText = combined)
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    isLoaded = true
                    route = NotesRoute.Editor(noteId = created.id, autoFocus = false)
                }
            }
        }
    }

    private fun restoreRoute(state: Bundle): NotesRoute = when (state.getString(KEY_ROUTE_KIND)) {
        ROUTE_SEARCH -> NotesRoute.Search
        ROUTE_EDITOR -> {
            val id = state.getLong(KEY_ROUTE_NOTE_ID, Note.UNSAVED_ID)
            NotesRoute.Editor(noteId = id, autoFocus = false)
        }
        ROUTE_DELETED_LIST -> NotesRoute.DeletedList
        ROUTE_DELETED_DETAIL -> {
            val id = state.getLong(KEY_ROUTE_NOTE_ID, Note.UNSAVED_ID)
            if (id != Note.UNSAVED_ID) NotesRoute.DeletedDetail(id) else NotesRoute.DeletedList
        }
        ROUTE_ERASE_CONFIRM -> NotesRoute.EraseConfirm
        else -> NotesRoute.List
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

    companion object {
        private const val KEY_ROUTE_KIND = "notes_route_kind"
        private const val KEY_ROUTE_NOTE_ID = "notes_route_note_id"
        private const val ROUTE_LIST = "list"
        private const val ROUTE_SEARCH = "search"
        private const val ROUTE_EDITOR = "editor"
        private const val ROUTE_DELETED_LIST = "deleted_list"
        private const val ROUTE_DELETED_DETAIL = "deleted_detail"
        private const val ROUTE_ERASE_CONFIRM = "erase_confirm"
    }
}
