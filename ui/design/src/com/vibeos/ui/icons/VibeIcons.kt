package com.vibeos.ui.icons

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// GENERATED from design/mockups/*.dc.html by tools/condense.py + tools/genicons.py. Do not edit by hand.
// Every icon is a 24x24 line drawing (round caps and joins). Paths are drawn in one colour;
// the colour comes from the tint at the call site (see VibeIcon).

/** Builder scope for one icon: add stroked, filled, or stroked-and-filled paths. */
class LucideIconScope internal constructor(
    private val builder: ImageVector.Builder,
    private val strokeWidth: Float,
) {
    private val ink = SolidColor(Color.Black)

    fun stroke(pathData: String) = add(pathData, filled = false, stroked = true)
    fun fill(pathData: String) = add(pathData, filled = true, stroked = false)
    fun both(pathData: String) = add(pathData, filled = true, stroked = true)

    private fun add(pathData: String, filled: Boolean, stroked: Boolean) {
        builder.addPath(
            pathData = addPathNodes(pathData),
            fill = if (filled) ink else null,
            stroke = if (stroked) ink else null,
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
}

internal fun lucideIcon(name: String, strokeWidth: Float, content: LucideIconScope.() -> Unit): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
    LucideIconScope(builder, strokeWidth).content()
    return builder.build()
}

object VibeIcons {
    /** Mockup icon I1. */
    val ArrowLeft: ImageVector by lazy {
        lucideIcon("ArrowLeft", strokeWidth = 1.5f) {
            stroke("M19 12H5")
            stroke("m12 19-7-7 7-7")
        }
    }

    /** Mockup icon I2. */
    val MoreVertical: ImageVector by lazy {
        lucideIcon("MoreVertical", strokeWidth = 1.5f) {
            stroke("M11 5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z")
            stroke("M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z")
            stroke("M11 19a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z")
        }
    }

    /** Mockup icon I3. */
    val Plus: ImageVector by lazy {
        lucideIcon("Plus", strokeWidth = 1.5f) {
            stroke("M5 12h14")
            stroke("M12 5v14")
        }
    }

    /** Mockup icon I4. */
    val Pen: ImageVector by lazy {
        lucideIcon("Pen", strokeWidth = 1.5f) {
            stroke("M12 20h9")
            stroke("M16.5 3.5a2.12 2.12 0 0 1 3 3L7 19l-4 1 1-4Z")
        }
    }

    /** Mockup icon I5. */
    val Trash: ImageVector by lazy {
        lucideIcon("Trash", strokeWidth = 1.5f) {
            stroke("M3 6h18")
            stroke("M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6")
            stroke("M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2")
        }
    }

    /** Mockup icon I6. */
    val Video: ImageVector by lazy {
        lucideIcon("Video", strokeWidth = 1.5f) {
            stroke("M4 6h10a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2Z")
            stroke("m16 13 5.22 3.48a.5.5 0 0 0 .78-.42V7.87a.5.5 0 0 0-.75-.43L16 10.5")
        }
    }

    /** Mockup icon I7. */
    val MapPin: ImageVector by lazy {
        lucideIcon("MapPin", strokeWidth = 1.5f) {
            stroke("M20 10c0 4.99-5.54 10.19-7.4 11.8a1 1 0 0 1-1.2 0C9.54 20.19 4 14.99 4 10a8 8 0 0 1 16 0")
            stroke("M9 10a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z")
        }
    }

    /** Mockup icon I8. */
    val Bell: ImageVector by lazy {
        lucideIcon("Bell", strokeWidth = 1.5f) {
            stroke("M10.27 21a2 2 0 0 0 3.46 0")
            stroke("M3.26 15.33A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.67C19.41 13.96 18 12.5 18 8A6 6 0 0 0 6 8c0 4.5-1.41 5.96-2.74 7.33")
        }
    }

    /** Mockup icon I9. */
    val Calendar: ImageVector by lazy {
        lucideIcon("Calendar", strokeWidth = 1.5f) {
            stroke("M5 4h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2Z")
            stroke("M16 2v4")
            stroke("M8 2v4")
            stroke("M3 10h18")
        }
    }

    /** Mockup icon I10. */
    val Close: ImageVector by lazy {
        lucideIcon("Close", strokeWidth = 1.5f) {
            stroke("M18 6 6 18")
            stroke("m6 6 12 12")
        }
    }

    /** Mockup icon I11. */
    val Clock: ImageVector by lazy {
        lucideIcon("Clock", strokeWidth = 1.5f) {
            stroke("M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0Z")
            stroke("M12 6v6l4 2")
        }
    }

    /** Mockup icon I12. */
    val Globe: ImageVector by lazy {
        lucideIcon("Globe", strokeWidth = 1.5f) {
            stroke("M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0Z")
            stroke("M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20")
            stroke("M2 12h20")
        }
    }

    /** Mockup icon I13. */
    val Refresh: ImageVector by lazy {
        lucideIcon("Refresh", strokeWidth = 1.5f) {
            stroke("M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8")
            stroke("M21 3v5h-5")
            stroke("M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16")
            stroke("M8 16H3v5")
        }
    }

    /** Mockup icon I14. */
    val Users: ImageVector by lazy {
        lucideIcon("Users", strokeWidth = 1.5f) {
            stroke("M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2")
            stroke("M22 21v-2a4 4 0 0 0-3-3.87")
            stroke("M16 3.13a4 4 0 0 1 0 7.75")
            stroke("M5 7a4 4 0 1 0 8 0a4 4 0 1 0 -8 0Z")
        }
    }

    /** Mockup icon I15. */
    val Eye: ImageVector by lazy {
        lucideIcon("Eye", strokeWidth = 1.5f) {
            stroke("M2.06 12.35a1 1 0 0 1 0-.7 10.75 10.75 0 0 1 19.88 0 1 1 0 0 1 0 .7 10.75 10.75 0 0 1-19.88 0")
            stroke("M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z")
        }
    }

    /** Mockup icon I16. */
    val File: ImageVector by lazy {
        lucideIcon("File", strokeWidth = 1.5f) {
            stroke("M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z")
            stroke("M14 2v4a2 2 0 0 0 2 2h4")
        }
    }

    /** Mockup icon I17. */
    val Archive: ImageVector by lazy {
        lucideIcon("Archive", strokeWidth = 1.5f) {
            stroke("M3 3h18a1 1 0 0 1 1 1v3a1 1 0 0 1 -1 1h-18a1 1 0 0 1 -1 -1v-3a1 1 0 0 1 1 -1Z")
            stroke("M4 8v11a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8")
            stroke("M10 12h4")
        }
    }

    /** Mockup icon I18. */
    val MessageText: ImageVector by lazy {
        lucideIcon("MessageText", strokeWidth = 1.5f) {
            stroke("M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z")
            stroke("M8 9h8")
            stroke("M8 13h5")
        }
    }

    /** Mockup icon I19. */
    val Search: ImageVector by lazy {
        lucideIcon("Search", strokeWidth = 1.5f) {
            stroke("M3 11a8 8 0 1 0 16 0a8 8 0 1 0 -16 0Z")
            stroke("m21 21-4.3-4.3")
        }
    }

    /** Mockup icon I20. */
    val Vibrate: ImageVector by lazy {
        lucideIcon("Vibrate", strokeWidth = 1.5f) {
            stroke("M8 4h8a1 1 0 0 1 1 1v14a1 1 0 0 1 -1 1h-8a1 1 0 0 1 -1 -1v-14a1 1 0 0 1 1 -1Z")
            stroke("m2 8 2 2-2 2 2 2-2 2")
            stroke("m22 8-2 2 2 2-2 2 2 2")
        }
    }

    /** Mockup icon I21. */
    val Moon: ImageVector by lazy {
        lucideIcon("Moon", strokeWidth = 1.5f) {
            stroke("M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z")
        }
    }

    /** Mockup icon I22. */
    val Sun: ImageVector by lazy {
        lucideIcon("Sun", strokeWidth = 1.5f) {
            stroke("M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0Z")
            stroke("M12 2v2")
            stroke("M12 20v2")
            stroke("m4.93 4.93 1.41 1.41")
            stroke("m17.66 17.66 1.41 1.41")
            stroke("M2 12h2")
            stroke("M20 12h2")
            stroke("m6.34 17.66-1.41 1.41")
            stroke("m19.07 4.93-1.41 1.41")
        }
    }

    /** Mockup icon I23. */
    val Music: ImageVector by lazy {
        lucideIcon("Music", strokeWidth = 1.5f) {
            stroke("M9 18V5l12-2v13")
            stroke("M3 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z")
            stroke("M15 16a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z")
        }
    }

    /** Mockup icon I24. */
    val Hourglass: ImageVector by lazy {
        lucideIcon("Hourglass", strokeWidth = 1.5f) {
            stroke("M5 22h14")
            stroke("M5 2h14")
            stroke("M17 22v-4.17a2 2 0 0 0-.59-1.42L12 12l-4.41 4.41A2 2 0 0 0 7 17.83V22")
            stroke("M7 2v4.17a2 2 0 0 0 .59 1.42L12 12l4.41-4.41A2 2 0 0 0 17 6.17V2")
        }
    }

    /** Mockup icon I25. */
    val AlarmClock: ImageVector by lazy {
        lucideIcon("AlarmClock", strokeWidth = 1.5f) {
            stroke("M4 13a8 8 0 1 0 16 0a8 8 0 1 0 -16 0Z")
            stroke("M12 9v4l2 2")
            stroke("M5 3 2 6")
            stroke("m22 6-3-3")
        }
    }

    /** Mockup icon I26. */
    val Play: ImageVector by lazy {
        lucideIcon("Play", strokeWidth = 1.5f) {
            stroke("M7 4.5v15l12.5-7.5z")
        }
    }

    /** Mockup icon I27. */
    val Pause: ImageVector by lazy {
        lucideIcon("Pause", strokeWidth = 1.5f) {
            stroke("M7 4h2a1 1 0 0 1 1 1v14a1 1 0 0 1 -1 1h-2a1 1 0 0 1 -1 -1v-14a1 1 0 0 1 1 -1Z")
            stroke("M15 4h2a1 1 0 0 1 1 1v14a1 1 0 0 1 -1 1h-2a1 1 0 0 1 -1 -1v-14a1 1 0 0 1 1 -1Z")
        }
    }

    /** Mockup icon I28. */
    val Backspace: ImageVector by lazy {
        lucideIcon("Backspace", strokeWidth = 1.5f) {
            stroke("M21 5H9l-7 7 7 7h12a1 1 0 0 0 1-1V6a1 1 0 0 0-1-1z")
            stroke("m18 9-6 6")
            stroke("m12 9 6 6")
        }
    }

    /** Mockup icon I29. */
    val Phone: ImageVector by lazy {
        lucideIcon("Phone", strokeWidth = 1.5f) {
            stroke("M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z")
        }
    }

    /** Mockup icon I30. */
    val Message: ImageVector by lazy {
        lucideIcon("Message", strokeWidth = 1.5f) {
            stroke("M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z")
        }
    }

    /** Mockup icon I31. */
    val Grid: ImageVector by lazy {
        lucideIcon("Grid", strokeWidth = 1.5f) {
            stroke("M4 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1Z")
            stroke("M15 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1Z")
            stroke("M15 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1Z")
            stroke("M4 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1Z")
        }
    }

    /** Mockup icon I32. */
    val Image: ImageVector by lazy {
        lucideIcon("Image", strokeWidth = 1.5f) {
            stroke("M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2Z")
            stroke("M7 9a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z")
            stroke("m21 15-3.09-3.09a2 2 0 0 0-2.82 0L6 21")
        }
    }

    /** Mockup icon I33. */
    val Download: ImageVector by lazy {
        lucideIcon("Download", strokeWidth = 1.5f) {
            stroke("M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4")
            stroke("m7 10 5 5 5-5")
            stroke("M12 15V3")
        }
    }

    /** Mockup icon I34. */
    val CloudSun: ImageVector by lazy {
        lucideIcon("CloudSun", strokeWidth = 1.5f) {
            stroke("M12 2v2")
            stroke("m4.93 4.93 1.41 1.41")
            stroke("M20 12h2")
            stroke("m19.07 4.93-1.41 1.41")
            stroke("M15.95 12.65a4 4 0 0 0-5.93-4.13")
            stroke("M13 22H7a5 5 0 1 1 4.9-6H13a3 3 0 0 1 0 6Z")
        }
    }

    /** Mockup icon I35. */
    val PhoneMissed: ImageVector by lazy {
        lucideIcon("PhoneMissed", strokeWidth = 1.5f) {
            stroke("m16 2 6 6")
            stroke("m22 2-6 6")
            stroke("M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z")
        }
    }

    /** Mockup icon I36. */
    val Flashlight: ImageVector by lazy {
        lucideIcon("Flashlight", strokeWidth = 1.5f) {
            stroke("M18 6c0 2-2 2-2 4v10a2 2 0 0 1-2 2h-4a2 2 0 0 1-2-2V10c0-2-2-2-2-4V2h12z")
            stroke("M6 6h12")
            stroke("M12 12v.01")
        }
    }

    /** Mockup icon I37. */
    val Camera: ImageVector by lazy {
        lucideIcon("Camera", strokeWidth = 1.5f) {
            stroke("M14.5 4h-5L7 7H4a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V9a2 2 0 0 0-2-2h-3l-2.5-3z")
            stroke("M8.5 13a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0Z")
        }
    }

    /** Mockup icon I38. */
    val Mail: ImageVector by lazy {
        lucideIcon("Mail", strokeWidth = 1.5f) {
            stroke("M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-16a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2Z")
            stroke("m22 7-8.97 5.7a1.94 1.94 0 0 1-2.06 0L2 7")
        }
    }

    /** Mockup icon I39. */
    val User: ImageVector by lazy {
        lucideIcon("User", strokeWidth = 1.5f) {
            stroke("M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2")
            stroke("M8 7a4 4 0 1 0 8 0a4 4 0 1 0 -8 0Z")
        }
    }

    /** Mockup icon I40. */
    val Tv: ImageVector by lazy {
        lucideIcon("Tv", strokeWidth = 1.5f) {
            stroke("M4 7h16a2 2 0 0 1 2 2v11a2 2 0 0 1 -2 2h-16a2 2 0 0 1 -2 -2v-11a2 2 0 0 1 2 -2Z")
            stroke("m17 2-5 5-5-5")
        }
    }

    /** Mockup icon I41. */
    val Headphones: ImageVector by lazy {
        lucideIcon("Headphones", strokeWidth = 1.5f) {
            stroke("M3 14h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a9 9 0 0 1 18 0v7a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3")
        }
    }

    /** Mockup icon I42. */
    val Calculator: ImageVector by lazy {
        lucideIcon("Calculator", strokeWidth = 1.5f) {
            stroke("M6 2h12a2 2 0 0 1 2 2v16a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-16a2 2 0 0 1 2 -2Z")
            stroke("M8 6h8")
            stroke("M16 14v4")
            stroke("M16 10h.01")
            stroke("M12 10h.01")
            stroke("M8 10h.01")
            stroke("M12 14h.01")
            stroke("M8 14h.01")
            stroke("M12 18h.01")
            stroke("M8 18h.01")
        }
    }

    /** Mockup icon I43. */
    val Sliders: ImageVector by lazy {
        lucideIcon("Sliders", strokeWidth = 1.5f) {
            stroke("M21 4h-7")
            stroke("M10 4H3")
            stroke("M21 12h-9")
            stroke("M8 12H3")
            stroke("M21 20h-5")
            stroke("M12 20H3")
            stroke("M14 2v4")
            stroke("M8 10v4")
            stroke("M16 18v4")
        }
    }

    /** Mockup icon I44. */
    val Folder: ImageVector by lazy {
        lucideIcon("Folder", strokeWidth = 1.5f) {
            stroke("M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z")
        }
    }

    /** Mockup icon I45. */
    val Battery: ImageVector by lazy {
        lucideIcon("Battery", strokeWidth = 1.5f) {
            stroke("M4 6h12a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2Z")
            stroke("M22 14v-4")
        }
    }

    /** Mockup icon I46. */
    val Wifi: ImageVector by lazy {
        lucideIcon("Wifi", strokeWidth = 1.5f) {
            stroke("M12 20h.01")
            stroke("M2 8.82a15 15 0 0 1 20 0")
            stroke("M5 12.86a10 10 0 0 1 14 0")
            stroke("M8.5 16.43a5 5 0 0 1 7 0")
        }
    }

    /** Mockup icon I47. */
    val Shift: ImageVector by lazy {
        lucideIcon("Shift", strokeWidth = 1.5f) {
            stroke("M9 18v-6H5l7-7 7 7h-4v6H9z")
        }
    }

    /** Mockup icon I48. */
    val Enter: ImageVector by lazy {
        lucideIcon("Enter", strokeWidth = 1.5f) {
            stroke("M20 4v7a4 4 0 0 1-4 4H4")
            stroke("m9 10-5 5 5 5")
        }
    }

    /** Mockup icon I49. */
    val Send: ImageVector by lazy {
        lucideIcon("Send", strokeWidth = 1.5f) {
            stroke("M14.54 21.69a.5.5 0 0 0 .94-.03l6.5-19a.5.5 0 0 0-.64-.63l-19 6.5a.5.5 0 0 0-.02.93l7.93 3.18a2 2 0 0 1 1.11 1.11z")
            stroke("m21.85 2.15-10.94 10.94")
        }
    }

    /** Mockup icon I50. */
    val Star: ImageVector by lazy {
        lucideIcon("Star", strokeWidth = 1.5f) {
            stroke("M11.53 2.3a.53.53 0 0 1 .95 0l2.31 4.68a2.12 2.12 0 0 0 1.6 1.16l5.16.76a.53.53 0 0 1 .3.9l-3.74 3.64a2.12 2.12 0 0 0-.61 1.88l.88 5.14a.53.53 0 0 1-.77.56l-4.62-2.43a2.12 2.12 0 0 0-1.97 0L6.4 21.01a.53.53 0 0 1-.77-.56l.88-5.14a2.12 2.12 0 0 0-.61-1.88L2.16 9.8a.53.53 0 0 1 .29-.91l5.17-.75a2.12 2.12 0 0 0 1.6-1.16z")
        }
    }

    /** Mockup icon I51. */
    val LockOpen: ImageVector by lazy {
        lucideIcon("LockOpen", strokeWidth = 1.5f) {
            stroke("M6.5 11h11a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1 -2.5 2.5h-11a2.5 2.5 0 0 1 -2.5 -2.5v-5a2.5 2.5 0 0 1 2.5 -2.5Z")
            stroke("M8 11V7.5a4 4 0 0 1 7.75-1.4")
            stroke("M12 15v2")
        }
    }

    /** Mockup icon I52. */
    val ArrowUp: ImageVector by lazy {
        lucideIcon("ArrowUp", strokeWidth = 1.5f) {
            stroke("M12 19V5")
            stroke("m5 12 7-7 7 7")
        }
    }

    /** Mockup icon I53. */
    val Smile: ImageVector by lazy {
        lucideIcon("Smile", strokeWidth = 1.5f) {
            stroke("M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0Z")
            stroke("M8 14s1.5 2 4 2 4-2 4-2")
            stroke("M9 9h.01")
            stroke("M15 9h.01")
        }
    }

    /** Mockup icon I54. */
    val Mic: ImageVector by lazy {
        lucideIcon("Mic", strokeWidth = 1.5f) {
            stroke("M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z")
            stroke("M19 10v2a7 7 0 0 1-14 0v-2")
            stroke("M12 19v3")
        }
    }

    /** Mockup icon I55. */
    val Shield: ImageVector by lazy {
        lucideIcon("Shield", strokeWidth = 1.5f) {
            stroke("M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z")
        }
    }

    /** Mockup icon I56. */
    val Ban: ImageVector by lazy {
        lucideIcon("Ban", strokeWidth = 1.5f) {
            stroke("M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0Z")
            stroke("m4.9 4.9 14.2 14.2")
        }
    }

    /** Mockup icon I57. */
    val Info: ImageVector by lazy {
        lucideIcon("Info", strokeWidth = 1.5f) {
            stroke("M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0Z")
            stroke("M12 16v-4")
            stroke("M12 8h.01")
        }
    }

    /** Mockup icon I58. */
    val Tag: ImageVector by lazy {
        lucideIcon("Tag", strokeWidth = 1.5f) {
            stroke("M12.59 2.59A2 2 0 0 0 11.17 2H4a2 2 0 0 0-2 2v7.17a2 2 0 0 0 .59 1.42l8.7 8.7a2.43 2.43 0 0 0 3.42 0l6.58-6.58a2.43 2.43 0 0 0 0-3.42z")
            stroke("M7 7.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z")
        }
    }

    /** Mockup icon I59. */
    val Palette: ImageVector by lazy {
        lucideIcon("Palette", strokeWidth = 1.5f) {
            stroke("M13 6.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z")
            stroke("M17 10.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z")
            stroke("M8 7.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z")
            stroke("M6 12.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z")
            stroke("M12 2C6.5 2 2 6.5 2 12s4.5 10 10 10c.93 0 1.65-.75 1.65-1.69 0-.44-.18-.84-.44-1.13-.29-.29-.44-.65-.44-1.12a1.64 1.64 0 0 1 1.67-1.67h2c3.05 0 5.55-2.5 5.55-5.55C21.97 6.01 17.46 2 11.98 2z")
        }
    }

    /** Mockup icon I60. */
    val Link: ImageVector by lazy {
        lucideIcon("Link", strokeWidth = 1.5f) {
            stroke("M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71")
            stroke("M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71")
        }
    }

    /** Mockup icon I61. */
    val Volume: ImageVector by lazy {
        lucideIcon("Volume", strokeWidth = 1.5f) {
            stroke("M11 4.7a.7.7 0 0 0-1.2-.5L6.4 7.6A1.4 1.4 0 0 1 5.4 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.4a1.4 1.4 0 0 1 1 .4l3.4 3.4a.7.7 0 0 0 1.2-.5z")
            stroke("M16 9a5 5 0 0 1 0 6")
            stroke("M19.36 18.36a9 9 0 0 0 0-12.73")
        }
    }

    /** Mockup icon I62. */
    val Gear: ImageVector by lazy {
        lucideIcon("Gear", strokeWidth = 1.5f) {
            stroke("M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z")
            stroke("M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z")
        }
    }

    /** Mockup icon I63. */
    val ChevronLeft: ImageVector by lazy {
        lucideIcon("ChevronLeft", strokeWidth = 1.5f) {
            stroke("m15 18-6-6 6-6")
        }
    }

    /** Mockup icon I64. */
    val Share: ImageVector by lazy {
        lucideIcon("Share", strokeWidth = 1.5f) {
            stroke("M15 5a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z")
            stroke("M3 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z")
            stroke("M15 19a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z")
            stroke("m8.59 13.51 6.83 3.98")
            stroke("m15.41 6.51-6.82 3.98")
        }
    }

    /** Mockup icon I65. */
    val SkipBack: ImageVector by lazy {
        lucideIcon("SkipBack", strokeWidth = 1.5f) {
            stroke("M19 20 9 12l10-8v16z")
            stroke("M5 19V5")
        }
    }

    /** Mockup icon I66. */
    val SkipForward: ImageVector by lazy {
        lucideIcon("SkipForward", strokeWidth = 1.5f) {
            stroke("m5 4 10 8-10 8V4z")
            stroke("M19 5v14")
        }
    }

    /** Mockup icon I67. */
    val RotateCw: ImageVector by lazy {
        lucideIcon("RotateCw", strokeWidth = 1.5f) {
            stroke("M21 12a9 9 0 1 1-9-9c2.52 0 4.93 1 6.74 2.74L21 8")
            stroke("M21 3v5h-5")
        }
    }

    /** Mockup icon I68. */
    val Check: ImageVector by lazy {
        lucideIcon("Check", strokeWidth = 1.5f) {
            stroke("M20 6 9 17l-5-5")
        }
    }

    /** Mockup icon I69. */
    val Bluetooth: ImageVector by lazy {
        lucideIcon("Bluetooth", strokeWidth = 1.5f) {
            stroke("m7 7 10 10-5 5V2l5 5L7 17")
        }
    }

    /** Mockup icon I70. */
    val Watch: ImageVector by lazy {
        lucideIcon("Watch", strokeWidth = 1.5f) {
            stroke("M6 12a6 6 0 1 0 12 0a6 6 0 1 0 -12 0Z")
            stroke("M12 10v2l1 1")
            stroke("m16.13 7.66-.81-4.05a2 2 0 0 0-2-1.61h-2.68a2 2 0 0 0-2 1.61l-.78 4.05")
            stroke("m7.88 16.36.8 4a2 2 0 0 0 2 1.61h2.72a2 2 0 0 0 2-1.61l.81-4.05")
        }
    }

    /** Mockup icon I71. */
    val Car: ImageVector by lazy {
        lucideIcon("Car", strokeWidth = 1.5f) {
            stroke("M19 17h2c.6 0 1-.4 1-1v-3c0-.9-.7-1.7-1.5-1.9C18.7 10.6 16 10 16 10s-1.3-1.4-2.2-2.3c-.5-.4-1.1-.7-1.8-.7H5c-.6 0-1.1.4-1.4.9l-1.4 2.9A3.7 3.7 0 0 0 2 12v4c0 .6.4 1 1 1h2")
            stroke("M5 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z")
            stroke("M15 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z")
            stroke("M9 17h6")
        }
    }

    /** Mockup icon I72. */
    val BatteryHalf: ImageVector by lazy {
        lucideIcon("BatteryHalf", strokeWidth = 1.5f) {
            stroke("M4 6h12a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2Z")
            stroke("M22 14v-4")
            stroke("M6 10v4")
            stroke("M10 10v4")
        }
    }

    /** Mockup icon I73. */
    val Plane: ImageVector by lazy {
        lucideIcon("Plane", strokeWidth = 1.5f) {
            stroke("M17.8 19.2 16 11l3.5-3.5C21 6 21.5 4 21 3c-1-.5-3 0-4.5 1.5L13 8 4.8 6.2c-.5-.1-.9.1-1.1.5l-.3.5c-.2.5-.1 1 .3 1.3L9 12l-2 3H4l-1 1 3 2 2 3 1-1v-3l3-2 3.5 5.3c.3.4.8.5 1.3.3l.5-.2c.4-.3.6-.7.5-1.2z")
        }
    }

    /** Mockup icon I74. */
    val Hotspot: ImageVector by lazy {
        lucideIcon("Hotspot", strokeWidth = 1.5f) {
            stroke("M10 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z")
            stroke("M4.93 19.07a10 10 0 0 1 0-14.14")
            stroke("M7.76 16.24a6 6 0 0 1 0-8.49")
            stroke("M16.24 7.76a6 6 0 0 1 0 8.49")
            stroke("M19.07 4.93a10 10 0 0 1 0 14.14")
        }
    }

    /** Mockup icon I75. */
    val Target: ImageVector by lazy {
        lucideIcon("Target", strokeWidth = 1.5f) {
            stroke("M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0Z")
            stroke("M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0Z")
        }
    }

    /** Mockup icon I76. */
    val Cast: ImageVector by lazy {
        lucideIcon("Cast", strokeWidth = 1.5f) {
            stroke("M2 8V6a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-6")
            stroke("M2 12a9 9 0 0 1 8 8")
            stroke("M2 16a5 5 0 0 1 4 4")
            stroke("M2 20h.01")
        }
    }

    /** Mockup icon I77. */
    val CloseBold: ImageVector by lazy {
        lucideIcon("CloseBold", strokeWidth = 2f) {
            stroke("M18 6 6 18")
            stroke("m6 6 12 12")
        }
    }

    /** Mockup icon I78. */
    val PlusBold: ImageVector by lazy {
        lucideIcon("PlusBold", strokeWidth = 2f) {
            stroke("M5 12h14")
            stroke("M12 5v14")
        }
    }

    /** Mockup icon I79. */
    val Power: ImageVector by lazy {
        lucideIcon("Power", strokeWidth = 1.5f) {
            stroke("M12 2v10")
            stroke("M18.4 6.6a9 9 0 1 1-12.77.04")
        }
    }

    /** Mockup icon I80. */
    val SimCard: ImageVector by lazy {
        lucideIcon("SimCard", strokeWidth = 1.5f) {
            stroke("M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z")
            stroke("M8 12h8v6H8z")
        }
    }

    /** Mockup icon I81. */
    val Siren: ImageVector by lazy {
        lucideIcon("Siren", strokeWidth = 1.5f) {
            stroke("M7 18v-6a5 5 0 1 1 10 0v6")
            stroke("M5 21a1 1 0 0 0 1-1v-1a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v1a1 1 0 0 0 1 1z")
            stroke("M21 12h1")
            stroke("M18.5 4.5 18 5")
            stroke("M2 12h1")
            stroke("M12 2v1")
            stroke("m4.93 4.93.71.71")
            stroke("M12 12v6")
        }
    }

    /** Mockup icon I82. */
    val Lock: ImageVector by lazy {
        lucideIcon("Lock", strokeWidth = 1.5f) {
            stroke("M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-7a2 2 0 0 1 2 -2Z")
            stroke("M7 11V7a5 5 0 0 1 10 0v4")
        }
    }

    /** Mockup icon I84. */
    val UserPlus: ImageVector by lazy {
        lucideIcon("UserPlus", strokeWidth = 1.5f) {
            stroke("M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2")
            stroke("M19 8v6")
            stroke("M22 11h-6")
            stroke("M5 7a4 4 0 1 0 8 0a4 4 0 1 0 -8 0Z")
        }
    }

    /** Mockup icon I85. */
    val PhoneOutgoing: ImageVector by lazy {
        lucideIcon("PhoneOutgoing", strokeWidth = 1.5f) {
            stroke("M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z")
            stroke("M22 8V2h-6")
            stroke("m16 8 6-6")
        }
    }

    /** Mockup icon I86. */
    val PhoneIncoming: ImageVector by lazy {
        lucideIcon("PhoneIncoming", strokeWidth = 1.5f) {
            stroke("M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z")
            stroke("M16 2v6h6")
            stroke("m22 2-6 6")
        }
    }

    /** Mockup icon I87. */
    val Copy: ImageVector by lazy {
        lucideIcon("Copy", strokeWidth = 1.5f) {
            stroke("M10 8h10a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2Z")
            stroke("M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2")
        }
    }

    /** Mockup icon I88. */
    val StarFilled: ImageVector by lazy {
        lucideIcon("StarFilled", strokeWidth = 1.5f) {
            both("M11.53 2.3a.53.53 0 0 1 .95 0l2.31 4.68a2.12 2.12 0 0 0 1.6 1.16l5.16.76a.53.53 0 0 1 .3.9l-3.74 3.64a2.12 2.12 0 0 0-.61 1.88l.88 5.14a.53.53 0 0 1-.77.56l-4.62-2.43a2.12 2.12 0 0 0-1.97 0L6.4 21.01a.53.53 0 0 1-.77-.56l.88-5.14a2.12 2.12 0 0 0-.61-1.88L2.16 9.8a.53.53 0 0 1 .29-.91l5.17-.75a2.12 2.12 0 0 0 1.6-1.16z")
        }
    }

    /** Mockup icon I89. */
    val Dialpad: ImageVector by lazy {
        lucideIcon("Dialpad", strokeWidth = 1.5f) {
            fill("M4.6 4a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0Z")
            fill("M10.6 4a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0Z")
            fill("M16.6 4a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0Z")
            fill("M4.6 9.5a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0Z")
            fill("M10.6 9.5a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0Z")
            fill("M16.6 9.5a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0Z")
            fill("M4.6 15a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0Z")
            fill("M10.6 15a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0Z")
            fill("M16.6 15a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0Z")
            fill("M10.6 20.5a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0Z")
        }
    }

    /** Mockup icon I90. */
    val MicOff: ImageVector by lazy {
        lucideIcon("MicOff", strokeWidth = 1.5f) {
            stroke("M2 2l20 20")
            stroke("M18.89 13.23A7.12 7.12 0 0 0 19 12v-2")
            stroke("M5 10v2a7 7 0 0 0 12 5")
            stroke("M15 9.34V5a3 3 0 0 0-5.68-1.33")
            stroke("M9 9v3a3 3 0 0 0 5.12 2.12")
            stroke("M12 19v3")
        }
    }

    /** Mockup icon I92. */
    val PhoneOff: ImageVector by lazy {
        lucideIcon("PhoneOff", strokeWidth = 1.5f) {
            stroke("M10.68 13.31a16 16 0 0 0 3.41 2.6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7 2 2 0 0 1 1.72 2v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.42 19.42 0 0 1-3.33-2.67m-2.67-3.34a19.79 19.79 0 0 1-3.07-8.63A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91")
            stroke("M22 2 2 22")
        }
    }

    /** Mockup icon I93. */
    val Voicemail: ImageVector by lazy {
        lucideIcon("Voicemail", strokeWidth = 1.5f) {
            stroke("M2 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0Z")
            stroke("M14 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0Z")
            stroke("M6 16h12")
        }
    }

    /** Mockup icon I94. */
    val Accessibility: ImageVector by lazy {
        lucideIcon("Accessibility", strokeWidth = 1.5f) {
            stroke("M15 4a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z")
            stroke("m18 19 1-7-6 1")
            stroke("m5 8 3-3 5.5 3-2.36 3.5")
            stroke("M4.24 14.5a5 5 0 0 0 6.88 6")
            stroke("M13.76 17.5a5 5 0 0 0-6.88-6")
        }
    }

    /** Mockup icon I95. */
    val Building: ImageVector by lazy {
        lucideIcon("Building", strokeWidth = 1.5f) {
            stroke("M6 22V4a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v18Z")
            stroke("M6 12H4a2 2 0 0 0-2 2v6a2 2 0 0 0 2 2h2")
            stroke("M18 9h2a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-2")
            stroke("M10 6h4")
            stroke("M10 10h4")
            stroke("M10 14h4")
            stroke("M10 18h4")
        }
    }

    /** Mockup icon I96. */
    val RotateCcw: ImageVector by lazy {
        lucideIcon("RotateCcw", strokeWidth = 1.5f) {
            stroke("M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8")
            stroke("M3 3v5h5")
        }
    }

    /** Mockup icon I97. */
    val Type: ImageVector by lazy {
        lucideIcon("Type", strokeWidth = 1.5f) {
            stroke("M4 7V4h16v3")
            stroke("M9 20h6")
            stroke("M12 4v16")
        }
    }

    /** Mockup icon I98. */
    val Pointer: ImageVector by lazy {
        lucideIcon("Pointer", strokeWidth = 1.5f) {
            stroke("M18 11V6a2 2 0 0 0-2-2 2 2 0 0 0-2 2")
            stroke("M14 10V4a2 2 0 0 0-2-2 2 2 0 0 0-2 2v2")
            stroke("M10 10.5V6a2 2 0 0 0-2-2 2 2 0 0 0-2 2v8")
            stroke("M18 8a2 2 0 1 1 4 0v6a8 8 0 0 1-8 8h-2c-2.8 0-4.5-.86-5.99-2.34l-3.6-3.6a2 2 0 0 1 2.83-2.82L7 15")
        }
    }

    /** Mockup icon I99. */
    val Key: ImageVector by lazy {
        lucideIcon("Key", strokeWidth = 1.5f) {
            stroke("M2.59 17.41A2 2 0 0 0 2 18.83V21a1 1 0 0 0 1 1h3a1 1 0 0 0 1-1v-1a1 1 0 0 1 1-1h1a1 1 0 0 0 1-1v-1a1 1 0 0 1 1-1h.17a2 2 0 0 0 1.42-.59l.81-.81a6.5 6.5 0 1 0-4-4z")
            stroke("M16 7.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z")
        }
    }

    /** Mockup icon I100. */
    val Nfc: ImageVector by lazy {
        lucideIcon("Nfc", strokeWidth = 1.5f) {
            stroke("M6 8.32a7.43 7.43 0 0 1 0 7.36")
            stroke("M9.46 6.21a11.76 11.76 0 0 1 0 11.58")
            stroke("M12.91 4.1a15.91 15.91 0 0 1 .01 15.8")
            stroke("M16.37 2a20.16 20.16 0 0 1 0 20")
        }
    }

    /** Mockup icon I101. */
    val Printer: ImageVector by lazy {
        lucideIcon("Printer", strokeWidth = 1.5f) {
            stroke("M6 18H4a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-2")
            stroke("M6 9V3a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v6")
            stroke("M7 14h10a1 1 0 0 1 1 1v6a1 1 0 0 1 -1 1h-10a1 1 0 0 1 -1 -1v-6a1 1 0 0 1 1 -1Z")
        }
    }

    /** Mockup icon I102. */
    val HardDrive: ImageVector by lazy {
        lucideIcon("HardDrive", strokeWidth = 1.5f) {
            stroke("M22 12H2")
            stroke("M5.45 5.11 2 12v6a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-6l-3.45-6.89A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z")
            stroke("M6 16h.01")
            stroke("M10 16h.01")
        }
    }

    /** Mockup icon I103. */
    val Languages: ImageVector by lazy {
        lucideIcon("Languages", strokeWidth = 1.5f) {
            stroke("m5 8 6 6")
            stroke("m4 14 6-6 2-3")
            stroke("M2 5h12")
            stroke("M7 2h1")
            stroke("m22 22-5-10-5 10")
            stroke("M14 18h6")
        }
    }

    /** Mockup icon I104. */
    val ArrowRight: ImageVector by lazy {
        lucideIcon("ArrowRight", strokeWidth = 1.5f) {
            stroke("M5 12h14")
            stroke("m12 5 7 7-7 7")
        }
    }

    /** Mockup icon I105. */
    val Bed: ImageVector by lazy {
        lucideIcon("Bed", strokeWidth = 1.5f) {
            stroke("M2 4v16")
            stroke("M2 8h18a2 2 0 0 1 2 2v10")
            stroke("M2 17h20")
            stroke("M6 8v9")
        }
    }
}
