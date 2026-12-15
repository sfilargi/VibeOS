// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/** Minimal Material tap-to-focus ring overlay drawn over the camera viewfinder. */
public final class FocusRingView extends View {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float mCenterX = -1f;
    private float mCenterY = -1f;
    private final float mRadiusPx;
    private final Runnable mHideTask = this::hide;

    public FocusRingView(Context context, AttributeSet attrs) {
        super(context, attrs);
        float density = context.getResources().getDisplayMetrics().density;
        mRadiusPx = 34f * density;
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(2f * density);
        mPaint.setColor(0xFFFFD54F);
    }

    public void showAt(float x, float y) {
        removeCallbacks(mHideTask);
        mCenterX = x;
        mCenterY = y;
        setVisibility(VISIBLE);
        invalidate();
        postDelayed(mHideTask, 1200L);
    }

    public void hide() {
        mCenterX = -1f;
        mCenterY = -1f;
        setVisibility(GONE);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (mCenterX >= 0f && mCenterY >= 0f) {
            canvas.drawCircle(mCenterX, mCenterY, mRadiusPx, mPaint);
        }
    }
}
