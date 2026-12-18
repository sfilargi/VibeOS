/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.charging

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.vibeos.ui.theme.VibeTheme
import org.vibeos.rams.design.ComposeViewOwner

/**
 * VibeOS v5 system-overlay dialog hosting [ChargingAlertCard] through [ComposeViewOwner]
 * (same pattern as `vendor/vibeos/ui/systemui/.../RamsPowerMenu.kt:332-354`).
 *
 * Replaces `AlertDialog.Builder(..., Theme_DeviceDefault_Dialog_Alert_DayNight)` for
 * `Protection` notify-code dialogs (`TYPE_SYSTEM_ALERT`) and `Thermal` high-temperature
 * shutdown countdown (`TYPE_KEYGUARD_DIALOG`).
 */
class VibeSystemDialog private constructor(
    context: Context,
    title: String?,
    initialMessage: String,
    positiveLabel: String,
    negativeLabel: String?,
    onPositive: Runnable?,
    onNegative: Runnable?,
    cancelable: Boolean,
    urgent: Boolean,
    windowType: Int,
) {
    private val messageState = mutableStateOf(initialMessage.trim())
    private val owner = ComposeViewOwner().apply { onCreate() }
    private val dialog: Dialog

    init {
        val themedContext = ContextThemeWrapper(context, R.style.Theme_VibeOSCharging)
        dialog = Dialog(themedContext).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setCancelable(cancelable)
            setCanceledOnTouchOutside(cancelable)
        }

        val composeView = owner.createComposeView(
            context = themedContext,
            strategy = ViewCompositionStrategy.DisposeOnDetachedFromWindow,
        ) {
            VibeTheme {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VibeTheme.dimens.pageMargin),
                ) {
                    ChargingAlertCard(
                        title = title,
                        message = messageState.value,
                        positiveLabel = positiveLabel,
                        negativeLabel = negativeLabel,
                        urgent = urgent,
                        onPositive = {
                            dialog.dismiss()
                            onPositive?.run()
                        },
                        onNegative = {
                            dialog.dismiss()
                            onNegative?.run()
                        },
                    )
                }
            }
        }

        dialog.window?.let { w ->
            w.setType(windowType)
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setDimAmount(0.72f)
            owner.attachTo(w.decorView)
        }
        dialog.setContentView(composeView)
        dialog.window?.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
        )
        dialog.window?.setGravity(Gravity.CENTER)

        dialog.setOnShowListener {
            owner.onResume()
        }
        dialog.setOnDismissListener {
            owner.onPause()
            owner.onStop()
            dialog.window?.decorView?.let { owner.detachFrom(it) }
            owner.onDestroy()
        }
    }

    fun show() {
        dialog.show()
    }

    fun setMessage(message: String) {
        messageState.value = message.trim()
    }

    fun dismiss() {
        if (dialog.isShowing) {
            dialog.dismiss()
        }
    }

    companion object {
        @JvmStatic
        fun show(
            context: Context,
            title: String?,
            message: String,
            positiveLabel: String,
            negativeLabel: String?,
            onPositive: Runnable?,
            onNegative: Runnable?,
            cancelable: Boolean,
            urgent: Boolean,
            windowType: Int,
        ): VibeSystemDialog {
            val d = VibeSystemDialog(
                context = context,
                title = title,
                initialMessage = message,
                positiveLabel = positiveLabel,
                negativeLabel = negativeLabel,
                onPositive = onPositive,
                onNegative = onNegative,
                cancelable = cancelable,
                urgent = urgent,
                windowType = windowType,
            )
            d.show()
            return d
        }
    }
}
