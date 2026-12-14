// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.haptics;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationAttributes;

import androidx.preference.ListPreference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.FooterPreference;
import com.android.settingslib.widget.SliderPreference;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Stock OxygenOS "Vibration intensity" page injected into Settings > Sound & vibration.
 *
 * <p>Exposes stock Settings keys, ranges, defaults, and live linear-motor previews:
 * <ul>
 *   <li>{@code haptic_feedback_enabled} (System, 0/1)</li>
 *   <li>{@code touch_stepless_vibration_intensity} (System, 1200..2400, step 100, default 2000)</li>
 *   <li>{@code touch_style_vibration_intensity} (System, 0=Crisp / 1=Gentle, default 0) — shown
 *       only when {@code oplus.hardware.vibrator_style_switch} is declared, matching stock
 *       {@code HapticsStyleController} (hidden on macan)</li>
 *   <li>{@code ring_stepless_vibration_intensity} (System, 700..2400, step 100, default 2400)</li>
 *   <li>{@code ringtone_vibrate_type} (Secure, 64/4/5/6/7/8/67, default 64)</li>
 *   <li>{@code notification_stepless_vibration_intensity} (System, 700..2400, step 100, default 1800)</li>
 * </ul>
 */
public final class HapticsSettingsActivity extends CollapsingToolbarBaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getSupportFragmentManager().findFragmentById(
                com.android.settingslib.collapsingtoolbar.R.id.content_frame) == null) {
            getSupportFragmentManager().beginTransaction()
                    .add(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new HapticsFragment())
                    .commit();
        }
    }

    public static final class HapticsFragment extends PreferenceFragmentCompat {
        private static final ExecutorService IO = Executors.newSingleThreadExecutor();

        private final Handler mMain = new Handler(Looper.getMainLooper());
        private final LinearmotorClient mClient = new LinearmotorClient();

        private boolean mSupportsTouchStyle;
        private SwitchPreferenceCompat mSystemHaptics;
        private SliderPreference mTouchSlider;
        private ListPreference mTouchStyle;
        private SliderPreference mRingSlider;
        private ListPreference mRingPattern;
        private SliderPreference mNotificationSlider;

        private final ContentObserver mObserver = new ContentObserver(mMain) {
            @Override
            public void onChange(boolean selfChange) {
                if (isResumed()) {
                    refresh();
                }
            }
        };

        private Context ctx() {
            return getPreferenceManager().getContext();
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            Context c = ctx();
            PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(c);
            setPreferenceScreen(screen);

            // --- Touch haptics section ---
            PreferenceCategory touchCat = new PreferenceCategory(c);
            touchCat.setTitle(R.string.system_haptics);
            screen.addPreference(touchCat);

            mSystemHaptics = new SwitchPreferenceCompat(c);
            mSystemHaptics.setTitle(R.string.system_haptics);
            mSystemHaptics.setSummary(R.string.system_haptics_tips);
            mSystemHaptics.setPersistent(false);
            mSystemHaptics.setOnPreferenceChangeListener((p, v) -> {
                boolean enabled = (Boolean) v;
                Keys.putSystemInt(c, HapticsPolicy.SETTING_HAPTIC_FEEDBACK_ENABLED,
                        enabled ? 1 : 0);
                updateTouchControlsEnabled(enabled);
                if (enabled) {
                    int strength = HapticsPolicy.clampTouchStrength(Keys.getSystemInt(
                            c, HapticsPolicy.SETTING_TOUCH_STRENGTH, HapticsPolicy.DEFAULT_TOUCH));
                    IO.execute(() -> mClient.vibrateEffect(
                            HapticsPolicy.PREVIEW_EFFECT_TOUCH, strength,
                            VibrationAttributes.USAGE_TOUCH, false));
                }
                return true;
            });
            touchCat.addPreference(mSystemHaptics);

            mTouchSlider = new SliderPreference(c);
            mTouchSlider.setTitle(R.string.haptic_feed_strength);
            mTouchSlider.setPersistent(false);
            mTouchSlider.setMin(HapticsPolicy.TOUCH_MIN);
            mTouchSlider.setMax(HapticsPolicy.STRENGTH_MAX);
            mTouchSlider.setSliderIncrement(HapticsPolicy.STRENGTH_STEP);
            mTouchSlider.setUpdatesContinuously(false);
            mTouchSlider.setOnPreferenceChangeListener((p, v) -> {
                int strength = HapticsPolicy.clampTouchStrength((Integer) v);
                Keys.putSystemInt(c, HapticsPolicy.SETTING_TOUCH_STRENGTH, strength);
                IO.execute(() -> mClient.vibrateEffect(
                        HapticsPolicy.PREVIEW_EFFECT_TOUCH, strength,
                        VibrationAttributes.USAGE_TOUCH, false));
                return true;
            });
            touchCat.addPreference(mTouchSlider);

            mSupportsTouchStyle = c.getPackageManager()
                    .hasSystemFeature(HapticsPolicy.FEATURE_VIBRATOR_STYLE_SWITCH);
            if (mSupportsTouchStyle) {
                mTouchStyle = new ListPreference(c);
                mTouchStyle.setTitle(R.string.touch_style_title);
                mTouchStyle.setDialogTitle(R.string.touch_style_title);
                mTouchStyle.setEntries(new CharSequence[] {
                        getString(R.string.touch_style_crisp),
                        getString(R.string.touch_style_gentle),
                });
                mTouchStyle.setEntryValues(new CharSequence[] {
                        String.valueOf(HapticsPolicy.TOUCH_STYLE_CRISP),
                        String.valueOf(HapticsPolicy.TOUCH_STYLE_GENTLE),
                });
                mTouchStyle.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
                mTouchStyle.setPersistent(false);
                mTouchStyle.setOnPreferenceChangeListener((p, v) -> {
                    int style = HapticsPolicy.normalizeTouchStyle(Integer.parseInt((String) v));
                    Keys.putSystemInt(c, HapticsPolicy.SETTING_TOUCH_STYLE, style);
                    int strength = HapticsPolicy.clampTouchStrength(Keys.getSystemInt(
                            c, HapticsPolicy.SETTING_TOUCH_STRENGTH, HapticsPolicy.DEFAULT_TOUCH));
                    IO.execute(() -> {
                        mClient.setTouchStyle(style);
                        mClient.vibrateEffect(HapticsPolicy.PREVIEW_EFFECT_TOUCH, strength,
                                VibrationAttributes.USAGE_TOUCH, false);
                    });
                    return true;
                });
                touchCat.addPreference(mTouchStyle);
            }

            // --- Ringtone & Notification section ---
            PreferenceCategory alertCat = new PreferenceCategory(c);
            alertCat.setTitle(R.string.string_vibration_intensity);
            screen.addPreference(alertCat);

            mRingSlider = new SliderPreference(c);
            mRingSlider.setTitle(R.string.oplus_ring_option_title);
            mRingSlider.setSummary(R.string.ring_vibration_intensity_purpose);
            mRingSlider.setPersistent(false);
            mRingSlider.setMin(HapticsPolicy.RING_MIN);
            mRingSlider.setMax(HapticsPolicy.STRENGTH_MAX);
            mRingSlider.setSliderIncrement(HapticsPolicy.STRENGTH_STEP);
            mRingSlider.setUpdatesContinuously(false);
            mRingSlider.setOnPreferenceChangeListener((p, v) -> {
                int strength = HapticsPolicy.clampRingStrength((Integer) v);
                Keys.putSystemInt(c, HapticsPolicy.SETTING_RING_STRENGTH, strength);
                int pattern = Keys.getSecureInt(
                        c, HapticsPolicy.SETTING_RINGTONE_VIBRATE_TYPE, HapticsPolicy.RINGTONE_SYNC);
                int previewEffect = HapticsPolicy.previewEffectForRingtonePattern(pattern, -1);
                if (previewEffect >= 0) {
                    IO.execute(() -> {
                        // Match stock StepLessVibrationPanelFragment: if ringtone preview is
                        // already vibrating, adjust live motor vmax without restarting the waveform.
                        if (mClient.getVibratorStatus() == 1) {
                            mClient.setVibratorStrength(strength);
                        } else {
                            mClient.vibrateEffect(previewEffect, strength,
                                    VibrationAttributes.USAGE_RINGTONE, false);
                        }
                    });
                }
                return true;
            });
            alertCat.addPreference(mRingSlider);

            mRingPattern = new ListPreference(c);
            mRingPattern.setTitle(R.string.ringtone_pattern_title);
            mRingPattern.setDialogTitle(R.string.ringtone_pattern_title);
            mRingPattern.setEntries(new CharSequence[] {
                    getString(R.string.ringtone_pattern_sync),
                    getString(R.string.ringtone_pattern_waltz),
                    getString(R.string.ringtone_pattern_syncopation),
                    getString(R.string.ringtone_pattern_heartbeat),
                    getString(R.string.ringtone_pattern_long),
                    getString(R.string.ringtone_pattern_volley),
                    getString(R.string.ringtone_pattern_none),
            });
            mRingPattern.setEntryValues(new CharSequence[] {
                    String.valueOf(HapticsPolicy.RINGTONE_SYNC),
                    String.valueOf(HapticsPolicy.RINGTONE_WALTZ),
                    String.valueOf(HapticsPolicy.RINGTONE_SYNCOPATION),
                    String.valueOf(HapticsPolicy.RINGTONE_HEARTBEAT),
                    String.valueOf(HapticsPolicy.RINGTONE_LONG),
                    String.valueOf(HapticsPolicy.RINGTONE_VOLLEY),
                    String.valueOf(HapticsPolicy.RINGTONE_NONE),
            });
            mRingPattern.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
            mRingPattern.setPersistent(false);
            mRingPattern.setOnPreferenceChangeListener((p, v) -> {
                int pattern = Integer.parseInt((String) v);
                if (!HapticsPolicy.isValidRingtonePattern(pattern)) {
                    pattern = HapticsPolicy.RINGTONE_SYNC;
                }
                final int selected = pattern;
                Keys.putSecureInt(c, HapticsPolicy.SETTING_RINGTONE_VIBRATE_TYPE, selected);
                int strength = HapticsPolicy.clampRingStrength(Keys.getSystemInt(
                        c, HapticsPolicy.SETTING_RING_STRENGTH, HapticsPolicy.DEFAULT_RING));
                int previewEffect = HapticsPolicy.previewEffectForRingtonePattern(selected, -1);
                IO.execute(() -> {
                    if (previewEffect < 0) {
                        mClient.cancelPreview();
                    } else {
                        mClient.vibrateEffect(previewEffect, strength,
                                VibrationAttributes.USAGE_RINGTONE, false);
                    }
                });
                return true;
            });
            alertCat.addPreference(mRingPattern);

            mNotificationSlider = new SliderPreference(c);
            mNotificationSlider.setTitle(R.string.oplus_notification_option_title);
            mNotificationSlider.setSummary(R.string.notification_vibration_intensity_purpose);
            mNotificationSlider.setPersistent(false);
            mNotificationSlider.setMin(HapticsPolicy.NOTIFICATION_MIN);
            mNotificationSlider.setMax(HapticsPolicy.STRENGTH_MAX);
            mNotificationSlider.setSliderIncrement(HapticsPolicy.STRENGTH_STEP);
            mNotificationSlider.setUpdatesContinuously(false);
            mNotificationSlider.setOnPreferenceChangeListener((p, v) -> {
                int strength = HapticsPolicy.clampNotificationStrength((Integer) v);
                Keys.putSystemInt(c, HapticsPolicy.SETTING_NOTIFICATION_STRENGTH, strength);
                // Stock StepLessVibrationPanelFragment previews notification strength with effect 1.
                IO.execute(() -> mClient.vibrateEffect(
                        HapticsPolicy.PREVIEW_EFFECT_NOTIFICATION, strength,
                        VibrationAttributes.USAGE_NOTIFICATION, false));
                return true;
            });
            alertCat.addPreference(mNotificationSlider);

            FooterPreference footer = new FooterPreference(c);
            footer.setSummary(mSupportsTouchStyle
                    ? R.string.touch_style_tips : R.string.haptics_footer);
            screen.addPreference(footer);
        }

        @Override
        public void onResume() {
            super.onResume();
            Context c = ctx();
            c.getContentResolver().registerContentObserver(
                    Keys.systemUri(HapticsPolicy.SETTING_HAPTIC_FEEDBACK_ENABLED),
                    false, mObserver, Keys.USER);
            c.getContentResolver().registerContentObserver(
                    Keys.systemUri(HapticsPolicy.SETTING_TOUCH_STRENGTH),
                    false, mObserver, Keys.USER);
            if (mSupportsTouchStyle) {
                c.getContentResolver().registerContentObserver(
                        Keys.systemUri(HapticsPolicy.SETTING_TOUCH_STYLE),
                        false, mObserver, Keys.USER);
            }
            c.getContentResolver().registerContentObserver(
                    Keys.systemUri(HapticsPolicy.SETTING_RING_STRENGTH),
                    false, mObserver, Keys.USER);
            c.getContentResolver().registerContentObserver(
                    Keys.systemUri(HapticsPolicy.SETTING_NOTIFICATION_STRENGTH),
                    false, mObserver, Keys.USER);
            c.getContentResolver().registerContentObserver(
                    Keys.secureUri(HapticsPolicy.SETTING_RINGTONE_VIBRATE_TYPE),
                    false, mObserver, Keys.USER);
            refresh();
        }

        @Override
        public void onPause() {
            ctx().getContentResolver().unregisterContentObserver(mObserver);
            IO.execute(mClient::cancelPreview);
            super.onPause();
        }

        private void refresh() {
            Context c = ctx();
            boolean hapticEnabled = Keys.getSystemInt(
                    c, HapticsPolicy.SETTING_HAPTIC_FEEDBACK_ENABLED, 1) != 0;
            int touch = HapticsPolicy.clampTouchStrength(Keys.getSystemInt(
                    c, HapticsPolicy.SETTING_TOUCH_STRENGTH, HapticsPolicy.DEFAULT_TOUCH));
            int ring = HapticsPolicy.clampRingStrength(Keys.getSystemInt(
                    c, HapticsPolicy.SETTING_RING_STRENGTH, HapticsPolicy.DEFAULT_RING));
            int pattern = Keys.getSecureInt(
                    c, HapticsPolicy.SETTING_RINGTONE_VIBRATE_TYPE, HapticsPolicy.RINGTONE_SYNC);
            if (!HapticsPolicy.isValidRingtonePattern(pattern)) {
                pattern = HapticsPolicy.RINGTONE_SYNC;
            }
            int notif = HapticsPolicy.clampNotificationStrength(Keys.getSystemInt(
                    c, HapticsPolicy.SETTING_NOTIFICATION_STRENGTH,
                    HapticsPolicy.DEFAULT_NOTIFICATION));

            mSystemHaptics.setChecked(hapticEnabled);
            mTouchSlider.setValue(touch);
            if (mTouchStyle != null) {
                int style = HapticsPolicy.normalizeTouchStyle(Keys.getSystemInt(
                        c, HapticsPolicy.SETTING_TOUCH_STYLE, HapticsPolicy.TOUCH_STYLE_CRISP));
                mTouchStyle.setValue(String.valueOf(style));
            }
            updateTouchControlsEnabled(hapticEnabled);

            mRingSlider.setValue(ring);
            mRingPattern.setValue(String.valueOf(pattern));
            mNotificationSlider.setValue(notif);
        }

        private void updateTouchControlsEnabled(boolean enabled) {
            mTouchSlider.setEnabled(enabled);
            if (mTouchStyle != null) {
                mTouchStyle.setEnabled(enabled);
            }
        }
    }
}
