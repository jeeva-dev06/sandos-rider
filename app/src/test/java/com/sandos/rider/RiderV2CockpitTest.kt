package com.sandos.rider

import com.sandos.rider.audio.VoiceAnnouncer
import com.sandos.rider.audio.VoiceCue
import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.Branch
import com.sandos.rider.data.api.Customer
import com.sandos.rider.data.api.DayEarning
import com.sandos.rider.data.api.DemoFixturesV11
import com.sandos.rider.data.api.DemoRiderRepository
import com.sandos.rider.data.api.DemoScenario
import com.sandos.rider.data.api.DropAddress
import com.sandos.rider.data.api.Earnings
import com.sandos.rider.data.api.EarningsBreakdown
import com.sandos.rider.data.api.OrderItem
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.data.auth.InMemoryTokenStore
import com.sandos.rider.data.offline.OfflineActionQueue
import com.sandos.rider.data.prefs.AppSettings
import com.sandos.rider.data.prefs.InMemorySettingsRepository
import com.sandos.rider.domain.AutoSunlightResolver
import com.sandos.rider.domain.DailyGoalCalculator
import com.sandos.rider.domain.DenominationCount
import com.sandos.rider.domain.SmartOfferCalculator
import com.sandos.rider.domain.WaitPayCalculator
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.location.RiderLiveNotification
import com.sandos.rider.location.TrackingController
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderViewModel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class RiderV2CockpitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ------------------------------------------------------------ Smart Profit Offer Math

    @Test
    fun smartOfferCalculatesPerKmAndNetAfterFuelForOmrBatch() {
        val offer = DemoFixturesV11.corridorBatchOffer(1_000_000L)
        val metrics = SmartOfferCalculator.analyze(offer, fuelRatePerKm = 2.5)
        assertEquals(133, metrics.guaranteedPayout)
        assertEquals(5.8, metrics.totalDistanceKm, 1e-6)
        assertEquals(23, metrics.payoutPerKm)
        assertEquals(15, metrics.estimatedFuelCost)
        assertEquals(118, metrics.netAfterFuel)
        assertEquals(7, metrics.totalItems)
        assertTrue(metrics.hasFreeOffer)
        assertEquals(415, metrics.totalCodAmount)
        assertTrue(metrics.isBatch)
    }

    @Test
    fun smartOfferHandlesZeroDistanceSafely() {
        val order = RiderOrder(
            id = "o-zero",
            orderNumber = "SND-999",
            branch = Branch("b1", "Sandos", "OMR", 12.94, 80.23),
            customer = Customer("A", "9000000000"),
            drop = DropAddress("1 Rd", area = "OMR", lat = 12.94, lng = 80.23),
            items = listOf(OrderItem("i1", "Burger", 2)),
            paymentMode = PaymentMode.PREPAID,
            codAmount = 0,
            orderTotal = 300,
            distanceKm = 0.0,
            payout = 45,
        )
        val offer = com.sandos.rider.data.api.DispatchOffer("off-1", order)
        val metrics = SmartOfferCalculator.analyze(offer, fuelRatePerKm = 3.0)
        assertEquals(45, metrics.guaranteedPayout)
        assertEquals(45, metrics.payoutPerKm)
        assertEquals(0, metrics.estimatedFuelCost)
        assertEquals(45, metrics.netAfterFuel)
        assertFalse(metrics.hasFreeOffer)
        assertEquals(0, metrics.totalCodAmount)
        assertFalse(metrics.isBatch)
    }

    // ------------------------------------------------------------ Daily Goal & Chart Day Stats

    @Test
    fun dailyGoalComputesRemainingAndTripsLeftAtCurrentPace() {
        val progress = DailyGoalCalculator.computeGoal(currentNet = 390, todayTrips = 6, targetNet = 800)
        assertEquals(800, progress.targetNet)
        assertEquals(390, progress.currentNet)
        assertEquals(410, progress.remainingNet)
        assertEquals(65, progress.avgNetPerTrip)
        assertEquals(7, progress.estimatedTripsLeft)
        assertFalse(progress.reached)
        assertEquals(390f / 800f, progress.fraction, 1e-4f)
    }

    @Test
    fun dailyGoalMarksReachedWhenCurrentNetMeetsOrExceedsTarget() {
        val exact = DailyGoalCalculator.computeGoal(currentNet = 800, todayTrips = 10, targetNet = 800)
        assertTrue(exact.reached)
        assertEquals(0, exact.remainingNet)
        assertEquals(0, exact.estimatedTripsLeft)
        assertEquals(1f, exact.fraction, 1e-4f)

        val over = DailyGoalCalculator.computeGoal(currentNet = 950, todayTrips = 11, targetNet = 800)
        assertTrue(over.reached)
        assertEquals(0, over.remainingNet)
        assertEquals(1f, over.fraction, 1e-4f)
    }

    @Test
    fun chartDayStatsComputesFuelAndNetForTappedDay() {
        val days = listOf(
            DayEarning("Mon", "2026-12-01", 640, 8),
            DayEarning("Tue", "2026-12-02", 800, 10),
        )
        val earnings = Earnings(
            todayTrips = 6,
            todayEarnings = 486,
            onTimeStreak = 6,
            weekBreakdown = EarningsBreakdown(basePay = 900, distancePay = 400, tips = 144),
            week = days,
            kmRiddenWeek = 72.0,
        )
        val monStats = DailyGoalCalculator.dayStats(days[0], earnings, fuelRatePerKm = 2.5)
        assertEquals("Mon", monStats.dayLabel)
        assertEquals(8, monStats.trips)
        assertEquals(640, monStats.gross)
        // 8 trips * (72 / 18 = 4.0 km/trip) = 32 km * 2.5 = 80 fuel -> 560 net
        assertEquals(80, monStats.estFuel)
        assertEquals(560, monStats.net)
        assertTrue(monStats.tips > 0)
    }

    // ------------------------------------------------------------ Cash Vault Denomination Counter

    @Test
    fun denominationCounterTracksNotesAndDelta() {
        var count = DenominationCount()
            .increment(500, by = 1)
            .increment(200, by = 2)
            .increment(100, by = 1)
            .increment(50, by = 1)
            .increment(1, by = 25)
        assertEquals(1075, count.total)
        assertEquals(5, count.noteCount)
        assertEquals(50, count.delta(expectedCash = 1025))

        count = count.decrement(50).decrement(1, by = 5)
        assertEquals(1020, count.total)
        assertEquals(-5, count.delta(expectedCash = 1025))
    }

    @Test
    fun denominationSuggestForAmountMatchesExactCash() {
        val suggested = DenominationCount.suggestForAmount(1875)
        assertEquals(1875, suggested.total)
        assertEquals(3, suggested.notes500)
        assertEquals(1, suggested.notes200)
        assertEquals(1, suggested.notes100)
        assertEquals(1, suggested.notes50)
        assertEquals(25, suggested.coins)
        assertEquals(0, suggested.delta(1875))
    }

    // ------------------------------------------------------------ Auto Sunlight & Live Notification

    @Test
    fun autoSunlightSelectsDaylightDuringChennaiNoonAndMidnightAtNight() {
        assertTrue(AutoSunlightResolver.isDaylightWindow(9, 0))
        assertTrue(AutoSunlightResolver.isDaylightWindow(14, 0))
        assertTrue(AutoSunlightResolver.isDaylightWindow(17, 30))
        assertFalse(AutoSunlightResolver.isDaylightWindow(17, 31))
        assertFalse(AutoSunlightResolver.isDaylightWindow(22, 0))

        assertFalse(AutoSunlightResolver.effectiveDarkMode(darkModeSetting = true, autoSunlight = true, hourOfDay = 14, minute = 0))
        assertTrue(AutoSunlightResolver.effectiveDarkMode(darkModeSetting = false, autoSunlight = true, hourOfDay = 21, minute = 0))
        assertTrue(AutoSunlightResolver.effectiveDarkMode(darkModeSetting = true, autoSunlight = false, hourOfDay = 14, minute = 0))
    }

    @Test
    fun liveDeliveryNotificationFormatsBagColorDistanceCodAndWaitPay() {
        val now = 1_000_000L
        val order = DemoFixturesV11.batchOrderOrange(now).copy(
            status = OrderStatus.AT_KITCHEN,
            arrivedAtKitchenAt = now - DemoFixturesV11.DEMO_COUNTER_WAIT_MS,
        )
        val wait = WaitPayCalculator.compute(order.arrivedAtKitchenAt, null, now)
        val spec = RiderLiveNotification.buildSpec(order, BagColorTag.ORANGE, wait, Lang.EN)
        assertTrue(spec.title.contains("#1042 ORANGE"))
        assertTrue(spec.title.contains("2.4 km"))
        assertTrue(spec.title.contains("COD ₹415"))
        assertTrue(spec.body.contains("8:15"))
        assertTrue(spec.body.contains("+₹4"))

        val teal = DemoFixturesV11.batchOrderTeal(now).copy(status = OrderStatus.ARRIVED_AT_DROP)
        val specTeal = RiderLiveNotification.buildSpec(teal, BagColorTag.TEAL, null, Lang.EN)
        assertTrue(specTeal.title.contains("#1043 TEAL"))
        assertTrue(specTeal.title.contains("PREPAID"))
    }

    // ------------------------------------------------------------ ViewModel v2.0 Actions & Bilingual Parity

    @Test
    fun viewModelHandlesV2GoalChartSelectionThemeAndVoiceTest() = runTest {
        val repo = DemoRiderRepository(backgroundScope, scenario = DemoScenario.CORRIDOR_BATCH)
        val settings = InMemorySettingsRepository(AppSettings())
        val spoken = mutableListOf<Pair<VoiceCue, Lang>>()
        val vm = RiderViewModel(
            settings = settings,
            repositories = MutableStateFlow(repo),
            tokenStore = InMemoryTokenStore(),
            offlineQueue = OfflineActionQueue(File(tempFolder.root, "q.json")),
            connectivity = MutableStateFlow(true),
            tracking = TrackingController { _, _ -> },
            voice = object : VoiceAnnouncer {
                override fun announce(cue: VoiceCue, lang: Lang, amount: Int?, extra: String?) {
                    spoken += cue to lang
                }
            },
        )
        runCurrent()

        vm.dispatch(RiderAction.SetDailyGoal(1200))
        vm.dispatch(RiderAction.SelectEarningsDay(3))
        vm.dispatch(RiderAction.SetKeepScreenOn(false))
        vm.dispatch(RiderAction.SetAutoSunlight(true))
        vm.dispatch(RiderAction.TestVoiceCue)
        runCurrent()

        assertEquals(1200, vm.state.value.dailyGoalNet)
        assertEquals(3, vm.state.value.selectedChartDayIndex)
        assertFalse(vm.state.value.keepScreenOnActive)
        assertTrue(vm.state.value.autoSunlightMode)
        assertEquals(1, spoken.size)
        assertEquals(VoiceCue.NEW_OFFER, spoken.first().first)

        // Manual dark mode toggle disables auto-sunlight so explicit choice wins.
        vm.dispatch(RiderAction.SetDarkMode(false))
        runCurrent()
        assertFalse(vm.state.value.autoSunlightMode)
        assertFalse(vm.state.value.darkMode)
    }

    @Test
    fun allV2StringKeysHaveNaturalTamilAndMatchingPlaceholders() {
        val specifier = Regex("%[sd]")
        val v2Keys = S.entries.filter { it.name.startsWith("LOGIN_") || it.name.startsWith("HOME_") || it.name.startsWith("OFFER_") || it.name.startsWith("ACTIVE_") || it.name.startsWith("CASH_") || it.name.startsWith("EARNINGS_") || it.name.startsWith("PROFILE_") }
        assertTrue(v2Keys.size >= 30)
        v2Keys.forEach { key ->
            assertTrue("EN blank: ${key.name}", key.en.isNotBlank())
            assertTrue("TA blank: ${key.name}", key.ta.isNotBlank())
            val enSpecs = specifier.findAll(key.en).map { it.value }.toList()
            val taSpecs = specifier.findAll(key.ta).map { it.value }.toList()
            assertEquals("Placeholder mismatch in ${key.name}", enSpecs, taSpecs)
            val args = enSpecs.map { if (it == "%d") 1 else "A" }.toTypedArray()
            assertTrue("Formatted EN failed: ${key.name}", RiderStrings.get(Lang.EN, key, *args).isNotBlank())
            assertTrue("Formatted TA failed: ${key.name}", RiderStrings.get(Lang.TA, key, *args).isNotBlank())
        }
    }
}
