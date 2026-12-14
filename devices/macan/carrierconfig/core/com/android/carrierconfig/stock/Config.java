/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.carrierconfig.stock;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;

/**
 * The part of {@code PersistableBundle} the stock merge uses, so the merge is plain Java: the
 * app wraps a PersistableBundle, the host test a map. Getters behave as PersistableBundle's: a
 * missing key or a value of another type gives the default (null for arrays).
 */
public interface Config {
    boolean isEmpty();

    void putAll(Config other);

    boolean containsKey(String key);

    String[] getStringArray(String key);

    int getInt(String key, int defaultValue);

    boolean getBoolean(String key, boolean defaultValue);

    void putInt(String key, int value);

    void putBoolean(String key, boolean value);

    /** Makes bundles and XML parsers. */
    interface Factory {
        Config create();

        /** {@code PersistableBundle.restoreFromXml}: the parser is on the bundle's start tag. */
        Config restoreFromXml(XmlPullParser parser) throws IOException, XmlPullParserException;

        /** A parser as stock's {@code XmlPullParserFactory.newInstance().newPullParser()}. */
        XmlPullParser newParser() throws XmlPullParserException;
    }
}
