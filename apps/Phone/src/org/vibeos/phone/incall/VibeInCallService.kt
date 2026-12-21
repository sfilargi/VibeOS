/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone.incall

import android.app.NotificationManager
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.Looper
import android.os.OutcomeReceiver
import android.os.PowerManager
import android.os.UserManager
import android.telecom.Call
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.InCallService
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.vibeos.phone.AndroidCallLogRepository
import org.vibeos.phone.NumberPresentation
import org.vibeos.phone.PhoneFormatting
import org.vibeos.phone.PhoneLookupMatch

/**
 * Privileged `android.telecom.InCallService` for VibePhone (`ROLE_DIALER`).
 *
 * - Direct-Boot aware (`android:directBootAware="true"`): works for incoming and emergency calls
 *   before FBE CE unlock without touching CE storage (`ContactsContract` lookup is skipped while
 *   `!UserManager.isUserUnlocked`).
 * - Keeps AOSP `TeleService` and `Telecom` untouched; delegates ringing/audio/DTMF/call control
 *   exclusively to Telecom APIs.
 * - Posts a `Notification.CallStyle` foreground notification (`FOREGROUND_SERVICE_TYPE_PHONE_CALL`)
 *   with `fullScreenIntent` for incoming calls and `setWhen(connectTimeMillis)` for active calls
 *   so SystemUI's `OngoingCallInteractor` renders green `"On a call  MM:SS"` in `VibeStatusLine`
 *   when `InCallActivity` is closed (`CloseKey`).
 * - Manages `PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK` matching AOSP Dialer: held whenever a
 *   live call is on the earpiece (even when `InCallActivity` is closed or stopped) and released
 *   on speaker/Bluetooth/headset switch, incoming ringing, or disconnect.
 */
class VibeInCallService : InCallService(), CallControlDelegate {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lookupExecutor = Executors.newSingleThreadExecutor()
    private val nextId = AtomicInteger(1)

    private val trackedCalls = mutableListOf<TrackedCall>()
    private val repository: CallStateRepository = CallStateRepository.instance

    private var availableEndpoints: List<CallEndpoint> = emptyList()
    private var currentEndpoint: CallEndpoint? = null
    private var isMuted: Boolean = false
    private var inForeground: Boolean = false
    private var proximityWakeLock: PowerManager.WakeLock? = null
    private val dtmfScheduler = DtmfToneScheduler(
        durationMs = DTMF_TONE_DURATION_MS,
        scheduleStop = { delayMs, task -> mainHandler.postDelayed(task, delayMs) },
        cancelStop = { task -> mainHandler.removeCallbacks(task) },
    )

    private data class TrackedCall(
        val id: String,
        val call: Call,
        val callback: Call.Callback,
        var lookupDone: Boolean = false,
        var contactName: String? = null,
        var contactLabel: String? = null,
        var fallbackConnectTimeMs: Long = 0L,
        var dtmfTones: String = "",
        var ringerSilenced: Boolean = false,
    )

    override fun onCreate() {
        super.onCreate()
        repository.attachDelegate(
            controlDelegate = this,
            onActivityVisibilityChanged = { updateProximityWakeLock() },
        )
    }

    override fun onDestroy() {
        dtmfScheduler.stopActive()
        releaseProximityWakeLock()
        for (tracked in trackedCalls.toList()) {
            try {
                tracked.call.unregisterCallback(tracked.callback)
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to unregister callback for ${tracked.id} in onDestroy", e)
            }
        }
        trackedCalls.clear()
        stopForegroundNotification()
        repository.updateCallState(null)
        repository.detachDelegate(this)
        lookupExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        val id = "call-${nextId.getAndIncrement()}"
        lateinit var tracked: TrackedCall
        val callback = object : Call.Callback() {
            override fun onStateChanged(c: Call, state: Int) {
                if (state == Call.STATE_ACTIVE && tracked.fallbackConnectTimeMs == 0L) {
                    tracked.fallbackConnectTimeMs = System.currentTimeMillis()
                }
                publishStateAndNotification()
            }

            override fun onDetailsChanged(c: Call, details: Call.Details) {
                if (!tracked.lookupDone) {
                    maybeStartContactLookup(tracked)
                }
                publishStateAndNotification()
            }
        }
        tracked = TrackedCall(id = id, call = call, callback = callback)
        if (call.details?.state == Call.STATE_ACTIVE) {
            tracked.fallbackConnectTimeMs = System.currentTimeMillis()
        }
        trackedCalls.add(tracked)
        call.registerCallback(callback, mainHandler)

        maybeStartContactLookup(tracked)
        publishStateAndNotification()
        launchInCallActivity(openKeypad = false)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        val idx = trackedCalls.indexOfFirst { it.call === call }
        if (idx >= 0) {
            val removed = trackedCalls.removeAt(idx)
            try {
                removed.call.unregisterCallback(removed.callback)
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to unregister callback for ${removed.id} in onCallRemoved", e)
            }
        }
        if (trackedCalls.isEmpty()) {
            dtmfScheduler.stopActive()
            releaseProximityWakeLock()
            stopForegroundNotification()
            repository.updateCallState(null)
        } else {
            publishStateAndNotification()
        }
    }

    override fun onBringToForeground(showDialpad: Boolean) {
        super.onBringToForeground(showDialpad)
        if (trackedCalls.isEmpty()) return
        if (showDialpad) {
            repository.requestOpenKeypad()
        }
        launchInCallActivity(openKeypad = showDialpad)
    }

    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        super.onCallEndpointChanged(callEndpoint)
        currentEndpoint = callEndpoint
        publishStateAndNotification()
    }

    override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) {
        super.onAvailableCallEndpointsChanged(availableEndpoints)
        this.availableEndpoints = availableEndpoints
        publishStateAndNotification()
    }

    override fun onMuteStateChanged(isMuted: Boolean) {
        super.onMuteStateChanged(isMuted)
        this.isMuted = isMuted
        publishStateAndNotification()
    }

    // --- CallControlDelegate ---

    override fun answer() {
        val primary = primaryTrackedCall()
        val target = when {
            primary != null && callPhase(primary) == ActiveCallPhase.INCOMING -> primary
            else -> waitingTrackedCall(primary)
        } ?: return
        try {
            target.call.answer(VideoProfile.STATE_AUDIO_ONLY)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to answer call ${target.id}", e)
        }
    }

    override fun decline() {
        val primary = primaryTrackedCall()
        val target = when {
            primary != null && callPhase(primary) == ActiveCallPhase.INCOMING -> primary
            else -> waitingTrackedCall(primary)
        } ?: return
        try {
            target.call.reject(Call.REJECT_REASON_DECLINED)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to decline call ${target.id}", e)
        }
    }

    override fun rejectWithMessage(message: String) {
        val primary = primaryTrackedCall()
        val target = when {
            primary != null && callPhase(primary) == ActiveCallPhase.INCOMING -> primary
            else -> waitingTrackedCall(primary)
        } ?: return
        try {
            target.call.reject(true, message)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to reject call ${target.id} with message", e)
        }
    }

    override fun answerWaitingCall() {
        val primary = primaryTrackedCall()
        val target = waitingTrackedCall(primary)
            ?: primary?.takeIf { callPhase(it) == ActiveCallPhase.INCOMING }
            ?: return
        try {
            target.call.answer(VideoProfile.STATE_AUDIO_ONLY)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to answer waiting call ${target.id}", e)
        }
    }

    override fun declineWaitingCall() {
        val primary = primaryTrackedCall()
        val target = waitingTrackedCall(primary)
            ?: primary?.takeIf { callPhase(it) == ActiveCallPhase.INCOMING }
            ?: return
        try {
            target.call.reject(Call.REJECT_REASON_DECLINED)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to decline waiting call ${target.id}", e)
        }
    }

    override fun swapCalls() {
        val primary = primaryTrackedCall() ?: return
        val held = heldTrackedCall(primary)
        if (held != null) {
            try {
                held.call.unhold()
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to unhold call ${held.id}", e)
            }
            return
        }
        when (callPhase(primary)) {
            ActiveCallPhase.HOLDING -> try {
                primary.call.unhold()
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to unhold primary call ${primary.id}", e)
            }
            ActiveCallPhase.ACTIVE -> {
                val details = primary.call.details
                when {
                    details?.can(Call.Details.CAPABILITY_SWAP_CONFERENCE) == true -> try {
                        primary.call.swapConference()
                    } catch (e: Throwable) {
                        Log.e(TAG, "Failed to swap conference on ${primary.id}", e)
                    }
                    details?.can(Call.Details.CAPABILITY_HOLD) == true -> try {
                        primary.call.hold()
                    } catch (e: Throwable) {
                        Log.e(TAG, "Failed to hold primary call ${primary.id}", e)
                    }
                }
            }
            else -> Unit
        }
    }

    override fun endHeldCall() {
        val held = heldTrackedCall() ?: return
        try {
            held.call.disconnect()
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to disconnect held call ${held.id}", e)
        }
    }

    override fun endCall() {
        val primary = primaryTrackedCall() ?: return
        try {
            primary.call.disconnect()
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to disconnect primary call ${primary.id}", e)
        }
    }

    override fun silenceRinger() {
        val primary = primaryTrackedCall()
        val telecom = getSystemService(TelecomManager::class.java)
        if (telecom == null) {
            Log.e(TAG, "TelecomManager unavailable; cannot silence ringer")
            return
        }
        try {
            telecom.silenceRinger()
            if (primary != null) {
                primary.ringerSilenced = true
            }
        } catch (e: Throwable) {
            Log.e(TAG, "TelecomManager.silenceRinger failed", e)
        }
        publishStateAndNotification()
    }

    override fun setCallMuted(muted: Boolean) {
        try {
            setMuted(muted)
        } catch (e: Throwable) {
            Log.e(TAG, "InCallService.setMuted($muted) failed", e)
        }
        // Only update this.isMuted from Telecom's authoritative onMuteStateChanged callback.
        publishStateAndNotification()
    }

    override fun setSpeaker(enabled: Boolean) {
        val target = selectTargetEndpoint(
            enableSpeaker = enabled,
            availableEndpoints = availableEndpoints,
        )
        if (target == null) {
            Log.w(TAG, "No target CallEndpoint for enableSpeaker=$enabled (available=${availableEndpoints.size})")
            return
        }
        try {
            requestCallEndpointChange(
                target,
                mainExecutor,
                object : OutcomeReceiver<Void, CallEndpointException> {
                    override fun onResult(result: Void?) {
                        currentEndpoint = target
                        publishStateAndNotification()
                    }

                    override fun onError(error: CallEndpointException) {
                        Log.e(
                            TAG,
                            "requestCallEndpointChange failed for endpointType=${target.endpointType}: ${error.message}",
                            error,
                        )
                        publishStateAndNotification()
                    }
                },
            )
        } catch (e: Throwable) {
            Log.e(TAG, "requestCallEndpointChange threw for endpointType=${target.endpointType}", e)
        }
    }

    override fun sendDtmfTone(digit: Char) {
        if (!InCallFormatting.isValidDtmfChar(digit)) return
        val primary = primaryTrackedCall() ?: return
        primary.dtmfTones += digit
        dtmfScheduler.play(
            playTone = { primary.call.playDtmfTone(digit) },
            stopTone = { primary.call.stopDtmfTone() },
        )
    }

    // --- Internal helpers ---

    private fun callPhase(tracked: TrackedCall): ActiveCallPhase =
        mapCallState(tracked.call.details?.state ?: Call.STATE_NEW)

    private fun primaryTrackedCall(): TrackedCall? {
        if (trackedCalls.isEmpty()) return null
        val phases = trackedCalls.map(::callPhase)
        val idx = InCallFormatting.selectPrimaryCallIndex(phases)
        return trackedCalls.getOrNull(idx) ?: trackedCalls.firstOrNull()
    }

    private fun waitingTrackedCall(primary: TrackedCall? = primaryTrackedCall()): TrackedCall? {
        if (trackedCalls.size < 2) return null
        val phases = trackedCalls.map(::callPhase)
        val primaryIdx = if (primary != null) trackedCalls.indexOf(primary) else -1
        val idx = InCallFormatting.selectWaitingCallIndex(phases, primaryIdx)
        return trackedCalls.getOrNull(idx)
    }

    private fun heldTrackedCall(primary: TrackedCall? = primaryTrackedCall()): TrackedCall? {
        if (trackedCalls.size < 2) return null
        val phases = trackedCalls.map(::callPhase)
        val primaryIdx = if (primary != null) trackedCalls.indexOf(primary) else -1
        val idx = InCallFormatting.selectHeldCallIndex(phases, primaryIdx)
        return trackedCalls.getOrNull(idx)
    }

    private fun buildSecondaryUiState(tracked: TrackedCall): SecondaryCallUiState {
        val details = tracked.call.details
        val phase = callPhase(tracked)
        val presentation = mapHandlePresentation(
            details?.handlePresentation ?: TelecomManager.PRESENTATION_ALLOWED,
        )
        val rawNumber = details?.handle?.schemeSpecificPart?.trim().orEmpty()
        val countryIso = AndroidCallLogRepository.resolveCountryIso(this)
        val formattedNumber = if (rawNumber.isNotEmpty() && presentation == NumberPresentation.ALLOWED) {
            if (!countryIso.isNullOrBlank()) {
                try {
                    PhoneNumberUtils.formatNumber(rawNumber, countryIso)?.takeIf { it.isNotBlank() }
                        ?: rawNumber
                } catch (e: Throwable) {
                    Log.w(TAG, "PhoneNumberUtils.formatNumber failed for countryIso=$countryIso", e)
                    rawNumber
                }
            } else {
                rawNumber
            }
        } else {
            ""
        }
        val fallbackName = details?.contactDisplayName?.takeIf { it.isNotBlank() }
            ?: details?.callerDisplayName?.takeIf { it.isNotBlank() }
        val contactName = tracked.contactName ?: fallbackName
        return SecondaryCallUiState(
            callId = tracked.id,
            phase = phase,
            rawNumber = rawNumber,
            formattedNumber = formattedNumber,
            presentation = presentation,
            contactName = contactName,
            contactLabel = tracked.contactLabel,
        )
    }

    private fun publishStateAndNotification() {
        val primary = primaryTrackedCall()
        if (primary == null) {
            releaseProximityWakeLock()
            stopForegroundNotification()
            repository.updateCallState(null)
            return
        }

        val details = primary.call.details
        val phase = callPhase(primary)
        val presentation = mapHandlePresentation(
            details?.handlePresentation ?: TelecomManager.PRESENTATION_ALLOWED,
        )
        val rawNumber = details?.handle?.schemeSpecificPart?.trim().orEmpty()
        val countryIso = AndroidCallLogRepository.resolveCountryIso(this)
        val formattedNumber = if (rawNumber.isNotEmpty() && presentation == NumberPresentation.ALLOWED) {
            if (!countryIso.isNullOrBlank()) {
                try {
                    PhoneNumberUtils.formatNumber(rawNumber, countryIso)?.takeIf { it.isNotBlank() }
                        ?: rawNumber
                } catch (e: Throwable) {
                    Log.w(TAG, "PhoneNumberUtils.formatNumber failed for countryIso=$countryIso", e)
                    rawNumber
                }
            } else {
                rawNumber
            }
        } else {
            ""
        }

        val fallbackName = details?.contactDisplayName?.takeIf { it.isNotBlank() }
            ?: details?.callerDisplayName?.takeIf { it.isNotBlank() }
        val contactName = primary.contactName ?: fallbackName
        val telecomConnectMs = details?.connectTimeMillis ?: 0L
        val connectTimeMs = when {
            telecomConnectMs > 0L -> telecomConnectMs
            phase == ActiveCallPhase.ACTIVE || phase == ActiveCallPhase.HOLDING -> primary.fallbackConnectTimeMs
            else -> 0L
        }
        val audioRoute = mapAudioRoute(currentEndpoint)
        val btName = if (audioRoute == AudioOutputRoute.BLUETOOTH) {
            currentEndpoint?.endpointName?.toString()?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val isEmergency = (details?.hasProperty(Call.Details.PROPERTY_EMERGENCY_CALLBACK_MODE) == true) ||
            (rawNumber.isNotEmpty() && isEmergencyNumberSafe(rawNumber))
        val waiting = waitingTrackedCall(primary)?.let(::buildSecondaryUiState)
        val held = heldTrackedCall(primary)?.let(::buildSecondaryUiState)

        val uiState = ActiveCallUiState(
            callId = primary.id,
            phase = phase,
            rawNumber = rawNumber,
            formattedNumber = formattedNumber,
            presentation = presentation,
            contactName = contactName,
            contactLabel = primary.contactLabel,
            connectTimeMillis = connectTimeMs,
            isMuted = isMuted,
            audioRoute = audioRoute,
            bluetoothDeviceName = btName,
            dtmfTones = primary.dtmfTones,
            ringerSilenced = primary.ringerSilenced,
            isEmergency = isEmergency,
            waitingCall = waiting,
            heldCall = held,
        )

        repository.updateCallState(uiState)
        if (phase == ActiveCallPhase.DISCONNECTED) {
            stopForegroundNotification()
        } else {
            postCallNotification(uiState)
        }
        updateProximityWakeLock()
    }

    private fun postCallNotification(state: ActiveCallUiState) {
        val notification = CallNotificationHelper.buildCallNotification(this, state)
        try {
            startForeground(
                CallNotificationHelper.CALL_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL,
            )
            inForeground = true
        } catch (e: Throwable) {
            Log.e(
                TAG,
                "startForeground(FOREGROUND_SERVICE_TYPE_PHONE_CALL) failed for call ${state.callId}",
                e,
            )
        }
        val waiting = state.waitingCall
        if (waiting != null) {
            val waitingNotif = CallNotificationHelper.buildWaitingCallNotification(this, waiting)
            try {
                getSystemService(NotificationManager::class.java)
                    ?.notify(CallNotificationHelper.WAITING_CALL_NOTIFICATION_ID, waitingNotif)
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to post waiting call notification", e)
            }
        } else {
            CallNotificationHelper.cancelWaitingCallNotification(this)
        }
    }

    private fun stopForegroundNotification() {
        if (inForeground) {
            try {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } catch (e: Throwable) {
                Log.w(TAG, "stopForeground failed", e)
            }
            inForeground = false
        }
        CallNotificationHelper.cancelCallNotification(this)
        CallNotificationHelper.cancelWaitingCallNotification(this)
    }

    private fun launchInCallActivity(openKeypad: Boolean) {
        val intent = InCallActivity.createIntent(this, openKeypad = openKeypad)
        try {
            startActivity(intent)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to launch InCallActivity (openKeypad=$openKeypad)", e)
        }
    }

    private fun maybeStartContactLookup(tracked: TrackedCall) {
        val details = tracked.call.details ?: return
        if (details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED) {
            tracked.lookupDone = true
            return
        }
        val rawNumber = details.handle?.schemeSpecificPart?.trim().orEmpty()
        if (rawNumber.isEmpty()) return
        val um = getSystemService(UserManager::class.java)
        if (um != null && !um.isUserUnlocked) {
            // Direct Boot (BFU): never touch CE ContactsProvider while locked.
            return
        }
        tracked.lookupDone = true
        val dialable = PhoneFormatting.extractDialableNumber(rawNumber)
        if (dialable.isEmpty()) return
        runCatching {
            lookupExecutor.execute {
                val match: PhoneLookupMatch? = runCatching {
                    val repo = AndroidCallLogRepository(applicationContext)
                    runBlocking { repo.lookupNumber(dialable) }
                }.getOrNull()
                if (match != null) {
                    mainHandler.post {
                        if (trackedCalls.any { it.id == tracked.id }) {
                            tracked.contactName = match.name
                            tracked.contactLabel = match.label
                            publishStateAndNotification()
                        }
                    }
                }
            }
        }
    }

    private fun updateProximityWakeLock() {
        val state = repository.callState.value
        val visible = repository.inCallActivityVisible.value
        val shouldHold = state != null && InCallFormatting.shouldAcquireProximityWakeLock(
            phase = state.phase,
            route = state.audioRoute,
            inCallUiVisible = visible,
        )
        if (shouldHold) {
            acquireProximityWakeLock()
        } else {
            releaseProximityWakeLock()
        }
    }

    private fun acquireProximityWakeLock() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        if (!pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
        val lock = proximityWakeLock ?: pm.newWakeLock(
            PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
            PROXIMITY_WAKE_LOCK_TAG,
        ).also { proximityWakeLock = it }
        if (!lock.isHeld) {
            try {
                lock.acquire()
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to acquire proximity WakeLock", e)
            }
        }
    }

    private fun releaseProximityWakeLock() {
        val lock = proximityWakeLock ?: return
        if (lock.isHeld) {
            try {
                lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to release proximity WakeLock", e)
            }
        }
    }

    private fun isEmergencyNumberSafe(number: String): Boolean = try {
        getSystemService(TelephonyManager::class.java)?.isEmergencyNumber(number) == true
    } catch (e: Throwable) {
        Log.w(TAG, "TelephonyManager.isEmergencyNumber failed", e)
        false
    }

    companion object {
        private const val TAG = "VibeInCallService"
        private const val PROXIMITY_WAKE_LOCK_TAG = "org.vibeos.phone:incall-proximity"
        private const val DTMF_TONE_DURATION_MS = 180L

        fun mapCallState(state: Int): ActiveCallPhase = when (state) {
            Call.STATE_RINGING,
            Call.STATE_SIMULATED_RINGING,
            -> ActiveCallPhase.INCOMING
            Call.STATE_DIALING,
            Call.STATE_CONNECTING,
            Call.STATE_NEW,
            Call.STATE_SELECT_PHONE_ACCOUNT,
            Call.STATE_PULLING_CALL,
            -> ActiveCallPhase.DIALING
            Call.STATE_ACTIVE -> ActiveCallPhase.ACTIVE
            Call.STATE_HOLDING -> ActiveCallPhase.HOLDING
            Call.STATE_DISCONNECTING -> ActiveCallPhase.DISCONNECTING
            Call.STATE_DISCONNECTED -> ActiveCallPhase.DISCONNECTED
            else -> ActiveCallPhase.DIALING
        }

        fun mapHandlePresentation(presentation: Int): NumberPresentation = when (presentation) {
            TelecomManager.PRESENTATION_RESTRICTED -> NumberPresentation.RESTRICTED
            TelecomManager.PRESENTATION_UNKNOWN -> NumberPresentation.UNKNOWN
            TelecomManager.PRESENTATION_PAYPHONE -> NumberPresentation.PAYPHONE
            else -> NumberPresentation.ALLOWED
        }

        fun mapAudioRoute(endpoint: CallEndpoint?): AudioOutputRoute = when (endpoint?.endpointType) {
            CallEndpoint.TYPE_SPEAKER -> AudioOutputRoute.SPEAKER
            CallEndpoint.TYPE_BLUETOOTH -> AudioOutputRoute.BLUETOOTH
            CallEndpoint.TYPE_WIRED_HEADSET -> AudioOutputRoute.WIRED_HEADSET
            CallEndpoint.TYPE_EARPIECE, null -> AudioOutputRoute.EARPIECE
            else -> AudioOutputRoute.UNKNOWN
        }

        /**
         * Selects the target [CallEndpoint] when toggling Speaker on or off.
         * Turning Speaker on targets `TYPE_SPEAKER`; turning it off prefers Bluetooth,
         * then wired headset, then earpiece.
         */
        fun selectTargetEndpoint(
            enableSpeaker: Boolean,
            availableEndpoints: List<CallEndpoint>,
        ): CallEndpoint? {
            if (availableEndpoints.isEmpty()) return null
            if (enableSpeaker) {
                return availableEndpoints.firstOrNull { it.endpointType == CallEndpoint.TYPE_SPEAKER }
            }
            val nonSpeakerPriority = intArrayOf(
                CallEndpoint.TYPE_BLUETOOTH,
                CallEndpoint.TYPE_WIRED_HEADSET,
                CallEndpoint.TYPE_EARPIECE,
            )
            for (type in nonSpeakerPriority) {
                val match = availableEndpoints.firstOrNull { it.endpointType == type }
                if (match != null) return match
            }
            return availableEndpoints.firstOrNull { it.endpointType != CallEndpoint.TYPE_SPEAKER }
        }
    }
}

/**
 * Coordinates DTMF play/stop pairing so rapid back-to-back digits always emit `stopDtmfTone()`
 * for the preceding tone before calling `playDtmfTone()` for the next digit.
 */
class DtmfToneScheduler(
    private val durationMs: Long,
    private val scheduleStop: (Long, Runnable) -> Unit,
    private val cancelStop: (Runnable) -> Unit,
) {
    private var pendingStop: Runnable? = null
    private var activeStopAction: (() -> Unit)? = null

    fun play(playTone: () -> Unit, stopTone: () -> Unit) {
        stopActive()
        try {
            playTone()
        } catch (e: Throwable) {
            Log.w("VibeInCallService", "playDtmfTone failed", e)
        }
        activeStopAction = stopTone
        lateinit var task: Runnable
        task = Runnable {
            if (pendingStop === task) {
                pendingStop = null
                val action = activeStopAction
                activeStopAction = null
                action?.let {
                    try {
                        it()
                    } catch (e: Throwable) {
                        Log.w("VibeInCallService", "stopDtmfTone failed", e)
                    }
                }
            }
        }
        pendingStop = task
        scheduleStop(durationMs, task)
    }

    fun stopActive() {
        pendingStop?.let { cancelStop(it) }
        pendingStop = null
        val action = activeStopAction
        activeStopAction = null
        action?.let {
            try {
                it()
            } catch (e: Throwable) {
                Log.w("VibeInCallService", "stopDtmfTone failed during stopActive", e)
            }
        }
    }
}
