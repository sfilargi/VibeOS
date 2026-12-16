// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.pluskey;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.provider.Settings;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.TextView;

/**
 * The hint a tap shows, drawn to RamsOS design rules (Paper, Ink, QuietInk, Orange signal,
 * 10 dp card corners, zero Material, zero neon glow or drop shadows).
 *
 * <p>Stock draws a status-bar capsule (a Pantanal "Seedling" host that only OnePlus's SystemUI
 * has) and, from a second tap within 5 s, a side glow with text (OplusGestureUI's AuraAnimContext,
 * lottie art). Here:
 * <ul>
 *   <li>Top status card: a {@code Rams.Paper} (#F2F2F0) 10 dp card with a 1 dp {@code Rams.QuietInk}
 *       (#6B6B6B) border and {@code Rams.Ink} (#262626) 14 sp Medium label, placed cleanly below
 *       the OnePlus 15R top camera punch-hole (+ 8 dp clearance).</li>
 *   <li>Side hint (second tap within 5 s): anchored at the physical Plus key's vertical span
 *       (y 475..615 of a 2376 px reference screen), pairing a crisp 4 dp {@code Rams.Orange}
 *       (#F08A1D) ready-signal edge bar with a {@code Rams.Paper} 10 dp card holding the
 *       {@code Rams.Ink} 14 sp instruction text.</li>
 * </ul>
 */
final class HintOverlay {
    private static final String TAG = ActionKeyController.TAG;
    /** TYPE_NAVIGATION_BAR_PANEL, FLAG_HARDWARE_ACCELERATED | SHOW_WHEN_LOCKED | FULLSCREEN
     *  | LAYOUT_IN_SCREEN | NOT_FOCUSABLE (stock's 0x01080508), plus NOT_TOUCHABLE. */
    private static final int FLAGS = 0x01080508 | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
    private static final long CAPSULE_MS = 2500;
    private static final long SIDE_HINT_MS = 1550;   // stock's animDelay
    private static final long MOTION_STANDARD_MS = 200;

    // RamsOS palette tokens (vendor/vibeos/ui/design/res/values/colors.xml).
    static final int RAMS_PAPER = 0xFFF2F2F0;
    static final int RAMS_INK = 0xFF262626;
    static final int RAMS_QUIET_INK = 0xFF6B6B6B;
    static final int RAMS_ORANGE = 0xFFF08A1D;

    /** Minimum clearance below macan's 47 dp top camera hole (+ 8 dp RamsOS hole clearance). */
    private static final int MIN_TOP_OFFSET_DP = 56;
    private static final int HOLE_CLEARANCE_DP = 8;

    /** The key's place on the edge: y 475..615 of a 2376 px high reference screen (spec B.7). */
    private static final float KEY_TOP = 475f / 2376f;
    private static final float KEY_BOTTOM = 615f / 2376f;

    /** RamsOS Motion.Standard easing: cubic-bezier(0.2, 0, 0, 1). */
    private static final PathInterpolator RAMS_EASE = new PathInterpolator(0.2f, 0f, 0f, 1f);

    private final Context mContext;
    private final WindowManager mWindows;
    private final Handler mHandler;
    private StatusCardView mCapsule;
    private EdgeHintView mEdgeHint;
    private final Runnable mRemoveCapsule = this::removeCapsule;
    private final Runnable mRemoveEdgeHint = this::removeEdgeHint;

    HintOverlay(Context context, Handler handler) {
        mContext = context;
        mHandler = handler;
        mWindows = context.getSystemService(WindowManager.class);
    }

    void show(String capsule, String sideText, boolean showSide) {
        if (capsule != null) {
            showCapsule(capsule);
        }
        if (showSide && sideText != null) {
            showEdgeHint(sideText);
        }
    }

    /** Dismisses any visible hint windows (called on long press or screen off). */
    void dismiss() {
        removeCapsule();
        removeEdgeHint();
    }

    private void showCapsule(String text) {
        removeCapsule();
        mCapsule = new StatusCardView(mContext, text);
        WindowManager.LayoutParams lp = params(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = topClearancePx();
        lp.setTitle("PlusKeyHintCard");
        add(mCapsule, lp);
        mCapsule.animate()
                .alpha(1f)
                .setDuration(MOTION_STANDARD_MS)
                .setInterpolator(RAMS_EASE)
                .start();
        mHandler.removeCallbacks(mRemoveCapsule);
        mHandler.postDelayed(mRemoveCapsule, CAPSULE_MS);
    }

    private void showEdgeHint(String text) {
        removeEdgeHint();
        boolean right = Settings.Global.getInt(mContext.getContentResolver(),
                "action_button_position_direction", 0) == 1;
        DisplayMetrics dm = mContext.getResources().getDisplayMetrics();
        int top = Math.round(KEY_TOP * dm.heightPixels);
        int keyHeight = Math.round((KEY_BOTTOM - KEY_TOP) * dm.heightPixels);
        int maxWidth = Math.round(dm.widthPixels * 0.78f);
        mEdgeHint = new EdgeHintView(mContext, text, right, keyHeight, maxWidth);
        int measuredHeight = mEdgeHint.desiredHeightPx();
        int windowTop = Math.max(topClearancePx(), top + (keyHeight - measuredHeight) / 2);
        WindowManager.LayoutParams lp = params(mEdgeHint.desiredWidthPx(), measuredHeight);
        lp.gravity = Gravity.TOP | (right ? Gravity.RIGHT : Gravity.LEFT);
        lp.y = windowTop;
        lp.setTitle("PlusKeyEdgeHint");
        add(mEdgeHint, lp);
        mEdgeHint.start(SIDE_HINT_MS);
        mHandler.removeCallbacks(mRemoveEdgeHint);
        mHandler.postDelayed(mRemoveEdgeHint, SIDE_HINT_MS);
    }

    /** Clears macan's top camera punch-hole by at least 8 dp (DESIGN-RULES.md). */
    private int topClearancePx() {
        int minPx = dp(MIN_TOP_OFFSET_DP);
        try {
            DisplayCutout cutout = mWindows.getCurrentWindowMetrics()
                    .getWindowInsets().getDisplayCutout();
            if (cutout != null && cutout.getSafeInsetTop() > 0) {
                return Math.max(minPx, cutout.getSafeInsetTop() + dp(HOLE_CLEARANCE_DP));
            }
        } catch (RuntimeException e) {
            // Fall back to verified macan hole height + clearance.
        }
        return minPx;
    }

    private WindowManager.LayoutParams params(int w, int h) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_NAVIGATION_BAR_PANEL, FLAGS,
                PixelFormat.TRANSLUCENT);
        lp.setFitInsetsTypes(0);
        return lp;
    }

    private void add(View v, WindowManager.LayoutParams lp) {
        try {
            mWindows.addView(v, lp);
        } catch (RuntimeException e) {
            Log.w(TAG, "hint window", e);
        }
    }

    private void removeCapsule() {
        mHandler.removeCallbacks(mRemoveCapsule);
        if (mCapsule != null) {
            mCapsule.animate().cancel();
            try {
                mWindows.removeViewImmediate(mCapsule);
            } catch (RuntimeException e) {
                // not attached
            }
            mCapsule = null;
        }
    }

    private void removeEdgeHint() {
        mHandler.removeCallbacks(mRemoveEdgeHint);
        if (mEdgeHint != null) {
            mEdgeHint.cancel();
            try {
                mWindows.removeViewImmediate(mEdgeHint);
            } catch (RuntimeException e) {
                // not attached
            }
            mEdgeHint = null;
        }
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                Resources.getSystem().getDisplayMetrics()));
    }

    /**
     * Top status card: RamsOS Paper (#F2F2F0) surface, 10 dp corners, 1 dp QuietInk border,
     * 14 sp Medium Ink label.
     */
    private static final class StatusCardView extends TextView {
        StatusCardView(Context c, String text) {
            super(c);
            float density = c.getResources().getDisplayMetrics().density;
            setText(text);
            setTextColor(RAMS_INK);
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            setSingleLine(true);
            int h = Math.round(16 * density);
            int v = Math.round(10 * density);
            setPadding(h, v, h, v);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(RAMS_PAPER);
            bg.setCornerRadius(10f * density);
            bg.setStroke(Math.max(1, Math.round(1 * density)), RAMS_QUIET_INK);
            setBackground(bg);
            setAlpha(0f);
        }
    }

    /**
     * Side hint drawn to RamsOS rules: a crisp 4 dp Braun orange signal bar at the physical
     * key's edge (orange = ready, never text) paired with a Paper 10 dp card holding the
     * Ink instruction text. No glow, no blur, no drop shadow.
     */
    private static final class EdgeHintView extends View {
        private final boolean mRight;
        private final float mDensity;
        private final float mBarWidth;
        private final float mBarHeight;
        private final float mBarRadius;
        private final float mGap;
        private final float mCardPadH;
        private final float mCardPadV;
        private final float mCardRadius;
        private final float mStrokeWidth;
        private final float mCardWidth;
        private final float mCardHeight;
        private final StaticLayout mLayout;
        private final Paint mBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mCardFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mCardStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint mTextPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private float mAlpha;
        private ValueAnimator mAnimator;

        EdgeHintView(Context c, String text, boolean right, int keyHeightPx, int maxWidthPx) {
            super(c);
            mRight = right;
            DisplayMetrics dm = c.getResources().getDisplayMetrics();
            mDensity = dm.density;
            mBarWidth = 4f * mDensity;
            mBarHeight = Math.max(keyHeightPx, 36f * mDensity);
            mBarRadius = 2f * mDensity;
            mGap = 12f * mDensity;
            mCardPadH = 14f * mDensity;
            mCardPadV = 10f * mDensity;
            mCardRadius = 10f * mDensity;
            mStrokeWidth = Math.max(1f, 1f * mDensity);

            mBarPaint.setColor(RAMS_ORANGE);
            mBarPaint.setStyle(Paint.Style.FILL);
            mCardFill.setColor(RAMS_PAPER);
            mCardFill.setStyle(Paint.Style.FILL);
            mCardStroke.setColor(RAMS_QUIET_INK);
            mCardStroke.setStyle(Paint.Style.STROKE);
            mCardStroke.setStrokeWidth(mStrokeWidth);

            mTextPaint.setColor(RAMS_INK);
            mTextPaint.setTextSize(14f * dm.scaledDensity);
            mTextPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));

            float overhead = mBarWidth + mGap + 2f * mCardPadH + 2f * mStrokeWidth;
            int maxTextWidth = Math.max(1, Math.round(maxWidthPx - overhead));
            float singleLine = mTextPaint.measureText(text);
            int textWidth = Math.min(maxTextWidth, (int) Math.ceil(singleLine));
            mLayout = StaticLayout.Builder.obtain(text, 0, text.length(), mTextPaint, textWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setIncludePad(false)
                    .build();

            float widestLine = 0f;
            for (int i = 0; i < mLayout.getLineCount(); i++) {
                widestLine = Math.max(widestLine, mLayout.getLineWidth(i));
            }
            mCardWidth = widestLine + 2f * mCardPadH;
            mCardHeight = mLayout.getHeight() + 2f * mCardPadV;
        }

        int desiredWidthPx() {
            return (int) Math.ceil(mBarWidth + mGap + mCardWidth + 2f * mStrokeWidth);
        }

        int desiredHeightPx() {
            return (int) Math.ceil(Math.max(mBarHeight, mCardHeight) + 2f * mStrokeWidth);
        }

        void start(long totalMs) {
            final float fadeFraction = Math.min(0.25f, (float) MOTION_STANDARD_MS / totalMs);
            mAnimator = ValueAnimator.ofFloat(0f, 1f);
            mAnimator.setDuration(totalMs);
            mAnimator.addUpdateListener(a -> {
                float t = (float) a.getAnimatedValue();
                if (t < fadeFraction) {
                    mAlpha = RAMS_EASE.getInterpolation(t / fadeFraction);
                } else if (t > 1f - fadeFraction) {
                    mAlpha = RAMS_EASE.getInterpolation((1f - t) / fadeFraction);
                } else {
                    mAlpha = 1f;
                }
                invalidate();
            });
            mAnimator.start();
        }

        void cancel() {
            if (mAnimator != null) {
                mAnimator.cancel();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int alpha = Math.round(255 * mAlpha);
            if (alpha <= 0) {
                return;
            }
            mBarPaint.setAlpha(alpha);
            mCardFill.setAlpha(alpha);
            mCardStroke.setAlpha(alpha);
            mTextPaint.setAlpha(alpha);

            float h = getHeight();
            float barTop = (h - mBarHeight) / 2f;
            float barLeft = mRight ? getWidth() - mBarWidth : 0f;
            mRect.set(barLeft, barTop, barLeft + mBarWidth, barTop + mBarHeight);
            canvas.drawRoundRect(mRect, mBarRadius, mBarRadius, mBarPaint);

            float cardLeft = mRight
                    ? getWidth() - mBarWidth - mGap - mCardWidth - mStrokeWidth
                    : mBarWidth + mGap + mStrokeWidth;
            float cardTop = (h - mCardHeight) / 2f;
            mRect.set(cardLeft, cardTop, cardLeft + mCardWidth, cardTop + mCardHeight);
            canvas.drawRoundRect(mRect, mCardRadius, mCardRadius, mCardFill);
            canvas.drawRoundRect(mRect, mCardRadius, mCardRadius, mCardStroke);

            canvas.save();
            canvas.translate(cardLeft + mCardPadH, cardTop + mCardPadV);
            mLayout.draw(canvas);
            canvas.restore();
        }
    }
}
