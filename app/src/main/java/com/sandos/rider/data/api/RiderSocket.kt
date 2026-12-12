package com.sandos.rider.data.api

import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * Realtime channel `/ws/rider?token=<access>` carrying [RiderEvent] JSON frames.
 *
 * [events] keeps a connection open for as long as it is collected and reconnects with exponential
 * backoff (1 s → 30 s, jittered). While no access token is available it polls
 * every 2 s instead of connecting.
 * Unknown or malformed frames are ignored.
 */
class RiderSocket(
    private val client: OkHttpClient,
    baseUrl: String,
    private val tokenProvider: () -> String?,
) {
    private val socketHttpUrl = RiderNetwork.normalizeBaseUrl(baseUrl).toHttpUrlOrNull()?.resolve("ws/rider")

    fun events(): Flow<RiderEvent> = flow {
        val failures = AtomicInteger(0)
        while (true) {
            val url = socketUrl(tokenProvider())
            if (url == null) {
                delay(TOKEN_POLL_MS)
                continue
            }
            try {
                connect(url) { failures.set(0) }.collect { emit(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Connection dropped or refused: fall through to backoff and reconnect.
            }
            delay(backoffMs(failures.getAndIncrement()))
        }
    }

    private fun connect(url: String, onConnected: () -> Unit): Flow<RiderEvent> = callbackFlow {
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                onConnected()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                decode(text)?.let { trySend(it) }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(NORMAL_CLOSURE, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                channel.close()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                channel.close(t)
            }
        }
        val socket = client.newWebSocket(Request.Builder().url(url).build(), listener)
        awaitClose { socket.close(NORMAL_CLOSURE, "client closed") }
    }

    private fun socketUrl(token: String?): String? {
        if (token.isNullOrBlank()) return null
        val httpUrl = socketHttpUrl?.newBuilder()?.addQueryParameter("token", token)?.build() ?: return null
        val asString = httpUrl.toString()
        return when {
            asString.startsWith("https://") -> "wss://" + asString.removePrefix("https://")
            asString.startsWith("http://") -> "ws://" + asString.removePrefix("http://")
            else -> asString
        }
    }

    private fun decode(text: String): RiderEvent? = try {
        RiderJson.decodeFromString<RiderEvent>(text)
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private companion object {
        const val NORMAL_CLOSURE = 1000
        const val BASE_BACKOFF_MS = 1_000L
        const val MAX_BACKOFF_MS = 30_000L
        const val TOKEN_POLL_MS = 2_000L

        /** 1 s, 2 s, 4 s … capped at 30 s, with the upper half randomised to avoid thundering herds. */
        fun backoffMs(attempt: Int): Long {
            val ceiling = (BASE_BACKOFF_MS shl attempt.coerceIn(0, 5)).coerceAtMost(MAX_BACKOFF_MS)
            val half = ceiling / 2
            return half + Random.nextLong(half + 1)
        }
    }
}
