package com.sandos.rider.domain

import com.sandos.rider.data.api.RiderError
import com.sandos.rider.data.api.RiderRepository
import com.sandos.rider.data.api.RiderResult
import kotlinx.coroutines.delay

/**
 * A backend on a sleeping free-tier host (Render) takes 30-60 s to boot on the first request: that request times out
 * or the host's proxy answers 502 / 503 / 504. Instead of dropping the rider into an error during a demo, the app
 * says it is waking the dispatch server, polls the backend's readiness probe with backoff, and retries the call once
 * the server answers.
 */
object ColdStartPolicy {
    /** Give up (and show the normal error) after this long. */
    const val MAX_WAIT_MS = 120_000L

    /** And after this many readiness probes, whatever the clock says. */
    const val MAX_PROBES = 12

    private val BACKOFF_MS = longArrayOf(2_000L, 3_000L, 5_000L, 8_000L)
    private const val BACKOFF_CEILING_MS = 10_000L

    /**
     * A sleeping server, not a broken request: the host's gateway errors, or a timeout / dropped connection while the
     * phone itself has network (an offline phone is reported as offline, and lifecycle steps queue as before).
     */
    fun isWakeable(error: RiderError, deviceOnline: Boolean): Boolean = when (error) {
        RiderError.Network -> deviceOnline
        is RiderError.Http -> error.code in 502..504
        else -> false
    }

    fun backoffMs(attempt: Int): Long = BACKOFF_MS.getOrElse(attempt) { BACKOFF_CEILING_MS }
}

/**
 * Runs a call, and when it fails because the server is still waking up ([ColdStartPolicy.isWakeable]) keeps the rider
 * informed through [onWaking], probes [RiderRepository.serverReady] with backoff and retries the call once the server
 * is ready. Returns the first non-wakeable result, or the last failure once the wait budget is spent.
 */
class ServerWakeUp(private val clock: () -> Long) {

    suspend fun <T> run(
        repo: RiderRepository,
        deviceOnline: () -> Boolean,
        onWaking: (Boolean) -> Unit,
        call: suspend () -> RiderResult<T>,
    ): RiderResult<T> {
        var result = call()
        if (!shouldWait(result, deviceOnline())) return result
        val started = clock()
        onWaking(true)
        try {
            var probes = 0
            while (probes < ColdStartPolicy.MAX_PROBES && clock() - started < ColdStartPolicy.MAX_WAIT_MS) {
                delay(ColdStartPolicy.backoffMs(probes))
                probes++
                if (!deviceOnline()) return result
                val ready = repo.serverReady()
                if (ready !is RiderResult.Success || !ready.data) continue
                result = call()
                if (!shouldWait(result, deviceOnline())) return result
            }
            return result
        } finally {
            onWaking(false)
        }
    }

    private fun shouldWait(result: RiderResult<*>, deviceOnline: Boolean): Boolean =
        result is RiderResult.Failure && ColdStartPolicy.isWakeable(result.error, deviceOnline)
}
