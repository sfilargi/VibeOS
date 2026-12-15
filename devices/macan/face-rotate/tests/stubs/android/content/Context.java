// SPDX-License-Identifier: Apache-2.0
package android.content;
public class Context {
    private final String mPackageName;
    public Context(String packageName) { mPackageName = packageName; }
    public String getPackageName() { return mPackageName; }
}
