package com.jamvello.sensors

/**
 * Keeps at most one sample per [periodNanos] slot.
 *
 * Android treats the requested sensor rate as a hint and may deliver faster. Slots advance by a
 * fixed period, not from the last accepted sample, so jitter does not lower the average rate.
 */
class RateLimiter(private val periodNanos: Long) {
    private var nextSlot: Long? = null

    fun accept(timestampNanos: Long): Boolean {
        val slot = nextSlot ?: timestampNanos
        if (timestampNanos < slot - periodNanos / 2) return false
        val isLateByAWholeSlot = timestampNanos >= slot + periodNanos
        nextSlot = (if (isLateByAWholeSlot) timestampNanos else slot) + periodNanos
        return true
    }
}
