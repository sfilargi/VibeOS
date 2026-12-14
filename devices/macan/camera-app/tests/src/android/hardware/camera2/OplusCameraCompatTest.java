package android.hardware.camera2;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class OplusCameraCompatTest {

    private static final class RecordingBinder implements IBinder {
        static final class Tx {
            final int code;
            final int flags;
            final String token;
            final List<Object> items;
            final Parcel reply;

            Tx(int code, int flags, String token, List<Object> items, Parcel reply) {
                this.code = code;
                this.flags = flags;
                this.token = token;
                this.items = items;
                this.reply = reply;
            }
        }

        final List<Tx> txs = new ArrayList<>();
        DeathRecipient deathRecipient;
        boolean throwOnTransact;

        @Override
        public boolean transact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (throwOnTransact) {
                throw new RemoteException("injected failure");
            }
            txs.add(new Tx(code, flags, data.getInterfaceTokenForTest(),
                    data.getItemsForTest(), reply));
            return true;
        }

        @Override
        public void linkToDeath(DeathRecipient recipient, int flags) {
            this.deathRecipient = recipient;
        }
    }

    private RecordingBinder mBinder;
    private OplusCameraCompat mCompat;

    @Before
    public void setUp() {
        mBinder = new RecordingBinder();
        mCompat = OplusCameraCompat.getInstance();
        mCompat.binderDied();
        ServiceManager.sGetServiceCalls = 0;
        ServiceManager.setServiceForTest("media.camera", mBinder);
        Parcel.sLiveCount = 0;
        Binder.sCallingUid = 10123;
        Binder.sCallingPid = 4567;
    }

    @Test
    public void testSendClientInfoWireFormat() {
        mCompat.saveOpPackageName("com.oplus.camera");
        mCompat.sendClientInfo();

        assertEquals(1, mBinder.txs.size());
        RecordingBinder.Tx tx = mBinder.txs.get(0);
        assertEquals(10005, tx.code);
        assertEquals(0, tx.flags);
        assertEquals("android.hardware.camera", tx.token);
        assertEquals(Arrays.<Object>asList("com.oplus.camera", 10123, 4567), tx.items);
        assertTrue(tx.reply.wasReadExceptionCalledForTest());
        assertEquals(0, Parcel.sLiveCount);
    }

    @Test
    public void testBlacklistedPackagesSkipped() {
        String[] blocked = {
            null,
            "",
            "com.oplus.battery",
            "com.oplus.onetrace",
            "com.android.systemui",
            "com.oplus.obrain",
            "com.oplus.exsystemservice",
        };
        for (String pkg : blocked) {
            assertTrue("expected blocked: " + pkg, OplusCameraCompat.isBlacklistedPackage(pkg));
        }
        assertFalse(OplusCameraCompat.isBlacklistedPackage("com.oplus.camera"));
        assertFalse(OplusCameraCompat.isBlacklistedPackage("org.example.camera"));

        mCompat.saveOpPackageName("com.android.systemui");
        mCompat.sendClientInfo();
        assertEquals(0, mBinder.txs.size());
        assertEquals(0, Parcel.sLiveCount);
    }

    @Test
    public void testParseSessionParametersSdkSessionTrueAndFalse() {
        CaptureRequest req = new CaptureRequest();
        req.putForTest("com.oplus.is.sdk.camera.package", new byte[] {1});
        mCompat.parseSessionParameters(req);

        assertTrue(mCompat.isCameraUnitSession());
        assertEquals(1, mBinder.txs.size());
        RecordingBinder.Tx tx1 = mBinder.txs.get(0);
        assertEquals(10016, tx1.code);
        assertEquals(0, tx1.flags);
        assertEquals("android.hardware.camera", tx1.token);
        assertEquals(Arrays.<Object>asList(Boolean.TRUE), tx1.items);
        assertTrue(tx1.reply.wasReadExceptionCalledForTest());
        assertEquals(0, Parcel.sLiveCount);

        CaptureRequest nonSdk = new CaptureRequest();
        nonSdk.putForTest("com.oplus.is.sdk.camera.package", new byte[] {0});
        mCompat.parseSessionParameters(nonSdk);

        assertFalse(mCompat.isCameraUnitSession());
        assertEquals(2, mBinder.txs.size());
        assertEquals(Arrays.<Object>asList(Boolean.FALSE), mBinder.txs.get(1).items);
        assertEquals(0, Parcel.sLiveCount);
    }

    @Test
    public void testParseSessionParametersNullOrExceptionResetsFalse() {
        CaptureRequest req = new CaptureRequest();
        req.putForTest("com.oplus.is.sdk.camera.package", new byte[] {1});
        mCompat.parseSessionParameters(req);
        assertTrue(mCompat.isCameraUnitSession());

        mCompat.parseSessionParameters(null);
        assertFalse(mCompat.isCameraUnitSession());
        assertEquals(Arrays.<Object>asList(Boolean.FALSE), mBinder.txs.get(1).items);

        CaptureRequest throwing = new CaptureRequest();
        throwing.setThrowOnGetForTest(new IllegalArgumentException("unknown tag"));
        mCompat.parseSessionParameters(throwing);
        assertFalse(mCompat.isCameraUnitSession());
        assertEquals(Arrays.<Object>asList(Boolean.FALSE), mBinder.txs.get(2).items);
        assertEquals(0, Parcel.sLiveCount);
    }

    @Test
    public void testInputConfigBypassRules() {
        mCompat.parseSessionParameters(null);
        assertTrue(mCompat.shouldBypassInputConfigCheck("com.oplus.camera"));
        assertFalse(mCompat.shouldBypassInputConfigCheck("com.example.other"));
        assertFalse(mCompat.shouldBypassInputConfigCheck(null));

        CaptureRequest sdkReq = new CaptureRequest();
        sdkReq.putForTest("com.oplus.is.sdk.camera.package", new byte[] {1});
        mCompat.parseSessionParameters(sdkReq);
        assertTrue(mCompat.shouldBypassInputConfigCheck("com.example.other"));

        assertFalse(OplusCameraCompat.shouldBypassInputConfigCheck("", "com.oplus.camera", false));
        assertTrue(OplusCameraCompat.shouldBypassInputConfigCheck("", "com.example.other", true));
    }

    @Test
    public void testBinderDeathReconnectsAndRemoteErrorIsSwallowed() {
        mCompat.saveOpPackageName("com.oplus.camera");
        mCompat.sendClientInfo();
        assertEquals(1, ServiceManager.sGetServiceCalls);

        // Second call uses cached binder.
        mCompat.sendClientInfo();
        assertEquals(1, ServiceManager.sGetServiceCalls);

        // Death notification clears cache and triggers re-lookup.
        mBinder.deathRecipient.binderDied();
        RecordingBinder replacement = new RecordingBinder();
        ServiceManager.setServiceForTest("media.camera", replacement);
        mCompat.sendClientInfo();
        assertEquals(2, ServiceManager.sGetServiceCalls);
        assertEquals(1, replacement.txs.size());

        // RemoteException must not escape and must recycle parcels.
        replacement.throwOnTransact = true;
        mCompat.sendClientInfo();
        mCompat.parseSessionParameters(null);
        assertEquals(0, Parcel.sLiveCount);

        // Missing media.camera service must not throw.
        mCompat.binderDied();
        ServiceManager.setServiceForTest("media.camera", null);
        mCompat.sendClientInfo();
        mCompat.parseSessionParameters(null);
        assertEquals(0, Parcel.sLiveCount);
    }
}
