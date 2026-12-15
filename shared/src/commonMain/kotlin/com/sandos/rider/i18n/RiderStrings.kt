package com.sandos.rider.i18n

import com.sandos.rider.BrandConfig
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf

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
    APP_NAME(BrandConfig.APP_NAME, BrandConfig.APP_NAME),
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
    LOGIN_TEST_CODE("Test code", "சோதனைக் குறியீடு"),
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
    DEV_SIM_TOGGLE("Dev Route Simulator (Test GPS)", "டெஸ்ட் GPS ரூட் சிமுலேட்டர்"),
    DEV_SIM_HINT(
        "Testing only: drives a simulated rider along the real road route and shares it live. Keep OFF on real rides.",
        "டெஸ்ட்டுக்கு மட்டும்: உண்மையான ரோட்டில் சிமுலேட் ரைடரை ஓட்டி live-ஆ ஷேர் பண்ணும். உண்மையான டெலிவரியில் OFF-ஆ வைங்க.",
    ),
    SIM_PLAY("▶ Simulate", "▶ ஓட்டு"),
    SIM_PAUSE("⏸ Pause", "⏸ நிறுத்து"),
    SIM_RESET("↺ Reset", "↺ மீண்டும்"),
    SIM_ROUTING("Routing…", "ரூட் தேடுது…"),
    SIM_ARRIVED("Arrived", "வந்தாச்சு"),
    SIM_BADGE("Test GPS", "டெஸ்ட் GPS"),
    DEMO_MODE("Demo Mode", "Demo Mode"),

    // --- v2.2.2 order types & re-pickup (backend v4.6.1)
    ORDER_STEPPED_BACK(
        "The branch moved this order back to the counter. Collect the bag and slide Picked Up again.",
        "Branch இந்த ஆர்டரை கவுண்டருக்கு திரும்ப வச்சிருக்காங்க. பையை எடுத்து மறுபடியும் Picked Up ஸ்லைடு பண்ணுங்க.",
    ),
    ORDER_KIND_SCHEDULED("Scheduled", "முன்பதிவு"),
    ORDER_KIND_PREORDER("Pre-order", "முன் ஆர்டர்"),
    ORDER_KIND_BULK("Bulk", "மொத்த ஆர்டர்"),
    ORDER_SLOT("Slot %s", "நேரம் %s"),
    ORDER_ITEMS("%d items", "%d பொருட்கள்"),
    SLOT_TOMORROW("Tomorrow", "நாளை"),
    KITCHEN_UPCOMING("Kitchen starts later", "சமையல் பின்னர் தொடங்கும்"),

    // --- connectivity / sync
    NETWORK_OFFLINE("No network. Actions will sync automatically.", "Network இல்ல. அப்புறம் தானா sync ஆகும்."),
    SERVER_WAKING("Waking up dispatch server…", "Dispatch server-ஐ எழுப்புறோம்…"),
    SERVER_WAKE_SLOW(
        "The dispatch server is still starting. Please try again in a minute.",
        "Dispatch server இன்னும் start ஆகுது. ஒரு நிமிஷம் கழிச்சு மறுபடியும் try பண்ணுங்க.",
    ),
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
    NOTIF_TRACKING_ACTIVE("${BrandConfig.APP_NAME} · Online · Tracking active delivery", "${BrandConfig.APP_NAME} · ஆன்லைன் · Delivery track ஆகுது"),
    NOTIF_TRACKING_IDLE("${BrandConfig.APP_NAME} · Online · Waiting for orders", "${BrandConfig.APP_NAME} · ஆன்லைன் · Order-க்கு காத்திருக்கு"),
    NOTIF_NEW_OFFER("New order · %s", "புது order · %s"),
    LOCATION_RATIONALE("Location is used only while you're online to assign nearby orders and share live trip status with the customer.",
        "நீங்க ஆன்லைன்ல இருக்கும்போது மட்டும் பக்கத்து order assign பண்ணவும் customer-க்கு live status காட்டவும் location use ஆகும்."),
    BACKGROUND_RATIONALE("Allow \"All the time\" so tracking continues when the screen is off during a delivery.",
        "Screen off ஆனாலும் delivery tracking நடக்க \"All the time\" allow பண்ணுங்க."),

    // =========================================================== v1.1
    // --- transparent payout & batching
    PAYOUT_TITLE("Upfront payout", "முன்கூட்டியே தெரியும் payout"),
    PAYOUT_BASE("Base", "அடிப்படை"),
    PAYOUT_DISTANCE("Distance", "தூரம்"),
    PAYOUT_RAIN_PEAK("Rain / Peak", "மழை / Peak"),
    PAYOUT_TIP("Tip", "டிப்"),
    PAYOUT_WAIT("Wait-pay", "காத்திருப்பு pay"),
    PAYOUT_GUARANTEED("Guaranteed", "உறுதியான தொகை"),
    PAYOUT_WAIT_RULE("+₹%d/min after %d min at counter", "+₹%d/நிமிஷம், counter-ல %d நிமிஷத்துக்கு அப்புறம்"),
    BATCH_BADGE("2-Order Corridor Batch", "2 ஆர்டர் Corridor Batch"),
    BATCH_CORRIDOR("%s corridor", "%s வழித்தடம்"),
    BATCH_STOP("Stop %d", "நிறுத்தம் %d"),
    BAG_ORANGE("ORANGE bag", "ஆரஞ்சு பை"),
    BAG_TEAL("TEAL bag", "டீல் பை"),
    BAG_COLOR_CONFIRM("Tap the bag colour you're holding", "கையில இருக்கற பை கலரை தொடுங்க"),
    BAG_COLOR_OK("Bag colour matched", "பை கலர் சரியா இருக்கு"),
    BAG_WRONG("Wrong bag! This order goes in the %s", "தப்பான பை! இந்த order %s-ல போகணும்"),
    BATCH_PICKUP_ALL("Pick up both bags before leaving", "கிளம்புறதுக்கு முன்னாடி ரெண்டு பையும் எடுங்க"),
    BATCH_OUT_OF_SEQUENCE("Deliver stop %d first", "முதல்ல நிறுத்தம் %d டெலிவர் பண்ணுங்க"),
    BATCH_ACTIVE_DROP("Active drop", "இப்போதைய drop"),
    BATCH_MAKE_NEXT("Make next drop", "அடுத்த drop-ஆ மாத்து"),
    BATCH_DONE("%d of %d delivered", "%d / %d டெலிவர் ஆச்சு"),

    // --- wait-pay
    WAIT_FREE_LEFT("Free wait · %s left", "இலவச காத்திருப்பு · %s மீதி"),
    WAIT_PAY_ACTIVE("Wait-pay active · +%s", "காத்திருப்பு pay ஓடுது · +%s"),
    WAIT_TIMER("Waiting %s · +%s wait-pay", "காத்திருப்பு %s · +%s pay"),

    // --- gate notes
    GATE_NOTES("Gate Notes", "கேட் குறிப்புகள்"),
    GATE_VERIFIED_BY("Verified by %d riders", "%d rider உறுதி பண்ணாங்க"),
    GATE_NAVIGATE("Navigate to verified gate", "சரியான கேட்டுக்கு வழி காட்டு"),
    GATE_SAVE("Save this gate pin", "இந்த கேட் இடத்தை save பண்ணு"),
    GATE_SAVED("Gate note saved. Thanks!", "கேட் குறிப்பு save ஆச்சு. நன்றி!"),
    GATE_TAG_SECURITY_ID("Security checks ID", "Security ID கேப்பாங்க"),
    GATE_TAG_KEYCARD("Keycard lift", "Keycard லிஃப்ட்"),
    GATE_TAG_BACK_GATE("Use back gate", "பின் கேட் வழியா போங்க"),
    GATE_TAG_CALL("Call at gate", "கேட்ல இருந்து call பண்ணுங்க"),
    GATE_NOTE_HINT("Add a tip for the next rider", "அடுத்த rider-க்கு ஒரு tip எழுதுங்க"),
    GATE_NONE("No gate notes yet for this building", "இந்த building-க்கு இன்னும் கேட் குறிப்பு இல்ல"),

    // --- customer unreachable protocol
    UNREACHABLE_TITLE("Customer unreachable", "Customer கிடைக்கல"),
    UNREACHABLE_START("Customer not responding?", "Customer பதில் சொல்லலையா?"),
    UNREACHABLE_CALLS("%d of 2 calls logged", "2-ல %d call பதிவாச்சு"),
    UNREACHABLE_PING("Ping sent", "Ping அனுப்பியாச்சு"),
    UNREACHABLE_SEND_PING("Send ping", "Ping அனுப்பு"),
    UNREACHABLE_PHOTO("Gate photo + GPS", "கேட் photo + GPS"),
    UNREACHABLE_CALL_NOW("Call customer", "Customer-க்கு call பண்ணு"),
    UNREACHABLE_TAKE_PHOTO("Take gate photo", "கேட் photo எடு"),
    UNREACHABLE_WAIT("Protocol timer %s", "Protocol நேரம் %s"),
    UNREACHABLE_CLOSE("Close penalty-free", "Penalty இல்லாம close பண்ணு"),
    UNREACHABLE_RETURN("Return to branch", "Branch-க்கு திரும்பு"),
    UNREACHABLE_SAFE_DROP("Safe drop at gate", "கேட்ல பத்திரமா வை"),
    UNREACHABLE_CLOSED("Closed penalty-free. Audit saved.", "Penalty இல்லாம close ஆச்சு. Audit save ஆச்சு."),
    UNREACHABLE_INCOMPLETE("Finish the checklist first", "முதல்ல checklist முடிங்க"),

    // --- COD change helper
    CHANGE_EXACT("Exact", "சரியான தொகை"),
    CHANGE_RETURN("Return %s change", "%s சில்லறை திருப்பி குடுங்க"),
    CHANGE_SHORT("Short by %s", "%s கம்மியா இருக்கு"),
    CHANGE_NO_CHANGE("No change needed", "சில்லறை தேவையில்ல"),
    CHANGE_TENDERED("Customer gave", "Customer குடுத்தது"),
    CHANGE_CUSTOM("Custom", "வேற தொகை"),

    // --- branch manager escalation
    ESCALATE_TITLE("Need help?", "உதவி வேணுமா?"),
    ESCALATE_CALL_LEAD("Call branch shift lead", "Branch shift lead-க்கு call"),
    ESCALATE_SEND("Send live alert to console", "Console-க்கு live alert அனுப்பு"),
    ESCALATE_SENT("Alert sent · Ticket %s", "Alert போச்சு · Ticket %s"),
    ESCALATE_ACK("Acknowledged by %s", "%s பார்த்துட்டாங்க"),
    ESC_LONG_WAIT("Long counter wait", "Counter-ல ரொம்ப நேரம் காத்திருப்பு"),
    ESC_WRONG_PIN("Wrong customer pin", "Customer map pin தப்பு"),
    ESC_PAYMENT("Payment dispute", "பணம் பற்றி பிரச்சனை"),
    ESC_UNREACHABLE("Customer unreachable", "Customer கிடைக்கல"),
    ESC_ADDRESS("Address issue", "Address பிரச்சனை"),
    ESC_SAFETY("Safety concern", "பாதுகாப்பு பிரச்சனை"),

    // --- smart SOS & breakdown relay
    SOS_TITLE("Smart SOS", "Smart SOS · அவசர உதவி"),
    SOS_SHARE("Share live location now", "இப்போவே live location share பண்ணு"),
    SOS_SENT("Live location shared with manager & emergency contact", "Manager & அவசர contact-க்கு live location போச்சு"),
    RELAY_TITLE("Bike breakdown? Bag relay", "வண்டி பழுதா? பை relay"),
    RELAY_REQUEST("Request relay rider", "Relay rider கேளு"),
    RELAY_REQUESTING("Finding a nearby rider…", "பக்கத்துல ஒரு rider தேடுறோம்…"),
    RELAY_ASSIGNED("%s is coming · %d min", "%s வர்றாங்க · %d நிமிஷம்"),
    RELAY_CODE("Handover code", "ஒப்படைப்பு code"),
    RELAY_CODE_HINT("Share this code only with the relay rider", "இந்த code-ஐ relay rider கிட்ட மட்டும் சொல்லுங்க"),
    RELAY_CONFIRM("Confirm handover", "ஒப்படைப்பை உறுதி பண்ணு"),
    RELAY_DONE("Bag handed over. COD liability transferred.", "பை ஒப்படைச்சாச்சு. COD பொறுப்பு மாறிடுச்சு."),
    RELAY_CANCEL("Cancel relay", "Relay வேண்டாம்"),
    BREAKDOWN_FLAT("Flat tyre", "டயர் பஞ்சர்"),
    BREAKDOWN_ENGINE("Engine issue", "எஞ்சின் பிரச்சனை"),
    BREAKDOWN_FLOOD("Rain flood", "மழை வெள்ளம்"),
    BREAKDOWN_ACCIDENT("Accident", "விபத்து"),

    // --- shift controls
    BREAK_TAKE("15-min break", "15 நிமிஷ break"),
    BREAK_ON("On break · %s left", "Break-ல இருக்கீங்க · %s மீதி"),
    BREAK_END("End break", "Break முடி"),
    BREAK_STREAK_SAFE("Streak protected", "Streak பாதுகாப்பா இருக்கு"),
    BREAK_FUEL("Fuel", "பெட்ரோல்"),
    BREAK_WATER("Water", "தண்ணி"),
    BREAK_PRAYER("Prayer", "பிரார்த்தனை"),
    BREAK_REST("Rest", "ஓய்வு"),
    BREAK_LIMIT("Break limit reached for today", "இன்னைக்கு break limit முடிஞ்சுது"),
    HEADING_HOME("Heading home", "வீட்டுக்கு போறேன்"),
    HEADING_HOME_HINT("Only orders towards %s", "%s பக்கம் போற order மட்டும்"),
    HOME_AREA("Home area", "வீட்டு ஏரியா"),
    RAIN_GLOVE_MODE("Rain / Glove mode", "மழை / Glove mode"),
    VOICE_CUES("Helmet voice cues", "Helmet குரல் அறிவிப்பு"),
    SCREEN_LOCK_RAIN("Screen lock (rain)", "Screen lock (மழை)"),
    SCREEN_UNLOCK_HOLD("Hold to unlock", "Unlock பண்ண அழுத்தி பிடிங்க"),

    // --- return-to-kitchen pulse
    PULSE_TITLE("Kitchen pulse", "கிச்சன் நிலவரம்"),
    PULSE_NAVIGATE_BACK("Navigate back to kitchen", "கிச்சனுக்கு திரும்பி போ"),
    PULSE_HIGH("High chance", "அதிக வாய்ப்பு"),
    PULSE_MEDIUM("Medium chance", "நடுத்தர வாய்ப்பு"),
    PULSE_LOW("Low chance", "கம்மி வாய்ப்பு"),
    PULSE_GRILLING("%d orders grilling", "%d order grill ஆகுது"),

    // --- net profit & statement
    PROFIT_GROSS("Gross earnings", "மொத்த வருமானம்"),
    PROFIT_FUEL("Est. fuel", "பெட்ரோல் செலவு"),
    PROFIT_FUEL_RATE("%s/km", "%s/கி.மீ"),
    PROFIT_NET("Net take-home", "கைக்கு வர்ற லாபம்"),
    PROFIT_PER_HOUR("%s/hr net", "மணிக்கு %s லாபம்"),
    STATEMENT_DOWNLOAD("Download monthly statement PDF", "மாத statement PDF டவுன்லோட்"),
    STATEMENT_READY("Statement ready to share", "Statement share பண்ண ரெடி"),
    STATEMENT_FAILED("Couldn't create the statement", "Statement உருவாக்க முடியல"),
    STATEMENT_TITLE("Monthly Earnings & Attendance Statement", "மாத வருமானம் & வருகை அறிக்கை"),

    // --- spoken voice cues (helmet headset)
    VOICE_NEW_OFFER("New order. %s payout. %s away.", "புது order. %s payout. %s தூரம்."),
    VOICE_BATCH("Two order batch. Orange bag first.", "ரெண்டு order batch. முதல்ல ஆரஞ்சு பை."),
    VOICE_ORDER_READY("Order ready at counter", "Order counter-ல ரெடி"),
    VOICE_COD_COLLECT("%s COD collect", "%s COD collect பண்ணுங்க"),
    VOICE_WAIT_PAY("Wait-pay started", "காத்திருப்பு pay ஆரம்பிச்சுது"),
    VOICE_ARRIVED("You have arrived. Ask for the PIN.", "வந்தாச்சு. PIN கேளுங்க."),
    VOICE_DELIVERED("Delivered. %s earned.", "டெலிவர் ஆச்சு. %s கிடைச்சுது."),
    VOICE_BREAK_ENDING("Break ends in one minute", "Break இன்னும் ஒரு நிமிஷத்துல முடியும்"),
    VOICE_RELAY_ASSIGNED("Relay rider assigned. Code %s.", "Relay rider வர்றாங்க. Code %s."),

    // =========================================================== v2.0
    LOGIN_FLEET_BADGE("SANDOS FLEET · CHENNAI", "SANDOS FLEET · சென்னை"),
    LOGIN_DEMO_TITLE("Preview Live OMR Demo", "Live OMR Demo பாருங்க"),
    LOGIN_DEMO_SUB("2-order OMR batch · Live wait-pay & PIN simulation", "2 ஆர்டர் OMR batch · Live wait-pay & PIN சோதனை"),

    HOME_DUTY_CTA("Slide or Tap · Go Online", "Slide / தொட்டு ஆன்லைன் போங்க"),
    HOME_TRIPS_SHORT("%d Trips", "%d ட்ரிப்ஸ்"),
    HOME_NET_SHORT("%s Net", "%s லாபம்"),
    HOME_COD_SHORT("%s COD", "%s COD"),
    HOME_STREAK_TARGET("%d/%d → %s", "%d/%d → %s"),
    HOME_SHIFT_QUICK("Shift & Audio", "Shift & குரல்"),
    HOME_VOICE_SHORT("Voice %s", "குரல் %s"),
    HOME_RAIN_SHORT("Rain Lock", "மழை Lock"),
    HOME_ACTIVE_BANNER("Active delivery · Tap to open cockpit", "டெலிவரி நடக்குது · திறக்க தொடுங்க"),

    OFFER_HOLD_ACCEPT("Hold to Accept · %s", "அழுத்தி ஏத்துக்கோ · %s"),
    OFFER_PER_KM("%s/km", "%s/கி.மீ"),
    OFFER_NET_EST("~%s net after fuel", "பெட்ரோல் போக ~%s லாபம்"),
    OFFER_BREAKDOWN_SUMMARY("Base %s + Dist %s%s · +%s/min wait", "அடிப்படை %s + தூரம் %s%s · +%s/நிமி காத்திருப்பு"),
    OFFER_CORRIDOR_TAG("2-Order Corridor", "2 ஆர்டர் வழித்தடம்"),

    ACTIVE_SAFETY_HELP("Safety & Help", "பாதுகாப்பு & உதவி"),
    ACTIVE_SWAP_STOP("Swap Stop Order", "நிறுத்த வரிசையை மாத்து"),
    ACTIVE_COLLECT_CASH("Collect %s Cash", "%s கேஷ் வாங்குங்க"),
    ACTIVE_SHOW_UPI("Doorstep UPI QR", "வாசல் UPI QR"),
    ACTIVE_ENTER_PIN_CTA("Enter 4-Digit PIN & Complete", "4 இலக்க PIN போட்டு முடி"),
    ACTIVE_CELEBRATE_TITLE("Trip Completed!", "ட்ரிப் முடிஞ்சுது!"),
    ACTIVE_CELEBRATE_SUB("+%s Earned · %d/%d Streak", "+%s கிடைச்சுது · %d/%d Streak"),
    ACTIVE_GATE_VERIFIED("Verified by %d riders · Tap to update", "%d rider உறுதி · மாற்ற தொடுங்க"),
    ACTIVE_HEADING_KITCHEN("Heading to Kitchen", "கிச்சனுக்கு போறீங்க"),
    ACTIVE_AT_COUNTER("At Counter · Verify Bag", "கவுண்டர் · பை சரிபார்ப்பு"),
    ACTIVE_EN_ROUTE("En Route to Customer", "Customer கிட்ட போறீங்க"),
    ACTIVE_AT_DOOR("At Doorstep · Collect & PIN", "வாசல்ல · பணம் & PIN"),

    CASH_SAFE_GAUGE("%s / %s Safe", "%s / %s பாதுகாப்பு"),
    CASH_NEAR_GAUGE("%s / %s Near limit", "%s / %s வரம்பு கிட்ட"),
    CASH_OVER_GAUGE("%s / %s Settle soon", "%s / %s உடனே Settle"),
    CASH_UPI_FLIPPED("UPI Flipped", "UPI மாறியது"),
    CASH_CASH_ORDERS("Cash Orders", "கேஷ் ஆர்டர்"),
    CASH_UPI_ORDERS("UPI Orders", "UPI ஆர்டர்"),
    CASH_NOTE_COUNTER("Denomination counter", "நோட்டு எண்ணிக்கை"),
    CASH_COUNTED_TOTAL("Counted: %s", "எண்ணியது: %s"),

    EARNINGS_MONTH("Month", "மாதம்"),
    EARNINGS_GOAL_TITLE("Daily net goal", "தினசரி லாப இலக்கு"),
    EARNINGS_GOAL_TRIPS("~%d trips left at current pace", "இதே வேகத்துல ~%d ட்ரிப் மீதி"),
    EARNINGS_GOAL_REACHED("Daily goal reached!", "இன்னைய இலக்கு முடிஞ்சுது!"),
    EARNINGS_TIPS_KEPT("100% Customer Tips", "100% Customer டிப்ஸ்"),
    EARNINGS_SELECTED_DAY("%s · %d trips", "%s · %d ட்ரிப்ஸ்"),

    PROFILE_SUNLIGHT("Chennai Noon (Sunlight)", "Chennai Noon (பகல்)"),
    PROFILE_MIDNIGHT("Midnight Cockpit (OLED)", "Midnight Cockpit (இரவு)"),
    PROFILE_AUTO_SUN("Auto Sunlight (9 AM – 5:30 PM)", "தானியங்கி பகல் (9 AM – 5:30 PM)"),
    PROFILE_RATING("Rating", "ரேட்டிங்"),
    PROFILE_ONTIME("On-Time", "சரியான நேரம்"),
    PROFILE_TIPS_PCT("Tips Kept", "டிப்ஸ் 100%"),
    PROFILE_TEST_VOICE("Test Voice Cue", "குரல் சோதனை"),
    PROFILE_VOICE_TEST_MSG("Helmet voice cue ready. Orders and COD alerts will play here.", "Helmet குரல் அறிவிப்பு ரெடி. Order மற்றும் COD தகவல் இங்கே வரும்."),
    PROFILE_DISPLAY_SECTION("Display & Ergonomics", "திரை & பயன்பாடு"),
    PROFILE_AUDIO_SECTION("Helmet Co-Pilot Audio", "Helmet குரல் உதவி"),
    PROFILE_FLEET_SECTION("Fleet & Support", "Fleet & உதவி"),
    PIN_ENTERED_COUNT("4 digits entered", "4 இலக்கம் போட்டாச்சு"),
    MAP_RECENTER("Recenter", "மையப்படுத்து"),

    // v2.1.0 Razorpay doorstep UPI
    UPI_PAYMENT_RECEIVED("✓ UPI Payment Received", "✓ UPI பணம் வந்தாச்சு"),
    UPI_PAID_PREPAID_NOTE("Paid online %s — complete as prepaid, collect no cash", "Online-ல %s கட்டியாச்சு — கேஷ் வாங்க வேண்டாம்"),
    UPI_MANUAL_CHECK("Manual UPI check required", "UPI-ஐ நீங்களே சரிபாருங்க"),
    UPI_MANUAL_HINT("See %s paid to Sandos on the customer's UPI app, then complete", "Customer UPI app-ல Sandos-க்கு %s போனதை பார்த்து முடிங்க"),
    UPI_WAITING_PAYMENT("Waiting for payment · checks every 4 s", "பணத்துக்காக காத்திருக்கோம் · 4 வினாடிக்கு ஒருமுறை"),
    UPI_LOADING_QR("Getting UPI QR…", "UPI QR எடுக்கிறோம்…"),
    UPI_RETRY_QR("Retry QR", "மறுபடி QR"),
    UPI_TEST_MODE("Test Mode", "Test Mode"),
    ;
}

/** Non-composable lookup (services, notifications, view-models). */
object RiderStrings {
    fun get(lang: Lang, key: S, vararg args: Any): String {
        val template = if (lang == Lang.TA) key.ta else key.en
        return if (args.isEmpty()) template else formatSequential(template, args)
    }

    private fun formatSequential(template: String, args: Array<out Any>): String {
        val sb = StringBuilder(template.length + args.size * 8)
        var i = 0
        var argIdx = 0
        while (i < template.length) {
            val ch = template[i]
            if (ch == '%' && i + 1 < template.length) {
                val next = template[i + 1]
                when {
                    next == '%' -> {
                        sb.append('%')
                        i += 2
                        continue
                    }
                    (next == 's' || next == 'd') && argIdx < args.size -> {
                        sb.append(args[argIdx++])
                        i += 2
                        continue
                    }
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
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
