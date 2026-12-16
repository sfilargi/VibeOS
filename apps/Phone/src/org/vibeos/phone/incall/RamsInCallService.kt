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
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.vibeos.phone.AndroidCallLogRepository
import org.vibeos.phone.NumberPresentation
import org.vibeos.phone.PhoneFormatting
import org.vibeos.phone.PhoneLookupMatch

/**
 * Privileged `android.telecom.InCallService` for RamsPhone (`ROLE_DIALER`).
 *
 * - Direct-Boot aware (`android:directBootAware="true"`): works for incoming and emergency calls
 *   before FBE CE unlock without touching CE storage (`ContactsContract` lookup is skipped while
 *   `!UserManager.isUserUnlocked`).
 * - Keeps AOSP `TeleService` and `Telecom` untouched; delegates ringing/audio/DTMF/call control
 *   exclusively to Telecom APIs.
 * - Posts a `Notification.CallStyle` foreground notification (`FOREGROUND_SERVICE_TYPE_PHONE_CALL`)
 *   with `fullScreenIntent` for incoming calls and `setWhen(connectTimeMillis)` for active calls
 *   so SystemUI's `OngoingCallInteractor` renders green `"On a call  MM:SS"` in `RamsStatusLine`
 *   when `InCallActivity` is closed (`CloseKey`).
 * - Manages `PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK` only while `InCallActivity` is visible
 *   and audio is routed to the earpiece.
 */
class RamsInCallService : InCallService(), CallControlDelegate {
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
    private var pendingDtmfStop: Runnable? = null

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
        clearPendingDtmfStop()
        releaseProximityWakeLock()
        for (tracked in trackedCalls.toList()) {
            runCatching { tracked.call.unregisterCallback(tracked.callback) }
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
            runCatching { removed.call.unregisterCallback(removed.callback) }
        }
        if (trackedCalls.isEmpty()) {
            clearPendingDtmfStop()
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
        val primary = primaryTrackedCall() ?: return
        runCatching { primary.call.answer(VideoProfile.STATE_AUDIO_ONLY) }
    }

    override fun decline() {
        val primary = primaryTrackedCall() ?: return
        runCatching { primary.call.reject(Call.REJECT_REASON_DECLINED) }
    }

    override fun endCall() {
        val primary = primaryTrackedCall() ?: return
        runCatching { primary.call.disconnect() }
    }

    override fun silenceRinger() {
        val primary = primaryTrackedCall()
        if (primary != null) {
            primary.ringerSilenced = true
        }
        runCatching {
            getSystemService(TelecomManager::class.java)?.silenceRinger()
        }
        publishStateAndNotification()
    }

    override fun setCallMuted(muted: Boolean) {
        runCatching { setMuted(muted) }
        this.isMuted = muted
        publishStateAndNotification()
    }

    override fun setSpeaker(enabled: Boolean) {
        val target = selectTargetEndpoint(
            enableSpeaker = enabled,
            availableEndpoints = availableEndpoints,
        ) ?: return
        runCatching {
            requestCallEndpointChange(
                target,
                mainExecutor,
                object : OutcomeReceiver<Void, CallEndpointException> {
                    override fun onResult(result: Void?) {
                        currentEndpoint = target
                        publishStateAndNotification()
                    }

                    override fun onError(error: CallEndpointException) {
                        publishStateAndNotification()
                    }
                },
            )
        }
    }

    override fun sendDtmfTone(digit: Char) {
        if (!InCallFormatting.isValidDtmfChar(digit)) return
        val primary = primaryTrackedCall() ?: return
        primary.dtmfTones += digit
        clearPendingDtmfStop()
        runCatching { primary.call.playDtmfTone(digit) }
        val stopTask = Runnable {
            runCatching { primary.call.stopDtmfTone() }
        }
        pendingDtmfStop = stopTask
        mainHandler.postDelayed(stopTask, DTMF_TONE_DURATION_MS)
    }

    // --- Internal helpers ---

    private fun primaryTrackedCall(): TrackedCall? {
        if (trackedCalls.isEmpty()) return null
        val phases = trackedCalls.map { mapCallState(it.call.details?.state ?: Call.STATE_NEW) }
        val idx = InCallFormatting.selectPrimaryCallIndex(phases)
        return trackedCalls.getOrNull(idx) ?: trackedCalls.firstOrNull()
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
        val phase = mapCallState(details?.state ?: Call.STATE_NEW)
        val presentation = mapHandlePresentation(
            details?.handlePresentation ?: TelecomManager.PRESENTATION_ALLOWED,
        )
        val rawNumber = details?.handle?.schemeSpecificPart?.trim().orEmpty()
        val countryIso = Locale.getDefault().country.ifBlank { "GB" }
        val formattedNumber = if (rawNumber.isNotEmpty() && presentation == NumberPresentation.ALLOWED) {
            runCatching {
                PhoneNumberUtils.formatNumber(rawNumber, countryIso)?.takeIf { it.isNotBlank() }
                    ?: rawNumber
            }.getOrDefault(rawNumber)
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
        val startedFg = runCatching {
            startForeground(
                CallNotificationHelper.CALL_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL,
            )
            inForeground = true
            true
        }.getOrDefault(false)
        if (!startedFg) {
            runCatching {
                getSystemService(NotificationManager::class.java)
                    ?.notify(CallNotificationHelper.CALL_NOTIFICATION_ID, notification)
            }
        }
    }

    private fun stopForegroundNotification() {
        if (inForeground) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            inForeground = false
        }
        CallNotificationHelper.cancelCallNotification(this)
    }

    private fun launchInCallActivity(openKeypad: Boolean) {
        val intent = InCallActivity.createIntent(this, openKeypad = openKeypad)
        runCatching { startActivity(intent) }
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
            runCatching { lock.acquire() }
        }
    }

    private fun releaseProximityWakeLock() {
        val lock = proximityWakeLock ?: return
        if (lock.isHeld) {
            runCatching { lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY) }
        }
    }

    private fun clearPendingDtmfStop() {
        pendingDtmfStop?.let { mainHandler.removeCallbacks(it) }
        pendingDtmfStop = null
    }

    private fun isEmergencyNumberSafe(number: String): Boolean = runCatching {
        getSystemService(TelephonyManager::class.java)?.isEmergencyNumber(number) == true
    }.getOrDefault(false)

    companion object {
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
