package com.sandos.rider.data.api

import com.sandos.rider.data.auth.TokenStore
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.Authenticator
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Route
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import okhttp3.Response as HttpResponse

/** Shared JSON configuration for REST bodies, WebSocket frames and local persistence. */
@OptIn(ExperimentalSerializationApi::class)
val RiderJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
    classDiscriminator = "type"
    coerceInputValues = true
}

/** Factory for the HTTP stack used by [RemoteRiderRepository]. */
object RiderNetwork {
    const val CONNECT_TIMEOUT_SEC = 15L
    const val WRITE_TIMEOUT_SEC = 15L
    const val READ_TIMEOUT_SEC = 20L
    const val PING_INTERVAL_SEC = 20L

    internal const val HEADER_AUTHORIZATION = "Authorization"
    internal const val REFRESH_PATH = "api/v1/rider/auth/refresh"

    /** Used when the configured server URL cannot be parsed; calls then fail as network errors. */
    private const val FALLBACK_BASE_URL = "http://127.0.0.1/"

    val JSON_MEDIA_TYPE: MediaType = "application/json".toMediaType()

    /**
     * Normalises a user/configured server URL: trims it, adds `http://` when no scheme is given and guarantees
     * a trailing slash so relative Retrofit paths resolve below it. Never throws.
     */
    fun normalizeBaseUrl(raw: String): String {
        var url = raw.trim()
        if (url.isEmpty()) return FALLBACK_BASE_URL
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            url = "http://$url"
        }
        if (!url.endsWith("/")) url += "/"
        return url.toHttpUrlOrNull()?.toString() ?: FALLBACK_BASE_URL
    }

    /** Authenticated client shared by Retrofit and the realtime socket. */
    fun okHttpClient(
        baseUrl: String,
        tokenStore: TokenStore,
        onSessionExpired: () -> Unit,
        debugLogging: Boolean,
    ): OkHttpClient {
        val refreshClient = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
            .writeTimeout(WRITE_TIMEOUT_SEC, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SEC, TimeUnit.SECONDS)
            .build()

        val builder = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
            .writeTimeout(WRITE_TIMEOUT_SEC, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SEC, TimeUnit.SECONDS)
            .pingInterval(PING_INTERVAL_SEC, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor(AuthInterceptor(tokenStore))
            .authenticator(TokenRefreshAuthenticator(baseUrl, tokenStore, onSessionExpired, refreshClient))

        if (debugLogging) {
            builder.addInterceptor(
                HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BODY
                    redactHeader(HEADER_AUTHORIZATION)
                }
            )
        }
        return builder.build()
    }

    fun retrofit(baseUrl: String, client: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(normalizeBaseUrl(baseUrl))
            .client(client)
            .addConverterFactory(RiderJson.asConverterFactory(JSON_MEDIA_TYPE))
            .build()

    fun api(retrofit: Retrofit): RiderApi = retrofit.create(RiderApi::class.java)
}

/** Adds `Authorization: Bearer <access>` to every non-auth request when a session exists. */
class AuthInterceptor(private val tokenStore: TokenStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): HttpResponse {
        val request = chain.request()
        if (request.isAuthRoute() || request.header(RiderNetwork.HEADER_AUTHORIZATION) != null) {
            return chain.proceed(request)
        }
        val access = tokenStore.tokens()?.accessToken ?: return chain.proceed(request)
        return chain.proceed(request.withBearer(access))
    }
}

/**
 * On HTTP 401 refreshes the access token synchronously (through a separate plain client so the
 * interceptors/authenticator of the main client are not re-entered) and retries the request once.
 *
 * - A definitive refusal of the refresh (4xx, unparseable body) clears the session and calls [onSessionExpired].
 * - A transient failure (I/O, 5xx, 408, 429) gives up on this request but keeps the session.
 * - Concurrent 401s are serialised: a request that carried a stale token is simply replayed with the fresh one.
 */
class TokenRefreshAuthenticator(
    baseUrl: String,
    private val tokenStore: TokenStore,
    private val onSessionExpired: () -> Unit,
    private val refreshClient: OkHttpClient,
) : Authenticator {

    private val refreshUrl: String = RiderNetwork.normalizeBaseUrl(baseUrl) + RiderNetwork.REFRESH_PATH
    private val lock = Any()

    private sealed interface Outcome {
        data class Refreshed(val tokens: AuthTokens) : Outcome
        data object Transient : Outcome
        data object Rejected : Outcome
    }

    override fun authenticate(route: Route?, response: HttpResponse): Request? {
        val request = response.request
        if (request.isAuthRoute()) return null
        if (response.priorResponse != null) return null

        val sentToken = request.header(RiderNetwork.HEADER_AUTHORIZATION)?.removePrefix(BEARER)?.trim()
        var expired = false
        val retry: Request? = synchronized(lock) {
            val current = tokenStore.tokens()
            when {
                current == null -> null
                sentToken != current.accessToken -> request.withBearer(current.accessToken)
                else -> when (val outcome = refresh(current)) {
                    is Outcome.Refreshed -> {
                        tokenStore.saveTokens(outcome.tokens)
                        if (outcome.tokens.accessToken == sentToken) null else request.withBearer(outcome.tokens.accessToken)
                    }
                    Outcome.Transient -> null
                    Outcome.Rejected -> {
                        tokenStore.clear()
                        expired = true
                        null
                    }
                }
            }
        }
        if (expired) onSessionExpired()
        return retry
    }

    private fun refresh(current: AuthTokens): Outcome {
        val payload = RiderJson.encodeToString(RefreshRequest.serializer(), RefreshRequest(current.refreshToken))
        val request = Request.Builder()
            .url(refreshUrl)
            .header("Accept", "application/json")
            .post(payload.toRequestBody(RiderNetwork.JSON_MEDIA_TYPE))
            .build()
        return try {
            refreshClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful ->
                        parseTokens(response.body?.string(), current)?.let { Outcome.Refreshed(it) } ?: Outcome.Rejected
                    response.code == 408 || response.code == 429 -> Outcome.Transient
                    response.code in 400..499 -> Outcome.Rejected
                    else -> Outcome.Transient
                }
            }
        } catch (e: IOException) {
            Outcome.Transient
        }
    }

    /** Accepts either a bare [AuthTokens] object or a `{ "tokens": {...} }` envelope. */
    private fun parseTokens(raw: String?, previous: AuthTokens): AuthTokens? {
        if (raw.isNullOrBlank()) return null
        val root = try {
            RiderJson.parseToJsonElement(raw) as? JsonObject
        } catch (e: SerializationException) {
            null
        } ?: return null
        val obj = root["tokens"] as? JsonObject ?: root
        val access = (obj["access_token"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val refresh = (obj["refresh_token"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: previous.refreshToken
        val expires = (obj["expires_in"] as? JsonPrimitive)?.longOrNull ?: previous.expiresInSec
        return AuthTokens(accessToken = access, refreshToken = refresh, expiresInSec = expires)
    }

    private companion object {
        const val BEARER = "Bearer "
    }
}

private fun Request.isAuthRoute(): Boolean = url.encodedPath.contains("/auth/")

private fun Request.withBearer(token: String): Request =
    newBuilder().header(RiderNetwork.HEADER_AUTHORIZATION, "Bearer $token").build()

/**
 * Runs a Retrofit call and maps the outcome to [RiderResult]:
 * I/O failure → [RiderError.Network]; 401 → [RiderError.Unauthorized]; other non-2xx → [RiderError.Http] with the
 * backend's `detail`/`message` text when present; malformed JSON → `Http(-1, …)`.
 *
 * Endpoints that answer without a body (e.g. 204) need [emptyBody], typically `Unit`:
 * `safeCall(Unit) { api.reject(id, body) }`.
 */
suspend fun <T> safeCall(emptyBody: T? = null, block: suspend () -> Response<T>): RiderResult<T> {
    val response = try {
        block()
    } catch (e: IOException) {
        return RiderResult.Failure(RiderError.Network)
    } catch (e: SerializationException) {
        return RiderResult.Failure(RiderError.Http(-1, e.message ?: "Malformed server response"))
    }

    if (response.isSuccessful) {
        val body = response.body()
        return when {
            body != null -> RiderResult.Success(body)
            emptyBody != null -> RiderResult.Success(emptyBody)
            else -> RiderResult.Failure(RiderError.Http(response.code(), "Empty response body"))
        }
    }

    val code = response.code()
    if (code == 401) return RiderResult.Failure(RiderError.Unauthorized)
    val raw = try {
        response.errorBody()?.string()
    } catch (e: IOException) {
        null
    }
    val message = extractErrorMessage(raw)
        ?: response.message().takeIf { it.isNotBlank() }
        ?: "HTTP $code"
    return RiderResult.Failure(RiderError.Http(code, message))
}

/** Pulls a human message out of `{"detail": ...}` / `{"message": ...}` / `{"error": ...}` error bodies. */
internal fun extractErrorMessage(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val root = try {
        RiderJson.parseToJsonElement(raw)
    } catch (e: SerializationException) {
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
