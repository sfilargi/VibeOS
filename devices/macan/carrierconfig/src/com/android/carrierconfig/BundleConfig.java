/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.carrierconfig;

import android.os.PersistableBundle;

import com.android.carrierconfig.stock.Config;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.IOException;

/** {@link Config} over a PersistableBundle, read with PersistableBundle.restoreFromXml as stock. */
final class BundleConfig implements Config {
    final PersistableBundle bundle;

    BundleConfig(PersistableBundle bundle) {
        this.bundle = bundle;
    }

    @Override
    public boolean isEmpty() {
        return bundle.isEmpty();
    }

    @Override
    public void putAll(Config other) {
        bundle.putAll(((BundleConfig) other).bundle);
    }

    @Override
    public boolean containsKey(String key) {
        return bundle.containsKey(key);
    }

    @Override
    public String[] getStringArray(String key) {
        return bundle.getStringArray(key);
    }

    @Override
    public int getInt(String key, int defaultValue) {
        return bundle.getInt(key, defaultValue);
    }

    @Override
    public boolean getBoolean(String key, boolean defaultValue) {
        return bundle.getBoolean(key, defaultValue);
    }

    @Override
    public void putInt(String key, int value) {
        bundle.putInt(key, value);
    }

    @Override
    public void putBoolean(String key, boolean value) {
        bundle.putBoolean(key, value);
    }

    static final class Factory implements Config.Factory {
        private XmlPullParserFactory mParsers;

        @Override
        public Config create() {
            return new BundleConfig(new PersistableBundle());
        }

        @Override
        public Config restoreFromXml(XmlPullParser parser)
                throws IOException, XmlPullParserException {
            return new BundleConfig(PersistableBundle.restoreFromXml(parser));
        }

        @Override
        public synchronized XmlPullParser newParser() throws XmlPullParserException {
            if (mParsers == null) {
                mParsers = XmlPullParserFactory.newInstance();
            }
            return mParsers.newPullParser();
        }
    }
}
