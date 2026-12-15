package com.sandos.rider.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sandos.rider.PlatformClock
import com.sandos.rider.data.api.KitchenQueue
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.domain.OrderKind
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format

/** Test tags shared by the screens and the automated layout audit. */
object RiderTestTags {
    const val ORDER_TOKEN = "order_token"
    const val ORDER_KIND_BADGE = "order_kind_badge"
    const val HUD_PILL = "active_hud_pill"
    const val SOS_SHIELD = "active_sos_shield"
    const val SIM_BAR = "active_sim_bar"
    const val NAVIGATE = "active_navigate"
    const val RECENTER = "map_recenter"
    const val SHEET = "active_sheet"
    const val SHEET_HANDLE = "active_sheet_handle"
    const val ACTION_DOCK = "active_action_dock"
    const val SLIDE_BAR = "slide_to_confirm"
    const val QUICK_COMM = "quick_comm_bar"
    const val CALL_CUSTOMER = "call_customer"
    const val BOTTOM_NAV = "bottom_nav"
}

/**
 * An order token ("#S-0042", "#P-0042") that never wraps: one line, no soft wrap, measured at its full width so a
 * pre-order token stays intact on a 360 dp screen at 1.3x font scale.
 */
@Composable
fun OrderTokenText(
    orderNumber: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = OrderKind.displayToken(orderNumber),
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Visible,
        modifier = modifier.testTag(RiderTestTags.ORDER_TOKEN),
    )
}

/**
 * "Pre-order · Tomorrow 12:30 PM", "Scheduled · 7:30 PM" or "Bulk · 40 items · 1:00 PM"; nothing for a standard
 * order. The slot is the server's `scheduled_for` (see [RiderOrder.scheduledSlotMs]) relative to [nowMs].
 */
fun orderKindLabel(
    order: RiderOrder,
    scheduled: String,
    preOrder: String,
    bulk: String,
    items: String,
    nowMs: Long = order.scheduledSlotMs ?: 0L,
    tomorrow: String = "Tomorrow",
    numericDate: Boolean = false,
): String? {
    val slot = order.scheduledSlotMs?.let { Format.slot(it, nowMs, tomorrow, numericDate) }
    return when (order.orderKind) {
        OrderKind.STANDARD -> null
        OrderKind.BULK -> listOfNotNull(bulk, items, slot).joinToString(" · ")
        OrderKind.SCHEDULED -> {
            val name = if (OrderKind.isPreOrderToken(order.orderNumber)) preOrder else scheduled
            listOfNotNull(name, slot).joinToString(" · ")
        }
    }
}

@Composable
fun OrderKindBadge(order: RiderOrder, modifier: Modifier = Modifier) {
    val label = orderKindLabel(
        order = order,
        scheduled = tr(S.ORDER_KIND_SCHEDULED),
        preOrder = tr(S.ORDER_KIND_PREORDER),
        bulk = tr(S.ORDER_KIND_BULK),
        items = tr(S.ORDER_ITEMS, order.itemCount),
        nowMs = PlatformClock.nowMillis(),
        tomorrow = tr(S.SLOT_TOMORROW),
        numericDate = LocalLang.current == Lang.TA,
    ) ?: return
    val c = SandosTheme.colors
    val bulk = order.orderKind == OrderKind.BULK
    val upcoming = order.kitchenQueue == KitchenQueue.UPCOMING
    val upcomingNote = tr(S.KITCHEN_UPCOMING)
    val tint = if (bulk) c.amber else c.ember
    Row(
        modifier = modifier
            .testTag(RiderTestTags.ORDER_KIND_BADGE)
            .clip(RoundedCornerShape(10.dp))
            .background(if (bulk) c.amberSoft else c.emberSoft)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            // An order still waiting for its prep time says so to TalkBack; the hourglass shows it on screen.
            .semantics(mergeDescendants = true) { if (upcoming) stateDescription = upcomingNote },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = when {
                upcoming -> Icons.Rounded.HourglassTop
                bulk -> Icons.Rounded.Groups
                else -> Icons.Rounded.Schedule
            },
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(13.dp),
        )
        // One line at any width: a long Tamil slot steps its size down instead of wrapping or ending in "…".
        AutoShrinkText(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            minFontSize = 9.sp,
        )
    }
}

/** The whole-order note of a bulk / scheduled order, when the server sends one. */
@Composable
fun OrderNoteLine(order: RiderOrder, modifier: Modifier = Modifier) {
    val note = order.deliveryInstructions?.trim()?.takeIf { it.isNotEmpty() } ?: return
    Text(
        text = note,
        style = MaterialTheme.typography.bodySmall,
        color = SandosTheme.colors.textSecondary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}
