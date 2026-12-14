package com.sandos.rider.data.offline

import com.sandos.rider.PlatformQueueStorage
import com.sandos.rider.PlatformQueueStorageFactory
import com.sandos.rider.PlatformUuid
import com.sandos.rider.data.api.ArrivedRequest
import com.sandos.rider.data.api.DeliverRequest
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.PickupRequest
import com.sandos.rider.data.api.RiderError
import com.sandos.rider.data.api.RiderRepository
import com.sandos.rider.data.api.RiderResult
import com.sandos.rider.data.api.UnreachableAudit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Delivery lifecycle steps that must reach the backend even if the network drops. */
@Serializable
enum class QueuedActionType { PICKED_UP, ARRIVED, DELIVERED, UNREACHABLE_CLOSED }

/**
 * A lifecycle call captured while offline. [clientEventId] is sent to the backend so a replay of
 * an already-applied event is recognised (HTTP 409) instead of being applied twice.
 */
@Serializable
data class QueuedAction(
    val clientEventId: String,
    val orderId: String,
    val type: QueuedActionType,
    val atEpochMs: Long,
    val lat: Double? = null,
    val lng: Double? = null,
    val bagCheckVerified: Boolean = false,
    val deliveryPin: String? = null,
    val proofPhotoUri: String? = null,
    val paymentCollectedMode: PaymentCollectedMode? = null,
    val collectedAmount: Int = 0,
    val attempts: Int = 0,
    /** v1.1: wait-pay accrued at the counter (DELIVERED only). */
    val waitPay: Int = 0,
    /** v1.1: immutable unreachable-protocol evidence (UNREACHABLE_CLOSED only). */
    val unreachableAudit: UnreachableAudit? = null,
)

/** Result of trying to send one [QueuedAction]. */
sealed interface FlushOutcome {
    /** Accepted by the backend (or already applied): remove from the queue. */
    data object Delivered : FlushOutcome

    /** Transient failure: keep it at the head and stop flushing to preserve order. */
    data object RetryLater : FlushOutcome

    /** Permanently refused: remove it, it can never succeed. */
    data class Dropped(val reason: String) : FlushOutcome
}

/** Summary of one [OfflineActionQueue.flush] pass. */
data class FlushReport(val sent: Int, val dropped: Int, val remaining: Int)

/**
 * Durable FIFO of delivery lifecycle actions, persisted as a JSON list in [storage].
 *
 * - Loaded synchronously on construction; a corrupt file is moved aside to `<name>.corrupt`
 *   and the queue starts empty.
 * - Every mutation runs under a [Mutex] and is written atomically (`<name>.tmp` then rename).
 * - [flush] is strictly FIFO: a [FlushOutcome.RetryLater] stops the pass so later events
 *   (e.g. DELIVERED) are never sent before earlier ones (e.g. PICKED_UP).
 */
class OfflineActionQueue(private val storage: PlatformQueueStorage) {

    constructor(path: String) : this(PlatformQueueStorageFactory.create(path))

    private val mutex = Mutex()
    private val _pending = MutableStateFlow(load())

    /** Snapshot of queued actions, oldest first. */
    val pending: StateFlow<List<QueuedAction>> = _pending.asStateFlow()

    /** Adds [action] to the tail unless an action with the same clientEventId is already queued. */
    suspend fun enqueue(action: QueuedAction) {
        mutex.withLock {
            val current = _pending.value
            if (current.any { it.clientEventId == action.clientEventId }) return
            val next = current + action
            persist(next)
            _pending.value = next
        }
    }

    /** Sends queued actions oldest-first through [sender] until empty or a [FlushOutcome.RetryLater]. */
    suspend fun flush(sender: suspend (QueuedAction) -> FlushOutcome): FlushReport = mutex.withLock {
        var sent = 0
        var dropped = 0
        while (true) {
            val head = _pending.value.firstOrNull() ?: break
            when (sendSafely(sender, head)) {
                FlushOutcome.Delivered -> {
                    removeHead(head)
                    sent++
                }
                is FlushOutcome.Dropped -> {
                    removeHead(head)
                    dropped++
                }
                FlushOutcome.RetryLater -> {
                    val next = _pending.value.map {
                        if (it.clientEventId == head.clientEventId) it.copy(attempts = it.attempts + 1) else it
                    }
                    persist(next)
                    _pending.value = next
                    break
                }
            }
        }
        FlushReport(sent = sent, dropped = dropped, remaining = _pending.value.size)
    }

    /** Number of queued actions. */
    fun size(): Int = _pending.value.size

    /**
     * Flushes whenever [online] becomes true (including immediately, if it already is).
     * Cancel the returned [Job] to stop.
     */
    fun startAutoFlush(
        scope: CoroutineScope,
        online: StateFlow<Boolean>,
        sender: suspend (QueuedAction) -> FlushOutcome,
    ): Job = online
        .filter { it }
        .onEach {
            try {
                flush(sender)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Disk errors: the next connectivity change retries.
            }
        }
        .launchIn(scope)

    private suspend fun sendSafely(
        sender: suspend (QueuedAction) -> FlushOutcome,
        action: QueuedAction,
    ): FlushOutcome = try {
        sender(action)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        FlushOutcome.RetryLater
    }

    private suspend fun removeHead(head: QueuedAction) {
        val next = _pending.value.filterNot { it.clientEventId == head.clientEventId }
        persist(next)
        _pending.value = next
    }

    private fun load(): List<QueuedAction> {
        val text = storage.readText() ?: return emptyList()
        if (text.isBlank()) return emptyList()
        return try {
            json.decodeFromString(listSerializer, text)
        } catch (_: Exception) {
            storage.backupCorrupt()
            emptyList()
        }
    }

    private suspend fun persist(items: List<QueuedAction>) = withContext(Dispatchers.IO) {
        storage.writeAtomically(json.encodeToString(listSerializer, items))
    }

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        private val listSerializer = ListSerializer(QueuedAction.serializer())

        /** A fresh idempotency key for a lifecycle event. */
        fun newEventId(): String = PlatformUuid.randomUuid()
    }
}

/** Wire body for a queued [QueuedActionType.PICKED_UP]. */
fun QueuedAction.toPickupRequest(): PickupRequest = PickupRequest(
    bagCheckVerified = bagCheckVerified,
    clientEventId = clientEventId,
    lat = lat,
    lng = lng,
    atEpochMs = atEpochMs,
)

/** Wire body for a queued [QueuedActionType.ARRIVED]. */
fun QueuedAction.toArrivedRequest(): ArrivedRequest = ArrivedRequest(
    clientEventId = clientEventId,
    lat = lat,
    lng = lng,
    atEpochMs = atEpochMs,
)

/**
 * Wire body for a queued [QueuedActionType.DELIVERED]. A missing payment mode is sent as
 * [PaymentCollectedMode.PREPAID] (the only mode that never carries cash).
 */
fun QueuedAction.toDeliverRequest(): DeliverRequest = DeliverRequest(
    deliveryPin = deliveryPin,
    proofPhotoUri = proofPhotoUri,
    paymentCollectedMode = paymentCollectedMode ?: PaymentCollectedMode.PREPAID,
    collectedAmount = collectedAmount,
    clientEventId = clientEventId,
    lat = lat,
    lng = lng,
    atEpochMs = atEpochMs,
    waitPay = waitPay,
)

/**
 * Maps a repository result to a queue decision.
 * Success -> Delivered; HTTP 409 -> Delivered (already applied, idempotent replay);
 * Network / Unauthorized / 408 / 429 / 5xx -> RetryLater; other HTTP codes and Rejected -> Dropped.
 */
fun RiderResult<*>.toFlushOutcome(): FlushOutcome = when (this) {
    is RiderResult.Success<*> -> FlushOutcome.Delivered
    is RiderResult.Failure -> when (val e = error) {
        RiderError.Network -> FlushOutcome.RetryLater
        RiderError.Unauthorized -> FlushOutcome.RetryLater
        is RiderError.Http -> when {
            e.code == 409 -> FlushOutcome.Delivered
            e.code == 408 || e.code == 429 || e.code >= 500 -> FlushOutcome.RetryLater
            else -> FlushOutcome.Dropped("HTTP ${e.code}: ${e.message}")
        }
        is RiderError.Rejected -> FlushOutcome.Dropped(e.message)
    }
}

/**
 * Replays one queued lifecycle action against [repo] with its original client_event_id (the backend dedupes on
 * it, so a replay of an action the server already applied is harmless). Shared by the Android and iOS containers.
 */
suspend fun replayQueuedAction(repo: RiderRepository, action: QueuedAction): FlushOutcome = when (action.type) {
    QueuedActionType.PICKED_UP -> repo.pickup(action.orderId, action.toPickupRequest())
    QueuedActionType.ARRIVED -> repo.arrived(action.orderId, action.toArrivedRequest())
    QueuedActionType.DELIVERED -> repo.deliver(action.orderId, action.toDeliverRequest())
    QueuedActionType.UNREACHABLE_CLOSED -> {
        val audit = action.unreachableAudit
        if (audit == null) {
            RiderResult.Failure(RiderError.Rejected("Missing unreachable audit"))
        } else {
            repo.closeUnreachable(action.orderId, audit)
        }
    }
}.toFlushOutcome()
