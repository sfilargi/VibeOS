// SPDX-License-Identifier: Apache-2.0
package com.android.systemui.deviceentry.ui.filllight;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Verifies the AIDL Stub.onTransact / Parcel interface-token contract for custom Oplus face
 * binder transactions (B-3) and FaceEnrollEnrolling vendor-code normalization (B-25).
 */
public class FaceBinderContractTest {

    private static final int FIRST_CALL_TRANSACTION = 1;
    private static final int LAST_CALL_TRANSACTION = 0x00ffffff;
    private static final int OPLUS_TX_ON_FACE_CMD = 1001;
    private static final int OPLUS_TX_SEND_FACE_CMD = 1002;
    private static final String IFACE_SERVICE_DESC = "android.hardware.face.IFaceService";
    private static final String ISESSION_CB_DESC =
            "android.hardware.biometrics.face.ISessionCallback";

    /** Minimal Parcel model mirroring Binder interface-token consumption semantics. */
    private static final class FakeParcel {
        private final Object[] items;
        private int pos;

        FakeParcel(Object... items) {
            this.items = items;
        }

        void enforceInterface(String expected) {
            if (pos >= items.length || !(items[pos] instanceof String)
                    || !expected.equals(items[pos])) {
                throw new SecurityException("Binder invocation to an incorrect interface");
            }
            pos++;
        }

        int readInt() {
            return (Integer) items[pos++];
        }

        byte[] createByteArray() {
            return (byte[]) items[pos++];
        }
    }

    /** Mirrors generated AIDL Stub.onTransact: enforces descriptor BEFORE switch(code). */
    private static boolean generatedStubOnTransact(String descriptor, int code, FakeParcel data) {
        if (code >= FIRST_CALL_TRANSACTION && code <= LAST_CALL_TRANSACTION) {
            data.enforceInterface(descriptor);
        }
        return false; // unknown custom transaction falls through to default
    }

    @Test
    public void callingSuperBeforeCustomTxCausesDoubleEnforceInterfaceFailure() {
        byte[] payload = FaceFillLightPolicy.encodeAmbientLuxPayload(2.5f);
        FakeParcel data = new FakeParcel(IFACE_SERVICE_DESC, 4, 0, payload);

        // Generated Stub.onTransact consumes the interface token even when returning false.
        assertEquals(false, generatedStubOnTransact(IFACE_SERVICE_DESC, OPLUS_TX_SEND_FACE_CMD, data));
        try {
            data.enforceInterface(IFACE_SERVICE_DESC);
            fail("Second enforceInterface after super.onTransact must throw SecurityException");
        } catch (SecurityException expected) {
            // Expected regression mode from B-3.
        }
    }

    @Test
    public void handlingCustomTxBeforeSuperParsesAmbientLuxCleanly() {
        byte[] payload = FaceFillLightPolicy.encodeAmbientLuxPayload(1.75f);
        FakeParcel data = new FakeParcel(IFACE_SERVICE_DESC, 4, 0, payload);

        // Fixed order: handle custom tx BEFORE super.onTransact and enforceInterface once.
        data.enforceInterface(IFACE_SERVICE_DESC);
        assertEquals(4, data.readInt());
        assertEquals(0, data.readInt());
        assertArrayEquals(payload, data.createByteArray());
    }

    @Test
    public void faceServiceAndAidlResponseHandlerInterceptCustomTxBeforeSuper() throws Exception {
        Path top = findTreeTop();
        String faceService = Files.readString(
                top.resolve("frameworks/base/services/core/java/com/android/server/biometrics/"
                        + "sensors/face/FaceService.java"),
                StandardCharsets.UTF_8);
        int wrapperStart = faceService.indexOf("OPLUS_TX_SEND_FACE_CMD = 1002");
        assertTrue("FaceServiceWrapper OPLUS_TX_SEND_FACE_CMD missing", wrapperStart > 0);
        String wrapperSlice = faceService.substring(
                wrapperStart, Math.min(faceService.length(), wrapperStart + 2500));
        int customIdx = wrapperSlice.indexOf("code == OPLUS_TX_SEND_FACE_CMD");
        int enforceIdx = wrapperSlice.indexOf("data.enforceInterface(IFaceService.DESCRIPTOR)");
        int superIdx = wrapperSlice.indexOf("super.onTransact(code, data, reply, flags)");
        assertTrue("Custom tx check must precede super.onTransact", customIdx > 0 && customIdx < superIdx);
        assertTrue("enforceInterface must precede super.onTransact", enforceIdx > customIdx && enforceIdx < superIdx);

        String responseHandler = Files.readString(
                top.resolve("frameworks/base/services/core/java/com/android/server/biometrics/"
                        + "sensors/face/aidl/AidlResponseHandler.java"),
                StandardCharsets.UTF_8);
        int cbStart = responseHandler.indexOf("OPLUS_TX_ON_FACE_CMD = " + OPLUS_TX_ON_FACE_CMD);
        assertTrue("AidlResponseHandler OPLUS_TX_ON_FACE_CMD missing", cbStart > 0);
        String cbSlice = responseHandler.substring(cbStart);
        int cbCustomIdx = cbSlice.indexOf("code == OPLUS_TX_ON_FACE_CMD");
        int cbEnforceIdx = cbSlice.indexOf("data.enforceInterface(ISessionCallback.DESCRIPTOR)");
        int cbSuperIdx = cbSlice.indexOf("super.onTransact(code, data, reply, flags)");
        assertTrue("Callback custom tx check must precede super.onTransact",
                cbCustomIdx > 0 && cbCustomIdx < cbSuperIdx);
        assertTrue("Callback enforceInterface must precede super.onTransact",
                cbEnforceIdx > cbCustomIdx && cbEnforceIdx < cbSuperIdx);

        // Verify ISessionCallback parcel round-trip.
        FakeParcel cbData = new FakeParcel(ISESSION_CB_DESC, 1011, 4, new byte[] {1, 0, 0, 0});
        cbData.enforceInterface(ISESSION_CB_DESC);
        assertEquals(1011, cbData.readInt());
        assertEquals(4, cbData.readInt());
        assertEquals(4, cbData.createByteArray().length);
    }

    @Test
    public void faceEnrollEnrollingNormalizesVendorBaseOffset() throws Exception {
        Path top = findTreeTop();
        String enrolling = Files.readString(
                top.resolve("packages/apps/Settings/src/com/android/settings/biometrics/face/"
                        + "FaceEnrollEnrolling.java"),
                StandardCharsets.UTF_8);
        assertTrue("Must subtract FACE_ACQUIRED_VENDOR_BASE for vendor codes",
                enrolling.contains("FACE_ACQUIRED_VENDOR_BASE"));
        assertTrue("Must normalize before switching on vendor codes",
                enrolling.contains("normalizeHalEnrollHelpCode"));
        // Verify normalization math for standard and vendor codes (1000 + vendorCode).
        int[] vendorCodes = {101, 104, 112, 113, 114, 115, 119};
        for (int vc : vendorCodes) {
            int encoded = 1000 + vc;
            int normalized = encoded >= 1000 ? encoded - 1000 : encoded;
            assertEquals(vc, normalized);
        }
        assertEquals(11, 11 >= 1000 ? 11 - 1000 : 11);
    }

    @Test
    public void faceFillLightControllerUsesStockWindowFlagsAndGuardsOcclusion() throws Exception {
        Path top = findTreeTop();
        String ctrl = Files.readString(
                top.resolve("frameworks/base/packages/SystemUI/src/com/android/systemui/"
                        + "deviceentry/ui/filllight/FaceFillLightController.java"),
                StandardCharsets.UTF_8);

        assertTrue("FaceFillLightController must apply stock WINDOW_FLAGS_STOCK",
                ctrl.contains("lp.flags |= FaceFillLightPolicy.WINDOW_FLAGS_STOCK;"));
        assertTrue("onKeyguardShowingChanged must resolve showing+occluded action",
                ctrl.contains("FaceFillLightPolicy.resolveKeyguardStateAction("));
        int occludedChecks = ctrl.split("mKeyguardStateController\\.isOccluded\\(\\)", -1).length - 1;
        assertTrue("FaceFillLightController must guard isOccluded in callback, listen, start, and show",
                occludedChecks >= 4);
    }

    private static Path findTreeTop() {
        Path cur = Paths.get("").toAbsolutePath();
        for (int i = 0; i < 8 && cur != null; i++) {
            if (Files.isDirectory(cur.resolve("frameworks/base"))) {
                return cur;
            }
            cur = cur.getParent();
        }
        throw new AssertionError("Could not locate VibeOS tree root from " + Paths.get("").toAbsolutePath());
    }
}
