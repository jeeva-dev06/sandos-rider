package com.sandos.rider.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sandos.rider.audio.VoiceAnnouncer
import com.sandos.rider.audio.VoiceCue
import com.sandos.rider.data.api.ArrivedRequest
import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.BatchedOrderSlot
import com.sandos.rider.data.api.BreakReason
import com.sandos.rider.data.api.BreakRequest
import com.sandos.rider.data.api.BreakdownReason
import com.sandos.rider.data.api.BreakdownRelayRequest
import com.sandos.rider.data.api.EscalationReason
import com.sandos.rider.data.api.EscalationState
import com.sandos.rider.data.api.GateNoteSubmit
import com.sandos.rider.data.api.GateTag
import com.sandos.rider.data.api.HeadingHomeRequest
import com.sandos.rider.data.api.KitchenArrivalRequest
import com.sandos.rider.data.api.KitchenStatus
import com.sandos.rider.data.api.ManagerEscalationRequest
import com.sandos.rider.data.api.ShiftControlsState
import com.sandos.rider.data.api.SosAlertRequest
import com.sandos.rider.data.api.UnreachableResolution
import com.sandos.rider.data.api.CashShift
import com.sandos.rider.data.api.CodLedgerEntry
import com.sandos.rider.data.api.DeliverRequest
import com.sandos.rider.data.api.DispatchOffer
import com.sandos.rider.data.api.DutyStatus
import com.sandos.rider.data.api.Earnings
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.LoginResponse
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.PaymentsConfig
import com.sandos.rider.data.api.PickupRequest
import com.sandos.rider.data.api.QuickMessageRequest
import com.sandos.rider.data.api.RejectReason
import com.sandos.rider.data.api.RiderError
import com.sandos.rider.data.api.RiderEvent
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.data.api.RiderRepository
import com.sandos.rider.data.api.RiderResult
import com.sandos.rider.data.api.TripRecord
import com.sandos.rider.data.auth.TokenStore
import com.sandos.rider.data.offline.OfflineActionQueue
import com.sandos.rider.data.offline.QueuedAction
import com.sandos.rider.data.offline.QueuedActionType
import com.sandos.rider.data.prefs.AppSettings
import com.sandos.rider.data.prefs.SettingsRepository
import com.sandos.rider.domain.AutoSunlightResolver
import com.sandos.rider.domain.BatchError
import com.sandos.rider.domain.BatchOrderCoordinator
import com.sandos.rider.domain.BatchResult
import com.sandos.rider.domain.BatchState
import com.sandos.rider.domain.CodVaultCalculator
import com.sandos.rider.domain.DoorstepUpiFlow
import com.sandos.rider.domain.DoorstepUpiPhase
import com.sandos.rider.domain.DoorstepUpiState
import com.sandos.rider.domain.UpiPayment
import com.sandos.rider.PlatformClock
import com.sandos.rider.PlatformConfig
import com.sandos.rider.domain.DailyGoalCalculator
import com.sandos.rider.domain.DeliveryCommand
import com.sandos.rider.domain.DeliveryContext
import com.sandos.rider.domain.DeliveryError
import com.sandos.rider.domain.ColdStartPolicy
import com.sandos.rider.domain.DeliveryStateMachine
import com.sandos.rider.domain.ServerWakeUp
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.domain.OrderKind
import com.sandos.rider.domain.RoadRoute
import com.sandos.rider.domain.SimLegKind
import com.sandos.rider.domain.SimulatorLegPlanner
import com.sandos.rider.domain.NetProfitCalculator
import com.sandos.rider.domain.RelayCommand
import com.sandos.rider.domain.RelayError
import com.sandos.rider.domain.RelayHandoverEngine
import com.sandos.rider.domain.RelayTransition
import com.sandos.rider.domain.ShiftControlsReducer
import com.sandos.rider.domain.ShiftError
import com.sandos.rider.domain.ShiftResult
import com.sandos.rider.domain.Transition
import com.sandos.rider.domain.UnreachableCommand
import com.sandos.rider.domain.UnreachableError
import com.sandos.rider.domain.UnreachableProtocolStateMachine
import com.sandos.rider.domain.UnreachableResult
import com.sandos.rider.domain.WaitPayCalculator
import com.sandos.rider.i18n.QuickChat
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.location.AdaptiveLocationPolicy
import com.sandos.rider.location.DevRouteSimulatorController
import com.sandos.rider.location.TrackingController
import com.sandos.rider.location.TrackingMode
import com.sandos.rider.pdf.StatementExporter
import com.sandos.rider.util.Format
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Integration hub of the rider app: owns [RiderUiState], talks to the active [RiderRepository],
 * drives the delivery state machine, the offline action queue, the COD vault and location tracking.
 *
 * Every state change goes through a single [MutableStateFlow]; all work runs in [viewModelScope].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RiderViewModel(
    private val settings: SettingsRepository,
    private val repositories: StateFlow<RiderRepository>,
    private val tokenStore: TokenStore,
    private val offlineQueue: OfflineActionQueue,
    private val connectivity: StateFlow<Boolean>,
    private val tracking: TrackingController,
    private val clock: () -> Long = { PlatformClock.nowMillis() },
    private val locationProvider: suspend () -> GeoPoint? = { null },
    private val voice: VoiceAnnouncer = VoiceAnnouncer.None,
    private val statementExporter: StatementExporter? = null,
    private val locationUpdates: Flow<GeoPoint?> = emptyFlow(),
    /** Road route source for the dev route simulator; null = backend Google route -> OSRM -> direct. */
    simulatorRouteFetcher: (suspend (GeoPoint, GeoPoint) -> RoadRoute)? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(RiderUiState())
    val state: StateFlow<RiderUiState> = _state.asStateFlow()

    private val repo: RiderRepository get() = repositories.value

    private var messageCounter = 0L

    /** Cold-start handling for a sleeping backend host (startup, login, going online). */
    private val wakeUp = ServerWakeUp(clock)
    private var offerTicker: Job? = null
    private var sessionChecked = false
    private var loggingOut = false
    private var clockTicker: Job? = null
    private var doorstepPollJob: Job? = null
    private var doorstepVisible: Boolean = false
    private var paymentsConfigCache: PaymentsConfig? = null
    private var gateNotesKey: String? = null
    private var resyncJob: Job? = null

    /**
     * Dev Route Simulator: drives a simulated rider along the real road route and pushes each position
     * through [RiderRepository.sendLocation], exactly like the GPS service does for a real ride.
     */
    private val simulator: DevRouteSimulatorController = run {
        val broadcaster: suspend (com.sandos.rider.data.api.LocationPing) -> Unit = { ping -> repo.sendLocation(ping) }
        if (simulatorRouteFetcher != null) {
            DevRouteSimulatorController(viewModelScope, clock, broadcaster, simulatorRouteFetcher)
        } else {
            DevRouteSimulatorController(viewModelScope, clock, broadcaster)
        }
    }
    private var simWatchKey: SimWatchKey? = null

    private data class SimWatchKey(val enabled: Boolean, val orderId: String?, val leg: SimLegKind?)

    init {
        viewModelScope.launch {
            var previousDemo: Boolean? = null
            settings.settings.collect { s ->
                _state.update {
                    it.copy(
                        settingsLoaded = true,
                        lang = s.lang,
                        darkMode = AutoSunlightResolver.effectiveDarkMode(s.darkMode, s.autoSunlightMode),
                        autoSunlightMode = s.autoSunlightMode,
                        keepScreenOnActive = s.keepScreenOnActive,
                        devRouteSimulator = s.devRouteSimulator,
                        dailyGoalNet = s.dailyGoalNet,
                        demoMode = s.demoMode,
                        serverUrl = s.serverUrl,
                        shift = ShiftControlsReducer.fromSettings(s, it.shift),
                        fuelRatePerKm = s.fuelRatePerKm,
                        screenLocked = it.screenLocked && s.rainGloveMode,
                    )
                }
                if (!sessionChecked) {
                    sessionChecked = true
                    restoreSession(s)
                } else if (previousDemo != null && previousDemo != s.demoMode &&
                    _state.value.isLoggedIn && tokenStore.isDemoSession() != s.demoMode
                ) {
                    // Never mix a demo session with the live backend (or vice versa).
                    viewModelScope.launch { logout() }
                }
                previousDemo = s.demoMode
            }
        }
        viewModelScope.launch {
            var wasOnline = connectivity.value
            connectivity.collect { online ->
                _state.update { it.copy(networkOnline = online) }
                if (online && !wasOnline) resyncAfterReconnect()
                wasOnline = online
            }
        }
        viewModelScope.launch {
            // Net take-home follows the earnings and the rider's own fuel rate.
            _state.map { it.earnings to it.fuelRatePerKm }.distinctUntilChanged().collect { (earnings, rate) ->
                _state.update {
                    it.copy(
                        netProfitToday = earnings?.let { e -> NetProfitCalculator.today(e, rate) },
                        netProfitWeek = earnings?.let { e -> NetProfitCalculator.week(e, rate) },
                    )
                }
            }
        }
        viewModelScope.launch {
            offlineQueue.pending.collect { list -> _state.update { it.copy(pendingSyncCount = list.size) } }
        }
        viewModelScope.launch {
            repositories
                .flatMapLatest { r -> r.events.catch { } }
                .catch { }
                .collect { event -> if (_state.value.isLoggedIn) handleEvent(event) }
        }
        viewModelScope.launch {
            locationUpdates
                .catch { }
                .collect { pt ->
                    // A running dev simulation owns the rider position until it is stopped.
                    if (pt != null && MapGeoMath.isValidPoint(pt) && !simulator.isSimulating) {
                        _state.update { it.copy(riderLocation = pt) }
                    }
                }
        }
        viewModelScope.launch {
            simulator.state.collect { sim ->
                _state.update {
                    it.copy(
                        simulator = sim,
                        riderLocation = if (sim.active) sim.pose?.point ?: it.riderLocation else it.riderLocation,
                    )
                }
            }
        }
        viewModelScope.launch {
            // Auto-stop on toggle OFF, logout, completion / cancel; re-arm from the kitchen when a simulated
            // pickup becomes en route.
            _state
                .map { st ->
                    SimWatchKey(
                        enabled = st.isLoggedIn && st.devRouteSimulator,
                        orderId = st.activeOrder?.id,
                        leg = SimulatorLegPlanner.legFor(st.delivery?.status ?: st.activeOrder?.status),
                    )
                }
                .distinctUntilChanged()
                .collect { key -> onSimulatorContext(key) }
        }
    }

    // ------------------------------------------------------------------ dispatch

    fun dispatch(action: RiderAction) {
        when (action) {
            // settings
            RiderAction.ToggleLanguage -> updateSettings { it.copy(lang = it.lang.toggled()) }
            is RiderAction.SetDarkMode -> updateSettings { it.copy(darkMode = action.dark, autoSunlightMode = false) }
            is RiderAction.SetDemoMode -> updateSettings { it.copy(demoMode = action.enabled) }
            is RiderAction.SetServerUrl -> updateSettings { it.copy(serverUrl = action.url.trim()) }

            // auth
            is RiderAction.RequestOtp -> requestOtp(action.phone)
            is RiderAction.VerifyOtp -> login { r -> r.verifyOtp(action.phone, action.otp) }
            is RiderAction.StaffLogin -> login { r -> r.staffLogin(action.staffCode, action.pin) }
            RiderAction.EditPhone -> _state.update { it.copy(auth = it.auth.copy(otpSent = false, devOtp = null, error = null, loading = false)) }
            RiderAction.StartDemo -> startDemo()
            RiderAction.Logout -> viewModelScope.launch { logout() }

            // duty & dispatch
            RiderAction.ToggleDuty -> toggleDuty()
            is RiderAction.AcceptOffer -> acceptOffer(action.offerId)
            is RiderAction.DeclineOffer -> declineOffer(action.offerId, action.reason)
            RiderAction.Refresh -> if (_state.value.isLoggedIn) viewModelScope.launch {
                primeRiderLocation()
                refreshAll(userInitiated = true)
            }
            RiderAction.RefreshLocation -> viewModelScope.launch { primeRiderLocation() }
            is RiderAction.SetDevRouteSimulator -> updateSettings { it.copy(devRouteSimulator = action.enabled) }
            RiderAction.SimulatorPlayPause -> simulatorPlayPause()
            RiderAction.SimulatorCycleSpeed -> if (_state.value.devRouteSimulator) simulator.cycleSpeed()
            RiderAction.SimulatorReset -> simulatorReset()

            // delivery lifecycle
            RiderAction.ReachedKitchen -> reachKitchen()
            is RiderAction.ToggleBagItem -> applyLocal(DeliveryCommand.ToggleItem(action.itemId))
            RiderAction.ConfirmBag -> applyLocal(DeliveryCommand.ConfirmBag)
            RiderAction.ConfirmPickup -> serverStep(DeliveryCommand.PickUp, QueuedActionType.PICKED_UP)
            RiderAction.ConfirmArrived -> serverStep(DeliveryCommand.Arrive, QueuedActionType.ARRIVED)
            RiderAction.OpenPinSheet -> _state.update {
                if (it.delivery?.status == OrderStatus.ARRIVED_AT_DROP) {
                    it.copy(showPinSheet = true, deliveryError = null, pinSubmitError = null)
                } else it
            }
            RiderAction.DismissPinSheet -> {
                _state.update { it.copy(showPinSheet = false, deliveryError = null, pinSubmitError = null) }
                syncDoorstepPolling()
            }
            is RiderAction.EnterPin -> applyLocal(DeliveryCommand.EnterPin(action.pin))
            RiderAction.ClearPin -> applyLocal(DeliveryCommand.ClearPin)
            is RiderAction.AttachProofPhoto -> applyLocal(DeliveryCommand.AttachPhoto(action.uri))
            is RiderAction.SelectPayment -> selectPayment(action.mode)
            RiderAction.CompleteDelivery -> serverStep(DeliveryCommand.Complete, QueuedActionType.DELIVERED)
            is RiderAction.DoorstepUpiVisible -> {
                doorstepVisible = action.visible
                val s = _state.value
                if (action.visible && s.delivery?.collectedMode == PaymentCollectedMode.COD_UPI &&
                    s.doorstepUpi?.orderId != s.activeOrder?.id
                ) {
                    startDoorstepUpi(force = false)
                } else {
                    syncDoorstepPolling()
                }
            }
            RiderAction.RetryDoorstepQr -> startDoorstepUpi(force = true)
            is RiderAction.SendQuickChat -> sendQuickChat(action.chat)

            // cash vault
            is RiderAction.FlipLedgerMode -> flipLedger(action.orderId, action.mode)

            RiderAction.DismissMessage -> _state.update { it.copy(message = null) }
            RiderAction.DismissDeliveredBanner -> _state.update { it.copy(lastDeliveredPayout = null) }

            // v1.1 corridor batch
            is RiderAction.FocusOrder -> focusOrder(action.orderId)
            is RiderAction.VerifyBagColor -> verifyBagColor(action.orderId, action.color)
            is RiderAction.SetNextDrop -> setNextDrop(action.orderId)

            // v1.1 customer unreachable protocol
            RiderAction.StartUnreachable -> startUnreachable()
            RiderAction.LogUnreachableCall -> reduceUnreachable(UnreachableCommand.LogCall(clock()))
            RiderAction.SendUnreachablePing -> sendUnreachablePing()
            is RiderAction.AttachGatePhoto -> attachGatePhoto(action.uri)
            is RiderAction.CloseUnreachable -> closeUnreachable(action.resolution)
            RiderAction.CancelUnreachable -> _state.update { it.copy(unreachable = null) }

            // v1.1 gate notes, help, SOS & relay
            is RiderAction.SaveGateNote -> saveGateNote(action.tags, action.note)
            is RiderAction.SendEscalation -> sendEscalation(action.reason)
            RiderAction.TriggerSos -> triggerSos()
            is RiderAction.RequestRelay -> requestRelay(action.reason)
            is RiderAction.ConfirmRelayHandover -> confirmRelay(action.code)
            RiderAction.CancelRelay -> cancelRelay()
            RiderAction.DismissRelay -> _state.update { if (it.relay?.status == com.sandos.rider.data.api.RelayStatus.RELAY_ASSIGNED) it else it.copy(relay = null) }

            // v1.1 shift controls
            is RiderAction.StartBreak -> startBreak(action.reason)
            RiderAction.EndBreak -> endBreak()
            is RiderAction.SetHeadingHome -> setHeadingHome(action.enabled)
            is RiderAction.SetHomeArea -> setHomeArea(action.name, action.lat, action.lng)
            is RiderAction.SetRainGloveMode -> {
                if (!action.enabled) _state.update { it.copy(screenLocked = false) }
                updateSettings { it.copy(rainGloveMode = action.enabled) }
            }
            is RiderAction.SetVoiceCues -> updateSettings { it.copy(voiceCues = action.enabled) }
            is RiderAction.SetScreenLocked -> _state.update { it.copy(screenLocked = action.locked && it.shift.rainGloveModeEnabled) }

            // v1.1 earnings
            is RiderAction.SetFuelRate -> setFuelRate(action.ratePerKm)
            RiderAction.ExportMonthlyStatement -> exportStatement()
            RiderAction.StatementHandled -> _state.update { it.copy(statementExport = StatementExport.Idle) }

            // v2.0 cockpit & intelligence
            is RiderAction.SetDailyGoal -> updateSettings {
                it.copy(dailyGoalNet = action.targetNet.coerceIn(DailyGoalCalculator.MIN_DAILY_GOAL, DailyGoalCalculator.MAX_DAILY_GOAL))
            }
            is RiderAction.SetAutoSunlight -> updateSettings { it.copy(autoSunlightMode = action.enabled) }
            is RiderAction.SetKeepScreenOn -> updateSettings { it.copy(keepScreenOnActive = action.enabled) }
            is RiderAction.SelectEarningsDay -> _state.update { it.copy(selectedChartDayIndex = action.index) }
            RiderAction.TestVoiceCue -> {
                voice.announce(VoiceCue.NEW_OFFER, _state.value.lang, 133, "0.6 km")
                toast(S.PROFILE_VOICE_TEST_MSG)
            }
        }
    }

    // ------------------------------------------------------------------ settings

    private fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settings.update(transform) }
    }

    // ------------------------------------------------------------------ dev route simulator

    /** Plan for the focused order's current stage, or null when there is nothing to drive. */
    private suspend fun simulatorPlan(): com.sandos.rider.domain.SimLegPlan? {
        val s = _state.value
        val order = s.activeOrder ?: return null
        val leg = SimulatorLegPlanner.legFor(s.delivery?.status ?: order.status) ?: return null
        val gps = if (leg == SimLegKind.TO_KITCHEN) {
            (if (simulator.isSimulating) s.simulator.pose?.point else null) ?: realLocation() ?: s.riderLocation
        } else {
            null
        }
        return SimulatorLegPlanner.plan(
            kind = leg,
            gps = gps,
            kitchen = GeoPoint(order.branch.lat, order.branch.lng),
            drop = GeoPoint(order.drop.lat, order.drop.lng),
        )
    }

    private fun simulatorPlayPause() {
        val s = _state.value
        if (!s.devRouteSimulator || !s.isLoggedIn || s.activeOrder == null) return
        val sim = s.simulator
        val leg = SimulatorLegPlanner.legFor(s.delivery?.status ?: s.activeOrder.status)
        if (sim.active && sim.leg != null && sim.leg == leg && sim.orderId == s.activeOrder.id && !sim.arrived) {
            simulator.togglePlay()
            return
        }
        viewModelScope.launch {
            val plan = simulatorPlan() ?: return@launch
            simulator.start(plan, _state.value.activeOrder?.id, autoPlay = true)
        }
    }

    private fun simulatorReset() {
        val s = _state.value
        if (!s.devRouteSimulator || !s.isLoggedIn || s.activeOrder == null) return
        val sim = s.simulator
        val leg = SimulatorLegPlanner.legFor(s.delivery?.status ?: s.activeOrder.status) ?: return
        if (sim.active && sim.leg == leg && sim.orderId == s.activeOrder.id && sim.path.size >= 2 && !sim.loading) {
            simulator.rewindAndPlay()
            return
        }
        viewModelScope.launch {
            val plan = simulatorPlan() ?: return@launch
            simulator.start(plan, _state.value.activeOrder?.id, autoPlay = true)
        }
    }

    private fun onSimulatorContext(key: SimWatchKey) {
        val previous = simWatchKey
        simWatchKey = key
        if (!key.enabled || key.orderId == null) {
            stopSimulator()
            return
        }
        if (previous != null && previous.orderId != key.orderId) {
            stopSimulator()
            return
        }
        if (previous == null || previous.leg == key.leg) return
        when {
            // Pickup confirmed during a simulated ride: show the kitchen -> drop road straight away.
            key.leg == SimLegKind.TO_DROP && simulator.isSimulating -> viewModelScope.launch {
                val plan = simulatorPlan() ?: return@launch
                simulator.start(plan, key.orderId, autoPlay = false)
            }
            simulator.isSimulating -> simulator.parkHere()
        }
    }

    private fun stopSimulator() {
        if (!simulator.isSimulating && !_state.value.simulator.active) return
        simulator.stop()
        viewModelScope.launch { primeRiderLocation() }
    }

    // ------------------------------------------------------------------ session

    private fun restoreSession(s: AppSettings) {
        val rider = tokenStore.rider() ?: return
        val demoSession = tokenStore.isDemoSession()
        if (tokenStore.tokens() == null && !demoSession) return
        if (demoSession != s.demoMode) {
            // Session belongs to the other backend; start clean instead of mixing.
            tokenStore.clear()
            return
        }
        _state.update { it.copy(isLoggedIn = true, rider = rider) }
        viewModelScope.launch {
            primeRiderLocation()
            refreshAll(userInitiated = false, wakeServer = true)
        }
    }

    private fun requestOtp(phone: String) {
        if (_state.value.auth.loading) return
        _state.update { it.copy(auth = it.auth.copy(loading = true, error = null, phone = phone)) }
        viewModelScope.launch {
            val repository = repo
            when (val r = withWakeUp(repository) { repository.requestOtp(phone) }) {
                is RiderResult.Success -> _state.update {
                    it.copy(auth = it.auth.copy(otpSent = true, phone = phone, devOtp = r.data.devOtp, loading = false, error = null))
                }
                is RiderResult.Failure -> _state.update {
                    it.copy(auth = it.auth.copy(loading = false, error = wakeAwareErrorText(r.error)))
                }
            }
        }
    }

    private fun login(call: suspend (RiderRepository) -> RiderResult<LoginResponse>) {
        if (_state.value.auth.loading) return
        _state.update { it.copy(auth = it.auth.copy(loading = true, error = null)) }
        viewModelScope.launch {
            val r = repo
            when (val result = withWakeUp(r) { call(r) }) {
                is RiderResult.Success -> onLoginSuccess(result.data, demo = r.isDemo)
                is RiderResult.Failure -> _state.update {
                    it.copy(auth = it.auth.copy(loading = false, error = wakeAwareErrorText(result.error)))
                }
            }
        }
    }

    private fun startDemo() {
        if (_state.value.auth.loading) return
        _state.update { it.copy(auth = it.auth.copy(loading = true, error = null)) }
        viewModelScope.launch {
            settings.update { it.copy(demoMode = true) }
            val demoRepo = withTimeoutOrNull(DEMO_SWITCH_TIMEOUT_MS) { repositories.first { it.isDemo } }
                ?: repositories.value
            when (val result = demoRepo.staffLogin(DEMO_STAFF_CODE, DEMO_PIN)) {
                is RiderResult.Success -> onLoginSuccess(result.data, demo = true)
                is RiderResult.Failure -> _state.update {
                    it.copy(auth = it.auth.copy(loading = false, error = errorText(result.error)))
                }
            }
        }
    }

    private suspend fun onLoginSuccess(response: LoginResponse, demo: Boolean) {
        tokenStore.saveTokens(response.tokens)
        tokenStore.saveRider(response.rider)
        tokenStore.setDemoSession(demo)
        _state.update { it.copy(isLoggedIn = true, rider = response.rider, auth = AuthUiState()) }
        refreshAll(userInitiated = false)
    }

    private suspend fun logout() {
        if (loggingOut) return
        loggingOut = true
        try {
            val s = _state.value
            val rider = s.rider
            if (s.isLoggedIn && rider != null) {
                try {
                    withTimeoutOrNull(LOGOUT_DUTY_TIMEOUT_MS) { repo.setDuty(false, rider.branch.id) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Best effort only.
                }
            }
            offerTicker?.cancel()
            offerTicker = null
            clockTicker?.cancel()
            clockTicker = null
            gateNotesKey = null
            simulator.stop()
            tracking.apply(TrackingMode.OFF, null)
            tokenStore.clear()
            _state.update {
                RiderUiState(
                    settingsLoaded = it.settingsLoaded,
                    lang = it.lang,
                    darkMode = it.darkMode,
                    demoMode = it.demoMode,
                    serverUrl = it.serverUrl,
                    networkOnline = it.networkOnline,
                    pendingSyncCount = it.pendingSyncCount,
                    message = it.message,
                    shift = ShiftControlsReducer.endBreak(it.shift).state,
                    fuelRatePerKm = it.fuelRatePerKm,
                    devRouteSimulator = it.devRouteSimulator,
                )
            }
        } finally {
            loggingOut = false
        }
    }

    // ------------------------------------------------------------------ refresh

    /** @param wakeServer startup: wait out a cold-starting backend on the first call before the rest. */
    private suspend fun refreshAll(userInitiated: Boolean, wakeServer: Boolean = false) {
        val r = repo
        val errors = listOfNotNull(
            refreshEarnings(r, wakeServer = wakeServer),
            refreshCashShift(r),
            refreshActiveOrders(r),
        )
        if (_state.value.duty == DutyStatus.ONLINE && _state.value.activeOrder == null) loadAvailable(r)
        refreshKitchenPulse(r)
        updateTracking()
        val error = errors.firstOrNull { it == RiderError.Unauthorized } ?: errors.firstOrNull() ?: return
        if (wakeServer && !r.isDemo && ColdStartPolicy.isWakeable(error, connectivity.value)) {
            toast(S.SERVER_WAKE_SLOW, isError = true)
            return
        }
        if (error == RiderError.Unauthorized || userInitiated || error == RiderError.Network) handleFailure(error)
    }

    /** @param keepIfBehind trips count the optimistic local value already reflects; a staler server read is ignored. */
    private suspend fun refreshEarnings(
        r: RiderRepository,
        keepIfBehind: Boolean = false,
        wakeServer: Boolean = false,
    ): RiderError? =
        when (val result = if (wakeServer) withWakeUp(r) { r.earnings() } else r.earnings()) {
            is RiderResult.Success -> {
                _state.update { s ->
                    val local = s.earnings
                    if (keepIfBehind && local != null && result.data.todayTrips < local.todayTrips) s
                    else s.copy(earnings = result.data)
                }
                null
            }
            is RiderResult.Failure -> result.error
        }

    /** @param mustContainOrderId when set, a server shift whose ledger lacks this (locally recorded) order is ignored. */
    private suspend fun refreshCashShift(r: RiderRepository, mustContainOrderId: String? = null): RiderError? =
        when (val result = r.cashShift()) {
            is RiderResult.Success -> {
                val shift = result.data
                _state.update { s ->
                    val localHasIt = mustContainOrderId != null &&
                        s.cashShift?.ledger?.any { it.orderId == mustContainOrderId } == true
                    val serverHasIt = shift.ledger.any { it.orderId == mustContainOrderId }
                    if (localHasIt && !serverHasIt) s
                    else s.copy(cashShift = shift, vault = CodVaultCalculator.summarize(shift.ledger, shift.thresholdAmount))
                }
                null
            }
            is RiderResult.Failure -> result.error
        }

    private suspend fun refreshActiveOrders(r: RiderRepository): RiderError? {
        val localIdBefore = _state.value.activeOrder?.id
        return when (val result = r.activeOrders()) {
            is RiderResult.Success -> {
                val orders = result.data.filter { !it.status.isTerminal }
                if (orders.isNotEmpty()) {
                    val before = carriedStatuses()
                    _state.update { s ->
                        s.withBatch(mergeServerOrders(s.batch, orders)).copy(
                            duty = DutyStatus.ONLINE,
                            onlineSinceMs = s.onlineSinceMs ?: clock(),
                        )
                    }
                    noticeStepBack(before)
                    loadGateNotes()
                    ensureClockTicker()
                } else if (localIdBefore != null) {
                    val localIds = _state.value.batch?.slots?.map { it.order.id } ?: listOf(localIdBefore)
                    val hasPending = offlineQueue.pending.value.any { it.orderId in localIds }
                    if (!hasPending) {
                        _state.update { s ->
                            if (s.activeOrder?.id == localIdBefore) {
                                s.withBatch(null).copy(deliveryError = null, showPinSheet = false)
                            } else s
                        }
                    }
                }
                null
            }
            is RiderResult.Failure -> result.error
        }
    }

    private suspend fun loadAvailable(r: RiderRepository) {
        val result = r.availableOrders()
        if (result is RiderResult.Success) {
            _state.update { s ->
                val incomingId = s.incomingOffer?.offerId
                s.copy(
                    available = result.data
                        .filter { it.offerId != incomingId && s.batch?.slot(it.order.id) == null && it.order.id != s.activeOrder?.id }
                        .filter { offerAllowed(s, it) }
                        .distinctBy { it.offerId },
                )
            }
        }
    }

    // ------------------------------------------------------------------ duty

    private fun toggleDuty() {
        val s = _state.value
        val rider = s.rider ?: return
        if (s.dutyBusy) return
        val goOnline = s.duty != DutyStatus.ONLINE
        if (!goOnline && s.activeOrder != null) {
            toast(S.ERR_ILLEGAL_STEP, isError = true)
            return
        }
        _state.update { it.copy(dutyBusy = true) }
        viewModelScope.launch {
            val r = repo
            // Going online is often the first call of a demo: wait out a cold-starting server instead of failing.
            val call = suspend { r.setDuty(goOnline, rider.branch.id) }
            when (val result = if (goOnline) withWakeUp(r, call) else call()) {
                is RiderResult.Success -> {
                    val duty = result.data.status
                    _state.update {
                        if (duty == DutyStatus.ONLINE) {
                            it.copy(
                                duty = duty,
                                dutyBusy = false,
                                onlineSinceMs = it.onlineSinceMs
                                    ?: result.data.sinceEpochMs.takeIf { since -> since > 0 } ?: clock(),
                            )
                        } else {
                            it.copy(
                                duty = duty,
                                dutyBusy = false,
                                onlineSinceMs = null,
                                incomingOffer = null,
                                offerSecondsLeft = 0,
                                available = emptyList(),
                            )
                        }
                    }
                    if (duty != DutyStatus.ONLINE) {
                        offerTicker?.cancel()
                        offerTicker = null
                    }
                    updateTracking()
                    if (duty == DutyStatus.ONLINE) {
                        primeRiderLocation()
                        loadAvailable(r)
                    }
                }
                is RiderResult.Failure -> {
                    _state.update { it.copy(dutyBusy = false) }
                    if (goOnline && !r.isDemo && ColdStartPolicy.isWakeable(result.error, connectivity.value)) {
                        toast(S.SERVER_WAKE_SLOW, isError = true)
                    } else {
                        handleFailure(result.error)
                    }
                }
            }
        }
    }

    private fun updateTracking() {
        val s = _state.value
        val active = s.activeOrder
        tracking.apply(AdaptiveLocationPolicy.modeFor(s.duty, active?.status), active?.id)
    }

    // ------------------------------------------------------------------ realtime events

    private fun handleEvent(event: RiderEvent) {
        when (event) {
            is RiderEvent.OfferReceived -> onOffer(event.offer)
            is RiderEvent.OfferWithdrawn -> removeOffer(event.offerId)
            is RiderEvent.KitchenUpdate -> onKitchenUpdate(event)
            is RiderEvent.OrderUpdated -> onOrderUpdated(event.order)
            is RiderEvent.OrderCancelled -> onOrderCancelled(event.orderId)
            RiderEvent.Resynced -> resyncAfterReconnect()
        }
    }

    /**
     * After a socket reconnect or the network coming back: re-read the carried orders and the open offers once.
     * Lifecycle steps are never re-sent from here (each one kept its client_event_id in the offline queue).
     */
    private fun resyncAfterReconnect() {
        if (!_state.value.isLoggedIn || resyncJob?.isActive == true) return
        resyncJob = viewModelScope.launch {
            val r = repo
            refreshActiveOrders(r)
            val s = _state.value
            if (s.duty == DutyStatus.ONLINE && s.activeOrder == null) loadAvailable(r)
            updateTracking()
        }
    }

    private fun onKitchenUpdate(update: RiderEvent.KitchenUpdate) {
        fun RiderOrder.patched(): RiderOrder =
            if (id == update.orderId) {
                copy(kitchenStatus = update.kitchenStatus, kitchenStage = update.kitchenStage, kitchenEtaSec = update.kitchenEtaSec)
            } else this
        val wasReady = _state.value.batch?.slot(update.orderId)?.order?.kitchenStatus == KitchenStatus.READY
        _state.update { s ->
            val batch = s.batch
            val base = if (batch != null && batch.slot(update.orderId) != null) {
                val order = batch.slot(update.orderId)!!.order.patched()
                s.withBatch(BatchOrderCoordinator.updateOrder(batch, order))
            } else s.copy(activeOrder = s.activeOrder?.patched())
            base.copy(
                incomingOffer = s.incomingOffer?.let { it.copy(order = it.order.patched()) },
                available = s.available.map { it.copy(order = it.order.patched()) },
            )
        }
        if (!wasReady && update.kitchenStatus == KitchenStatus.READY && _state.value.batch?.slot(update.orderId) != null) {
            speak(VoiceCue.ORDER_READY)
        }
    }

    private fun onOffer(offer: DispatchOffer) {
        val s = _state.value
        if (s.incomingOffer?.offerId == offer.offerId || s.activeOrder?.id == offer.order.id) return
        if (s.batch?.slot(offer.order.id) != null) return
        // On a break (streak protected) or heading home: offers that don't fit are never popped.
        if (!offerAllowed(s, offer)) return
        if (s.duty == DutyStatus.ONLINE && s.activeOrder == null && s.incomingOffer == null) {
            _state.update {
                it.copy(
                    incomingOffer = offer,
                    offerSecondsLeft = offer.expiresInSec.coerceAtLeast(1),
                    available = it.available.filterNot { a -> a.offerId == offer.offerId },
                )
            }
            startOfferTicker(offer.offerId)
            if (offer.isBatch) {
                speak(VoiceCue.BATCH_OFFER)
            } else {
                val payout = offer.payoutBreakdown?.guaranteedTotal ?: offer.order.payout
                speak(VoiceCue.NEW_OFFER, payout, Format.distance(offer.order.distanceKm))
            }
        } else {
            _state.update {
                it.copy(available = it.available.filterNot { a -> a.offerId == offer.offerId } + offer)
            }
        }
    }

    private fun startOfferTicker(offerId: String) {
        offerTicker?.cancel()
        offerTicker = viewModelScope.launch {
            while (true) {
                delay(1_000)
                val s = _state.value
                if (s.incomingOffer?.offerId != offerId) return@launch
                val left = s.offerSecondsLeft - 1
                if (left <= 0) {
                    _state.update { it.copy(incomingOffer = null, offerSecondsLeft = 0) }
                    toast(S.OFFER_EXPIRED)
                    return@launch
                }
                _state.update { it.copy(offerSecondsLeft = left) }
            }
        }
    }

    /** Removes an offer from the incoming slot and the available list. */
    private fun removeOffer(offerId: String) {
        val wasIncoming = _state.value.incomingOffer?.offerId == offerId
        if (wasIncoming) {
            offerTicker?.cancel()
            offerTicker = null
        }
        _state.update {
            it.copy(
                incomingOffer = if (wasIncoming) null else it.incomingOffer,
                offerSecondsLeft = if (wasIncoming) 0 else it.offerSecondsLeft,
                available = it.available.filterNot { a -> a.offerId == offerId },
            )
        }
    }

    private fun onOrderUpdated(order: RiderOrder) {
        val before = carriedStatuses()
        applyOrderUpdate(order)
        noticeStepBack(before)
    }

    private fun applyOrderUpdate(order: RiderOrder) {
        val s = _state.value
        val batch = s.batch
        if (batch != null && batch.slot(order.id) != null && s.activeOrder?.id != order.id) {
            // A non-focused order of the corridor batch.
            when (order.status) {
                OrderStatus.CANCELLED -> onOrderCancelled(order.id)
                OrderStatus.DELIVERED -> _state.update { it.withBatch(it.batch?.let { b -> BatchOrderCoordinator.remove(b, listOf(order.id)) }) }
                else -> _state.update { st ->
                    val b = st.batch ?: return@update st
                    val slot = b.slot(order.id) ?: return@update st
                    val resolved = order.preserveCodFrom(slot.order)
                    val ctx = contextFor(resolved, slot.delivery)
                    st.withBatch(b.copy(slots = b.slots.map { if (it.order.id == order.id) it.copy(slot = it.slot.copy(order = resolved), delivery = ctx) else it }))
                }
            }
            return
        }
        if (s.activeOrder?.id != order.id) {
            _state.update {
                it.copy(
                    incomingOffer = it.incomingOffer?.let { o -> if (o.order.id == order.id) o.copy(order = order) else o },
                    available = it.available.map { o -> if (o.order.id == order.id) o.copy(order = order) else o },
                )
            }
            return
        }
        when (order.status) {
            OrderStatus.CANCELLED -> onOrderCancelled(order.id)
            OrderStatus.DELIVERED -> {
                // Completed server-side (e.g. a queued action flushed or the branch closed it).
                _state.update {
                    it.withBatch(it.batch?.let { b -> BatchOrderCoordinator.remove(b, listOf(order.id)) })
                        .copy(deliveryError = null, showPinSheet = false, actionBusy = false)
                }
                updateTracking()
                viewModelScope.launch {
                    val r = repo
                    refreshEarnings(r)
                    refreshCashShift(r)
                }
            }
            else -> {
                _state.update {
                    val b = it.batch
                    val prevSlot = b?.slot(order.id)?.order ?: it.activeOrder
                    val resolved = order.preserveCodFrom(prevSlot)
                    val ctx = contextFor(resolved, it.delivery)
                    if (b != null && b.slot(resolved.id) != null) {
                        it.withBatch(b.copy(slots = b.slots.map { sl -> if (sl.order.id == resolved.id) sl.copy(slot = sl.slot.copy(order = resolved), delivery = ctx) else sl }))
                    } else it.copy(activeOrder = resolved.copy(status = ctx.status), delivery = ctx)
                }
                updateTracking()
            }
        }
    }

    private fun onOrderCancelled(orderId: String) {
        val s = _state.value
        val offers = s.available.filter { it.order.id == orderId }.map { it.offerId } +
            listOfNotNull(s.incomingOffer?.takeIf { it.order.id == orderId }?.offerId)
        offers.forEach { removeOffer(it) }
        val inBatch = s.batch?.slot(orderId) != null
        if (s.activeOrder?.id != orderId && !inBatch) return
        _state.update {
            val cancelled = it.delivery?.takeIf { ctx -> ctx.orderId == orderId }
                ?.let { ctx -> DeliveryStateMachine.reduce(ctx, DeliveryCommand.Cancel).context }
            if (cancelled != null) it.copy(delivery = cancelled) else it
        }
        _state.update {
            val remaining = it.batch?.let { b -> BatchOrderCoordinator.remove(b, listOf(orderId)) }
            it.withBatch(remaining).copy(
                deliveryError = null,
                showPinSheet = false,
                actionBusy = false,
                unreachable = it.unreachable?.takeIf { u -> u.orderId != orderId },
            )
        }
        toast(S.ERR_ORDER_CANCELLED, isError = true)
        updateTracking()
    }

    // ------------------------------------------------------------------ offers

    private fun acceptOffer(offerId: String) {
        val s = _state.value
        if (s.actionBusy) return
        val offer = s.incomingOffer?.takeIf { it.offerId == offerId }
            ?: s.available.firstOrNull { it.offerId == offerId }
            ?: return
        if (s.activeOrder != null) {
            toast(S.ERR_ILLEGAL_STEP, isError = true)
            return
        }
        _state.update { it.copy(actionBusy = true) }
        viewModelScope.launch {
            val r = repo
            val result: RiderResult<List<RiderOrder>> = if (offer.isBatch) {
                r.acceptBatch(offer)
            } else {
                when (val single = r.accept(offer.order.id)) {
                    is RiderResult.Success -> RiderResult.Success(listOf(single.data))
                    is RiderResult.Failure -> single
                }
            }
            when (result) {
                is RiderResult.Success -> {
                    val orders = result.data.ifEmpty { offer.allOrders }
                    val run = BatchOrderCoordinator.fromOffer(offer, orders)
                    val runIds = run.slots.map { it.order.id }.toSet()
                    if (_state.value.incomingOffer?.offerId == offerId) {
                        offerTicker?.cancel()
                        offerTicker = null
                    }
                    _state.update {
                        val incomingGone = it.incomingOffer?.offerId == offerId
                        it.withBatch(run).copy(
                            deliveryError = null,
                            showPinSheet = false,
                            actionBusy = false,
                            unreachable = null,
                            escalation = null,
                            kitchenPulse = null,
                            incomingOffer = if (incomingGone) null else it.incomingOffer,
                            offerSecondsLeft = if (incomingGone) 0 else it.offerSecondsLeft,
                            available = it.available.filterNot { a -> a.offerId == offerId || a.order.id in runIds },
                            duty = DutyStatus.ONLINE,
                            onlineSinceMs = it.onlineSinceMs ?: clock(),
                        )
                    }
                    updateTracking()
                    loadGateNotes()
                }
                is RiderResult.Failure -> {
                    _state.update { it.copy(actionBusy = false) }
                    // The offer is gone server-side (taken / expired) unless this was a connectivity problem.
                    if (result.error !is RiderError.Network) removeOffer(offerId)
                    handleFailure(result.error)
                }
            }
        }
    }

    private fun declineOffer(offerId: String, reason: RejectReason) {
        val s = _state.value
        val offer = s.incomingOffer?.takeIf { it.offerId == offerId }
            ?: s.available.firstOrNull { it.offerId == offerId }
            ?: return
        removeOffer(offerId)
        viewModelScope.launch {
            val result = repo.reject(offer.order.id, reason)
            if (result is RiderResult.Failure && result.error !is RiderError.Network) handleFailure(result.error)
        }
    }

    // ------------------------------------------------------------------ delivery lifecycle

    /** Runs a purely local state-machine command (no network). */
    private fun applyLocal(command: DeliveryCommand) {
        val s = _state.value
        val order = s.activeOrder ?: return
        val batch = s.batch
        if (batch == null) {
            val ctx = s.delivery ?: return
            when (val t = DeliveryStateMachine.reduce(ctx, command)) {
                is Transition.Rejected -> _state.update {
                    val isPinErr = t.error == DeliveryError.PIN_MISMATCH || t.error == DeliveryError.PIN_FORMAT
                    it.copy(
                        delivery = t.context,
                        deliveryError = t.error,
                        pinSubmitError = null,
                        pinErrorSeq = if (isPinErr) it.pinErrorSeq + 1 else it.pinErrorSeq,
                    )
                }
                is Transition.Ok -> _state.update {
                    it.copy(
                        delivery = t.context,
                        deliveryError = null,
                        pinSubmitError = null,
                        activeOrder = order.copy(status = t.context.status),
                    )
                }
            }
            return
        }
        when (val r = BatchOrderCoordinator.apply(batch, order.id, command)) {
            is BatchResult.Ok -> _state.update {
                it.withBatch(r.state).copy(deliveryError = null, pinSubmitError = null)
            }
            is BatchResult.Rejected -> {
                _state.update {
                    val isPinErr = r.deliveryError == DeliveryError.PIN_MISMATCH || r.deliveryError == DeliveryError.PIN_FORMAT
                    it.withBatch(r.state).copy(
                        deliveryError = r.deliveryError,
                        pinSubmitError = null,
                        pinErrorSeq = if (isPinErr) it.pinErrorSeq + 1 else it.pinErrorSeq,
                    )
                }
                r.batchError?.let { batchErrorToast(it, batch, order.id) }
            }
        }
    }

    /**
     * Pickup / arrival / completion: validated locally, applied optimistically, then reported to the backend.
     * Connectivity failures are queued for automatic replay; other failures roll the step back.
     */
    private fun serverStep(command: DeliveryCommand, type: QueuedActionType) {
        val s = _state.value
        if (s.actionBusy) return
        val prevOrder = s.activeOrder ?: return
        val prevCtx = s.delivery ?: return
        val prevBatch = s.batch
        val stepAt = clock()
        val ctx: DeliveryContext
        var nextBatch: BatchState? = null
        if (prevBatch != null) {
            when (val r = BatchOrderCoordinator.apply(prevBatch, prevOrder.id, command)) {
                is BatchResult.Rejected -> {
                    _state.update { it.withBatch(r.state).copy(deliveryError = r.deliveryError) }
                    r.batchError?.let { batchErrorToast(it, prevBatch, prevOrder.id) }
                    return
                }
                is BatchResult.Ok -> {
                    ctx = r.state.slot(prevOrder.id)?.delivery ?: return
                    nextBatch = r.state
                }
            }
        } else {
            ctx = when (val t = DeliveryStateMachine.reduce(prevCtx, command)) {
                is Transition.Rejected -> {
                    _state.update { it.copy(delivery = t.context, deliveryError = t.error) }
                    return
                }
                is Transition.Ok -> t.context
            }
        }
        // Wait-pay stops the moment the bag leaves the counter, even before the server confirms.
        val stamped = if (type == QueuedActionType.PICKED_UP && prevOrder.pickedUpAt == null) {
            prevOrder.copy(pickedUpAt = stepAt)
        } else prevOrder
        val optimistic = stamped.copy(status = ctx.status)
        val waitPayAmount = WaitPayCalculator.forOrder(stamped, stepAt)?.amount ?: 0
        val optimisticBatch = nextBatch?.let { BatchOrderCoordinator.updateOrder(it, stamped) }
        _state.update {
            if (optimisticBatch != null && type != QueuedActionType.DELIVERED) {
                it.withBatch(optimisticBatch).copy(deliveryError = null, actionBusy = true)
            } else if (optimisticBatch != null) {
                it.copy(batch = optimisticBatch, delivery = ctx, activeOrder = optimistic, deliveryError = null, actionBusy = true)
            } else {
                it.copy(delivery = ctx, activeOrder = optimistic, deliveryError = null, actionBusy = true)
            }
        }
        if (type == QueuedActionType.ARRIVED) {
            speak(VoiceCue.ARRIVED)
            val arrivalCod = DeliveryStateMachine.resolvedCodDue(prevOrder, prevCtx)
            if (prevOrder.paymentMode == PaymentMode.COD && arrivalCod > 0) speak(VoiceCue.COD_COLLECT, arrivalCod)
        }

        viewModelScope.launch {
            val eventId = OfflineActionQueue.newEventId()
            val location = currentLocation()
            val now = stepAt
            val codDue = DeliveryStateMachine.resolvedCodDue(prevOrder, prevCtx)
            val isCodDue = prevOrder.paymentMode == PaymentMode.COD && codDue > 0
            // Razorpay-paid doorstep UPI is PREPAID / 0 (backend refuses COD_UPI as "already paid");
            // otherwise the rider's cash / manual-UPI choice for the exact COD due.
            val completion = DoorstepUpiFlow.completion(
                state = s.doorstepUpi,
                orderId = prevOrder.id,
                codDue = codDue,
                isCodOrder = isCodDue,
                selected = ctx.collectedMode,
            )
            val collectedMode = completion.mode
            val collectedAmount = completion.collectedAmount
            val collectsCod = collectedMode != PaymentCollectedMode.PREPAID
            val resolvedOrderForFinish = optimistic.copy(
                paymentMode = if (collectsCod) PaymentMode.COD else PaymentMode.PREPAID,
                codAmount = collectedAmount,
            )
            val pin = ctx.enteredPin?.takeIf { ctx.pinVerified }
            val r = repo
            val result: RiderResult<RiderOrder> = when (type) {
                QueuedActionType.PICKED_UP -> r.pickup(
                    prevOrder.id,
                    PickupRequest(
                        bagCheckVerified = ctx.bagVerified,
                        clientEventId = eventId,
                        lat = location?.lat,
                        lng = location?.lng,
                        atEpochMs = now,
                    ),
                )
                QueuedActionType.ARRIVED -> r.arrived(
                    prevOrder.id,
                    ArrivedRequest(clientEventId = eventId, lat = location?.lat, lng = location?.lng, atEpochMs = now),
                )
                QueuedActionType.DELIVERED -> r.deliver(
                    prevOrder.id,
                    DeliverRequest(
                        deliveryPin = pin,
                        proofPhotoUri = ctx.proofPhotoUri,
                        paymentCollectedMode = collectedMode,
                        collectedAmount = collectedAmount,
                        clientEventId = eventId,
                        lat = location?.lat,
                        lng = location?.lng,
                        atEpochMs = now,
                        waitPay = waitPayAmount,
                    ),
                )
                QueuedActionType.UNREACHABLE_CLOSED -> RiderResult.Failure(RiderError.Rejected("Not a delivery step"))
            }
            when (result) {
                is RiderResult.Success -> {
                    if (type == QueuedActionType.DELIVERED) {
                        val confirmedCtx = if (ctx.enteredPin != null) ctx.copy(pinVerifiedByBackend = true) else ctx
                        finishDelivery(resolvedOrderForFinish, confirmedCtx, synced = true, waitPay = waitPayAmount)
                    } else {
                        val server = result.data
                        _state.update {
                            val b = it.batch
                            if (b != null && b.slot(server.id) != null) {
                                val local = b.slot(server.id)!!.order
                                val merged = server.preserveCodFrom(local).copy(
                                    arrivedAtKitchenAt = server.arrivedAtKitchenAt ?: local.arrivedAtKitchenAt,
                                    pickedUpAt = server.pickedUpAt ?: local.pickedUpAt,
                                    payoutBreakdown = server.payoutBreakdown ?: local.payoutBreakdown,
                                )
                                it.withBatch(BatchOrderCoordinator.updateOrder(b, merged)).copy(actionBusy = false)
                            } else {
                                val localOrder = it.activeOrder
                                val merged = if (server.id == prevOrder.id && localOrder?.id == prevOrder.id) {
                                    server.preserveCodFrom(localOrder).copy(status = it.delivery?.status ?: ctx.status)
                                } else localOrder
                                val syncedDelivery = if (merged != null && it.delivery?.orderId == merged.id) {
                                    DeliveryStateMachine.syncOrderPayment(it.delivery, merged)
                                } else it.delivery
                                it.copy(activeOrder = merged, delivery = syncedDelivery, actionBusy = false)
                            }
                        }
                        updateTracking()
                        if (type == QueuedActionType.PICKED_UP || type == QueuedActionType.ARRIVED) loadGateNotes()
                    }
                }
                is RiderResult.Failure -> when (result.error) {
                    RiderError.Network -> {
                        enqueueSafely(
                            QueuedAction(
                                clientEventId = eventId,
                                orderId = prevOrder.id,
                                type = type,
                                atEpochMs = now,
                                lat = location?.lat,
                                lng = location?.lng,
                                bagCheckVerified = ctx.bagVerified,
                                deliveryPin = if (type == QueuedActionType.DELIVERED) pin else null,
                                proofPhotoUri = if (type == QueuedActionType.DELIVERED) ctx.proofPhotoUri else null,
                                paymentCollectedMode = if (type == QueuedActionType.DELIVERED) collectedMode else null,
                                collectedAmount = if (type == QueuedActionType.DELIVERED) collectedAmount else 0,
                                waitPay = if (type == QueuedActionType.DELIVERED) waitPayAmount else 0,
                            ),
                        )
                        toast(S.NETWORK_OFFLINE)
                        if (type == QueuedActionType.DELIVERED) {
                            finishDelivery(resolvedOrderForFinish, ctx, synced = false, waitPay = waitPayAmount)
                        } else {
                            _state.update { it.copy(actionBusy = false) }
                            updateTracking()
                        }
                    }
                    else -> {
                        val isDeliverFailure = type == QueuedActionType.DELIVERED && result.error != RiderError.Unauthorized
                        val serverMsg = if (isDeliverFailure) errorText(result.error) else null
                        val alreadyPaid = serverMsg?.contains("already paid", ignoreCase = true) == true
                        val isPinFailure = isDeliverFailure && !alreadyPaid && (
                            (result.error is RiderError.Http && result.error.code in setOf(400, 422, 429)) ||
                                result.error is RiderError.Rejected
                            )
                        val rolledBackCtx = if (isPinFailure) {
                            prevCtx.copy(enteredPin = null, pinVerified = false, pinVerifiedByBackend = false)
                        } else {
                            prevCtx.copy(pinVerifiedByBackend = false)
                        }
                        _state.update {
                            val base = if (prevBatch != null && it.batch?.slot(prevOrder.id) != null) {
                                val updatedBatch = BatchOrderCoordinator.updateDelivery(prevBatch, prevOrder.id, rolledBackCtx)
                                it.withBatch(updatedBatch).copy(actionBusy = false)
                            } else if (it.activeOrder?.id == prevOrder.id) {
                                it.copy(activeOrder = prevOrder, delivery = rolledBackCtx, actionBusy = false)
                            } else it.copy(actionBusy = false)
                            if (isDeliverFailure) {
                                base.copy(
                                    showPinSheet = true,
                                    deliveryError = if (isPinFailure) DeliveryError.PIN_MISMATCH else base.deliveryError,
                                    pinSubmitError = serverMsg,
                                    pinErrorSeq = base.pinErrorSeq + 1,
                                )
                            } else base
                        }
                        updateTracking()
                        if (!isDeliverFailure) handleFailure(result.error)
                        // Customer paid the doorstep QR after the rider chose cash/UPI: re-check and settle as PREPAID.
                        if (alreadyPaid) checkDoorstepPaidOnce(prevOrder.id)
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------ v2.1.0 Razorpay doorstep UPI

    private fun selectPayment(mode: PaymentCollectedMode) {
        applyLocal(DeliveryCommand.CollectPayment(mode))
        if (mode == PaymentCollectedMode.COD_UPI && _state.value.delivery?.collectedMode == PaymentCollectedMode.COD_UPI) {
            startDoorstepUpi(force = false)
        } else {
            // Cash collected: stop polling straight away (the QR stays cached if the rider flips back).
            syncDoorstepPolling()
        }
    }

    private fun localUpiUri(order: RiderOrder, codDue: Int): String? = runCatching {
        UpiPayment.buildUri(
            order.branch.upiVpa.ifBlank { PlatformConfig.sandosUpiVpa },
            PlatformConfig.sandosUpiName,
            codDue,
            order.orderNumber,
        )
    }.getOrNull()

    /** Fetches (or reuses) the doorstep QR for the active COD order, then starts status polling for a live QR. */
    private fun startDoorstepUpi(force: Boolean) {
        val s = _state.value
        val order = s.activeOrder ?: return
        val ctx = s.delivery ?: return
        val codDue = DeliveryStateMachine.resolvedCodDue(order, ctx)
        if (order.paymentMode != PaymentMode.COD || codDue <= 0) return
        val existing = s.doorstepUpi?.takeIf { it.orderId == order.id }
        if (existing != null && (existing.isPaid || !force)) {
            syncDoorstepPolling()
            return
        }
        val requestRepo = repo
        _state.update {
            it.copy(doorstepUpi = DoorstepUpiFlow.loading(order.id, codDue, paymentsConfigCache?.isTestMode == true))
        }
        viewModelScope.launch {
            val config = paymentsConfigCache
                ?: (requestRepo.paymentsConfig() as? RiderResult.Success)?.data?.also { paymentsConfigCache = it }
            val testMode = config?.isTestMode == true
            val localUri = localUpiUri(order, codDue)
            val qr = requestRepo.doorstepQr(order.id)
            var next: DoorstepUpiState = when (qr) {
                is RiderResult.Success -> DoorstepUpiFlow.fromQrResponse(order.id, codDue, qr.data, localUri, testMode)
                is RiderResult.Failure -> DoorstepUpiFlow.localFallback(order.id, codDue, localUri, testMode)
            }
            val refused = qr is RiderResult.Failure && (qr.error as? RiderError.Http)?.code == 409
            if (refused) {
                // 409 (e.g. "This order is already paid"): one status check so a paid order is never collected twice.
                val status = requestRepo.razorpayStatus(order.id)
                if (status is RiderResult.Success && status.data.isPaid) {
                    next = DoorstepUpiFlow.onStatus(next.copy(phase = DoorstepUpiPhase.LIVE_QR), status.data)
                }
            }
            if (_state.value.activeOrder?.id != order.id) return@launch
            _state.update { it.copy(doorstepUpi = next) }
            if (next.isPaid) settleDoorstepPaid(next) else syncDoorstepPolling()
        }
    }

    /**
     * Polls `GET /payments/razorpay/status/{id}` every 4 s while a live QR is on screen and the rider is on UPI.
     * Stops when the sheet closes, the app goes to the background, the rider switches to cash or the order ends.
     */
    private fun syncDoorstepPolling() {
        if (!shouldPollDoorstep()) {
            doorstepPollJob?.cancel()
            doorstepPollJob = null
            return
        }
        if (doorstepPollJob?.isActive == true) return
        doorstepPollJob = viewModelScope.launch {
            while (isActive) {
                delay(DoorstepUpiFlow.POLL_INTERVAL_MS)
                if (!shouldPollDoorstep()) break
                val current = _state.value.doorstepUpi ?: break
                val r = repo.razorpayStatus(current.orderId)
                if (r !is RiderResult.Success) continue // transient: try again next tick
                val latest = _state.value.doorstepUpi?.takeIf { it.orderId == current.orderId } ?: break
                val next = DoorstepUpiFlow.onStatus(latest, r.data)
                _state.update { if (it.doorstepUpi?.orderId == next.orderId) it.copy(doorstepUpi = next) else it }
                if (next.isPaid) {
                    settleDoorstepPaid(next)
                    break
                }
            }
        }
    }

    private fun shouldPollDoorstep(): Boolean {
        val s = _state.value
        return DoorstepUpiFlow.shouldPoll(
            state = s.doorstepUpi,
            orderId = s.activeOrder?.id,
            visible = doorstepVisible && s.showPinSheet,
            selected = s.delivery?.collectedMode,
        )
    }

    /** One status check after the backend refused a COD completion as "already paid". */
    private fun checkDoorstepPaidOnce(orderId: String) {
        viewModelScope.launch {
            val r = repo.razorpayStatus(orderId)
            if (r is RiderResult.Success && r.data.isPaid && _state.value.activeOrder?.id == orderId) {
                val s = _state.value
                val order = s.activeOrder ?: return@launch
                val base = s.doorstepUpi?.takeIf { it.orderId == orderId }
                    ?: DoorstepUpiFlow.loading(orderId, order.effectiveCodAmount, paymentsConfigCache?.isTestMode == true)
                val paid = DoorstepUpiFlow.onStatus(base.copy(phase = DoorstepUpiPhase.LIVE_QR), r.data)
                settleDoorstepPaid(paid)
            }
        }
    }

    /** Razorpay confirmed payment: the order is now prepaid, so completion is submitted as PREPAID / 0. */
    private fun settleDoorstepPaid(paid: DoorstepUpiState) {
        doorstepPollJob?.cancel()
        doorstepPollJob = null
        var settledNow = false
        _state.update { s ->
            val order = s.activeOrder?.takeIf { it.id == paid.orderId } ?: return@update s
            settledNow = true
            val settled = DoorstepUpiFlow.settledOrder(order)
            val b = s.batch
            val base = if (b != null && b.slot(order.id) != null) {
                s.withBatch(BatchOrderCoordinator.updateOrder(b, settled))
            } else {
                s.copy(activeOrder = settled, delivery = s.delivery?.let { DeliveryStateMachine.syncOrderPayment(it, settled) })
            }
            base.copy(doorstepUpi = paid, deliveryError = null, pinSubmitError = null)
        }
        if (settledNow) toast(S.UPI_PAYMENT_RECEIVED)
    }

    /** Books the completed trip locally (COD vault + earnings) and returns the rider to the idle state. */
    private fun finishDelivery(order: RiderOrder, ctx: DeliveryContext, synced: Boolean, waitPay: Int = 0) {
        val now = clock()
        val onTime = order.promisedBy == 0L || now <= order.promisedBy
        val codDue = DeliveryStateMachine.resolvedCodDue(order, ctx)
        val isCodDue = order.paymentMode == PaymentMode.COD && codDue > 0
        val collectedMode = ctx.collectedMode?.takeIf { !isCodDue || it != PaymentCollectedMode.PREPAID }
            ?: if (isCodDue) PaymentCollectedMode.COD_CASH else PaymentCollectedMode.PREPAID
        _state.update { s ->
            var shift: CashShift? = s.cashShift
            var vault = s.vault
            if (isCodDue && shift != null) {
                val entry = CodLedgerEntry(
                    orderId = order.id,
                    orderNumber = order.orderNumber,
                    customerName = order.customer.name,
                    amount = codDue,
                    mode = collectedMode,
                    collectedAt = now,
                )
                val ledger = CodVaultCalculator.record(shift.ledger, entry)
                shift = CodVaultCalculator.applyToShift(shift, ledger)
                vault = CodVaultCalculator.summarize(shift.ledger, shift.thresholdAmount)
            }
            val trip = TripRecord(
                orderId = order.id,
                orderNumber = order.orderNumber,
                area = order.drop.area,
                completedAt = now,
                amount = order.payout + waitPay,
                distanceKm = order.distanceKm,
                onTime = onTime,
                paymentMode = collectedMode,
            )
            val base = s.earnings ?: Earnings(todayTrips = 0, todayEarnings = 0, onTimeStreak = 0)
            val earnings = base.copy(
                todayTrips = base.todayTrips + 1,
                todayEarnings = base.todayEarnings + order.payout + waitPay,
                todayWaitPay = base.todayWaitPay + waitPay,
                kmRiddenToday = base.kmRiddenToday + order.distanceKm,
                kmRiddenWeek = base.kmRiddenWeek + order.distanceKm,
                onTimeStreak = if (onTime) base.onTimeStreak + 1 else 0,
                trips = listOf(trip) + base.trips.filterNot { it.orderId == order.id },
            )
            // The rest of a corridor batch stays on the bike; the next drop takes focus.
            val remaining = s.batch?.takeUnless { b -> b.slots.all { it.isClosed } }
            s.withBatch(remaining).copy(
                cashShift = shift,
                vault = vault,
                earnings = earnings,
                lastDeliveredPayout = order.payout + waitPay,
                deliveryError = null,
                pinSubmitError = null,
                showPinSheet = false,
                actionBusy = false,
                unreachable = null,
                doorstepUpi = s.doorstepUpi?.takeUnless { it.orderId == order.id },
            )
        }
        syncDoorstepPolling()
        speak(VoiceCue.DELIVERED, order.payout + waitPay)
        updateTracking()
        loadGateNotes()
        if (synced) {
            viewModelScope.launch {
                val r = repo
                refreshEarnings(r, keepIfBehind = true)
                refreshCashShift(r, mustContainOrderId = if (isCodDue) order.id else null)
                if (_state.value.activeOrder == null) refreshKitchenPulse(r)
            }
        }
    }

    private suspend fun enqueueSafely(action: QueuedAction) {
        try {
            offlineQueue.enqueue(action)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            toast(S.ERR_GENERIC, isError = true)
        }
    }

    private suspend fun primeRiderLocation() {
        val pt = currentLocation() ?: return
        if (MapGeoMath.isValidPoint(pt)) {
            _state.update { it.copy(riderLocation = pt) }
        }
    }

    /** The rider position used for step stamps: the simulated one while a dev ride owns the GPS. */
    private suspend fun currentLocation(): GeoPoint? {
        if (simulator.isSimulating) {
            _state.value.simulator.pose?.point?.let { return it }
        }
        return realLocation()
    }

    private suspend fun realLocation(): GeoPoint? = try {
        locationProvider()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /**
     * Delivery context for a server copy of [order]. The local context is kept while the server has not
     * moved past it (local optimistic / queued steps win); otherwise it is rebuilt from the server status.
     */
    private fun contextFor(order: RiderOrder, local: DeliveryContext?): DeliveryContext {
        val prev: DeliveryContext? = local?.takeIf { it.orderId == order.id }
        if (prev != null && isSteppedBack(order, prev)) {
            // The branch stepped the bag back to the counter (backend v4.6.1): the server is right. The bag was
            // already checked, so the rider only slides "Picked up" again; the first pickup's wait pay stands.
            return DeliveryStateMachine.syncOrderPayment(
                DeliveryStateMachine.start(order).copy(
                    checkedItemIds = prev.checkedItemIds.filter { it in order.items.map { item -> item.id } }.toSet()
                        .ifEmpty { order.items.map { it.id }.toSet() },
                    bagVerified = true,
                    collectedMode = prev.collectedMode ?: DeliveryStateMachine.start(order).collectedMode,
                ),
                order,
            )
        }
        if (prev != null && order.status.ordinal <= prev.status.ordinal) {
            return DeliveryStateMachine.syncOrderPayment(
                prev.copy(pinSha256 = prev.pinSha256 ?: order.deliveryPinSha256),
                order,
            )
        }
        val started = DeliveryStateMachine.start(order)
        val pastCounter = order.status == OrderStatus.PICKED_UP || order.status == OrderStatus.ARRIVED_AT_DROP
        var ctx = if (pastCounter) {
            started.copy(checkedItemIds = order.items.map { it.id }.toSet(), bagVerified = true)
        } else started
        if (prev != null) {
            ctx = ctx.copy(
                checkedItemIds = ctx.checkedItemIds + prev.checkedItemIds.filter { it in ctx.itemIds },
                bagVerified = ctx.bagVerified || prev.bagVerified,
                enteredPin = prev.enteredPin,
                pinVerified = prev.pinVerified,
                pinVerifiedByBackend = prev.pinVerifiedByBackend,
                proofPhotoUri = prev.proofPhotoUri,
                collectedMode = prev.collectedMode ?: ctx.collectedMode,
            )
        }
        return DeliveryStateMachine.syncOrderPayment(ctx, order)
    }

    /**
     * A server view that went back to the counter after a confirmed pickup: `picked_up_at` stays set while the
     * status is ASSIGNED / AT_KITCHEN again. A stale read from before the pickup has no `picked_up_at`, so a
     * pickup still waiting in the offline queue is never undone by it.
     */
    private fun isSteppedBack(order: RiderOrder, prev: DeliveryContext): Boolean =
        order.pickedUpAt != null &&
            (order.status == OrderStatus.ASSIGNED || order.status == OrderStatus.AT_KITCHEN) &&
            (prev.status == OrderStatus.PICKED_UP || prev.status == OrderStatus.ARRIVED_AT_DROP)

    /** Tells the rider once when a carried order was moved back to the counter by the branch. */
    private fun noticeStepBack(before: Map<String, OrderStatus>) {
        val now = carriedStatuses()
        val steppedBack = now.any { (id, status) ->
            val was = before[id]
            (was == OrderStatus.PICKED_UP || was == OrderStatus.ARRIVED_AT_DROP) &&
                (status == OrderStatus.AT_KITCHEN || status == OrderStatus.ASSIGNED)
        }
        if (!steppedBack) return
        _state.update { it.copy(showPinSheet = false, deliveryError = null, unreachable = null) }
        updateTracking()
        toast(S.ORDER_STEPPED_BACK)
    }

    private fun carriedStatuses(): Map<String, OrderStatus> {
        val s = _state.value
        return s.batch?.slots?.associate { it.order.id to it.delivery.status }
            ?: listOfNotNull(s.delivery?.let { it.orderId to it.status }).toMap()
    }

    // ------------------------------------------------------------------ v1.1 corridor batch & counter

    /**
     * Mirrors the focused batch slot into [RiderUiState.activeOrder] / [RiderUiState.delivery] (the v1.0 screens keep
     * working on "the" active order) and refreshes the derived wait-pay. Null clears every per-run field.
     */
    private fun RiderUiState.withBatch(batch: BatchState?): RiderUiState {
        if (batch == null) {
            return copy(batch = null, activeOrder = null, delivery = null, waitPay = null, gateNotes = emptyList(), unreachable = null)
        }
        val focused = batch.focused
        val order = focused.order.copy(status = focused.delivery.status)
        val now = clock()
        return copy(
            batch = batch,
            activeOrder = order,
            delivery = focused.delivery,
            nowMs = now,
            waitPay = WaitPayCalculator.forOrder(order, now),
        )
    }

    /** Folds the server's active orders into the local run, keeping optimistic / queued progress per order. */
    private fun mergeServerOrders(local: BatchState?, orders: List<RiderOrder>): BatchState {
        if (local != null && orders.all { local.slot(it.id) != null }) {
            val byId = orders.associateBy { it.id }
            return local.copy(
                slots = local.slots.map { slot ->
                    val server = byId[slot.order.id] ?: return@map slot
                    val merged = server.preserveCodFrom(slot.order).copy(
                        arrivedAtKitchenAt = server.arrivedAtKitchenAt ?: slot.order.arrivedAtKitchenAt,
                        pickedUpAt = server.pickedUpAt ?: slot.order.pickedUpAt,
                    )
                    slot.copy(slot = slot.slot.copy(order = merged), delivery = contextFor(merged, slot.delivery))
                },
            )
        }
        val fresh = if (orders.size == 1) {
            BatchOrderCoordinator.single(orders.first())
        } else {
            val slots = orders.mapIndexed { index, order ->
                val color = order.bagColor ?: if (index == 0) BagColorTag.ORANGE else BagColorTag.TEAL
                BatchedOrderSlot(
                    order = order,
                    bagColorTag = color,
                    bagLabel = "#${OrderKind.shortToken(order.orderNumber)} ${color.name}",
                    dropSequence = index + 1,
                    corridorName = order.drop.area,
                )
            }
            BatchOrderCoordinator.start(orders.firstNotNullOfOrNull { it.batchId } ?: orders.first().id, slots)
        }
        return fresh.copy(
            slots = fresh.slots.map { slot ->
                val previous = local?.slot(slot.order.id)
                slot.copy(
                    delivery = contextFor(slot.order, previous?.delivery),
                    bagColorVerified = slot.bagColorVerified || previous?.bagColorVerified == true,
                )
            },
        )
    }

    private fun batchErrorToast(error: BatchError, batch: BatchState, orderId: String) {
        val slot = batch.slot(orderId)
        when (error) {
            BatchError.WRONG_BAG -> toast(S.BAG_WRONG, bagName(slot?.slot?.bagColorTag ?: BagColorTag.ORANGE), isError = true)
            BatchError.BAG_COLOR_NOT_VERIFIED -> toast(S.BAG_COLOR_CONFIRM, isError = true)
            BatchError.PICKUP_INCOMPLETE -> toast(S.BATCH_PICKUP_ALL, isError = true)
            BatchError.OUT_OF_SEQUENCE -> {
                val next = BatchOrderCoordinator.nextDropOrderId(batch)?.let { batch.slot(it) }
                val stop = batch.slots.sortedBy { it.slot.dropSequence }.indexOf(next) + 1
                toast(S.BATCH_OUT_OF_SEQUENCE, stop.coerceAtLeast(1), isError = true)
            }
            BatchError.UNKNOWN_ORDER, BatchError.ALREADY_DELIVERED -> toast(S.ERR_ILLEGAL_STEP, isError = true)
        }
    }

    private fun bagName(color: BagColorTag): String =
        RiderStrings.get(_state.value.lang, if (color == BagColorTag.TEAL) S.BAG_TEAL else S.BAG_ORANGE)

    private fun focusOrder(orderId: String) {
        val batch = _state.value.batch ?: return
        when (val r = BatchOrderCoordinator.focus(batch, orderId)) {
            is BatchResult.Ok -> _state.update { it.withBatch(r.state).copy(deliveryError = null, showPinSheet = false) }
            is BatchResult.Rejected -> r.batchError?.let { batchErrorToast(it, batch, orderId) }
        }
        loadGateNotes()
    }

    private fun verifyBagColor(orderId: String, color: BagColorTag) {
        val batch = _state.value.batch ?: return
        when (val r = BatchOrderCoordinator.verifyBagColor(batch, orderId, color)) {
            is BatchResult.Ok -> {
                _state.update { it.withBatch(r.state) }
                toast(S.BAG_COLOR_OK)
            }
            is BatchResult.Rejected -> r.batchError?.let { batchErrorToast(it, batch, orderId) }
        }
    }

    private fun setNextDrop(orderId: String) {
        val batch = _state.value.batch ?: return
        when (val r = BatchOrderCoordinator.setNextDrop(batch, orderId)) {
            is BatchResult.Ok -> _state.update { it.withBatch(r.state) }
            is BatchResult.Rejected -> r.batchError?.let { batchErrorToast(it, batch, orderId) }
        }
        loadGateNotes()
    }

    /** Rider is at the counter: every still-assigned order of the run starts its wait-pay clock. */
    private fun reachKitchen() {
        val s = _state.value
        val batch = s.batch ?: return applyLocal(DeliveryCommand.ReachKitchen)
        val now = clock()
        var next = batch
        batch.slots.filter { it.delivery.status == OrderStatus.ASSIGNED }.forEach { slot ->
            val r = BatchOrderCoordinator.apply(next, slot.order.id, DeliveryCommand.ReachKitchen)
            if (r is BatchResult.Ok) next = r.state
        }
        if (next == batch) return applyLocal(DeliveryCommand.ReachKitchen)
        next = next.copy(
            slots = next.slots.map { slot ->
                if (slot.delivery.status == OrderStatus.AT_KITCHEN && slot.order.arrivedAtKitchenAt == null) {
                    slot.copy(slot = slot.slot.copy(order = slot.order.copy(arrivedAtKitchenAt = now)))
                } else slot
            },
        )
        _state.update { it.withBatch(next).copy(deliveryError = null) }
        ensureClockTicker()
        val orderId = s.activeOrder?.id ?: return
        viewModelScope.launch {
            val location = currentLocation()
            val request = KitchenArrivalRequest(OfflineActionQueue.newEventId(), location?.lat, location?.lng, now)
            val result = repo.arrivedAtKitchen(orderId, request)
            val serverArrival = (result as? RiderResult.Success)?.data?.arrivedAtKitchenAt ?: return@launch
            val wasPaying = _state.value.waitPay?.active == true
            // The counter clock is per visit: apply the server's arrival time to every order picked up together.
            _state.update { st ->
                val b = st.batch ?: return@update st
                st.withBatch(
                    b.copy(
                        slots = b.slots.map { slot ->
                            if (slot.order.arrivedAtKitchenAt != null && slot.order.pickedUpAt == null) {
                                slot.copy(slot = slot.slot.copy(order = slot.order.copy(arrivedAtKitchenAt = serverArrival)))
                            } else slot
                        },
                    ),
                )
            }
            val now = _state.value.waitPay
            if (!wasPaying && now?.active == true && !now.stopped) speak(VoiceCue.WAIT_PAY_STARTED)
            ensureClockTicker()
        }
    }

    /** One 1 s clock for every live countdown (wait-pay, break, unreachable timer); stops when nothing is running. */
    private fun ensureClockTicker() {
        if (clockTicker?.isActive == true) return
        _state.update { it.copy(nowMs = clock()) }
        if (!needsClock(_state.value)) return
        clockTicker = viewModelScope.launch {
            while (true) {
                delay(1_000)
                val before = _state.value
                val now = clock()
                val shift = ShiftControlsReducer.tick(before.shift, now)
                val order = before.activeOrder
                val waitPay = order?.let { WaitPayCalculator.forOrder(it, now) }
                _state.update { it.copy(nowMs = now, shift = shift, waitPay = waitPay) }
                if (waitPay?.active == true && before.waitPay?.active == false && !waitPay.stopped) speak(VoiceCue.WAIT_PAY_STARTED)
                val leftBefore = ShiftControlsReducer.breakSecondsLeft(before.shift, before.nowMs)
                val leftNow = ShiftControlsReducer.breakSecondsLeft(shift, now)
                if (leftBefore > BREAK_WARNING_SEC && leftNow in 1..BREAK_WARNING_SEC) speak(VoiceCue.BREAK_ENDING)
                if (before.shift.isOnBreak && !shift.isOnBreak) onBreakFinished()
                if (!needsClock(_state.value)) break
            }
        }
    }

    private fun needsClock(s: RiderUiState): Boolean {
        val wait = s.activeOrder?.let { it.arrivedAtKitchenAt != null && it.pickedUpAt == null } == true
        val unreachable = s.unreachable?.isClosed == false
        return wait || s.shift.isOnBreak || unreachable
    }

    // ------------------------------------------------------------------ v1.1 gate notes

    private fun loadGateNotes() {
        val order = _state.value.activeOrder
        val key = order?.buildingKey
        if (key == null) {
            gateNotesKey = null
            _state.update { it.copy(gateNotes = emptyList()) }
            return
        }
        if (key == gateNotesKey) return
        gateNotesKey = key
        _state.update { it.copy(gateNotes = emptyList()) }
        viewModelScope.launch {
            val result = repo.gateNotes(key)
            if (result is RiderResult.Success && _state.value.activeOrder?.buildingKey == key) {
                _state.update { it.copy(gateNotes = result.data.sortedByDescending { n -> n.verifiedByCount }) }
            }
        }
    }

    private fun saveGateNote(tags: List<GateTag>, note: String) {
        val order = _state.value.activeOrder ?: return
        val key = order.buildingKey ?: order.drop.line1
        if (tags.isEmpty() && note.isBlank()) return
        viewModelScope.launch {
            val location = currentLocation()
            val submit = GateNoteSubmit(
                buildingKey = key,
                buildingName = _state.value.gateNotes.firstOrNull()?.buildingName ?: order.drop.line1,
                actualGateLat = location?.lat ?: order.drop.lat,
                actualGateLng = location?.lng ?: order.drop.lng,
                tags = tags,
                note = note.trim().take(MAX_GATE_NOTE_CHARS),
                orderId = order.id,
            )
            when (val result = repo.submitGateNote(submit)) {
                is RiderResult.Success -> {
                    _state.update { s ->
                        if (s.activeOrder?.buildingKey != order.buildingKey) s
                        else s.copy(gateNotes = (listOf(result.data) + s.gateNotes.filterNot { it.id == result.data.id }).sortedByDescending { it.verifiedByCount })
                    }
                    toast(S.GATE_SAVED)
                }
                is RiderResult.Failure -> handleFailure(result.error)
            }
        }
    }

    // ------------------------------------------------------------------ v1.1 customer unreachable

    private fun startUnreachable() {
        val s = _state.value
        val order = s.activeOrder ?: return
        if (s.delivery?.status != OrderStatus.ARRIVED_AT_DROP) {
            toast(S.ERR_ILLEGAL_STEP, isError = true)
            return
        }
        if (s.unreachable?.orderId == order.id && s.unreachable.isClosed.not()) return
        // Demo: the 5-minute protocol starts 4:30 in, so stakeholders see the close unlock within 30 s.
        val startedAt = clock() - if (repo.isDemo) DEMO_UNREACHABLE_HEAD_START_MS else 0L
        _state.update { it.copy(unreachable = UnreachableProtocolStateMachine.start(order.id, startedAt), showPinSheet = false) }
        ensureClockTicker()
    }

    private fun reduceUnreachable(command: UnreachableCommand): Boolean {
        val current = _state.value.unreachable ?: return false
        return when (val r = UnreachableProtocolStateMachine.reduce(current, command)) {
            is UnreachableResult.Ok -> {
                _state.update { it.copy(unreachable = r.state, nowMs = clock()) }
                true
            }
            is UnreachableResult.Rejected -> {
                when (r.error) {
                    UnreachableError.PHOTO_WITHOUT_GPS, UnreachableError.BLANK_PHOTO -> toast(S.UNREACHABLE_PHOTO, isError = true)
                    UnreachableError.CHECKLIST_INCOMPLETE, UnreachableError.TIMER_NOT_ELAPSED -> toast(S.UNREACHABLE_INCOMPLETE, isError = true)
                    UnreachableError.ALREADY_CLOSED -> Unit
                }
                false
            }
        }
    }

    private fun sendUnreachablePing() {
        val order = _state.value.activeOrder ?: return
        val alreadySent = _state.value.unreachable?.pingSentAtEpochMs != null
        if (!reduceUnreachable(UnreachableCommand.SendPing(clock())) || alreadySent) return
        val text = RiderStrings.get(_state.value.lang, S.QC_REACHED)
        viewModelScope.launch {
            // Best effort: the audit already holds the ping timestamp.
            repo.sendQuickMessage(order.id, QuickMessageRequest(UNREACHABLE_PING_PRESET, text))
        }
    }

    private fun attachGatePhoto(uri: String) {
        val order = _state.value.activeOrder ?: return
        viewModelScope.launch {
            val fix = currentLocation() ?: if (repo.isDemo) GeoPoint(order.drop.lat, order.drop.lng) else null
            reduceUnreachable(UnreachableCommand.AttachGatePhoto(uri, fix?.lat, fix?.lng, clock()))
        }
    }

    private fun closeUnreachable(resolution: UnreachableResolution) {
        val s = _state.value
        if (s.actionBusy) return
        val before = s.unreachable ?: return
        val order = s.batch?.slot(before.orderId)?.order ?: s.activeOrder?.takeIf { it.id == before.orderId } ?: return
        val now = clock()
        val closed = when (val r = UnreachableProtocolStateMachine.reduce(before, UnreachableCommand.Close(resolution, now))) {
            is UnreachableResult.Ok -> r.state
            is UnreachableResult.Rejected -> {
                toast(S.UNREACHABLE_INCOMPLETE, isError = true)
                return
            }
        }
        val eventId = OfflineActionQueue.newEventId()
        val audit = UnreachableProtocolStateMachine.auditPayload(closed, now, eventId)
        _state.update { it.copy(unreachable = closed, actionBusy = true) }
        viewModelScope.launch {
            when (val result = repo.closeUnreachable(order.id, audit)) {
                is RiderResult.Success -> finishUnreachable(order, synced = true)
                is RiderResult.Failure -> when (result.error) {
                    RiderError.Network -> {
                        enqueueSafely(
                            QueuedAction(
                                clientEventId = eventId,
                                orderId = order.id,
                                type = QueuedActionType.UNREACHABLE_CLOSED,
                                atEpochMs = now,
                                lat = audit.gateLat,
                                lng = audit.gateLng,
                                unreachableAudit = audit,
                            ),
                        )
                        toast(S.NETWORK_OFFLINE)
                        finishUnreachable(order, synced = false)
                    }
                    else -> {
                        _state.update { it.copy(unreachable = before, actionBusy = false) }
                        handleFailure(result.error)
                    }
                }
            }
        }
    }

    /** Penalty-free close: the trip pays its upfront payout, no cash is collected, the next drop takes focus. */
    private fun finishUnreachable(order: RiderOrder, synced: Boolean) {
        val now = clock()
        _state.update { s ->
            val base = s.earnings ?: Earnings(todayTrips = 0, todayEarnings = 0, onTimeStreak = 0)
            val trip = TripRecord(
                orderId = order.id,
                orderNumber = order.orderNumber,
                area = order.drop.area,
                completedAt = now,
                amount = order.payout,
                distanceKm = order.distanceKm,
                onTime = true,
                paymentMode = PaymentCollectedMode.PREPAID,
            )
            val earnings = base.copy(
                todayTrips = base.todayTrips + 1,
                todayEarnings = base.todayEarnings + order.payout,
                kmRiddenToday = base.kmRiddenToday + order.distanceKm,
                kmRiddenWeek = base.kmRiddenWeek + order.distanceKm,
                trips = listOf(trip) + base.trips.filterNot { it.orderId == order.id },
            )
            val batch = s.batch
            val remaining = batch?.let { b ->
                val cancelled = (BatchOrderCoordinator.apply(b, order.id, DeliveryCommand.Cancel) as? BatchResult.Ok)?.state
                    ?: BatchOrderCoordinator.remove(b, listOf(order.id))
                cancelled?.takeUnless { r -> r.slots.all { it.isClosed } }
            }
            s.withBatch(remaining).copy(
                earnings = earnings,
                unreachable = null,
                actionBusy = false,
                showPinSheet = false,
                deliveryError = null,
            )
        }
        toast(S.UNREACHABLE_CLOSED)
        updateTracking()
        loadGateNotes()
        if (synced) {
            viewModelScope.launch {
                val r = repo
                refreshEarnings(r, keepIfBehind = true)
                if (_state.value.activeOrder == null) refreshKitchenPulse(r)
            }
        }
    }

    // ------------------------------------------------------------------ v1.1 help, SOS & relay

    private fun sendEscalation(reason: EscalationReason) {
        val s = _state.value
        if (s.escalation?.state == EscalationState.SENT && s.escalation.ticketId.isEmpty()) return
        val manager = s.rider?.managerPhone.orEmpty()
        _state.update {
            it.copy(
                escalation = com.sandos.rider.data.api.ManagerEscalationStatus(
                    ticketId = "",
                    orderId = s.activeOrder?.id,
                    reason = reason,
                    state = EscalationState.SENT,
                    createdAtEpochMs = clock(),
                ),
            )
        }
        viewModelScope.launch {
            val location = currentLocation()
            val request = ManagerEscalationRequest(
                orderId = s.activeOrder?.id,
                reason = reason,
                lat = location?.lat,
                lng = location?.lng,
                branchManagerPhone = manager,
                clientEventId = OfflineActionQueue.newEventId(),
            )
            when (val result = repo.escalate(request)) {
                is RiderResult.Success -> {
                    _state.update { it.copy(escalation = result.data) }
                    val ack = result.data.acknowledgedBy
                    if (ack != null) toast(S.ESCALATE_ACK, ack) else toast(S.ESCALATE_SENT, result.data.ticketId)
                }
                is RiderResult.Failure -> {
                    _state.update { it.copy(escalation = null) }
                    handleFailure(result.error)
                }
            }
        }
    }

    private fun triggerSos() {
        val s = _state.value
        val last = s.sosSentAtMs
        if (last != null && clock() - last < SOS_DEBOUNCE_MS) return
        viewModelScope.launch {
            val location = currentLocation()
            val request = SosAlertRequest(location?.lat, location?.lng, s.activeOrder?.id, OfflineActionQueue.newEventId())
            when (val result = repo.sos(request)) {
                is RiderResult.Success -> {
                    _state.update { it.copy(sosSentAtMs = clock()) }
                    toast(S.SOS_SENT)
                }
                is RiderResult.Failure -> handleFailure(result.error)
            }
        }
    }

    private fun requestRelay(reason: BreakdownReason) {
        val s = _state.value
        val batch = s.batch ?: return toast(S.ERR_ILLEGAL_STEP, isError = true)
        val open = batch.slots.filter { !it.isClosed }
        val cod = open.filter { it.order.isCod }.sumOf { it.order.codAmount }
        val now = clock()
        val requested = when (val t = RelayHandoverEngine.reduce(s.relay ?: RelayHandoverEngine.idle(), RelayCommand.Request(reason, open.map { it.order.id }, cod), now)) {
            is RelayTransition.Ok -> t.state
            is RelayTransition.Rejected -> return toast(S.ERR_ILLEGAL_STEP, isError = true)
        }
        _state.update { it.copy(relay = requested) }
        viewModelScope.launch {
            val location = currentLocation()
            val request = BreakdownRelayRequest(
                orderId = s.activeOrder?.id ?: requested.orderIds.first(),
                orderIds = requested.orderIds,
                reason = reason,
                riderLat = location?.lat,
                riderLng = location?.lng,
                clientEventId = OfflineActionQueue.newEventId(),
            )
            when (val result = repo.requestRelay(request)) {
                is RiderResult.Success -> {
                    val current = _state.value.relay ?: return@launch
                    val t = RelayHandoverEngine.reduce(current, RelayCommand.Assigned(result.data), clock())
                    if (t is RelayTransition.Ok) {
                        _state.update { it.copy(relay = t.state) }
                        speak(VoiceCue.RELAY_ASSIGNED, extra = t.state.handoverCode)
                    }
                }
                is RiderResult.Failure -> {
                    _state.update { it.copy(relay = null) }
                    handleFailure(result.error)
                }
            }
        }
    }

    private fun confirmRelay(code: String) {
        val s = _state.value
        val relay = s.relay ?: return
        val relayId = relay.relayId ?: return
        val handedOver = when (val t = RelayHandoverEngine.reduce(relay, RelayCommand.ConfirmHandover(code), clock())) {
            is RelayTransition.Ok -> t.state
            is RelayTransition.Rejected -> return toast(
                if (t.error == RelayError.CODE_MISMATCH || t.error == RelayError.CODE_FORMAT) S.RELAY_CODE_HINT else S.ERR_ILLEGAL_STEP,
                isError = true,
            )
        }
        viewModelScope.launch {
            when (val result = repo.confirmRelay(relayId, code.trim())) {
                is RiderResult.Success -> {
                    _state.update { st ->
                        val remaining = st.batch?.let { b -> BatchOrderCoordinator.remove(b, handedOver.orderIds) }
                        st.withBatch(remaining).copy(relay = handedOver, showPinSheet = false, deliveryError = null)
                    }
                    toast(S.RELAY_DONE)
                    updateTracking()
                }
                is RiderResult.Failure -> handleFailure(result.error)
            }
        }
    }

    private fun cancelRelay() {
        val relay = _state.value.relay ?: return
        val t = RelayHandoverEngine.reduce(relay, RelayCommand.Cancel, clock())
        _state.update { it.copy(relay = if (t is RelayTransition.Ok) null else it.relay) }
    }

    // ------------------------------------------------------------------ v1.1 shift controls

    /** Offers are held back during a break (streak protected) and, when heading home, unless they lead home. */
    private fun offerAllowed(s: RiderUiState, offer: DispatchOffer): Boolean {
        val now = clock()
        if (ShiftControlsReducer.suppressesOffers(s.shift, now)) return false
        val branch = offer.order.branch
        return offer.allOrders.all { o ->
            ShiftControlsReducer.isTowardsHome(s.shift, branch.lat, branch.lng, o.drop.lat, o.drop.lng)
        }
    }

    private fun startBreak(reason: BreakReason) {
        val s = _state.value
        when (val r = ShiftControlsReducer.startBreak(s.shift, reason, clock(), hasActiveOrder = s.activeOrder != null)) {
            is ShiftResult.Ok -> {
                offerTicker?.cancel()
                offerTicker = null
                _state.update { it.copy(shift = r.state, incomingOffer = null, offerSecondsLeft = 0, available = emptyList()) }
                ensureClockTicker()
                viewModelScope.launch { repo.startBreak(BreakRequest(reason, ShiftControlsReducer.BREAK_MINUTES)) }
            }
            is ShiftResult.Rejected -> shiftErrorToast(r.error)
        }
    }

    private fun endBreak() {
        when (val r = ShiftControlsReducer.endBreak(_state.value.shift)) {
            is ShiftResult.Ok -> {
                _state.update { it.copy(shift = r.state) }
                onBreakFinished()
            }
            is ShiftResult.Rejected -> shiftErrorToast(r.error)
        }
    }

    private fun onBreakFinished() {
        viewModelScope.launch {
            val r = repo
            r.endBreak()
            if (_state.value.duty == DutyStatus.ONLINE && _state.value.activeOrder == null) loadAvailable(r)
        }
    }

    private fun setHeadingHome(enabled: Boolean) {
        when (val r = ShiftControlsReducer.setHeadingHome(_state.value.shift, enabled)) {
            is ShiftResult.Ok -> persistShift(r.state)
            is ShiftResult.Rejected -> shiftErrorToast(r.error)
        }
    }

    private fun setHomeArea(name: String, lat: Double?, lng: Double?) {
        persistShift(ShiftControlsReducer.setHomeArea(_state.value.shift, name, lat, lng))
    }

    private fun persistShift(shift: ShiftControlsState) {
        _state.update { it.copy(shift = shift) }
        updateSettings { ShiftControlsReducer.toSettings(shift, it) }
        viewModelScope.launch {
            repo.setHeadingHome(HeadingHomeRequest(shift.headingHomeEnabled, shift.homeAreaName, shift.homeLat, shift.homeLng))
        }
    }

    private fun shiftErrorToast(error: ShiftError) = when (error) {
        ShiftError.BREAK_LIMIT_REACHED -> toast(S.BREAK_LIMIT, isError = true)
        ShiftError.HOME_AREA_MISSING -> toast(S.HOME_AREA, isError = true)
        ShiftError.ACTIVE_ORDER, ShiftError.ALREADY_ON_BREAK, ShiftError.NOT_ON_BREAK -> toast(S.ERR_ILLEGAL_STEP, isError = true)
    }

    // ------------------------------------------------------------------ v1.1 earnings & pulse

    private suspend fun refreshKitchenPulse(r: RiderRepository) {
        val s = _state.value
        if (s.duty != DutyStatus.ONLINE || s.activeOrder != null) {
            if (s.kitchenPulse != null) _state.update { it.copy(kitchenPulse = null) }
            return
        }
        val result = r.kitchenPulse()
        if (result is RiderResult.Success) _state.update { if (it.activeOrder == null) it.copy(kitchenPulse = result.data) else it }
    }

    private fun setFuelRate(rate: Double) {
        if (!rate.isFinite() || rate <= 0.0 || rate > NetProfitCalculator.MAX_FUEL_RATE) {
            toast(S.ERR_GENERIC, isError = true)
            return
        }
        _state.update { it.copy(fuelRatePerKm = rate) }
        updateSettings { it.copy(fuelRatePerKm = rate) }
    }

    private fun exportStatement() {
        val s = _state.value
        if (s.statementExport == StatementExport.Working) return
        val exporter = statementExporter
        if (exporter == null) {
            _state.update { it.copy(statementExport = StatementExport.Failed) }
            toast(S.STATEMENT_FAILED, isError = true)
            return
        }
        _state.update { it.copy(statementExport = StatementExport.Working) }
        viewModelScope.launch {
            val nowDt = Instant.fromEpochMilliseconds(clock()).toLocalDateTime(TimeZone.currentSystemDefault()); val month = "${nowDt.year}-${nowDt.monthNumber.toString().padStart(2, '0')}"
            val statement = when (val result = repo.monthlyStatement(month)) {
                is RiderResult.Success -> NetProfitCalculator.applyToStatement(result.data, _state.value.fuelRatePerKm)
                is RiderResult.Failure -> {
                    _state.update { it.copy(statementExport = StatementExport.Failed) }
                    handleFailure(result.error)
                    return@launch
                }
            }
            val exported = try {
                exporter.export(statement, _state.value.lang)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            exported.fold(
                onSuccess = { uri ->
                    _state.update { it.copy(statementExport = StatementExport.Ready(uri)) }
                    toast(S.STATEMENT_READY)
                },
                onFailure = {
                    _state.update { it.copy(statementExport = StatementExport.Failed) }
                    toast(S.STATEMENT_FAILED, isError = true)
                },
            )
        }
    }

    // ------------------------------------------------------------------ v1.1 voice

    private fun speak(cue: VoiceCue, amount: Int? = null, extra: String? = null) {
        val s = _state.value
        if (!s.shift.voiceCuesEnabled) return
        try {
            voice.announce(cue, s.lang, amount, extra)
        } catch (e: Exception) {
            // Voice is a convenience; never let it break a delivery step.
        }
    }

    override fun onCleared() {
        simulator.stop()
        voice.shutdown()
        super.onCleared()
    }

    // ------------------------------------------------------------------ comms & vault

    private fun sendQuickChat(chat: QuickChat) {
        val order = _state.value.activeOrder ?: return
        val text = RiderStrings.get(_state.value.lang, chat.key)
        viewModelScope.launch {
            when (val result = repo.sendQuickMessage(order.id, QuickMessageRequest(chat.name, text))) {
                is RiderResult.Success -> toast(S.QC_SENT)
                is RiderResult.Failure -> handleFailure(result.error)
            }
        }
    }

    private fun flipLedger(orderId: String, mode: PaymentCollectedMode) {
        _state.update { s ->
            val shift = s.cashShift ?: return@update s
            val updated = CodVaultCalculator.applyToShift(shift, CodVaultCalculator.flip(shift.ledger, orderId, mode))
            s.copy(cashShift = updated, vault = CodVaultCalculator.summarize(updated.ledger, updated.thresholdAmount))
        }
    }

    // ------------------------------------------------------------------ messages & errors

    private fun toast(key: S, vararg args: Any, isError: Boolean = false) {
        showText(RiderStrings.get(_state.value.lang, key, *args), isError)
    }

    private fun showText(text: String, isError: Boolean) {
        messageCounter += 1
        val message = UiMessage(id = clock() + messageCounter, text = text, isError = isError)
        _state.update { it.copy(message = message) }
    }

    /** Runs [call], waiting out a cold-starting backend with a calm "waking up" notice (never in demo mode). */
    private suspend fun <T> withWakeUp(r: RiderRepository, call: suspend () -> RiderResult<T>): RiderResult<T> =
        if (r.isDemo) {
            call()
        } else {
            wakeUp.run(
                repo = r,
                deviceOnline = { connectivity.value },
                onWaking = { waking -> _state.update { it.copy(serverWaking = waking) } },
                call = call,
            )
        }

    /** A server that never woke up reads as "still starting", not as "no network" (the phone is online). */
    private fun wakeAwareErrorText(error: RiderError): String =
        if (!repo.isDemo && ColdStartPolicy.isWakeable(error, connectivity.value)) {
            RiderStrings.get(_state.value.lang, S.SERVER_WAKE_SLOW)
        } else {
            errorText(error)
        }

    private fun errorText(error: RiderError): String {
        val lang = _state.value.lang
        return when (error) {
            RiderError.Network -> RiderStrings.get(lang, S.NETWORK_OFFLINE)
            RiderError.Unauthorized -> RiderStrings.get(lang, S.ERR_GENERIC)
            is RiderError.Http -> error.message.ifBlank { RiderStrings.get(lang, S.ERR_GENERIC) }
            is RiderError.Rejected -> error.message.ifBlank { RiderStrings.get(lang, S.ERR_GENERIC) }
        }
    }

    private fun handleFailure(error: RiderError) {
        when (error) {
            RiderError.Unauthorized -> if (_state.value.isLoggedIn) viewModelScope.launch { logout() }
            RiderError.Network -> toast(S.NETWORK_OFFLINE, isError = true)
            is RiderError.Http, is RiderError.Rejected -> showText(errorText(error), isError = true)
        }
    }

    private val OrderStatus.isTerminal: Boolean
        get() = this == OrderStatus.DELIVERED || this == OrderStatus.CANCELLED

    companion object {
        private const val DEMO_STAFF_CODE = "DEMO-RIDER"
        private const val DEMO_PIN = "0000"
        private const val DEMO_SWITCH_TIMEOUT_MS = 5_000L
        private const val LOGOUT_DUTY_TIMEOUT_MS = 3_000L
        private const val BREAK_WARNING_SEC = 60
        private const val SOS_DEBOUNCE_MS = 10_000L
        private const val MAX_GATE_NOTE_CHARS = 160
        private const val UNREACHABLE_PING_PRESET = "UNREACHABLE_PING"
        /** Demo only: the unreachable protocol opens 4:30 into its 5-minute timer. */
        private const val DEMO_UNREACHABLE_HEAD_START_MS = 270_000L


    }
}
