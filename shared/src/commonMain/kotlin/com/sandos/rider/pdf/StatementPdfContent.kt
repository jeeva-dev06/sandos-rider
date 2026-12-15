package com.sandos.rider.pdf

import com.sandos.rider.BrandConfig
import com.sandos.rider.data.api.MonthlyStatement
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.util.Format

/** Pure, cross-platform content of the monthly statement. */
object StatementPdfContent {
    data class Row(val label: String, val value: String, val emphasis: Boolean = false)

    /** The first [INFO_ROWS] rows form the rider/month block; the rest form the earnings table. */
    const val INFO_ROWS = 4

    fun rows(s: MonthlyStatement, lang: Lang): List<Row> {
        fun l(en: String, ta: String) = if (lang == Lang.TA) ta else en
        return listOf(
            Row(l("Rider ID", "Rider எண்"), s.riderId),
            Row(l("Rider name", "Rider பெயர்"), s.riderName),
            Row(l("Branch", "கிளை"), s.branchName),
            Row(l("Month", "மாதம்"), s.monthLabel),
            Row(l("Days worked", "வேலை செய்த நாட்கள்"), s.daysWorked.toString()),
            Row(l("Trips completed", "முடித்த டெலிவரி"), s.totalTrips.toString()),
            Row(l("On-time rate", "நேரத்துக்கு டெலிவரி %"), "${s.onTimeRatePct}%"),
            Row(l("Base pay", "அடிப்படை சம்பளம்"), Format.rupees(s.basePay)),
            Row(l("Distance pay", "தூரத்துக்கான pay"), Format.rupees(s.distancePay)),
            Row(l("Wait-pay", "காத்திருப்பு pay"), Format.rupees(s.totalWaitPay)),
            Row(RiderStrings.get(lang, S.EARN_TIPS), Format.rupees(s.totalTips)),
            Row(l("Bonuses & incentives", "போனஸ் & ஊக்கத்தொகை"), Format.rupees(s.bonuses)),
            Row(RiderStrings.get(lang, S.PROFIT_GROSS), Format.rupees(s.grossEarnings), emphasis = true),
            Row(l("Distance ridden", "ஓட்டிய தூரம்"), "${Format.decimal1(s.kmRidden)} km"),
            Row(l("Fuel rate", "எரிபொருள் rate"), "₹${Format.decimal1(s.fuelRatePerKm)}/km"),
            Row(l("Estimated fuel", "மதிப்பிட்ட எரிபொருள் செலவு"), Format.rupees(s.estimatedFuelCost)),
            Row(RiderStrings.get(lang, S.PROFIT_NET), Format.rupees(s.netTakeHome), emphasis = true),
        )
    }

    /** Human-readable problems; empty list means the statement is consistent. */
    fun validate(s: MonthlyStatement): List<String> {
        val p = mutableListOf<String>()
        if (s.riderId.isBlank()) p += "Rider ID is blank"
        if (s.monthLabel.isBlank()) p += "Month is blank"
        val money = listOf(
            "Base pay" to s.basePay, "Distance pay" to s.distancePay, "Wait-pay" to s.totalWaitPay,
            "Tips" to s.totalTips, "Bonuses" to s.bonuses, "Gross earnings" to s.grossEarnings,
            "Estimated fuel" to s.estimatedFuelCost, "Net take-home" to s.netTakeHome,
            "Trips" to s.totalTrips, "On-time rate" to s.onTimeRatePct,
        )
        money.forEach { (n, v) -> if (v < 0) p += "$n is negative" }
        if (s.kmRidden < 0 || s.kmRidden.isNaN()) p += "Distance ridden is invalid"
        if (s.fuelRatePerKm < 0 || s.fuelRatePerKm.isNaN()) p += "Fuel rate is invalid"
        if (s.daysWorked !in 0..31) p += "Days worked must be between 0 and 31"
        val sum = s.basePay + s.distancePay + s.totalWaitPay + s.totalTips + s.bonuses
        if (s.grossEarnings != sum) p += "Gross earnings (${s.grossEarnings}) does not equal the sum of components ($sum)"
        val net = s.grossEarnings - s.estimatedFuelCost
        if (s.netTakeHome != net) p += "Net take-home (${s.netTakeHome}) does not equal gross minus fuel ($net)"
        return p
    }

    fun fileName(s: MonthlyStatement): String =
        "${BrandConfig.APP_NAME.replace(' ', '-')}-Statement-${slug(s.riderId)}-${slug(s.monthLabel)}.pdf"

    private fun slug(v: String): String {
        val t = v.trim().replace(Regex("[^A-Za-z0-9._-]+"), "-").replace(Regex("-{2,}"), "-").trim('-')
        return t.ifEmpty { "NA" }
    }
}
