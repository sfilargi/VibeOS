/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.carrierconfig.stock;

/**
 * The values stock's carrier-config filters compare against (CPH2771 17.0.1.200EX01). The ones
 * that differ on VibeOS are fixed to stock's, so the filters choose what they choose on stock.
 */
public final class StockProps {
    /** Build.DEVICE on stock (ro.product.device); VibeOS's is macan. */
    public static final String DEVICE = "OP612DL1";
    /** Build.BOARD on stock (ro.product.board). */
    public static final String BOARD = "canoe";
    /** R.string.sku_filter of stock's CarrierConfig.apk. */
    public static final String SKU_FILTER = "";
    /** ro.vendor.oplus.regionmark, from stock's my_region build.prop. */
    public static final String REGIONMARK = "US";
    /** ro.oplus.radio.config_for_opeartor (sic), unset on stock. */
    public static final String CONFIG_FOR_OPERATOR = "";

    /** ro.boot.product.vendor.sku and ro.boot.product.hardware.sku: set by the bootloader, so
     * the same as on stock; read on the phone. */
    public final String vendorSku;
    public final String hardwareSku;

    public StockProps(String vendorSku, String hardwareSku) {
        this.vendorSku = vendorSku;
        this.hardwareSku = hardwareSku;
    }
}
