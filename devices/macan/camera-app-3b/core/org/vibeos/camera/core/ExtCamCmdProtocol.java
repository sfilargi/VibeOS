// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

/**
 * Wire-format encoders for stock OnePlus {@code media.camera} transaction {@code 10015}
 * ({@code SEND_OPLUS_EXT_CAM_CMD}), verified against {@code OplusCamera.apk}
 * ({@code CamCmdUtil}, {@code BaseMode.java:10843-10886}, {@code yl/z.java:706-730}),
 * {@code vendor.oplus.hardware.sendextcamcmd-V1-service-impl.so}, and
 * {@code camera.oemlayer.v2.so} ({@code set_pre_capture_info} {@code 0x14d0a8},
 * {@code set_ui_event} {@code 0x14d768}).
 */
public final class ExtCamCmdProtocol {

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
            int raw = (featureType == FEATURE_TYPE_FORCE_FULL_ZSL)
                    ? multiFrameCount
                    : preCollectCount;
            return Math.max(0, raw);
        }
    }

    private ExtCamCmdProtocol() {}

    /** Parses the stock string config value for {@link #KEY_CAM_CMD_SUPPORT_VALUE}. */
    public static int parseSupportMask(String rawValue) {
        if (rawValue == null) {
            return 0;
        }
        String trimmed = rawValue.trim();
        if (trimmed.isEmpty()) {
            return 0;
        }
        try {
            int parsed = Integer.parseInt(trimmed);
            return Math.max(0, parsed);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Parses a raw byte[] vendor tag value for {@link #KEY_CAM_CMD_SUPPORT_VALUE}. */
    public static int parseSupportMask(byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length == 0) {
            return 0;
        }
        return rawBytes[0] & 0xFF;
    }

    /** Tests stock bitmask gate CamCmdUtil.a(int n) for 1-based bit index n. */
    public static boolean isCmdSupported(int supportMask, int oneBasedBit) {
        if (oneBasedBit < 1 || oneBasedBit > 31) {
            return false;
        }
        return ((supportMask >> (oneBasedBit - 1)) & 1) == 1;
    }

    /** Builds CMD_PRE_OPEN (ord 2) payload: {launchMode}. */
    public static int[] buildPreOpenPayload(int launchMode) {
        return new int[] {launchMode};
    }

    /** Builds CMD_OPLUS_IO_PRIORITY (ord 16) payload: {pid}; returns null if pid <= 0. */
    public static int[] buildIoPriorityPayload(int pid) {
        if (pid <= 0) {
            return null;
        }
        return new int[] {pid};
    }

    /**
     * Builds a 1-element CMD_UI_EVENT (ord 6) payload (e.g. DOUBLEFINGERZOOM_DOWN/UP).
     * Returns null if ordinal is outside HAL ZoomController's accepted [0..13] range.
     */
    public static int[] buildUiEventPayload(int uiEventOrdinal) {
        if (uiEventOrdinal < 0 || uiEventOrdinal > UI_EVENT_MAX_HAL_ACCEPTED) {
            return null;
        }
        return new int[] {uiEventOrdinal};
    }

    /**
     * Builds a 2-element CMD_UI_EVENT (ord 6) payload with float zoom ratio scaled by 10000
     * ({@code ZOOM_RATIO}, {@code TAPZOOM_DOWN/UP}, {@code EASE_START}).
     * Returns null if ordinal is outside [0..13] or zoomRatio is invalid.
     */
    public static int[] buildUiEventZoomPayload(int uiEventOrdinal, float zoomRatio) {
        if (uiEventOrdinal < 0
                || uiEventOrdinal > UI_EVENT_MAX_HAL_ACCEPTED
                || Float.isNaN(zoomRatio)
                || Float.isInfinite(zoomRatio)
                || zoomRatio <= 0.0f) {
            return null;
        }
        int scaled = Math.round(zoomRatio * UI_EVENT_ZOOM_SCALE);
        return new int[] {uiEventOrdinal, scaled};
    }

    /**
     * Builds the exact {@code 8 + k} int array for {@code CMD_PRE_EVLIST} (ord 3), matching
     * {@code BaseMode.java:10843-10871} and {@code camera.oemlayer.v2.so}
     * {@code set_pre_capture_info} ({@code 0x14d0a8..0x14d544}):
     *
     * <pre>
     * [0]         = 0 (header)
     * [1]         = multiFrameCount (captureNum; must be 1..12 and <= n - 3)
     * [2]         = effectivePreCollectCount (zslNum; forced to multiFrameCount when featureType == 3)
     * [3..3+k-1]  = captureEVList[0..k-1]
     * [n-5]       = livephotoEnable (default -1)
     * [n-4]       = featureType
     * [n-3]       = bracketMode
     * [n-2]       = (int)(previewTimestampNs >>> 32)
     * [n-1]       = (int)(previewTimestampNs)
     * </pre>
     *
     * <p>Returns {@code null} when pre-collection should not be sent (flash needed, zero
     * pre-collect count, empty EV list, or captureNum out of HAL bounds).
     */
    public static int[] buildPreEvListPayload(PreEvDecision decision, long previewTimestampNs) {
        // Stock BaseMode.java:10843 gates CMD_PRE_EVLIST on (0 == decision.identity && needFlash == 0).
        if (decision == null || decision.needFlash != 0 || decision.identity != 0L) {
            return null;
        }
        int effectiveZsl = decision.effectivePreCollectCount();
        if (effectiveZsl <= 0) {
            return null;
        }
        int captureNum = decision.multiFrameCount;
        int[] evList = decision.captureEvList;
        if (evList == null || evList.length == 0) {
            return null;
        }
        if (captureNum <= 0
                || captureNum > MAX_PRE_EV_CAPTURE_NUM
                || captureNum > evList.length) {
            return null;
        }

        int k = evList.length;
        int n = 8 + k;
        if (captureNum > n - 3) {
            return null;
        }

        int[] out = new int[n];
        out[0] = 0;
        out[1] = captureNum;
        out[2] = effectiveZsl;
        System.arraycopy(evList, 0, out, 3, k);
        out[n - 5] = decision.livephotoEnable;
        out[n - 4] = decision.featureType;
        out[n - 3] = decision.bracketMode;
        out[n - 2] = (int) (previewTimestampNs >>> 32);
        out[n - 1] = (int) previewTimestampNs;
        return out;
    }
}
