/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.carrierconfig.stock;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * The stock data (vos blobs carrierconfig), by relative path: the app's assets on the phone, a
 * directory on the host.
 */
public interface StockData {
    /** The names in a directory; empty when there is none. */
    String[] list(String dir) throws IOException;

    /** A file; FileNotFoundException when there is none. */
    InputStream open(String path) throws IOException;

    default boolean exists(String path) {
        try (InputStream in = open(path)) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** As in assets, a directory exists when it has entries. */
    default boolean isDirectory(String dir) {
        try {
            return list(dir).length > 0;
        } catch (IOException e) {
            return false;
        }
    }

    /** The data in a directory. */
    static StockData of(File root) {
        return new StockData() {
            @Override
            public String[] list(String dir) {
                String[] names = new File(root, dir).list();
                return names != null ? names : new String[0];
            }

            @Override
            public InputStream open(String path) throws IOException {
                return new FileInputStream(new File(root, path));
            }
        };
    }
}
