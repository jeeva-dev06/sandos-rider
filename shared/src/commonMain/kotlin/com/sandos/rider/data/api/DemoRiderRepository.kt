package com.sandos.rider.data.api

import com.sandos.rider.BrandConfig
import com.sandos.rider.domain.DeliveryPinHash
import com.sandos.rider.domain.UpiPayment
import com.sandos.rider.PlatformClock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Self-contained stakeholder demo of a rider shift at Sandos Thoraipakkam (OMR, Chennai).
 *
 * Everything lives in memory behind a [Mutex]; every call answers after a short, realistic latency.
 * Going online produces a scripted dispatch offer after ~4 s (hero order SND-1042 first), accepting it starts a
 * ~20 s kitchen (KDS) script, and each delivery updates earnings and the COD cash shift before the next offer
 * arrives. All demo delivery PINs are [DEMO_PIN].
 *
 * With [DemoScenario.CORRIDOR_BATCH] the first offer is a two-order OMR corridor batch (ORANGE + TEAL bags), and
 * every v1.1 route (gate notes, wait-pay, unreachable audit, escalation, SOS, relay, breaks, kitchen pulse, monthly
 * statement) answers from scripted fixtures so the whole rider-first flow can be shown end to end.
 */
class DemoRiderRepository(
    private val scope: CoroutineScope,
    private val clock: () -> Long = { PlatformClock.nowMillis() },
    private val scenario: DemoScenario = DemoScenario.CLASSIC,
) : RiderRepository {

    override val isDemo: Boolean = true

    private val eventFlow = MutableSharedFlow<RiderEvent>(extraBufferCapacity = 32)
    override val events: Flow<RiderEvent> = eventFlow.asSharedFlow()

    private val mutex = Mutex()

    // ---- state, guarded by [mutex]
    private var duty: DutyState = DutyState(DutyStatus.OFFLINE, BRANCH.id, clock())
    private var pendingOffer: DispatchOffer? = null
    private val active = LinkedHashMap<String, RiderOrder>()
    private var offerJob: Job? = null
    private val kitchenJobs = HashMap<String, Job>()
    private var offerSequence = 0
    private var batchOffered = false
    private val gateNoteStore = HashMap<String, List<GateNote>>()
    private val relays = HashMap<String, RelayHandover>()
    private var breakStatus = BreakStatus(isOnBreak = false)
    private var headingHome = HeadingHomeRequest(enabled = false)
    private var ticketSequence = 0
    private val processedEvents = HashMap<String, RiderOrder>()
    private val deliveredOrders = HashMap<String, RiderOrder>()
    private var earnings: Earnings = DemoSeed.earnings(clock())
    private var shift: CashShift = DemoSeed.cashShift(clock())
    private val doorstepPolls = HashMap<String, Int>()
    private val razorpayPaid = HashMap<String, String>()

    // ------------------------------------------------------------ auth

    override suspend fun requestOtp(phone: String): RiderResult<OtpRequestResponse> {
        latency()
        return ok(OtpRequestResponse())
    }

    override suspend fun verifyOtp(phone: String, otp: String): RiderResult<LoginResponse> {
        latency()
        val code = otp.trim()
        if (code.length != 6 || !code.all { it in '0'..'9' }) return fail(422, "Enter the 6-digit OTP")
        return ok(loginResponse())
    }

    override suspend fun staffLogin(staffCode: String, pin: String): RiderResult<LoginResponse> {
        latency()
        return ok(loginResponse())
    }

    override suspend fun profile(): RiderResult<RiderProfile> {
        latency()
        return ok(RIDER)
    }

    // ------------------------------------------------------------ duty & dispatch

    override suspend fun setDuty(online: Boolean, branchId: String): RiderResult<DutyState> {
        latency()
        var withdrawn: RiderEvent? = null
        val state = mutex.withLock {
            val wasOnline = duty.status == DutyStatus.ONLINE
            if (wasOnline != online) {
                duty = DutyState(
                    status = if (online) DutyStatus.ONLINE else DutyStatus.OFFLINE,
                    branchId = branchId.ifBlank { BRANCH.id },
                    sinceEpochMs = clock(),
                )
            }
            if (online) {
                if (active.isEmpty() && pendingOffer == null && offerJob?.isActive != true && !onBreakLocked()) {
                    scheduleOfferLocked(FIRST_OFFER_DELAY_MS)
                }
            } else {
                offerJob?.cancel()
                offerJob = null
                pendingOffer?.let { withdrawn = RiderEvent.OfferWithdrawn(it.offerId) }
                pendingOffer = null
            }
            duty
        }
        withdrawn?.let { eventFlow.emit(it) }
        return ok(state)
    }

    override suspend fun activeOrders(): RiderResult<List<RiderOrder>> {
        latency()
        return ok(mutex.withLock { active.values.toList() })
    }

    override suspend fun availableOrders(): RiderResult<List<DispatchOffer>> {
        latency()
        return ok(mutex.withLock { listOfNotNull(pendingOffer) })
    }

    override suspend fun accept(orderId: String): RiderResult<RiderOrder> {
        latency()
        return mutex.withLock {
            active[orderId]?.let { return@withLock ok(it) }
            val offer = pendingOffer?.takeIf { p -> p.allOrders.any { it.id == orderId } }
                ?: return@withLock fail(410, "This order is no longer available")
            val accepted = acceptOfferLocked(offer)
            ok(accepted.first { it.id == orderId })
        }
    }

    override suspend fun acceptBatch(offer: DispatchOffer): RiderResult<List<RiderOrder>> {
        latency()
        return mutex.withLock {
            val ids = offer.allOrders.map { it.id }
            if (ids.isNotEmpty() && ids.all { active.containsKey(it) }) return@withLock ok(ids.mapNotNull { active[it] })
            val pending = pendingOffer?.takeIf { it.offerId == offer.offerId }
                ?: return@withLock fail(410, "This batch is no longer available")
            ok(acceptOfferLocked(pending))
        }
    }

    /** Moves every order of [offer] into the active set and starts its kitchen script. Caller holds [mutex]. */
    private fun acceptOfferLocked(offer: DispatchOffer): List<RiderOrder> {
        pendingOffer = null
        offerJob?.cancel()
        offerJob = null
        return offer.allOrders.map { source ->
            val order = source.copy(
                status = OrderStatus.ASSIGNED,
                kitchenStatus = KitchenStatus.PREPARING,
                kitchenStage = "Grilling",
                kitchenEtaSec = 20,
            )
            active[order.id] = order
            startKitchenLocked(order.id)
            order
        }
    }

    override suspend fun reject(orderId: String, reason: RejectReason): RiderResult<Unit> {
        latency()
        mutex.withLock {
            if (pendingOffer?.order?.id == orderId) {
                pendingOffer = null
                if (duty.status == DutyStatus.ONLINE && active.isEmpty()) {
                    scheduleOfferLocked(NEXT_OFFER_AFTER_REJECT_MS)
                } else {
                    offerJob?.cancel()
                    offerJob = null
                }
            }
        }
        return ok(Unit)
    }

    // ------------------------------------------------------------ delivery lifecycle

    override suspend fun pickup(orderId: String, request: PickupRequest): RiderResult<RiderOrder> {
        latency()
        return mutex.withLock {
            processedEvents[request.clientEventId]?.let { return@withLock ok(it) }
            val order = active[orderId] ?: return@withLock missing(orderId)
            if (order.status != OrderStatus.ASSIGNED && order.status != OrderStatus.AT_KITCHEN) {
                return@withLock conflict(order)
            }
            if (!request.bagCheckVerified) return@withLock fail(422, "Bag check not verified")
            kitchenJobs.remove(orderId)?.cancel()
            val updated = order.copy(
                status = OrderStatus.PICKED_UP,
                kitchenStatus = KitchenStatus.READY,
                kitchenStage = null,
                kitchenEtaSec = null,
                pickedUpAt = request.atEpochMs.takeIf { it > 0 } ?: clock(),
            )
            active[orderId] = updated
            processedEvents[request.clientEventId] = updated
            ok(updated)
        }
    }

    override suspend fun arrived(orderId: String, request: ArrivedRequest): RiderResult<RiderOrder> {
        latency()
        return mutex.withLock {
            processedEvents[request.clientEventId]?.let { return@withLock ok(it) }
            val order = active[orderId] ?: return@withLock missing(orderId)
            if (order.status != OrderStatus.PICKED_UP) return@withLock conflict(order)
            val updated = order.copy(status = OrderStatus.ARRIVED_AT_DROP)
            active[orderId] = updated
            processedEvents[request.clientEventId] = updated
            ok(updated)
        }
    }

    override suspend fun deliver(orderId: String, request: DeliverRequest): RiderResult<RiderOrder> {
        latency()
        return mutex.withLock {
            processedEvents[request.clientEventId]?.let { return@withLock ok(it) }
            val order = active[orderId] ?: return@withLock missing(orderId)
            if (order.status != OrderStatus.ARRIVED_AT_DROP) return@withLock conflict(order)

            val pin = request.deliveryPin?.trim()?.takeIf { it.isNotEmpty() }
            val photo = request.proofPhotoUri?.takeIf { it.isNotBlank() }
            if (pin != null && pin != DEMO_PIN) return@withLock fail(422, "Wrong delivery PIN")
            if (pin == null && photo == null) return@withLock fail(422, "Delivery PIN or proof photo required")
            if (pin == null && !order.contactlessAllowed) {
                return@withLock fail(422, "Photo proof is not allowed for this order")
            }
            val mode = request.paymentCollectedMode
            if (orderId in razorpayPaid && mode != PaymentCollectedMode.PREPAID) {
                return@withLock fail(422, "This order is already paid; do not collect any money")
            }
            val modeMatches = if (order.isCod) mode != PaymentCollectedMode.PREPAID else mode == PaymentCollectedMode.PREPAID
            if (!modeMatches) return@withLock fail(422, "Payment collection does not match the order")

            val now = clock()
            val delivered = order.copy(
                status = OrderStatus.DELIVERED,
                deliveredAt = request.atEpochMs.takeIf { it > 0 } ?: now,
            )
            processedEvents[request.clientEventId] = delivered
            finishLocked(delivered, mode, request.waitPay.coerceAtLeast(0), now)
            shift = shift.afterDelivery(delivered, mode, now)
            ok(delivered)
        }
    }

    override suspend fun sendQuickMessage(orderId: String, request: QuickMessageRequest): RiderResult<Unit> {
        latency()
        return ok(Unit)
    }

    // ------------------------------------------------------------ telemetry, cash, earnings

    override suspend fun sendLocation(ping: LocationPing): RiderResult<Unit> {
        latency()
        return ok(Unit)
    }

    override suspend fun cashShift(): RiderResult<CashShift> {
        latency()
        return ok(mutex.withLock { shift })
    }

    override suspend fun earnings(): RiderResult<Earnings> {
        latency()
        return ok(mutex.withLock { earnings })
    }

    // ------------------------------------------------------------ v1.1 rider-first routes (backend v4.4)

    override suspend fun arrivedAtKitchen(orderId: String, request: KitchenArrivalRequest): RiderResult<RiderOrder> {
        latency()
        return mutex.withLock {
            processedEvents[request.clientEventId]?.let { return@withLock ok(it) }
            val order = active[orderId] ?: return@withLock missing(orderId)
            if (order.status != OrderStatus.ASSIGNED && order.status != OrderStatus.AT_KITCHEN) {
                return@withLock conflict(order)
            }
            order.arrivedAtKitchenAt?.let { return@withLock ok(order) }
            // Corridor demo: the rider has "already" waited 8:15 at the counter, so the wait-pay ticker reads +₹4.
            val headStart = if (scenario == DemoScenario.CORRIDOR_BATCH) DemoFixturesV11.DEMO_COUNTER_WAIT_MS else 0L
            val arrivedAt = (request.atEpochMs.takeIf { it > 0 } ?: clock()) - headStart
            val siblings = active.values.filter { other ->
                other.id == orderId || (order.batchId != null && other.batchId == order.batchId)
            }
            siblings.forEach { sibling ->
                if (sibling.status == OrderStatus.ASSIGNED || sibling.status == OrderStatus.AT_KITCHEN) {
                    active[sibling.id] = sibling.copy(status = OrderStatus.AT_KITCHEN, arrivedAtKitchenAt = arrivedAt)
                }
            }
            val updated = active.getValue(orderId)
            processedEvents[request.clientEventId] = updated
            ok(updated)
        }
    }

    override suspend fun gateNotes(buildingKey: String): RiderResult<List<GateNote>> {
        latency()
        return ok(mutex.withLock { gateNotesLocked(buildingKey) })
    }

    override suspend fun submitGateNote(submit: GateNoteSubmit): RiderResult<GateNote> {
        latency()
        if (submit.tags.isEmpty() && submit.note.isBlank()) return fail(422, "Add a tag or a short note")
        return mutex.withLock {
            val now = clock()
            val existing = gateNotesLocked(submit.buildingKey)
            val match = existing.firstOrNull { it.tags.toSet() == submit.tags.toSet() && it.note.trim() == submit.note.trim() }
            val saved = match?.copy(verifiedByCount = match.verifiedByCount + 1, updatedAtEpochMs = now)
                ?: GateNote(
                    id = "gn-${submit.buildingKey}-${existing.size + 1}",
                    buildingKey = submit.buildingKey,
                    buildingName = submit.buildingName,
                    actualGateLat = submit.actualGateLat,
                    actualGateLng = submit.actualGateLng,
                    tags = submit.tags,
                    note = submit.note.trim(),
                    verifiedByCount = 1,
                    updatedAtEpochMs = now,
                )
            gateNoteStore[submit.buildingKey] = (listOf(saved) + existing.filterNot { it.id == saved.id })
                .sortedByDescending { it.verifiedByCount }
            ok(saved)
        }
    }

    override suspend fun closeUnreachable(orderId: String, audit: UnreachableAudit): RiderResult<RiderOrder> {
        latency()
        return mutex.withLock {
            audit.clientEventId.takeIf { it.isNotBlank() }?.let { id -> processedEvents[id]?.let { return@withLock ok(it) } }
            val order = active[orderId] ?: return@withLock missing(orderId)
            if (order.status != OrderStatus.ARRIVED_AT_DROP) return@withLock conflict(order)
            if (!audit.eligibleForPenaltyFreeClose || audit.callAttemptsCount < 2 || audit.pingSentAtEpochMs == null ||
                audit.gatePhotoUri.isNullOrBlank()
            ) {
                return@withLock fail(422, "Unreachable audit is incomplete")
            }
            val now = clock()
            val closed = order.copy(
                status = if (audit.resolution == UnreachableResolution.SAFE_DROP_AT_GATE) OrderStatus.DELIVERED else OrderStatus.CANCELLED,
                deliveredAt = audit.closedAtEpochMs ?: now,
            )
            audit.clientEventId.takeIf { it.isNotBlank() }?.let { processedEvents[it] = closed }
            // Penalty-free: the rider keeps the full upfront payout; no cash is collected.
            finishLocked(closed, if (order.isCod) PaymentCollectedMode.COD_CASH else PaymentCollectedMode.PREPAID, 0, now)
            ok(closed)
        }
    }

    override suspend fun escalate(request: ManagerEscalationRequest): RiderResult<ManagerEscalationStatus> {
        latency()
        delay(ESCALATION_ACK_MS)
        val ticket = mutex.withLock { ++ticketSequence }
        return ok(
            ManagerEscalationStatus(
                ticketId = "esc-${1000 + ticket}",
                orderId = request.orderId,
                reason = request.reason,
                state = EscalationState.ACKNOWLEDGED,
                acknowledgedBy = DemoFixturesV11.SHIFT_LEAD_NAME,
                createdAtEpochMs = clock(),
            ),
        )
    }

    override suspend fun sos(request: SosAlertRequest): RiderResult<Unit> {
        latency()
        return ok(Unit)
    }

    override suspend fun requestRelay(request: BreakdownRelayRequest): RiderResult<RelayHandover> {
        latency()
        delay(RELAY_ASSIGN_MS)
        return mutex.withLock {
            val ids = request.orderIds.ifEmpty { listOf(request.orderId) }
            if (ids.none { active.containsKey(it) }) return@withLock fail(404, "No active order to hand over")
            val relay = RelayHandover(
                relayId = "relay-${relays.size + 1}",
                orderId = request.orderId,
                orderIds = ids,
                reason = request.reason,
                handoverCode = (1000 + Random.nextInt(9000)).toString(),
                incomingRiderName = DemoFixturesV11.RELAY_RIDER_NAME,
                incomingRiderPhone = DemoFixturesV11.RELAY_RIDER_PHONE,
                incomingRiderEtaMins = DemoFixturesV11.RELAY_RIDER_ETA_MINS,
                status = RelayStatus.RELAY_ASSIGNED,
            )
            relays[relay.relayId] = relay
            ok(relay)
        }
    }

    override suspend fun relayStatus(relayId: String): RiderResult<RelayHandover> {
        latency()
        return mutex.withLock { relays[relayId]?.let { ok(it) } ?: fail(404, "Relay not found") }
    }

    override suspend fun confirmRelay(relayId: String, handoverCode: String): RiderResult<RelayHandover> {
        latency()
        return mutex.withLock {
            val relay = relays[relayId] ?: return@withLock fail(404, "Relay not found")
            if (relay.status == RelayStatus.HANDED_OVER) return@withLock ok(relay)
            if (relay.status != RelayStatus.RELAY_ASSIGNED) return@withLock fail(409, "Relay is not assigned")
            if (handoverCode.trim() != relay.handoverCode) return@withLock fail(422, "Wrong handover code")
            val done = relay.copy(status = RelayStatus.HANDED_OVER)
            relays[relayId] = done
            done.orderIds.forEach { id ->
                kitchenJobs.remove(id)?.cancel()
                active.remove(id)
            }
            ok(done)
        }
    }

    override suspend fun startBreak(request: BreakRequest): RiderResult<BreakStatus> {
        latency()
        var withdrawn: RiderEvent? = null
        val result = mutex.withLock {
            if (onBreakLocked()) return@withLock ok(breakStatus)
            if (active.isNotEmpty()) return@withLock fail(409, "Finish your active order before a break")
            if (breakStatus.breaksUsedToday >= MAX_BREAKS_PER_DAY) return@withLock fail(429, "Break limit reached for today")
            val minutes = request.minutes.coerceIn(1, 15)
            breakStatus = BreakStatus(
                isOnBreak = true,
                breakEndsAtEpochMs = clock() + minutes * 60_000L,
                reason = request.reason,
                breaksUsedToday = breakStatus.breaksUsedToday + 1,
            )
            offerJob?.cancel()
            offerJob = null
            pendingOffer?.let { withdrawn = RiderEvent.OfferWithdrawn(it.offerId) }
            pendingOffer = null
            ok(breakStatus)
        }
        withdrawn?.let { eventFlow.emit(it) }
        return result
    }

    override suspend fun endBreak(): RiderResult<BreakStatus> {
        latency()
        return mutex.withLock {
            breakStatus = breakStatus.copy(isOnBreak = false, breakEndsAtEpochMs = null, reason = null)
            if (duty.status == DutyStatus.ONLINE && active.isEmpty() && pendingOffer == null) {
                scheduleOfferLocked(FIRST_OFFER_DELAY_MS)
            }
            ok(breakStatus)
        }
    }

    override suspend fun setHeadingHome(request: HeadingHomeRequest): RiderResult<Unit> {
        latency()
        mutex.withLock { headingHome = request }
        return ok(Unit)
    }

    override suspend fun kitchenPulse(): RiderResult<KitchenReturnPulse> {
        latency()
        return ok(DemoFixturesV11.kitchenPulse(clock()))
    }

    override suspend fun monthlyStatement(month: String): RiderResult<MonthlyStatement> {
        latency()
        val label = formatMonthYear(month)
        return ok(DemoFixturesV11.monthlyStatement(RIDER, label, clock()))
    }

    // ------------------------------------------------------------ v2.1.0 maps & Razorpay doorstep UPI (test mode)

    override suspend fun mapsConfig(): RiderResult<MapsConfig> {
        latency()
        return ok(MapsConfig(provider = "osrm"))
    }

    override suspend fun paymentsConfig(): RiderResult<PaymentsConfig> {
        latency()
        return ok(PaymentsConfig(razorpayEnabled = true, keyId = "rzp_test_demo", mode = "test"))
    }

    /** Demo live Razorpay QR: a dynamic UPI deeplink the app renders locally; it turns PAID on the 3rd poll. */
    override suspend fun doorstepQr(orderId: String): RiderResult<DoorstepQrResponse> {
        latency()
        return mutex.withLock {
            val order = active[orderId] ?: return@withLock fail(404, "Order not found")
            if (orderId in razorpayPaid) return@withLock fail(409, "This order is already paid")
            if (!order.isCod) return@withLock fail(409, "Doorstep UPI is for cash-on-delivery orders")
            val due = order.effectiveCodAmount
            doorstepPolls[orderId] = 0
            ok(
                DoorstepQrResponse(
                    qrId = "qr_demo_$orderId",
                    qrImageUrl = null,
                    upiUri = UpiPayment.buildUri(
                        order.branch.upiVpa.ifBlank { BrandConfig.DEFAULT_UPI_VPA },
                        BrandConfig.DEFAULT_UPI_PAYEE_NAME,
                        due,
                        order.orderNumber,
                    ),
                    amountPaise = due * 100L,
                    status = DoorstepQrResponse.STATUS_CREATED,
                    provider = "razorpay_qr",
                ),
            )
        }
    }

    override suspend fun razorpayStatus(orderId: String): RiderResult<RazorpayPaymentStatus> {
        latency()
        return mutex.withLock {
            razorpayPaid[orderId]?.let { paymentId ->
                return@withLock ok(paidStatus(orderId, paymentId))
            }
            val order = active[orderId] ?: return@withLock fail(404, "Order not found")
            val polls = doorstepPolls[orderId]
                ?: return@withLock ok(RazorpayPaymentStatus(paymentStatus = "UNPAID", amountDuePaise = order.effectiveCodAmount * 100L))
            val next = polls + 1
            doorstepPolls[orderId] = next
            if (next < DEMO_UPI_PAID_AFTER_POLLS) {
                return@withLock ok(
                    RazorpayPaymentStatus(
                        paymentStatus = "UNPAID",
                        paymentMethod = "COD",
                        amountDuePaise = order.effectiveCodAmount * 100L,
                        codAmountDue = order.effectiveCodAmount.toDouble(),
                    ),
                )
            }
            // Razorpay webhook settled: the backend now reports the order as prepaid.
            val paymentId = "pay_demo_${orderId.filter { it.isLetterOrDigit() }}"
            razorpayPaid[orderId] = paymentId
            active[orderId] = order.copy(paymentMode = PaymentMode.PREPAID, codAmount = 0)
            ok(paidStatus(orderId, paymentId))
        }
    }

    private fun paidStatus(orderId: String, paymentId: String) = RazorpayPaymentStatus(
        orderId = orderId.filter { it.isDigit() }.toLongOrNull() ?: 0L,
        paymentStatus = "PAID",
        isPaidFlag = true,
        paymentMethod = "ONLINE_UPI",
        razorpayPaymentId = paymentId,
    )

    private fun gateNotesLocked(buildingKey: String): List<GateNote> =
        gateNoteStore.getOrPut(buildingKey) { DemoFixturesV11.gateNotes(buildingKey, clock()) }

    /** True while a demo break is running; an expired break is cleared here. Caller holds [mutex]. */
    private fun onBreakLocked(): Boolean {
        val ends = breakStatus.breakEndsAtEpochMs
        if (breakStatus.isOnBreak && ends != null && clock() >= ends) {
            breakStatus = breakStatus.copy(isOnBreak = false, breakEndsAtEpochMs = null, reason = null)
        }
        return breakStatus.isOnBreak
    }

    /** CLASSIC rotates the three single offers; CORRIDOR_BATCH opens with the two-order OMR batch. Caller holds [mutex]. */
    private fun nextOfferLocked(): DispatchOffer {
        if (scenario == DemoScenario.CORRIDOR_BATCH && !batchOffered) {
            batchOffered = true
            offerSequence = maxOf(offerSequence, 2) // SND-1042/1043 belong to the batch
            return DemoFixturesV11.corridorBatchOffer(clock())
        }
        return DemoSeed.offer(offerSequence++, clock())
    }

    /** Removes a finished order, books its earnings and queues the next offer once the bag is empty. Caller holds [mutex]. */
    private fun finishLocked(order: RiderOrder, mode: PaymentCollectedMode, waitPay: Int, now: Long) {
        kitchenJobs.remove(order.id)?.cancel()
        active.remove(order.id)
        deliveredOrders[order.id] = order
        earnings = earnings.afterDelivery(order, mode, waitPay, now)
        if (duty.status == DutyStatus.ONLINE && active.isEmpty() && pendingOffer == null) {
            scheduleOfferLocked(NEXT_OFFER_AFTER_DELIVERY_MS)
        }
    }

    // ------------------------------------------------------------ scripted dispatch

    /** Replaces any pending offer timer. Caller must hold [mutex]. */
    private fun scheduleOfferLocked(delayMs: Long) {
        offerJob?.cancel()
        offerJob = scope.launch {
            delay(delayMs)
            val offer = mutex.withLock {
                if (duty.status != DutyStatus.ONLINE || active.isNotEmpty() || pendingOffer != null || onBreakLocked()) {
                    null
                } else {
                    nextOfferLocked().also { pendingOffer = it }
                }
            } ?: return@launch
            eventFlow.emit(RiderEvent.OfferReceived(offer))

            // Unanswered offers lapse shortly after their countdown; the next one follows later.
            delay((offer.expiresInSec + OFFER_GRACE_SEC) * 1_000L)
            val lapsed = mutex.withLock {
                if (pendingOffer?.offerId == offer.offerId) {
                    pendingOffer = null
                    true
                } else {
                    false
                }
            }
            if (!lapsed) return@launch
            eventFlow.emit(RiderEvent.OfferWithdrawn(offer.offerId))
            mutex.withLock {
                if (duty.status == DutyStatus.ONLINE && active.isEmpty() && pendingOffer == null) {
                    scheduleOfferLocked(NEXT_OFFER_AFTER_LAPSE_MS)
                }
            }
        }
    }

    /** Plays the KDS script for an accepted order: Grilling 20→16→12 s, Packing 8→4 s, then Ready. Caller holds [mutex]. */
    private fun startKitchenLocked(orderId: String) {
        kitchenJobs.remove(orderId)?.cancel()
        kitchenJobs[orderId] = scope.launch {
            for (step in KITCHEN_SCRIPT) {
                delay(KITCHEN_STEP_MS)
                val update = mutex.withLock {
                    val current = active[orderId]
                        ?.takeIf { it.status == OrderStatus.ASSIGNED || it.status == OrderStatus.AT_KITCHEN }
                        ?: return@withLock null
                    active[orderId] = current.copy(
                        kitchenStatus = step.status,
                        kitchenStage = step.stage,
                        kitchenEtaSec = step.etaSec,
                    )
                    RiderEvent.KitchenUpdate(orderId, step.status, step.stage, step.etaSec)
                } ?: return@launch
                eventFlow.emit(update)
            }
        }
    }

    // ------------------------------------------------------------ bookkeeping

    private fun Earnings.afterDelivery(order: RiderOrder, mode: PaymentCollectedMode, waitPay: Int, now: Long): Earnings {
        val base = minOf(BASE_PAY_PER_TRIP, order.payout)
        val distancePay = order.payout - base
        val deliveredAt = order.deliveredAt ?: now
        val onTime = order.promisedBy <= 0L || deliveredAt <= order.promisedBy
        val tripCount = todayTrips + 1
        val todayIso = DemoSeed.isoDate(now)
        val record = TripRecord(
            orderId = order.id,
            orderNumber = order.orderNumber,
            area = order.drop.area,
            completedAt = deliveredAt,
            amount = order.payout + waitPay,
            distanceKm = order.distanceKm,
            onTime = onTime,
            paymentMode = mode,
        )
        return copy(
            todayTrips = tripCount,
            todayEarnings = todayEarnings + order.payout + waitPay,
            todayWaitPay = todayWaitPay + waitPay,
            kmRiddenToday = kmRiddenToday + order.distanceKm,
            kmRiddenWeek = kmRiddenWeek + order.distanceKm,
            onTimeStreak = if (onTime) onTimeStreak + 1 else 0,
            todayBreakdown = todayBreakdown.copy(
                basePay = todayBreakdown.basePay + base,
                distancePay = todayBreakdown.distancePay + distancePay,
            ),
            weekBreakdown = weekBreakdown.copy(
                basePay = weekBreakdown.basePay + base,
                distancePay = weekBreakdown.distancePay + distancePay,
            ),
            week = week.map {
                if (it.dateIso == todayIso) it.copy(amount = it.amount + order.payout + waitPay, trips = it.trips + 1) else it
            },
            incentives = incentives.map {
                if (it.id == DemoSeed.INCENTIVE_TRIPS_ID) it.copy(progress = minOf(it.target, tripCount)) else it
            },
            trips = listOf(record) + trips,
        )
    }

    private fun CashShift.afterDelivery(order: RiderOrder, mode: PaymentCollectedMode, now: Long): CashShift {
        val entry = CodLedgerEntry(
            orderId = order.id,
            orderNumber = order.orderNumber,
            customerName = order.customer.name,
            amount = order.codAmount,
            mode = mode,
            collectedAt = order.deliveredAt ?: now,
        )
        return when (mode) {
            PaymentCollectedMode.PREPAID -> copy(prepaidCount = prepaidCount + 1)
            PaymentCollectedMode.COD_CASH -> copy(cashInHand = cashInHand + order.codAmount, ledger = ledger + entry)
            PaymentCollectedMode.COD_UPI -> copy(upiCollected = upiCollected + order.codAmount, ledger = ledger + entry)
        }
    }

    private fun missing(orderId: String): RiderResult<RiderOrder> =
        if (deliveredOrders.containsKey(orderId)) fail(409, "Order already delivered") else fail(404, "Order not found")

    private fun conflict(order: RiderOrder): RiderResult<RiderOrder> =
        fail(409, "Order ${order.orderNumber} is ${order.status.name.lowercase().replace('_', ' ')}")

    private fun loginResponse() = LoginResponse(
        tokens = AuthTokens(accessToken = DEMO_ACCESS_TOKEN, refreshToken = DEMO_REFRESH_TOKEN, expiresInSec = 86_400),
        rider = RIDER,
    )

    private suspend fun latency() = delay(Random.nextLong(MIN_LATENCY_MS, MAX_LATENCY_MS + 1))

    private fun <T> ok(data: T): RiderResult<T> = RiderResult.Success(data)

    private fun fail(code: Int, message: String): RiderResult<Nothing> =
        RiderResult.Failure(RiderError.Http(code, message))

    private data class KitchenStep(val status: KitchenStatus, val stage: String, val etaSec: Int?)

    companion object {
        const val DEMO_PIN = "4829"
        const val DEMO_ACCESS_TOKEN = "demo-access"
        const val DEMO_REFRESH_TOKEN = "demo-refresh"
        /** Demo Razorpay QR reports PAID on this status poll (≈ 12 s at the 4 s cadence). */
        const val DEMO_UPI_PAID_AFTER_POLLS = 3

        private const val MIN_LATENCY_MS = 250L
        private const val MAX_LATENCY_MS = 600L
        private const val FIRST_OFFER_DELAY_MS = 4_000L
        private const val NEXT_OFFER_AFTER_REJECT_MS = 6_000L
        private const val NEXT_OFFER_AFTER_DELIVERY_MS = 8_000L
        private const val NEXT_OFFER_AFTER_LAPSE_MS = 10_000L
        private const val OFFER_GRACE_SEC = 3
        private const val KITCHEN_STEP_MS = 4_000L
        private const val BASE_PAY_PER_TRIP = 35
        private const val ESCALATION_ACK_MS = 1_200L
        private const val RELAY_ASSIGN_MS = 900L
        private const val MAX_BREAKS_PER_DAY = 3

        val BRANCH = Branch(
            id = "br-tpk",
            name = "Sandos Thoraipakkam",
            area = "OMR, Thoraipakkam",
            lat = 12.9416,
            lng = 80.2366,
            phone = "+914424960000",
            upiVpa = "sandos.thoraipakkam@okicici",
        )

        val RIDER = RiderProfile(
            id = "SR-TPK-0142",
            name = "Karthik R",
            phone = "+919840012345",
            vehicleType = "Bike",
            vehicleNumber = "TN 09 BX 4821",
            branch = BRANCH,
            rating = 4.86,
            joinedOn = "2024-03-11",
            managerName = "Priya Sundar",
            managerPhone = "+919884055512",
        )

        private val KITCHEN_SCRIPT = listOf(
            KitchenStep(KitchenStatus.PREPARING, "Grilling", 16),
            KitchenStep(KitchenStatus.PREPARING, "Grilling", 12),
            KitchenStep(KitchenStatus.PACKING, "Packing", 8),
            KitchenStep(KitchenStatus.PACKING, "Packing", 4),
            KitchenStep(KitchenStatus.READY, "Ready at counter", null),
        )
    }
}

/** Opening state and scripted orders for [DemoRiderRepository]. */
private object DemoSeed {
    const val INCENTIVE_TRIPS_ID = "inc-10-trips"

    private val ZONE: TimeZone = TimeZone.of("Asia/Kolkata")
    private const val MINUTE = 60_000L
    private val DAY_LABELS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    private val PAST_DAY_AMOUNTS = intArrayOf(912, 986, 744, 1063, 1218, 1342)
    private val PAST_DAY_TRIPS = intArrayOf(11, 12, 9, 13, 15, 16)
    private const val TODAY_TRIPS = 6
    private const val TODAY_EARNINGS = 486

    fun isoDate(epochMs: Long): String = localDate(epochMs).toString()

    private fun localDate(epochMs: Long): LocalDate =
        Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(ZONE).date

    fun earnings(now: Long): Earnings {
        val today = localDate(now)
        val todayIndex = today.dayOfWeek.isoDayNumber - 1
        val monday = today.minus(DatePeriod(days = todayIndex))
        val week = DAY_LABELS.mapIndexed { i, label ->
            val date = monday.plus(DatePeriod(days = i)).toString()
            when {
                i < todayIndex -> DayEarning(label, date, PAST_DAY_AMOUNTS[i], PAST_DAY_TRIPS[i])
                i == todayIndex -> DayEarning(label, date, TODAY_EARNINGS, TODAY_TRIPS)
                else -> DayEarning(label, date, 0, 0)
            }
        }

        // Today: 6 × ₹35 base + ₹196 distance + ₹40 peak + ₹40 tips = ₹486.
        val todayBreakdown = EarningsBreakdown(basePay = 210, distancePay = 196, peakBonus = 40, rainBonus = 0, tips = 40)

        val pastDays = todayIndex
        val weekTotal = week.sumOf { it.amount }
        val weekTrips = week.sumOf { it.trips }
        val weekTips = 40 + 25 * pastDays
        val weekPeak = 40 + 60 * pastDays
        val weekRain = if (pastDays >= 2) 90 else 0
        val weekIncentives = if (pastDays >= 3) 150 else 0
        val weekBase = 35 * weekTrips
        val weekBreakdown = EarningsBreakdown(
            basePay = weekBase,
            distancePay = weekTotal - weekBase - weekTips - weekPeak - weekRain - weekIncentives,
            peakBonus = weekPeak,
            rainBonus = weekRain,
            tips = weekTips,
            incentives = weekIncentives,
        )

        return Earnings(
            todayTrips = TODAY_TRIPS,
            todayEarnings = TODAY_EARNINGS,
            onTimeStreak = 6,
            streakTarget = 10,
            streakBonus = 150,
            todayBreakdown = todayBreakdown,
            weekBreakdown = weekBreakdown,
            week = week,
            incentives = listOf(
                Incentive(
                    id = INCENTIVE_TRIPS_ID,
                    title = "10 trips today → ₹150",
                    titleTa = "இன்னைக்கு 10 ட்ரிப் → ₹150",
                    target = 10,
                    progress = TODAY_TRIPS,
                    reward = 150,
                ),
                Incentive(
                    id = "inc-rain-hour",
                    title = "Rain hour bonus · 3 trips, 7–9 PM → ₹90",
                    titleTa = "மழை நேர போனஸ் · 7–9 PM-ல 3 ட்ரிப் → ₹90",
                    target = 3,
                    progress = 0,
                    reward = 90,
                ),
            ),
            trips = openingTrips(now),
            kmRiddenToday = DemoFixturesV11.KM_RIDDEN_TODAY,
            kmRiddenWeek = DemoFixturesV11.KM_RIDDEN_WEEK,
            onlineMinutesToday = DemoFixturesV11.ONLINE_MINUTES_TODAY,
            onlineMinutesWeek = DemoFixturesV11.ONLINE_MINUTES_WEEK,
            todayWaitPay = DemoFixturesV11.TODAY_WAIT_PAY,
        )
    }

    /** Six on-time trips today, most recent first; amounts add up to ₹486. */
    private fun openingTrips(now: Long): List<TripRecord> = listOf(
        TripRecord("ord-1038", "SND-1038", "Okkiyam Thoraipakkam", now - 24 * MINUTE, 52, 1.8, true, PaymentCollectedMode.COD_UPI),
        TripRecord("ord-1036", "SND-1036", "Karapakkam", now - 61 * MINUTE, 85, 3.2, true, PaymentCollectedMode.PREPAID, tip = 20),
        TripRecord("ord-1034", "SND-1034", "Palavakkam", now - 108 * MINUTE, 103, 5.1, true, PaymentCollectedMode.COD_CASH),
        TripRecord("ord-1032", "SND-1032", "Sholinganallur", now - 155 * MINUTE, 97, 4.4, true, PaymentCollectedMode.PREPAID, tip = 20),
        TripRecord("ord-1030", "SND-1030", "Kandanchavadi", now - 200 * MINUTE, 84, 3.0, true, PaymentCollectedMode.COD_CASH),
        TripRecord("ord-1027", "SND-1027", "Perungudi", now - 245 * MINUTE, 65, 3.3, true, PaymentCollectedMode.PREPAID),
    )

    /** Cash ₹540 + ₹485 in hand, ₹415 by UPI: two more COD drops tip the ₹2,000 limit. */
    fun cashShift(now: Long): CashShift {
        val ledger = listOf(
            CodLedgerEntry("ord-1030", "SND-1030", "Rahul Menon", 540, PaymentCollectedMode.COD_CASH, now - 200 * MINUTE),
            CodLedgerEntry("ord-1034", "SND-1034", "Divya Raman", 485, PaymentCollectedMode.COD_CASH, now - 108 * MINUTE),
            CodLedgerEntry("ord-1038", "SND-1038", "Mohammed Irfan", 415, PaymentCollectedMode.COD_UPI, now - 24 * MINUTE),
        )
        return CashShift(
            shiftId = "shift-tpk-1212",
            startedAt = now - 280 * MINUTE,
            cashInHand = ledger.filter { it.mode == PaymentCollectedMode.COD_CASH }.sumOf { it.amount },
            upiCollected = ledger.filter { it.mode == PaymentCollectedMode.COD_UPI }.sumOf { it.amount },
            prepaidCount = 3,
            ledger = ledger,
            settlementCode = "TPK-4F7Q",
            cashierName = "Meena (Counter 1)",
            thresholdAmount = 2000,
            status = ShiftStatus.OPEN,
        )
    }

    /** Offers rotate through three scripted orders; sequence 0 is the hero order SND-1042. */
    fun offer(sequence: Int, now: Long): DispatchOffer {
        val number = 1042 + sequence
        val id = "ord-$number"
        val orderNumber = "SND-$number"
        val (order, pickupKm) = when (sequence % 3) {
            0 -> heroOrder(id, orderNumber, now) to 0.6
            1 -> perungudiOrder(id, orderNumber, now) to 0.4
            else -> sholinganallurOrder(id, orderNumber, now) to 0.5
        }
        return DispatchOffer(offerId = "offer-$number", order = order, expiresInSec = 30, pickupDistanceKm = pickupKm)
    }

    private fun heroOrder(id: String, orderNumber: String, now: Long) = RiderOrder(
        id = id,
        orderNumber = orderNumber,
        status = OrderStatus.ASSIGNED,
        kitchenStatus = KitchenStatus.PREPARING,
        kitchenStage = "Grilling",
        kitchenEtaSec = 20,
        branch = DemoRiderRepository.BRANCH,
        customer = Customer(name = "Ananya Krishnan", phone = "+919940123042"),
        drop = DropAddress(
            line1 = "Flat 1204, Tower B, Sunrise Residency",
            apartment = "Tower B · 12th floor",
            landmark = "Opp. Thoraipakkam Signal, near Indian Oil bunk",
            area = "Okkiyam Thoraipakkam",
            lat = 12.9352,
            lng = 80.2331,
        ),
        items = listOf(
            OrderItem("$id-1", "Chicken Shawarma Plate", 1, setOf(ItemFlag.HOT_FOOD)),
            OrderItem("$id-2", "Peri Peri Fries", 1),
            OrderItem("$id-3", "Grilled Chicken Wrap", 1, setOf(ItemFlag.HOT_FOOD)),
            OrderItem(
                "$id-4", "Passion Fruit Mojito", 1, setOf(ItemFlag.FREE_OFFER, ItemFlag.FRAGILE_DRINK),
                note = "Free with orders above ₹399",
            ),
        ),
        paymentMode = PaymentMode.COD,
        codAmount = 415,
        orderTotal = 415,
        distanceKm = 2.4,
        payout = 62,
        presets = listOf(DeliveryPreset.DONT_RING_BELL, DeliveryPreset.CALL_ON_ARRIVAL),
        noCutlery = true,
        contactlessAllowed = true,
        deliveryPinSha256 = DeliveryPinHash.hash(id, DemoRiderRepository.DEMO_PIN),
        placedAt = now - 3 * MINUTE,
        promisedBy = now + 30 * MINUTE,
    )

    private fun perungudiOrder(id: String, orderNumber: String, now: Long) = RiderOrder(
        id = id,
        orderNumber = orderNumber,
        status = OrderStatus.ASSIGNED,
        kitchenStatus = KitchenStatus.PREPARING,
        kitchenStage = "Grilling",
        kitchenEtaSec = 20,
        branch = DemoRiderRepository.BRANCH,
        customer = Customer(name = "Vignesh Subramanian", phone = "+919962104433"),
        drop = DropAddress(
            line1 = "No. 14, 2nd Cross Street, Kamaraj Nagar",
            apartment = "Independent house · blue gate",
            landmark = "Behind Perungudi MRTS station",
            area = "Perungudi",
            lat = 12.9653,
            lng = 80.2461,
        ),
        items = listOf(
            OrderItem("$id-1", "Arabian Mandi (Half)", 1, setOf(ItemFlag.HOT_FOOD)),
            OrderItem("$id-2", "Hummus with Pita", 1, setOf(ItemFlag.VEG)),
            OrderItem("$id-3", "Lime Mint Cooler", 2, setOf(ItemFlag.FRAGILE_DRINK)),
        ),
        paymentMode = PaymentMode.PREPAID,
        codAmount = 0,
        orderTotal = 640,
        distanceKm = 3.1,
        payout = 71,
        presets = listOf(DeliveryPreset.LEAVE_AT_GATE),
        noCutlery = false,
        contactlessAllowed = true,
        deliveryPinSha256 = DeliveryPinHash.hash(id, DemoRiderRepository.DEMO_PIN),
        placedAt = now - 2 * MINUTE,
        promisedBy = now + 35 * MINUTE,
    )

    private fun sholinganallurOrder(id: String, orderNumber: String, now: Long) = RiderOrder(
        id = id,
        orderNumber = orderNumber,
        status = OrderStatus.ASSIGNED,
        kitchenStatus = KitchenStatus.PREPARING,
        kitchenStage = "Grilling",
        kitchenEtaSec = 20,
        branch = DemoRiderRepository.BRANCH,
        customer = Customer(name = "Sowmya Venkatesh", phone = "+919884367210"),
        drop = DropAddress(
            line1 = "Flat 3C, Block 2, Lakshmi Enclave",
            apartment = "Block 2 · 3rd floor",
            landmark = "Next to Sholinganallur Junction bus stop",
            area = "Sholinganallur",
            lat = 12.9010,
            lng = 80.2279,
        ),
        items = listOf(
            OrderItem("$id-1", "Family Shawarma Platter", 1, setOf(ItemFlag.HOT_FOOD)),
            OrderItem("$id-2", "Al Faham Chicken (Quarter)", 2, setOf(ItemFlag.HOT_FOOD)),
            OrderItem("$id-3", "Paneer Tikka Wrap", 1, setOf(ItemFlag.VEG, ItemFlag.HOT_FOOD)),
            OrderItem("$id-4", "Chocolate Brownie", 1, setOf(ItemFlag.VEG)),
        ),
        paymentMode = PaymentMode.COD,
        codAmount = 680,
        orderTotal = 680,
        distanceKm = 4.6,
        payout = 88,
        presets = listOf(DeliveryPreset.CALL_ON_ARRIVAL),
        noCutlery = false,
        contactlessAllowed = false,
        deliveryPinSha256 = DeliveryPinHash.hash(id, DemoRiderRepository.DEMO_PIN),
        placedAt = now - 4 * MINUTE,
        promisedBy = now + 40 * MINUTE,
    )
}

private val FULL_MONTHS = arrayOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)

private fun formatMonthYear(month: String): String {
    val parts = month.trim().split("-")
    if (parts.size != 2) return month
    val year = parts[0].toIntOrNull() ?: return month
    val m = parts[1].toIntOrNull() ?: return month
    val name = FULL_MONTHS.getOrNull(m - 1) ?: return month
    return "$name $year"
}
