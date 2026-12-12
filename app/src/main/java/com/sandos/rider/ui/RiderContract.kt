package com.sandos.rider.ui

import com.sandos.rider.data.api.CashShift
import com.sandos.rider.data.api.DispatchOffer
import com.sandos.rider.data.api.DutyStatus
import com.sandos.rider.data.api.Earnings
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.RejectReason
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.data.api.RiderProfile
import com.sandos.rider.domain.DeliveryContext
import com.sandos.rider.domain.DeliveryError
import com.sandos.rider.domain.VaultSummary
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.QuickChat

/*
 * The single UI contract between RiderViewModel and every screen.
 * Screens are stateless: `(state: RiderUiState, onAction: (RiderAction) -> Unit)`.
 * Android intents (dial, navigate, settings) are fired directly from composables.
 */

enum class RiderTab { HOME, ACTIVE, CASH, EARNINGS, PROFILE }

data class AuthUiState(
    val otpSent: Boolean = false,
    val phone: String = "",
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
    val showPinSheet: Boolean = false,
    val actionBusy: Boolean = false,
    /** Set briefly after a delivery completes (payout earned) for the success moment. */
    val lastDeliveredPayout: Int? = null,

    val cashShift: CashShift? = null,
    val vault: VaultSummary? = null,
    val earnings: Earnings? = null,

    val networkOnline: Boolean = true,
    val pendingSyncCount: Int = 0,
    val message: UiMessage? = null,
)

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
    data class AttachProofPhoto(val uri: String) : RiderAction
    data class SelectPayment(val mode: PaymentCollectedMode) : RiderAction
    data object CompleteDelivery : RiderAction
    data class SendQuickChat(val chat: QuickChat) : RiderAction

    // cash vault
    data class FlipLedgerMode(val orderId: String, val mode: PaymentCollectedMode) : RiderAction

    data object DismissMessage : RiderAction
    data object DismissDeliveredBanner : RiderAction
}
