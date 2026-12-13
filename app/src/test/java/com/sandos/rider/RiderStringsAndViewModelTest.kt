package com.sandos.rider

import com.sandos.rider.data.api.ArrivedRequest
import com.sandos.rider.data.api.AuthTokens
import com.sandos.rider.data.api.Branch
import com.sandos.rider.data.api.CashShift
import com.sandos.rider.data.api.Customer
import com.sandos.rider.data.api.DayEarning
import com.sandos.rider.data.api.DeliverRequest
import com.sandos.rider.data.api.DispatchOffer
import com.sandos.rider.data.api.DropAddress
import com.sandos.rider.data.api.DutyState
import com.sandos.rider.data.api.DutyStatus
import com.sandos.rider.data.api.Earnings
import com.sandos.rider.data.api.EarningsBreakdown
import com.sandos.rider.data.api.LocationPing
import com.sandos.rider.data.api.LoginResponse
import com.sandos.rider.data.api.OrderItem
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.OtpRequestResponse
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.PickupRequest
import com.sandos.rider.data.api.QuickMessageRequest
import com.sandos.rider.data.api.RejectReason
import com.sandos.rider.data.api.RiderEvent
import com.sandos.rider.data.api.RiderError
import com.sandos.rider.data.api.RiderJson
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.data.api.RiderProfile
import com.sandos.rider.data.api.RiderRepository
import com.sandos.rider.data.api.RiderResult
import com.sandos.rider.data.auth.InMemoryTokenStore
import com.sandos.rider.data.offline.OfflineActionQueue
import com.sandos.rider.data.prefs.InMemorySettingsRepository
import com.sandos.rider.domain.DeliveryPinHash
import com.sandos.rider.domain.DeliveryStateMachine
import com.sandos.rider.domain.UpiPayment
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.QuickChat
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.location.TrackingController
import com.sandos.rider.location.TrackingMode
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Dictionary integrity: bilingual parity, Tamil coverage and format-specifier symmetry. */
class RiderStringsTest {

    private val specifier = Regex("%[sd]")

    private fun hasTamil(text: String) = text.any { it in '஀'..'௿' }

    @Test
    fun everyEntryHasEnglishAndTamil() {
        S.entries.forEach {
            assertTrue("EN blank: ${it.name}", it.en.isNotBlank())
            assertTrue("TA blank: ${it.name}", it.ta.isNotBlank())
        }
    }

    @Test
    fun clearMajorityOfTamilCopyUsesTamilScript() {
        val withTamil = S.entries.count { hasTamil(it.ta) }
        val ratio = withTamil.toDouble() / S.entries.size
        assertTrue("Tamil script coverage was $ratio", ratio >= 0.85)
    }

    @Test
    fun formatSpecifiersMatchBetweenLanguages() {
        S.entries.forEach {
            assertEquals(
                "Specifier mismatch in ${it.name}",
                specifier.findAll(it.en).map { m -> m.value }.toList(),
                specifier.findAll(it.ta).map { m -> m.value }.toList(),
            )
        }
    }

    @Test
    fun getFormatsArgumentsInBothLanguages() {
        assertEquals("3 of 10 on time", RiderStrings.get(Lang.EN, S.STREAK_PROGRESS, 3, 10))
        val ta = RiderStrings.get(Lang.TA, S.STREAK_PROGRESS, 3, 10)
        assertTrue(ta.contains("3") && ta.contains("10"))
        assertEquals("Ready in 4 min", RiderStrings.get(Lang.EN, S.KDS_READY_IN, 4))
        assertTrue(RiderStrings.get(Lang.TA, S.KDS_READY_IN, 4).contains("4"))
        assertEquals("Retry", RiderStrings.get(Lang.EN, S.RETRY))
        assertEquals(S.RETRY.ta, RiderStrings.get(Lang.TA, S.RETRY))
    }

    @Test
    fun langToggles() {
        assertEquals(Lang.TA, Lang.EN.toggled())
        assertEquals(Lang.EN, Lang.TA.toggled())
    }

    @Test
    fun quickChatKeysAreNonBlankInBothLanguages() {
        QuickChat.entries.forEach {
            assertTrue(RiderStrings.get(Lang.EN, it.key).isNotBlank())
            assertTrue(RiderStrings.get(Lang.TA, it.key).isNotBlank())
        }
    }
}

/** View-model behaviour against a recording in-memory repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class RiderViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()

    private val branch = Branch("b1", "Sandos Perungudi", "Perungudi", 12.96, 80.24, "04412345678")
    private val rider = RiderProfile(
        id = "r1", name = "Karthik", phone = "9876543210", branch = branch,
        managerName = "Meena", managerPhone = "9840012345",
    )

    private lateinit var fake: FakeRiderRepository
    private lateinit var settings: InMemorySettingsRepository
    private lateinit var tracking: MutableList<Pair<TrackingMode, String?>>

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fake = FakeRiderRepository(branch, rider)
        settings = InMemorySettingsRepository()
        tracking = mutableListOf()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newViewModel(): RiderViewModel {
        val tokens = InMemoryTokenStore().apply {
            saveTokens(AuthTokens("access", "refresh"))
            saveRider(rider)
        }
        return RiderViewModel(
            settings = settings,
            repositories = MutableStateFlow<RiderRepository>(fake),
            tokenStore = tokens,
            offlineQueue = OfflineActionQueue(File(tempFolder.root, "queue.json")),
            connectivity = MutableStateFlow(true),
            tracking = TrackingController { mode, id -> tracking += mode to id },
            clock = { 1_765_540_000_000L },
        )
    }

    @Test
    fun testCodeIsShownOnlyWhenTheServerSendsOne() = runTest(testDispatcher) {
        val vm = newViewModel()
        fake.devOtp = "042137"
        vm.dispatch(RiderAction.RequestOtp("9000000001"))
        runCurrent()
        assertTrue(vm.state.value.auth.otpSent)
        assertEquals("042137", vm.state.value.auth.devOtp)

        vm.dispatch(RiderAction.EditPhone)
        runCurrent()
        assertNull(vm.state.value.auth.devOtp)

        fake.devOtp = null
        vm.dispatch(RiderAction.RequestOtp("9000000001"))
        runCurrent()
        assertTrue(vm.state.value.auth.otpSent)
        assertNull(vm.state.value.auth.devOtp)
    }

    @Test
    fun otpReplyParsesWithAndWithoutTheTestCode() {
        fun parse(body: String) = RiderJson.decodeFromString(OtpRequestResponse.serializer(), body).devOtp
        assertEquals("042137", parse("""{"message":"on its way","expiresInSeconds":300,"devOtp":"042137"}"""))
        assertNull(parse("""{"message":"on its way","expiresInSeconds":300}"""))
    }

    @Test
    fun settingsLoadIntoState() = runTest(testDispatcher) {
        val vm = newViewModel()
        runCurrent()
        assertTrue(vm.state.value.settingsLoaded)
        assertEquals(Lang.EN, vm.state.value.lang)
    }

    @Test
    fun toggleLanguagePersistsTamil() = runTest(testDispatcher) {
        val vm = newViewModel()
        runCurrent()
        vm.dispatch(RiderAction.ToggleLanguage)
        runCurrent()
        assertEquals(Lang.TA, settings.settings.first().lang)
        assertEquals(Lang.TA, vm.state.value.lang)
    }

    @Test
    fun startsLoggedInAndLoadsEarnings() = runTest(testDispatcher) {
        val vm = newViewModel()
        runCurrent()
        assertTrue(vm.state.value.isLoggedIn)
        assertNotNull(vm.state.value.rider)
        assertEquals(5, vm.state.value.earnings?.todayTrips)
    }

    @Test
    fun dutyToggleDrivesRepositoryAndTracking() = runTest(testDispatcher) {
        val vm = newViewModel()
        runCurrent()
        vm.dispatch(RiderAction.ToggleDuty)
        runCurrent()
        assertEquals(listOf(true to "b1"), fake.dutyCalls)
        assertEquals(DutyStatus.ONLINE, vm.state.value.duty)
        assertEquals(TrackingMode.IDLE_ONLINE, tracking.last().first)

        vm.dispatch(RiderAction.ToggleDuty)
        runCurrent()
        assertEquals(DutyStatus.OFFLINE, vm.state.value.duty)
        assertEquals(TrackingMode.OFF, tracking.last().first)
    }

    @Test
    fun acceptingOfferStartsActiveDeliveryAndBlocksGoingOffline() = runTest(testDispatcher) {
        val order = sampleOrder()
        fake.offers += DispatchOffer("offer-1", order)
        val vm = newViewModel()
        runCurrent()
        goOnlineAndAccept(vm)

        assertEquals(order.id, vm.state.value.activeOrder?.id)
        assertNotNull(vm.state.value.delivery)
        assertEquals(TrackingMode.ACTIVE_DELIVERY, tracking.last().first)
        assertEquals(order.id, tracking.last().second)

        vm.dispatch(RiderAction.ToggleDuty)
        runCurrent()
        assertEquals(DutyStatus.ONLINE, vm.state.value.duty)
        assertEquals(1, fake.dutyCalls.size)
    }

    @Test
    fun fullDeliveryRecordsEarnings() = runTest(testDispatcher) {
        val order = sampleOrder()
        fake.offers += DispatchOffer("offer-1", order)
        val vm = newViewModel()
        runCurrent()
        goOnlineAndAccept(vm)
        val tripsBefore = vm.state.value.earnings?.todayTrips ?: 0

        vm.dispatch(RiderAction.ReachedKitchen)
        order.items.forEach { vm.dispatch(RiderAction.ToggleBagItem(it.id)) }
        vm.dispatch(RiderAction.ConfirmBag)
        vm.dispatch(RiderAction.ConfirmPickup)
        vm.dispatch(RiderAction.ConfirmArrived)
        vm.dispatch(RiderAction.EnterPin("4829"))
        vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.COD_CASH))
        vm.dispatch(RiderAction.CompleteDelivery)
        runCurrent()

        assertNull(vm.state.value.deliveryError)
        assertNull(vm.state.value.activeOrder)
        assertEquals(tripsBefore + 1, vm.state.value.earnings?.todayTrips)
        assertEquals(order.payout, vm.state.value.lastDeliveredPayout)
        assertEquals(TrackingMode.IDLE_ONLINE, tracking.last().first)
    }

    @Test
    fun serverPinRejectionShowsExactErrorUnlocksKeypadAndAllowsRetry() = runTest(testDispatcher) {
        val order = sampleOrder().copy(codAmount = 351, orderTotal = 351, deliveryPinSha256 = null)
        fake.offers += DispatchOffer("offer-1", order)
        val vm = newViewModel()
        runCurrent()
        goOnlineAndAccept(vm)

        vm.dispatch(RiderAction.ReachedKitchen)
        order.items.forEach { vm.dispatch(RiderAction.ToggleBagItem(it.id)) }
        vm.dispatch(RiderAction.ConfirmBag)
        vm.dispatch(RiderAction.ConfirmPickup)
        vm.dispatch(RiderAction.ConfirmArrived)
        runCurrent()

        vm.dispatch(RiderAction.OpenPinSheet)
        vm.dispatch(RiderAction.SelectPayment(PaymentCollectedMode.COD_UPI))
        vm.dispatch(RiderAction.EnterPin("9999"))
        assertFalse(vm.state.value.delivery!!.pinVerifiedByBackend)

        vm.dispatch(RiderAction.ClearPin)
        assertNull(vm.state.value.delivery!!.enteredPin)
        assertFalse(vm.state.value.delivery!!.pinVerified)

        vm.dispatch(RiderAction.EnterPin("1111"))
        fake.failDeliver = RiderError.Http(400, "Incorrect delivery PIN")
        vm.dispatch(RiderAction.CompleteDelivery)
        runCurrent()

        val rejectedState = vm.state.value
        assertTrue(rejectedState.showPinSheet)
        assertEquals("Incorrect delivery PIN", rejectedState.pinSubmitError)
        assertEquals(1, rejectedState.pinErrorSeq)
        assertNull(rejectedState.delivery!!.enteredPin)
        assertFalse(rejectedState.delivery!!.pinVerified)
        assertFalse(rejectedState.delivery!!.pinVerifiedByBackend)

        fake.failDeliver = null
        vm.dispatch(RiderAction.EnterPin("4829"))
        assertNull(vm.state.value.pinSubmitError)
        vm.dispatch(RiderAction.CompleteDelivery)
        runCurrent()

        assertTrue(order.id in fake.delivered)
        assertEquals(351, fake.lastDeliverRequest?.collectedAmount)
        assertFalse(vm.state.value.showPinSheet)
        assertEquals(351, vm.state.value.cashShift?.upiCollected)
    }

    @Test
    fun codAmountSyncsFromOfferToCompletionAndPrepaidSwitchHidesCod() = runTest(testDispatcher) {
        val order = sampleOrder().copy(codAmount = 351, orderTotal = 351, deliveryPinSha256 = null)
        fake.offers += DispatchOffer("offer-1", order)
        fake.omitCodOnArrived = true
        val vm = newViewModel()
        runCurrent()
        goOnlineAndAccept(vm)

        vm.dispatch(RiderAction.ReachedKitchen)
        order.items.forEach { vm.dispatch(RiderAction.ToggleBagItem(it.id)) }
        vm.dispatch(RiderAction.ConfirmBag)
        vm.dispatch(RiderAction.ConfirmPickup)
        vm.dispatch(RiderAction.ConfirmArrived)
        runCurrent()

        val dueAfterArrived = DeliveryStateMachine.resolvedCodDue(vm.state.value.activeOrder!!, vm.state.value.delivery)
        assertEquals(351, dueAfterArrived)
        val qrUri = UpiPayment.buildUri("sandos.thoraipakkam@okicici", "Sandos Thoraipakkam", dueAfterArrived, order.orderNumber)
        assertTrue(qrUri.contains("am=351.00"))

        val paidServerCopy = vm.state.value.activeOrder!!.copy(
            paymentMode = PaymentMode.PREPAID,
            codAmount = 0,
            amountDue = 0,
        )
        fake.eventFlow.emit(RiderEvent.OrderUpdated(paidServerCopy))
        runCurrent()

        assertFalse(vm.state.value.activeOrder!!.hasCodDue)
        assertEquals(PaymentMode.PREPAID, vm.state.value.delivery!!.paymentMode)
        assertEquals(0, DeliveryStateMachine.resolvedCodDue(vm.state.value.activeOrder!!, vm.state.value.delivery))

        vm.dispatch(RiderAction.OpenPinSheet)
        vm.dispatch(RiderAction.EnterPin("4829"))
        vm.dispatch(RiderAction.CompleteDelivery)
        runCurrent()

        assertEquals(PaymentCollectedMode.PREPAID, fake.lastDeliverRequest?.paymentCollectedMode)
        assertEquals(0, fake.lastDeliverRequest?.collectedAmount)
    }

    private fun goOnlineAndAccept(vm: RiderViewModel) {
        vm.dispatch(RiderAction.ToggleDuty)
        vm.dispatch(RiderAction.Refresh)
        testDispatcher.scheduler.runCurrent()
        vm.dispatch(RiderAction.AcceptOffer("offer-1"))
        testDispatcher.scheduler.runCurrent()
    }

    private fun sampleOrder(): RiderOrder {
        val id = "order-1"
        return RiderOrder(
            id = id,
            orderNumber = "SD-1001",
            branch = branch,
            customer = Customer("Anitha", "9000000001"),
            drop = DropAddress("12 OMR Road", area = "Thoraipakkam", lat = 12.94, lng = 80.23),
            items = listOf(OrderItem("i1", "Chicken Biryani", 2), OrderItem("i2", "Raita")),
            paymentMode = PaymentMode.COD,
            codAmount = 420,
            orderTotal = 420,
            distanceKm = 3.2,
            payout = 72,
            contactlessAllowed = true,
            deliveryPinSha256 = DeliveryPinHash.hash(id, "4829"),
        )
    }
}

/** Recording repository that returns canned successes unless a failure is configured. */
private class FakeRiderRepository(
    private val branch: Branch,
    private val rider: RiderProfile,
) : RiderRepository {
    override val isDemo = false
    val eventFlow = MutableSharedFlow<RiderEvent>()
    override val events: Flow<RiderEvent> = eventFlow

    val offers = mutableListOf<DispatchOffer>()
    val dutyCalls = mutableListOf<Pair<Boolean, String>>()
    val delivered = mutableListOf<String>()
    var devOtp: String? = null
    var failDuty: RiderError? = null
    var failDeliver: RiderError? = null
    var omitCodOnArrived: Boolean = false
    var lastDeliverRequest: DeliverRequest? = null
    private val orders = mutableMapOf<String, RiderOrder>()

    private fun <T> ok(value: T): RiderResult<T> = RiderResult.Success(value)

    override suspend fun requestOtp(phone: String) = ok(OtpRequestResponse(devOtp))
    override suspend fun verifyOtp(phone: String, otp: String) = ok(LoginResponse(AuthTokens("access", "refresh"), rider))
    override suspend fun staffLogin(staffCode: String, pin: String) = ok(LoginResponse(AuthTokens("access", "refresh"), rider))
    override suspend fun profile() = ok(rider)

    override suspend fun setDuty(online: Boolean, branchId: String): RiderResult<DutyState> {
        dutyCalls += online to branchId
        failDuty?.let { return RiderResult.Failure(it) }
        return ok(DutyState(if (online) DutyStatus.ONLINE else DutyStatus.OFFLINE, branchId, 1L))
    }

    override suspend fun activeOrders(): RiderResult<List<RiderOrder>> = ok(emptyList())
    override suspend fun availableOrders(): RiderResult<List<DispatchOffer>> = ok(offers.toList())

    override suspend fun accept(orderId: String): RiderResult<RiderOrder> {
        val order = offers.first { it.order.id == orderId }.order
        orders[orderId] = order
        offers.removeAll { it.order.id == orderId }
        return ok(order)
    }

    override suspend fun reject(orderId: String, reason: RejectReason) = ok(Unit)

    private fun advance(orderId: String, status: OrderStatus): RiderResult<RiderOrder> {
        val updated = (orders[orderId] ?: error("unknown order $orderId")).copy(status = status)
        orders[orderId] = updated
        return ok(updated)
    }

    override suspend fun pickup(orderId: String, request: PickupRequest) = advance(orderId, OrderStatus.PICKED_UP)
    override suspend fun arrived(orderId: String, request: ArrivedRequest): RiderResult<RiderOrder> {
        val res = advance(orderId, OrderStatus.ARRIVED_AT_DROP)
        if (!omitCodOnArrived) return res
        val o = (res as RiderResult.Success).data.copy(codAmount = 0, orderTotal = 0)
        orders[orderId] = o
        return ok(o)
    }

    override suspend fun deliver(orderId: String, request: DeliverRequest): RiderResult<RiderOrder> {
        lastDeliverRequest = request
        failDeliver?.let { return RiderResult.Failure(it) }
        delivered += orderId
        return advance(orderId, OrderStatus.DELIVERED)
    }

    override suspend fun sendQuickMessage(orderId: String, request: QuickMessageRequest) = ok(Unit)
    override suspend fun sendLocation(ping: LocationPing) = ok(Unit)

    override suspend fun cashShift() = ok(
        CashShift(shiftId = "s1", startedAt = 0L, cashInHand = 0, settlementCode = "TPK-0001"),
    )

    override suspend fun earnings() = ok(
        Earnings(
            todayTrips = 5,
            todayEarnings = 350,
            onTimeStreak = 3,
            todayBreakdown = EarningsBreakdown(basePay = 350),
            week = listOf(DayEarning("Mon", "2026-12-07", 350, 5)),
        ),
    )
}
