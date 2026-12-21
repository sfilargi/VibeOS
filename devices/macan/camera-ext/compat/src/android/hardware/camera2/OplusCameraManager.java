// SPDX-License-Identifier: Apache-2.0
package android.hardware.camera2;

import android.content.Context;
import android.hardware.camera2.impl.CameraMetadataNative;
import android.hardware.camera2.marshal.MarshalRegistry;
import android.hardware.camera2.marshal.Marshaler;
import android.os.IBinder;
import android.os.SystemProperties;
import android.util.Log;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Clean-room macan device-layer shim of stock {@code oplus-framework} {@code OplusCameraManager}
 * solely for {@code com.oplus.camera.unit.sdk.jar} inside the Camera2/CameraX Extensions provider.
 *
 * <p>Provides:
 * <ul>
 *   <li>Real Camera2 metadata helpers ({@link #getEmptyCameraMetadataNative},
 *       {@link #generateTotalCaptureResult}, {@link #getMetadataTag},
 *       {@link #metaDataValueConvert}) backed by hidden AOSP platform APIs.</li>
 *   <li>Safe no-op stubs for stock's private {@code media.camera} transactions 10001..10025:
 *       VibeOS runs unmodified AOSP {@code cameraserver} (no private transaction hooks), and
 *       Camera2/CameraX Extensions ({@code com.oplus.ocs.camera.extensions.*}) drive the vendor
 *       camera HAL directly through standard {@code SessionConfiguration} operating modes
 *       ({@code 0x8019} NIGHT, {@code 0x8011} BOKEH) and advertised session parameters
 *       ({@code com.oplus.is.sdk.camera.package = {1}}).</li>
 * </ul>
 */
public final class OplusCameraManager implements IOplusCameraManager {
    private static final String TAG = "OplusCameraManager";

    private static final CaptureRequest.Key<byte[]> KEY_OPLUS_PACKAGE =
            new CaptureRequest.Key<>("com.oplus.is.sdk.camera.package", byte[].class);

    private static final OplusCameraManager sInstance = new OplusCameraManager();

    private volatile String mOpPackageName = "";
    private volatile boolean mIsCameraUnitSession = false;

    private OplusCameraManager() {}

    public static synchronized OplusCameraManager getInstance() {
        return sInstance;
    }

    // ---- Real Camera2 metadata helpers (used by ApsTotalResult / APS handoff) ----

    public static Object getEmptyCameraMetadataNative(long[] metadataPtr) {
        CameraMetadataNative meta = new CameraMetadataNative();
        if (metadataPtr != null && metadataPtr.length > 0) {
            metadataPtr[0] = meta.getMetadataPtr();
        }
        return meta;
    }

    @SuppressWarnings("unchecked")
    public static <T> T metaDataValueConvert(
            CaptureResult.Key<T> key, int nativeType, byte[] data) {
        if (key == null || data == null) {
            return null;
        }
        Marshaler<T> marshaler =
                MarshalRegistry.getMarshaler(key.getNativeKey().getTypeReference(), nativeType);
        return marshaler.unmarshal(ByteBuffer.wrap(data).order(ByteOrder.nativeOrder()));
    }

    public static int getMetadataTag(CaptureResult.Key<?> key) {
        if (key == null) {
            return -1;
        }
        return key.getNativeKey().getTag();
    }

    public static TotalCaptureResult generateTotalCaptureResult(Object meta, long frameId) {
        if (!(meta instanceof CameraMetadataNative)) {
            return null;
        }
        TotalCaptureResult result = new TotalCaptureResult((CameraMetadataNative) meta, 0);
        try {
            Field frameField = CaptureResult.class.getDeclaredField("mFrameNumber");
            frameField.setAccessible(true);
            frameField.setLong(result, frameId);
        } catch (IllegalAccessException | NoSuchFieldException e) {
            Log.w(TAG, "generateTotalCaptureResult: unable to set mFrameNumber", e);
        }
        return result;
    }

    // ---- Unmodified-AOSP cameraserver no-ops (link-compat for com.oplus.camera.unit.sdk.jar) ----

    @Override
    public void addAuthResultInfo(
            Context context, int uid, int pid, int permBits, String packageName) {
        if (uid == 0 || pid == 0 || packageName == null) {
            throw new IllegalArgumentException("invalid auth result arguments");
        }
    }

    @Override
    public void setDeathRecipient(IBinder client) {
        if (client == null) {
            throw new IllegalArgumentException("client was null");
        }
    }

    @Override
    public boolean isAuthedClient(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("context was null");
        }
        return false;
    }

    @Override
    public void preOpenCamera(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("context was null");
        }
    }

    @Override
    public void sendOplusExtCamCmd(Context context, Cmd cmd, int[] param) {
        if (context == null) {
            throw new IllegalArgumentException("context was null");
        }
        if (cmd == null) {
            throw new IllegalArgumentException("cmd was null");
        }
    }

    @Override
    public void setCallInfo() {}

    @Override
    public void saveOpPackageName(String packageName) {
        mOpPackageName = packageName != null ? packageName : "";
    }

    @Override
    public void setPackageName() {}

    public String getClientPackage() {
        return mOpPackageName;
    }

    @Override
    public boolean isPrivilegedApp(String packageName) {
        String sysCam = SystemProperties.get("ro.oplus.system.camera.name", "");
        return packageName != null && !sysCam.isEmpty() && sysCam.equals(packageName);
    }

    @Override
    public boolean isCameraUnitSession() {
        return mIsCameraUnitSession;
    }

    @Override
    public void parseSessionParameters(CaptureRequest sessionParams) {
        boolean isUnit = false;
        if (sessionParams != null) {
            try {
                byte[] val = sessionParams.get(KEY_OPLUS_PACKAGE);
                isUnit = (val != null && val.length > 0 && val[0] == 1);
            } catch (RuntimeException e) {
                Log.w(TAG, "parseSessionParameters: failed to read sdk key", e);
            }
        }
        mIsCameraUnitSession = isUnit;
    }
}
