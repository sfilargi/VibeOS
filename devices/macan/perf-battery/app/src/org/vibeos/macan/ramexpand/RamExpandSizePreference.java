/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.macan.ramexpand;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import java.util.Collections;
import java.util.List;

/**
 * Discrete 3-step RAM expansion size slider matching stock {@code RamExpandSizePreference}
 * (4 GB / 8 GB / 12 GB on macan).
 */
public final class RamExpandSizePreference extends Preference
        implements SeekBar.OnSeekBarChangeListener {

    interface OnLevelChangedListener {
        void onLevelChanged(int level);
    }

    private List<Integer> mOptions = Collections.emptyList();
    private int mSelectedLevel;
    private boolean mControlsEnabled;
    private OnLevelChangedListener mListener;

    private TextView mTitleView;
    private SeekBar mSeekBar;
    private TextView mLowView;
    private TextView mMiddleView;
    private TextView mHighView;

    public RamExpandSizePreference(Context context, AttributeSet attrs, int defStyleAttr,
            int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
        setLayoutResource(R.layout.ram_expand_size_seekbar);
    }

    public RamExpandSizePreference(Context context, AttributeSet attrs, int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public RamExpandSizePreference(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public RamExpandSizePreference(Context context) {
        this(context, null);
    }

    void setOnLevelChangedListener(OnLevelChangedListener listener) {
        mListener = listener;
    }

    void setOptions(List<Integer> options, int selectedLevel) {
        mOptions = options != null ? options : Collections.emptyList();
        mSelectedLevel = Math.max(0, Math.min(selectedLevel, Math.max(0, mOptions.size() - 1)));
        notifyChanged();
    }

    void setControlsEnabled(boolean enabled) {
        mControlsEnabled = enabled;
        applyEnabledState();
    }

    private void applyEnabledState() {
        if (mTitleView != null) mTitleView.setEnabled(mControlsEnabled);
        if (mSeekBar != null) mSeekBar.setEnabled(mControlsEnabled);
        if (mLowView != null) mLowView.setEnabled(mControlsEnabled);
        if (mMiddleView != null) mMiddleView.setEnabled(mControlsEnabled);
        if (mHighView != null) mHighView.setEnabled(mControlsEnabled);
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        mTitleView = (TextView) holder.findViewById(android.R.id.title);
        mSeekBar = (SeekBar) holder.findViewById(R.id.ram_expand_seekbar);
        mLowView = (TextView) holder.findViewById(R.id.ram_expand_low);
        mMiddleView = (TextView) holder.findViewById(R.id.ram_expand_middle);
        mHighView = (TextView) holder.findViewById(R.id.ram_expand_high);

        if (mSeekBar != null) {
            mSeekBar.setOnSeekBarChangeListener(null);
            mSeekBar.setMax(Math.max(0, mOptions.size() - 1));
            mSeekBar.setProgress(mSelectedLevel);
            mSeekBar.setOnSeekBarChangeListener(this);
        }

        Context c = getContext();
        if (mOptions.size() >= 3) {
            if (mLowView != null) {
                mLowView.setVisibility(View.VISIBLE);
                mLowView.setText(c.getString(R.string.ram_expand_size_gb, mOptions.get(0)));
            }
            if (mMiddleView != null) {
                mMiddleView.setVisibility(View.VISIBLE);
                mMiddleView.setText(c.getString(R.string.ram_expand_size_gb, mOptions.get(1)));
            }
            if (mHighView != null) {
                mHighView.setVisibility(View.VISIBLE);
                mHighView.setText(c.getString(R.string.ram_expand_size_gb, mOptions.get(2)));
            }
        } else if (mOptions.size() == 2) {
            if (mLowView != null) {
                mLowView.setVisibility(View.VISIBLE);
                mLowView.setText(c.getString(R.string.ram_expand_size_gb, mOptions.get(0)));
            }
            if (mMiddleView != null) {
                mMiddleView.setVisibility(View.GONE);
            }
            if (mHighView != null) {
                mHighView.setVisibility(View.VISIBLE);
                mHighView.setText(c.getString(R.string.ram_expand_size_gb, mOptions.get(1)));
            }
        }
        applyEnabledState();
    }

    @Override
    public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
        if (!fromUser) {
            return;
        }
        mSelectedLevel = progress;
        RamExpandProps.setExpandLvl(progress);
        if (mListener != null) {
            mListener.onLevelChanged(progress);
        }
    }

    @Override
    public void onStartTrackingTouch(SeekBar seekBar) {}

    @Override
    public void onStopTrackingTouch(SeekBar seekBar) {}
}
