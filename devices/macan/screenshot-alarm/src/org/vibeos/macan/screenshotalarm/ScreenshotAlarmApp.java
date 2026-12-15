// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.screenshotalarm;

import android.app.Application;
import android.os.Process;
import android.os.UserHandle;

/**
 * Application entry point for VibeOSMacanScreenshotAlarm.
 * Guards background power-off alarm hardware RTC management strictly to UserHandle.USER_SYSTEM
 * so secondary users do not contend over /dev/rtc0.
 */
public final class ScreenshotAlarmApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        if (Process.myUserHandle().getIdentifier() != UserHandle.USER_SYSTEM) {
            return;
        }
        PowerOffAlarmController.get(this).onBoot("app_create");
    }
}
