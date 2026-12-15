// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.Log;

import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Scoped-storage {@link MediaStore} helper for saving still JPEGs and MP4 recordings
 * into {@code DCIM/Camera}, plus decoding thumbnails for the viewfinder gallery button.
 */
public final class MediaStoreSaver {
    private static final String TAG = "VibeOSMediaSaver";
    private static final String RELATIVE_PATH = Environment.DIRECTORY_DCIM + "/Camera";

    public static final class VideoTarget {
        public final Uri uri;
        public final ParcelFileDescriptor pfd;
        public final boolean externalUri;

        VideoTarget(Uri uri, ParcelFileDescriptor pfd, boolean externalUri) {
            this.uri = uri;
            this.pfd = pfd;
            this.externalUri = externalUri;
        }
    }

    private MediaStoreSaver() {}

    /** Saves JPEG bytes either to an explicit caller URI (capture intent) or DCIM/Camera. */
    public static Uri saveJpeg(Context context, byte[] jpegBytes, Uri explicitOutputUri) {
        if (jpegBytes == null || jpegBytes.length == 0) {
            return null;
        }
        ContentResolver cr = context.getContentResolver();
        if (explicitOutputUri != null) {
            try (OutputStream os = cr.openOutputStream(explicitOutputUri)) {
                if (os == null) {
                    return null;
                }
                os.write(jpegBytes);
                os.flush();
                return explicitOutputUri;
            } catch (IOException | SecurityException e) {
                Log.e(TAG, "Failed to write JPEG to explicit URI", e);
                return null;
            }
        }

        String displayName =
                "IMG_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date())
                        + ".jpg";
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, displayName);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, RELATIVE_PATH);
        values.put(MediaStore.Images.Media.IS_PENDING, 1);

        Uri uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            Log.e(TAG, "MediaStore.Images insert returned null");
            return null;
        }
        try (OutputStream os = cr.openOutputStream(uri)) {
            if (os == null) {
                cr.delete(uri, null, null);
                return null;
            }
            os.write(jpegBytes);
            os.flush();
        } catch (IOException | SecurityException e) {
            Log.e(TAG, "Failed to write JPEG to MediaStore", e);
            cr.delete(uri, null, null);
            return null;
        }
        ContentValues done = new ContentValues();
        done.put(MediaStore.Images.Media.IS_PENDING, 0);
        cr.update(uri, done, null, null);
        return uri;
    }

    /** Creates a pending MP4 MediaStore entry (or opens explicitOutputUri) for MediaRecorder. */
    public static VideoTarget openVideoTarget(Context context, Uri explicitOutputUri) {
        ContentResolver cr = context.getContentResolver();
        if (explicitOutputUri != null) {
            try {
                ParcelFileDescriptor pfd = cr.openFileDescriptor(explicitOutputUri, "rw");
                if (pfd != null) {
                    return new VideoTarget(explicitOutputUri, pfd, true);
                }
            } catch (IOException | SecurityException e) {
                Log.e(TAG, "Failed to open explicit video URI", e);
            }
            return null;
        }

        String displayName =
                "VID_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date())
                        + ".mp4";
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME, displayName);
        values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        values.put(MediaStore.Video.Media.RELATIVE_PATH, RELATIVE_PATH);
        values.put(MediaStore.Video.Media.IS_PENDING, 1);

        Uri uri = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            Log.e(TAG, "MediaStore.Video insert returned null");
            return null;
        }
        try {
            ParcelFileDescriptor pfd = cr.openFileDescriptor(uri, "rw");
            if (pfd == null) {
                cr.delete(uri, null, null);
                return null;
            }
            return new VideoTarget(uri, pfd, false);
        } catch (IOException | SecurityException e) {
            Log.e(TAG, "Failed to open video file descriptor", e);
            cr.delete(uri, null, null);
            return null;
        }
    }

    /** Marks a recorded video complete (IS_PENDING=0) or deletes it if recording failed. */
    public static void finalizeVideoTarget(
            Context context, VideoTarget target, boolean keepFile) {
        if (target == null) {
            return;
        }
        try {
            target.pfd.close();
        } catch (IOException ignored) {
        }
        if (target.externalUri) {
            return;
        }
        ContentResolver cr = context.getContentResolver();
        if (keepFile) {
            ContentValues done = new ContentValues();
            done.put(MediaStore.Video.Media.IS_PENDING, 0);
            cr.update(target.uri, done, null, null);
        } else {
            cr.delete(target.uri, null, null);
        }
    }

    /** Decodes a small square thumbnail directly from JPEG bytes. */
    public static Bitmap decodeThumbnail(byte[] jpegBytes, int orientationDegrees, int maxSizePx) {
        if (jpegBytes == null || jpegBytes.length == 0) {
            return null;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.length, opts);
        int sample = 1;
        while (opts.outWidth / sample > maxSizePx * 2 && opts.outHeight / sample > maxSizePx * 2) {
            sample *= 2;
        }
        opts.inJustDecodeBounds = false;
        opts.inSampleSize = sample;
        Bitmap bmp = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.length, opts);
        if (bmp == null) {
            return null;
        }
        if (orientationDegrees != 0) {
            Matrix m = new Matrix();
            m.postRotate(orientationDegrees);
            Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            if (rotated != bmp) {
                bmp.recycle();
            }
            bmp = rotated;
        }
        return bmp;
    }

    /** Queries the most recent photo URI in DCIM/Camera so the gallery button starts populated. */
    public static Uri queryLatestImageUri(Context context) {
        String[] projection = {MediaStore.Images.Media._ID};
        try (Cursor c = context.getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                MediaStore.Images.Media.DATE_ADDED + " DESC")) {
            if (c != null && c.moveToFirst()) {
                long id = c.getLong(0);
                return Uri.withAppendedPath(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, String.valueOf(id));
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
