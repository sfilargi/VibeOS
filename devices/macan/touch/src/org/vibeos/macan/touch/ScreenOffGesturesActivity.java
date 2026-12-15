// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.widget.Toast;

import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Injected Settings > System > Gestures > "Screen-off gestures" page
 * (stock OplusGestureUI {@code AllScreenOffGestureActivity} / {@code aa.a} / {@code aa.b}).
 */
public final class ScreenOffGesturesActivity extends CollapsingToolbarBaseActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getSupportFragmentManager().findFragmentById(
                com.android.settingslib.collapsingtoolbar.R.id.content_frame) == null) {
            getSupportFragmentManager().beginTransaction()
                    .add(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new ScreenOffGesturesFragment())
                    .commit();
        }
    }

    public static final class ScreenOffGesturesFragment extends PreferenceFragmentCompat {
        private static final String TAG = TouchHal.TAG;
        private static final int REQ_PICK_PHONE = 1001;
        private static final String STATE_PENDING_CUSTOM_TYPE = "pending_custom_type";

        private final Handler mMain = new Handler(Looper.getMainLooper());
        private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
        private final ContentObserver mObserver = new ContentObserver(mMain) {
            @Override
            public void onChange(boolean selfChange) {
                if (isResumed()) {
                    refresh();
                }
            }
        };

        private SwitchPreferenceCompat mGestureO;
        private SwitchPreferenceCompat mGestureV;
        private SwitchPreferenceCompat mGestureMusic;
        private Preference mGestureUpV;
        private Preference mGestureM;
        private Preference mGestureW;

        private int mPendingContactGestureType = -1;

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            if (savedInstanceState != null) {
                mPendingContactGestureType =
                        savedInstanceState.getInt(STATE_PENDING_CUSTOM_TYPE, -1);
            }
            // Stock aa/a.java:1095-1101 on OnePlus EXP: ensure master keys are enabled when
            // opening the Screen-off gestures page (no top-level master switch row is shown).
            ContentResolver cr = requireContext().getContentResolver();
            if (Settings.Secure.getIntForUser(cr, TouchKeys.SECURE_GESTURE_OPEN_TYPE, 0,
                    UserHandle.USER_CURRENT) != 1) {
                Settings.Secure.putIntForUser(cr, TouchKeys.SECURE_GESTURE_OPEN_TYPE, 1,
                        UserHandle.USER_CURRENT);
            }
            if (Settings.Secure.getIntForUser(cr, TouchKeys.SECURE_GESTURE_OPEN_TYPE_UX, 0,
                    UserHandle.USER_CURRENT) != 1) {
                Settings.Secure.putIntForUser(cr, TouchKeys.SECURE_GESTURE_OPEN_TYPE_UX, 1,
                        UserHandle.USER_CURRENT);
            }
        }

        @Override
        public void onSaveInstanceState(Bundle outState) {
            super.onSaveInstanceState(outState);
            outState.putInt(STATE_PENDING_CUSTOM_TYPE, mPendingContactGestureType);
        }

        @Override
        public void onDestroy() {
            mExecutor.shutdownNow();
            super.onDestroy();
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            Context ctx = getPreferenceManager().getContext();
            PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(ctx);
            setPreferenceScreen(screen);

            // Default drawn gestures (stock default_black_gesture_category).
            mGestureO = makeSwitch(ctx, R.string.blank_screen_camera_open_title, 0,
                    TouchKeys.SECURE_GESTURE_O);
            screen.addPreference(mGestureO);

            mGestureV = makeSwitch(ctx, R.string.blank_screen_flashlight_toggle_title, 0,
                    TouchKeys.SECURE_GESTURE_V);
            screen.addPreference(mGestureV);

            mGestureMusic = makeSwitch(ctx, R.string.smart_blank_screen_music_title,
                    R.string.smart_blank_screen_music_summary_exp,
                    TouchKeys.SECURE_GESTURE_MUSIC);
            screen.addPreference(mGestureMusic);

            // Custom gestures (stock custom_define_gesture_category: "More").
            PreferenceCategory more = new PreferenceCategory(ctx);
            more.setTitle(R.string.more_black_gesture);
            screen.addPreference(more);

            mGestureUpV = makeCustomPref(ctx, R.string.gesture_draw_up_v_title,
                    DrawnGestureLogic.TYPE_UP_V);
            more.addPreference(mGestureUpV);

            mGestureM = makeCustomPref(ctx, R.string.gesture_draw_m_title,
                    DrawnGestureLogic.TYPE_M);
            more.addPreference(mGestureM);

            mGestureW = makeCustomPref(ctx, R.string.gesture_draw_w_title,
                    DrawnGestureLogic.TYPE_W);
            more.addPreference(mGestureW);
        }

        private SwitchPreferenceCompat makeSwitch(Context ctx, int titleRes, int summaryRes,
                String secureKey) {
            SwitchPreferenceCompat sw = new SwitchPreferenceCompat(ctx);
            sw.setPersistent(false);
            sw.setTitle(titleRes);
            if (summaryRes != 0) {
                sw.setSummary(summaryRes);
            }
            sw.setOnPreferenceChangeListener((p, v) -> {
                Settings.Secure.putIntForUser(ctx.getContentResolver(), secureKey,
                        ((Boolean) v) ? 1 : 0, UserHandle.USER_CURRENT);
                return true;
            });
            return sw;
        }

        private Preference makeCustomPref(Context ctx, int titleRes, int gestureType) {
            Preference pref = new Preference(ctx);
            pref.setPersistent(false);
            pref.setTitle(titleRes);
            pref.setOnPreferenceClickListener(p -> {
                showCustomActionDialog(gestureType, ctx.getString(titleRes));
                return true;
            });
            return pref;
        }

        @Override
        public void onResume() {
            super.onResume();
            ContentResolver cr = requireContext().getContentResolver();
            String[] keys = {
                    TouchKeys.SECURE_GESTURE_O,
                    TouchKeys.SECURE_GESTURE_V,
                    TouchKeys.SECURE_GESTURE_MUSIC,
                    TouchKeys.SECURE_UP_V_GESTURE,
                    TouchKeys.SECURE_M_GESTURE,
                    TouchKeys.SECURE_W_GESTURE,
                    TouchKeys.SECURE_UP_V_ACTION,
                    TouchKeys.SECURE_M_ACTION,
                    TouchKeys.SECURE_W_ACTION,
            };
            for (String key : keys) {
                cr.registerContentObserver(
                        Settings.Secure.getUriFor(key), false, mObserver, UserHandle.USER_ALL);
            }
            refresh();
        }

        @Override
        public void onPause() {
            requireContext().getContentResolver().unregisterContentObserver(mObserver);
            super.onPause();
        }

        private DrawnGestureLogic.GestureConfig readConfig() {
            TapToWake ttw = TapToWake.get();
            if (ttw != null && ttw.getDrawnGestures() != null) {
                return ttw.getDrawnGestures().readConfig();
            }
            ContentResolver cr = requireContext().getContentResolver();
            return new DrawnGestureLogic.GestureConfig(
                    true,
                    getSecureBool(cr, TouchKeys.SECURE_GESTURE_O),
                    getSecureBool(cr, TouchKeys.SECURE_GESTURE_V),
                    getSecureBool(cr, TouchKeys.SECURE_GESTURE_MUSIC),
                    getSecureBool(cr, TouchKeys.SECURE_UP_V_GESTURE),
                    DrawnGestureLogic.decodeCustomAction(
                            Settings.Secure.getStringForUser(cr, TouchKeys.SECURE_UP_V_ACTION,
                                    UserHandle.USER_CURRENT)),
                    getSecureBool(cr, TouchKeys.SECURE_M_GESTURE),
                    DrawnGestureLogic.decodeCustomAction(
                            Settings.Secure.getStringForUser(cr, TouchKeys.SECURE_M_ACTION,
                                    UserHandle.USER_CURRENT)),
                    getSecureBool(cr, TouchKeys.SECURE_W_GESTURE),
                    DrawnGestureLogic.decodeCustomAction(
                            Settings.Secure.getStringForUser(cr, TouchKeys.SECURE_W_ACTION,
                                    UserHandle.USER_CURRENT)));
        }

        private static boolean getSecureBool(ContentResolver cr, String key) {
            return Settings.Secure.getIntForUser(cr, key, 0, UserHandle.USER_CURRENT) != 0;
        }

        private void refresh() {
            DrawnGestureLogic.GestureConfig cfg = readConfig();
            mGestureO.setChecked(cfg.oEnabled);
            mGestureV.setChecked(cfg.vEnabled);
            mGestureMusic.setChecked(cfg.musicEnabled);

            mGestureUpV.setSummary(formatCustomSummary(cfg.upVEnabled, cfg.upVAction));
            mGestureM.setSummary(formatCustomSummary(cfg.mEnabled, cfg.mAction));
            mGestureW.setSummary(formatCustomSummary(cfg.wEnabled, cfg.wAction));
        }

        private String formatCustomSummary(boolean enabled, DrawnGestureLogic.ActionSpec spec) {
            Context ctx = requireContext();
            if (!spec.isBound()) {
                return ctx.getString(R.string.gesture_unbound_notice);
            }
            String desc = describeAction(ctx, spec);
            if (!enabled) {
                return ctx.getString(R.string.gesture_custom_off_with_action, desc);
            }
            return desc;
        }

        private String describeAction(Context ctx, DrawnGestureLogic.ActionSpec spec) {
            switch (spec.kind) {
                case UNLOCK:
                    return ctx.getString(R.string.system_unlock_tag);
                case CALL: {
                    String target = !TextUtils.isEmpty(spec.arg1) ? spec.arg1 : spec.arg2;
                    if (TextUtils.isEmpty(target)) {
                        target = ctx.getString(R.string.action_contact_not_found);
                    }
                    return ctx.getString(R.string.action_tag_call) + " " + target;
                }
                case OPEN_APP: {
                    String label = loadActivityLabel(ctx, spec.arg1, spec.arg2);
                    return ctx.getString(R.string.action_tag_open_app) + " " + label;
                }
                default:
                    return ctx.getString(R.string.gesture_unbound_notice);
            }
        }

        private static String loadActivityLabel(Context ctx, String pkg, String cls) {
            PackageManager pm = ctx.getPackageManager();
            try {
                CharSequence label = pm.getActivityInfo(new ComponentName(pkg, cls), 0)
                        .loadLabel(pm);
                if (!TextUtils.isEmpty(label)) {
                    return label.toString();
                }
            } catch (PackageManager.NameNotFoundException ignored) {
            }
            return ctx.getString(R.string.select_uninstall);
        }

        private void showCustomActionDialog(int gestureType, String title) {
            Context ctx = requireContext();
            DrawnGestureLogic.GestureConfig cfg = readConfig();
            boolean enabled = isCustomEnabled(cfg, gestureType);
            DrawnGestureLogic.ActionSpec current = getCustomAction(cfg, gestureType);
            boolean unlockUsedByOther = cfg.isUnlockUsedByOther(gestureType);

            List<String> labels = new ArrayList<>();
            List<Runnable> actions = new ArrayList<>();

            if (enabled) {
                labels.add(ctx.getString(R.string.gesture_action_turn_off));
                actions.add(() -> setCustomEnabled(gestureType, false));
            } else if (current.isBound()
                    && !(current.kind == DrawnGestureLogic.ActionKind.UNLOCK
                            && unlockUsedByOther)) {
                labels.add(ctx.getString(R.string.gesture_action_turn_on,
                        describeAction(ctx, current)));
                actions.add(() -> setCustomEnabled(gestureType, true));
            }

            if (unlockUsedByOther) {
                labels.add(ctx.getString(R.string.system_unlock_and_used_tag));
                actions.add(() -> Toast.makeText(ctx, R.string.system_unlock_and_used_tag,
                        Toast.LENGTH_SHORT).show());
            } else {
                labels.add(ctx.getString(R.string.system_unlock_tag));
                actions.add(() -> bindCustomAction(gestureType, DrawnGestureLogic.ActionSpec.UNLOCK));
            }

            labels.add(ctx.getString(R.string.communication_call_tag));
            actions.add(() -> pickContactPhone(gestureType));

            labels.add(ctx.getString(R.string.open_other_app_select_tag));
            actions.add(() -> showAppPickerDialog(gestureType));

            new AlertDialog.Builder(ctx)
                    .setTitle(title)
                    .setItems(labels.toArray(new CharSequence[0]),
                            (d, which) -> actions.get(which).run())
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        }

        private void pickContactPhone(int gestureType) {
            mPendingContactGestureType = gestureType;
            Intent pick = new Intent(Intent.ACTION_PICK,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
            try {
                startActivityForResult(pick, REQ_PICK_PHONE);
            } catch (ActivityNotFoundException e) {
                mPendingContactGestureType = -1;
                Toast.makeText(requireContext(), R.string.action_app_not_found,
                        Toast.LENGTH_SHORT).show();
            }
        }

        @Override
        public void onActivityResult(int requestCode, int resultCode, Intent data) {
            super.onActivityResult(requestCode, resultCode, data);
            if (requestCode != REQ_PICK_PHONE || resultCode != Activity.RESULT_OK
                    || data == null || data.getData() == null) {
                mPendingContactGestureType = -1;
                return;
            }
            int gestureType = mPendingContactGestureType;
            mPendingContactGestureType = -1;
            if (gestureType < 0) {
                return;
            }
            Uri uri = data.getData();
            String[] projection = {
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
            };
            try (Cursor c = requireContext().getContentResolver()
                    .query(uri, projection, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    String name = c.getString(0);
                    String number = c.getString(1);
                    DrawnGestureLogic.ActionSpec spec =
                            DrawnGestureLogic.ActionSpec.call(name, number);
                    if (spec.isBound()) {
                        bindCustomAction(gestureType, spec);
                        return;
                    }
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "pickContactPhone query failed: " + e);
            }
            Toast.makeText(requireContext(), R.string.action_number_not_found,
                    Toast.LENGTH_SHORT).show();
        }

        private static final class AppEntry {
            final String label;
            final String packageName;
            final String className;

            AppEntry(String label, String packageName, String className) {
                this.label = label;
                this.packageName = packageName;
                this.className = className;
            }
        }

        private void showAppPickerDialog(int gestureType) {
            Context ctx = requireContext();
            mExecutor.execute(() -> {
                PackageManager pm = ctx.getPackageManager();
                Intent main = new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> resolved = pm.queryIntentActivities(main, 0);
                List<AppEntry> entries = new ArrayList<>(resolved.size());
                for (ResolveInfo ri : resolved) {
                    ActivityInfo ai = ri.activityInfo;
                    if (ai == null || !ai.exported) {
                        continue;
                    }
                    CharSequence label = ri.loadLabel(pm);
                    String name = TextUtils.isEmpty(label) ? ai.packageName : label.toString();
                    entries.add(new AppEntry(name, ai.packageName, ai.name));
                }
                Collator collator = Collator.getInstance();
                Collections.sort(entries, (a, b) -> collator.compare(a.label, b.label));

                mMain.post(() -> {
                    if (!isAdded()) {
                        return;
                    }
                    CharSequence[] names = new CharSequence[entries.size()];
                    for (int i = 0; i < entries.size(); i++) {
                        names[i] = entries.get(i).label;
                    }
                    new AlertDialog.Builder(requireContext())
                            .setTitle(R.string.open_other_app_select_tag)
                            .setItems(names, (d, which) -> {
                                AppEntry chosen = entries.get(which);
                                bindCustomAction(gestureType,
                                        DrawnGestureLogic.ActionSpec.openApp(
                                                chosen.packageName, chosen.className));
                            })
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                });
            });
        }

        private void bindCustomAction(int gestureType, DrawnGestureLogic.ActionSpec spec) {
            ContentResolver cr = requireContext().getContentResolver();
            Settings.Secure.putStringForUser(cr, actionKeyFor(gestureType),
                    DrawnGestureLogic.encodeCustomAction(spec), UserHandle.USER_CURRENT);
            Settings.Secure.putIntForUser(cr, switchKeyFor(gestureType),
                    spec.isBound() ? 1 : 0, UserHandle.USER_CURRENT);
            refresh();
        }

        private void setCustomEnabled(int gestureType, boolean enabled) {
            ContentResolver cr = requireContext().getContentResolver();
            Settings.Secure.putIntForUser(cr, switchKeyFor(gestureType),
                    enabled ? 1 : 0, UserHandle.USER_CURRENT);
            refresh();
        }

        private static boolean isCustomEnabled(DrawnGestureLogic.GestureConfig cfg, int type) {
            if (type == DrawnGestureLogic.TYPE_UP_V) {
                return cfg.upVEnabled;
            }
            if (type == DrawnGestureLogic.TYPE_M) {
                return cfg.mEnabled;
            }
            return cfg.wEnabled;
        }

        private static DrawnGestureLogic.ActionSpec getCustomAction(
                DrawnGestureLogic.GestureConfig cfg, int type) {
            if (type == DrawnGestureLogic.TYPE_UP_V) {
                return cfg.upVAction;
            }
            if (type == DrawnGestureLogic.TYPE_M) {
                return cfg.mAction;
            }
            return cfg.wAction;
        }

        private static String switchKeyFor(int type) {
            if (type == DrawnGestureLogic.TYPE_UP_V) {
                return TouchKeys.SECURE_UP_V_GESTURE;
            }
            if (type == DrawnGestureLogic.TYPE_M) {
                return TouchKeys.SECURE_M_GESTURE;
            }
            return TouchKeys.SECURE_W_GESTURE;
        }

        private static String actionKeyFor(int type) {
            if (type == DrawnGestureLogic.TYPE_UP_V) {
                return TouchKeys.SECURE_UP_V_ACTION;
            }
            if (type == DrawnGestureLogic.TYPE_M) {
                return TouchKeys.SECURE_M_ACTION;
            }
            return TouchKeys.SECURE_W_ACTION;
        }
    }
}
