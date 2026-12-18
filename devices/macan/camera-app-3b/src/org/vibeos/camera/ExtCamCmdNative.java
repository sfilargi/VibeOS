// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

/**
 * Thin JNI entry point for the Rust ExtCamCmd 10015 protocol core
 * ({@code libvibeos_extcamcmd_jni}).
 *
 * <p>Follows the {@code System.loadLibrary} pattern in
 * {@code packages/modules/NpuManager/service/java/com/android/server/npumanager/NpuAllocator.java}.
 */
public final class ExtCamCmdNative {

    // ---- Stock config/vendor key for ExtCamCmd support bitmask (CamCmdUtil.c()) ----
    public static final String KEY_CAM_CMD_SUPPORT_VALUE = "com.oplus.cam.cmd.support.value";

    // ---- IOplusCameraManager.Cmd ordinals (matching vendor/vibeos camera-ext compat shim) ----
    public static final int CMD_PRE_OPEN = 2;
    public static final int CMD_PRE_EVLIST = 3;
    public static final int CMD_UI_EVENT = 6;
    public static final int CMD_OPLUS_IO_PRIORITY = 16;

    // ---- CMD_PRE_OPEN (ordinal 2) launch modes ----
    public static final int PRE_OPEN_DEFAULT_MODE = 0;
    public static final int PRE_OPEN_MEMORY_MODE = 1;
    public static final int PRE_OPEN_DIRECT_MODE = 2;
    public static final int PRE_OPEN_PASS_MODE = 3;

    // ---- CMD_UI_EVENT (ordinal 6) ordinals accepted by ZoomController::SetUIEvent (0..13) ----
    public static final int UI_EVENT_ZOOM_RATIO = 0;
    public static final int UI_EVENT_TAPZOOM_DOWN = 1;
    public static final int UI_EVENT_TAPZOOM_UP = 2;
    public static final int UI_EVENT_DISCZOOM_EXPAND = 3;
    public static final int UI_EVENT_DISCZOOM_COLLAPSE = 4;
    public static final int UI_EVENT_DISCZOOM_VALUEDOWN = 5;
    public static final int UI_EVENT_DISCZOOM_VALUEUP = 6;
    public static final int UI_EVENT_DISCZOOM_POINTDOWN = 7;
    public static final int UI_EVENT_DISCZOOM_POINTUP = 8;
    public static final int UI_EVENT_DOUBLEFINGERZOOM_DOWN = 9;
    public static final int UI_EVENT_DOUBLEFINGERZOOM_UP = 10;
    public static final int UI_EVENT_SPRUCEZOOM_DOWN = 11;
    public static final int UI_EVENT_SPRUCEZOOM_UP = 12;
    public static final int UI_EVENT_EASE_START = 13;
    public static final int UI_EVENT_MAX_HAL_ACCEPTED = 13;

    /** Fixed-point scale factor in camera.oemlayer.v2.so set_ui_event (0xd4648 = 10000.0). */
    public static final float UI_EVENT_ZOOM_SCALE = 10000.0f;

    /** HAL validation cap in camera.oemlayer.v2.so set_pre_capture_info (0x14d204). */
    public static final int MAX_PRE_EV_CAPTURE_NUM = 12;

    /** Feature type 3 forces preCollectCount = multiFrameCount (BaseMode.java:10851). */
    public static final int FEATURE_TYPE_FORCE_FULL_ZSL = 3;

    static {
        System.loadLibrary("vibeos_extcamcmd_jni");
    }

    /** Snapshot of APS preview decision fields for CMD_PRE_EVLIST + setPreCaptureParams. */
    public static final class PreEvDecision {
        public final int multiFrameCount;
        public final int preCollectCount;
        public final int[] captureEvList;
        public final int livephotoEnable;
        public final int featureType;
        public final int bracketMode;
        public final int needFlash;
        public final int requestFormat;
        public final int turboRawScene;
        public final String[] algoFlags;
        public final boolean aiShutter;
        public final int[] sensorModeList;
        public final int masterPipeline;
        public final long identity;

        public PreEvDecision(
                int multiFrameCount,
                int preCollectCount,
                int[] captureEvList,
                int livephotoEnable,
                int featureType,
                int bracketMode,
                int needFlash,
                int requestFormat,
                int turboRawScene,
                String[] algoFlags,
                boolean aiShutter,
                int[] sensorModeList,
                int masterPipeline) {
            this(
                    multiFrameCount,
                    preCollectCount,
                    captureEvList,
                    livephotoEnable,
                    featureType,
                    bracketMode,
                    needFlash,
                    requestFormat,
                    turboRawScene,
                    algoFlags,
                    aiShutter,
                    sensorModeList,
                    masterPipeline,
                    0L);
        }

        public PreEvDecision(
                int multiFrameCount,
                int preCollectCount,
                int[] captureEvList,
                int livephotoEnable,
                int featureType,
                int bracketMode,
                int needFlash,
                int requestFormat,
                int turboRawScene,
                String[] algoFlags,
                boolean aiShutter,
                int[] sensorModeList,
                int masterPipeline,
                long identity) {
            this.multiFrameCount = multiFrameCount;
            this.preCollectCount = preCollectCount;
            this.captureEvList = captureEvList != null ? captureEvList.clone() : null;
            this.livephotoEnable = livephotoEnable;
            this.featureType = featureType;
            this.bracketMode = bracketMode;
            this.needFlash = needFlash;
            this.requestFormat = requestFormat;
            this.turboRawScene = turboRawScene;
            this.algoFlags = algoFlags != null ? algoFlags.clone() : null;
            this.aiShutter = aiShutter;
            this.sensorModeList = sensorModeList != null ? sensorModeList.clone() : null;
            this.masterPipeline = masterPipeline;
            this.identity = identity;
        }

        /** Effective pre-collect frame count after BaseMode.java:10851 rule. */
        public int effectivePreCollectCount() {
            return ExtCamCmdNative.effectivePreCollectCount(
                    multiFrameCount, preCollectCount, featureType);
        }
    }

    private ExtCamCmdNative() {}

    public static int parseSupportMask(String rawValue) {
        return nativeParseSupportMaskString(rawValue);
    }

    public static int parseSupportMask(byte[] rawBytes) {
        return nativeParseSupportMaskBytes(rawBytes);
    }

    private static native int nativeParseSupportMaskString(String rawValue);

    private static native int nativeParseSupportMaskBytes(byte[] rawBytes);

    public static native boolean isCmdSupported(int supportMask, int oneBasedBit);

    public static native int effectivePreCollectCount(
            int multiFrameCount, int preCollectCount, int featureType);

    public static native int[] buildPreOpenPayload(int launchMode);

    public static native int[] buildIoPriorityPayload(int pid);

    public static native int[] buildUiEventPayload(int uiEventOrdinal);

    public static native int[] buildUiEventZoomPayload(int uiEventOrdinal, float zoomRatio);

    public static int[] buildPreEvListPayload(PreEvDecision decision, long previewTimestampNs) {
        if (decision == null) {
            return null;
        }
        return nativeBuildPreEvListPayload(
                decision.multiFrameCount,
                decision.preCollectCount,
                decision.captureEvList,
                decision.livephotoEnable,
                decision.featureType,
                decision.bracketMode,
                decision.needFlash,
                decision.identity,
                previewTimestampNs);
    }

    private static native int[] nativeBuildPreEvListPayload(
            int multiFrameCount,
            int preCollectCount,
            int[] captureEvList,
            int livephotoEnable,
            int featureType,
            int bracketMode,
            int needFlash,
            long identity,
            long previewTimestampNs);
}
