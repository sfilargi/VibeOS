// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

/**
 * Pure-Java hardware node bitmask and coordinate parser for {@code IOplusTouch}
 * on OnePlus 15R (macan), keeping Tap-to-Wake and Tap-to-Check-Phone logic
 * host-testable without Android or Rust JNI dependencies.
 */
public final class TapToWakeLogic {
    public static final int GESTURE_DOUBLE_TAP = 1;
    public static final int GESTURE_SINGLE_TAP = 16;

    /** Node 21 bitmask bits (vendor.oplus.hardware.touch.IOplusTouch). */
    public static final int MASK_DOUBLE_TAP = 0x2;
    public static final int MASK_SINGLE_TAP = 0x10000;

    /** Node 39 capability bit indicating firmware supports single-tap mode. */
    public static final int NODE39_SINGLE_TAP_BIT = 0x10000;

    /** Double-tap synthesis window (ms) when panel runs in single-tap mode. */
    public static final long DOUBLE_TAP_WINDOW_MS = 500L;
    public static final float TWO_TAP_DISTANCE_MM = 5.0f;
    public static final float DEFAULT_SAME_POINT_DISTANCE_SQ = 1000.0f;

    public static final class GestureEvent {
        public final int type;
        public final int x;
        public final int y;
        public final boolean hasPoint;

        public GestureEvent(int type, int x, int y, boolean hasPoint) {
            this.type = type;
            this.x = x;
            this.y = y;
            this.hasPoint = hasPoint;
        }
    }

    public static final class SingleTapSynthesizer {
        private final float mMaxDistSq;
        private boolean mHasFirst;
        private int mFirstX;
        private int mFirstY;
        private boolean mFirstHasPoint;
        private long mFirstTimeMs;

        public SingleTapSynthesizer(float maxDistSq) {
            mMaxDistSq = maxDistSq;
        }

        public void clear() {
            mHasFirst = false;
        }

        public void expire(long firstTimeMs) {
            if (mHasFirst && mFirstTimeMs == firstTimeMs) {
                mHasFirst = false;
            }
        }

        /** Returns true if this single tap completes a synthesized double tap. */
        public boolean onSingleTap(int x, int y, boolean hasPoint, long nowMs, boolean doubleTapEnabled) {
            if (!doubleTapEnabled) {
                mHasFirst = false;
                return false;
            }
            if (mHasFirst && (nowMs - mFirstTimeMs) <= DOUBLE_TAP_WINDOW_MS) {
                boolean near = !mFirstHasPoint || !hasPoint;
                if (!near) {
                    float dx = x - mFirstX;
                    float dy = y - mFirstY;
                    near = (dx * dx + dy * dy) <= mMaxDistSq;
                }
                if (near) {
                    mHasFirst = false;
                    return true;
                }
            }
            mHasFirst = true;
            mFirstX = x;
            mFirstY = y;
            mFirstHasPoint = hasPoint;
            mFirstTimeMs = nowMs;
            return false;
        }
    }

    private TapToWakeLogic() {}

    public static Integer parseHex(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.startsWith("0x") || s.startsWith("0X")) {
            s = s.substring(2);
        }
        if (s.isEmpty()) {
            return null;
        }
        try {
            return (int) Long.parseLong(s, 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Node 39 ({@code gesture_support}) as stock
     * {@code BlackScreenGestureUtil.hasSupportAodMediaGestureConfig} reads it: the first
     * comma-separated field, in decimal, must have bit {@code 0x10000} set. macan returns
     * {@code "65536,"}; reading it as hex (v37 rewrite) lost single tap.
     */
    public static boolean supportsSingleTapNode39(String raw) {
        if (raw == null) {
            return false;
        }
        String s = raw.trim();
        int comma = s.indexOf(',');
        if (comma >= 0) {
            s = s.substring(0, comma).trim();
        }
        if (s.isEmpty()) {
            return false;
        }
        try {
            return (Integer.parseInt(s) & NODE39_SINGLE_TAP_BIT) != 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public static boolean isSingleTapActive(boolean aodAlwaysOn, boolean dozeTapGesture,
            boolean panelSupportsSingleTap) {
        return panelSupportsSingleTap && (dozeTapGesture || aodAlwaysOn);
    }

    public static boolean shouldArmGestureEnable(boolean doubleTap, boolean singleTapActive) {
        return doubleTap || singleTapActive;
    }

    /**
     * Computes the IOplusTouch node 21 bitmask.
     * Single-tap firmware mode (0x10000) supersedes double-tap (0x2); double-tap is
     * synthesized in software when both single-tap and double-tap are active.
     */
    public static int computeGestureMask(boolean doubleTap, boolean singleTapActive) {
        if (singleTapActive) {
            return MASK_SINGLE_TAP;
        }
        return doubleTap ? MASK_DOUBLE_TAP : 0;
    }

    /** Parses IOplusTouch node 2 ("type,x:y,..."). */
    public static GestureEvent parseGestureEvent(String raw) {
        if (raw == null) {
            return new GestureEvent(-1, 0, 0, false);
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return new GestureEvent(-1, 0, 0, false);
        }
        String[] parts = s.split(",");
        int type;
        try {
            type = Integer.parseInt(parts[0].trim());
        } catch (NumberFormatException e) {
            return new GestureEvent(-1, 0, 0, false);
        }
        if (parts.length > 1) {
            String[] xy = parts[1].trim().split(":");
            if (xy.length >= 2) {
                try {
                    int x = Integer.parseInt(xy[0].trim());
                    int y = Integer.parseInt(xy[1].trim());
                    return new GestureEvent(type, x, y, true);
                } catch (NumberFormatException ignored) {
                    // Fall through with no point.
                }
            }
        }
        return new GestureEvent(type, 0, 0, false);
    }
}
