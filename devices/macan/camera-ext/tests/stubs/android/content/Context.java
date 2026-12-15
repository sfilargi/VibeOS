// SPDX-License-Identifier: Apache-2.0
package android.content;

public class Context {
    private final String mOpPackageName;

    public Context(String opPackageName) {
        mOpPackageName = opPackageName;
    }

    public String getOpPackageName() {
        return mOpPackageName;
    }
}
