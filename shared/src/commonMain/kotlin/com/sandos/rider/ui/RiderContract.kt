package com.sandos.rider.ui

import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.BreakReason
import com.sandos.rider.data.api.BreakdownReason
import com.sandos.rider.data.api.CashShift
import com.sandos.rider.data.api.EscalationReason
import com.sandos.rider.data.api.GateNote
import com.sandos.rider.data.api.GateTag
import com.sandos.rider.data.api.KitchenReturnPulse
import com.sandos.rider.data.api.ManagerEscalationStatus
import com.sandos.rider.data.api.ShiftControlsState
import com.sandos.rider.data.api.UnreachableResolution
import com.sandos.rider.data.api.DispatchOffer
import com.sandos.rider.data.api.DutyStatus
import com.sandos.rider.data.api.Earnings
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.RejectReason
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.data.api.RiderProfile
import com.sandos.rider.domain.BatchState
import com.sandos.rider.domain.DeliveryContext
import com.sandos.rider.domain.DoorstepUpiState
import com.sandos.rider.domain.NetProfit
import com.sandos.rider.domain.RelayState
import com.sandos.rider.domain.UnreachableState
import com.sandos.rider.domain.WaitPayStatus
import com.sandos.rider.domain.DeliveryError
import com.sandos.rider.domain.VaultSummary
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.QuickChat
import com.sandos.rider.location.SimulatorUiState

/*
 * The single UI contract between RiderViewModel and every screen.
 * Screens are stateless: `(state: RiderUiState, onAction: (RiderAction) -> Unit)`.
 * Android intents (dial, navigate, settings) are fired directly from composables.
 */

enum class RiderTab { HOME, ACTIVE, CASH, EARNINGS, PROFILE }

data class AuthUiState(
    val otpSent: Boolean = false,
    val phone: String = "",
    val devOtp: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

/** Computed by the root from Android APIs and handed to Profile / Home. */
data class PermissionHealth(
    val fineLocation: Boolean = false,
    val backgroundLocation: Boolean = false,
    val notifications: Boolean = false,
    val batteryUnrestricted: Boolean = false,
)

data class UiMessage(val id: Long, val text: String, val isError: Boolean = false)

data class RiderUiState(
    val settingsLoaded: Boolean = false,
    val lang: Lang = Lang.EN,
    val darkMode: Boolean = true,
    val demoMode: Boolean = false,
    val serverUrl: String = "",
    val isLoggedIn: Boolean = false,
    val rider: RiderProfile? = null,
    val auth: AuthUiState = AuthUiState(),

    val duty: DutyStatus = DutyStatus.OFFLINE,
    val dutyBusy: Boolean = false,
    val onlineSinceMs: Long? = null,

    /** High-urgency offer currently shown full-screen, with a live countdown. */
    val incomingOffer: DispatchOffer? = null,
    val offerSecondsLeft: Int = 0,
    val available: List<DispatchOffer> = emptyList(),

    val activeOrder: RiderOrder? = null,
    /** Delivery state-machine context for [activeOrder]. */
    val delivery: DeliveryContext? = null,
    val deliveryError: DeliveryError? = null,
    /** Exact server error shown inline on the doorstep PIN sheet when completion fails. */
    val pinSubmitError: String? = null,
    /** Increments on each PIN rejection so shake and haptic feedback re-fire every attempt. */
    val pinErrorSeq: Int = 0,
    val showPinSheet: Boolean = false,
    /** v2.1.0: Razorpay doorstep UPI QR for the active COD order (null until the rider picks UPI). */
    val doorstepUpi: DoorstepUpiState? = null,
    val actionBusy: Boolean = false,
    /** Set briefly after a delivery completes (payout earned) for the success moment. */
    val lastDeliveredPayout: Int? = null,

    val cashShift: CashShift? = null,
    val vault: VaultSummary? = null,
    val earnings: Earnings? = null,

    val networkOnline: Boolean = true,
    /** The backend is cold-starting (timeouts / 502-504 while the phone is online): calm notice + retry with backoff. */
    val serverWaking: Boolean = false,
    val pendingSyncCount: Int = 0,
    val message: UiMessage? = null,

    // =========================================================== v1.1
    /** Wall clock for countdowns (break, wait-pay, unreachable); ticks every second while one is running. */
    val nowMs: Long = 0,
    /** 1–2 active orders. [activeOrder]/[delivery] always mirror the focused slot. */
    val batch: BatchState? = null,
    /** Live counter wait-pay of the focused order (null before reaching the counter). */
    val waitPay: WaitPayStatus? = null,
    /** Verified gate notes for the focused drop's building. */
    val gateNotes: List<GateNote> = emptyList(),
    val unreachable: UnreachableState? = null,
    val escalation: ManagerEscalationStatus? = null,
    /** Bike-breakdown bag relay; null when no relay is in progress. */
    val relay: RelayState? = null,
    val sosSentAtMs: Long? = null,
    val shift: ShiftControlsState = ShiftControlsState(),
    /** Rain lock: blocks ghost touches until a deliberate press-and-hold. */
    val screenLocked: Boolean = false,
    val kitchenPulse: KitchenReturnPulse? = null,
    val fuelRatePerKm: Double = 2.5,
    /** Today's net take-home (gross − km × fuel rate). */
    val netProfitToday: NetProfit? = null,
    val netProfitWeek: NetProfit? = null,
    val statementExport: StatementExport = StatementExport.Idle,

    // =========================================================== v2.0
    val dailyGoalNet: Int = 800,
    val autoSunlightMode: Boolean = false,
    val keepScreenOnActive: Boolean = true,
    val selectedChartDayIndex: Int? = null,
    val riderLocation: GeoPoint? = null,

    // =========================================================== v2.2.1
    /** Profile -> Developer: Dev Route Simulator (Test GPS) toggle. */
    val devRouteSimulator: Boolean = false,
    /** Live state of the dev route simulator (inactive unless the toggle is on and a ride was started). */
    val simulator: SimulatorUiState = SimulatorUiState(),
)

sealed interface StatementExport {
    data object Idle : StatementExport
    data object Working : StatementExport
    /** content:// URI from the statements FileProvider, ready for ACTION_SEND. */
    data class Ready(val uri: String) : StatementExport
    data object Failed : StatementExport
}

sealed interface RiderAction {
    // settings
    data object ToggleLanguage : RiderAction
    data class SetDarkMode(val dark: Boolean) : RiderAction
    data class SetDemoMode(val enabled: Boolean) : RiderAction
    data class SetServerUrl(val url: String) : RiderAction

    // auth
    data class RequestOtp(val phone: String) : RiderAction
    data class VerifyOtp(val phone: String, val otp: String) : RiderAction
    data class StaffLogin(val staffCode: String, val pin: String) : RiderAction
    data object EditPhone : RiderAction
    data object StartDemo : RiderAction
    data object Logout : RiderAction

    // duty & dispatch
    data object ToggleDuty : RiderAction
    data class AcceptOffer(val offerId: String) : RiderAction
    data class DeclineOffer(val offerId: String, val reason: RejectReason) : RiderAction
    data object Refresh : RiderAction

    // delivery lifecycle
    data object ReachedKitchen : RiderAction
    data class ToggleBagItem(val itemId: String) : RiderAction
    data object ConfirmBag : RiderAction
    data object ConfirmPickup : RiderAction
    data object ConfirmArrived : RiderAction
    data object OpenPinSheet : RiderAction
    data object DismissPinSheet : RiderAction
    /** Full 4-digit PIN once all boxes are filled. */
    data class EnterPin(val pin: String) : RiderAction
    data object ClearPin : RiderAction
    data class AttachProofPhoto(val uri: String) : RiderAction
    data class SelectPayment(val mode: PaymentCollectedMode) : RiderAction
    data object CompleteDelivery : RiderAction
    /** v2.1.0: the PIN sheet is on screen (true) or closed / app backgrounded (false); gates status polling. */
    data class DoorstepUpiVisible(val visible: Boolean) : RiderAction
    /** v2.1.0: ask the backend for a fresh doorstep QR (after a failure or an expired QR). */
    data object RetryDoorstepQr : RiderAction
    data class SendQuickChat(val chat: QuickChat) : RiderAction

    // cash vault
    data class FlipLedgerMode(val orderId: String, val mode: PaymentCollectedMode) : RiderAction

    data object DismissMessage : RiderAction
    data object DismissDeliveredBanner : RiderAction

    // =========================================================== v1.1
    // corridor batch
    data class FocusOrder(val orderId: String) : RiderAction
    data class VerifyBagColor(val orderId: String, val color: BagColorTag) : RiderAction
    data class SetNextDrop(val orderId: String) : RiderAction

    // customer unreachable protocol (focused order)
    data object StartUnreachable : RiderAction
    data object LogUnreachableCall : RiderAction
    data object SendUnreachablePing : RiderAction
    /** GPS is stamped by the view-model at capture time. */
    data class AttachGatePhoto(val uri: String) : RiderAction
    data class CloseUnreachable(val resolution: UnreachableResolution) : RiderAction
    data object CancelUnreachable : RiderAction

    // gate notes
    data class SaveGateNote(val tags: List<GateTag>, val note: String) : RiderAction

    // help, SOS & relay
    data class SendEscalation(val reason: EscalationReason) : RiderAction
    data object TriggerSos : RiderAction
    data class RequestRelay(val reason: BreakdownReason) : RiderAction
    data class ConfirmRelayHandover(val code: String) : RiderAction
    data object CancelRelay : RiderAction
    data object DismissRelay : RiderAction

    // shift controls
    data class StartBreak(val reason: BreakReason) : RiderAction
    data object EndBreak : RiderAction
    data class SetHeadingHome(val enabled: Boolean) : RiderAction
    data class SetHomeArea(val name: String, val lat: Double? = null, val lng: Double? = null) : RiderAction
    data class SetRainGloveMode(val enabled: Boolean) : RiderAction
    data class SetVoiceCues(val enabled: Boolean) : RiderAction
    data class SetScreenLocked(val locked: Boolean) : RiderAction

    // earnings
    data class SetFuelRate(val ratePerKm: Double) : RiderAction
    data object ExportMonthlyStatement : RiderAction
    data object StatementHandled : RiderAction

    // v2.0 cockpit & intelligence
    data class SetDailyGoal(val targetNet: Int) : RiderAction
    data class SetAutoSunlight(val enabled: Boolean) : RiderAction
    data class SetKeepScreenOn(val enabled: Boolean) : RiderAction
    data class SelectEarningsDay(val index: Int) : RiderAction
    data object TestVoiceCue : RiderAction
    data object RefreshLocation : RiderAction

    // v2.2.1 dev route simulator (Profile -> Developer -> Dev Route Simulator)
    data class SetDevRouteSimulator(val enabled: Boolean) : RiderAction
    /** ▶ Simulate / ⏸ Pause on the active delivery map. */
    data object SimulatorPlayPause : RiderAction
    /** 1x -> 3x -> 6x speed chip. */
    data object SimulatorCycleSpeed : RiderAction
    /** ↺ Reset: restart the current leg from its start (SANDOS Thoraipakkam when en route). */
    data object SimulatorReset : RiderAction
}
