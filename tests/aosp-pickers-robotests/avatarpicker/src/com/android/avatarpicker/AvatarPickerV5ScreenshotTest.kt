/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.avatarpicker

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import androidx.compose.material3.ExperimentalMaterial3Api
import com.android.avatarpicker.domain.CAMERA
import com.android.avatarpicker.domain.DEFAULT_ICON
import com.android.avatarpicker.domain.GroupedSelectableItemsUseCase
import com.android.avatarpicker.domain.PHOTO_PICKER
import com.android.avatarpicker.ui.AdaptivePane
import com.android.avatarpicker.ui.ResultHandler
import com.android.avatarpicker.ui.bottombar.BottomActionBar
import com.android.avatarpicker.ui.details.DetailsList
import com.android.avatarpicker.ui.details.DetailsViewModel
import com.android.avatarpicker.ui.details.items.ItemViewComposerImpl
import com.android.avatarpicker.ui.details.items.ResourceViewModel
import com.android.avatarpicker.ui.details.items.SelectableType
import com.android.avatarpicker.ui.details.items.UiState
import com.android.avatarpicker.ui.info.InfoCard
import com.android.avatarpicker.ui.info.InfoViewModel
import com.android.avatarpicker.ui.theme.AvatarPickerTheme
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class AvatarPickerV5ScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val outDir: File
        get() = File(RamsScreenshotRule.resolveOutputDir(), "v36-aosp-pickers/avatarpicker").apply {
            mkdirs()
        }

    private class FakeResultHandler : ResultHandler {
        private var selected: SelectableType? = null
        override val uiState = MutableStateFlow<UiState>(UiState.None())
        override fun <T : SelectableType> onSelect(result: T) {
            selected?.unselect()
            selected = result
            result.select()
            uiState.value = UiState.Success(result)
        }
        override fun getSelected(): SelectableType? = selected
        override fun onLoading() {
            uiState.value = UiState.Loading()
        }
        override fun onError(exception: Exception) {
            uiState.value = UiState.Error(exception)
        }
        override fun unselect() {
            selected?.unselect()
            selected = null
            uiState.value = UiState.None()
        }
        override fun toResultIntent(context: Context): Intent = Intent()
        override fun getContentUri(): Uri = Uri.EMPTY
        override fun getTempFile(): File = File("/tmp/avatar_tmp.png")
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun captureAvatarPickerV5Screens() {
        val cameraItem = ResourceViewModel(CAMERA, R.drawable.ic_avatar_take_photo, R.string.user_image_take_photo, null)
        val photoItem = ResourceViewModel(PHOTO_PICKER, R.drawable.ic_avatar_choose_photo, R.string.user_image_choose_photo, null)
        val iconItems = listOf(0xFFF4ECDB.toInt(), 0xFFF26B1F.toInt(), 0xFFB3ABA0.toInt(), 0xFF706B64.toInt()).map { color ->
            ResourceViewModel(DEFAULT_ICON, R.drawable.ic_account_circle_filled, R.string.default_user_icon_description, color)
        }
        val useCase = object : GroupedSelectableItemsUseCase {
            override suspend operator fun invoke(): List<List<SelectableType>> = listOf(listOf(cameraItem, photoItem), iconItems)
            override suspend fun description(): String = "Choose a profile picture"
        }
        val infoVm = InfoViewModel(useCase, R.drawable.ic_account_circle_outline, R.string.avatar_picker_title)
        val resultHandler = FakeResultHandler()
        val detailsVm = DetailsViewModel(useCase, resultHandler)
        val composer = ItemViewComposerImpl()

        val bmp1 = screenshotRule.captureScreen("01_avatar_picker_unselected") {
            AvatarPickerTheme {
                AdaptivePane(
                    showOnePane = true,
                    columns = 4,
                    startPane = { InfoCard(infoVm) },
                    endPane = { it.DetailsList(detailsVm, composer, 4) },
                    bottom = { BottomActionBar(doneEndabled = false, onSuccess = {}, onFail = {}) },
                )
            }
        }
        assertEquals(1272, bmp1.width)
        assertEquals(2800, bmp1.height)
        assertEquals(Color.BLACK, bmp1.getPixel(4, 4))
        screenshotRule.savePng(bmp1, File(outDir, "01_avatar_picker_unselected.png"))

        resultHandler.onSelect(iconItems.first())
        val bmp2 = screenshotRule.captureScreen("02_avatar_picker_selected") {
            AvatarPickerTheme {
                AdaptivePane(
                    showOnePane = true,
                    columns = 4,
                    startPane = { InfoCard(infoVm) },
                    endPane = { it.DetailsList(detailsVm, composer, 4) },
                    bottom = { BottomActionBar(doneEndabled = true, onSuccess = {}, onFail = {}) },
                )
            }
        }
        assertEquals(Color.BLACK, bmp2.getPixel(4, 4))
        screenshotRule.savePng(bmp2, File(outDir, "02_avatar_picker_selected.png"))
        assertTrue(File(outDir, "02_avatar_picker_selected.png").length() > 1000L)
    }
}
