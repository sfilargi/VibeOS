/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import org.vibeos.rams.design.Grid
import java.io.File

private val G1 = Color(0xFFD9D9D7)
private val G2 = Color(0xFFC2C2C0)
private val G3 = Color(0xFFA3A3A1)
private val G4 = Color(0xFF7E7E7C)
private val G5 = Color(0xFF555554)

/**
 * Square-corner album or episode cover thumbnail (44 x 44 dp) used in the Music list.
 * Never rounded: square corners distinguish pictures from rounded app tiles (DESIGN-RULES.md Rule 5).
 */
@Composable
fun CoverThumbnail(
    coverPath: String?,
    plate: CoverPlate,
    modifier: Modifier = Modifier,
) {
    val bitmap = rememberCoverBitmap(coverPath)
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(Grid.Tile).clipToBounds(),
        )
    } else {
        Canvas(modifier.size(Grid.Tile).clipToBounds()) {
            drawCoverPlate(plate)
        }
    }
}

/**
 * Square-corner full-width cover image used on the player and deleted-item screens.
 */
@Composable
fun CoverImage(
    coverPath: String?,
    plate: CoverPlate,
    modifier: Modifier = Modifier,
) {
    val bitmap = rememberCoverBitmap(coverPath)
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.fillMaxWidth().aspectRatio(1f).clipToBounds(),
        )
    } else {
        Canvas(modifier.fillMaxWidth().aspectRatio(1f).clipToBounds()) {
            drawCoverPlate(plate)
        }
    }
}

@Composable
private fun rememberCoverBitmap(coverPath: String?): ImageBitmap? = remember(coverPath) {
    if (coverPath.isNullOrBlank()) return@remember null
    val file = File(coverPath)
    if (!file.isFile) return@remember null
    runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
}

/** Monochrome geometric fallback plates drawn on a unit square. */
fun DrawScope.drawCoverPlate(plate: CoverPlate) {
    val s = size.width
    fun o(x: Float, y: Float) = Offset(x * s, y * s)
    fun z(w: Float, h: Float) = Size(w * s, h * s)
    when (plate) {
        CoverPlate.Rain -> {
            drawRect(G1)
            for (i in 0 until 7) {
                drawRect(G3, o(0.12f + i * 0.12f, 0.1f + (i % 3) * 0.08f), z(0.02f, 0.55f))
            }
            drawRect(G4, o(0f, 0.8f), z(1f, 0.2f))
        }
        CoverPlate.Arbour -> {
            drawRect(G3)
            drawCircle(G1, 0.3f * s, o(0.5f, 0.4f))
            drawRect(G5, o(0.47f, 0.55f), z(0.06f, 0.45f))
        }
        CoverPlate.BlueHour -> {
            drawRect(G5)
            drawRect(G4, o(0f, 0.62f), z(1f, 0.38f))
            drawCircle(G1, 0.08f * s, o(0.7f, 0.3f))
        }
        CoverPlate.FieldNotes -> {
            drawRect(G2)
            drawRect(G3, o(0f, 0.64f), z(1f, 0.36f))
            drawRect(G1, o(0.18f, 0.16f), z(0.22f, 0.48f))
            drawCircle(G5, 0.07f * s, o(0.72f, 0.3f))
        }
        CoverPlate.LowLight -> {
            drawRect(G5)
            drawPath(
                Path().apply {
                    moveTo(0.1f * s, 0.85f * s)
                    lineTo(0.5f * s, 0.25f * s)
                    lineTo(0.9f * s, 0.85f * s)
                    close()
                },
                G3,
            )
        }
        CoverPlate.River -> {
            drawRect(G2)
            drawPath(
                Path().apply {
                    moveTo(0f, 0.7f * s)
                    lineTo(s, 0.45f * s)
                    lineTo(s, 0.62f * s)
                    lineTo(0f, 0.87f * s)
                    close()
                },
                G4,
            )
            drawRect(G3, o(0.12f, 0.22f), z(0.16f, 0.32f))
            drawRect(G3, o(0.34f, 0.14f), z(0.12f, 0.36f))
            drawRect(G3, o(0.62f, 0.2f), z(0.2f, 0.2f))
        }
        CoverPlate.Snow -> {
            drawRect(G1)
            for (i in 0 until 5) {
                for (j in 0 until 5) {
                    drawCircle(
                        G2,
                        0.025f * s,
                        o(0.14f + i * 0.18f + (j % 2) * 0.06f, 0.12f + j * 0.15f),
                    )
                }
            }
            drawRect(G3, o(0f, 0.84f), z(1f, 0.16f))
        }
    }
}
