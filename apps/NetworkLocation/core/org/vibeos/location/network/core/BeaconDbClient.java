// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Lookup-only HTTPS client for BeaconDB's Ichnaea-compatible {@code /v1/geolocate} endpoint.
 *
 * <p>Privacy safeguards:
 * <ul>
 *   <li>Only contacts {@link #ENDPOINT} (never contributes or submits data).</li>
 *   <li>Sends a generic {@link #USER_AGENT} with no device, build, or user identifiers.</li>
 *   <li>Disables HTTP redirects so captive portals cannot redirect BSSIDs/cell IDs elsewhere.</li>
 *   <li>Caps response size and enforces short connect/read timeouts.</li>
 *   <li>Never logs request payloads, BSSIDs, cell IDs, or returned coordinates.</li>
 * </ul>
 */
public final class BeaconDbClient {
    public static final String ENDPOINT = "https://api.beacondb.net/v1/geolocate";
    public static final String USER_AGENT = "VibeOS-NetworkLocation/1.0";
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 5000;
    private static final int MAX_RESPONSE_BYTES = 64 * 1024;

    public static final class Response {
        public final int httpStatus;
        public final BeaconDbFix fix;
        public final String retryAfter;

        public Response(int httpStatus, BeaconDbFix fix, String retryAfter) {
            this.httpStatus = httpStatus;
            this.fix = fix;
            this.retryAfter = retryAfter;
        }

        public boolean isNotFound() {
            return httpStatus == HttpURLConnection.HTTP_NOT_FOUND;
        }

        public boolean isBackoffRequired() {
            return httpStatus == 429 || (httpStatus >= 500 && httpStatus < 600);
        }
    }

    private final String endpoint;

    public BeaconDbClient() {
        this(ENDPOINT);
    }

    public BeaconDbClient(String endpoint) {
        this.endpoint = endpoint;
    }

    public Response geolocate(String requestJson) throws IOException {
        byte[] payload = requestJson.getBytes(StandardCharsets.UTF_8);
        URL url = new URL(endpoint);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(payload.length);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", USER_AGENT);

            try (OutputStream out = conn.getOutputStream()) {
                out.write(payload);
            }

            int status = conn.getResponseCode();
            String retryAfter = conn.getHeaderField("Retry-After");
            if (status == HttpURLConnection.HTTP_OK) {
                String body = readBounded(conn.getInputStream());
                BeaconDbFix fix = NetworkLocationNative.parseResponse(body);
                return new Response(status, fix, retryAfter);
            }
            // Drain error stream quietly to allow connection reuse without logging body.
            InputStream err = conn.getErrorStream();
            if (err != null) {
                try {
                    readBounded(err);
                } catch (IOException ignored) {
                    // ignore
                }
            }
            return new Response(status, null, retryAfter);
        } finally {
            conn.disconnect();
        }
    }

    private static String readBounded(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        try (InputStream stream = in) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = stream.read(buf)) != -1) {
                if (total + n > MAX_RESPONSE_BYTES) {
                    throw new IOException("response exceeds size limit");
                }
                baos.write(buf, 0, n);
                total += n;
            }
            return baos.toString(StandardCharsets.UTF_8.name());
        }
    }
}
