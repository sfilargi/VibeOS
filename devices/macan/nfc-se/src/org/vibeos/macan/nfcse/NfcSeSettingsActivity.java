// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nfcse;

import android.app.ActionBar;
import android.app.Activity;
import android.nfc.NfcAdapter;
import android.os.Bundle;
import android.os.SystemProperties;
import android.provider.Settings;
import android.se.omapi.Reader;
import android.se.omapi.SEService;
import android.util.TypedValue;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.vibeos.macan.nfcse.core.HceAccessCardCodec;
import org.vibeos.macan.nfcse.core.MultiSeRouter;

import java.util.List;
import java.util.concurrent.Executors;

/**
 * Settings -> Connected devices -> Connection preferences -> "Secure element & card routing".
 *
 * Exposes W6.16 user controls:
 * - Multi-SE active payment location selector (HCE / Embedded SE / SIM1 / SIM2)
 * - HCE access-card region control toggle & reset
 * - Smart card switch status note (disabled on global EX01 / excluded DeepThinker + Wallet)
 * - NFC antenna area hint (upper rear, x=34mm, y=48mm on 68x146mm)
 * - Live NFC chip & OMAPI reader summary
 */
public final class NfcSeSettingsActivity extends Activity {
    private RadioGroup mSeGroup;
    private TextView mSeSummary;
    private Switch mHceRegionSwitch;
    private Button mResetHceButton;
    private TextView mStatusText;
    private SEService mSeService;
    private boolean mSuppressRadioCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActionBar ab = getActionBar();
        if (ab != null) {
            ab.setDisplayHomeAsUpEnabled(true);
            ab.setTitle(R.string.nfc_se_settings_title);
        }

        int pad = dp(20);
        int gap = dp(12);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        // Section 1: Multi-SE payment location
        root.addView(sectionHeader(getString(R.string.multise_section_title)));
        mSeSummary = bodyText(getString(R.string.multise_section_summary));
        root.addView(mSeSummary);

        mSeGroup = new RadioGroup(this);
        mSeGroup.setOrientation(RadioGroup.VERTICAL);
        mSeGroup.setPadding(0, dp(8), 0, gap);
        mSeGroup.setOnCheckedChangeListener((group, checkedId) -> {
            if (mSuppressRadioCallback) return;
            RadioButton rb = group.findViewById(checkedId);
            if (rb != null && rb.getTag() instanceof String) {
                String se = (String) rb.getTag();
                NfcSeApp app = NfcSeApp.get();
                if (app != null && app.getMultiSeController() != null) {
                    app.getMultiSeController().selectActiveSeByUser(se);
                } else {
                    Settings.Global.putInt(getContentResolver(),
                            MultiSeRouter.SETTING_MULTISE_ACTIVE_BY_USER, 1);
                    Settings.Global.putString(getContentResolver(),
                            MultiSeRouter.SETTING_MULTISE_ACTIVE, se);
                }
                Toast.makeText(this, getString(R.string.multise_applied_toast, displayName(se)),
                        Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(mSeGroup);

        // Section 2: HCE access-card region control
        root.addView(divider());
        root.addView(sectionHeader(getString(R.string.hce_region_title)));
        root.addView(bodyText(getString(R.string.hce_region_summary)));

        mHceRegionSwitch = new Switch(this);
        mHceRegionSwitch.setText(R.string.hce_region_switch_label);
        mHceRegionSwitch.setPadding(0, dp(8), 0, dp(8));
        mHceRegionSwitch.setOnCheckedChangeListener((btn, isChecked) -> {
            Settings.Global.putInt(getContentResolver(),
                    "vibeos_hce_accesscard_region_enabled", isChecked ? 1 : 0);
            if (!isChecked) {
                resetHceTypeAConfig();
            }
            updateStatus();
        });
        root.addView(mHceRegionSwitch);

        mResetHceButton = new Button(this);
        mResetHceButton.setText(R.string.hce_reset_button);
        mResetHceButton.setOnClickListener(v -> {
            resetHceTypeAConfig();
            Toast.makeText(this, R.string.hce_reset_done, Toast.LENGTH_SHORT).show();
        });
        root.addView(mResetHceButton);

        // Section 3: NFC antenna position hint
        root.addView(divider());
        root.addView(sectionHeader(getString(R.string.antenna_hint_title)));
        root.addView(bodyText(getString(R.string.antenna_hint_body)));

        // Section 4: Smart card switching note
        root.addView(divider());
        root.addView(sectionHeader(getString(R.string.smart_switch_title)));
        root.addView(bodyText(getString(R.string.smart_switch_summary)));

        // Section 5: Live hardware & OMAPI reader status
        root.addView(divider());
        root.addView(sectionHeader(getString(R.string.diagnostics_title)));
        mStatusText = bodyText("");
        root.addView(mStatusText);

        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        NfcSeApp app = NfcSeApp.get();
        if (app != null && app.getMultiSeController() != null) {
            NfcAdapter adapter = NfcAdapter.getDefaultAdapter(this);
            if (adapter != null && adapter.isEnabled()) {
                app.getMultiSeController().refreshSupportedSeList(adapter);
            }
        }
        populateMultiSeOptions();
        boolean regionOn = Settings.Global.getInt(
                getContentResolver(), "vibeos_hce_accesscard_region_enabled", 1) == 1
                && SystemProperties.getBoolean(HceAccessCardCodec.PROP_HCE_ACCESSCARD, true);
        mHceRegionSwitch.setChecked(regionOn);
        connectOmapiForStatus();
        updateStatus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mSeService != null && mSeService.isConnected()) {
            try {
                mSeService.shutdown();
            } catch (Throwable ignored) {
            }
        }
        mSeService = null;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void populateMultiSeOptions() {
        mSuppressRadioCallback = true;
        try {
            mSeGroup.removeAllViews();
            String rawList = Settings.Global.getString(
                    getContentResolver(), MultiSeRouter.SETTING_MULTISE_LIST);
            String active = Settings.Global.getString(
                    getContentResolver(), MultiSeRouter.SETTING_MULTISE_ACTIVE);
            if (active == null || active.isEmpty()) {
                active = MultiSeRouter.SE_HCE;
            }
            List<String> items = MultiSeRouter.parseSeList(rawList);
            NfcAdapter adapter = NfcAdapter.getDefaultAdapter(this);
            boolean nfcOn = adapter != null && adapter.isEnabled();
            mSeSummary.setText(nfcOn
                    ? R.string.multise_section_summary
                    : R.string.multise_nfc_off_summary);
            int id = 100;
            for (String se : items) {
                RadioButton rb = new RadioButton(this);
                rb.setId(id++);
                rb.setTag(se);
                rb.setText(displayName(se));
                rb.setEnabled(nfcOn);
                rb.setPadding(dp(8), dp(10), dp(8), dp(10));
                mSeGroup.addView(rb);
                if (se.equals(active)) {
                    rb.setChecked(true);
                }
            }
        } finally {
            mSuppressRadioCallback = false;
        }
    }

    private void resetHceTypeAConfig() {
        NfcSeApp app = NfcSeApp.get();
        if (app != null && app.getAdapterService() != null) {
            app.getAdapterService().setHceTypeAConfig(false, null, null, null);
        }
        Settings.Global.putInt(getContentResolver(), HceAccessCardCodec.SETTING_MODE, 0);
        Settings.Global.putString(getContentResolver(), HceAccessCardCodec.SETTING_ATQA, "");
        Settings.Global.putString(getContentResolver(), HceAccessCardCodec.SETTING_SAK, "");
        Settings.Global.putString(getContentResolver(), HceAccessCardCodec.SETTING_UID, "");
    }

    private void connectOmapiForStatus() {
        try {
            mSeService = new SEService(this, Executors.newSingleThreadExecutor(),
                    () -> runOnUiThread(this::updateStatus));
        } catch (Throwable ignored) {
        }
    }

    private void updateStatus() {
        StringBuilder sb = new StringBuilder();
        NfcSeApp app = NfcSeApp.get();
        String chip = (app != null && app.getOplusNfcHal() != null)
                ? app.getOplusNfcHal().getChipVersionName()
                : SystemProperties.get("persist.sys.nfc.chip_name", "unknown");
        sb.append("NFC controller: ").append(chip).append('\n');
        sb.append("Antenna area: ")
                .append(SystemProperties.get("persist.sys.oplus.nfc.antenna_area", "top"))
                .append(" (34 mm, 48 mm on 68 x 146 mm)\n");
        sb.append("HCE access card mode: ")
                .append(Settings.Global.getInt(
                        getContentResolver(), HceAccessCardCodec.SETTING_MODE, 0))
                .append('\n');
        sb.append("OMAPI readers: ");
        if (mSeService != null && mSeService.isConnected()) {
            Reader[] readers = mSeService.getReaders();
            if (readers.length == 0) {
                sb.append("none");
            } else {
                for (int i = 0; i < readers.length; i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(readers[i].getName())
                            .append(readers[i].isSecureElementPresent() ? " (present)" : " (absent)");
                }
            }
        } else {
            sb.append("connecting...");
        }
        mStatusText.setText(sb.toString());
    }

    private String displayName(String token) {
        if (MultiSeRouter.SE_HCE.equals(token)) {
            return getString(R.string.se_name_hce);
        }
        if (MultiSeRouter.SE_ESE.equals(token)) {
            return getString(R.string.se_name_ese);
        }
        if (MultiSeRouter.SE_SIM1.equals(token)) {
            return getString(R.string.se_name_sim1);
        }
        if (MultiSeRouter.SE_SIM2.equals(token)) {
            return getString(R.string.se_name_sim2);
        }
        return token;
    }

    private TextView sectionHeader(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setPadding(0, dp(10), 0, dp(4));
        return tv;
    }

    private TextView bodyText(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setPadding(0, dp(2), 0, dp(6));
        return tv;
    }

    private View divider() {
        View v = new View(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        lp.topMargin = dp(8);
        lp.bottomMargin = dp(8);
        v.setLayoutParams(lp);
        v.setBackgroundColor(0x22888888);
        return v;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
