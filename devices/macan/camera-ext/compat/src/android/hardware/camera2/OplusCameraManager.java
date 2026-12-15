// SPDX-License-Identifier: Apache-2.0
package android.hardware.camera2;

import android.content.Context;
import android.hardware.camera2.impl.CameraMetadataNative;
import android.hardware.camera2.marshal.MarshalRegistry;
import android.hardware.camera2.marshal.Marshaler;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.os.SystemProperties;
import android.util.Log;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Clean-room VibeOS implementation of stock oplus-framework {@code OplusCameraManager}
 * for {@code com.oplus.camera.unit.sdk.jar} and future VibeOS Camera SDK clients.
 *
 * <p>Implements both:
 * <ul>
 *   <li>Real Camera2 metadata helpers ({@link #getEmptyCameraMetadataNative},
 *       {@link #generateTotalCaptureResult}, {@link #getMetadataTag},
 *       {@link #metaDataValueConvert}) backed by hidden AOSP platform APIs.</li>
 *   <li>Fail-soft Binder IPC to VibeOS cameraserver ({@code media.camera},
 *       interface token {@code "android.hardware.camera"}) for stock private
 *       transactions 10001..10025.</li>
 * </ul>
 *
 * <p>Omitted from stock: HEIF JNI helpers ({@code libHeifWinBufExchg-jni}) and
 * {@code content://com.oplus.camera.entry} pre-bind broadcast.
 */
public final class OplusCameraManager implements IOplusCameraManager {
    private static final String TAG = "OplusCameraManager";
    private static final String CAMERA_SERVICE_BINDER_NAME = "media.camera";
    private static final String DESCRIPTOR = "android.hardware.camera";

    private static final int ADD_AUTH_RESULT = 10001;
    private static final int SET_DEATH_RECIPIENT = 10002;
    private static final int CLIENT_IS_AUTHED = 10004;
    private static final int SET_CLIENT_INFO = 10005;
    private static final int SET_CALL_INFO = 10006;
    private static final int PRE_OPEN_CAMERA = 10014;
    private static final int SEND_OPLUS_EXT_CAM_CMD = 10015;
    private static final int SET_IS_CAMERA_UNIT_SESSION = 10016;
    private static final int GET_CLIENT_PACKAGE_NAME = 10025;

    private static final String[] SET_PACKAGE_BLACK_LIST = {
        "com.oplus.battery",
        "com.oplus.onetrace",
        "com.android.systemui",
        "com.oplus.obrain",
        "com.oplus.exsystemservice",
    };

    private static final CaptureRequest.Key<byte[]> KEY_OPLUS_PACKAGE =
            new CaptureRequest.Key<>("com.oplus.is.sdk.camera.package", byte[].class);

    private static final OplusCameraManager sInstance = new OplusCameraManager();

    private volatile String mOpPackageName = "";
    private volatile boolean mIsCameraUnitSession = false;

    /** Service provider seam for host unit tests. */
    interface ServiceProvider {
        IBinder getCameraService();
    }

    private static volatile ServiceProvider sServiceProvider =
            () -> ServiceManager.getService(CAMERA_SERVICE_BINDER_NAME);

    private final Object mLock = new Object();
    private IBinder mRemote = null;
    private final IBinder.DeathRecipient mDeathRecipient = () -> {
        synchronized (mLock) {
            mRemote = null;
        }
    };

    private OplusCameraManager() {}

    public static synchronized OplusCameraManager getInstance() {
        return sInstance;
    }

    /** Test-only hook to inject a fake camera service binder. */
    static void setServiceProviderForTest(ServiceProvider provider) {
        synchronized (sInstance.mLock) {
            sInstance.mRemote = null;
            sServiceProvider = provider != null
                    ? provider
                    : () -> ServiceManager.getService(CAMERA_SERVICE_BINDER_NAME);
        }
    }

    private IBinder getCameraServiceRemote() {
        synchronized (mLock) {
            if (mRemote != null) {
                return mRemote;
            }
            if (SystemProperties.getBoolean("config.disable_cameraservice", false)) {
                return null;
            }
            IBinder remote = sServiceProvider.getCameraService();
            if (remote == null) {
                return null;
            }
            try {
                remote.linkToDeath(mDeathRecipient, 0);
            } catch (RemoteException e) {
                Log.w(TAG, "linkToDeath failed", e);
                return null;
            }
            mRemote = remote;
            return mRemote;
        }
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

    // ---- Binder IPC to VibeOS cameraserver (fail-soft) ----

    @Override
    public void addAuthResultInfo(
            Context context, int uid, int pid, int permBits, String packageName) {
        if (uid == 0 || pid == 0 || packageName == null) {
            throw new IllegalArgumentException("invalid auth result arguments");
        }
        IBinder remote = getCameraServiceRemote();
        if (remote == null) {
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(uid);
            data.writeInt(pid);
            data.writeInt(permBits);
            data.writeString(packageName);
            remote.transact(ADD_AUTH_RESULT, data, reply, 0);
            reply.readException();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "addAuthResultInfo failed", e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    @Override
    public void setDeathRecipient(IBinder client) {
        if (client == null) {
            throw new IllegalArgumentException("client was null");
        }
        IBinder remote = getCameraServiceRemote();
        if (remote == null) {
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeStrongBinder(client);
            remote.transact(SET_DEATH_RECIPIENT, data, reply, 0);
            reply.readException();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "setDeathRecipient failed", e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    @Override
    public boolean isAuthedClient(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("context was null");
        }
        IBinder remote = getCameraServiceRemote();
        if (remote == null) {
            return false;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeString(context.getOpPackageName());
            if (!remote.transact(CLIENT_IS_AUTHED, data, reply, 0)) {
                return false;
            }
            reply.readException();
            return reply.readBoolean();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "isAuthedClient failed", e);
            return false;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    @Override
    public void preOpenCamera(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("context was null");
        }
        IBinder remote = getCameraServiceRemote();
        if (remote == null) {
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(1);
            remote.transact(PRE_OPEN_CAMERA, data, reply, 0);
            reply.readException();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "preOpenCamera failed", e);
        } finally {
            data.recycle();
            reply.recycle();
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
        IBinder remote = getCameraServiceRemote();
        if (remote == null) {
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(cmd.ordinal());
            data.writeIntArray(param);
            remote.transact(SEND_OPLUS_EXT_CAM_CMD, data, reply, 0);
            reply.readException();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "sendOplusExtCamCmd failed: " + cmd, e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    @Override
    public void setCallInfo() {
        IBinder remote = getCameraServiceRemote();
        if (remote == null) {
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            remote.transact(SET_CALL_INFO, data, reply, 0);
            reply.readException();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "setCallInfo failed", e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    @Override
    public void saveOpPackageName(String packageName) {
        mOpPackageName = packageName != null ? packageName : "";
    }

    @Override
    public void setPackageName() {
        String pkg = mOpPackageName;
        if (pkg == null || pkg.isEmpty()) {
            return;
        }
        for (String blocked : SET_PACKAGE_BLACK_LIST) {
            if (blocked.equals(pkg)) {
                return;
            }
        }
        IBinder remote = getCameraServiceRemote();
        if (remote == null) {
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeString(pkg);
            data.writeInt(Binder.getCallingUid());
            data.writeInt(Binder.getCallingPid());
            remote.transact(SET_CLIENT_INFO, data, reply, 0);
            reply.readException();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "setPackageName failed", e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    public String getClientPackage() {
        IBinder remote = getCameraServiceRemote();
        if (remote == null) {
            return "";
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            if (!remote.transact(GET_CLIENT_PACKAGE_NAME, data, reply, 0)) {
                return "";
            }
            reply.readException();
            String pkg = reply.readString();
            return pkg != null ? pkg : "";
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "getClientPackage failed", e);
            return "";
        } finally {
            data.recycle();
            reply.recycle();
        }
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
        IBinder remote = getCameraServiceRemote();
        if (remote == null) {
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeBoolean(isUnit);
            remote.transact(SET_IS_CAMERA_UNIT_SESSION, data, reply, 0);
            reply.readException();
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "setIsCameraUnitSession failed", e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }
}
