/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.Divider
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

private val NoticeCardShape = RoundedCornerShape(20.dp)
private val TabularSupportingStyle = vibeTextStyle(14.sp, FontWeight.Light, 18.sp, tabularNumbers = true)
private val TabularBodySmallStyle = vibeTextStyle(15.sp, FontWeight.Light, 20.sp, tabularNumbers = true)
private val TabularCaptionStyle = vibeTextStyle(12.sp, FontWeight.Light, 17.sp, tabularNumbers = true)

/**
 * Offline regional map packs management screen (DECISION-7 Option A):
 *  - Shows installed packs on the phone with OpenStreetMap ODbL-1.0 attribution.
 *  - Allows explicit download from https://apk.lan.stavros.fi/vibeos/maps/ (zero background polling)
 *    or importing `.vmap` / `.pmtiles` files directly from Files.
 *
 * Follows VibeOS v5 patterns: `SetWifi` active `AccentDot` rows, `SetStorage` sections,
 * `MailRead` outlined notice card (`20.dp` rounded `vibeOutline`), and bottom `PillButton` actions.
 */
@Composable
fun OfflineMapsContent(
    installedPacks: List<InstalledMapPack>,
    activePackId: String?,
    remotePacks: List<RemoteMapPack>,
    statusMessage: String?,
    errorMessage: String?,
    busy: Boolean,
    backLabel: String,
    onSelectInstalled: (InstalledMapPack) -> Unit,
    onRemoveInstalled: (InstalledMapPack) -> Unit,
    onCheckRemote: () -> Unit,
    onDownloadRemote: (RemoteMapPack) -> Unit,
    onImportFromFiles: () -> Unit,
    onBack: () -> Unit,
) {
    val d = VibeTheme.dimens
    val border = cssBorderInset()
    var confirmRemoveId by remember(activePackId, busy) { mutableStateOf<String?>(null) }

    VibeScreen {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(
                title = "Offline maps",
                nav = HeaderNav.back(onBack, label = backLabel),
                titleStyle = VibeTheme.type.titleMedium,
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = d.pageMargin)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
            ) {
                VibeText(
                    text = "Map data © OpenStreetMap contributors (ODbL-1.0). Search and routing stay on this phone.",
                    style = VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                )
                if (statusMessage != null) {
                    Row(
                        modifier = Modifier.padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (busy) AccentDot()
                        VibeText(statusMessage, TabularBodySmallStyle)
                    }
                }
                if (errorMessage != null) {
                    Row(
                        modifier = Modifier.padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AccentDot()
                        VibeText(errorMessage, VibeTheme.type.bodySmall, color = VibeTheme.colors.accent)
                    }
                }

                SectionLabel("On this phone", top = 20.dp)
                if (installedPacks.isEmpty()) {
                    VibeText(
                        text = "No region on this phone yet.",
                        style = VibeTheme.type.bodySmall,
                        modifier = Modifier.padding(vertical = 12.dp),
                        alpha = VibeAlpha.Muted,
                    )
                } else {
                    installedPacks.forEach { pack ->
                        val active = pack.id == activePackId
                        val stateLine = buildString {
                            append(GeoMath.formatByteSize(pack.unpackedSizeBytes))
                            if (pack.sourceDate.isNotEmpty()) append("  ·  ").append(pack.sourceDate)
                            if (active) append("  ·  In use")
                        }
                        ListRow(
                            onClick = { onSelectInstalled(pack) },
                            leading = { IconBadge(VibeIcons.Globe) },
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RowTitle(pack.name)
                                if (active) AccentDot()
                            }
                            RowSubtitle(stateLine, style = TabularSupportingStyle)
                        }
                    }
                }

                if (remotePacks.isNotEmpty()) {
                    SectionLabel("Available from VibeOS", top = 24.dp)
                    remotePacks.forEach { remote ->
                        val alreadyInstalled = installedPacks.any { it.id == remote.id && it.version == remote.version }
                        val sub = buildString {
                            append(GeoMath.formatByteSize(remote.sizeBytes))
                            if (remote.sourceDate.isNotEmpty()) append("  ·  ").append(remote.sourceDate)
                        }
                        ListRow(
                            onClick = if (alreadyInstalled || busy) null else ({ onDownloadRemote(remote) }),
                            leading = { IconBadge(VibeIcons.Download) },
                            trailing = {
                                if (alreadyInstalled) {
                                    RowValue("Installed")
                                } else if (!busy) {
                                    RowValue("Download")
                                }
                            },
                        ) {
                            RowTitle(remote.name)
                            RowSubtitle(sub, style = TabularSupportingStyle)
                        }
                    }
                }

                val activePackForNotice = installedPacks.firstOrNull { it.id == activePackId }
                    ?: installedPacks.firstOrNull()
                SectionLabel("Map data and licence", top = 24.dp)
                VibeText(
                    text = "Contains information from OpenStreetMap, which is made available here under the Open Database License (ODbL).\n" +
                        "https://www.openstreetmap.org/copyright\n" +
                        "https://opendatacommons.org/licenses/odbl/1-0/",
                    style = VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                )
                Spacer(Modifier.height(10.dp))
                VibeText(
                    text = "Each offline .vmap pack itself is an unencrypted ZIP containing the ODbL-1.0 Derivative Databases " +
                        "(places.sqlite, routing.vrg, tiles.pmtiles). Builder source and VRG1 format: " +
                        "https://github.com/sfilargi/VibeOS (tools/maps/builder.cpp).",
                    style = VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                )
                val packNotice = activePackForNotice?.noticeText?.trim().orEmpty()
                if (packNotice.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .vibeOutline(NoticeCardShape)
                            .padding(14.dp + border),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VibeText(
                            text = "Pack notice (${activePackForNotice?.name})",
                            style = VibeTheme.type.supporting,
                        )
                        VibeText(
                            text = packNotice,
                            style = TabularCaptionStyle,
                            alpha = VibeAlpha.Muted,
                        )
                    }
                }
            }

            Divider(Modifier.padding(horizontal = d.pageMargin))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = d.pageMargin, end = d.pageMargin, top = 16.dp, bottom = d.floatingBottom),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val activePack = installedPacks.firstOrNull { it.id == activePackId }
                if (activePack != null) {
                    if (confirmRemoveId == activePack.id) {
                        VibeText(
                            text = "Remove ${activePack.name} from this phone?",
                            style = VibeTheme.type.bodySmall,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(d.gap),
                        ) {
                            PillButton(
                                text = "Cancel",
                                onClick = if (!busy) ({ confirmRemoveId = null }) else null,
                                modifier = Modifier.weight(1f).then(if (busy) Modifier.alpha(VibeAlpha.Faint) else Modifier),
                            )
                            PillButton(
                                text = "Remove",
                                onClick = if (!busy) {
                                    {
                                        confirmRemoveId = null
                                        onRemoveInstalled(activePack)
                                    }
                                } else {
                                    null
                                },
                                filled = !busy,
                                modifier = Modifier.weight(1f).then(if (busy) Modifier.alpha(VibeAlpha.Faint) else Modifier),
                            )
                        }
                    } else {
                        PillButton(
                            text = "Remove ${activePack.name}",
                            onClick = if (!busy) ({ confirmRemoveId = activePack.id }) else null,
                            icon = VibeIcons.Trash,
                            modifier = if (busy) Modifier.alpha(VibeAlpha.Faint) else Modifier,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(d.gap),
                ) {
                    PillButton(
                        text = "From Files",
                        onClick = if (!busy) onImportFromFiles else null,
                        icon = VibeIcons.Folder,
                        modifier = Modifier.weight(1f).then(if (busy) Modifier.alpha(VibeAlpha.Faint) else Modifier),
                    )
                    PillButton(
                        text = "Check regions",
                        onClick = if (!busy) onCheckRemote else null,
                        filled = !busy,
                        modifier = Modifier.weight(1f).then(if (busy) Modifier.alpha(VibeAlpha.Faint) else Modifier),
                    )
                }
            }
        }
    }
}
