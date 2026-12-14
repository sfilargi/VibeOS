package android.os;

public class Binder {
    public static int sCallingUid = 10123;
    public static int sCallingPid = 4567;

    public static int getCallingUid() {
        return sCallingUid;
    }

    public static int getCallingPid() {
        return sCallingPid;
    }
}
