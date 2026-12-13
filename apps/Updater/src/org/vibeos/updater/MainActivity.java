// SPDX-License-Identifier: Apache-2.0
package org.vibeos.updater;

import android.app.Activity;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemProperties;
import android.os.UpdateEngine.ErrorCodeConstants;
import android.os.UpdateEngine.UpdateStatusConstants;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity implements Engine.Listener {
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private TextView mStatus;
    private ProgressBar mProgress;
    private Button mAction;
    private Releases.Release mRelease;
    private boolean mBusy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        mStatus = findViewById(R.id.status);
        mProgress = findViewById(R.id.progress);
        mAction = findViewById(R.id.action);
        ((TextView) findViewById(R.id.current)).setText(getString(R.string.current,
                SystemProperties.get("ro.vibeos.version", "?"), Releases.currentBuildString(),
                SystemProperties.get("ro.boot.slot_suffix", "?")));
        CheckJobService.schedule(this);
        showIdle(null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Engine.get().addListener(this);
    }

    @Override
    protected void onPause() {
        Engine.get().removeListener(this);
        super.onPause();
    }

    private void showIdle(String text) {
        mBusy = false;
        mProgress.setVisibility(View.GONE);
        mStatus.setText(text == null ? "" : text);
        mAction.setEnabled(true);
        if (mRelease != null) {
            mAction.setText(R.string.install);
            mAction.setOnClickListener(v -> install());
        } else {
            mAction.setText(R.string.check);
            mAction.setOnClickListener(v -> check());
        }
    }

    private void check() {
        mAction.setEnabled(false);
        mStatus.setText(R.string.checking);
        mExecutor.execute(() -> {
            try {
                Releases.Release r = Releases.check(this);
                runOnUiThread(() -> {
                    mRelease = r;
                    showIdle(r == null ? getString(R.string.up_to_date)
                            : getString(R.string.available, Long.toString(r.build),
                                    getString(r.incremental ? R.string.kind_incremental
                                            : R.string.kind_full)));
                });
            } catch (Exception e) {
                runOnUiThread(() -> showIdle(getString(R.string.check_failed, e.getMessage())));
            }
        });
    }

    private void install() {
        Releases.Release r = mRelease;
        mBusy = true;
        mAction.setEnabled(false);
        mExecutor.execute(() -> {
            try {
                Releases.Payload p = Releases.payload(r);
                runOnUiThread(() -> Engine.get().apply(p));
            } catch (Exception e) {
                runOnUiThread(() -> showIdle(getString(R.string.check_failed, e.getMessage())));
            }
        });
    }

    @Override
    public void onStatus(int status, float percent) {
        int pct = Math.round(percent * 100);
        switch (status) {
            case UpdateStatusConstants.DOWNLOADING:
                showProgress(getString(R.string.downloading, pct), pct);
                break;
            case UpdateStatusConstants.VERIFYING:
                showProgress(getString(R.string.verifying, pct), pct);
                break;
            case UpdateStatusConstants.FINALIZING:
                showProgress(getString(R.string.finalizing, pct), pct);
                break;
            case UpdateStatusConstants.UPDATED_NEED_REBOOT:
                mBusy = false;
                mProgress.setVisibility(View.GONE);
                mStatus.setText(R.string.need_reboot);
                mAction.setEnabled(true);
                mAction.setText(R.string.restart);
                mAction.setOnClickListener(v ->
                        getSystemService(PowerManager.class).reboot(null));
                break;
            default:
                if (!mBusy && mAction.getText().length() == 0) {
                    showIdle(null);
                }
        }
    }

    private void showProgress(String text, int pct) {
        mBusy = true;
        mStatus.setText(text);
        mProgress.setVisibility(View.VISIBLE);
        mProgress.setProgress(pct);
        mAction.setEnabled(false);
    }

    @Override
    public void onComplete(int errorCode) {
        if (errorCode != ErrorCodeConstants.SUCCESS
                && errorCode != ErrorCodeConstants.UPDATED_BUT_NOT_ACTIVE) {
            showIdle(getString(R.string.failed, errorCode));
        }
    }
}
