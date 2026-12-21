// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.pluskey;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

/**
 * The Plus key, after PhoneWindowManager (frameworks/base patch 0054) has timed it: a
 * SINGLE_TAP shows a hint, a LONG_PRESS runs the selected action, and WAKE_FINISHED releases
 * an action that waited for the screen after a long press from screen-off. This is stock's
 * OplusGestureUI (mb.p GestureKeyEventManager, i9.g0 ActionKeyStartApp) with AOSP's APIs.
 */
final class ActionKeyController {
    static final String TAG = "VibeOSPlusKey";
    static final String ACTION_KEY = "org.vibeos.intent.action.ACTION_KEY";
    /** Settings.System: VibeOS-owned Plus key action key. Missing means nothing. */
    static final String STATE_SETTING = "vibeos_action_key_action";
    /** Legacy stock/r36 Settings.System key migrated once to {@link #STATE_SETTING} and deleted. */
    static final String LEGACY_STATE_SETTING = "oplus_action_button_switch_state";
    /** A deferred action is dropped if the device has not finished waking by then. */
    private static final long WAKE_WAIT_MS = 5000;

    private final Context mContext;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final PowerManager mPower;
    private final Actions mActions;
    private final HintOverlay mHint;
    private final PocketGuard mPocket;
    private long mLastHintTime;
    private String mWaitingAction;

    ActionKeyController(Context context) {
        mContext = context;
        mPower = context.getSystemService(PowerManager.class);
        mActions = new Actions(context, mHandler);
        mHint = new HintOverlay(context, mHandler);
        mPocket = new PocketGuard(context, mHandler);
    }

    void start() {
        migrateLegacyStateSettingForUser(mContext.getContentResolver(), UserHandle.USER_CURRENT);
        mActions.start();
        String initialAction = currentAction();
        mPocket.start(PlusKeyLogic.shouldUsePocketGuard(initialAction));
        mContext.getContentResolver().registerContentObserver(
                Settings.System.getUriFor(STATE_SETTING),
                false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        syncPocketGuard();
                    }
                },
                UserHandle.USER_ALL);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                migrateLegacyStateSettingForUser(
                        mContext.getContentResolver(), UserHandle.USER_CURRENT);
                syncPocketGuard();
            }
        }, new IntentFilter(Intent.ACTION_USER_SWITCHED), Context.RECEIVER_NOT_EXPORTED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                onGesture(intent.getStringExtra("gesture"),
                        intent.getBooleanExtra("interactive", true));
            }
        }, new IntentFilter(ACTION_KEY), Context.RECEIVER_NOT_EXPORTED);
        // Stock stops the side hint immediately when the screen turns off (spec B.7).
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                mHint.dismiss();
            }
        }, new IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED);
        Log.i(TAG, "start: action " + initialAction);
    }

    /**
     * One-time, idempotent OTA migration of {@link #LEGACY_STATE_SETTING}
     * ({@code oplus_action_button_switch_state}) to {@link #STATE_SETTING}
     * ({@code vibeos_action_key_action}) for the calling user.
     *
     * <p>Follows AOSP's {@code SettingsProvider} key-rename pattern: copy the legacy value once
     * when the new key is unset, preserve any value already in the new key, then delete the
     * legacy key ({@code putString(..., null)} -> {@code deleteSettingLocked},
     * {@code frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/SettingsProvider.java:2218}).
     *
     * @return {@code true} if a legacy value was copied into {@link #STATE_SETTING}.
     */
    static boolean migrateLegacyStateSetting(ContentResolver resolver) {
        final String legacy = Settings.System.getString(resolver, LEGACY_STATE_SETTING);
        if (legacy == null) {
            return false;
        }
        final String current = Settings.System.getString(resolver, STATE_SETTING);
        boolean copied = false;
        if (current == null) {
            final String normalized = PlusKeyLogic.normalizeAction(legacy);
            if (!Settings.System.putString(resolver, STATE_SETTING, normalized)) {
                Log.e(TAG, "Failed to migrate " + LEGACY_STATE_SETTING + " to " + STATE_SETTING);
                return false;
            }
            copied = true;
            Log.i(TAG, "Migrated " + LEGACY_STATE_SETTING + " -> " + STATE_SETTING
                    + " (" + normalized + ")");
        }
        Settings.System.putString(resolver, LEGACY_STATE_SETTING, null);
        return copied;
    }

    /** Multi-user variant used by the persistent system-UID controller for {@code USER_CURRENT}. */
    static boolean migrateLegacyStateSettingForUser(ContentResolver resolver, int userId) {
        final String legacy = Settings.System.getStringForUser(
                resolver, LEGACY_STATE_SETTING, userId);
        if (legacy == null) {
            return false;
        }
        final String current = Settings.System.getStringForUser(resolver, STATE_SETTING, userId);
        boolean copied = false;
        if (current == null) {
            final String normalized = PlusKeyLogic.normalizeAction(legacy);
            if (!Settings.System.putStringForUser(resolver, STATE_SETTING, normalized, userId)) {
                Log.e(TAG, "Failed to migrate " + LEGACY_STATE_SETTING + " to " + STATE_SETTING
                        + " for user " + userId);
                return false;
            }
            copied = true;
            Log.i(TAG, "Migrated " + LEGACY_STATE_SETTING + " -> " + STATE_SETTING
                    + " (" + normalized + ") for user " + userId);
        }
        Settings.System.putStringForUser(resolver, LEGACY_STATE_SETTING, null, userId);
        return copied;
    }

    private void syncPocketGuard() {
        mPocket.setEnabled(PlusKeyLogic.shouldUsePocketGuard(currentAction()));
    }

    private String currentAction() {
        return PlusKeyLogic.normalizeAction(Settings.System.getStringForUser(
                mContext.getContentResolver(), STATE_SETTING, UserHandle.USER_CURRENT));
    }

    private void onGesture(String gesture, boolean interactive) {
        String action = currentAction();
        Log.i(TAG, "gesture " + gesture + " action " + action + " interactive " + interactive);
        if (gesture == null || PlusKeyLogic.ACTION_NOTHING.equals(action)) {
            return;
        }
        switch (gesture) {
            case "SINGLE_TAP":
                onSingleTap(action);
                break;
            case "LONG_PRESS":
                onLongPress(action, interactive);
                break;
            case "WAKE_FINISHED":
                onWakeFinished();
                break;
            default:
                break;   // LONG_PRESS_UP: nothing to do
        }
    }

    /** Stock drops a press in a pocket (a covered sensor) before anything else, except ring mode. */
    private boolean pocketBlocked(String action) {
        if (!PlusKeyLogic.pocketExempt(action) && mPocket.isNear()) {
            Log.i(TAG, "dropped: pocket sensor near");
            return true;
        }
        return false;
    }

    private void onSingleTap(String action) {
        // Stock shows no hint while the screen is off (unless AOD is always on; not ported).
        if (!mPower.isInteractive() || pocketBlocked(action)) {
            return;
        }
        String capsule;
        String side;
        switch (action) {
            case PlusKeyLogic.ACTION_RING_MODE:
                switch (mActions.ringerMode()) {
                    case PlusKeyLogic.RINGER_SILENT:
                        capsule = str(R.string.hint_silent);
                        side = str(R.string.hint_to_ring);
                        break;
                    case PlusKeyLogic.RINGER_VIBRATE:
                        capsule = str(R.string.hint_vibrate);
                        side = str(R.string.hint_to_silent);
                        break;
                    default:
                        capsule = str(R.string.hint_ring);
                        side = str(R.string.hint_to_vibrate);
                        break;
                }
                break;
            case PlusKeyLogic.ACTION_NO_DISTURB:
                boolean dnd = mActions.zenOn();
                capsule = str(dnd ? R.string.hint_on : R.string.hint_off);
                side = str(dnd ? R.string.hint_dnd_off : R.string.hint_dnd_on);
                break;
            case PlusKeyLogic.ACTION_FLASH_LIGHT:
                if (!mActions.torchAvailable()) {
                    capsule = str(R.string.hint_unavailable);
                    side = null;
                } else {
                    boolean on = mActions.torchOn();
                    capsule = str(on ? R.string.hint_on : R.string.hint_off);
                    side = str(on ? R.string.hint_torch_off : R.string.hint_torch_on);
                }
                break;
            case PlusKeyLogic.ACTION_CAMERA:
                capsule = str(R.string.action_camera);
                switch (mActions.cameraMode()) {
                    case Actions.MODE_SELFIE:
                        side = str(R.string.hint_camera_selfie);
                        break;
                    case Actions.MODE_VIDEO:
                        side = str(R.string.hint_camera_video);
                        break;
                    default:
                        side = str(R.string.hint_camera_photo);
                        break;
                }
                break;
            case PlusKeyLogic.ACTION_SCREEN_SHOT:
                capsule = str(R.string.action_screenshot);
                side = str(R.string.hint_screenshot);
                break;
            default:
                return;
        }
        // Stock: the side hint joins the status card only on a tap within 5 s of the last hint.
        long now = SystemClock.uptimeMillis();
        boolean showSide = PlusKeyLogic.showGlow(mLastHintTime, now);
        mLastHintTime = now;
        mHint.show(capsule, side, showSide);
    }

    private void onLongPress(String action, boolean interactive) {
        mWaitingAction = null;
        mHandler.removeCallbacks(mDropWaiting);
        mHint.dismiss();
        if (pocketBlocked(action)) {
            return;
        }
        // The haptic first: it reads the ringer mode before the action changes it.
        int effectId = PlusKeyLogic.hapticFor(action, mActions.ringerMode());
        mActions.haptic(effectId);
        if (!interactive) {
            mPower.wakeUp(SystemClock.uptimeMillis(), PowerManager.WAKE_REASON_APPLICATION,
                    "ActionButton");
            switch (PlusKeyLogic.screenOffPlan(action)) {
                case PlusKeyLogic.SCREEN_OFF_WAKE_ONLY:
                    return;
                case PlusKeyLogic.SCREEN_OFF_WAIT:
                    mWaitingAction = action;
                    mHandler.postDelayed(mDropWaiting, WAKE_WAIT_MS);
                    return;
                default:
                    break;
            }
        }
        run(action, !interactive);
    }

    private void onWakeFinished() {
        String action = mWaitingAction;
        mWaitingAction = null;
        mHandler.removeCallbacks(mDropWaiting);
        if (action != null && action.equals(currentAction())) {
            run(action, true);
        }
    }

    private final Runnable mDropWaiting = () -> mWaitingAction = null;

    private void run(String action, boolean screenWasOff) {
        if (PlusKeyLogic.closesSystemDialogs(action)) {
            mActions.closeSystemDialogs();
        }
        switch (action) {
            case PlusKeyLogic.ACTION_RING_MODE:
                mActions.cycleRinger();
                break;
            case PlusKeyLogic.ACTION_NO_DISTURB:
                mActions.toggleDnd(screenWasOff);
                break;
            case PlusKeyLogic.ACTION_FLASH_LIGHT:
                mActions.toggleTorch();
                break;
            case PlusKeyLogic.ACTION_CAMERA:
                mActions.launchCamera();
                break;
            case PlusKeyLogic.ACTION_SCREEN_SHOT:
                mActions.takeScreenshot();
                break;
            default:
                break;
        }
    }

    private String str(int id) {
        return mContext.getString(id);
    }
}
