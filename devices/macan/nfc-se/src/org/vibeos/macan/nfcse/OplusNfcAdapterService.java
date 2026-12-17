// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nfcse;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.nfc.NfcAdapter;
import android.nfc.NfcOemExtension;
import android.os.Binder;
import android.os.Parcel;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemProperties;
import android.provider.Settings;
import android.se.omapi.Channel;
import android.se.omapi.Reader;
import android.se.omapi.SEService;
import android.se.omapi.Session;
import android.util.Log;

import org.vibeos.macan.nfcse.core.HceAccessCardCodec;
import org.vibeos.macan.nfcse.core.MultiSeRouter;
import org.vibeos.macan.nfcse.core.SeAccessPolicy;

import java.io.FileDescriptor;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Collections;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Reimplementation of stock {@code oplus_nfc_service} ({@code com.oplus.nfc.IVendorNfcAdapter}).
 * Preserves stock transaction codes for non-excluded operations ({@code getCplc}, {@code getNfcc},
 * {@code hasFeature}, {@code setHceTypeAConfig}, {@code setDH85Config},
 * {@code activateSeInterface}, {@code deactivateSeInterface}, and {@code dumpsys}).
 * OnePlus Wallet, CCC car key, Tap-to-Share, Mifare cracking, RUS, and telemetry APIs return
 * safe no-op defaults.
 */
final class OplusNfcAdapterService extends Binder {
    static final String SERVICE_NAME = "oplus_nfc_service";
    static final String DESCRIPTOR = "com.oplus.nfc.IVendorNfcAdapter";

    private static final int TX_GET_CPLC = 1;
    private static final int TX_GET_NFCC = 2;
    private static final int TX_SET_ABF_LISTEN_TECH_MASK = 3;
    private static final int TX_HAS_FEATURE = 4;
    private static final int TX_ESE_RESET = 5;
    private static final int TX_SET_CONFIG = 6;
    private static final int TX_SET_POWEROFF_TASK = 7;
    private static final int TX_SET_CCC_PAIRING_WORK_MODE = 8;
    private static final int TX_GET_CCC_PAIRING_WORK_MODE = 9;
    private static final int TX_NOTIFY_CARD_CHANGE = 10;
    private static final int TX_ENABLE_NFC_SHARE_MODE = 11;
    private static final int TX_NOTIFY_NFC_SCENE = 12;
    private static final int TX_SET_HCE_TYPE_A_CONFIG = 13;
    private static final int TX_SAVE_UPDATE_CONFIG = 14;
    private static final int TX_GET_PARAMS_LIST = 15;
    private static final int TX_EXECUTE_NFC_RECOVERY = 16;
    private static final int TX_ENABLE_M1_RAW_DATA = 17;
    private static final int TX_DISABLE_M1_RAW_DATA = 18;
    private static final int TX_IS_M1_RAW_DATA_ENABLED = 19;
    private static final int TX_SET_M1_RAW_DATA_INTERVAL = 20;
    private static final int TX_SET_DH85_CONFIG = 21;
    private static final int TX_ENABLE_NFC_RECOVERY = 22;
    private static final int TX_START_POLL = 23;
    private static final int TX_STOP_POLL = 24;
    private static final int TX_ACTIVATE_SE_INTERFACE = 25;
    private static final int TX_DEACTIVATE_SE_INTERFACE = 26;
    private static final int TX_GET_MIFARE_SECTOR_INFO = 27;
    private static final int TX_GET_MIFARE_SECTOR_TAP_NUM = 28;
    private static final int TX_CLEAR_MIFARE_SECTOR_INFO = 29;
    private static final int TX_NOTIFY_IOT_SWIPE_CARD = 30;
    private static final int TX_NOTIFY_IOT_CARD_CHANGE = 31;
    private static final int TX_GET_IOT_FINGERPRINT = 32;
    private static final int TX_DELETE_IOT_FINGERPRINT = 33;

    private static final String PERM_SAFE_NFC = "com.oplus.permission.safe.NFC";
    private static final byte[] CMD_GET_CPLC = new byte[] {
            (byte) 0x80, (byte) 0xCA, (byte) 0x9F, 0x7F, 0x00
    };
    private static final long OMAPI_CONNECT_TIMEOUT_MS = 3000L;

    private final Context mContext;
    private final OplusNfcHal mOplusNfcHal;
    private final NfcExtnsHal mNfcExtnsHal;
    private final MultiSeController mMultiSeController;

    OplusNfcAdapterService(
            Context context,
            OplusNfcHal oplusNfcHal,
            NfcExtnsHal nfcExtnsHal,
            MultiSeController multiSeController) {
        mContext = context;
        mOplusNfcHal = oplusNfcHal;
        mNfcExtnsHal = nfcExtnsHal;
        mMultiSeController = multiSeController;
    }

    @Override
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
            throws RemoteException {
        if (code == INTERFACE_TRANSACTION) {
            reply.writeString(DESCRIPTOR);
            return true;
        }
        if (code < FIRST_CALL_TRANSACTION || code > LAST_CALL_TRANSACTION) {
            return super.onTransact(code, data, reply, flags);
        }
        data.enforceInterface(DESCRIPTOR);
        switch (code) {
            case TX_GET_CPLC:
                enforcePrivilegedCaller();
                reply.writeNoException();
                reply.writeString(getCplc());
                return true;
            case TX_GET_NFCC:
                enforcePrivilegedCaller();
                reply.writeNoException();
                reply.writeString(getNfcc());
                return true;
            case TX_HAS_FEATURE: {
                enforcePrivilegedCaller();
                String name = data.readString();
                reply.writeNoException();
                reply.writeBoolean(hasFeature(name));
                return true;
            }
            case TX_SET_HCE_TYPE_A_CONFIG: {
                enforcePrivilegedCaller();
                boolean enabled = data.readBoolean();
                byte[] atqa = data.createByteArray();
                byte[] sak = data.createByteArray();
                byte[] uid = data.createByteArray();
                reply.writeNoException();
                reply.writeBoolean(setHceTypeAConfig(enabled, atqa, sak, uid));
                return true;
            }
            case TX_SET_DH85_CONFIG: {
                enforcePrivilegedCaller();
                boolean enabled = data.readBoolean();
                reply.writeNoException();
                reply.writeBoolean(setDH85Config(enabled));
                return true;
            }
            case TX_ACTIVATE_SE_INTERFACE:
                enforcePrivilegedCaller();
                reply.writeNoException();
                reply.writeInt(setSeInterfaceMode(true));
                return true;
            case TX_DEACTIVATE_SE_INTERFACE:
                enforcePrivilegedCaller();
                reply.writeNoException();
                reply.writeInt(setSeInterfaceMode(false));
                return true;
            case TX_GET_CCC_PAIRING_WORK_MODE:
                reply.writeNoException();
                reply.writeInt(0);
                return true;
            case TX_NOTIFY_CARD_CHANGE:
            case TX_START_POLL:
            case TX_STOP_POLL:
                reply.writeNoException();
                return true;
            case TX_GET_PARAMS_LIST:
            case TX_GET_IOT_FINGERPRINT:
                reply.writeNoException();
                reply.writeStringList(Collections.emptyList());
                return true;
            case TX_GET_MIFARE_SECTOR_INFO:
            case TX_GET_MIFARE_SECTOR_TAP_NUM:
                reply.writeNoException();
                reply.writeTypedList(Collections.emptyList());
                return true;
            case TX_NOTIFY_IOT_SWIPE_CARD:
            case TX_NOTIFY_IOT_CARD_CHANGE:
            case TX_DELETE_IOT_FINGERPRINT:
                reply.writeNoException();
                reply.writeInt(-1);
                return true;
            case TX_SET_ABF_LISTEN_TECH_MASK:
            case TX_ESE_RESET:
            case TX_SET_CONFIG:
            case TX_SET_POWEROFF_TASK:
            case TX_SET_CCC_PAIRING_WORK_MODE:
            case TX_ENABLE_NFC_SHARE_MODE:
            case TX_NOTIFY_NFC_SCENE:
            case TX_SAVE_UPDATE_CONFIG:
            case TX_EXECUTE_NFC_RECOVERY:
            case TX_ENABLE_M1_RAW_DATA:
            case TX_DISABLE_M1_RAW_DATA:
            case TX_IS_M1_RAW_DATA_ENABLED:
            case TX_SET_M1_RAW_DATA_INTERVAL:
            case TX_ENABLE_NFC_RECOVERY:
            case TX_CLEAR_MIFARE_SECTOR_INFO:
                reply.writeNoException();
                reply.writeBoolean(false);
                return true;
            default:
                return super.onTransact(code, data, reply, flags);
        }
    }

    private void enforcePrivilegedCaller() {
        int uid = Binder.getCallingUid();
        if (uid == Process.SYSTEM_UID || uid == Process.ROOT_UID || uid == Process.NFC_UID
                || uid == Process.SHELL_UID) {
            return;
        }
        if (mContext.checkCallingOrSelfPermission(PERM_SAFE_NFC)
                == PackageManager.PERMISSION_GRANTED
                || mContext.checkCallingOrSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        throw new SecurityException("Caller uid " + uid + " lacks NFC vendor extension permission");
    }

    String getNfcc() {
        long token = Binder.clearCallingIdentity();
        try {
            return mOplusNfcHal.getChipVersionName();
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    String getCplc() {
        long token = Binder.clearCallingIdentity();
        try {
            if (!mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_NFC_OFF_HOST_CARD_EMULATION_ESE)) {
                return SeAccessPolicy.CPLC_RESULT_NO_ESE;
            }
            return queryCplcViaOmapi();
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    private String queryCplcViaOmapi() {
        CountDownLatch latch = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        SEService seService = null;
        Session session = null;
        Channel channel = null;
        try {
            seService = new SEService(mContext, executor, latch::countDown);
            if (!latch.await(OMAPI_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    || !seService.isConnected()) {
                return "";
            }
            Reader eseReader = null;
            for (Reader reader : seService.getReaders()) {
                if ("eSE1".equals(reader.getName())) {
                    eseReader = reader;
                    break;
                }
            }
            if (eseReader == null || !eseReader.isSecureElementPresent()) {
                return SeAccessPolicy.CPLC_RESULT_NO_ESE;
            }
            session = eseReader.openSession();
            channel = session.openLogicalChannel(null);
            if (channel == null) {
                return "";
            }
            byte[] rsp = channel.transmit(CMD_GET_CPLC);
            String parsed = SeAccessPolicy.parseFullCplcResponse(rsp);
            return parsed != null ? parsed : "";
        } catch (SecurityException e) {
            Log.e(HalBinder.TAG, "getCplc via OMAPI permission denied", e);
            return "";
        } catch (IOException | NoSuchElementException | IllegalStateException e) {
            Log.e(HalBinder.TAG, "getCplc via OMAPI failed", e);
            return "";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.e(HalBinder.TAG, "getCplc via OMAPI interrupted", e);
            return "";
        } finally {
            if (channel != null) {
                try {
                    channel.close();
                } catch (IllegalStateException e) {
                    Log.w(HalBinder.TAG, "Failed to close OMAPI channel", e);
                }
            }
            if (session != null && !session.isClosed()) {
                try {
                    session.closeChannels();
                    session.close();
                } catch (IllegalStateException e) {
                    Log.w(HalBinder.TAG, "Failed to close OMAPI session", e);
                }
            }
            if (seService != null && seService.isConnected()) {
                try {
                    seService.shutdown();
                } catch (IllegalStateException e) {
                    Log.w(HalBinder.TAG, "Failed to shut down SEService", e);
                }
            }
            executor.shutdownNow();
        }
    }

    boolean isHceAccessCardRegionEnabled() {
        boolean prop = SystemProperties.getBoolean(HceAccessCardCodec.PROP_HCE_ACCESSCARD, true);
        boolean userEnabled = Settings.Global.getInt(
                mContext.getContentResolver(), "vibeos_hce_accesscard_region_enabled", 1) == 1;
        return HceAccessCardCodec.isRegionSupported(false, prop, userEnabled);
    }

    boolean hasFeature(String name) {
        if (name == null) {
            return false;
        }
        switch (name) {
            case "SECURE_ELEMENT_LIST":
                return true;
            case "HCE_ACCESSCARD":
            case "SYSTEM_HCE_ACCESSCARD":
                return isHceAccessCardRegionEnabled();
            default:
                return false;
        }
    }

    boolean setHceTypeAConfig(boolean enabled, byte[] atqa, byte[] sak, byte[] uid) {
        long token = Binder.clearCallingIdentity();
        try {
            if (!isHceAccessCardRegionEnabled()) {
                Log.i(HalBinder.TAG, "setHceTypeAConfig: blocked by region control");
                return false;
            }
            NfcAdapter adapter = NfcAdapter.getDefaultAdapter(mContext);
            if (adapter == null || !adapter.isEnabled()) {
                Log.w(HalBinder.TAG, "setHceTypeAConfig: NFC disabled");
                return false;
            }
            if (enabled && !HceAccessCardCodec.isValidTypeAParams(atqa, sak, uid)) {
                Log.w(HalBinder.TAG, "setHceTypeAConfig: invalid ATQA/SAK/UID");
                return false;
            }
            byte[] payload = HceAccessCardCodec.buildNxpTypeAConfigPayload(enabled, atqa, sak, uid);
            int status = adapter.sendVendorNciMessage(
                    HceAccessCardCodec.NCI_MT_CMD,
                    HceAccessCardCodec.NCI_GID_CORE,
                    HceAccessCardCodec.NCI_OID_SET_CONFIG,
                    payload);
            boolean ok = status == 0;
            if (ok) {
                Settings.Global.putInt(mContext.getContentResolver(),
                        HceAccessCardCodec.SETTING_MODE, enabled ? 1 : 0);
                Settings.Global.putString(mContext.getContentResolver(),
                        HceAccessCardCodec.SETTING_ATQA,
                        enabled ? HceAccessCardCodec.bytesToHex(atqa) : "");
                Settings.Global.putString(mContext.getContentResolver(),
                        HceAccessCardCodec.SETTING_SAK,
                        enabled ? HceAccessCardCodec.bytesToHex(sak) : "");
                Settings.Global.putString(mContext.getContentResolver(),
                        HceAccessCardCodec.SETTING_UID,
                        enabled ? HceAccessCardCodec.bytesToHex(uid) : "");
            } else {
                Log.w(HalBinder.TAG, "setHceTypeAConfig: NCI status=" + status);
            }
            return ok;
        } catch (SecurityException e) {
            Log.e(HalBinder.TAG, "setHceTypeAConfig permission denied", e);
            return false;
        } catch (IllegalStateException | IllegalArgumentException | UnsupportedOperationException e) {
            Log.e(HalBinder.TAG, "setHceTypeAConfig failed", e);
            return false;
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    boolean setDH85Config(boolean enabled) {
        long token = Binder.clearCallingIdentity();
        try {
            NfcAdapter adapter = NfcAdapter.getDefaultAdapter(mContext);
            if (adapter == null || !adapter.isEnabled()) {
                return false;
            }
            byte[] payload = HceAccessCardCodec.buildDh85ConfigPayload(enabled);
            int status = adapter.sendVendorNciMessage(
                    HceAccessCardCodec.NCI_MT_CMD,
                    HceAccessCardCodec.NCI_GID_CORE,
                    HceAccessCardCodec.NCI_OID_SET_CONFIG,
                    payload);
            if (status == 0) {
                Settings.Global.putInt(mContext.getContentResolver(),
                        HceAccessCardCodec.SETTING_DH85_MODE, enabled ? 1 : 0);
                return true;
            }
            return false;
        } catch (SecurityException e) {
            Log.e(HalBinder.TAG, "setDH85Config permission denied", e);
            return false;
        } catch (IllegalStateException | IllegalArgumentException | UnsupportedOperationException e) {
            Log.e(HalBinder.TAG, "setDH85Config failed", e);
            return false;
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    /**
     * Reimplements NXP {@code UtilsHandler.setSeMode(boolean)} over AOSP
     * {@code sendVendorNciMessage}: activates or deactivates NXP eSE1 (NFCEE ID 0xC0).
     */
    int setSeInterfaceMode(boolean activate) {
        long token = Binder.clearCallingIdentity();
        try {
            NfcAdapter adapter = NfcAdapter.getDefaultAdapter(mContext);
            if (adapter == null || !adapter.isEnabled()) {
                return -1;
            }
            NfcOemExtension ext = adapter.getNfcOemExtension();
            Map<String, Integer> active = ext != null ? ext.getActiveNfceeList() : null;
            if (active == null || !active.containsKey("eSE1")) {
                return 3;
            }
            byte[] linkPayload = new byte[] {
                    HceAccessCardCodec.NXP_ESE1_NFCEE_ID,
                    activate ? (byte) 0x03 : (byte) 0x01
            };
            int s1 = adapter.sendVendorNciMessage(
                    HceAccessCardCodec.NCI_MT_CMD,
                    HceAccessCardCodec.NCI_GID_NFCEE_CTRL,
                    HceAccessCardCodec.NCI_OID_NFCEE_POWER_LINK,
                    linkPayload);
            if (s1 != 0) {
                return 3;
            }
            if (activate) {
                byte[] modePayload = new byte[] {
                        HceAccessCardCodec.NXP_ESE1_NFCEE_ID,
                        0x01
                };
                int s2 = adapter.sendVendorNciMessage(
                        HceAccessCardCodec.NCI_MT_CMD,
                        HceAccessCardCodec.NCI_GID_NFCEE_CTRL,
                        HceAccessCardCodec.NCI_OID_NFCEE_MODE_SET,
                        modePayload);
                if (s2 != 0) {
                    return 3;
                }
            }
            return 0;
        } catch (SecurityException e) {
            Log.e(HalBinder.TAG, "setSeInterfaceMode(" + activate + ") permission denied", e);
            return -1;
        } catch (IllegalStateException | IllegalArgumentException | UnsupportedOperationException e) {
            Log.e(HalBinder.TAG, "setSeInterfaceMode(" + activate + ") failed", e);
            return -1;
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    @Override
    protected void dump(FileDescriptor fd, PrintWriter pw, String[] args) {
        if (mContext.checkCallingOrSelfPermission(Manifest.permission.DUMP)
                != PackageManager.PERMISSION_GRANTED) {
            pw.println("Permission Denial: can't dump " + SERVICE_NAME);
            return;
        }
        pw.println("VibeOS oplus_nfc_service (macan):");
        pw.println("  chipVersion: " + mOplusNfcHal.getChipVersionName()
                + " (byte=" + mOplusNfcHal.getChipVersion() + ")");
        pw.println("  ioplusNfcHalReachable: " + mOplusNfcHal.isHalReachable());
        pw.println("  nfcExtnsHalRunning: " + mNfcExtnsHal.isRunning());
        pw.println("  hceAccessCardRegionEnabled: " + isHceAccessCardRegionEnabled());
        pw.println("  smartCardSwitchSupported: false (CN/Wallet/DeepThinker excluded)");
        pw.println("  nfc_multise_list: " + Settings.Global.getString(
                mContext.getContentResolver(), MultiSeRouter.SETTING_MULTISE_LIST));
        pw.println("  nfc_multise_active: " + Settings.Global.getString(
                mContext.getContentResolver(), MultiSeRouter.SETTING_MULTISE_ACTIVE));
        pw.println("  nfc_multise_active_by_user: " + Settings.Global.getInt(
                mContext.getContentResolver(), MultiSeRouter.SETTING_MULTISE_ACTIVE_BY_USER, 0));
        pw.println("  antennaArea: " + SystemProperties.get(
                "persist.sys.oplus.nfc.antenna_area", "top") + " (x=34mm, y=48mm on 68x146mm)");
        mMultiSeController.dump(pw);
    }
}
