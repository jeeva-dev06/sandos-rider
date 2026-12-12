package com.sandos.rider

import com.sandos.rider.data.api.DutyStatus
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.RiderError
import com.sandos.rider.data.api.RiderResult
import com.sandos.rider.data.offline.FlushOutcome
import com.sandos.rider.data.offline.OfflineActionQueue
import com.sandos.rider.data.offline.QueuedAction
import com.sandos.rider.data.offline.QueuedActionType
import com.sandos.rider.data.offline.toArrivedRequest
import com.sandos.rider.data.offline.toDeliverRequest
import com.sandos.rider.data.offline.toFlushOutcome
import com.sandos.rider.data.offline.toPickupRequest
import com.sandos.rider.location.AdaptiveLocationPolicy
import com.sandos.rider.location.LocationAccuracy
import com.sandos.rider.location.TrackingMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OfflineQueueAndLocationTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun queueFile(): File = File(tmp.root, "offline/queue.json")

    private fun action(
        id: String,
        type: QueuedActionType = QueuedActionType.PICKED_UP,
        orderId: String = "ord-1",
    ) = QueuedAction(clientEventId = id, orderId = orderId, type = type, atEpochMs = 1_000L)

    // ------------------------------------------------------------------ AdaptiveLocationPolicy

    @Test
    fun policy_offIsNull_zeroDrain() {
        assertNull(AdaptiveLocationPolicy.policyFor(TrackingMode.OFF))
        assertNull(AdaptiveLocationPolicy.policyFor(TrackingMode.OFF, batteryPct = 5))
    }

    @Test
    fun policy_activeDelivery() {
        val p = AdaptiveLocationPolicy.policyFor(TrackingMode.ACTIVE_DELIVERY)!!
        assertEquals(5_000L, p.intervalMs)
        assertEquals(10f, p.minDistanceMeters)
        assertEquals(LocationAccuracy.HIGH, p.accuracy)
        assertEquals(5_000L, p.maxUpdateDelayMs)
        // Low (but not critical) battery keeps the live-trip cadence.
        assertEquals(p, AdaptiveLocationPolicy.policyFor(TrackingMode.ACTIVE_DELIVERY, batteryPct = 12))
    }

    @Test
    fun policy_activeDelivery_criticalBatteryEases() {
        val p = AdaptiveLocationPolicy.policyFor(TrackingMode.ACTIVE_DELIVERY, batteryPct = 9)!!
        assertEquals(8_000L, p.intervalMs)
        assertEquals(LocationAccuracy.HIGH, p.accuracy)
        assertTrue(p.maxUpdateDelayMs <= p.intervalMs)
    }

    @Test
    fun policy_idleOnline() {
        val p = AdaptiveLocationPolicy.policyFor(TrackingMode.IDLE_ONLINE, batteryPct = 80)!!
        assertEquals(20_000L, p.intervalMs)
        assertEquals(30f, p.minDistanceMeters)
        assertEquals(LocationAccuracy.BALANCED, p.accuracy)
        assertEquals(40_000L, p.maxUpdateDelayMs)
        assertEquals(p, AdaptiveLocationPolicy.policyFor(TrackingMode.IDLE_ONLINE, batteryPct = 15))
    }

    @Test
    fun policy_idleOnline_lowBatteryStretches() {
        val p = AdaptiveLocationPolicy.policyFor(TrackingMode.IDLE_ONLINE, batteryPct = 14)!!
        assertEquals(40_000L, p.intervalMs)
        assertEquals(60f, p.minDistanceMeters)
        assertEquals(LocationAccuracy.BALANCED, p.accuracy)
    }

    @Test
    fun policy_unknownBatteryTreatedAsFull() {
        assertEquals(
            AdaptiveLocationPolicy.policyFor(TrackingMode.IDLE_ONLINE, 100),
            AdaptiveLocationPolicy.policyFor(TrackingMode.IDLE_ONLINE, -1),
        )
    }

    @Test
    fun modeFor_matrix() {
        for (status in listOf(null) + OrderStatus.entries) {
            assertEquals(TrackingMode.OFF, AdaptiveLocationPolicy.modeFor(DutyStatus.OFFLINE, status))
        }
        assertEquals(TrackingMode.IDLE_ONLINE, AdaptiveLocationPolicy.modeFor(DutyStatus.ONLINE, null))
        listOf(OrderStatus.ASSIGNED, OrderStatus.AT_KITCHEN, OrderStatus.PICKED_UP, OrderStatus.ARRIVED_AT_DROP).forEach {
            assertEquals(TrackingMode.ACTIVE_DELIVERY, AdaptiveLocationPolicy.modeFor(DutyStatus.ONLINE, it))
        }
        assertEquals(TrackingMode.IDLE_ONLINE, AdaptiveLocationPolicy.modeFor(DutyStatus.ONLINE, OrderStatus.DELIVERED))
        assertEquals(TrackingMode.IDLE_ONLINE, AdaptiveLocationPolicy.modeFor(DutyStatus.ONLINE, OrderStatus.CANCELLED))
    }

    @Test
    fun shouldSend_neverSent() {
        val p = AdaptiveLocationPolicy.ACTIVE_DELIVERY
        assertTrue(AdaptiveLocationPolicy.shouldSend(null, null, null, 0L, 12.9, 80.2, p))
    }

    @Test
    fun shouldSend_byTime() {
        val p = AdaptiveLocationPolicy.IDLE_ONLINE
        // Stationary rider: only the heartbeat interval triggers.
        assertFalse(AdaptiveLocationPolicy.shouldSend(0L, 12.9, 80.2, 19_999L, 12.9, 80.2, p))
        assertTrue(AdaptiveLocationPolicy.shouldSend(0L, 12.9, 80.2, 20_000L, 12.9, 80.2, p))
    }

    @Test
    fun shouldSend_byDistance_withDebounce() {
        val p = AdaptiveLocationPolicy.ACTIVE_DELIVERY // 10 m
        val lat = 12.9000
        val movedLat = lat + 0.0002 // ~22 m north
        val smallMoveLat = lat + 0.00005 // ~5.5 m
        assertTrue(AdaptiveLocationPolicy.shouldSend(0L, lat, 80.2, 2_000L, movedLat, 80.2, p))
        // Same big move but only 1.5 s since the last ping: debounced.
        assertFalse(AdaptiveLocationPolicy.shouldSend(0L, lat, 80.2, 1_500L, movedLat, 80.2, p))
        // Small move within interval: suppressed.
        assertFalse(AdaptiveLocationPolicy.shouldSend(0L, lat, 80.2, 3_000L, smallMoveLat, 80.2, p))
    }

    @Test
    fun shouldSend_clockWentBackwards_sends() {
        val p = AdaptiveLocationPolicy.ACTIVE_DELIVERY
        assertTrue(AdaptiveLocationPolicy.shouldSend(10_000L, 12.9, 80.2, 5_000L, 12.9, 80.2, p))
    }

    @Test
    fun haversine_sanity() {
        val d = AdaptiveLocationPolicy.distanceMeters(12.90, 80.22, 12.91, 80.22)
        assertEquals(1_112.0, d, 5.0)
        assertEquals(0.0, AdaptiveLocationPolicy.distanceMeters(12.9, 80.2, 12.9, 80.2), 1e-9)
        val symmetric = AdaptiveLocationPolicy.distanceMeters(12.91, 80.22, 12.90, 80.22)
        assertEquals(d, symmetric, 1e-6)
    }

    // ------------------------------------------------------------------ OfflineActionQueue

    @Test
    fun queue_persistsAcrossInstances() = runTest {
        val file = queueFile()
        val q1 = OfflineActionQueue(file)
        q1.enqueue(action("a", QueuedActionType.PICKED_UP))
        q1.enqueue(action("b", QueuedActionType.ARRIVED).copy(lat = 12.9, lng = 80.2))
        assertTrue(file.exists())
        assertFalse(File(file.path + ".tmp").exists())

        val q2 = OfflineActionQueue(file)
        assertEquals(listOf("a", "b"), q2.pending.value.map { it.clientEventId })
        assertEquals(12.9, q2.pending.value[1].lat!!, 0.0)
        assertEquals(2, q2.size())
    }

    @Test
    fun queue_dedupesByClientEventId() = runTest {
        val q = OfflineActionQueue(queueFile())
        q.enqueue(action("a"))
        q.enqueue(action("a", QueuedActionType.ARRIVED))
        q.enqueue(action("b"))
        assertEquals(listOf("a", "b"), q.pending.value.map { it.clientEventId })
        assertEquals(QueuedActionType.PICKED_UP, q.pending.value.first().type)
    }

    @Test
    fun flush_isFifo() = runTest {
        val q = OfflineActionQueue(queueFile())
        q.enqueue(action("1", QueuedActionType.PICKED_UP))
        q.enqueue(action("2", QueuedActionType.ARRIVED))
        q.enqueue(action("3", QueuedActionType.DELIVERED))
        val seen = mutableListOf<String>()
        val report = q.flush { seen += it.clientEventId; FlushOutcome.Delivered }
        assertEquals(listOf("1", "2", "3"), seen)
        assertEquals(3, report.sent)
        assertEquals(0, report.dropped)
        assertEquals(0, report.remaining)
        assertEquals(0, OfflineActionQueue(queueFile()).size())
    }

    @Test
    fun flush_stopsAtRetryLater_keepsOrder_incrementsAttempts() = runTest {
        val q = OfflineActionQueue(queueFile())
        q.enqueue(action("1"))
        q.enqueue(action("2", QueuedActionType.ARRIVED))
        q.enqueue(action("3", QueuedActionType.DELIVERED))
        val seen = mutableListOf<String>()
        val report = q.flush {
            seen += it.clientEventId
            if (it.clientEventId == "2") FlushOutcome.RetryLater else FlushOutcome.Delivered
        }
        assertEquals(listOf("1", "2"), seen)
        assertEquals(1, report.sent)
        assertEquals(2, report.remaining)
        assertEquals(listOf("2", "3"), q.pending.value.map { it.clientEventId })
        assertEquals(1, q.pending.value[0].attempts)
        assertEquals(0, q.pending.value[1].attempts)

        // Persisted, and a second failing pass increments again.
        q.flush { FlushOutcome.RetryLater }
        val reloaded = OfflineActionQueue(queueFile())
        assertEquals(listOf("2", "3"), reloaded.pending.value.map { it.clientEventId })
        assertEquals(2, reloaded.pending.value[0].attempts)
    }

    @Test
    fun flush_senderException_isRetryLater() = runTest {
        val q = OfflineActionQueue(queueFile())
        q.enqueue(action("1"))
        val report = q.flush { throw IllegalStateException("boom") }
        assertEquals(1, report.remaining)
        assertEquals(1, q.pending.value.single().attempts)
    }

    @Test
    fun flush_dropsPermanentFailures() = runTest {
        val q = OfflineActionQueue(queueFile())
        q.enqueue(action("1"))
        q.enqueue(action("2"))
        val report = q.flush {
            if (it.clientEventId == "1") FlushOutcome.Dropped("HTTP 422") else FlushOutcome.Delivered
        }
        assertEquals(1, report.sent)
        assertEquals(1, report.dropped)
        assertEquals(0, report.remaining)
        assertEquals(0, OfflineActionQueue(queueFile()).size())
    }

    @Test
    fun idempotentRetry_duplicateOnServerCountsAsDelivered() = runTest {
        val q = OfflineActionQueue(queueFile())
        val id = OfflineActionQueue.newEventId()
        q.enqueue(action(id, QueuedActionType.DELIVERED))
        q.enqueue(action(id, QueuedActionType.DELIVERED)) // UI retried the same event
        assertEquals(1, q.size())

        // Server already applied the event before the connection dropped: 409 on replay.
        val serverSeen = mutableSetOf<String>()
        serverSeen += id
        val report = q.flush { a ->
            val result: RiderResult<Unit> =
                if (!serverSeen.add(a.clientEventId)) RiderResult.Failure(RiderError.Http(409, "duplicate"))
                else RiderResult.Success(Unit)
            result.toFlushOutcome()
        }
        assertEquals(1, report.sent)
        assertEquals(0, report.dropped)
        assertEquals(0, q.size())
    }

    @Test
    fun corruptFile_startsEmpty_andKeepsBackup() = runTest {
        val file = queueFile()
        file.parentFile!!.mkdirs()
        file.writeText("{ this is not json ]")
        val q = OfflineActionQueue(file)
        assertEquals(0, q.size())
        val backup = File(file.path + ".corrupt")
        assertTrue(backup.exists())
        assertEquals("{ this is not json ]", backup.readText())

        q.enqueue(action("x"))
        assertEquals(listOf("x"), OfflineActionQueue(file).pending.value.map { it.clientEventId })
    }

    @Test
    fun newEventId_isUnique() {
        val a = OfflineActionQueue.newEventId()
        val b = OfflineActionQueue.newEventId()
        assertNotEquals(a, b)
        assertEquals(36, a.length)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun autoFlush_flushesWhenOnline() = runTest {
        val q = OfflineActionQueue(queueFile())
        q.enqueue(action("1"))
        q.enqueue(action("2"))
        val online = MutableStateFlow(false)
        val sent = mutableListOf<String>()
        q.startAutoFlush(backgroundScope, online) { sent += it.clientEventId; FlushOutcome.Delivered }
        runCurrent()
        assertTrue(sent.isEmpty())

        online.value = true
        q.pending.first { it.isEmpty() }
        assertEquals(listOf("1", "2"), sent)
    }

    // ------------------------------------------------------------------ mappers

    @Test
    fun mappers_copyFields() {
        val a = QueuedAction(
            clientEventId = "evt", orderId = "ord", type = QueuedActionType.DELIVERED, atEpochMs = 42L,
            lat = 12.9, lng = 80.2, bagCheckVerified = true, deliveryPin = "1234", proofPhotoUri = "content://p",
            paymentCollectedMode = PaymentCollectedMode.COD_UPI, collectedAmount = 450,
        )
        val pickup = a.toPickupRequest()
        assertEquals("evt", pickup.clientEventId)
        assertTrue(pickup.bagCheckVerified)
        assertEquals(42L, pickup.atEpochMs)
        assertEquals(12.9, pickup.lat!!, 0.0)

        val arrived = a.toArrivedRequest()
        assertEquals("evt", arrived.clientEventId)
        assertEquals(80.2, arrived.lng!!, 0.0)
        assertEquals(42L, arrived.atEpochMs)

        val deliver = a.toDeliverRequest()
        assertEquals("1234", deliver.deliveryPin)
        assertEquals("content://p", deliver.proofPhotoUri)
        assertEquals(PaymentCollectedMode.COD_UPI, deliver.paymentCollectedMode)
        assertEquals(450, deliver.collectedAmount)
        assertEquals("evt", deliver.clientEventId)
        assertEquals(42L, deliver.atEpochMs)

        val noMode = a.copy(paymentCollectedMode = null).toDeliverRequest()
        assertNotNull(noMode.paymentCollectedMode)
    }

    @Test
    fun toFlushOutcome_mapping() {
        assertEquals(FlushOutcome.Delivered, RiderResult.Success(Unit).toFlushOutcome())
        assertEquals(FlushOutcome.RetryLater, RiderResult.Failure(RiderError.Network).toFlushOutcome())
        assertEquals(FlushOutcome.RetryLater, RiderResult.Failure(RiderError.Unauthorized).toFlushOutcome())
        assertEquals(FlushOutcome.Delivered, RiderResult.Failure(RiderError.Http(409, "dup")).toFlushOutcome())
        for (code in listOf(408, 429, 500, 502, 503)) {
            assertEquals(FlushOutcome.RetryLater, RiderResult.Failure(RiderError.Http(code, "x")).toFlushOutcome())
        }
        for (code in listOf(400, 404, 410, 422)) {
            assertTrue(RiderResult.Failure(RiderError.Http(code, "x")).toFlushOutcome() is FlushOutcome.Dropped)
        }
        assertTrue(RiderResult.Failure(RiderError.Rejected("order cancelled")).toFlushOutcome() is FlushOutcome.Dropped)
    }
}
