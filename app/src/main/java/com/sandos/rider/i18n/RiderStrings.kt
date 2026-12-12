package com.sandos.rider.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import java.util.Locale

/** App language. Persisted by settings; toggled with the `EN | த` switch. */
enum class Lang(val code: String, val shortLabel: String) {
    EN("en", "EN"),
    TA("ta", "த");

    fun toggled(): Lang = if (this == EN) TA else EN
}

val LocalLang = compositionLocalOf { Lang.EN }

/**
 * Central EN + Chennai Tamil dictionary. Each key carries both languages so parity is
 * enforced at compile time; format args use java.util.Formatter (%s, %d).
 * Screen-specific one-off copy may use [bi] at the call site instead.
 */
enum class S(val en: String, val ta: String) {
    // --- brand / common
    APP_NAME("Sandos Rider", "Sandos Rider"),
    LANG_TOGGLE("EN | த", "EN | த"),
    OK("OK", "சரி"),
    CANCEL("Cancel", "வேண்டாம்"),
    CLOSE("Close", "மூடு"),
    RETRY("Retry", "மறுபடி முயற்சி"),
    REFRESH("Refresh", "புதுப்பி"),
    LOADING("Loading…", "லோட் ஆகுது…"),
    DONE("Done", "முடிஞ்சது"),
    CONTINUE("Continue", "தொடரு"),

    // --- navigation
    TAB_HOME("Home", "முகப்பு"),
    TAB_ACTIVE("Active", "டெலிவரி"),
    TAB_CASH("Cash Vault", "கேஷ் பெட்டி"),
    TAB_EARNINGS("Earnings", "வருமானம்"),
    TAB_PROFILE("Profile", "ப்ரொஃபைல்"),

    // --- auth
    LOGIN_TITLE("Ride with Sandos", "Sandos கூட ride பண்ணுங்க"),
    LOGIN_SUBTITLE("Fast pickups. Clear payouts. Every order.", "Fast pickup. Clear payout. ஒவ்வொரு order-உம்."),
    LOGIN_PHONE("Mobile number", "மொபைல் நம்பர்"),
    LOGIN_SEND_OTP("Send OTP", "OTP அனுப்பு"),
    LOGIN_OTP("Enter 6-digit OTP", "6 இலக்க OTP போடுங்க"),
    LOGIN_VERIFY("Verify & Start", "சரிபார்த்து ஆரம்பி"),
    LOGIN_STAFF("Staff login", "Staff login"),
    LOGIN_RIDER("Rider OTP", "Rider OTP"),
    LOGIN_STAFF_CODE("Staff code", "Staff code"),
    LOGIN_STAFF_PIN("Staff PIN", "Staff PIN"),
    LOGIN_SIGN_IN("Sign in", "உள்ளே போ"),
    LOGIN_TRY_DEMO("Try Demo Mode", "Demo Mode பாருங்க"),
    LOGIN_DEMO_HINT("Simulated Chennai OMR deliveries, no server needed", "Server இல்லாம Chennai OMR demo delivery"),
    LOGOUT("Log out", "வெளியேறு"),

    // --- duty
    ONLINE("Online", "ஆன்லைன்"),
    OFFLINE("Offline", "ஆஃப்லைன்"),
    GO_ONLINE("Go Online", "ஆன்லைன் போ"),
    GO_OFFLINE("Go Offline", "ஆஃப்லைன் போ"),
    SOS("SOS", "SOS"),
    SOS_CALL_MANAGER("Call branch manager", "Branch manager-க்கு call"),
    WAITING_FOR_ORDERS("Looking for orders near you…", "பக்கத்துல order தேடுறோம்…"),
    OFFLINE_HINT("You're offline. Go online to get orders.", "நீங்க ஆஃப்லைன். Order வர ஆன்லைன் போங்க."),
    TODAY_SNAPSHOT("Today", "இன்னைக்கு"),
    STAT_TRIPS("Trips", "ட்ரிப்ஸ்"),
    STAT_EARNINGS("Earnings", "வருமானம்"),
    STAT_COD_HELD("COD Held", "கையில் COD"),
    ON_TIME_STREAK("On-time streak", "On-time streak"),
    STREAK_PROGRESS("%d of %d on time", "%d / %d சரியான நேரத்துல"),
    AVAILABLE_ORDERS("Available orders", "கிடைக்கும் orders"),
    ASSIGNED_ORDER("Your order", "உங்க order"),

    // --- kitchen (KDS)
    KDS_QUEUED("In queue", "வரிசையில"),
    KDS_PREPARING("Preparing", "சமைக்கிறாங்க"),
    KDS_PACKING("Packing", "பேக் பண்றாங்க"),
    KDS_READY("READY AT COUNTER", "கவுண்டர்ல ரெடி"),
    KDS_READY_IN("Ready in %d min", "%d நிமிஷத்துல ரெடி"),

    // --- offer
    OFFER_NEW("New delivery offer", "புது delivery offer"),
    OFFER_ACCEPT("Accept", "ஏத்துக்கோ"),
    OFFER_DECLINE("Decline", "வேண்டாம்"),
    OFFER_SWIPE_ACCEPT("Swipe to accept", "Swipe பண்ணி ஏத்துக்கோ"),
    OFFER_EXPIRED("Offer expired", "Offer முடிஞ்சு போச்சு"),
    OFFER_ITEMS("%d items", "%d items"),
    OFFER_PICKUP_AWAY("%s to pickup", "Pickup-க்கு %s"),
    REJECT_TOO_FAR("Too far", "ரொம்ப தூரம்"),
    REJECT_VEHICLE("Vehicle issue", "வண்டி பிரச்சனை"),
    REJECT_BREAK("On break", "Break-ல இருக்கேன்"),
    REJECT_LOW_PAY("Low payout", "Payout கம்மி"),
    REJECT_OTHER("Other", "வேற காரணம்"),

    // --- delivery stepper
    STEP_PICKUP("Pickup", "Pickup"),
    STEP_EN_ROUTE("En Route", "போயிட்டு இருக்கேன்"),
    STEP_AT_DOOR("At Door", "வாசல்ல"),
    STEP_DONE("Done", "முடிஞ்சது"),
    SLIDE_REACHED_COUNTER("Slide · Reached counter", "Slide · கவுண்டர் வந்தாச்சு"),
    SLIDE_PICKED_UP("Slide · Picked up order", "Slide · Order எடுத்தாச்சு"),
    SLIDE_ARRIVED("Slide · Arrived at drop", "Slide · Drop வந்தாச்சு"),
    SLIDE_DELIVER("Slide · Complete delivery", "Slide · Delivery முடி"),
    NO_ACTIVE_ORDER("No active delivery", "இப்போ delivery இல்ல"),
    BAG_CHECK("Bag check", "பை சரிபார்ப்பு"),
    BAG_CHECK_HINT("Tick every item before leaving the counter", "கவுண்டர் விட்டு போறதுக்கு முன்னாடி எல்லாத்தையும் tick பண்ணுங்க"),
    BAG_CONFIRM("Bag verified", "பை சரியா இருக்கு"),
    FREE_OFFER("FREE OFFER", "இலவச OFFER"),
    NO_CUTLERY("NO CUTLERY", "ஸ்பூன் வேண்டாம்"),
    FRAGILE_DRINK("FRAGILE DRINK", "ட்ரிங்க் ஜாக்கிரதை"),
    HOT_FOOD("HOT FOOD", "சூடான சாப்பாடு"),
    COD_COLLECT("COD · Collect %s", "COD · %s வாங்குங்க"),
    PREPAID("PREPAID", "PREPAID"),
    PRESET_LEAVE_AT_GATE("Leave at gate", "கேட்ல வச்சிடுங்க"),
    PRESET_DONT_RING("Don't ring bell", "பெல் அடிக்காதீங்க"),
    PRESET_CALL_ON_ARRIVAL("Call on arrival", "வந்ததும் call பண்ணுங்க"),
    PRESET_SECURITY("Leave with security", "Security கிட்ட குடுங்க"),
    PRESET_CONTACTLESS("Contactless", "Contactless"),

    // --- comms
    NAVIGATE("Navigate", "வழி காட்டு"),
    CALL_CUSTOMER("Call customer", "Customer-க்கு call"),
    QC_AT_GATE("I'm at the gate", "Gate la iruken"),
    QC_REACHED("Reached your location", "உங்க இடத்துக்கு வந்துட்டேன்"),
    QC_FIVE_MIN("5 mins away", "5 நிமிஷத்துல வந்துடுவேன்"),
    QC_ON_THE_WAY("On the way with your order", "உங்க order-ஓட வந்துட்டு இருக்கேன்"),
    QC_CANT_FIND("Can't find the address, please call", "Address கண்டுபிடிக்க முடியல, call பண்ணுங்க"),
    QC_SENT("Message sent", "மெசேஜ் அனுப்பியாச்சு"),

    // --- PIN / payment
    PIN_TITLE("Enter delivery PIN", "Delivery PIN போடுங்க"),
    PIN_HINT("Ask the customer for the 4-digit PIN", "Customer கிட்ட 4 இலக்க PIN கேளுங்க"),
    PIN_WRONG("Wrong PIN. Check with customer.", "PIN தப்பு. Customer கிட்ட கேளுங்க."),
    PIN_PHOTO_INSTEAD("Contactless photo instead", "PIN இல்லனா photo எடு"),
    PAY_CASH("Cash", "கேஷ்"),
    PAY_UPI("Doorstep UPI", "UPI QR"),
    PAY_SCAN_TO_PAY("Customer scans to pay %s", "Customer scan பண்ணி %s கட்டட்டும்"),
    PAY_CASH_RECEIVED("Cash %s received", "%s கேஷ் வாங்கியாச்சு"),
    PAY_UPI_RECEIVED("UPI payment received", "UPI பணம் வந்தாச்சு"),
    DELIVERED("Delivered!", "டெலிவர் ஆச்சு!"),
    DELIVERED_EARNED("+%s added to today", "இன்னைக்கு +%s சேர்ந்துச்சு"),

    // --- cash vault
    CASH_IN_HAND("Cash in hand to settle", "Settle பண்ண வேண்டிய கேஷ்"),
    CASH_LIMIT_WARNING("Over %s. Settle at branch soon.", "%s தாண்டிடுச்சு. சீக்கிரம் branch-ல settle பண்ணுங்க."),
    CASH_LEDGER("Shift ledger", "Shift கணக்கு"),
    CASH_SETTLE("Settle with branch cashier", "Branch cashier கிட்ட settle"),
    CASH_SETTLE_HINT("Show this code to the cashier", "இந்த code-ஐ cashier கிட்ட காட்டுங்க"),
    UPI_COLLECTED("UPI collected", "UPI வசூல்"),

    // --- earnings
    EARNINGS_TODAY("Today", "இன்னைக்கு"),
    EARNINGS_WEEK("This week", "இந்த வாரம்"),
    EARN_BASE("Base pay", "அடிப்படை"),
    EARN_DISTANCE("Distance pay", "தூர pay"),
    EARN_PEAK("Peak bonus", "Peak bonus"),
    EARN_RAIN("Rain bonus", "மழை bonus"),
    EARN_TIPS("Tips", "டிப்ஸ்"),
    EARN_INCENTIVES("Incentives", "ஊக்கத்தொகை"),
    TRIP_HISTORY("Trip history", "ட்ரிப் வரலாறு"),
    ON_TIME("On time", "சரியான நேரம்"),
    LATE("Late", "லேட்"),

    // --- profile
    PROFILE_RIDER_ID("Rider ID", "Rider ID"),
    PROFILE_VEHICLE("Vehicle", "வண்டி"),
    PROFILE_THEME_DARK("Obsidian dark mode", "Obsidian dark mode"),
    PROFILE_THEME_LIGHT("Daylight mode", "பகல் mode"),
    PROFILE_LANGUAGE("Language", "மொழி"),
    PROFILE_HEALTH("Device health", "Phone நிலை"),
    PERM_LOCATION("Location permission", "Location அனுமதி"),
    PERM_BACKGROUND("Background location", "Background location"),
    PERM_NOTIFICATIONS("Notifications", "Notifications"),
    PERM_BATTERY("Battery optimisation off", "Battery optimisation off"),
    PERM_OK("OK", "சரி"),
    PERM_FIX("Fix", "சரி பண்ணு"),
    DEV_SERVER_URL("Server URL", "Server URL"),
    DEV_SAVE("Save & reconnect", "Save பண்ணி reconnect"),
    DEMO_MODE("Demo Mode", "Demo Mode"),

    // --- connectivity / sync
    NETWORK_OFFLINE("No network. Actions will sync automatically.", "Network இல்ல. அப்புறம் தானா sync ஆகும்."),
    PENDING_SYNC("%d action(s) waiting to sync", "%d action sync-க்கு காத்திருக்கு"),

    // --- errors (DeliveryError mapping)
    ERR_ILLEGAL_STEP("That step isn't allowed yet", "இந்த step இப்போ முடியாது"),
    ERR_BAG_NOT_VERIFIED("Confirm the bag check first", "முதல்ல பை சரிபார்ப்பு முடிங்க"),
    ERR_PIN_FORMAT("PIN must be 4 digits", "PIN 4 இலக்கம் வேணும்"),
    ERR_PIN_OR_PHOTO("Enter PIN or take a contactless photo", "PIN போடுங்க இல்லனா photo எடுங்க"),
    ERR_PHOTO_NOT_ALLOWED("Photo proof not allowed for this order", "இந்த order-க்கு photo proof கிடையாது"),
    ERR_PAYMENT_NOT_RECORDED("Record cash or UPI payment first", "முதல்ல கேஷ் / UPI பதிவு பண்ணுங்க"),
    ERR_ORDER_CANCELLED("Order was cancelled", "Order cancel ஆயிடுச்சு"),
    ERR_GENERIC("Something went wrong. Try again.", "ஏதோ தப்பு ஆயிடுச்சு. மறுபடி try பண்ணுங்க."),

    // --- notifications (location service)
    NOTIF_TRACKING_ACTIVE("Sandos Rider · Online · Tracking active delivery", "Sandos Rider · ஆன்லைன் · Delivery track ஆகுது"),
    NOTIF_TRACKING_IDLE("Sandos Rider · Online · Waiting for orders", "Sandos Rider · ஆன்லைன் · Order-க்கு காத்திருக்கு"),
    NOTIF_NEW_OFFER("New order · %s", "புது order · %s"),
    LOCATION_RATIONALE("Location is used only while you're online to assign nearby orders and share live trip status with the customer.",
        "நீங்க ஆன்லைன்ல இருக்கும்போது மட்டும் பக்கத்து order assign பண்ணவும் customer-க்கு live status காட்டவும் location use ஆகும்."),
    BACKGROUND_RATIONALE("Allow \"All the time\" so tracking continues when the screen is off during a delivery.",
        "Screen off ஆனாலும் delivery tracking நடக்க \"All the time\" allow பண்ணுங்க."),
    ;
}

/** Non-composable lookup (services, notifications, view-models). */
object RiderStrings {
    fun get(lang: Lang, key: S, vararg args: Any): String {
        val template = if (lang == Lang.TA) key.ta else key.en
        return if (args.isEmpty()) template else String.format(Locale.US, template, *args)
    }
}

/** Composable lookup using the current [LocalLang]. */
@Composable
@ReadOnlyComposable
fun tr(key: S, vararg args: Any): String = RiderStrings.get(LocalLang.current, key, *args)

/** Inline bilingual copy for screen-specific labels not in [S]. */
@Composable
@ReadOnlyComposable
fun bi(en: String, ta: String): String = if (LocalLang.current == Lang.TA) ta else en

/** Rider quick-chat presets sent to the customer. */
enum class QuickChat(val key: S) {
    AT_GATE(S.QC_AT_GATE),
    REACHED(S.QC_REACHED),
    FIVE_MIN(S.QC_FIVE_MIN),
    ON_THE_WAY(S.QC_ON_THE_WAY),
    CANT_FIND(S.QC_CANT_FIND),
}
