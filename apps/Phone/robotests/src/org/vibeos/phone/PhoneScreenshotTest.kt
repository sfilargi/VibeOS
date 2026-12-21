/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onNodeWithText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.phone.incall.ActiveCallPhase
import org.vibeos.phone.incall.ActiveCallUiState
import org.vibeos.phone.incall.PhoneInCallScreen
import org.vibeos.phone.incall.PhoneIncomingScreen
import org.vibeos.phone.incall.PhoneVideoCallScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import kotlin.math.abs

/**
 * Captures all 17 VibeOS v5 Phone mockup screens through the production `RamsPhoneLib`
 * composables at reference phone resolution (`1272 x 2800 px` @ `480 dpi` / DPR 3)
 * for offline pixelmatch scoring against `design/mockups/<Name>.dc.html`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PhoneScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val mockupPeople = listOf(
        PhoneContactSummary(1, null, "Alex", "", "Alex", "+1 555 0117", "Mobile", false),
        PhoneContactSummary(2, null, "Ben", "", "Ben", "+1 555 0123", "Mobile", false),
        PhoneContactSummary(3, null, "Jonas", "", "Jonas", "+1 555 0131", "Mobile", false),
        PhoneContactSummary(4, null, "Leo", "", "Leo", "+1 555 0148", "Mobile", true),
        PhoneContactSummary(5, null, "Maya", "", "Maya", "+1 555 0156", "Mobile", true),
        PhoneContactSummary(6, null, "Mom", "", "Mom", "+1 555 0142", "Mobile", true),
        PhoneContactSummary(7, null, "Nina", "", "Nina", "+1 555 0163", "Mobile", false),
        PhoneContactSummary(8, null, "Omar", "", "Omar", "+1 555 0170", "Mobile", false),
        PhoneContactSummary(9, null, "Priya", "", "Priya", "+1 555 0175", "Mobile", true),
        PhoneContactSummary(10, null, "Rosa", "", "Rosa", "+1 555 0182", "Mobile", false),
        PhoneContactSummary(11, null, "Sam", "", "Sam", "+1 555 0189", "Mobile", false),
        PhoneContactSummary(12, null, "Tom", "", "Tom", "+1 555 0194", "Mobile", false),
    )

    private val mockupFavorites = listOf(
        PhoneContactSummary(6, null, "Mom", "", "Mom", "+1 555 0142", "Mobile", true),
        PhoneContactSummary(5, null, "Maya", "", "Maya", "+1 555 0156", "Mobile", true),
        PhoneContactSummary(9, null, "Priya", "", "Priya", "+1 555 0175", "Mobile", true),
        PhoneContactSummary(4, null, "Leo", "", "Leo", "+1 555 0148", "Mobile", true),
    )

    private val mockupFrequents = listOf(
        PhoneContactSummary(3, null, "Jonas", "", "Jonas", "+1 555 0131", "Mobile", false),
        PhoneContactSummary(11, null, "Sam", "", "Sam", "+1 555 0189", "Mobile", false),
        PhoneContactSummary(2, null, "Ben", "", "Ben", "+1 555 0123", "Work", false),
    )

    private val mockupRecentGroups = listOf(
        RecentDayGroup(
            "Today",
            listOf(
                recentItem(1, "Maya", CallKind.MISSED, "Missed \u00B7 2:05 PM", isNew = true),
                recentItem(2, "Priya", CallKind.OUTGOING, "Outgoing \u00B7 11:20 AM \u00B7 3 min"),
                recentItem(3, "Mom", CallKind.INCOMING, "Incoming \u00B7 8:10 AM \u00B7 4 min"),
            ),
        ),
        RecentDayGroup(
            "Yesterday",
            listOf(
                recentItem(4, "Mom (2)", CallKind.OUTGOING, "Outgoing \u00B7 6:40 PM \u00B7 12 min", target = "Mom"),
                recentItem(5, "Leo", CallKind.MISSED, "Missed \u00B7 5:30 PM", isNew = true),
                recentItem(6, "Sam", CallKind.INCOMING, "Incoming \u00B7 1:15 PM \u00B7 8 min"),
            ),
        ),
        RecentDayGroup(
            "Monday",
            listOf(
                recentItem(7, "Alex", CallKind.OUTGOING, "Outgoing \u00B7 4:02 PM \u00B7 2 min"),
                recentItem(8, "Mom", CallKind.OUTGOING, "Outgoing \u00B7 12:10 PM \u00B7 18 min"),
            ),
        ),
        RecentDayGroup(
            "Sunday",
            listOf(
                recentItem(9, "Omar", CallKind.MISSED, "Missed \u00B7 7:20 PM"),
                recentItem(10, "Jonas", CallKind.INCOMING, "Incoming \u00B7 10:45 AM \u00B7 21 min"),
            ),
        ),
        RecentDayGroup(
            "Earlier",
            listOf(
                recentItem(11, "Rosa", CallKind.OUTGOING, "Outgoing \u00B7 Dec 12 \u00B7 5 min"),
                recentItem(12, "Ben", CallKind.INCOMING, "Incoming \u00B7 Dec 11 \u00B7 1 min"),
                recentItem(13, "+1 555 0109", CallKind.MISSED, "Missed \u00B7 Dec 10"),
            ),
        ),
    )

    private val mockupVoicemails = listOf(
        VoicemailEntry(
            id = 1,
            number = "+1 555 0156",
            displayName = "Maya",
            detailLine = "Today \u00B7 2:06 PM \u00B7 0:32",
            durationSeconds = 32,
            transcription = "\u201CHi, it\u2019s Maya. Call me back when you can, it\u2019s about Saturday.\u201D",
            isNew = true,
        ),
        VoicemailEntry(
            id = 2,
            number = "+1 555 0148",
            displayName = "Leo",
            detailLine = "Yesterday \u00B7 5:31 PM \u00B7 0:18",
            durationSeconds = 18,
            isNew = true,
        ),
        VoicemailEntry(
            id = 3,
            number = "+1 555 0142",
            displayName = "Mom",
            detailLine = "Monday \u00B7 9:40 AM \u00B7 0:45",
            durationSeconds = 45,
            isNew = false,
        ),
        VoicemailEntry(
            id = 4,
            number = "+1 555 0109",
            displayName = "+1 555 0109",
            detailLine = "Dec 10 \u00B7 0:12",
            durationSeconds = 12,
            isNew = false,
        ),
    )

    private val mockupMomDetail = PhoneContactDetail(
        id = 6,
        firstName = "Mom",
        displayName = "Mom",
        phones = listOf(ContactLabeledValue("+1 555 0142", "Mobile")),
        emails = listOf(ContactLabeledValue("mom@example.com", "Home")),
        addresses = listOf(ContactLabeledValue("12 Elm Street", "Home")),
        birthday = "March 14",
        starred = true,
    )

    private val mockupCallDetailsHistory = listOf(
        CallDetailsHistoryItem(VibeIcons.PhoneMissed, "Missed call", "Today \u00B7 2:05 PM", isNew = true),
        CallDetailsHistoryItem(VibeIcons.PhoneOutgoing, "Outgoing", "Monday \u00B7 4:12 PM \u00B7 6 min"),
        CallDetailsHistoryItem(VibeIcons.PhoneIncoming, "Incoming", "Dec 9 \u00B7 7:30 PM \u00B7 14 min"),
        CallDetailsHistoryItem(VibeIcons.PhoneOutgoing, "Outgoing", "Dec 2 \u00B7 12:02 PM \u00B7 1 min"),
    )

    private fun recentItem(
        id: Long,
        name: String,
        kind: CallKind,
        detail: String,
        isNew: Boolean = false,
        target: String = name,
    ): RecentCallDisplayItem = RecentCallDisplayItem(
        primaryEntry = CallEntry(
            id = id,
            number = "+1 555 0100",
            formattedNumber = "+1 555 0100",
            contactName = if (name.startsWith("+")) null else target,
            kind = kind,
            timestampMillis = 0L,
            isRead = !isNew,
        ),
        nameWithCount = name,
        detailLine = detail,
        callTargetName = target,
        isNew = isNew,
    )

    private fun screens(): List<Pair<String, @Composable () -> Unit>> = listOf(
        "PhoneFavorites" to {
            VibeTheme {
                PhoneFavoritesScreen(
                    favorites = mockupFavorites,
                    frequents = mockupFrequents,
                    onHome = {},
                    onOpenSearch = {},
                    onOpenSettings = {},
                    onSelectTab = {},
                    onOpenDialpad = {},
                    onOpenContact = {},
                    onAddFavorite = {},
                    onMessageContact = {},
                    onCallContact = {},
                )
            }
        },
        "PhoneRecents" to {
            VibeTheme {
                PhoneRecentsScreen(
                    dayGroups = mockupRecentGroups,
                    deletedCallCount = 0,
                    onHome = {},
                    onOpenSearch = {},
                    onOpenSettings = {},
                    onSelectTab = {},
                    onOpenDialpad = {},
                    onOpenCallDetails = {},
                    onCallEntry = {},
                )
            }
        },
        "PhoneContacts" to {
            VibeTheme {
                PhoneContactsScreen(
                    contacts = mockupPeople,
                    displayOptions = PhoneDisplayOptions(),
                    onHome = {},
                    onOpenSearch = {},
                    onOpenSettings = {},
                    onSelectTab = {},
                    onOpenDialpad = {},
                    onCreateContact = {},
                    onOpenContact = {},
                )
            }
        },
        "PhoneVoicemail" to {
            VibeTheme {
                PhoneVoicemailScreen(
                    voicemails = mockupVoicemails,
                    onHome = {},
                    onOpenSearch = {},
                    onOpenSettings = {},
                    onSelectTab = {},
                    onOpenDialpad = {},
                    onCallBack = {},
                    onMessage = {},
                    onDeleteVoicemail = {},
                )
            }
        },
        "PhoneSearch" to {
            VibeTheme {
                PhoneSearchScreen(
                    contacts = mockupPeople,
                    initialQuery = "m",
                    onBack = {},
                    onOpenContact = {},
                    onCallNumber = {},
                )
            }
        },
        "PhoneDialpad" to {
            VibeTheme {
                PhoneDialpadScreen(
                    digits = "",
                    lookupState = DialLookupState.Empty,
                    onDigitsChange = {},
                    onCall = {},
                    onOpenMatchedContact = {},
                    onCreateContact = {},
                    onBack = {},
                    onMoreOptions = {},
                )
            }
        },
        "PhoneIncoming" to {
            VibeTheme {
                PhoneIncomingScreen(
                    call = ActiveCallUiState(
                        callId = "in-mom",
                        phase = ActiveCallPhase.INCOMING,
                        rawNumber = "+1 555 0142",
                        formattedNumber = "+1 555 0142",
                        contactName = "Mom",
                        contactLabel = "Mobile",
                    ),
                    onSilence = {},
                    onDecline = {},
                    onAnswer = {},
                )
            }
        },
        "PhoneInCall" to {
            VibeTheme {
                PhoneInCallScreen(
                    call = ActiveCallUiState(
                        callId = "act-mom",
                        phase = ActiveCallPhase.ACTIVE,
                        rawNumber = "+1 555 0142",
                        formattedNumber = "+1 555 0142",
                        contactName = "Mom",
                        contactLabel = "Mobile",
                        connectTimeMillis = 1_000L,
                    ),
                    elapsedText = "00:42",
                    showKeypad = false,
                    onShowKeypadChange = {},
                    onToggleMute = {},
                    onToggleSpeaker = {},
                    onAddCall = {},
                    onToggleHold = {},
                    onToggleVideo = {},
                    onDtmfDigit = {},
                    onEndCall = {},
                )
            }
        },
        "PhoneVideoCall" to {
            VibeTheme {
                PhoneVideoCallScreen(
                    callerName = "Mom",
                    elapsedText = "00:18",
                    isMuted = false,
                    isCameraOff = false,
                    onToggleMute = {},
                    onToggleCameraOff = {},
                    onFlipCamera = {},
                    onEndCall = {},
                )
            }
        },
        "PhoneCallDetails" to {
            VibeTheme {
                PhoneCallDetailsScreen(
                    callerName = "Maya",
                    callerSubtitle = "Mobile \u00B7 +1 555 0156",
                    historyItems = mockupCallDetailsHistory,
                    onBack = {},
                    onMoreOptions = {},
                    onCall = {},
                    onMessage = {},
                    onVideo = {},
                    onOpenContact = {},
                    onCopyNumber = {},
                    onEditBeforeCall = {},
                    onBlockNumber = {},
                    onDeleteCallHistory = {},
                )
            }
        },
        "PhoneContactDetails" to {
            VibeTheme {
                PhoneContactDetailsScreen(
                    contact = mockupMomDetail,
                    onBack = {},
                    onToggleFavorite = {},
                    onEdit = {},
                    onMoreOptions = {},
                    onCall = {},
                    onMessage = {},
                    onVideo = {},
                    onEmail = {},
                    onDirections = {},
                    onShareContact = {},
                    onAddEmergencyContact = {},
                    onCallHistory = {},
                    onBlockNumbers = {},
                    onDeleteContact = {},
                )
            }
        },
        "PhoneEditContact" to {
            VibeTheme {
                PhoneEditContactScreen(
                    initial = ContactFormDraft(
                        firstName = "Mom",
                        phone = "+1 555 0142",
                        email = "mom@example.com",
                        address = "12 Elm Street",
                        birthday = "March 14",
                    ),
                    onCancel = {},
                    onSave = {},
                )
            }
        },
        "PhoneNewContact" to {
            VibeTheme {
                PhoneNewContactScreen(
                    initialPhone = "",
                    onCancel = {},
                    onSave = {},
                )
            }
        },
        "PhoneSettings" to {
            VibeTheme {
                PhoneSettingsScreen(
                    blockedSummary = "2 numbers \u00B7 unknown callers allowed",
                    onBack = {},
                    onOpenDisplayOptions = {},
                    onOpenSoundsAndVibration = {},
                    onOpenQuickResponses = {},
                    onOpenCallingAccounts = {},
                    onOpenBlockedNumbers = {},
                    onOpenVoicemailSettings = {},
                    onOpenAccessibility = {},
                )
            }
        },
        "PhoneDisplayOptions" to {
            VibeTheme {
                PhoneDisplayOptionsScreen(
                    options = PhoneDisplayOptions(),
                    onUpdateOptions = {},
                    onBack = {},
                )
            }
        },
        "PhoneQuickResponses" to {
            VibeTheme {
                PhoneQuickResponsesScreen(
                    responses = AndroidPhoneSettingsStore.DEFAULT_QUICK_RESPONSES,
                    onSaveResponses = {},
                    onBack = {},
                )
            }
        },
        "PhoneBlockedNumbers" to {
            VibeTheme {
                PhoneBlockedNumbersScreen(
                    blockUnknown = false,
                    blockedNumbers = listOf(
                        BlockedNumberEntry(1L, "+1 555 0109"),
                        BlockedNumberEntry(2L, "+1 555 0111"),
                    ),
                    onToggleBlockUnknown = {},
                    onAddBlockedNumber = {},
                    onUnblockNumber = {},
                    onBack = {},
                )
            }
        },
    )

    @Test
    fun captureAllPhoneV5Screens() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val selected = screens().filter { (name, _) -> filter == null || name in filter }
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        var captured = 0
        for ((name, content) in selected) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(name = name, outputDir = outDir, content = content)
            assertEquals(RamsScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
            bmp.recycle()
            captured++
        }
        assertEquals(selected.size, captured)
    }

    @Test
    fun phoneRecentsFilterPillsStayPinnedAndOpaqueOnScroll() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        screenshotRule.composeRule.mainClock.autoAdvance = false
        val bmpTop = screenshotRule.captureScreen(name = null) {
            VibeTheme {
                PhoneRecentsScreen(
                    dayGroups = mockupRecentGroups,
                    onHome = {},
                    onOpenSearch = {},
                    onOpenSettings = {},
                    onSelectTab = {},
                    onOpenDialpad = {},
                    onOpenCallDetails = {},
                    onCallEntry = {},
                    scrollState = ScrollState(initial = 0),
                )
            }
        }
        val allBefore = screenshotRule.composeRule.onNodeWithText("All").fetchSemanticsNode().boundsInRoot
        val missedBefore = screenshotRule.composeRule.onNodeWithText("Missed").fetchSemanticsNode().boundsInRoot
        val todayBefore = screenshotRule.composeRule.onNodeWithText("Today").fetchSemanticsNode().boundsInRoot
        try {
            assertEquals("Pinned filter pills must start at headerHeight (104 dp)", 312f, missedBefore.top, 1.5f)
            val mx = ((missedBefore.left + missedBefore.right) / 2f).toInt()
            val topSum = brightestRgbSum(bmpTop, mx, missedBefore.top.toInt(), missedBefore.top.toInt() + 8)
            val botSum = brightestRgbSum(bmpTop, mx, missedBefore.bottom.toInt() - 8, missedBefore.bottom.toInt())
            assertTrue("Missed pill top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("Missed pill top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            bmpTop.recycle()
        }

        // Scroll call history directly behind the pinned "All" / "Missed" filter pills.
        val bmpScrolled = screenshotRule.captureScreen(name = "PhoneRecentsScrolled") {
            VibeTheme {
                PhoneRecentsScreen(
                    dayGroups = mockupRecentGroups,
                    onHome = {},
                    onOpenSearch = {},
                    onOpenSettings = {},
                    onSelectTab = {},
                    onOpenDialpad = {},
                    onOpenCallDetails = {},
                    onCallEntry = {},
                    scrollState = ScrollState(initial = 520),
                )
            }
        }
        try {
            val allAfter = screenshotRule.composeRule.onNodeWithText("All").fetchSemanticsNode().boundsInRoot
            val missedAfter = screenshotRule.composeRule.onNodeWithText("Missed").fetchSemanticsNode().boundsInRoot
            val todayAfter = screenshotRule.composeRule.onNodeWithText("Today").fetchSemanticsNode().boundsInRoot

            assertEquals(allBefore.top, allAfter.top, 0.5f)
            assertEquals(missedBefore.top, missedAfter.top, 0.5f)
            assertTrue("Recents list must scroll upward under pinned filter pills", todayAfter.top < todayBefore.top - 400f)

            // Selected "All" pill interior must be opaque cream (#F4ECDB).
            assertEquals(
                "Selected All pill interior must be opaque cream",
                0xFFF4ECDB.toInt(),
                bmpScrolled.getPixel(((allAfter.left + allAfter.right) / 2f).toInt(), (allAfter.top + 16f).toInt()),
            )
            // Unselected "Missed" pill interior must be opaque black (#000000).
            assertEquals(
                "Unselected Missed pill interior must be opaque black",
                Color.BLACK,
                bmpScrolled.getPixel(((missedAfter.left + missedAfter.right) / 2f).toInt(), (missedAfter.top + 16f).toInt()),
            )
        } finally {
            bmpScrolled.recycle()
        }
    }

    private fun brightestRgbSum(bmp: Bitmap, x: Int, y0: Int, y1: Int): Int =
        (y0 until y1).maxOf { y ->
            val px = bmp.getPixel(x, y)
            Color.red(px) + Color.green(px) + Color.blue(px)
        }
}
