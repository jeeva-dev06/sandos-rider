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
    baseUrl: String,
    private val tokenProvider: () -> String?,
    /** Opens one socket: calls onOpen once connected, onText per text frame, returns when it closes. */
    private val session: suspend (url: String, onOpen: suspend () -> Unit, onText: suspend (String) -> Unit) -> Unit,
) {
    constructor(client: HttpClient, baseUrl: String, tokenProvider: () -> String?) : this(
        baseUrl,
        tokenProvider,
        { url, onOpen, onText ->
            client.webSocket(urlString = url) {
                onOpen()
                for (frame in incoming) {
                    if (frame is Frame.Text) onText(frame.readText())
                }
            }
        },
    )

    private val normalizedBase = RiderNetwork.normalizeBaseUrl(baseUrl)

    fun events(): Flow<RiderEvent> = flow {
        var failures = 0
        var connectedBefore = false
        while (true) {
            val url = socketUrl(tokenProvider())
            if (url == null) {
                delay(TOKEN_POLL_MS)
                continue
            }
            try {
                session(
                    url,
                    {
                        failures = 0
                        // Anything sent while the socket was down is lost: ask the app to re-read its state.
                        if (connectedBefore) emit(RiderEvent.Resynced)
                        connectedBefore = true
                    },
                    { text -> decode(text)?.let { emit(it) } },
                )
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
        RiderJson.decodeFromString<RiderEvent>(text).takeIf { it !is RiderEvent.Resynced }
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
