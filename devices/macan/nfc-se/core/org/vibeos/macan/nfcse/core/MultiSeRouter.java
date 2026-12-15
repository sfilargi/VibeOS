// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nfcse.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Pure-Java model of stock {@code SecureElementSelector} and {@code OplusNfcRouteManager}.
 * Computes the comma-separated {@code nfc_multise_list}, maps active SE selection to AOSP
 * {@code NfcOemExtension.overwriteRoutingTable} parameters, and implements stock's SIM1
 * fallback/restore rules.
 */
public final class MultiSeRouter {
    public static final String SE_HCE = "HCE";
    public static final String SE_ESE = "Embedded SE";
    public static final String SE_SIM1 = "SIM1";
    public static final String SE_SIM2 = "SIM2";

    public static final String SETTING_MULTISE_LIST = "nfc_multise_list";
    public static final String SETTING_MULTISE_ACTIVE = "nfc_multise_active";
    public static final String SETTING_MULTISE_ACTIVE_BY_USER = "nfc_multise_active_by_user";

    /** Matches {@code CardEmulation.PROTOCOL_AND_TECHNOLOGY_ROUTE_*}. */
    public static final int ROUTE_DH = 0;
    public static final int ROUTE_ESE = 1;
    public static final int ROUTE_UICC = 2;

    public static final class RouteConfig {
        public final int protocol;
        public final int technologyAB;
        public final int technologyF;
        public final int emptyAid;
        public final int systemCode;

        public RouteConfig(int protocol, int technologyAB, int technologyF,
                int emptyAid, int systemCode) {
            this.protocol = protocol;
            this.technologyAB = technologyAB;
            this.technologyF = technologyF;
            this.emptyAid = emptyAid;
            this.systemCode = systemCode;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof RouteConfig)) return false;
            RouteConfig other = (RouteConfig) o;
            return protocol == other.protocol
                    && technologyAB == other.technologyAB
                    && technologyF == other.technologyF
                    && emptyAid == other.emptyAid
                    && systemCode == other.systemCode;
        }

        @Override
        public int hashCode() {
            return Objects.hash(protocol, technologyAB, technologyF, emptyAid, systemCode);
        }

        @Override
        public String toString() {
            return "RouteConfig{proto=" + protocol
                    + ", techAB=" + technologyAB
                    + ", techF=" + technologyF
                    + ", emptyAid=" + emptyAid
                    + ", sc=" + systemCode + "}";
        }
    }

    private MultiSeRouter() {}

    /**
     * Builds the ordered available SE list matching stock
     * {@code SecureElementSelector.getSupportedSeListAndSaveToSettings()}.
     */
    public static List<String> buildSupportedSeList(
            Collection<String> activeNfceeNames,
            boolean hasUiccFeature,
            boolean isGpFelica,
            boolean sim1NotReady) {
        List<String> list = new ArrayList<>();
        list.add(SE_HCE);
        boolean hasEse = false;
        boolean hasSim1 = false;
        boolean hasSim2 = false;
        if (activeNfceeNames != null) {
            for (String name : activeNfceeNames) {
                if (name == null) continue;
                if (name.startsWith("eSE") && !hasEse) {
                    list.add(SE_ESE);
                    hasEse = true;
                } else if (name.startsWith("SIM1") && !hasSim1 && !sim1NotReady) {
                    list.add(SE_SIM1);
                    hasSim1 = true;
                } else if (name.startsWith("SIM2") && !hasSim2) {
                    list.add(SE_SIM2);
                    hasSim2 = true;
                }
            }
        }
        if ((!hasUiccFeature || isGpFelica) && list.contains(SE_SIM1)) {
            list.remove(SE_SIM1);
        }
        return Collections.unmodifiableList(list);
    }

    public static String formatSeList(List<String> seList) {
        if (seList == null || seList.isEmpty()) {
            return SE_HCE;
        }
        return String.join(",", seList);
    }

    public static List<String> parseSeList(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return Collections.singletonList(SE_HCE);
        }
        List<String> out = new ArrayList<>();
        for (String item : raw.split(",")) {
            String trimmed = item.trim();
            if (!trimmed.isEmpty() && !out.contains(trimmed)) {
                out.add(trimmed);
            }
        }
        return out.isEmpty() ? Collections.singletonList(SE_HCE) : out;
    }

    /**
     * Maps {@code nfc_multise_active} to AOSP {@code overwriteRoutingTable} route ints,
     * matching stock {@code OplusNfcRouteManager.applyRouteByActiveSe}.
     */
    public static RouteConfig routeForActiveSe(String activeSe, boolean isTmsChip) {
        if (SE_ESE.equals(activeSe)) {
            return new RouteConfig(
                    ROUTE_ESE,
                    ROUTE_ESE,
                    isTmsChip ? ROUTE_DH : ROUTE_ESE,
                    ROUTE_ESE,
                    ROUTE_DH);
        }
        if (SE_SIM1.equals(activeSe) || SE_SIM2.equals(activeSe)) {
            return new RouteConfig(
                    ROUTE_UICC,
                    ROUTE_UICC,
                    ROUTE_UICC,
                    ROUTE_UICC,
                    ROUTE_UICC);
        }
        return new RouteConfig(ROUTE_DH, ROUTE_DH, ROUTE_DH, ROUTE_DH, ROUTE_DH);
    }

    /**
     * Resolves the initial active SE when NFC turns on, matching stock
     * {@code OplusNfcRouteManager} (case 0 in AnonymousClass3).
     */
    public static String resolveEffectiveActiveSe(
            String currentActiveSe,
            int activeByUser,
            String defaultPaymentComponent,
            List<String> availableSeList,
            boolean isGpFelica) {
        if (isGpFelica && availableSeList.contains(SE_ESE)) {
            return SE_ESE;
        }
        boolean noPaymentApp = defaultPaymentComponent == null
                || defaultPaymentComponent.trim().isEmpty();
        if (noPaymentApp && activeByUser != 1 && availableSeList.contains(SE_SIM1)) {
            return SE_SIM1;
        }
        if (currentActiveSe != null && availableSeList.contains(currentActiveSe)) {
            return currentActiveSe;
        }
        return SE_HCE;
    }

    /**
     * Determines whether SIM1 should be restored after becoming ready again, matching stock
     * {@code SecureElementSelector.restoreActiveSeAfterSim1Ready}.
     */
    public static boolean shouldRestoreSim1(
            boolean pendingRestore,
            boolean isGpFelica,
            List<String> availableSeList,
            String currentActiveSe,
            String defaultPaymentComponent) {
        if (!pendingRestore || isGpFelica) {
            return false;
        }
        if (!availableSeList.contains(SE_SIM1)) {
            return false;
        }
        if (!SE_HCE.equals(currentActiveSe)) {
            return false;
        }
        return defaultPaymentComponent == null || defaultPaymentComponent.trim().isEmpty();
    }

    /** Convenience list of all known SE display order tokens. */
    public static List<String> knownSeTokens() {
        return Arrays.asList(SE_HCE, SE_ESE, SE_SIM1, SE_SIM2);
    }
}
