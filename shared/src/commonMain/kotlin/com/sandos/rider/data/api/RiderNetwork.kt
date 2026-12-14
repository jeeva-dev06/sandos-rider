package com.sandos.rider.data.api

import com.sandos.rider.PlatformConfig
import com.sandos.rider.data.auth.TokenStore
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.URLParserException
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Shared JSON configuration for REST bodies, WebSocket frames and local persistence. */
@OptIn(ExperimentalSerializationApi::class)
val RiderJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
    classDiscriminator = "type"
    coerceInputValues = true
}

/** Multiplatform Ktor HTTP + WebSocket stack used by [RemoteRiderRepository]. */
object RiderNetwork {
    const val CONNECT_TIMEOUT_MS = 15_000L
    const val REQUEST_TIMEOUT_MS = 20_000L
    const val SOCKET_TIMEOUT_MS = 20_000L
    const val WS_PING_INTERVAL_MS = 20_000L

    internal const val REFRESH_PATH = "api/v1/rider/auth/refresh"
    private const val FALLBACK_BASE_URL = "http://127.0.0.1/"

    /**
     * Normalises a user/configured server URL: trims it, adds `http://` when no scheme is given and
     * guarantees a trailing slash so relative paths resolve below it. Never throws.
     */
    fun normalizeBaseUrl(raw: String): String {
        var url = raw.trim()
        if (url.isEmpty()) return FALLBACK_BASE_URL
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            url = "http://$url"
        }
        if (!url.endsWith("/")) url += "/"
        return try {
            val parsed = Url(url)
            if (parsed.host.isBlank()) FALLBACK_BASE_URL else parsed.toString()
        } catch (_: URLParserException) {
            FALLBACK_BASE_URL
        } catch (_: IllegalArgumentException) {
            FALLBACK_BASE_URL
        }
    }

    fun httpClient(
        debugLogging: Boolean = PlatformConfig.debugBuild,
        engine: HttpClientEngine? = null,
    ): HttpClient = if (engine != null) HttpClient(engine) { configure(debugLogging) } else HttpClient { configure(debugLogging) }

    private fun HttpClientConfig<*>.configure(debugLogging: Boolean) {
        install(ContentNegotiation) {
            json(RiderJson)
        }
        install(HttpTimeout) {
            connectTimeoutMillis = CONNECT_TIMEOUT_MS
            requestTimeoutMillis = REQUEST_TIMEOUT_MS
            socketTimeoutMillis = SOCKET_TIMEOUT_MS
        }
        install(WebSockets) {
            pingIntervalMillis = WS_PING_INTERVAL_MS
        }
        if (debugLogging) {
            install(Logging) {
                logger = object : Logger {
                    override fun log(message: String) {
                        // Never leak Bearer tokens into console logs.
                        if (!message.contains("Authorization", ignoreCase = true)) {
                            println("[SandosHttp] $message")
                        }
                    }
                }
                level = LogLevel.INFO
            }
        }
    }
}

/**
 * Coordinates Bearer token attachment + single-flight 401 refresh across concurrent rider API calls.
 */
internal class RiderHttpSession(
    baseUrl: String,
    private val client: HttpClient,
    private val tokenStore: TokenStore,
    private val onSessionExpired: () -> Unit,
) {
    val normalizedBaseUrl: String = RiderNetwork.normalizeBaseUrl(baseUrl)
    private val refreshMutex = Mutex()

    suspend fun get(path: String): HttpResponse = executeWithAuth(path) { token ->
        client.get(normalizedBaseUrl + path.trimStart('/')) {
            header(HttpHeaders.Accept, ContentType.Application.Json.toString())
            if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
        }
    }

    suspend inline fun <reified B : Any> post(path: String, body: B): HttpResponse =
        executeWithAuth(path) { token ->
            client.post(normalizedBaseUrl + path.trimStart('/')) {
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
                contentType(ContentType.Application.Json)
                if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
                setBody(body)
            }
        }

    suspend fun postEmpty(path: String): HttpResponse =
        executeWithAuth(path) { token ->
            client.post(normalizedBaseUrl + path.trimStart('/')) {
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
                contentType(ContentType.Application.Json)
                if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
                setBody("{}")
            }
        }

    suspend fun executeWithAuth(
        path: String,
        call: suspend (token: String?) -> HttpResponse,
    ): HttpResponse {
        val isAuthRoute = path.contains("/auth/") || path.startsWith("api/v1/rider/auth/")
        val initialToken = if (isAuthRoute) null else tokenStore.tokens()?.accessToken
        val first = call(initialToken)
        if (first.status.value != 401 || isAuthRoute || initialToken.isNullOrBlank()) {
            return first
        }

        val outcome = refreshMutex.withLock {
            val latest = tokenStore.tokens()
            if (latest == null) {
                RefreshOutcome.Rejected
            } else if (latest.accessToken != initialToken) {
                RefreshOutcome.Refreshed(latest.accessToken)
            } else {
                performRefresh(latest)
            }
        }

        return when (outcome) {
            is RefreshOutcome.Refreshed -> call(outcome.accessToken)
            RefreshOutcome.Transient -> first
            RefreshOutcome.Rejected -> {
                onSessionExpired()
                first
            }
        }
    }

    private sealed interface RefreshOutcome {
        data class Refreshed(val accessToken: String) : RefreshOutcome
        data object Transient : RefreshOutcome
        data object Rejected : RefreshOutcome
    }

    private suspend fun performRefresh(current: AuthTokens): RefreshOutcome {
        val refreshUrl = normalizedBaseUrl + RiderNetwork.REFRESH_PATH
        val response = try {
            client.post(refreshUrl) {
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
                contentType(ContentType.Application.Json)
                setBody(RefreshRequest(current.refreshToken))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            return RefreshOutcome.Transient
        }

        val code = response.status.value
        return when {
            response.status.isSuccess() -> {
                val parsed = parseTokens(runCatching { response.bodyAsText() }.getOrNull(), current)
                if (parsed != null) {
                    tokenStore.saveTokens(parsed)
                    RefreshOutcome.Refreshed(parsed.accessToken)
                } else {
                    tokenStore.clear()
                    RefreshOutcome.Rejected
                }
            }
            code == 408 || code == 429 || code >= 500 -> RefreshOutcome.Transient
            code in 400..499 -> {
                tokenStore.clear()
                RefreshOutcome.Rejected
            }
            else -> RefreshOutcome.Transient
        }
    }

    private fun parseTokens(raw: String?, previous: AuthTokens): AuthTokens? {
        if (raw.isNullOrBlank()) return null
        val root = try {
            RiderJson.parseToJsonElement(raw) as? JsonObject
        } catch (_: SerializationException) {
            null
        } ?: return null
        val obj = root["tokens"] as? JsonObject ?: root
        val access = (obj["access_token"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val refresh = (obj["refresh_token"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: previous.refreshToken
        val expires = (obj["expires_in"] as? JsonPrimitive)?.longOrNull ?: previous.expiresInSec
        return AuthTokens(accessToken = access, refreshToken = refresh, expiresInSec = expires)
    }
}

/**
 * Runs a Ktor request and maps the outcome cleanly to [RiderResult].
 */
internal suspend inline fun <reified T> safeApiCall(
    emptyBody: T? = null,
    crossinline block: suspend () -> HttpResponse,
): RiderResult<T> {
    val response = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: SerializationException) {
        return RiderResult.Failure(RiderError.Http(-1, e.message ?: "Malformed server response"))
    } catch (_: Throwable) {
        return RiderResult.Failure(RiderError.Network)
    }

    val code = response.status.value
    if (response.status.isSuccess()) {
        if (emptyBody != null && T::class == Unit::class) {
            return RiderResult.Success(emptyBody)
        }
        return try {
            val decoded = response.body<T>()
            RiderResult.Success(decoded)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SerializationException) {
            if (emptyBody != null) RiderResult.Success(emptyBody)
            else RiderResult.Failure(RiderError.Http(-1, e.message ?: "Malformed server response"))
        } catch (_: Throwable) {
            if (emptyBody != null) RiderResult.Success(emptyBody)
            else RiderResult.Failure(RiderError.Http(code, "Empty response body"))
        }
    }

    if (code == 401) return RiderResult.Failure(RiderError.Unauthorized)
    val raw = try {
        response.bodyAsText()
    } catch (_: Throwable) {
        null
    }
    val message = extractErrorMessage(raw)
        ?: response.status.description.takeIf { it.isNotBlank() }
        ?: "HTTP $code"
    return RiderResult.Failure(RiderError.Http(code, message))
}

/** Pulls a human message out of `{"detail": ...}` / `{"message": ...}` / `{"error": ...}` error bodies. */
internal fun extractErrorMessage(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val root = try {
        RiderJson.parseToJsonElement(raw)
    } catch (_: SerializationException) {
        return null
    }
    val obj = root as? JsonObject ?: return null
    for (key in listOf("detail", "message", "error")) {
        messageOf(obj[key])?.let { return it }
    }
    return null
}

private fun messageOf(element: JsonElement?): String? = when (element) {
    is JsonPrimitive -> element.contentOrNull?.takeIf { it.isNotBlank() }
    is JsonArray -> element.firstNotNullOfOrNull { messageOf(it) }
    is JsonObject -> messageOf(element["msg"]) ?: messageOf(element["message"])
    null -> null
}
