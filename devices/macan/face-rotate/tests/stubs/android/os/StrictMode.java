// SPDX-License-Identifier: Apache-2.0
package android.os;

public final class StrictMode {
    public static final class ThreadPolicy {
        public final int id;

        ThreadPolicy(int id) {
            this.id = id;
        }
    }

    public static int sAllowDiskReadsCount;
    public static int sRestorePolicyCount;
    public static ThreadPolicy sLastRestoredPolicy;

    public static void resetCounters() {
        sAllowDiskReadsCount = 0;
        sRestorePolicyCount = 0;
        sLastRestoredPolicy = null;
    }

    public static ThreadPolicy allowThreadDiskReads() {
        sAllowDiskReadsCount++;
        return new ThreadPolicy(sAllowDiskReadsCount);
    }

    public static void setThreadPolicy(ThreadPolicy policy) {
        sRestorePolicyCount++;
        sLastRestoredPolicy = policy;
    }
}
