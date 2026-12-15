/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import android.content.Context
import android.os.Bundle
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * Self-contained [LifecycleOwner], [ViewModelStoreOwner], and [SavedStateRegistryOwner] for
 * hosting [ComposeView] inside non-Activity windows (such as `InputMethodService` in `RamsKeyboard`
 * and SystemUI overlays like `RamsControlsSheet`, `RamsVolumeDialog`, and `RamsPowerMenu`).
 *
 * Typical host sequence:
 *  1. Call [onCreate] once when the service or window controller initializes.
 *  2. Call [attachTo] on the window's decorView (and/or use [createComposeView]).
 *  3. Call [onResume] when shown, [onPause] / [onStop] when hidden, and [onDestroy] on teardown.
 */
class ComposeViewOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()
    private var restored = false

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun onCreate(savedState: Bundle? = null) {
        if (!restored) {
            savedStateController.performAttach()
            savedStateController.performRestore(savedState)
            restored = true
        }
        if (lifecycleRegistry.currentState == Lifecycle.State.INITIALIZED) {
            lifecycleRegistry.currentState = Lifecycle.State.CREATED
        }
    }

    fun onStart() {
        ensureCreated()
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
            lifecycleRegistry.currentState = Lifecycle.State.STARTED
        }
    }

    fun onResume() {
        ensureCreated()
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        }
    }

    fun onPause() {
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            lifecycleRegistry.currentState = Lifecycle.State.STARTED
        }
    }

    fun onStop() {
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            lifecycleRegistry.currentState = Lifecycle.State.CREATED
        }
    }

    fun onDestroy() {
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
            if (!restored) onCreate()
            lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        }
        store.clear()
    }

    /** Attaches all three Compose ViewTree owners to [view] (e.g. a window's decorView). */
    fun attachTo(view: View) {
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
    }

    /** Detaches ViewTree owners from [view] during teardown to avoid leaking the host. */
    fun detachFrom(view: View) {
        view.setViewTreeLifecycleOwner(null)
        view.setViewTreeViewModelStoreOwner(null)
        view.setViewTreeSavedStateRegistryOwner(null)
    }

    /** Creates a [ComposeView] wired to this owner with [strategy] and [content]. */
    fun createComposeView(
        context: Context,
        strategy: ViewCompositionStrategy = ViewCompositionStrategy.DisposeOnDetachedFromWindow,
        content: @Composable () -> Unit,
    ): ComposeView {
        ensureCreated()
        return ComposeView(context).apply {
            attachTo(this)
            setViewCompositionStrategy(strategy)
            setContent(content)
        }
    }

    private fun ensureCreated() {
        if (!restored) onCreate()
    }
}
