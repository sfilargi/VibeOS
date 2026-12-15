// SPDX-License-Identifier: Apache-2.0
package com.oplus.osense.eventinfo;

import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;

/**
 * Clean-room VibeOS shim for stock oplus-framework {@code OsenseEventResult}.
 */
public class OsenseEventResult implements Parcelable {
    public static final Parcelable.Creator<OsenseEventResult> CREATOR =
            new Parcelable.Creator<OsenseEventResult>() {
                @Override
                public OsenseEventResult createFromParcel(Parcel in) {
                    return new OsenseEventResult(in);
                }

                @Override
                public OsenseEventResult[] newArray(int size) {
                    return new OsenseEventResult[size];
                }
            };

    private final int mEventType;
    private final int mEventStateType;
    private final Bundle mExtraData;

    public OsenseEventResult(int eventType, int eventStateType, Bundle bundle) {
        mEventType = eventType;
        mEventStateType = eventStateType;
        mExtraData = bundle;
    }

    public OsenseEventResult(Parcel in) {
        mEventType = in.readInt();
        mEventStateType = in.readInt();
        mExtraData = in.readBundle(getClass().getClassLoader());
    }

    public int getEventType() {
        return mEventType;
    }

    public int getEventStateType() {
        return mEventStateType;
    }

    public Bundle getExtraData() {
        return mExtraData;
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeInt(mEventType);
        dest.writeInt(mEventStateType);
        dest.writeBundle(mExtraData);
    }
}
