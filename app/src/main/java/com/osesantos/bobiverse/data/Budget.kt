package com.osesantos.bobiverse.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Thrown instead of calling while a 429 pause runs; nothing is sent until it ends. */
class RateLimited(val waitMs: Long) : Exception("rate limited, retry in ${(waitMs + 999) / 1000}s")

/**
 * The one rate budget every read goes through: a token bucket refilled one read per [intervalMs]
 * (100 a minute, under the API's 120) with bursts of [burst], so a whole system loads at once.
 * A 429 pauses everything until its Retry-After.
 */
class Budget(
    private val now: () -> Long,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    private val intervalMs: Long = 600,
    private val burst: Int = 10,
) {
    private val mutex = Mutex()
    private var tokens = burst.toDouble()
    private var last = now()

    var pausedUntil = 0L
        private set

    suspend fun acquire() = mutex.withLock {
        while (true) {
            val t = now()
            if (t < pausedUntil) throw RateLimited(pausedUntil - t)
            tokens = (tokens + (t - last).toDouble() / intervalMs).coerceAtMost(burst.toDouble())
            last = t
            if (tokens >= 1) {
                tokens -= 1
                return@withLock
            }
            sleep(((1 - tokens) * intervalMs).toLong().coerceAtLeast(1))
        }
    }

    fun pause(seconds: Long) {
        pausedUntil = maxOf(pausedUntil, now() + seconds * 1000)
    }
}
