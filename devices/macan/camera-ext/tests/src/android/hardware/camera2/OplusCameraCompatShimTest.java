// SPDX-License-Identifier: Apache-2.0
package android.hardware.camera2;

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
import android.os.SystemProperties;
import android.os.Trace;

import com.oplus.os.OplusBuild;
import com.oplus.os.OplusUsbEnvironment;
import com.oplus.osense.OsenseResClient;
import com.oplus.osense.OsenseResEventClient;
import com.oplus.osense.eventinfo.EventConfig;
import com.oplus.osense.eventinfo.OsenseEventCallback;
import com.oplus.osense.eventinfo.OsenseEventResult;

import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashSet;

public class OplusCameraCompatShimTest {

    @Before
    public void setUp() {
        SystemProperties.sProps.clear();
        Trace.sEvents.clear();
        Environment.sExternalStorageDir = new File("/storage/emulated/0");
        Environment.sExternalStorageState = Environment.MEDIA_MOUNTED;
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
    public void legacyCameraserverStubsAreSafeNoOps() {
        OplusCameraManager mgr = OplusCameraManager.getInstance();
        Context ctx = new Context("com.android.oemextensions");

        assertFalse(mgr.isAuthedClient(ctx));
        mgr.setDeathRecipient(new Binder());
        mgr.setCallInfo();
        mgr.preOpenCamera(ctx);
        mgr.sendOplusExtCamCmd(ctx, IOplusCameraManager.Cmd.CMD_PRE_OPEN, new int[] {0});
        mgr.addAuthResultInfo(ctx, 1000, 100, 1, "com.android.oemextensions");

        mgr.saveOpPackageName("com.android.oemextensions");
        mgr.setPackageName();
        assertEquals("com.android.oemextensions", mgr.getClientPackage());

        CaptureRequest req = new CaptureRequest();
        req.put(new CaptureRequest.Key<>("com.oplus.is.sdk.camera.package", byte[].class),
                new byte[] {1});
        mgr.parseSessionParameters(req);
        assertTrue(mgr.isCameraUnitSession());

        mgr.parseSessionParameters(null);
        assertFalse(mgr.isCameraUnitSession());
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
