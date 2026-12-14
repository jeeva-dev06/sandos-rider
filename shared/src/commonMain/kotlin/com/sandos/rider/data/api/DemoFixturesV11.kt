package com.sandos.rider.data.api

import com.sandos.rider.domain.DeliveryPinHash

/** Which scripted dispatch flow the demo repository plays. */
enum class DemoScenario {
    /** v1.0 flow: single orders SND-1042 → SND-1043 → SND-1044. */
    CLASSIC,

    /** v1.1 flow: an OMR corridor batch (#1042 ORANGE + #1043 TEAL) first, then single orders. */
    CORRIDOR_BATCH,
}

/**
 * Realistic Chennai Thoraipakkam / OMR fixtures for the v1.1 demo: a 2-order corridor batch with upfront
 * payouts, rider-verified Gate Notes for OMR Tech Park and Tidel Park, the kitchen return pulse, a relay
 * rider and a bank-ready monthly statement.
 */
object DemoFixturesV11 {

    private const val MINUTE = 60_000L
    const val CORRIDOR_NAME = "OMR North · Thoraipakkam → Taramani"
    const val BATCH_ID = "batch-omr-1042"
    const val OMR_TECH_PARK_KEY = "omr-tech-park"
    const val TIDEL_PARK_KEY = "tidel-park"

    /** Elapsed counter wait the demo reports on arrival, so the +₹4 wait-pay preview shows at once (8:15). */
    const val DEMO_COUNTER_WAIT_MS = (8 * 60 + 15) * 1_000L

    // ------------------------------------------------------------------ corridor batch

    fun corridorBatchOffer(now: Long): DispatchOffer {
        val first = batchOrderOrange(now)
        val second = batchOrderTeal(now)
        val slots = listOf(
            BatchedOrderSlot(first, BagColorTag.ORANGE, "#1042 ORANGE", 1, CORRIDOR_NAME),
            BatchedOrderSlot(second, BagColorTag.TEAL, "#1043 TEAL", 2, CORRIDOR_NAME),
        )
        return DispatchOffer(
            offerId = "offer-batch-1042",
            order = first,
            expiresInSec = 30,
            pickupDistanceKm = 0.6,
            payoutBreakdown = PayoutBreakdown(
                basePay = 60,
                distancePay = 48,
                rainBonus = 15,
                tip = 10,
                guaranteedTotal = 133,
                distanceKm = 5.8,
            ),
            batch = slots,
        )
    }

    /** #1042: COD ₹415 to OMR Tech Park (₹500 note → ₹85 change), with the free Passion Fruit Mojito. */
    fun batchOrderOrange(now: Long): RiderOrder {
        val id = "ord-1042"
        return RiderOrder(
            id = id,
            orderNumber = "SND-1042",
            kitchenStatus = KitchenStatus.PREPARING,
            kitchenStage = "Grilling",
            kitchenEtaSec = 20,
            branch = DemoRiderRepository.BRANCH,
            customer = Customer(name = "Ananya Krishnan", phone = "+919940123042"),
            drop = DropAddress(
                line1 = "OMR Tech Park, Block A, 5th floor (Cafeteria reception)",
                apartment = "Block A · 5th floor",
                landmark = "Back Gate 2, opposite Thoraipakkam toll plaza",
                area = "Thoraipakkam, OMR",
                lat = 12.9389,
                lng = 80.2335,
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
            presets = listOf(DeliveryPreset.CALL_ON_ARRIVAL),
            noCutlery = true,
            contactlessAllowed = true,
            deliveryPinSha256 = DeliveryPinHash.hash(id, DemoRiderRepository.DEMO_PIN),
            placedAt = now - 3 * MINUTE,
            promisedBy = now + 30 * MINUTE,
            batchId = BATCH_ID,
            bagColor = BagColorTag.ORANGE,
            buildingKey = OMR_TECH_PARK_KEY,
            payoutBreakdown = PayoutBreakdown(
                basePay = 30, distancePay = 20, rainBonus = 8, tip = 4, guaranteedTotal = 62, distanceKm = 2.4,
            ),
        )
    }

    /** #1043: prepaid to Tidel Park, Taramani — further along the same corridor. */
    fun batchOrderTeal(now: Long): RiderOrder {
        val id = "ord-1043"
        return RiderOrder(
            id = id,
            orderNumber = "SND-1043",
            kitchenStatus = KitchenStatus.PACKING,
            kitchenStage = "Packing",
            kitchenEtaSec = 12,
            branch = DemoRiderRepository.BRANCH,
            customer = Customer(name = "Karthikeyan Murali", phone = "+919884210043"),
            drop = DropAddress(
                line1 = "Tidel Park, East Wing, 7th floor (Module 7E)",
                apartment = "East Wing · 7th floor",
                landmark = "Visitor gate on Rajiv Gandhi Salai side",
                area = "Taramani",
                lat = 12.9893,
                lng = 80.2489,
            ),
            items = listOf(
                OrderItem("$id-1", "Arabian Mandi (Half)", 1, setOf(ItemFlag.HOT_FOOD)),
                OrderItem("$id-2", "Hummus with Pita", 1, setOf(ItemFlag.VEG)),
                OrderItem("$id-3", "Lime Mint Cooler", 1, setOf(ItemFlag.FRAGILE_DRINK)),
            ),
            paymentMode = PaymentMode.PREPAID,
            codAmount = 0,
            orderTotal = 520,
            distanceKm = 3.4,
            payout = 71,
            presets = listOf(DeliveryPreset.LEAVE_WITH_SECURITY),
            noCutlery = false,
            contactlessAllowed = true,
            deliveryPinSha256 = DeliveryPinHash.hash(id, DemoRiderRepository.DEMO_PIN),
            placedAt = now - 2 * MINUTE,
            promisedBy = now + 40 * MINUTE,
            batchId = BATCH_ID,
            bagColor = BagColorTag.TEAL,
            buildingKey = TIDEL_PARK_KEY,
            payoutBreakdown = PayoutBreakdown(
                basePay = 30, distancePay = 28, rainBonus = 7, tip = 6, guaranteedTotal = 71, distanceKm = 3.4,
            ),
        )
    }

    // ------------------------------------------------------------------ gate notes

    fun gateNotes(buildingKey: String, now: Long): List<GateNote> = when (buildingKey) {
        OMR_TECH_PARK_KEY -> listOf(
            GateNote(
                id = "gn-otp-1",
                buildingKey = OMR_TECH_PARK_KEY,
                buildingName = "OMR Tech Park",
                actualGateLat = 12.93848,
                actualGateLng = 80.23281,
                tags = listOf(GateTag.BACK_GATE, GateTag.SECURITY_ID),
                note = "Use Back Gate 2 (main gate is car-only). Security checks ID, keep your Sandos badge ready.",
                noteTa = "Back Gate 2 வழியா போங்க (main gate கார் மட்டும்). Security ID கேப்பாங்க, Sandos badge ரெடியா வைங்க.",
                verifiedByCount = 6,
                updatedAtEpochMs = now - 2 * 24 * 60 * MINUTE,
            ),
        )
        TIDEL_PARK_KEY -> listOf(
            GateNote(
                id = "gn-tidel-1",
                buildingKey = TIDEL_PARK_KEY,
                buildingName = "Tidel Park",
                actualGateLat = 12.98892,
                actualGateLng = 80.24822,
                tags = listOf(GateTag.KEYCARD_LIFT, GateTag.CALL_AT_GATE),
                note = "Visitor gate on the Rajiv Gandhi Salai side. Lifts need a keycard: call the customer from the gate.",
                noteTa = "Rajiv Gandhi Salai பக்கம் visitor gate. லிஃப்ட்டுக்கு keycard வேணும், கேட்ல இருந்து customer-க்கு call பண்ணுங்க.",
                verifiedByCount = 11,
                updatedAtEpochMs = now - 5 * 24 * 60 * MINUTE,
            ),
        )
        else -> emptyList()
    }

    // ------------------------------------------------------------------ pulse, relay, escalation, statement

    fun kitchenPulse(now: Long) = KitchenReturnPulse(
        branchName = DemoRiderRepository.BRANCH.name,
        branchLat = DemoRiderRepository.BRANCH.lat,
        branchLng = DemoRiderRepository.BRANCH.lng,
        grillingOrdersCount = 4,
        expectedPickupChance = PickupChance.HIGH,
        messageEn = "4 orders grilling at Thoraipakkam · High chance of instant pickup if you head back",
        messageTa = "Thoraipakkam-ல 4 order grill ஆகுது · திரும்பி போனா உடனே pickup கிடைக்க அதிக வாய்ப்பு",
        updatedAtEpochMs = now,
    )

    const val RELAY_RIDER_NAME = "Suresh Kumar"
    const val RELAY_RIDER_PHONE = "+919790045512"
    const val RELAY_RIDER_ETA_MINS = 6
    const val SHIFT_LEAD_NAME = "Priya Sundar"

    /** Opening v1.1 earnings extras for today and this week. */
    const val KM_RIDDEN_TODAY = 38.4
    const val KM_RIDDEN_WEEK = 412.6
    const val ONLINE_MINUTES_TODAY = 312
    const val ONLINE_MINUTES_WEEK = 2_870
    const val TODAY_WAIT_PAY = 6

    fun monthlyStatement(rider: RiderProfile, monthLabel: String, now: Long) = MonthlyStatement(
        riderId = rider.id,
        riderName = rider.name,
        branchName = rider.branch.name,
        monthLabel = monthLabel,
        daysWorked = 24,
        totalTrips = 286,
        basePay = 10_010,
        distancePay = 7_150,
        totalWaitPay = 412,
        totalTips = 1_180,
        bonuses = 2_350,
        grossEarnings = 21_102,
        kmRidden = 1_480.5,
        fuelRatePerKm = 2.5,
        estimatedFuelCost = 3_701,
        netTakeHome = 17_401,
        onTimeRatePct = 96,
        generatedAtEpochMs = now,
    )
}
