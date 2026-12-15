// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import java.util.Objects;

/**
 * Plain-Java logic for stock OnePlus screen-off drawn gestures on macan (W4.5, host-testable,
 * no Android dependencies).
 *
 * <p>Covers node 21 bitmask calculation, action encoding/decoding for customizable gestures
 * ({@code ^}, {@code M}, {@code W}), wake/keyguard/deferral policies, active-music gating, and
 * flashlight strength validation. See {@code review/drawn-gestures-spec-2026-12-14.md}.
 */
final class DrawnGestureLogic {
    private DrawnGestureLogic() {}

    // --- Stock node 2 gesture type IDs (da.b.e / syna_get_gesture) ---

    /** V (UP_VEE, tip down) -> toggle flashlight. */
    static final int TYPE_V = 2;
    /** ^ (DOWN_VEE, tip up) -> customizable gesture. */
    static final int TYPE_UP_V = 3;
    /** > (LEFT_VEE, tip right, "Right arrow") -> next track (KEYCODE_MEDIA_NEXT). */
    static final int TYPE_RIGHT_ARROW = 4;
    /** < (RIGHT_VEE, tip left, "Left arrow") -> previous track (KEYCODE_MEDIA_PREVIOUS). */
    static final int TYPE_LEFT_ARROW = 5;
    /** O (CIRCLE) -> open camera. */
    static final int TYPE_O = 6;
    /** || (DOUBLE_SWIP, two-finger vertical swipe) -> play/pause (KEYCODE_MEDIA_PLAY_PAUSE). */
    static final int TYPE_DOUBLE_SWIPE = 7;
    /** M -> customizable gesture. */
    static final int TYPE_M = 12;
    /** W -> customizable gesture. */
    static final int TYPE_W = 13;
    /** Heart (com.oplus.cupid, absent on macan; constant documented for completeness). */
    static final int TYPE_HEART = 17;
    /** Note (stylus screen-off note, unsupported on macan / dropped by libs3910.so). */
    static final int TYPE_NOTE = 18;

    // --- Stock node 21 bitmask bits (1 << type) ---

    static final int MASK_V = 1 << TYPE_V;                     // 0x0004 (4)
    static final int MASK_UP_V = 1 << TYPE_UP_V;               // 0x0008 (8)
    static final int MASK_RIGHT_ARROW = 1 << TYPE_RIGHT_ARROW; // 0x0010 (16)
    static final int MASK_LEFT_ARROW = 1 << TYPE_LEFT_ARROW;   // 0x0020 (32)
    static final int MASK_O = 1 << TYPE_O;                     // 0x0040 (64)
    static final int MASK_DOUBLE_SWIPE = 1 << TYPE_DOUBLE_SWIPE; // 0x0080 (128)
    /** Combined music-control bitmask (||, <, >) = 0xB0 (176). */
    static final int MASK_MUSIC = MASK_RIGHT_ARROW | MASK_LEFT_ARROW | MASK_DOUBLE_SWIPE;
    static final int MASK_M = 1 << TYPE_M;                     // 0x1000 (4096)
    static final int MASK_W = 1 << TYPE_W;                     // 0x2000 (8192)
    /** All drawn-gesture bits managed on macan (strictly disjoint from SystemUI 0x810002). */
    static final int DRAWN_MASK_ALL =
            MASK_V | MASK_UP_V | MASK_MUSIC | MASK_O | MASK_M | MASK_W;

    /** Stock ScreenOffGestureService$v delay (ms) after USER_PRESENT before running deferred action. */
    static final long USER_PRESENT_DELAY_MS = 100L;

    /** Stock SpecialAction.m() delay (ms) when toggling torch while camera is top activity. */
    static final long CAMERA_TOP_TORCH_DELAY_MS = 1_000L;

    /** Stock wake reason string passed to PowerManager.wakeUp (ScreenOffGestureService.A1). */
    static final String WAKE_REASON_BLACK_GESTURE = "blackGestureWake";

    private static final String PREFIX_UNLOCK = "unlock";
    private static final String PREFIX_APP = "app:";
    private static final String PREFIX_CALL = "call:";

    enum ActionKind {
        NONE,
        CAMERA,
        FLASHLIGHT,
        MUSIC_PLAY_PAUSE,
        MUSIC_NEXT,
        MUSIC_PREVIOUS,
        UNLOCK,
        CALL,
        OPEN_APP,
    }

    /** Immutable description of a drawn-gesture action. */
    static final class ActionSpec {
        static final ActionSpec NONE = new ActionSpec(ActionKind.NONE, "", "");
        static final ActionSpec CAMERA = new ActionSpec(ActionKind.CAMERA, "", "");
        static final ActionSpec FLASHLIGHT = new ActionSpec(ActionKind.FLASHLIGHT, "", "");
        static final ActionSpec MUSIC_PLAY_PAUSE =
                new ActionSpec(ActionKind.MUSIC_PLAY_PAUSE, "", "");
        static final ActionSpec MUSIC_NEXT = new ActionSpec(ActionKind.MUSIC_NEXT, "", "");
        static final ActionSpec MUSIC_PREVIOUS = new ActionSpec(ActionKind.MUSIC_PREVIOUS, "", "");
        static final ActionSpec UNLOCK = new ActionSpec(ActionKind.UNLOCK, "", "");

        final ActionKind kind;
        /** Package name for OPEN_APP, display name for CALL, else "". */
        final String arg1;
        /** Activity class name for OPEN_APP, phone number for CALL, else "". */
        final String arg2;

        private ActionSpec(ActionKind kind, String arg1, String arg2) {
            this.kind = kind;
            this.arg1 = arg1 == null ? "" : arg1;
            this.arg2 = arg2 == null ? "" : arg2;
        }

        static ActionSpec openApp(String packageName, String className) {
            if (packageName == null || packageName.trim().isEmpty()
                    || className == null || className.trim().isEmpty()) {
                return NONE;
            }
            return new ActionSpec(ActionKind.OPEN_APP, packageName.trim(), className.trim());
        }

        static ActionSpec call(String displayName, String phoneNumber) {
            if (phoneNumber == null || phoneNumber.trim().isEmpty()) {
                return NONE;
            }
            String cleanName = displayName == null ? "" : displayName.replace('\t', ' ').trim();
            String cleanNum = phoneNumber.replace('\t', ' ').trim();
            return new ActionSpec(ActionKind.CALL, cleanName, cleanNum);
        }

        boolean isBound() {
            if (kind == ActionKind.NONE) {
                return false;
            }
            if (kind == ActionKind.OPEN_APP) {
                return !arg1.isEmpty() && !arg2.isEmpty();
            }
            if (kind == ActionKind.CALL) {
                return !arg2.isEmpty();
            }
            return true;
        }

        /**
         * Whether executing this action should wake the screen first.
         * Flashlight and music controls keep the screen off (stock L0); camera, unlock, call,
         * and open-app wake the screen (camera wakes here because AOSP/3P camera apps do not
         * honour OnePlus's private "need_screen_on" extra).
         */
        boolean requiresWakeUp() {
            switch (kind) {
                case CAMERA:
                case UNLOCK:
                case CALL:
                case OPEN_APP:
                    return true;
                case FLASHLIGHT:
                case MUSIC_PLAY_PAUSE:
                case MUSIC_NEXT:
                case MUSIC_PREVIOUS:
                case NONE:
                default:
                    return false;
            }
        }

        /**
         * Whether keyguard dismissal should be requested (stock !K0 + m0).
         * Camera on a secure lock screen launches STILL_IMAGE_CAMERA_SECURE over the lock screen
         * without dismissing keyguard; insecure lock screen dismisses keyguard.
         */
        boolean requiresDismissKeyguard(boolean keyguardSecure) {
            switch (kind) {
                case UNLOCK:
                case CALL:
                case OPEN_APP:
                    return true;
                case CAMERA:
                    return !keyguardSecure;
                case FLASHLIGHT:
                case MUSIC_PLAY_PAUSE:
                case MUSIC_NEXT:
                case MUSIC_PREVIOUS:
                case NONE:
                default:
                    return false;
            }
        }

        /**
         * Whether execution must wait for USER_PRESENT (+100 ms) when keyguard is secure and
         * locked (stock CallAction / OpenAppAction).
         */
        boolean defersWhileKeyguardSecureLocked() {
            return kind == ActionKind.CALL || kind == ActionKind.OPEN_APP;
        }

        /**
         * Whether the gesture is ignored when no audio is actively playing (stock H0: applies
         * to next/previous track, NOT play/pause).
         */
        boolean requiresActiveMusic() {
            return kind == ActionKind.MUSIC_NEXT || kind == ActionKind.MUSIC_PREVIOUS;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof ActionSpec)) {
                return false;
            }
            ActionSpec other = (ActionSpec) o;
            return kind == other.kind
                    && Objects.equals(arg1, other.arg1)
                    && Objects.equals(arg2, other.arg2);
        }

        @Override
        public int hashCode() {
            return Objects.hash(kind, arg1, arg2);
        }

        @Override
        public String toString() {
            return kind + (arg1.isEmpty() && arg2.isEmpty() ? "" : "(" + arg1 + "," + arg2 + ")");
        }
    }

    /** Encodes a customizable action (NONE, UNLOCK, CALL, OPEN_APP) for Settings.Secure storage. */
    static String encodeCustomAction(ActionSpec spec) {
        if (spec == null || !spec.isBound()) {
            return "";
        }
        switch (spec.kind) {
            case UNLOCK:
                return PREFIX_UNLOCK;
            case OPEN_APP:
                return PREFIX_APP + spec.arg1 + "/" + spec.arg2;
            case CALL:
                return PREFIX_CALL + spec.arg2 + "\t" + spec.arg1;
            default:
                return "";
        }
    }

    /** Decodes a customizable action string from Settings.Secure; invalid strings return NONE. */
    static ActionSpec decodeCustomAction(String raw) {
        if (raw == null) {
            return ActionSpec.NONE;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return ActionSpec.NONE;
        }
        if (PREFIX_UNLOCK.equals(s)) {
            return ActionSpec.UNLOCK;
        }
        if (s.startsWith(PREFIX_APP)) {
            String rest = s.substring(PREFIX_APP.length());
            int slash = rest.indexOf('/');
            if (slash <= 0 || slash >= rest.length() - 1) {
                return ActionSpec.NONE;
            }
            String pkg = rest.substring(0, slash);
            String cls = rest.substring(slash + 1);
            if (cls.startsWith(".")) {
                cls = pkg + cls;
            }
            return ActionSpec.openApp(pkg, cls);
        }
        if (s.startsWith(PREFIX_CALL)) {
            String rest = s.substring(PREFIX_CALL.length());
            int tab = rest.indexOf('\t');
            if (tab < 0) {
                return ActionSpec.call("", rest);
            }
            String num = rest.substring(0, tab);
            String name = rest.substring(tab + 1);
            return ActionSpec.call(name, num);
        }
        return ActionSpec.NONE;
    }

    /** Snapshot of all drawn-gesture switches and customizable bindings. */
    static final class GestureConfig {
        final boolean masterEnabled;
        final boolean oEnabled;
        final boolean vEnabled;
        final boolean musicEnabled;
        final boolean upVEnabled;
        final boolean mEnabled;
        final boolean wEnabled;
        final ActionSpec upVAction;
        final ActionSpec mAction;
        final ActionSpec wAction;

        GestureConfig(boolean masterEnabled,
                boolean oEnabled, boolean vEnabled, boolean musicEnabled,
                boolean upVEnabled, ActionSpec upVAction,
                boolean mEnabled, ActionSpec mAction,
                boolean wEnabled, ActionSpec wAction) {
            this.masterEnabled = masterEnabled;
            this.oEnabled = oEnabled;
            this.vEnabled = vEnabled;
            this.musicEnabled = musicEnabled;
            this.upVEnabled = upVEnabled;
            this.upVAction = upVAction == null ? ActionSpec.NONE : upVAction;
            this.mEnabled = mEnabled;
            this.mAction = mAction == null ? ActionSpec.NONE : mAction;
            this.wEnabled = wEnabled;
            this.wAction = wAction == null ? ActionSpec.NONE : wAction;
        }

        /** Returns the node 21 drawn-gesture bitmask (0 if master is off or all gestures off). */
        int computeDrawnMask() {
            if (!masterEnabled) {
                return 0;
            }
            int mask = 0;
            if (oEnabled) {
                mask |= MASK_O;
            }
            if (vEnabled) {
                mask |= MASK_V;
            }
            if (musicEnabled) {
                mask |= MASK_MUSIC;
            }
            if (upVEnabled && upVAction.isBound()) {
                mask |= MASK_UP_V;
            }
            if (mEnabled && mAction.isBound()) {
                mask |= MASK_M;
            }
            if (wEnabled && wAction.isBound()) {
                mask |= MASK_W;
            }
            return mask;
        }

        /** Resolves the action to execute for a node 2 gesture type, or ActionSpec.NONE. */
        ActionSpec resolveAction(int gestureType) {
            if (!masterEnabled) {
                return ActionSpec.NONE;
            }
            switch (gestureType) {
                case TYPE_O:
                    return oEnabled ? ActionSpec.CAMERA : ActionSpec.NONE;
                case TYPE_V:
                    return vEnabled ? ActionSpec.FLASHLIGHT : ActionSpec.NONE;
                case TYPE_DOUBLE_SWIPE:
                    return musicEnabled ? ActionSpec.MUSIC_PLAY_PAUSE : ActionSpec.NONE;
                case TYPE_RIGHT_ARROW:
                    return musicEnabled ? ActionSpec.MUSIC_NEXT : ActionSpec.NONE;
                case TYPE_LEFT_ARROW:
                    return musicEnabled ? ActionSpec.MUSIC_PREVIOUS : ActionSpec.NONE;
                case TYPE_UP_V:
                    return (upVEnabled && upVAction.isBound()) ? upVAction : ActionSpec.NONE;
                case TYPE_M:
                    return (mEnabled && mAction.isBound()) ? mAction : ActionSpec.NONE;
                case TYPE_W:
                    return (wEnabled && wAction.isBound()) ? wAction : ActionSpec.NONE;
                default:
                    return ActionSpec.NONE;
            }
        }

        /**
         * Returns true if one of the OTHER custom gestures (3, 12, 13) is currently enabled
         * and bound to UNLOCK.
         */
        boolean isUnlockUsedByOther(int customType) {
            if (customType != TYPE_UP_V && upVEnabled && upVAction.kind == ActionKind.UNLOCK) {
                return true;
            }
            if (customType != TYPE_M && mEnabled && mAction.kind == ActionKind.UNLOCK) {
                return true;
            }
            if (customType != TYPE_W && wEnabled && wAction.kind == ActionKind.UNLOCK) {
                return true;
            }
            return false;
        }
    }

    /** Returns true if {@code type} is one of the macan drawn gestures (2,3,4,5,6,7,12,13). */
    static boolean isDrawnGestureType(int type) {
        switch (type) {
            case TYPE_V:
            case TYPE_UP_V:
            case TYPE_RIGHT_ARROW:
            case TYPE_LEFT_ARROW:
            case TYPE_O:
            case TYPE_DOUBLE_SWIPE:
            case TYPE_M:
            case TYPE_W:
                return true;
            default:
                return false;
        }
    }

    /**
     * Validates a persisted flashlight strength level (Settings.Secure.flashlight_strength_level)
     * against the HAL's 1..maxLevel range, falling back to defaultLevel (clamped to 1..maxLevel).
     */
    static int validateTorchStrengthLevel(int savedLevel, int defaultLevel, int maxLevel) {
        if (maxLevel <= 1) {
            return 1;
        }
        if (savedLevel >= 1 && savedLevel <= maxLevel) {
            return savedLevel;
        }
        if (defaultLevel >= 1 && defaultLevel <= maxLevel) {
            return defaultLevel;
        }
        return 1;
    }

    /**
     * Returns true when VibeOSMacanCharging / TorchHeat has activated hard thermal flashlight
     * protection ({@code oplus_settings_hightemp_protect == 1} or
     * {@code flashlight_hide_icon == 1} on user 0).
     */
    static boolean isTorchBlockedByHighTemp(int highTempProtect, int flashlightHideIcon) {
        return highTempProtect == 1 || flashlightHideIcon == 1;
    }
}
