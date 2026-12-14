/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.irremote;

import android.content.SharedPreferences;
import android.hardware.ConsumerIrManager;
import android.os.Bundle;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import org.vibeos.irremote.core.IrButton;
import org.vibeos.irremote.core.IrSignal;
import org.vibeos.irremote.core.TvBrand;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Offline Material 3 TV IR remote using AOSP ConsumerIrManager. */
public class MainActivity extends AppCompatActivity {
    private static final String TAG = "VibeOSIrRemote";
    private static final String PREFS_NAME = "vibeos_ir_remote";
    private static final String KEY_BRAND = "selected_brand";

    private ConsumerIrManager mIrManager;
    private boolean mHasEmitter;
    private TvBrand mSelectedBrand = TvBrand.SAMSUNG;
    private boolean mToggleBit = false;
    private TextView mStatusView;

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        mStatusView = findViewById(R.id.status_text);
        mIrManager = getSystemService(ConsumerIrManager.class);
        mHasEmitter = mIrManager != null && mIrManager.hasIrEmitter();

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        mSelectedBrand = TvBrand.fromNameOrDefault(prefs.getString(KEY_BRAND, null));

        setupBrandPicker(prefs);
        bindButtons();
        updateStatus(null);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mExecutor.shutdownNow();
    }

    private void setupBrandPicker(SharedPreferences prefs) {
        MaterialAutoCompleteTextView brandDropdown = findViewById(R.id.brand_dropdown);
        TvBrand[] brands = TvBrand.values();
        String[] labels = new String[brands.length];
        for (int i = 0; i < brands.length; i++) {
            labels[i] = brands[i].getDisplayName();
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_list_item_1, labels);
        brandDropdown.setAdapter(adapter);
        brandDropdown.setText(mSelectedBrand.getDisplayName(), false);
        brandDropdown.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < brands.length) {
                mSelectedBrand = brands[position];
                prefs.edit().putString(KEY_BRAND, mSelectedBrand.name()).apply();
                updateStatus(null);
            }
        });
    }

    private void bindButtons() {
        bindButton(R.id.btn_power, IrButton.POWER);
        bindButton(R.id.btn_input, IrButton.INPUT);
        bindButton(R.id.btn_mute, IrButton.MUTE);

        bindButton(R.id.btn_vol_up, IrButton.VOL_UP);
        bindButton(R.id.btn_vol_down, IrButton.VOL_DOWN);
        bindButton(R.id.btn_ch_up, IrButton.CH_UP);
        bindButton(R.id.btn_ch_down, IrButton.CH_DOWN);

        bindButton(R.id.btn_up, IrButton.UP);
        bindButton(R.id.btn_down, IrButton.DOWN);
        bindButton(R.id.btn_left, IrButton.LEFT);
        bindButton(R.id.btn_right, IrButton.RIGHT);
        bindButton(R.id.btn_ok, IrButton.OK);

        bindButton(R.id.btn_back, IrButton.BACK);
        bindButton(R.id.btn_menu, IrButton.MENU);

        bindButton(R.id.btn_num_0, IrButton.NUM_0);
        bindButton(R.id.btn_num_1, IrButton.NUM_1);
        bindButton(R.id.btn_num_2, IrButton.NUM_2);
        bindButton(R.id.btn_num_3, IrButton.NUM_3);
        bindButton(R.id.btn_num_4, IrButton.NUM_4);
        bindButton(R.id.btn_num_5, IrButton.NUM_5);
        bindButton(R.id.btn_num_6, IrButton.NUM_6);
        bindButton(R.id.btn_num_7, IrButton.NUM_7);
        bindButton(R.id.btn_num_8, IrButton.NUM_8);
        bindButton(R.id.btn_num_9, IrButton.NUM_9);
    }

    private void bindButton(int viewId, IrButton button) {
        View view = findViewById(viewId);
        if (view == null) {
            return;
        }
        view.setEnabled(mHasEmitter);
        view.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            sendButton(button);
        });
    }

    private void sendButton(IrButton button) {
        if (!mHasEmitter || mIrManager == null) {
            updateStatus(getString(R.string.status_no_emitter));
            return;
        }
        TvBrand brand = mSelectedBrand;
        boolean toggle = mToggleBit;
        mToggleBit = !mToggleBit;

        IrSignal signal = brand.encode(button, toggle);
        mExecutor.execute(() -> {
            try {
                mIrManager.transmit(signal.getFrequencyHz(), signal.getPattern());
                runOnUiThread(() -> updateStatus(
                        getString(R.string.status_sent, brand.getDisplayName(), button.name())));
            } catch (RuntimeException e) {
                Log.e(TAG, "IR transmit failed for " + brand + " " + button, e);
                runOnUiThread(() -> updateStatus(getString(R.string.status_tx_error)));
            }
        });
    }

    private void updateStatus(String detail) {
        if (!mHasEmitter) {
            mStatusView.setText(R.string.status_no_emitter);
            return;
        }
        if (detail != null) {
            mStatusView.setText(detail);
        } else {
            mStatusView.setText(getString(
                    R.string.status_ready,
                    mSelectedBrand.getDisplayName(),
                    mSelectedBrand.getProtocol().getDisplayName()));
        }
    }
}
