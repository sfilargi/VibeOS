// SPDX-License-Identifier: Apache-2.0
package com.oplus.osense.eventinfo;

import android.os.Parcel;
import android.os.Parcelable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Clean-room VibeOS shim for stock oplus-framework {@code EventConfig}.
 */
public class EventConfig implements Parcelable {
    public static final Parcelable.Creator<EventConfig> CREATOR =
            new Parcelable.Creator<EventConfig>() {
                @Override
                public EventConfig createFromParcel(Parcel in) {
                    return new EventConfig(in);
                }

                @Override
                public EventConfig[] newArray(int size) {
                    return new EventConfig[size];
                }
            };

    private Set<Integer> mEventSet;

    public EventConfig() {
        mEventSet = new HashSet<>();
    }

    public EventConfig(HashSet<Integer> events) {
        mEventSet = new HashSet<>();
        if (events != null && !events.isEmpty()) {
            mEventSet.addAll(events);
        }
    }

    @SuppressWarnings("unchecked")
    public EventConfig(Parcel in) {
        List<Integer> list = new ArrayList<>();
        in.readList(list, EventConfig.class.getClassLoader());
        mEventSet = new HashSet<>(list);
    }

    public Set<Integer> getEventSet() {
        if (mEventSet == null) {
            mEventSet = new HashSet<>();
        }
        return mEventSet;
    }

    public void addEvent(int eventType) {
        getEventSet().add(eventType);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeList(new ArrayList<>(getEventSet()));
    }
}
