package android.os;

import java.util.ArrayList;
import java.util.List;

public class Parcel {
    public static int sLiveCount = 0;

    private final List<Object> mItems = new ArrayList<>();
    private String mInterfaceToken;
    private boolean mReadExceptionCalled;
    private boolean mRecycled;

    public static Parcel obtain() {
        sLiveCount++;
        return new Parcel();
    }

    public void recycle() {
        if (!mRecycled) {
            mRecycled = true;
            sLiveCount--;
        }
    }

    public void writeInterfaceToken(String interfaceName) {
        mInterfaceToken = interfaceName;
    }

    public void writeString(String val) {
        mItems.add(val);
    }

    public void writeInt(int val) {
        mItems.add(val);
    }

    public void writeBoolean(boolean val) {
        mItems.add(val);
    }

    public void readException() {
        mReadExceptionCalled = true;
    }

    public String getInterfaceTokenForTest() {
        return mInterfaceToken;
    }

    public List<Object> getItemsForTest() {
        return new ArrayList<>(mItems);
    }

    public boolean wasReadExceptionCalledForTest() {
        return mReadExceptionCalled;
    }

    public boolean isRecycledForTest() {
        return mRecycled;
    }
}
