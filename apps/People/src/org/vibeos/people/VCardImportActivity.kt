/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.vibeos.rams.design.RamsScreen

/**
 * Exported Open-with / Share target for `.vcf` contact files (`text/x-vcard`, `text/vcard`,
 * `text/directory`) from Files, Mail, Messages, and other apps.
 *
 * Streams the incoming file once to count contacts, displays a RamsOS confirmation screen
 * with the count, and starts [VCardTransferService] when the user confirms.
 */
class VCardImportActivity : ComponentActivity() {
    private var incomingUri by mutableStateOf<Uri?>(null)
    private var hasWritePermission by mutableStateOf(false)
    private var activeJobId by mutableStateOf<Int?>(null)

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasWritePermission = granted
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hasWritePermission = checkSelfPermission(Manifest.permission.WRITE_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        incomingUri = extractVCardUri(intent)

        if (!hasWritePermission) {
            requestPermissionLauncher.launch(Manifest.permission.WRITE_CONTACTS)
        }

        setContent {
            val transferState by VCardTransferHub.state.collectAsState()
            var loading by remember { mutableStateOf(true) }
            var inspection by remember { mutableStateOf<VCardInspection?>(null) }
            var errorMessage by remember { mutableStateOf<String?>(null) }

            LaunchedEffect(incomingUri) {
                val uri = incomingUri
                if (uri == null) {
                    loading = false
                    inspection = null
                    errorMessage = "No contact file was provided."
                    return@LaunchedEffect
                }
                loading = true
                errorMessage = null
                val result = withContext(Dispatchers.IO) {
                    runCatching { VCardEngine.inspectUri(this@VCardImportActivity, uri) }.getOrNull()
                }
                loading = false
                if (result == null) {
                    inspection = null
                    errorMessage = "Could not read this file."
                } else if (!result.hasContacts) {
                    inspection = result
                    errorMessage = "No contacts found in ${result.displayName}."
                } else {
                    inspection = result
                }
            }

            RamsScreen {
                val jobId = activeJobId
                val jobRunning = (transferState as? VCardTransferState.Running)
                    ?.takeIf { jobId != null && it.jobId == jobId }
                val jobFinished = (transferState as? VCardTransferState.Finished)
                    ?.takeIf { jobId != null && it.jobId == jobId }

                when {
                    jobRunning != null -> {
                        VCardTransferProgressContent(
                            title = "Importing",
                            displayName = jobRunning.displayName,
                            detail = VCardAppleMapper.formatProgressDetail(
                                current = jobRunning.processed,
                                total = jobRunning.total,
                                verb = "Importing",
                            ),
                            onCancel = {
                                VCardTransferService.cancelJob(this@VCardImportActivity, jobRunning.jobId)
                            },
                            onContinueInBackground = { finish() },
                        )
                    }

                    jobFinished != null -> {
                        val message = when {
                            jobFinished.cancelled -> {
                                if (jobFinished.count > 0) {
                                    "Import cancelled. ${VCardAppleMapper.formatImportedNotification(jobFinished.count)}."
                                } else {
                                    "Import cancelled."
                                }
                            }

                            jobFinished.errorMessage != null && jobFinished.count == 0 -> {
                                jobFinished.errorMessage
                            }

                            else -> {
                                val summary = VCardAppleMapper.formatImportedNotification(jobFinished.count)
                                if (jobFinished.failedCount > 0) {
                                    "$summary. ${jobFinished.failedCount} could not be read."
                                } else {
                                    "$summary."
                                }
                            }
                        }
                        VCardImportResultContent(
                            message = message,
                            onClose = { finish() },
                            onOpenPeople = {
                                startActivity(
                                    Intent(this@VCardImportActivity, PeopleActivity::class.java).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                    },
                                )
                                finish()
                            },
                        )
                    }

                    loading -> {
                        VCardImportLoadingContent(onClose = { finish() })
                    }

                    !hasWritePermission -> {
                        VCardImportErrorContent(
                            message = "People needs Contacts permission to import contacts.",
                            primaryAction = "Allow",
                            onPrimaryAction = {
                                requestPermissionLauncher.launch(Manifest.permission.WRITE_CONTACTS)
                            },
                            onClose = { finish() },
                        )
                    }

                    errorMessage != null || inspection == null -> {
                        VCardImportErrorContent(
                            message = errorMessage ?: "No contacts found in this file.",
                            onClose = { finish() },
                        )
                    }

                    else -> {
                        val ready = inspection!!
                        VCardImportConfirmContent(
                            displayName = ready.displayName,
                            entryCount = ready.entryCount,
                            backTarget = "Close",
                            onCancel = { finish() },
                            onConfirm = {
                                activeJobId = VCardTransferService.startImport(
                                    context = this@VCardImportActivity,
                                    uri = ready.uri,
                                    displayName = ready.displayName,
                                    totalCount = ready.entryCount,
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        activeJobId = null
        incomingUri = extractVCardUri(intent)
    }

    companion object {
        fun extractVCardUri(intent: Intent?): Uri? {
            if (intent == null) return null
            return when (intent.action) {
                Intent.ACTION_VIEW -> intent.data
                Intent.ACTION_SEND -> {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                        ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                        ?: intent.data
                }
                else -> intent.data
            }
        }
    }
}
