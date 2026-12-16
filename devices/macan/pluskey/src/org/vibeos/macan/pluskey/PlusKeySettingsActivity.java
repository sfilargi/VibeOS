// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.pluskey;

import android.os.Bundle;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;

/**
 * Settings > Plus Key: what pressing and holding the key does (stock's page picks from a tab
 * strip with an illustration and a Set button; this is a plain list). Writes stock's
 * Settings.System key; nothing is the default.
 */
public final class PlusKeySettingsActivity extends PreferenceActivity {
    private ListPreference mAction;
    private ListPreference mCameraMode;
    private Preference mDescription;

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.pluskey_preferences);
        mAction = (ListPreference) findPreference("action");
        mCameraMode = (ListPreference) findPreference("camera_mode");
        mDescription = findPreference("description");

        mAction.setOnPreferenceChangeListener((p, value) -> {
            Settings.System.putString(getContentResolver(),
                    ActionKeyController.STATE_SETTING, (String) value);
            refresh((String) value);
            return true;
        });
        mCameraMode.setOnPreferenceChangeListener((p, value) -> {
            Settings.System.putString(getContentResolver(), Actions.CAMERA_MODE_SETTING,
                    (String) value);
            mCameraMode.setValue((String) value);
            return true;
        });

        // Targeting the current SDK draws edge to edge: keep the list clear of the bars.
        View content = findViewById(android.R.id.content);
        content.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        String action = PlusKeyLogic.normalizeAction(Settings.System.getString(
                getContentResolver(), ActionKeyController.STATE_SETTING));
        mAction.setValue(action);
        String mode = Settings.System.getString(getContentResolver(), Actions.CAMERA_MODE_SETTING);
        mCameraMode.setValue(Actions.MODE_SELFIE.equals(mode) || Actions.MODE_VIDEO.equals(mode)
                ? mode : Actions.MODE_PHOTO);
        refresh(action);
    }

    private void refresh(String action) {
        int summary;
        switch (action) {
            case PlusKeyLogic.ACTION_RING_MODE:
                summary = R.string.summary_ring_mode;
                break;
            case PlusKeyLogic.ACTION_NO_DISTURB:
                summary = R.string.summary_no_disturb;
                break;
            case PlusKeyLogic.ACTION_CAMERA:
                summary = R.string.summary_camera;
                break;
            case PlusKeyLogic.ACTION_FLASH_LIGHT:
                summary = R.string.summary_flash_light;
                break;
            case PlusKeyLogic.ACTION_SCREEN_SHOT:
                summary = R.string.summary_screenshot;
                break;
            default:
                summary = R.string.summary_nothing;
                break;
        }
        mDescription.setSummary(summary);
        mCameraMode.setEnabled(PlusKeyLogic.ACTION_CAMERA.equals(action));
    }
}
