// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Box
import com.vibeos.ui.components.vibeOutline
import androidx.compose.ui.unit.Dp
import com.vibeos.ui.theme.VibeTheme
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Themed app icons, the AOSP Launcher3 way (owner 2026-12-19: apps such as StavMail ship their
 * own v5 icon, and the launcher draws it).
 *
 * Reference: frameworks/libs/systemui/iconloaderlib, `mono/MonoIconThemeController.kt`
 * (`createThemedBitmap`: an app's [AdaptiveIconDrawable.getMonochrome] layer, wrapped in
 * `InsetDrawable(mono, -getExtraInsetFraction())` and rendered into an ALPHA_8 bitmap) and
 * `mono/ThemedIconDelegate.kt` (the alpha bitmap clipped to the icon shape and tinted with the
 * theme's foreground colour). Apps without a monochrome layer keep their monogram, as Launcher3
 * keeps their normal icon ([ThemedBitmap.NOT_SUPPORTED]); VibeOS never draws third-party
 * full-colour icons.
 *
 * Size: Launcher3 maps the 72 dp visible part of the 108 dp adaptive canvas onto the icon. A
 * standard 48 dp glyph (Android Studio's adaptive icon keylines; VibeOS Mail's own
 * ic_launcher_foreground) then covers 2/3 of it. VibeOS draws its line icons at [glyphSize], so
 * the themed icon's box is 1.5 x [glyphSize]: a 48 dp glyph comes out exactly as large as a
 * VibeIcons glyph in the same ring.
 */
interface ThemedIconSource {
    /** The app's monochrome icon layer, or null when the app has none (or is not installed). */
    fun monochrome(packageName: String, className: String?, user: UserHandle?): Drawable?

    /** The user for a launcher DB profile serial (`LauncherSettings.Favorites.PROFILE_ID`). */
    fun userForSerial(serial: Long): UserHandle? = null

    /** Bumped when an app's icon may have changed, so drawn icons reload. */
    val version: Int get() = 0

    object None : ThemedIconSource {
        override fun monochrome(packageName: String, className: String?, user: UserHandle?): Drawable? = null
    }
}

val LocalThemedIconSource = staticCompositionLocalOf<ThemedIconSource> { ThemedIconSource.None }

/** [ThemedIconSource] over [LauncherApps], cached per activity and user, dropped on package change. */
class LauncherAppsThemedIconSource(context: Context) : ThemedIconSource {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val densityDpi = context.resources.displayMetrics.densityDpi
    private val cache = ConcurrentHashMap<Key, Entry>()
    private var versionState by mutableIntStateOf(0)

    override val version: Int get() = versionState

    private data class Key(val packageName: String, val className: String?, val user: UserHandle)
    private class Entry(val drawable: Drawable?)

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = drop(packageName)
        override fun onPackageAdded(packageName: String, user: UserHandle) = drop(packageName)
        override fun onPackageChanged(packageName: String, user: UserHandle) = drop(packageName)
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            packageNames.forEach(::drop)
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            packageNames.forEach(::drop)
    }

    fun start() = launcherApps.registerCallback(callback)

    fun stop() = launcherApps.unregisterCallback(callback)

    private fun drop(packageName: String) {
        cache.keys.removeAll { it.packageName == packageName }
        versionState++
    }

    override fun userForSerial(serial: Long): UserHandle? = userManager.getUserForSerialNumber(serial)

    override fun monochrome(packageName: String, className: String?, user: UserHandle?): Drawable? {
        val key = Key(packageName, className, user ?: Process.myUserHandle())
        return cache.getOrPut(key) { Entry(load(key)) }.drawable?.constantState?.newDrawable()?.mutate()
    }

    private fun load(key: Key): Drawable? {
        val info: LauncherActivityInfo? = try {
            if (key.className != null) {
                launcherApps.resolveActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(ComponentName(key.packageName, key.className)),
                    key.user,
                )
            } else {
                launcherApps.getActivityList(key.packageName, key.user).firstOrNull()
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot read the icon of ${key.packageName} for ${key.user}", e)
            null
        }
        return (info?.getIcon(densityDpi) as? AdaptiveIconDrawable)?.monochrome
    }

    private companion object {
        const val TAG = "LauncherThemedIcons"
    }
}

/**
 * Launcher3's `MonoIconThemeController.createThemedBitmap` + `toAlphaBitmap`: the monochrome
 * layer, outset by [AdaptiveIconDrawable.getExtraInsetFraction], as an ALPHA_8 bitmap of [sizePx].
 */
fun monochromeAlphaBitmap(mono: Drawable, sizePx: Int): Bitmap {
    val result = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ALPHA_8)
    val inset = InsetDrawable(mono, -AdaptiveIconDrawable.getExtraInsetFraction())
    inset.setBounds(0, 0, sizePx, sizePx)
    inset.draw(Canvas(result))
    return result
}

/**
 * The app's themed (monochrome) icon for a v5 ring whose line icons are [glyphSize], or null when
 * the app ships none; callers then draw the monogram as before. Known VibeOS apps keep their
 * VibeIcons glyph: callers ask only where they drew the monogram.
 */
@Composable
fun rememberThemedIcon(
    packageName: String,
    className: String?,
    user: UserHandle?,
    glyphSize: Dp,
): ImageBitmap? {
    val source = LocalThemedIconSource.current
    val version = source.version
    val sizePx = with(LocalDensity.current) { (glyphSize * THEMED_BOX_SCALE).toPx().roundToInt() }.coerceAtLeast(1)
    return remember(source, version, packageName, className, user, sizePx) {
        source.monochrome(packageName, className, user)?.let { monochromeAlphaBitmap(it, sizePx).asImageBitmap() }
    }
}

/** [rememberThemedIcon] for a launcher DB item, whose user is stored as a profile serial. */
@Composable
fun rememberThemedIconForSerial(
    packageName: String,
    className: String?,
    userSerial: Long,
    glyphSize: Dp,
): ImageBitmap? {
    val source = LocalThemedIconSource.current
    val user = remember(source, userSerial) { source.userForSerial(userSerial) }
    return rememberThemedIcon(packageName, className, user, glyphSize)
}

/** Draws a [rememberThemedIcon] bitmap: clipped to a circle, tinted like a VibeIcon. */
@Composable
fun ThemedIcon(bitmap: ImageBitmap, glyphSize: Dp, packageName: String) {
    Image(
        bitmap = bitmap,
        contentDescription = null,
        colorFilter = ColorFilter.tint(VibeTheme.colors.content),
        modifier = Modifier
            .size(glyphSize * THEMED_BOX_SCALE)
            .clip(CircleShape)
            .testTag("themed-icon-$packageName"),
    )
}

/** [com.vibeos.ui.components.IconBadge] for a themed icon. */
@Composable
fun ThemedIconBadge(
    bitmap: ImageBitmap,
    packageName: String,
    size: Dp = 44.dp,
    iconSize: Dp = 18.dp,
) {
    Box(Modifier.size(size).vibeOutline(CircleShape), contentAlignment = Alignment.Center) {
        ThemedIcon(bitmap, iconSize, packageName)
    }
}

/** Launcher3 shows the 72 dp of 108 dp; a 48 dp glyph then matches a VibeIcons glyph (see top). */
private const val THEMED_BOX_SCALE = 1.5f
