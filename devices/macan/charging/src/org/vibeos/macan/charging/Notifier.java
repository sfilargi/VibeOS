// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/**
 * The stock notifications (q6/d.java NotifyUtil): ids, channel ids (misspellings included),
 * channel names and importance, texts, ongoing/autocancel and actions. Every stock channel
 * has lights in 0xFF00FF00 and vibration. The small icon is our own battery glyph.
 */
final class Notifier {
    static final int ID_TORCH_IN = 10;
    static final int ID_TORCH_OUT = 11;
    static final int ID_HOTSPOT_CLOSING = 12;
    static final int ID_HOTSPOT_CLOSED = 13;
    static final int ID_HIGHTEMP = 18;
    static final int ID_SMART_RECOMMEND_OFF = 23;
    static final int ID_SMART_IN_PROGRESS = 24;
    static final int ID_BMS_HEAT = 27;
    static final int ID_LIMIT_REACHED = 28;
    static final int ID_LIMIT_RECOMMEND = 32;
    static final int ID_RESUME = 33;
    static final int ID_RAPID_GUIDE = 36;
    static final int ID_BYPASS = 100;

    // PendingIntent flags exactly as stock passes them.
    private static final int PI_IMMUTABLE = PendingIntent.FLAG_IMMUTABLE;                 // 67108864
    private static final int PI_IMMUTABLE_CURRENT =
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;            // 201326592
    private static final int PI_IMMUTABLE_CANCEL =
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_CANCEL_CURRENT;            // 335544320

    private final Context mContext;
    private final NotificationManager mNm;
    private boolean mSmartShown;    // f19926k
    private boolean mBmsShown;      // f19927l
    private boolean mSmartPending;  // f19928m
    private String mSmartEnd = "";

    Notifier(Context c) {
        mContext = c;
        mNm = c.getSystemService(NotificationManager.class);
    }

    private void channel(String id, CharSequence name, int importance, String description) {
        NotificationChannel ch = new NotificationChannel(id, name, importance);
        ch.setDescription(description);
        ch.enableLights(true);
        ch.setLightColor(0xFF00FF00);
        ch.enableVibration(true);
        mNm.createNotificationChannel(ch);
    }

    private String s(int id) {
        return mContext.getString(id);
    }

    private PendingIntent activity(Class<?> cls) {
        Intent i = new Intent(mContext, cls);
        return PendingIntent.getActivity(mContext, 0, i, PI_IMMUTABLE_CURRENT);
    }

    private PendingIntent action(String action, int flags) {
        return PendingIntent.getBroadcast(mContext, 0, ActionReceiver.intent(mContext, action), flags);
    }

    private Notification.Builder builder(String channel, String title, String text) {
        Notification.Builder b = new Notification.Builder(mContext, channel)
                .setSmallIcon(R.drawable.ic_charging)
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text));
        if (title != null) {
            b.setContentTitle(title);
            b.setStyle(new Notification.BigTextStyle().setBigContentTitle(title).bigText(text));
        }
        return b;
    }

    private Notification.Action button(int label, PendingIntent pi) {
        return new Notification.Action.Builder(null, s(label), pi).build();
    }

    void cancel(int id) {
        mNm.cancel(id);
    }

    // --- Smart charging (A.1a) ---

    /** Notification 24 (q6/d T()); suppressed while the BMS-heating notification is up. */
    void smartInProgress(String endTime) {
        mSmartEnd = endTime;
        if (mSmartShown || mBmsShown) {
            if (mBmsShown) {
                mSmartPending = true;
            }
            return;
        }
        String title = s(R.string.smart_charge_protection_notification_title);
        channel("smart_charge_protectoin_getin_channel_id", title,
                NotificationManager.IMPORTANCE_HIGH, "ChargeProtectionMode");
        String text = mContext.getString(R.string.smart_charge_protection_notification_content_vibeos, endTime);
        Notification n = builder("smart_charge_protectoin_getin_channel_id", title, text)
                .setContentIntent(activity(HealthActivity.class))
                .setOngoing(true)
                .setAutoCancel(false)
                .addAction(button(R.string.smart_charge_protection_notification_exit,
                        action(ActionReceiver.SMART_END, PI_IMMUTABLE)))
                .build();
        mNm.notify(ID_SMART_IN_PROGRESS, n);
        mSmartShown = true;
        mSmartPending = false;
        Keys.put(mContext, Keys.PROTECT_CURRENT, 1);
    }

    /** q6/d i(): cancel 24. */
    void cancelSmartInProgress() {
        mNm.cancel(ID_SMART_IN_PROGRESS);
        mSmartShown = false;
        mSmartPending = false;
        Keys.put(mContext, Keys.PROTECT_CURRENT, 0);
    }

    boolean smartShown() {
        return mSmartShown;
    }

    /**
     * Notification 23 (q6/d l0()). Stock's "Turn off" broadcasts smartchargeprotection.close,
     * whose handler (x8/k msg 110) only opens the health page; we open it directly, as an
     * activity started from a notification's broadcast would be a trampoline.
     */
    void smartRecommendOff() {
        channel("smart_charge_protectoin_guide_channel_id", s(R.string.smart_charge_protection_title),
                NotificationManager.IMPORTANCE_DEFAULT, "ChargeProtectionMode");
        Notification n = builder("smart_charge_protectoin_guide_channel_id",
                s(R.string.smart_charge_protection_recommend_close_title),
                s(R.string.smart_charge_protection_recommend_close_content))
                .setContentIntent(activity(HealthActivity.class))
                .addAction(button(R.string.smart_charge_protection_recommend_button,
                        PendingIntent.getActivity(mContext, 1,
                                new Intent(mContext, HealthActivity.class), PI_IMMUTABLE_CANCEL)))
                .setAutoCancel(true)
                .build();
        mNm.notify(ID_SMART_RECOMMEND_OFF, n);
    }

    // --- BMS heating (A.8) ---

    /** Notification 27 (q6/d R()): replaces 24 while it is up. */
    void bmsHeat() {
        if (mSmartShown) {
            mNm.cancel(ID_SMART_IN_PROGRESS);
            mSmartShown = false;
            mSmartPending = true;
        }
        String title = s(R.string.extremely_cold_mode_notification_title);
        channel("bms_heat_active", title, NotificationManager.IMPORTANCE_HIGH, "BmsHeatActiveMode");
        Notification n = builder("bms_heat_active", title, s(R.string.extremely_cold_mode_notification_content))
                .setContentIntent(activity(HealthActivity.class))
                .setOngoing(true)
                .setAutoCancel(false)
                .build();
        mNm.notify(ID_BMS_HEAT, n);
        mBmsShown = true;
    }

    void cancelBmsHeat() {
        mNm.cancel(ID_BMS_HEAT);
        mBmsShown = false;
        if (mSmartPending) {
            smartInProgress(mSmartEnd);
        }
    }

    // --- Custom charging limit, resume (A.2, A.3) ---

    /** Notification 28 (q6/d S()). */
    void limitReached(int level) {
        String title = s(R.string.regular_charge_protection_notification_title);
        channel("regular_charge_protectoin_getin_channel_id", title,
                NotificationManager.IMPORTANCE_HIGH, "ChargeProtectionMode");
        String text = s(R.string.regular_charge_protection_notification_content) + " " + level + "%";
        Notification n = builder("regular_charge_protectoin_getin_channel_id", title, text)
                .setContentIntent(activity(HealthActivity.class))
                .addAction(button(R.string.regular_charge_protection_notification_button,
                        action(ActionReceiver.LIMIT_CHARGE_FULL, PI_IMMUTABLE_CANCEL)))
                .setOngoing(true)
                .setAutoCancel(false)
                .build();
        mNm.notify(ID_LIMIT_REACHED, n);
    }

    /** Notification 32 (q6/d d0()). */
    void limitRecommend() {
        String title = s(R.string.regular_charge_protection_recommend_notication_title);
        channel("regular_charge_protectoin_getin_channel_id", title,
                NotificationManager.IMPORTANCE_HIGH, "ChargeProtectionMode");
        Notification n = builder("regular_charge_protectoin_getin_channel_id", title,
                s(R.string.regular_charge_protection_recommend_notication_content))
                .setContentIntent(activity(HealthActivity.class))
                .setOngoing(false)
                .setAutoCancel(true)
                .build();
        mNm.notify(ID_LIMIT_RECOMMEND, n);
    }

    /** Notification 33 (q6/d e0()). */
    void resumed() {
        String title = s(R.string.resume_charge_notification_title);
        String text = s(R.string.resume_charge_function_content);
        channel("charge_protectoin_getin_channel_id", title, NotificationManager.IMPORTANCE_HIGH, text);
        Notification n = builder("charge_protectoin_getin_channel_id", title, text)
                .setContentIntent(activity(HealthActivity.class))
                .setOngoing(true)
                .setAutoCancel(false)
                .build();
        mNm.notify(ID_RESUME, n);
    }

    // --- Smart rapid charging (A.1b) ---

    /** Notification 36 (q6/d k0()); the trip variant never runs on macan (one_key_power_save). */
    void rapidGuide(boolean lowBattery) {
        String title = s(R.string.smart_charge_recommend_open_title);
        channel("smart_charge_guide_open_channel_id", title, NotificationManager.IMPORTANCE_HIGH,
                s(R.string.smart_charge_being_notification_content));
        String text = s(lowBattery ? R.string.smart_charge_recommend_open_low_power_content
                : R.string.smart_charge_recommend_open_content);
        Intent open = new Intent(mContext, ChargeSettingsActivity.class)
                .setAction(ChargeSettingsActivity.ACTION_GUIDE_OPEN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Notification.Builder b = builder("smart_charge_guide_open_channel_id", title, text)
                .setContentIntent(activity(ChargeSettingsActivity.class))
                .setOngoing(false)
                .addAction(button(R.string.smart_charge_recommend_button,
                        PendingIntent.getActivity(mContext, 0, open, PI_IMMUTABLE_CANCEL)))
                .setAutoCancel(true);
        if (lowBattery) {
            b.addAction(button(R.string.smart_charge_being_notification_no_more,
                    action(ActionReceiver.RAPID_GUIDE_NOMORE, PI_IMMUTABLE)));
        }
        mNm.notify(ID_RAPID_GUIDE, b.build());
    }

    // --- Bypass charging (A.4) ---

    /** Notification 100 (a9/a). */
    void bypass() {
        String name = s(R.string.bypass_charge_mode_title);
        channel("bypass_charge_open_channel_id", name, NotificationManager.IMPORTANCE_HIGH, "BypassCharge");
        Notification n = builder("bypass_charge_open_channel_id", s(R.string.bypass_charge_notify_title),
                s(R.string.bypass_charge_notify_content))
                .setContentIntent(activity(ChargeSettingsActivity.class))
                .addAction(button(R.string.bypass_charge_notify_action,
                        action(ActionReceiver.BYPASS_CLOSE, PI_IMMUTABLE)))
                .setOngoing(true)
                .setAutoCancel(false)
                .build();
        mNm.notify(ID_BYPASS, n);
    }

    // --- High temperature (A.5) ---

    /** Notification 12: the hotspot countdown (x7/a.e). */
    void hotspotClosing(int seconds) {
        channel("AbnormalPowerConsumption", s(R.string.notify_screenoff_unrestrict_title),
                NotificationManager.IMPORTANCE_HIGH, "AbnormalPowerConsumption");
        Notification n = builder("AbnormalPowerConsumption", null,
                mContext.getString(R.string.high_temp_hotspot_closing, seconds))
                .addAction(button(R.string.high_temp_close,
                        action(ActionReceiver.THERMAL_NOTIFY_FIRST, PI_IMMUTABLE)))
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setAutoCancel(false)
                .build();
        mNm.notify(ID_HOTSPOT_CLOSING, n);
    }

    /** Notification 13: the hotspot was turned off. */
    void hotspotClosed() {
        channel("ThermalChanelId", s(R.string.thermal_channel), NotificationManager.IMPORTANCE_DEFAULT,
                "ThermalChanelId");
        Notification n = builder("ThermalChanelId", null, s(R.string.high_temp_hotspot_closed))
                .setAutoCancel(true)
                .build();
        mNm.notify(ID_HOTSPOT_CLOSED, n);
    }

    /** Notification 18, important variant (q6/d X(true, ...)): the second step. */
    void highTemp() {
        channel("hightemp_protect_channel_id", "HighTemp Protect", NotificationManager.IMPORTANCE_HIGH,
                "hightemp_protect");
        Notification n = builder("hightemp_protect_channel_id", null,
                s(R.string.hightemp_protect_notification_text))
                .setAutoCancel(false)
                .build();
        mNm.notify(ID_HIGHTEMP, n);
    }

    // --- Torch high-temperature protection (stock TorchManagerService) ---

    private void torchChannel(String id, CharSequence name, int importance) {
        NotificationChannel ch = new NotificationChannel(id, name, importance);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        mNm.createNotificationChannel(ch);
    }

    /** Notification 10: 30 s torch warning (TorchManagerService.handleNotifyIn). */
    void torchCountdown(int seconds) {
        torchChannel("TORCH_HIGH_TEMPERATURE_PROTECT_IN", "flashlight_in",
                NotificationManager.IMPORTANCE_HIGH);
        String title = mContext.getString(R.string.torch_protect_high_temp_alert_flashlight_title, seconds);
        String closeNow = s(R.string.torch_protect_high_temp_alert_flashlight_closed_now);
        PendingIntent pi = action(ActionReceiver.TORCH_CLOSE_NOW, PI_IMMUTABLE_CANCEL);
        Notification n = builder("TORCH_HIGH_TEMPERATURE_PROTECT_IN", null, title + "\n" + closeNow)
                .setContentIntent(pi)
                .addAction(button(R.string.torch_protect_high_temp_alert_flashlight_closed_now, pi))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .build();
        mNm.notify(ID_TORCH_IN, n);
    }

    /** Notification 10: hard high-temp block (TorchManagerService.handleHighProtectNotifyIn). */
    void torchUnavailable() {
        torchChannel("TORCH_HIGH_TEMPERATURE_PROTECT_IN", "flashlight_in",
                NotificationManager.IMPORTANCE_HIGH);
        Notification n = builder("TORCH_HIGH_TEMPERATURE_PROTECT_IN", null,
                s(R.string.torch_protect_high_temp_notification))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .build();
        mNm.notify(ID_TORCH_IN, n);
    }

    /** Notification 11: torch turned off after 30 s (TorchManagerService.handleNotifyOut). */
    void torchTurnedOff() {
        torchChannel("TORCH_HIGH_TEMPERATURE_PROTECT_OUT", "flashlight_out",
                NotificationManager.IMPORTANCE_DEFAULT);
        Notification n = builder("TORCH_HIGH_TEMPERATURE_PROTECT_OUT", null,
                s(R.string.torch_protect_high_temp_alert_flashlight_closed_title))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(false)
                .setAutoCancel(false)
                .build();
        mNm.notify(ID_TORCH_OUT, n);
    }
}
