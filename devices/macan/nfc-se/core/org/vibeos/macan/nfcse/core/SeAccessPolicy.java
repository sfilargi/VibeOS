// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nfcse.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java mirror of stock OMAPI eSE access-control policy ({@code OplusSeAccessController}
 * and {@code NfcAppAccessControl} {@code nfcee_access.xml} matching) plus CPLC response
 * parsing ({@code CplcUtils} and {@code OplusTerminal.getEseCplc}).
 */
public final class SeAccessPolicy {
    public static final String CPLC_RESULT_NO_ESE = "no-ese";

    /** Stock OplusSeAccessController.WHITE_LIST_APP_TO_ACCESS_ESE + VibeOSMacanNfcSe. */
    public static final Set<String> ESE_ALLOWLIST = Collections.unmodifiableSet(new HashSet<>(
            Arrays.asList(
                    "com.android.nfc",
                    "org.simalliance.openmobileapi.service",
                    "com.uniriho.szt",
                    "com.unionpay.tsmservice",
                    "com.umpay.qingdaonfc",
                    "cn.com.bmac.nfc",
                    "com.finshell.wallet",
                    "com.heytap.wallet",
                    "android.omapi.cts",
                    "com.android.se",
                    "cn.oneplus.wallet",
                    "com.heytap.tas",
                    "cn.gov.pbc.dcep",
                    "com.oplus.cardigitalkey",
                    "com.oplus.digitalcarkey",
                    "com.google.android.gms",
                    "com.google.android.gsf",
                    "com.google.android.apps.walletnfcrel",
                    "com.szt.pay",
                    "cn.com.bmac.xjt",
                    "org.vibeos.macan.nfcse"
            )));

    private static final Pattern SIGNER_BLOCK = Pattern.compile(
            "<signer\\s+[^>]*android:signature=\"([0-9a-fA-F]+)\"[^>]*>(.*?)</signer>",
            Pattern.DOTALL);
    private static final Pattern PACKAGE_TAG = Pattern.compile(
            "<package\\s+[^>]*android:name=\"([^\"]+)\"[^>]*/?>");

    private SeAccessPolicy() {}

    /**
     * Filters readers for a calling package, matching stock
     * {@code OplusSecureElementService.getFilteredReaders}.
     */
    public static List<String> filterReaders(
            List<String> readers,
            String packageName,
            boolean hasAccessEsePerm,
            boolean hasPrivilegedSePerm,
            boolean enforceAllowlist,
            boolean isGpFelica) {
        if (readers == null || readers.isEmpty()) {
            return Collections.emptyList();
        }
        if (isGpFelica || !enforceAllowlist || hasAccessEsePerm || hasPrivilegedSePerm
                || (packageName != null && ESE_ALLOWLIST.contains(packageName))) {
            return new ArrayList<>(readers);
        }
        List<String> out = new ArrayList<>(readers.size());
        for (String r : readers) {
            if (r != null && !r.startsWith("eSE")) {
                out.add(r);
            }
        }
        return out;
    }

    /**
     * Parses {@code nfcee_access.xml} content into a map from lowercase hex cert -> allowed
     * package names (empty set means wildcard for that signer, matching stock
     * {@code NfcAppAccessControl}).
     */
    public static Map<String, Set<String>> parseNfceeAccessXml(String xml) {
        Map<String, Set<String>> map = new HashMap<>();
        if (xml == null || xml.isEmpty()) {
            return map;
        }
        Matcher m = SIGNER_BLOCK.matcher(xml);
        while (m.find()) {
            String sig = m.group(1).toLowerCase(Locale.ROOT);
            if (map.containsKey(sig)) {
                continue;
            }
            Set<String> pkgs = new HashSet<>();
            Matcher pm = PACKAGE_TAG.matcher(m.group(2));
            while (pm.find()) {
                String pkg = pm.group(1).trim();
                if (!pkg.isEmpty()) {
                    pkgs.add(pkg);
                }
            }
            map.put(sig, Collections.unmodifiableSet(pkgs));
        }
        return Collections.unmodifiableMap(map);
    }

    public static boolean matchesNfceeAccess(
            Map<String, Set<String>> rules, String packageName, List<String> certHexList) {
        if (rules == null || rules.isEmpty() || packageName == null || certHexList == null) {
            return false;
        }
        for (String cert : certHexList) {
            if (cert == null) continue;
            Set<String> pkgs = rules.get(cert.toLowerCase(Locale.ROOT));
            if (pkgs != null && (pkgs.isEmpty() || pkgs.contains(packageName))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Strips trailing SW1/SW2 from a CPLC APDU response ({@code 80CA9F7F00}), verifying SW=9000.
     * Returns uppercase hex payload without SW1/SW2, or null if invalid.
     */
    public static String parseFullCplcResponse(byte[] response) {
        if (response == null || response.length < 4) {
            return null;
        }
        int sw1 = response[response.length - 2] & 0xFF;
        int sw2 = response[response.length - 1] & 0xFF;
        if (sw1 != 0x90 || sw2 != 0x00) {
            return null;
        }
        byte[] body = Arrays.copyOf(response, response.length - 2);
        return HceAccessCardCodec.bytesToHex(body);
    }

    /**
     * Extracts stock {@code OplusTerminal.getEseCplc()} compact tag: first 5 bytes + last 3 bytes
     * before SW1/SW2 (e.g. {@code 9F7F2A4750......}), or null if invalid.
     */
    public static String parseCompactCplcTag(byte[] response) {
        if (response == null || response.length < 10) {
            return null;
        }
        int sw1 = response[response.length - 2] & 0xFF;
        int sw2 = response[response.length - 1] & 0xFF;
        if (sw1 != 0x90 || sw2 != 0x00) {
            return null;
        }
        byte[] prefix = Arrays.copyOfRange(response, 0, 5);
        byte[] suffix = Arrays.copyOfRange(response, response.length - 5, response.length - 2);
        return HceAccessCardCodec.bytesToHex(prefix) + HceAccessCardCodec.bytesToHex(suffix);
    }
}
