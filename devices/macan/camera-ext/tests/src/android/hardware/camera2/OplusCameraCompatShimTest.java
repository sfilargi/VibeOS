// SPDX-License-Identifier: Apache-2.0
package android.hardware.camera2;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.hardware.camera2.impl.CameraMetadataNative;
import android.os.Binder;
import android.os.Bundle;
import android.os.Environment;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemProperties;
import android.os.Trace;

import com.oplus.os.OplusBuild;
import com.oplus.os.OplusUsbEnvironment;
import com.oplus.osense.OsenseResClient;
import com.oplus.osense.OsenseResEventClient;
import com.oplus.osense.eventinfo.EventConfig;
import com.oplus.osense.eventinfo.OsenseEventCallback;
import com.oplus.osense.eventinfo.OsenseEventResult;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class OplusCameraCompatShimTest {
    private static final class RecordingBinder implements IBinder {
        static final class Txn {
            final int code;
            final List<Object> items;
            final int flags;

            Txn(int code, List<Object> items, int flags) {
                this.code = code;
                this.items = items;
                this.flags = flags;
            }
        }

        final List<Txn> txns = new ArrayList<>();
        DeathRecipient deathRecipient;
        boolean returnVal = true;
        boolean replyBool = false;
        String replyString = null;
        RemoteException toThrow = null;

        @Override
        public boolean transact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (toThrow != null) {
                throw toThrow;
            }
            txns.add(new Txn(code, new ArrayList<>(data.items), flags));
            if (reply != null) {
                if (code == 10004) {
                    reply.writeBoolean(replyBool);
                } else if (code == 10025 && replyString != null) {
                    reply.writeString(replyString);
                }
            }
            return returnVal;
        }

        @Override
        public void linkToDeath(DeathRecipient recipient, int flags) {
            deathRecipient = recipient;
        }
    }

    private RecordingBinder mBinder;

    @Before
    public void setUp() {
        SystemProperties.sProps.clear();
        Trace.sEvents.clear();
        Environment.sExternalStorageDir = new File("/storage/emulated/0");
        Environment.sExternalStorageState = Environment.MEDIA_MOUNTED;
        mBinder = new RecordingBinder();
        OplusCameraManager.setServiceProviderForTest(() -> mBinder);
    }

    @After
    public void tearDown() {
        OplusCameraManager.setServiceProviderForTest(null);
    }

    @Test
    public void metadataHelpersCreateNativeAndTotalCaptureResult() {
        CameraMetadataNative.sNextMetadataPtr = 0xCAFEBABEL;
        long[] ptrOut = new long[1];
        Object metaObj = OplusCameraManager.getEmptyCameraMetadataNative(ptrOut);
        assertTrue(metaObj instanceof CameraMetadataNative);
        assertEquals(0xCAFEBABEL, ptrOut[0]);

        TotalCaptureResult tcr = OplusCameraManager.generateTotalCaptureResult(metaObj, 987654321L);
        assertNotNull(tcr);
        assertEquals(987654321L, tcr.getFrameNumber());
        assertSame(metaObj, tcr.getNativeMetadata());

        assertNull(OplusCameraManager.generateTotalCaptureResult(null, 1L));
        assertNull(OplusCameraManager.generateTotalCaptureResult("not-meta", 1L));
    }

    @Test
    public void metadataTagAndValueConvert() {
        CameraMetadataNative.Key<Integer> nativeKey =
                new CameraMetadataNative.Key<>("com.oplus.test", Integer.class, 42L, 0x80010005);
        CaptureResult.Key<Integer> key = new CaptureResult.Key<>(nativeKey);

        assertEquals(0x80010005, OplusCameraManager.getMetadataTag(key));
        assertEquals(-1, OplusCameraManager.getMetadataTag(null));

        byte[] raw = ByteBuffer.allocate(4).order(ByteOrder.nativeOrder()).putInt(123456).array();
        Integer converted = OplusCameraManager.metaDataValueConvert(key, 1, raw);
        assertEquals(Integer.valueOf(123456), converted);
        assertNull(OplusCameraManager.metaDataValueConvert(null, 1, raw));
        assertNull(OplusCameraManager.metaDataValueConvert(key, 1, null));
    }

    @Test
    public void binderIpcTransactionsMatchStockWireFormat() {
        OplusCameraManager mgr = OplusCameraManager.getInstance();
        Context ctx = new Context("com.android.oemextensions");

        mBinder.replyBool = true;
        assertTrue(mgr.isAuthedClient(ctx));
        assertEquals(1, mBinder.txns.size());
        assertEquals(10004, mBinder.txns.get(0).code);
        assertEquals("android.hardware.camera", mBinder.txns.get(0).items.get(0));
        assertEquals("com.android.oemextensions", mBinder.txns.get(0).items.get(1));

        Binder clientToken = new Binder();
        mgr.setDeathRecipient(clientToken);
        assertEquals(10002, mBinder.txns.get(1).code);
        assertSame(clientToken, mBinder.txns.get(1).items.get(1));

        mgr.setCallInfo();
        assertEquals(10006, mBinder.txns.get(2).code);
        assertEquals(1, mBinder.txns.get(2).items.size());

        mgr.preOpenCamera(ctx);
        assertEquals(10014, mBinder.txns.get(3).code);
        assertEquals(1, mBinder.txns.get(3).items.get(1));

        int[] evList = new int[] {0, 3, 3, -2, 0, 2};
        mgr.sendOplusExtCamCmd(ctx, IOplusCameraManager.Cmd.CMD_PRE_EVLIST, evList);
        assertEquals(10015, mBinder.txns.get(4).code);
        assertEquals(3, mBinder.txns.get(4).items.get(1));
        assertArrayEquals(evList, (int[]) mBinder.txns.get(4).items.get(2));
    }

    @Test
    public void cmdEnumOrdinalsMatchStock() {
        assertEquals(0, IOplusCameraManager.Cmd.CMD_NONE.ordinal());
        assertEquals(1, IOplusCameraManager.Cmd.CMD_PRE_CAPTURE.ordinal());
        assertEquals(2, IOplusCameraManager.Cmd.CMD_PRE_OPEN.ordinal());
        assertEquals(3, IOplusCameraManager.Cmd.CMD_PRE_EVLIST.ordinal());
        assertEquals(6, IOplusCameraManager.Cmd.CMD_UI_EVENT.ordinal());
        assertEquals(7, IOplusCameraManager.Cmd.CMD_PRE_CLOSE.ordinal());
        assertEquals(15, IOplusCameraManager.Cmd.CMD_OPLUS_HCS.ordinal());
        assertEquals(16, IOplusCameraManager.Cmd.CMD_OPLUS_IO_PRIORITY.ordinal());
        assertEquals(18, IOplusCameraManager.Cmd.CMD_OPLUS_FORCE_AINR.ordinal());
    }

    @Test
    public void binderFailSoftAndDeathReconnect() {
        AtomicInteger connects = new AtomicInteger();
        OplusCameraManager.setServiceProviderForTest(() -> {
            connects.incrementAndGet();
            return mBinder;
        });

        OplusCameraManager mgr = OplusCameraManager.getInstance();
        Context ctx = new Context("com.example.cam");

        mgr.setCallInfo();
        assertEquals(1, connects.get());
        assertNotNull(mBinder.deathRecipient);

        // Simulate cameraserver restart.
        mBinder.deathRecipient.binderDied();
        mgr.setCallInfo();
        assertEquals(2, connects.get());

        // RemoteException must not crash callers.
        mBinder.toThrow = new RemoteException("dead");
        assertFalse(mgr.isAuthedClient(ctx));
        mgr.preOpenCamera(ctx);
        mgr.setCallInfo();

        // Missing service must fail soft.
        OplusCameraManager.setServiceProviderForTest(() -> null);
        assertFalse(mgr.isAuthedClient(ctx));
        assertEquals("", mgr.getClientPackage());
    }

    @Test
    public void packageNameBlacklistAndSessionParams() {
        OplusCameraManager mgr = OplusCameraManager.getInstance();
        mgr.saveOpPackageName("com.android.systemui");
        mgr.setPackageName();
        assertEquals(0, mBinder.txns.size());

        mgr.saveOpPackageName("com.oplus.camera");
        mgr.setPackageName();
        assertEquals(1, mBinder.txns.size());
        assertEquals(10005, mBinder.txns.get(0).code);
        assertEquals("com.oplus.camera", mBinder.txns.get(0).items.get(1));

        CaptureRequest req = new CaptureRequest();
        req.put(new CaptureRequest.Key<>("com.oplus.is.sdk.camera.package", byte[].class),
                new byte[] {1});
        mgr.parseSessionParameters(req);
        assertTrue(mgr.isCameraUnitSession());
        assertEquals(10016, mBinder.txns.get(1).code);
        assertEquals(Boolean.TRUE, mBinder.txns.get(1).items.get(1));

        mgr.parseSessionParameters(null);
        assertFalse(mgr.isCameraUnitSession());
        assertEquals(Boolean.FALSE, mBinder.txns.get(2).items.get(1));
    }

    @Test
    public void wrapperCamera2AndSystemPropertiesAndTrace() {
        CameraMetadataNative nativeMeta = new CameraMetadataNative(0x11223344L);
        CaptureResult cr = new CaptureResult(nativeMeta, 0);
        com.oplus.wrapper.hardware.camera2.CaptureResult wcr =
                new com.oplus.wrapper.hardware.camera2.CaptureResult(cr);
        assertEquals(0x11223344L, wcr.getNativeMetadata().getMetadataPtr());
        assertEquals(0x11223344L, wcr.getNativeCopy().getMetadataPtr());
        assertNull(new com.oplus.wrapper.hardware.camera2.CaptureResult(null).getNativeMetadata());

        CameraCharacteristics cc = new CameraCharacteristics(nativeMeta);
        com.oplus.wrapper.hardware.camera2.CameraCharacteristics wcc =
                new com.oplus.wrapper.hardware.camera2.CameraCharacteristics(cc);
        assertEquals(0x11223344L, wcc.getNativeMetadata().getMetadataPtr());

        SystemProperties.set("ro.test.int", "77");
        SystemProperties.set("ro.test.bool", "true");
        assertEquals("77", android.os.OplusSystemProperties.get("ro.test.int", "0"));
        assertEquals(77, com.oplus.wrapper.os.SystemProperties.getInt("ro.test.int", 0));
        assertTrue(com.oplus.wrapper.os.SystemProperties.getBoolean("ro.test.bool", false));

        com.oplus.wrapper.os.Trace.traceBegin(com.oplus.wrapper.os.Trace.TRACE_TAG_VIEW, "test");
        com.oplus.wrapper.os.Trace.traceEnd(com.oplus.wrapper.os.Trace.TRACE_TAG_VIEW);
        com.oplus.wrapper.os.Trace.asyncTraceBegin(8L, "async", 1);
        com.oplus.wrapper.os.Trace.asyncTraceEnd(8L, "async", 1);
        com.oplus.wrapper.os.Trace.traceCounter(8L, "cnt", 5);
        assertEquals(5, Trace.sEvents.size());
    }

    @Test
    public void oplusBuildUsbAndOsenseShims() {
        // With no ro.build.version.oplus.* props set in the host stub, OplusBuild.VERSION
        // must return stock's unknown defaults (not hardcoded macan values).
        assertEquals("unknown", OplusBuild.VERSION.RELEASE);
        assertEquals(OplusBuild.UNKNOWN, OplusBuild.VERSION.SDK_VERSION);
        assertEquals(1, OplusBuild.VERSION.SDK_SUB_VERSION);
        assertEquals(OplusBuild.UNKNOWN, OplusBuild.getOplusOSVERSION());

        Context ctx = new Context("com.android.oemextensions");
        assertEquals("/storage/emulated/0",
                OplusUsbEnvironment.getInternalSdDirectory(ctx).getPath());
        assertNull(OplusUsbEnvironment.getExternalSdDirectory(ctx));
        assertTrue(OplusUsbEnvironment.isVolumeMounted(ctx, "/storage/emulated/0"));
        assertFalse(OplusUsbEnvironment.isVolumeMounted(ctx, "/storage/sdcard1"));

        OsenseResClient resClient = OsenseResClient.get(OplusCameraCompatShimTest.class);
        assertNotNull(resClient);
        assertSame(resClient, OsenseResClient.get(OplusCameraCompatShimTest.class));
        assertNull(OsenseResClient.get(null));
        resClient.reportKeyThread("aps", 123, 6002, new Bundle());
        resClient.removeKeyThread(123, new Bundle());
        resClient.requestSysResource(6002, new Bundle());
        resClient.releaseSysResource(6002);
        assertNull(resClient.osenseGetPerfLimit());

        OsenseResEventClient eventClient = OsenseResEventClient.getInstance();
        HashSet<Integer> events = new HashSet<>();
        events.add(101);
        EventConfig cfg = new EventConfig(events);
        assertTrue(cfg.getEventSet().contains(101));
        OsenseEventCallback cb = new OsenseEventCallback() {
            @Override
            public void onEventSceneChanged(OsenseEventResult eventResult) {}
        };
        assertEquals(-1, eventClient.registerEventCallback(cb, cfg));
        assertEquals(-1, eventClient.unregisterEventCallback(cb));

        Bundle extra = new Bundle();
        extra.putInt("k", 9);
        OsenseEventResult res = new OsenseEventResult(101, 2, extra);
        assertEquals(101, res.getEventType());
        assertEquals(2, res.getEventStateType());
        assertEquals(9, res.getExtraData().getInt("k", 0));
    }
}
