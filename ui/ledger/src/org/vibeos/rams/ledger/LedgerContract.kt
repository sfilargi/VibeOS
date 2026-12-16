/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import android.net.Uri

/**
 * Public cross-process contract for RamsOS Ledger:
 *  - Optional notification extras that RamsOS apps (`RamsMessages`, `RamsMail`, `RamsPhone`)
 *    can attach to state automation or kept-in metadata explicitly (no machine guessing).
 *  - Count-only ContentProvider URI queried by SystemUI (`RamsLockscreen`, P3.4) to render
 *    "N from people and M from machines in the Ledger." without ever crossing PII across
 *    processes or touching CE storage during Direct Boot.
 */
object LedgerContract {
    /** Boolean extra: `true` if a message/mail arrived from an automated sender or header. */
    const val EXTRA_AUTOMATED = "org.vibeos.rams.extra.AUTOMATED"

    /** String extra: stable sender identifier for per-sender mute on automated SMS/Mail. */
    const val EXTRA_SENDER_KEY = "org.vibeos.rams.extra.SENDER_KEY"

    /** String extra: explicit short app name where the item is kept (e.g. "Messages", "Mail"). */
    const val EXTRA_KEPT_APP = "org.vibeos.rams.extra.KEPT_APP"

    /** String extra: explicit subtitle for the entry's "In <App>" PageRow. */
    const val EXTRA_KEPT_SUBTITLE = "org.vibeos.rams.extra.KEPT_SUBTITLE"

    /** ContentProvider authority hosted inside `RamsLauncher` (`directBootAware="true"`). */
    const val COUNTS_AUTHORITY = "org.vibeos.launcher.ledger.counts"

    /** Query URI returning a single row of aggregate integer counts (zero sender/text PII). */
    val COUNTS_URI: Uri = Uri.parse("content://$COUNTS_AUTHORITY/counts")

    /** Integer column: total waiting entries under "From people". */
    const val COL_PEOPLE_COUNT = "people_count"

    /** Integer column: total waiting entries under "From machines". */
    const val COL_MACHINE_COUNT = "machine_count"

    /** Integer column: total waiting entries still marked new (unopened). */
    const val COL_NEW_COUNT = "new_count"

    /** Integer column (0 or 1): 1 while computed from RAM-only Direct Boot active notifications. */
    const val COL_LOCKED_MODE = "locked_mode"

    /** Required permission to query [COUNTS_URI] (platform-signed SystemUI / system). */
    const val READ_COUNTS_PERMISSION = "android.permission.STATUS_BAR_SERVICE"
}
