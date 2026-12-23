// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.vault

/**
 * Hybrid logical clock (Kulkarni et al., "Logical Physical Clocks", 2014): wall-clock milliseconds plus a counter
 * for events in the same millisecond or after a clock step backwards, with the device id breaking ties. Every
 * field write is stamped with one, so the sync step can merge vaults as last-writer-wins registers (README
 * "Vault format"; the owner's CRDT decision of 2026-12-22).
 */
data class Hlc(val millis: Long, val counter: Int, val device: String) : Comparable<Hlc> {

    override fun compareTo(other: Hlc): Int = compareValuesBy(this, other, Hlc::millis, Hlc::counter, Hlc::device)

    /** Fixed-width, so the text sorts like the value: 13 hex digits of ms, 6 of counter, then the device id. */
    fun encode(): String = "%013x-%06x-%s".format(millis, counter, device)

    companion object {
        fun decode(s: String): Hlc {
            val a = s.indexOf('-')
            val b = s.indexOf('-', a + 1)
            require(a == 13 && b == 20 && s.length > 21) { "bad hlc" }
            return Hlc(s.substring(0, a).toLong(16), s.substring(a + 1, b).toInt(16), s.substring(b + 1))
        }
    }
}

/** Issues increasing [Hlc]s for one device. [now] is injectable for tests. */
class HlcClock(private val device: String, last: Hlc? = null, private val now: () -> Long = System::currentTimeMillis) {
    var last: Hlc = last ?: Hlc(0, 0, device)
        private set

    @Synchronized
    fun tick(): Hlc {
        val wall = now()
        last = if (wall > last.millis) Hlc(wall, 0, device) else Hlc(last.millis, last.counter + 1, device)
        return last
    }

    /** A timestamp of this device at [millis] (an imported change, dated by its source). */
    fun at(millis: Long): Hlc = Hlc(millis, 0, device)

    /** Merges a timestamp seen from another device, so later local writes order after it. */
    @Synchronized
    fun observe(remote: Hlc) {
        if (remote.millis > last.millis || (remote.millis == last.millis && remote.counter > last.counter)) {
            last = Hlc(remote.millis, remote.counter, device)
        }
    }
}
