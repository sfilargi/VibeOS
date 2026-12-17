/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.recents

/**
 * Pure-Kotlin Recents task model, profile filtering, split-pair representation, and quick-switch
 * ordering rules. Free of `android.*` dependencies so `./vos test` verifies it on the host JVM.
 */
enum class TaskProfileKind {
    PERSONAL,
    WORK,
    PRIVATE,
}

/**
 * Immutable UI representation of one Recents card (either a fullscreen task or a split pair).
 */
data class RecentTaskEntry(
    val taskId: Int,
    val packageName: String,
    val componentName: String,
    val label: String,
    val userId: Int,
    val profileKind: TaskProfileKind = TaskProfileKind.PERSONAL,
    val lastActiveTime: Long = 0L,
    val excludedFromRecents: Boolean = false,
    val isHomeOrRecents: Boolean = false,
    val isTopRunning: Boolean = false,
    val isSplitPair: Boolean = false,
    val secondaryTaskId: Int = -1,
    val secondaryPackageName: String? = null,
    val secondaryLabel: String? = null,
) {
    /** Display title for the card header (e.g., `"Notes · Work"` or `"Notes + Mail"`). */
    val displayTitle: String
        get() {
            val base = if (isSplitPair && !secondaryLabel.isNullOrBlank()) {
                "$label + $secondaryLabel"
            } else {
                label
            }
            return when (profileKind) {
                TaskProfileKind.PERSONAL -> base
                TaskProfileKind.WORK -> "$base · Work"
                TaskProfileKind.PRIVATE -> "$base · Private"
            }
        }
}

enum class QuickSwitchDirection {
    /** Swipe right along bottom bar -> older / previously used app (higher index). */
    NEXT_OLDER,
    /** Swipe left along bottom bar -> newer app (lower index). */
    PREV_NEWER,
}

/** Pure filtering, dismissal, and quick-switch rules matching AOSP Recents semantics. */
object RecentsModelSpec {
    /**
     * Filters raw Shell recent tasks for display in Recents:
     *  - Drops Home and Recents activities (`isHomeOrRecents == true`).
     *  - Drops tasks with `FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS` unless currently top-running.
     *  - Fail-closed Private Space rule: hides `TaskProfileKind.PRIVATE` tasks whenever
     *    [privateSpaceUnlocked] is `false`.
     *  - Deduplicates by `taskId` while preserving Shell's most-recent-first recency order.
     */
    fun filterTasks(
        rawTasks: List<RecentTaskEntry>,
        privateSpaceUnlocked: Boolean,
        ownLauncherPackage: String = "org.vibeos.launcher",
    ): List<RecentTaskEntry> {
        val seen = LinkedHashSet<Int>(rawTasks.size)
        val out = ArrayList<RecentTaskEntry>(rawTasks.size)
        for (task in rawTasks) {
            if (task.taskId <= 0) continue
            if (task.isHomeOrRecents) continue
            if (task.packageName == ownLauncherPackage && !task.isSplitPair) continue
            if (task.excludedFromRecents && !task.isTopRunning) continue
            if (task.profileKind == TaskProfileKind.PRIVATE && !privateSpaceUnlocked) continue
            if (seen.add(task.taskId)) {
                out.add(task)
            }
        }
        return out
    }

    /** Returns the list after dismissing [taskId] (matches either primary or split secondary ID). */
    fun dismissTask(tasks: List<RecentTaskEntry>, taskId: Int): List<RecentTaskEntry> =
        tasks.filterNot { it.taskId == taskId || (it.isSplitPair && it.secondaryTaskId == taskId) }

    /**
     * Resolves the target task for a bottom-bar horizontal quick-switch gesture.
     *
     *  - When starting from **Home** ([currentTaskId] == -1):
     *      - [QuickSwitchDirection.NEXT_OLDER] returns index `0` (most recent app).
     *      - [QuickSwitchDirection.PREV_NEWER] returns `null`.
     *  - When starting from a **running app** ([currentTaskId] > 0):
     *      - Finds `currentTaskId` in [tasks] (index `i`, defaulting to `0` if not yet cached).
     *      - `NEXT_OLDER` returns `tasks[i + 1]`; `PREV_NEWER` returns `tasks[i - 1]`.
     */
    fun resolveQuickSwitchTarget(
        tasks: List<RecentTaskEntry>,
        currentTaskId: Int,
        direction: QuickSwitchDirection,
    ): RecentTaskEntry? {
        if (tasks.isEmpty()) return null
        if (currentTaskId <= 0) {
            return if (direction == QuickSwitchDirection.NEXT_OLDER) tasks.firstOrNull() else null
        }
        val currentIdx = tasks.indexOfFirst {
            it.taskId == currentTaskId || (it.isSplitPair && it.secondaryTaskId == currentTaskId)
        }
        val baseIdx = if (currentIdx >= 0) currentIdx else 0
        val targetIdx = when (direction) {
            QuickSwitchDirection.NEXT_OLDER -> baseIdx + 1
            QuickSwitchDirection.PREV_NEWER -> baseIdx - 1
        }
        return tasks.getOrNull(targetIdx)
    }

    /**
     * Determines whether swiping a task card vertically upward has crossed the dismissal threshold
     * (either displacement past 30% of card height or upward fling past 600 dp/s).
     */
    fun shouldDismissCard(
        dragOffsetYPx: Float,
        velocityYPxPerSec: Float,
        cardHeightPx: Float,
        density: Float,
    ): Boolean {
        val upwardDrag = -dragOffsetYPx
        val flingThreshold = 600f * density
        if (velocityYPxPerSec <= -flingThreshold && upwardDrag > 24f * density) return true
        if (velocityYPxPerSec >= flingThreshold) return false
        return cardHeightPx > 0f && upwardDrag >= cardHeightPx * 0.30f
    }
}
