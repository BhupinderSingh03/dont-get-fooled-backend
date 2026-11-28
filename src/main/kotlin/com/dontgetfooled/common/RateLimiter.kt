package com.dontgetfooled.common

import java.time.Clock
import java.util.concurrent.ConcurrentHashMap

/**
 * Fixed-window limiter per key (e.g. client IP), kept in memory.
 * Good enough for a single instance; move to Redis when running several instances.
 */
class RateLimiter(
    private val limitPerMinute: Int,
    private val clock: Clock = Clock.systemUTC(),
) {
    private data class Window(val minute: Long, val count: Int)

    private val windows = ConcurrentHashMap<String, Window>()

    fun tryAcquire(key: String): Boolean {
        val minute = clock.millis() / 60_000
        val window = windows.compute(key) { _, current ->
            if (current == null || current.minute != minute) Window(minute, 1) else current.copy(count = current.count + 1)
        }!!
        if (windows.size > 10_000) windows.entries.removeIf { it.value.minute < minute }
        return window.count <= limitPerMinute
    }
}
