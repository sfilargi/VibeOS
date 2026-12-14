// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.app.TimePickerDialog;
import android.content.res.Configuration;
import android.graphics.Color;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.format.DateFormat;
import android.text.style.ForegroundColorSpan;

import androidx.fragment.app.Fragment;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.widget.BannerMessagePreference;
import com.android.settingslib.widget.SliderPreference;

import java.text.NumberFormat;
import java.util.Calendar;

/**
 * "Battery health" (stock BatteryHealthActivity; spec A.7, C.2.4), injected into
 * Settings > Battery: the capacity with stock's warnings and colours, Battery Booster, and
 * the charging switches stock keeps on this page: Smart charging (fixed schedule), Custom
 * charging limit, Resume charging at 95 %.
 */
public final class HealthActivity extends SettingsPage {
    @Override
    protected Fragment fragment() {
        return new HealthFragment();
    }

    public static final class HealthFragment extends Page {

        private BannerMessagePreference mWarning;
        private Preference mCapacity;
        private SwitchPreferenceCompat mSmart;
        private Preference mReadyBy;
        private SwitchPreferenceCompat mLimit;
        private SliderPreference mLevel;
        private SwitchPreferenceCompat mResume;

        @Override
        public void onCreatePreferences(android.os.Bundle saved, String rootKey) {
            PreferenceScreen s = screen();

            mWarning = new BannerMessagePreference(ctx());
            mWarning.setAttentionLevel(BannerMessagePreference.AttentionLevel.MEDIUM);
            mWarning.setPositiveButtonVisible(false);
            mWarning.setNegativeButtonVisible(false);
            mWarning.setDismissButtonVisible(false);
            mWarning.setVisible(false);
            s.addPreference(mWarning);

            mCapacity = text(R.string.battery_health_max_capacity);
            s.addPreference(mCapacity);
            Preference about = new Preference(ctx());
            about.setSummary(R.string.battery_health_describe_content_new);
            about.setSelectable(false);
            s.addPreference(about);

            Preference booster = text(R.string.charge_health_optimization);
            booster.setSummary(R.string.charge_health_optimization_details);
            s.addPreference(booster);

            PreferenceCategory smart = new PreferenceCategory(ctx());
            s.addPreference(smart);
            mSmart = toggle(R.string.smart_charge_protection_title, R.string.smart_charge_protection_content_vibeos);
            mSmart.setOnPreferenceChangeListener((p, v) -> {
                boolean on = (Boolean) v;
                charging().post(() -> charging().protection.setSmartSwitch(on));
                return true;
            });
            smart.addPreference(mSmart);
            mReadyBy = new Preference(ctx());
            mReadyBy.setTitle(R.string.smart_charge_ready_by_title);
            mReadyBy.setPersistent(false);
            mReadyBy.setOnPreferenceClickListener(p -> {
                pickReadyBy();
                return true;
            });
            smart.addPreference(mReadyBy);

            PreferenceCategory limit = new PreferenceCategory(ctx());
            s.addPreference(limit);
            mLimit = toggle(R.string.regular_charge_protection_title, 0);
            mLimit.setOnPreferenceChangeListener((p, v) -> {
                boolean on = (Boolean) v;
                charging().post(() -> charging().protection.setLimitSwitch(on));
                return true;
            });
            limit.addPreference(mLimit);
            mLevel = new SliderPreference(ctx());
            mLevel.setTitle(R.string.regular_charge_protection_level_description);
            mLevel.setPersistent(false);
            // RegularChargePowerLevelPicker: 80..100 % in steps of 5, saved while dragging.
            mLevel.setMax(ChargeLimit.MAX);
            mLevel.setMin(ChargeLimit.MIN);
            mLevel.setSliderIncrement(ChargeLimit.STEP);
            mLevel.setTickVisible(true);
            mLevel.setUpdatesContinuously(true);
            mLevel.setOnPreferenceChangeListener((p, v) -> {
                int level = (Integer) v;
                mLevel.setSummary(getString(R.string.percent, level));
                charging().post(() -> charging().protection.setLimitLevel(level));
                return true;
            });
            limit.addPreference(mLevel);
            Preference limitInfo = new Preference(ctx());
            limitInfo.setSummary(R.string.regular_charge_protection_content);
            limitInfo.setSelectable(false);
            limit.addPreference(limitInfo);

            mResume = toggle(R.string.resume_charge_function_title, R.string.resume_charge_function_content);
            mResume.setVisible(false);
            mResume.setOnPreferenceChangeListener((p, v) -> {
                boolean on = (Boolean) v;
                charging().post(() -> charging().protection.setResume(on));
                return true;
            });
            limit.addPreference(mResume);
        }

        @Override
        String[] watched() {
            return new String[] {Keys.SMART_PROTECT_SWITCH, Keys.SMART_READY_BY, Keys.LIMIT_SWITCH,
                    Keys.LIMIT_LEVEL, Keys.RESUME_SWITCH};
        }

        @Override
        void refresh() {
            mSmart.setChecked(Keys.smartProtectOn(ctx()));
            int minute = Protection.readyBy(ctx());
            mReadyBy.setSummary(formatMinute(minute));
            mReadyBy.setEnabled(mSmart.isChecked());
            boolean limitOn = Keys.limitOn(ctx());
            mLimit.setChecked(limitOn);
            int stored = Keys.limitLevel(ctx());
            int fix = ChargeLimit.pickerWriteBack(stored);
            if (fix != ChargeLimit.MISSING) {
                charging().post(() -> charging().protection.setLimitLevel(fix));
            }
            int level = ChargeLimit.pickerLevel(stored);
            mLevel.setValue(level);
            mLevel.setSummary(getString(R.string.percent, level));
            mLevel.setEnabled(limitOn);
            mResume.setChecked(Keys.get(ctx(), Keys.RESUME_SWITCH, 1) == 1);
            // eco is set by Protection.start() on the handler thread: read it there, which
            // queues behind the start-up if the app has only just started.
            charging().post(() -> {
                boolean eco = charging().protection.eco();
                mMain.post(() -> {
                    if (isAdded()) {
                        mResume.setVisible(eco);
                    }
                });
            });
            load(() -> charging().hal.getUIsohValue(), this::showCapacity);
        }

        private String formatMinute(int minute) {
            Calendar c = Calendar.getInstance();
            c.set(Calendar.HOUR_OF_DAY, minute / 60);
            c.set(Calendar.MINUTE, minute % 60);
            return DateFormat.getTimeFormat(ctx()).format(c.getTime());
        }

        private void pickReadyBy() {
            int minute = Protection.readyBy(ctx());
            new TimePickerDialog(getActivity(), (v, h, m) -> {
                int value = h * 60 + m;
                charging().post(() -> charging().protection.setReadyBy(value));
                mReadyBy.setSummary(formatMinute(value));
            }, minute / 60, minute % 60, DateFormat.is24HourFormat(ctx())).show();
        }

        private boolean dark() {
            return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
        }

        private static CharSequence colored(CharSequence s, int color) {
            SpannableString span = new SpannableString(s);
            span.setSpan(new ForegroundColorSpan(color), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return span;
        }

        /** BatteryHealthDataPreference.o() and BatteryHealthWarningPreference.r(). */
        private void showCapacity(int soh) {
            NumberFormat pct = NumberFormat.getPercentInstance();
            int red = Color.parseColor(dark() ? "#FF6C61" : "#DB382C");
            int blue = Color.parseColor(dark() ? "#5476FF" : "#2D40E9");
            switch (HealthDisplay.value(soh)) {
                case PERCENT:
                    mCapacity.setSummary(pct.format(soh / 100.0));
                    break;
                case PERCENT_LOW:
                    mCapacity.setSummary(colored(pct.format(soh / 100.0), red));
                    break;
                case CALCULATING:
                    mCapacity.setSummary(colored(getString(R.string.battery_health_calculate), blue));
                    break;
                default:
                    mCapacity.setSummary(colored(getString(R.string.battery_health_obtain_fail), red));
                    break;
            }
            int warning;
            switch (HealthDisplay.warning(soh)) {
                case LOW:
                    warning = R.string.battery_health_value_too_low_old;
                    break;
                case UNKNOWN:
                    warning = R.string.battery_health_obtain_unknown_content_old;
                    break;
                case ABNORMAL:
                    warning = R.string.battery_health_obtain_abnormal_content_old;
                    break;
                case THIRD_PARTY:
                    warning = R.string.battery_health_obtain_fail_content_old;
                    break;
                case CALCULATING:
                    warning = R.string.battery_health_calculate_content;
                    break;
                default:
                    warning = 0;
                    break;
            }
            if (warning != 0) {
                mWarning.setTitle(warning);
            }
            mWarning.setVisible(warning != 0);
        }
    }
}
