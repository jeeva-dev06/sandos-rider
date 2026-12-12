package com.sandos.rider.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.sandos.rider.data.api.ArrivedRequest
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
import com.sandos.rider.di.AppContainer
import com.sandos.rider.domain.CodVaultCalculator
import com.sandos.rider.domain.DeliveryCommand
import com.sandos.rider.domain.DeliveryContext
import com.sandos.rider.domain.DeliveryStateMachine
import com.sandos.rider.domain.Transition
import com.sandos.rider.i18n.QuickChat
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.location.AdaptiveLocationPolicy
import com.sandos.rider.location.TrackingController
import com.sandos.rider.location.TrackingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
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
    private val clock: () -> Long = System::currentTimeMillis,
    private val locationProvider: suspend () -> GeoPoint? = { null },
) : ViewModel() {

    private val _state = MutableStateFlow(RiderUiState())
    val state: StateFlow<RiderUiState> = _state.asStateFlow()

    private val repo: RiderRepository get() = repositories.value

    private var messageCounter = 0L
    private var offerTicker: Job? = null
    private var sessionChecked = false
    private var loggingOut = false

    init {
        viewModelScope.launch {
            var previousDemo: Boolean? = null
            settings.settings.collect { s ->
                _state.update {
                    it.copy(
                        settingsLoaded = true,
                        lang = s.lang,
                        darkMode = s.darkMode,
                        demoMode = s.demoMode,
                        serverUrl = s.serverUrl,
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
            connectivity.collect { online -> _state.update { it.copy(networkOnline = online) } }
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
    }

    // ------------------------------------------------------------------ dispatch

    fun dispatch(action: RiderAction) {
        when (action) {
            // settings
            RiderAction.ToggleLanguage -> updateSettings { it.copy(lang = it.lang.toggled()) }
            is RiderAction.SetDarkMode -> updateSettings { it.copy(darkMode = action.dark) }
            is RiderAction.SetDemoMode -> updateSettings { it.copy(demoMode = action.enabled) }
            is RiderAction.SetServerUrl -> updateSettings { it.copy(serverUrl = action.url.trim()) }

            // auth
            is RiderAction.RequestOtp -> requestOtp(action.phone)
            is RiderAction.VerifyOtp -> login { r -> r.verifyOtp(action.phone, action.otp) }
            is RiderAction.StaffLogin -> login { r -> r.staffLogin(action.staffCode, action.pin) }
            RiderAction.EditPhone -> _state.update { it.copy(auth = it.auth.copy(otpSent = false, error = null, loading = false)) }
            RiderAction.StartDemo -> startDemo()
            RiderAction.Logout -> viewModelScope.launch { logout() }

            // duty & dispatch
            RiderAction.ToggleDuty -> toggleDuty()
            is RiderAction.AcceptOffer -> acceptOffer(action.offerId)
            is RiderAction.DeclineOffer -> declineOffer(action.offerId, action.reason)
            RiderAction.Refresh -> if (_state.value.isLoggedIn) viewModelScope.launch { refreshAll(userInitiated = true) }

            // delivery lifecycle
            RiderAction.ReachedKitchen -> applyLocal(DeliveryCommand.ReachKitchen)
            is RiderAction.ToggleBagItem -> applyLocal(DeliveryCommand.ToggleItem(action.itemId))
            RiderAction.ConfirmBag -> applyLocal(DeliveryCommand.ConfirmBag)
            RiderAction.ConfirmPickup -> serverStep(DeliveryCommand.PickUp, QueuedActionType.PICKED_UP)
            RiderAction.ConfirmArrived -> serverStep(DeliveryCommand.Arrive, QueuedActionType.ARRIVED)
            RiderAction.OpenPinSheet -> _state.update {
                if (it.delivery?.status == OrderStatus.ARRIVED_AT_DROP) it.copy(showPinSheet = true) else it
            }
            RiderAction.DismissPinSheet -> _state.update { it.copy(showPinSheet = false) }
            is RiderAction.EnterPin -> applyLocal(DeliveryCommand.EnterPin(action.pin))
            is RiderAction.AttachProofPhoto -> applyLocal(DeliveryCommand.AttachPhoto(action.uri))
            is RiderAction.SelectPayment -> applyLocal(DeliveryCommand.CollectPayment(action.mode))
            RiderAction.CompleteDelivery -> serverStep(DeliveryCommand.Complete, QueuedActionType.DELIVERED)
            is RiderAction.SendQuickChat -> sendQuickChat(action.chat)

            // cash vault
            is RiderAction.FlipLedgerMode -> flipLedger(action.orderId, action.mode)

            RiderAction.DismissMessage -> _state.update { it.copy(message = null) }
            RiderAction.DismissDeliveredBanner -> _state.update { it.copy(lastDeliveredPayout = null) }
        }
    }

    // ------------------------------------------------------------------ settings

    private fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settings.update(transform) }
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
        viewModelScope.launch { refreshAll(userInitiated = false) }
    }

    private fun requestOtp(phone: String) {
        if (_state.value.auth.loading) return
        _state.update { it.copy(auth = it.auth.copy(loading = true, error = null, phone = phone)) }
        viewModelScope.launch {
            when (val r = repo.requestOtp(phone)) {
                is RiderResult.Success -> _state.update {
                    it.copy(auth = it.auth.copy(otpSent = true, phone = phone, loading = false, error = null))
                }
                is RiderResult.Failure -> _state.update {
                    it.copy(auth = it.auth.copy(loading = false, error = errorText(r.error)))
                }
            }
        }
    }

    private fun login(call: suspend (RiderRepository) -> RiderResult<LoginResponse>) {
        if (_state.value.auth.loading) return
        _state.update { it.copy(auth = it.auth.copy(loading = true, error = null)) }
        viewModelScope.launch {
            val r = repo
            when (val result = call(r)) {
                is RiderResult.Success -> onLoginSuccess(result.data, demo = r.isDemo)
                is RiderResult.Failure -> _state.update {
                    it.copy(auth = it.auth.copy(loading = false, error = errorText(result.error)))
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
                )
            }
        } finally {
            loggingOut = false
        }
    }

    // ------------------------------------------------------------------ refresh

    private suspend fun refreshAll(userInitiated: Boolean) {
        val r = repo
        val errors = listOfNotNull(
            refreshEarnings(r),
            refreshCashShift(r),
            refreshActiveOrders(r),
        )
        if (_state.value.duty == DutyStatus.ONLINE && _state.value.activeOrder == null) loadAvailable(r)
        updateTracking()
        val error = errors.firstOrNull { it == RiderError.Unauthorized } ?: errors.firstOrNull() ?: return
        if (error == RiderError.Unauthorized || userInitiated || error == RiderError.Network) handleFailure(error)
    }

    /** @param keepIfBehind trips count the optimistic local value already reflects; a staler server read is ignored. */
    private suspend fun refreshEarnings(r: RiderRepository, keepIfBehind: Boolean = false): RiderError? =
        when (val result = r.earnings()) {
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
                val order = result.data.firstOrNull { !it.status.isTerminal }
                if (order != null) {
                    _state.update { s ->
                        val ctx = contextFor(order, s.delivery)
                        s.copy(
                            activeOrder = order.copy(status = ctx.status),
                            delivery = ctx,
                            duty = DutyStatus.ONLINE,
                            onlineSinceMs = s.onlineSinceMs ?: clock(),
                        )
                    }
                } else if (localIdBefore != null) {
                    val hasPending = offlineQueue.pending.value.any { it.orderId == localIdBefore }
                    if (!hasPending) {
                        _state.update { s ->
                            if (s.activeOrder?.id == localIdBefore) {
                                s.copy(activeOrder = null, delivery = null, deliveryError = null, showPinSheet = false)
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
                        .filter { it.offerId != incomingId && it.order.id != s.activeOrder?.id }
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
            when (val result = r.setDuty(goOnline, rider.branch.id)) {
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
                    if (duty == DutyStatus.ONLINE) loadAvailable(r)
                }
                is RiderResult.Failure -> {
                    _state.update { it.copy(dutyBusy = false) }
                    handleFailure(result.error)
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
        }
    }

    private fun onKitchenUpdate(update: RiderEvent.KitchenUpdate) {
        fun RiderOrder.patched(): RiderOrder =
            if (id == update.orderId) {
                copy(kitchenStatus = update.kitchenStatus, kitchenStage = update.kitchenStage, kitchenEtaSec = update.kitchenEtaSec)
            } else this
        _state.update { s ->
            s.copy(
                activeOrder = s.activeOrder?.patched(),
                incomingOffer = s.incomingOffer?.let { it.copy(order = it.order.patched()) },
                available = s.available.map { it.copy(order = it.order.patched()) },
            )
        }
    }

    private fun onOffer(offer: DispatchOffer) {
        val s = _state.value
        if (s.incomingOffer?.offerId == offer.offerId || s.activeOrder?.id == offer.order.id) return
        if (s.duty == DutyStatus.ONLINE && s.activeOrder == null && s.incomingOffer == null) {
            _state.update {
                it.copy(
                    incomingOffer = offer,
                    offerSecondsLeft = offer.expiresInSec.coerceAtLeast(1),
                    available = it.available.filterNot { a -> a.offerId == offer.offerId },
                )
            }
            startOfferTicker(offer.offerId)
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
        val s = _state.value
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
                    it.copy(activeOrder = null, delivery = null, deliveryError = null, showPinSheet = false, actionBusy = false)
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
                    val ctx = contextFor(order, it.delivery)
                    it.copy(activeOrder = order.copy(status = ctx.status), delivery = ctx)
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
        if (s.activeOrder?.id != orderId) return
        _state.update {
            val cancelled = it.delivery?.let { ctx -> DeliveryStateMachine.reduce(ctx, DeliveryCommand.Cancel).context }
            it.copy(delivery = cancelled)
        }
        _state.update {
            it.copy(activeOrder = null, delivery = null, deliveryError = null, showPinSheet = false, actionBusy = false)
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
            when (val result = repo.accept(offer.order.id)) {
                is RiderResult.Success -> {
                    val order = result.data
                    if (_state.value.incomingOffer?.offerId == offerId) {
                        offerTicker?.cancel()
                        offerTicker = null
                    }
                    _state.update {
                        val incomingGone = it.incomingOffer?.offerId == offerId
                        it.copy(
                            activeOrder = order,
                            delivery = contextFor(order, null),
                            deliveryError = null,
                            showPinSheet = false,
                            actionBusy = false,
                            incomingOffer = if (incomingGone) null else it.incomingOffer,
                            offerSecondsLeft = if (incomingGone) 0 else it.offerSecondsLeft,
                            available = it.available.filterNot { a -> a.offerId == offerId || a.order.id == order.id },
                            duty = DutyStatus.ONLINE,
                            onlineSinceMs = it.onlineSinceMs ?: clock(),
                        )
                    }
                    updateTracking()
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
        val ctx = s.delivery ?: return
        val order = s.activeOrder ?: return
        when (val t = DeliveryStateMachine.reduce(ctx, command)) {
            is Transition.Rejected -> _state.update { it.copy(delivery = t.context, deliveryError = t.error) }
            is Transition.Ok -> _state.update {
                it.copy(delivery = t.context, deliveryError = null, activeOrder = order.copy(status = t.context.status))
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
        val ctx = when (val t = DeliveryStateMachine.reduce(prevCtx, command)) {
            is Transition.Rejected -> {
                _state.update { it.copy(delivery = t.context, deliveryError = t.error) }
                return
            }
            is Transition.Ok -> t.context
        }
        val optimistic = prevOrder.copy(status = ctx.status)
        _state.update { it.copy(delivery = ctx, activeOrder = optimistic, deliveryError = null, actionBusy = true) }

        viewModelScope.launch {
            val eventId = OfflineActionQueue.newEventId()
            val location = currentLocation()
            val now = clock()
            val collectedMode = ctx.collectedMode
                ?: if (prevOrder.isCod) PaymentCollectedMode.COD_CASH else PaymentCollectedMode.PREPAID
            val collectedAmount = if (prevOrder.isCod) prevOrder.codAmount else 0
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
                    ),
                )
            }
            when (result) {
                is RiderResult.Success -> {
                    if (type == QueuedActionType.DELIVERED) {
                        finishDelivery(optimistic, ctx, synced = true)
                    } else {
                        val server = result.data
                        _state.update {
                            val merged = if (server.id == prevOrder.id && it.activeOrder?.id == prevOrder.id) {
                                server.copy(status = it.delivery?.status ?: ctx.status)
                            } else it.activeOrder
                            it.copy(activeOrder = merged, actionBusy = false)
                        }
                        updateTracking()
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
                            ),
                        )
                        toast(S.NETWORK_OFFLINE)
                        if (type == QueuedActionType.DELIVERED) {
                            finishDelivery(optimistic, ctx, synced = false)
                        } else {
                            _state.update { it.copy(actionBusy = false) }
                            updateTracking()
                        }
                    }
                    else -> {
                        _state.update {
                            if (it.activeOrder?.id == prevOrder.id) {
                                it.copy(activeOrder = prevOrder, delivery = prevCtx, actionBusy = false)
                            } else it.copy(actionBusy = false)
                        }
                        updateTracking()
                        handleFailure(result.error)
                    }
                }
            }
        }
    }

    /** Books the completed trip locally (COD vault + earnings) and returns the rider to the idle state. */
    private fun finishDelivery(order: RiderOrder, ctx: DeliveryContext, synced: Boolean) {
        val now = clock()
        val onTime = order.promisedBy == 0L || now <= order.promisedBy
        val collectedMode = ctx.collectedMode
            ?: if (order.isCod) PaymentCollectedMode.COD_CASH else PaymentCollectedMode.PREPAID
        _state.update { s ->
            var shift: CashShift? = s.cashShift
            var vault = s.vault
            if (order.isCod && shift != null) {
                val entry = CodLedgerEntry(
                    orderId = order.id,
                    orderNumber = order.orderNumber,
                    customerName = order.customer.name,
                    amount = order.codAmount,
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
                amount = order.payout,
                distanceKm = order.distanceKm,
                onTime = onTime,
                paymentMode = collectedMode,
            )
            val base = s.earnings ?: Earnings(todayTrips = 0, todayEarnings = 0, onTimeStreak = 0)
            val earnings = base.copy(
                todayTrips = base.todayTrips + 1,
                todayEarnings = base.todayEarnings + order.payout,
                onTimeStreak = if (onTime) base.onTimeStreak + 1 else 0,
                trips = listOf(trip) + base.trips.filterNot { it.orderId == order.id },
            )
            s.copy(
                cashShift = shift,
                vault = vault,
                earnings = earnings,
                lastDeliveredPayout = order.payout,
                activeOrder = null,
                delivery = null,
                deliveryError = null,
                showPinSheet = false,
                actionBusy = false,
            )
        }
        updateTracking()
        if (synced) {
            viewModelScope.launch {
                val r = repo
                refreshEarnings(r, keepIfBehind = true)
                refreshCashShift(r, mustContainOrderId = if (order.isCod) order.id else null)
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

    private suspend fun currentLocation(): GeoPoint? = try {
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
        if (prev != null && order.status.ordinal <= prev.status.ordinal) {
            return prev.copy(pinSha256 = prev.pinSha256 ?: order.deliveryPinSha256)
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
                proofPhotoUri = prev.proofPhotoUri,
                collectedMode = prev.collectedMode ?: ctx.collectedMode,
            )
        }
        return ctx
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

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                RiderViewModel(
                    settings = container.settings,
                    repositories = container.repository,
                    tokenStore = container.tokenStore,
                    offlineQueue = container.offlineQueue,
                    connectivity = container.connectivity.isOnline,
                    tracking = container.tracking,
                    locationProvider = { container.lastKnownLocation() },
                )
            }
        }
    }
}
