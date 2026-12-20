/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.credentialmanager

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.android.credentialmanager.createflow.CreationSelectionCard
import com.android.credentialmanager.createflow.EnabledProviderInfo
import com.android.credentialmanager.createflow.MoreOptionsSelectionCard
import com.android.credentialmanager.createflow.RequestDisplayInfo as CreateRequestDisplayInfo
import com.android.credentialmanager.getflow.AllSignInOptionCard
import com.android.credentialmanager.getflow.PrimarySelectionCardVImpl
import com.android.credentialmanager.getflow.RequestDisplayInfo as GetRequestDisplayInfo
import com.android.credentialmanager.getflow.toProviderDisplayInfo
import com.android.credentialmanager.model.CredentialType
import com.android.credentialmanager.model.creation.CreateOptionInfo
import com.android.credentialmanager.model.get.AuthenticationEntryInfo
import com.android.credentialmanager.model.get.CredentialEntryInfo
import com.android.credentialmanager.model.get.ProviderInfo
import com.android.credentialmanager.ui.theme.EntryShape
import com.android.credentialmanager.ui.theme.VibeCredentialColors
import com.android.credentialmanager.ui.theme.VibeCredentialTheme
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class CredentialManagerV5ScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val outDir: File
        get() = File(
            RamsScreenshotRule.resolveOutputDir(),
            "v36-aosp-permissions/credentialmanager"
        ).apply { mkdirs() }

    private fun makeProviderIcon(label: String): BitmapDrawable {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val bmp = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#F4ECDB")
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        c.drawCircle(36f, 36f, 30f, p)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#F4ECDB")
            textSize = 30f
            textAlign = Paint.Align.CENTER
        }
        c.drawText(label, 36f, 46f, tp)
        return BitmapDrawable(ctx.resources, bmp)
    }

    private fun save(name: String, bmp: Bitmap) {
        val dest = File(outDir, "$name.png")
        FileOutputStream(dest).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(dest.length() > 1000L)
    }

    @Composable
    private fun SheetHost(content: @Composable () -> Unit) {
        VibeCredentialTheme {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF141414)),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 72.dp)
                        .clip(EntryShape.TopRoundedCorner)
                        .background(VibeCredentialColors.Black)
                        .border(1.5.dp, VibeCredentialColors.Cream, EntryShape.TopRoundedCorner),
                ) {
                    content()
                }
            }
        }
    }

    @Test
    fun captureCredentialManagerBitwardenAndStavFido2Sheets() {
        val bitwardenIcon = makeProviderIcon("P")
        val stavIcon = makeProviderIcon("S")

        val bitwardenPasskey = CredentialEntryInfo(
            providerId = "com.x8bit.bitwarden",
            entryKey = "bw-pk-1",
            entrySubkey = "sub-1",
            pendingIntent = null,
            fillInIntent = null,
            credentialType = CredentialType.PASSKEY,
            rawCredentialType = "androidx.credentials.TYPE_PUBLIC_KEY_CREDENTIAL",
            credentialTypeDisplayName = "Passkey",
            providerDisplayName = "Passwords",
            userName = "alex@example.org",
            displayName = "Alex",
            icon = bitwardenIcon,
            shouldTintIcon = false,
            lastUsedTimeMillis = Instant.ofEpochMilli(2000L),
            isAutoSelectable = false,
            entryGroupId = "alex@example.org",
            isDefaultIconPreferredAsSingleProvider = false,
            affiliatedDomain = null,
        )
        val bitwardenPassword = CredentialEntryInfo(
            providerId = "com.x8bit.bitwarden",
            entryKey = "bw-pw-1",
            entrySubkey = "sub-2",
            pendingIntent = null,
            fillInIntent = null,
            credentialType = CredentialType.PASSWORD,
            rawCredentialType = "android.credentials.TYPE_PASSWORD_CREDENTIAL",
            credentialTypeDisplayName = "Password",
            providerDisplayName = "Passwords",
            userName = "alex@example.org",
            displayName = "Alex",
            icon = bitwardenIcon,
            shouldTintIcon = false,
            lastUsedTimeMillis = Instant.ofEpochMilli(1000L),
            isAutoSelectable = false,
            entryGroupId = "alex@example.org",
            isDefaultIconPreferredAsSingleProvider = false,
            affiliatedDomain = null,
        )
        val stavPasskey = CredentialEntryInfo(
            providerId = "org.stavkey.fido2",
            entryKey = "stav-1",
            entrySubkey = "sub-3",
            pendingIntent = null,
            fillInIntent = null,
            credentialType = CredentialType.PASSKEY,
            rawCredentialType = "androidx.credentials.TYPE_PUBLIC_KEY_CREDENTIAL",
            credentialTypeDisplayName = "Passkey",
            providerDisplayName = "stavfido2",
            userName = "Security key (NFC)",
            displayName = "Sign in with a security key",
            icon = stavIcon,
            shouldTintIcon = false,
            lastUsedTimeMillis = Instant.ofEpochMilli(1500L),
            isAutoSelectable = false,
            entryGroupId = "Security key (NFC)",
            isDefaultIconPreferredAsSingleProvider = false,
            affiliatedDomain = null,
        )
        val lockedBitwarden = AuthenticationEntryInfo(
            providerId = "com.x8bit.bitwarden",
            entryKey = "bw-auth",
            entrySubkey = "auth-1",
            pendingIntent = null,
            fillInIntent = null,
            title = "Passwords",
            providerDisplayName = "Passwords",
            icon = bitwardenIcon,
            isUnlockedAndEmpty = false,
            isLastUnlocked = false,
        )

        val providers = listOf(
            ProviderInfo(
                id = "com.x8bit.bitwarden",
                icon = bitwardenIcon,
                displayName = "Passwords",
                credentialEntryList = listOf(bitwardenPasskey, bitwardenPassword),
                authenticationEntryList = listOf(lockedBitwarden),
                remoteEntry = null,
                actionEntryList = emptyList(),
            ),
            ProviderInfo(
                id = "org.stavkey.fido2",
                icon = stavIcon,
                displayName = "stavfido2",
                credentialEntryList = listOf(stavPasskey),
                authenticationEntryList = emptyList(),
                remoteEntry = null,
                actionEntryList = emptyList(),
            ),
        )
        val getReq = GetRequestDisplayInfo(
            appName = "Browser",
            preferImmediatelyAvailableCredentials = false,
            preferIdentityDocUi = false,
            preferTopBrandingContent = null,
            typePriorityMap = emptyMap(),
        )
        val displayInfo = toProviderDisplayInfo(providers, emptyMap())

        // 1. Primary Get sheet with both Bitwarden ("Passwords") + stavfido2
        val bmp1 = screenshotRule.captureScreen("01_get_primary_bitwarden_stavfido2") {
            SheetHost {
                PrimarySelectionCardVImpl(
                    requestDisplayInfo = getReq,
                    providerDisplayInfo = displayInfo,
                    providerInfoList = providers,
                    activeEntry = null,
                    onEntrySelected = {},
                    onConfirm = {},
                    onMoreOptionSelected = {},
                    onLog = {},
                )
            }
        }
        save("01_get_primary_bitwarden_stavfido2", bmp1)

        // 2. All sign-in options sheet (shows grouped Passwords + stavfido2 + Locked vault)
        val bmp2 = screenshotRule.captureScreen("02_get_all_options") {
            SheetHost {
                AllSignInOptionCard(
                    providerInfoList = providers,
                    providerDisplayInfo = displayInfo,
                    onEntrySelected = {},
                    onBackButtonClicked = {},
                    onCancel = {},
                    onLog = {},
                )
            }
        }
        save("02_get_all_options", bmp2)

        // 3. Create Passkey sheet (Passwords default + stavfido2 in More options)
        val bwCreateOpt = CreateOptionInfo(
            providerId = "com.x8bit.bitwarden",
            entryKey = "create-bw",
            entrySubkey = "sub-c1",
            pendingIntent = null,
            fillInIntent = null,
            userProviderDisplayName = "alex@example.org",
            profileIcon = null,
            passwordCount = 42,
            passkeyCount = 7,
            totalCredentialCount = 49,
            lastUsedTime = Instant.ofEpochMilli(3000L),
            footerDescription = "Your passkey will be saved to Passwords.",
            allowAutoSelect = false,
        )
        val stavCreateOpt = CreateOptionInfo(
            providerId = "org.stavkey.fido2",
            entryKey = "create-stav",
            entrySubkey = "sub-c2",
            pendingIntent = null,
            fillInIntent = null,
            userProviderDisplayName = "Security key (NFC)",
            profileIcon = null,
            passwordCount = null,
            passkeyCount = null,
            totalCredentialCount = null,
            lastUsedTime = Instant.ofEpochMilli(1000L),
            footerDescription = "Save the passkey on a security key",
            allowAutoSelect = false,
        )
        val bwEnabled = EnabledProviderInfo(
            icon = bitwardenIcon,
            id = "com.x8bit.bitwarden",
            displayName = "Passwords",
            sortedCreateOptions = listOf(bwCreateOpt),
            remoteEntry = null,
        )
        val stavEnabled = EnabledProviderInfo(
            icon = stavIcon,
            id = "org.stavkey.fido2",
            displayName = "stavfido2",
            sortedCreateOptions = listOf(stavCreateOpt),
            remoteEntry = null,
        )
        val createReq = CreateRequestDisplayInfo(
            title = "alex@example.org",
            subtitle = "Alex",
            type = CredentialType.PASSKEY,
            appName = "GitHub",
            typeIcon = bitwardenIcon,
            preferImmediatelyAvailableCredentials = false,
            appPreferredDefaultProviderId = null,
            userSetDefaultProviderIds = setOf("com.x8bit.bitwarden"),
            isAutoSelectRequest = false,
        )

        val bmp3 = screenshotRule.captureScreen("03_create_passkey_passwords") {
            SheetHost {
                CreationSelectionCard(
                    requestDisplayInfo = createReq,
                    enabledProviderList = listOf(bwEnabled, stavEnabled),
                    providerInfo = bwEnabled,
                    createOptionInfo = bwCreateOpt,
                    onOptionSelected = {},
                    onConfirm = {},
                    onMoreOptionsSelected = {},
                    onLog = {},
                )
            }
        }
        save("03_create_passkey_passwords", bmp3)

        // 4. Create More Options sheet (choose between Passwords and stavfido2!)
        val bmp4 = screenshotRule.captureScreen("04_create_more_options_bitwarden_stavfido2") {
            SheetHost {
                MoreOptionsSelectionCard(
                    requestDisplayInfo = createReq,
                    enabledProviderList = listOf(bwEnabled, stavEnabled),
                    disabledProviderList = null,
                    sortedCreateOptionsPairs = listOf(
                        bwCreateOpt to bwEnabled,
                        stavCreateOpt to stavEnabled,
                    ),
                    onBackCreationSelectionButtonSelected = {},
                    onOptionSelected = {},
                    onDisabledProvidersSelected = {},
                    onRemoteEntrySelected = {},
                    onLog = {},
                )
            }
        }
        save("04_create_more_options_bitwarden_stavfido2", bmp4)
    }
}
