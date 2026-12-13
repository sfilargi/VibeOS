// SPDX-License-Identifier: Apache-2.0
// Part of vibeos-oplus-compat: stand-ins for OnePlus framework classes that the
// ported QTI IMS app (devices/macan/ports.txt) links against. See ../../../../README.
package com.oplus.ims.stub;

import android.content.Context;
import java.util.concurrent.Executor;

/**
 * Stock: base of the app's org.codeaurora.ims.OplusImsServiceControllerExt, which
 * overrides nothing and only calls this constructor (checked in the app's dex).
 */
public class ImsServiceControllerExt {
    protected final Context mContext;
    protected final Executor mExecutor;

    public ImsServiceControllerExt(Context context, Executor executor) {
        mContext = context;
        mExecutor = executor;
    }
}
