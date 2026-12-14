package com.sandos.rider.data.api

import com.sandos.rider.domain.percentEncodeQueryValue
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.SerializationException
import kotlin.random.Random

/**
 * Realtime channel `/ws/rider?token=<access>` carrying [RiderEvent] JSON frames over Ktor WebSockets.
 * Reconnects with jittered exponential backoff (1 s -> 30 s) and ignores unknown or malformed frames.
 */
class RiderSocket(
    private val client: HttpClient,
    baseUrl: String,
    private val tokenProvider: () -> String?,
) {
    private val normalizedBase = RiderNetwork.normalizeBaseUrl(baseUrl)

    fun events(): Flow<RiderEvent> = flow {
        var failures = 0
        while (true) {
            val url = socketUrl(tokenProvider())
            if (url == null) {
                delay(TOKEN_POLL_MS)
                continue
            }
            try {
                client.webSocket(urlString = url) {
                    failures = 0
                    for (frame in incoming) {
                        if (frame is Frame.Text) {
                            decode(frame.readText())?.let { emit(it) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Connection dropped or refused: fall through to backoff and reconnect.
            }
            delay(backoffMs(failures.coerceAtMost(5)))
            failures++
        }
    }

    private fun socketUrl(token: String?): String? {
        if (token.isNullOrBlank()) return null
        val wsBase = when {
            normalizedBase.startsWith("https://") -> "wss://" + normalizedBase.removePrefix("https://")
            normalizedBase.startsWith("http://") -> "ws://" + normalizedBase.removePrefix("http://")
            else -> normalizedBase
        }
        return "${wsBase}ws/rider?token=${percentEncodeQueryValue(token)}"
    }

    private fun decode(text: String): RiderEvent? = try {
        RiderJson.decodeFromString<RiderEvent>(text)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        const val BASE_BACKOFF_MS = 1_000L
        const val MAX_BACKOFF_MS = 30_000L
        const val TOKEN_POLL_MS = 2_000L

        fun backoffMs(attempt: Int): Long {
            val ceiling = (BASE_BACKOFF_MS shl attempt.coerceIn(0, 5)).coerceAtMost(MAX_BACKOFF_MS)
            val half = ceiling / 2
            return half + Random.nextLong(half + 1)
        }
    }
}
