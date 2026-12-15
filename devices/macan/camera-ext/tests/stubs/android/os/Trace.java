// SPDX-License-Identifier: Apache-2.0
package android.os;

import java.util.ArrayList;
import java.util.List;

public class Trace {
    public static final long TRACE_TAG_GRAPHICS = 1L << 1;
    public static final long TRACE_TAG_VIEW = 1L << 3;
    public static final long TRACE_TAG_ACTIVITY_MANAGER = 1L << 6;
    public static final long TRACE_TAG_HAL = 1L << 10;

    public static final List<String> sEvents = new ArrayList<>();

    public static void traceBegin(long traceTag, String methodName) {
        sEvents.add("begin:" + traceTag + ":" + methodName);
    }

    public static void traceEnd(long traceTag) {
        sEvents.add("end:" + traceTag);
    }

    public static void asyncTraceBegin(long traceTag, String methodName, int cookie) {
        sEvents.add("asyncBegin:" + traceTag + ":" + methodName + ":" + cookie);
    }

    public static void asyncTraceEnd(long traceTag, String methodName, int cookie) {
        sEvents.add("asyncEnd:" + traceTag + ":" + methodName + ":" + cookie);
    }

    public static void traceCounter(long traceTag, String counterName, int counterValue) {
        sEvents.add("counter:" + traceTag + ":" + counterName + ":" + counterValue);
    }
}
