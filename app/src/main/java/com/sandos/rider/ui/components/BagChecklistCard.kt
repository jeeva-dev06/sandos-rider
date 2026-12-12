package com.sandos.rider.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.NoFood
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.ItemFlag
import com.sandos.rider.data.api.OrderItem
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme

/**
 * Bag verification checklist shown at the counter. Every item row is one large toggle target.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BagChecklistCard(
    items: List<OrderItem>,
    checkedIds: Set<String>,
    noCutlery: Boolean,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SandosTheme.colors
    val checkedCount = items.count { it.id in checkedIds }
    val shape = RoundedCornerShape(22.dp)

    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.hairline, shape)
            .padding(vertical = 14.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(tr(S.BAG_CHECK), style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                Text(tr(S.BAG_CHECK_HINT), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
            Spacer(Modifier.width(12.dp))
            val done = checkedCount == items.size && items.isNotEmpty()
            Text(
                text = "$checkedCount/${items.size}",
                style = SandosTheme.numeric.medium,
                color = if (done) colors.emerald else colors.textPrimary,
            )
        }

        if (noCutlery) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.crimsonSoft)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.NoFood, null, tint = colors.crimson, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(tr(S.NO_CUTLERY), style = MaterialTheme.typography.titleSmall, color = colors.crimson)
            }
        }

        Spacer(Modifier.height(8.dp))
        for (item in items) {
            BagItemRow(item = item, checked = item.id in checkedIds, onToggle = { onToggle(item.id) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BagItemRow(item: OrderItem, checked: Boolean, onToggle: () -> Unit) {
    val colors = SandosTheme.colors
    val isFree = ItemFlag.FREE_OFFER in item.flags
    val rowTint = if (isFree) colors.emeraldSoft else Color.Transparent
    val nameColor = when {
        checked -> colors.textMuted
        isFree -> colors.emerald
        else -> colors.textPrimary
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(rowTint)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .heightIn(min = 64.dp)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckSquare(checked)
        Spacer(Modifier.width(12.dp))
        Text(
            text = "${item.qty}×",
            style = SandosTheme.numeric.medium,
            color = if (checked) colors.textMuted else colors.textPrimary,
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium,
                color = nameColor,
                textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None,
            )
            if (!item.note.isNullOrBlank()) {
                Text(
                    text = item.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            val chips = item.flags.filter { it != ItemFlag.VEG }
            if (chips.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (flag in chips) FlagChip(flag)
                }
            }
        }
    }
}

@Composable
private fun CheckSquare(checked: Boolean) {
    val colors = SandosTheme.colors
    val fill by animateColorAsState(
        targetValue = if (checked) colors.emerald else Color.Transparent,
        animationSpec = tween(180),
        label = "checkFill",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) colors.emerald else colors.textMuted,
        animationSpec = tween(180),
        label = "checkBorder",
    )
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(fill)
            .border(2.dp, borderColor, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = checked,
            enter = scaleIn(tween(180)) + fadeIn(tween(180)),
            exit = scaleOut(tween(120)) + fadeOut(tween(120)),
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onEmber, modifier = Modifier.size(30.dp))
        }
    }
}

@Composable
private fun FlagChip(flag: ItemFlag) {
    val colors = SandosTheme.colors
    val (text, fg, bg) = when (flag) {
        ItemFlag.FREE_OFFER -> Triple(tr(S.FREE_OFFER), colors.emerald, colors.emeraldSoft)
        ItemFlag.FRAGILE_DRINK -> Triple(tr(S.FRAGILE_DRINK), colors.amber, colors.amberSoft)
        ItemFlag.HOT_FOOD -> Triple(tr(S.HOT_FOOD), colors.ember, colors.emberSoft)
        ItemFlag.VEG -> return
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = fg,
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF100F0E, widthDp = 380)
@Composable
private fun BagChecklistCardPreview() {
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            Box(Modifier.padding(12.dp)) {
                BagChecklistCard(
                    items = listOf(
                        OrderItem("1", "Smash Burger", 2, setOf(ItemFlag.HOT_FOOD), "No onions"),
                        OrderItem("2", "Loaded Fries", 1, setOf(ItemFlag.FREE_OFFER)),
                        OrderItem("3", "Cold Coffee", 1, setOf(ItemFlag.FRAGILE_DRINK)),
                        OrderItem("4", "Brownie", 1),
                    ),
                    checkedIds = setOf("1"),
                    noCutlery = true,
                    onToggle = {},
                )
            }
        }
    }
}
