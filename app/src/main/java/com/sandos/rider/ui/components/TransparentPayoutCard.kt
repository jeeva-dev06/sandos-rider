package com.sandos.rider.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.DemoFixturesV11
import com.sandos.rider.data.api.PayoutBreakdown
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format

/**
 * Flagship upfront-payout card: itemised, guaranteed and readable at a glance
 * (`Base ₹60 + Distance ₹48 + Rain/Peak ₹15 + Tip ₹10 = Guaranteed ₹133`).
 */
@Composable
fun TransparentPayoutCard(
    payout: PayoutBreakdown,
    modifier: Modifier = Modifier,
    batchSize: Int = 1,
    corridorName: String? = null,
) {
    val c = SandosTheme.colors
    val rainPeak = payout.rainBonus + payout.peakBonus
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.cardElevated)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            tr(S.PAYOUT_TITLE),
            style = MaterialTheme.typography.labelLarge,
            color = c.textSecondary,
            fontWeight = FontWeight.Bold,
        )

        if (batchSize > 1) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.emberSoft)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Layers, null, tint = c.ember, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Column {
                    Text(
                        tr(S.BATCH_BADGE),
                        style = MaterialTheme.typography.labelMedium,
                        color = c.ember,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    if (!corridorName.isNullOrBlank()) {
                        Text(
                            tr(S.BATCH_CORRIDOR, corridorName),
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary,
                        )
                    }
                }
            }
        }

        PayoutRow(tr(S.PAYOUT_BASE), null, payout.basePay, first = true)
        PayoutRow(tr(S.PAYOUT_DISTANCE), "· ${Format.distance(payout.distanceKm)}", payout.distancePay)
        if (rainPeak > 0) PayoutRow(tr(S.PAYOUT_RAIN_PEAK), null, rainPeak)
        if (payout.tip > 0) PayoutRow(tr(S.PAYOUT_TIP), null, payout.tip)
        if (payout.waitPay > 0) PayoutRow(tr(S.PAYOUT_WAIT), null, payout.waitPay)

        Box(
            Modifier
                .padding(top = 2.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(c.hairline),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "= ${tr(S.PAYOUT_GUARANTEED)}",
                style = MaterialTheme.typography.titleMedium,
                color = c.textPrimary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                Format.rupees(payout.guaranteedTotal),
                style = SandosTheme.numeric.large,
                color = c.emerald,
                textAlign = TextAlign.End,
            )
        }
        Text(
            tr(S.PAYOUT_WAIT_RULE, payout.waitRatePerMin, payout.waitThresholdMins),
            style = MaterialTheme.typography.bodySmall,
            color = c.textMuted,
        )
    }
}

@Composable
private fun PayoutRow(label: String, suffix: String?, amount: Int, first: Boolean = false) {
    val c = SandosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (first) "  " else "+ ",
            style = SandosTheme.numeric.small,
            color = c.textMuted,
            modifier = Modifier.width(18.dp),
        )
        Text(label, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
        if (suffix != null) {
            Spacer(Modifier.width(6.dp))
            Text(suffix, style = SandosTheme.numeric.small, color = c.textSecondary)
        }
        Spacer(Modifier.weight(1f))
        Text(
            Format.rupees(amount),
            style = SandosTheme.numeric.medium,
            color = c.textPrimary,
            textAlign = TextAlign.End,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TransparentPayoutCardPreview() {
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            val offer = DemoFixturesV11.corridorBatchOffer(System.currentTimeMillis())
            TransparentPayoutCard(
                payout = offer.payoutBreakdown!!,
                modifier = Modifier.padding(16.dp),
                batchSize = 2,
                corridorName = DemoFixturesV11.CORRIDOR_NAME,
            )
        }
    }
}
