// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera.core;

import java.util.HashSet;
import java.util.Set;

/**
 * Pure-Java state tracker for lock-screen secure camera sessions and latest captured media.
 *
 * <p>Matches stock OxygenOS / AOSP secure-camera behaviour:
 * <ul>
 *   <li>Only secure camera actions ({@code STILL_IMAGE_CAMERA_SECURE},
 *       {@code IMAGE_CAPTURE_SECURE}) may display over the keyguard.</li>
 *   <li>When launched in a secure context or while the keyguard is locked, pre-existing
 *       gallery media must never be loaded or exposed; only media captured during the
 *       current secure session may be shown.</li>
 *   <li>Tracks each media URI's actual MIME type independently of the active UI mode.</li>
 * </ul>
 */
public final class SecureSessionPolicy {
    public static final String ACTION_STILL_IMAGE_CAMERA_SECURE =
            "android.media.action.STILL_IMAGE_CAMERA_SECURE";
    public static final String ACTION_IMAGE_CAPTURE_SECURE =
            "android.media.action.IMAGE_CAPTURE_SECURE";

    private boolean mSecureIntent;
    private String mLatestUri;
    private String mLatestMimeType;
    private final Set<String> mSecureSessionUris = new HashSet<>();

    public static boolean isSecureAction(String action) {
        return ACTION_STILL_IMAGE_CAMERA_SECURE.equals(action)
                || ACTION_IMAGE_CAPTURE_SECURE.equals(action);
    }

    /** Resets session state for a fresh launch or {@code onNewIntent()}. */
    public void onLaunchIntent(String action, boolean isSecureActivity, boolean keyguardLocked) {
        boolean secure = isSecureActivity || isSecureAction(action);
        boolean wasSecure = mSecureIntent;
        mSecureIntent = secure;
        if (secure || keyguardLocked) {
            clearSessionMedia();
        } else if (wasSecure) {
            mSecureSessionUris.clear();
        }
    }

    /**
     * Enforces lock-screen isolation when keyguard state changes across lifecycle callbacks.
     *
     * @return true if pre-existing media was cleared because the keyguard is now locked
     */
    public boolean syncKeyguardState(boolean keyguardLocked) {
        if (keyguardLocked && mLatestUri != null && !mSecureSessionUris.contains(mLatestUri)) {
            clearSessionMedia();
            return true;
        }
        return false;
    }

    public boolean isSecureIntent() {
        return mSecureIntent;
    }

    /** True when pre-existing gallery media must not be queried or displayed. */
    public boolean shouldRestrictToSessionMedia(boolean keyguardLocked) {
        return mSecureIntent || keyguardLocked;
    }

    /** Records an existing MediaStore item (ignored when locked or in a secure session). */
    public boolean onExistingGalleryLoaded(String uri, String mimeType, boolean keyguardLocked) {
        if (uri == null || shouldRestrictToSessionMedia(keyguardLocked)) {
            return false;
        }
        if (mLatestUri == null) {
            mLatestUri = uri;
            mLatestMimeType = normalizeMimeType(mimeType, "image/*");
            return true;
        }
        return false;
    }

    /** Records media freshly captured during this activity's lifecycle. */
    public void onMediaCaptured(String uri, String mimeType, boolean keyguardLocked) {
        if (uri == null) {
            return;
        }
        mLatestUri = uri;
        mLatestMimeType = normalizeMimeType(mimeType, "image/jpeg");
        if (mSecureIntent || keyguardLocked) {
            mSecureSessionUris.add(uri);
        }
    }

    public void clearSessionMedia() {
        mLatestUri = null;
        mLatestMimeType = null;
        mSecureSessionUris.clear();
    }

    public String latestUri() {
        return mLatestUri;
    }

    public String latestMimeType() {
        return mLatestMimeType;
    }

    /** True iff {@link #latestUri()} may be opened given the current keyguard state. */
    public boolean canOpenLatestMedia(boolean keyguardLocked) {
        if (mLatestUri == null) {
            return false;
        }
        if (keyguardLocked || mSecureIntent) {
            return mSecureSessionUris.contains(mLatestUri);
        }
        return true;
    }

    /** True when opening an external gallery app requires dismissing the keyguard first. */
    public boolean requiresKeyguardDismissalToOpen(boolean keyguardLocked) {
        return keyguardLocked && canOpenLatestMedia(true);
    }

    private static String normalizeMimeType(String mimeType, String fallback) {
        return (mimeType != null && !mimeType.trim().isEmpty()) ? mimeType : fallback;
    }
}
