/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.FactRow
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Section

/**
 * Offline regional map packs management screen (DECISION-7 Option A):
 *  - Shows installed packs on the phone with OpenStreetMap ODbL-1.0 attribution.
 *  - Allows explicit download from https://apk.stav.cc/vibeos/maps/ (zero background polling)
 *    or importing `.vmap` / `.pmtiles` files directly from Files.
 */
@Composable
fun ColumnScope.OfflineMapsContent(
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
    Header("Offline maps", back = backLabel, onBack = onBack)
    Spacer(Modifier.height(8.dp))
    Label(
        text = "Map data © OpenStreetMap contributors (ODbL-1.0). Search and routing stay on this phone.",
        size = 13.sp,
        color = Rams.QuietInk,
    )
    if (statusMessage != null) {
        Spacer(Modifier.height(12.dp))
        Label(statusMessage, size = 15.sp, color = Rams.Ink, tabular = true)
    }
    if (errorMessage != null) {
        Spacer(Modifier.height(12.dp))
        Label(errorMessage, size = 15.sp, color = Rams.Red)
    }

    Column(Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())) {
        Section("On this phone")
        if (installedPacks.isEmpty()) {
            Spacer(Modifier.height(14.dp))
            Label("No region on this phone yet.", size = 17.sp, color = Rams.QuietInk)
            Spacer(Modifier.height(14.dp))
        } else {
            installedPacks.forEachIndexed { idx, pack ->
                val stateLine = buildString {
                    append(GeoMath.formatByteSize(pack.unpackedSizeBytes))
                    if (pack.sourceDate.isNotEmpty()) append("  ·  ").append(pack.sourceDate)
                    if (pack.id == activePackId) append("  ·  In use")
                }
                PageRow(
                    title = pack.name,
                    state = stateLine,
                    onClick = { onSelectInstalled(pack) },
                    tabularState = true,
                )
                if (idx < installedPacks.lastIndex) Hairline()
            }
        }

        if (remotePacks.isNotEmpty()) {
            Section("Available from VibeOS")
            remotePacks.forEachIndexed { idx, remote ->
                val alreadyInstalled = installedPacks.any { it.id == remote.id && it.version == remote.version }
                val sub = buildString {
                    append(GeoMath.formatByteSize(remote.sizeBytes))
                    if (remote.sourceDate.isNotEmpty()) append("  ·  ").append(remote.sourceDate)
                    if (alreadyInstalled) append("  ·  Installed")
                }
                if (alreadyInstalled || busy) {
                    FactRow(title = remote.name, value = sub, tabular = true)
                } else {
                    PageRow(
                        title = remote.name,
                        state = "$sub  ·  Download",
                        onClick = { onDownloadRemote(remote) },
                        tabularState = true,
                    )
                }
                if (idx < remotePacks.lastIndex) Hairline()
            }
        }

        val activePackForNotice = installedPacks.firstOrNull { it.id == activePackId }
            ?: installedPacks.firstOrNull()
        Section("Map data and licence")
        Spacer(Modifier.height(10.dp))
        Label(
            text = "Contains information from OpenStreetMap, which is made available here under the Open Database License (ODbL).\n" +
                "https://www.openstreetmap.org/copyright\n" +
                "https://opendatacommons.org/licenses/odbl/1-0/",
            size = 13.sp,
            color = Rams.QuietInk,
        )
        Spacer(Modifier.height(10.dp))
        Label(
            text = "Each offline .vmap pack itself is an unencrypted ZIP containing the ODbL-1.0 Derivative Databases " +
                "(places.sqlite, routing.vrg, tiles.pmtiles). Builder source and VRG1 format: " +
                "https://github.com/sfilargi/VibeOS (tools/maps/builder.cpp).",
            size = 13.sp,
            color = Rams.QuietInk,
        )
        val packNotice = activePackForNotice?.noticeText?.trim().orEmpty()
        if (packNotice.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Hairline()
            Spacer(Modifier.height(10.dp))
            Label(
                text = "Pack notice (${activePackForNotice?.name})",
                size = 13.sp,
                color = Rams.Ink,
            )
            Spacer(Modifier.height(6.dp))
            Label(
                text = packNotice,
                size = 12.sp,
                color = Rams.QuietInk,
                tabular = true,
            )
        }
        Spacer(Modifier.height(12.dp))
    }

    var confirmRemoveId by remember(activePackId, busy) { mutableStateOf<String?>(null) }

    Spacer(Modifier.height(16.dp))
    if (installedPacks.isNotEmpty() && activePackId != null) {
        val activePack = installedPacks.firstOrNull { it.id == activePackId }
        if (activePack != null) {
            if (confirmRemoveId == activePack.id) {
                Label(
                    text = "Remove ${activePack.name} from this phone?",
                    size = 15.sp,
                    color = Rams.Ink,
                )
                Spacer(Modifier.height(10.dp))
                PairRow(
                    left = {
                        HairlineButton(
                            text = "Cancel",
                            onClick = { confirmRemoveId = null },
                            modifier = Modifier.width(Grid.Button),
                            enabled = !busy,
                        )
                    },
                    right = {
                        HairlineButton(
                            text = "Remove",
                            onClick = {
                                confirmRemoveId = null
                                onRemoveInstalled(activePack)
                            },
                            modifier = Modifier.width(Grid.Button),
                            color = Rams.Red,
                            main = true,
                            enabled = !busy,
                        )
                    },
                )
            } else {
                PairRow(
                    left = {
                        HairlineButton(
                            text = "Remove ${activePack.name}",
                            onClick = { confirmRemoveId = activePack.id },
                            modifier = Modifier.width(Grid.Button),
                            color = Rams.Red,
                            enabled = !busy,
                        )
                    },
                    right = {},
                )
            }
        }
    }
    Footer {
        HairlineButton(
            text = "From Files",
            onClick = onImportFromFiles,
            modifier = Modifier.width(Grid.Button),
            enabled = !busy,
        )
        Spacer(Modifier.weight(1f))
        ForwardButton(
            text = "Check regions",
            onClick = onCheckRemote,
            enabled = !busy,
        )
    }
}
