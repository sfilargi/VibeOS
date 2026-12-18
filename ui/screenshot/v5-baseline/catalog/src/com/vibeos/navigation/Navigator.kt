/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.vibeos.navigation

/** Screen navigation interface ported from the v5 handover for baseline rendering. */
interface Navigator {
    fun go(to: Route)
    fun back(to: Route)
    fun switchTo(to: Route)
}

/** No-op navigator for headless baseline captures and previews. */
object PreviewNavigator : Navigator {
    override fun go(to: Route) = Unit
    override fun back(to: Route) = Unit
    override fun switchTo(to: Route) = Unit
}
