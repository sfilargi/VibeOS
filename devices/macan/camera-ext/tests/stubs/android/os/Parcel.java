// SPDX-License-Identifier: Apache-2.0
package android.os;

import java.util.ArrayList;
import java.util.List;

public class Parcel {
    public final List<Object> items = new ArrayList<>();
    private int mPos = 0;
    public boolean recycled = false;
    public RuntimeException exceptionToThrow = null;

    public static Parcel obtain() {
        return new Parcel();
    }

    public void recycle() {
        recycled = true;
    }

    public void writeInterfaceToken(String token) {
        items.add(token);
    }

    public void writeInt(int v) {
        items.add(v);
    }

    public void writeIntArray(int[] v) {
        items.add(v);
    }

    public void writeString(String v) {
        items.add(v);
    }

    public void writeStrongBinder(IBinder v) {
        items.add(v);
    }

    public void writeBoolean(boolean v) {
        items.add(v);
    }

    public void writeList(List<?> v) {
        items.add(new ArrayList<>(v));
    }

    public void writeBundle(Bundle v) {
        items.add(v);
    }

    public void readException() {
        if (exceptionToThrow != null) {
            throw exceptionToThrow;
        }
    }

    public boolean readBoolean() {
        return (Boolean) items.get(mPos++);
    }

    public String readString() {
        return (String) items.get(mPos++);
    }

    public int readInt() {
        return (Integer) items.get(mPos++);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public void readList(List out, ClassLoader loader) {
        List<?> stored = (List<?>) items.get(mPos++);
        out.addAll(stored);
    }

    public Bundle readBundle(ClassLoader loader) {
        return (Bundle) items.get(mPos++);
    }
}
