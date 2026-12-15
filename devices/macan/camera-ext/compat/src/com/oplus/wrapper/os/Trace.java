// SPDX-License-Identifier: Apache-2.0
package com.oplus.wrapper.os;

/**
 * Clean-room VibeOS pass-through to {@link android.os.Trace}.
 */
public class Trace {
    public static final long TRACE_TAG_GRAPHICS = android.os.Trace.TRACE_TAG_GRAPHICS;
    public static final long TRACE_TAG_HAL = android.os.Trace.TRACE_TAG_HAL;
    public static final long TRACE_TAG_ACTIVITY_MANAGER =
            android.os.Trace.TRACE_TAG_ACTIVITY_MANAGER;
    public static final long TRACE_TAG_VIEW = android.os.Trace.TRACE_TAG_VIEW;

    public static void traceBegin(long traceTag, String methodName) {
        android.os.Trace.traceBegin(traceTag, methodName);
    }

    public static void traceEnd(long traceTag) {
        android.os.Trace.traceEnd(traceTag);
    }

    public static void asyncTraceBegin(long traceTag, String methodName, int cookie) {
        android.os.Trace.asyncTraceBegin(traceTag, methodName, cookie);
    }

    public static void asyncTraceEnd(long traceTag, String methodName, int cookie) {
        android.os.Trace.asyncTraceEnd(traceTag, methodName, cookie);
    }

    public static void traceCounter(long traceTag, String counterName, int counterValue) {
        android.os.Trace.traceCounter(traceTag, counterName, counterValue);
    }
}
