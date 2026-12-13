// SPDX-License-Identifier: Apache-2.0
package org.vibeos.updater;

import android.content.Context;
import android.os.SystemProperties;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The release server protocol (same layout as Graphenium's):
 *
 * <ul>
 *   <li>{@code <url><device>-<channel>}: one line, {@code <build> <timestamp> <device> <channel>}
 *   <li>{@code <device>-ota_update-<build>.zip}: full update
 *   <li>{@code <device>-incremental-<from>-<build>.zip}: incremental from {@code <from>}
 *   <li>{@code <zip>.properties}: {@code PAYLOAD_OFFSET}, {@code PAYLOAD_SIZE}, then the
 *       zip's payload_properties.txt (the headers update_engine needs to stream).
 * </ul>
 *
 * The server is not trusted: update_engine checks the payload signature against
 * the release key in otacerts, so a bad server can only withhold updates.
 */
final class Releases {
    private static final int TIMEOUT_MS = 30_000;
    private static final int MAX_TEXT = 64 * 1024;

    static final class Release {
        final long build;
        final String url;
        final boolean incremental;

        Release(long build, String url, boolean incremental) {
            this.build = build;
            this.url = url;
            this.incremental = incremental;
        }
    }

    static final class Payload {
        final String url;
        final long offset;
        final long size;
        final String[] headers;

        Payload(String url, long offset, long size, String[] headers) {
            this.url = url;
            this.offset = offset;
            this.size = size;
            this.headers = headers;
        }
    }

    private Releases() {}

    static String device() {
        return SystemProperties.get("ro.vibeos.device", android.os.Build.DEVICE);
    }

    /** Build number of the running system (BUILD_NUMBER, YYYYMMDDNN); 0 for dev builds. */
    static long currentBuild() {
        try {
            return Long.parseLong(SystemProperties.get("ro.system.build.version.incremental"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static String currentBuildString() {
        return SystemProperties.get("ro.system.build.version.incremental", "?");
    }

    /** Returns the newest release if it is newer than the running build, else null. */
    static Release check(Context c) throws IOException {
        String base = c.getString(R.string.update_url);
        String device = device();
        String channel = c.getString(R.string.update_channel);
        String line = getText(base + device + "-" + channel).trim();
        String[] f = line.split("\\s+");
        if (f.length < 4 || !f[2].equals(device)) {
            throw new IOException("bad metadata: " + line);
        }
        long build;
        try {
            build = Long.parseLong(f[0]);
        } catch (NumberFormatException e) {
            throw new IOException("bad build number: " + f[0]);
        }
        long current = currentBuild();
        if (build <= current) {
            return null;
        }
        if (current > 0) {
            String inc = base + device + "-incremental-" + current + "-" + build + ".zip";
            if (exists(inc + ".properties")) {
                return new Release(build, inc, true);
            }
        }
        return new Release(build, base + device + "-ota_update-" + build + ".zip", false);
    }

    static Payload payload(Release r) throws IOException {
        long offset = -1;
        long size = -1;
        List<String> headers = new ArrayList<>();
        for (String raw : getText(r.url + ".properties").split("\n")) {
            String l = raw.trim();
            if (l.isEmpty()) {
                continue;
            }
            if (l.startsWith("PAYLOAD_OFFSET=")) {
                offset = Long.parseLong(l.substring("PAYLOAD_OFFSET=".length()));
            } else if (l.startsWith("PAYLOAD_SIZE=")) {
                size = Long.parseLong(l.substring("PAYLOAD_SIZE=".length()));
            } else if (l.contains("=")) {
                headers.add(l);
            }
        }
        if (offset < 0 || size <= 0) {
            throw new IOException("bad payload properties for " + r.url);
        }
        headers.add("USER_AGENT=VibeOS-Updater");
        return new Payload(r.url, offset, size, headers.toArray(new String[0]));
    }

    private static HttpURLConnection open(String url, String method) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        c.setUseCaches(false);
        c.setRequestProperty("Cache-Control", "no-cache");
        return c;
    }

    private static boolean exists(String url) throws IOException {
        HttpURLConnection c = open(url, "HEAD");
        try {
            int code = c.getResponseCode();
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return false;
            }
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException(url + ": HTTP " + code);
            }
            return true;
        } finally {
            c.disconnect();
        }
    }

    private static String getText(String url) throws IOException {
        HttpURLConnection c = open(url, "GET");
        try {
            int code = c.getResponseCode();
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                throw new FileNotFoundException(url);
            }
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException(url + ": HTTP " + code);
            }
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > MAX_TEXT) {
                        throw new IOException(url + ": too large");
                    }
                }
                return out.toString(StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }
}
