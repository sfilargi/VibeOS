// SPDX-License-Identifier: Apache-2.0
package android.hardware.camera2;

import android.content.Context;
import android.os.IBinder;

/**
 * Clean-room VibeOS shim for stock oplus-framework IOplusCameraManager.
 *
 * <p>Command ordinals match stock {@code IOplusCameraManager$Cmd} (0..18) and
 * VibeOS cameraserver transaction 10015 ({@code SEND_OPLUS_EXT_CAM_CMD}).
 */
public interface IOplusCameraManager {
    String NAME = "IOplusCameraManager";

    enum Cmd {
        CMD_NONE,
        CMD_PRE_CAPTURE,
        CMD_PRE_OPEN,
        CMD_PRE_EVLIST,
        CMD_READ_MEM,
        CMD_PRE_PRO_MANUAL_WB,
        CMD_UI_EVENT,
        CMD_PRE_CLOSE,
        CMD_CAMERA_CONTROL,
        CMD_OPLUS_SEND_RUS_CONFIG_TO_HAL,
        CMD_OPLUS_FORCE_FALLBACK,
        CMD_OPLUS_FORCE_EIS,
        CMD_OPLUS_OPERATION_MODE,
        CMD_OPLUS_PRO_COLOR,
        CMD_OPLUS_FORCE_FPS,
        CMD_OPLUS_HCS,
        CMD_OPLUS_IO_PRIORITY,
        CMD_OPLUS_FORCE_DCG,
        CMD_OPLUS_FORCE_AINR
    }

    default void addAuthResultInfo(
            Context context, int uid, int pid, int permBits, String packageName) {}

    default void setDeathRecipient(IBinder client) {}

    default boolean isAuthedClient(Context context) {
        return false;
    }

    default void preOpenCamera(Context context) {}

    default void sendOplusExtCamCmd(Context context, Cmd cmd, int[] param) {}

    default void setCallInfo() {}

    default void saveOpPackageName(String packageName) {}

    default void setPackageName() {}

    default boolean isPrivilegedApp(String packageName) {
        return false;
    }

    default boolean isCameraUnitSession() {
        return false;
    }

    default void parseSessionParameters(CaptureRequest sessionParams) {}
}
