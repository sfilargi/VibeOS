// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.pluskey;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;

/**
 * The hint a short tap shows, rendered through the VibeOS v5 design system ({@code PlusKeyStatusCard}
 * and {@code PlusKeyEdgeHintCard} inside {@link org.vibeos.rams.design.ComposeViewOwner}):
 * black surface, CSS-snapped 1.5 dp cream outline, Inter 4.1 typography, and orange edge ready
 * signal; zero hard-coded colours, zero Material, zero drop shadows or neon glow.
 *
 * <p>Stock draws a status-bar capsule (a Pantanal "Seedling" host that only OnePlus's SystemUI
 * has) and, from a second tap within 5 s, a side glow with text (OplusGestureUI's AuraAnimContext,
 * lottie art). Here:
 * <ul>
 *   <li>Top status card: a v5 black pill capsule with a 1.5 dp cream outline and 16 sp Inter Light
 *       label, placed cleanly below the OnePlus 15R top camera punch-hole (+ 8 dp clearance).</li>
 *   <li>Side hint (second tap within 5 s): anchored at the physical Plus key's vertical span
 *       (y 475..615 of a 2376 px reference screen), pairing a crisp 4 dp orange ready-signal edge
 *       bar with a v5 black outlined card holding the 14 sp Inter Light instruction text.</li>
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

    /** Minimum clearance below macan's 47 dp top camera hole (+ 8 dp clearance). */
    static final int MIN_TOP_OFFSET_DP = 56;
    private static final int HOLE_CLEARANCE_DP = 8;

    /** The key's place on the edge: y 475..615 of a 2376 px high reference screen (spec B.7). */
    static final float KEY_TOP = 475f / 2376f;
    static final float KEY_BOTTOM = 615f / 2376f;

    /** Standard ease-out curve: cubic-bezier(0.2, 0, 0, 1). */
    private static final PathInterpolator EASE_OUT = new PathInterpolator(0.2f, 0f, 0f, 1f);

    private final Context mContext;
    private final WindowManager mWindows;
    private final Handler mHandler;
    private PlusKeyHintViewFactory.Handle mCapsule;
    private PlusKeyHintViewFactory.Handle mEdgeHint;
    private ValueAnimator mEdgeAnimator;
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
        PlusKeyHintViewFactory.Handle handle =
                PlusKeyHintViewFactory.createStatusCard(mContext, text);
        View view = handle.getView();
        view.setAlpha(0f);
        WindowManager.LayoutParams lp = params(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = topClearancePx();
        lp.setTitle("PlusKeyHintCard");
        if (!add(view, lp)) {
            handle.onDestroy();
            return;
        }
        mCapsule = handle;
        handle.onShow();
        view.animate()
                .alpha(1f)
                .setDuration(MOTION_STANDARD_MS)
                .setInterpolator(EASE_OUT)
                .start();
        mHandler.removeCallbacks(mRemoveCapsule);
        mHandler.postDelayed(mRemoveCapsule, CAPSULE_MS);
    }

    private void showEdgeHint(String text) {
        removeEdgeHint();
        boolean right = Settings.Global.getInt(mContext.getContentResolver(),
                "action_button_position_direction", 0) == 1;
        DisplayMetrics dm = mContext.getResources().getDisplayMetrics();
        float density = dm.density > 0f ? dm.density : 1f;
        int top = Math.round(KEY_TOP * dm.heightPixels);
        int keyHeightPx = Math.round((KEY_BOTTOM - KEY_TOP) * dm.heightPixels);
        float keyHeightDp = keyHeightPx / density;
        float maxCardWidthDp = Math.max(120f, (dm.widthPixels * 0.78f) / density - 16f);

        PlusKeyHintViewFactory.Handle handle = PlusKeyHintViewFactory.createEdgeHint(
                mContext, text, right, keyHeightDp, maxCardWidthDp);
        View view = handle.getView();
        view.setAlpha(0f);
        final WindowManager.LayoutParams lp = params(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | (right ? Gravity.RIGHT : Gravity.LEFT);
        lp.y = Math.max(topClearancePx(), top);
        lp.setTitle("PlusKeyEdgeHint");
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int measuredHeight = b - t;
            if (measuredHeight <= 0) {
                return;
            }
            int centeredY = Math.max(topClearancePx(), top + (keyHeightPx - measuredHeight) / 2);
            if (lp.y != centeredY) {
                lp.y = centeredY;
                try {
                    mWindows.updateViewLayout(v, lp);
                } catch (RuntimeException e) {
                    Log.w(TAG, "update edge hint layout", e);
                }
            }
        });
        if (!add(view, lp)) {
            handle.onDestroy();
            return;
        }
        mEdgeHint = handle;
        handle.onShow();
        startEdgeFade(view);
        mHandler.removeCallbacks(mRemoveEdgeHint);
        mHandler.postDelayed(mRemoveEdgeHint, SIDE_HINT_MS);
    }

    private void startEdgeFade(View view) {
        final float fadeFraction = Math.min(0.25f, (float) MOTION_STANDARD_MS / SIDE_HINT_MS);
        mEdgeAnimator = ValueAnimator.ofFloat(0f, 1f);
        mEdgeAnimator.setDuration(SIDE_HINT_MS);
        mEdgeAnimator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            float alpha;
            if (t < fadeFraction) {
                alpha = EASE_OUT.getInterpolation(t / fadeFraction);
            } else if (t > 1f - fadeFraction) {
                alpha = EASE_OUT.getInterpolation((1f - t) / fadeFraction);
            } else {
                alpha = 1f;
            }
            view.setAlpha(alpha);
        });
        mEdgeAnimator.start();
    }

    /** Clears macan's top camera punch-hole by at least 8 dp. */
    private int topClearancePx() {
        int minPx = dp(MIN_TOP_OFFSET_DP);
        try {
            DisplayCutout cutout = mWindows.getCurrentWindowMetrics()
                    .getWindowInsets().getDisplayCutout();
            if (cutout != null && cutout.getSafeInsetTop() > 0) {
                return Math.max(minPx, cutout.getSafeInsetTop() + dp(HOLE_CLEARANCE_DP));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "cutout query failed; using macan minimum top clearance", e);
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

    private boolean add(View v, WindowManager.LayoutParams lp) {
        try {
            mWindows.addView(v, lp);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "hint window", e);
            return false;
        }
    }

    private void removeCapsule() {
        mHandler.removeCallbacks(mRemoveCapsule);
        if (mCapsule != null) {
            View view = mCapsule.getView();
            view.animate().cancel();
            try {
                mWindows.removeViewImmediate(view);
            } catch (RuntimeException e) {
                Log.w(TAG, "remove capsule hint", e);
            }
            mCapsule.onDestroy();
            mCapsule = null;
        }
    }

    private void removeEdgeHint() {
        mHandler.removeCallbacks(mRemoveEdgeHint);
        if (mEdgeAnimator != null) {
            mEdgeAnimator.cancel();
            mEdgeAnimator = null;
        }
        if (mEdgeHint != null) {
            View view = mEdgeHint.getView();
            try {
                mWindows.removeViewImmediate(view);
            } catch (RuntimeException e) {
                Log.w(TAG, "remove edge hint", e);
            }
            mEdgeHint.onDestroy();
            mEdgeHint = null;
        }
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                Resources.getSystem().getDisplayMetrics()));
    }
}
