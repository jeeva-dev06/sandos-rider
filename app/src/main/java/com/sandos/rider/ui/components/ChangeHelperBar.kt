package com.sandos.rider.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.domain.ChangeHelperCalculator
import com.sandos.rider.domain.ChangeResult
import com.sandos.rider.domain.TenderPreset
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format

private const val CUSTOM = "CUSTOM"

/** One-tap "customer gave ₹500 → return ₹85" helper for COD. Selection survives rotation. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ChangeHelperBar(orderAmount: Int, modifier: Modifier = Modifier) {
    val c = SandosTheme.colors
    val presets = ChangeHelperCalculator.presetsFor(orderAmount)
    // Saved as a String: preset name, CUSTOM, or "" for nothing selected.
    var selection by rememberSaveable(orderAmount) { mutableStateOf("") }
    var customText by rememberSaveable(orderAmount) { mutableStateOf("") }

    val result: ChangeResult? = when {
        selection == CUSTOM -> ChangeHelperCalculator.parseCustom(customText)
            ?.let { ChangeHelperCalculator.computeChange(orderAmount, it) }
        selection.isNotEmpty() -> presets.firstOrNull { it.name == selection }
            ?.let { ChangeHelperCalculator.forPreset(orderAmount, it) }
        else -> null
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            tr(S.CHANGE_TENDERED),
            style = MaterialTheme.typography.labelLarge,
            color = c.textSecondary,
            fontWeight = FontWeight.Bold,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            presets.forEach { preset ->
                val label = if (preset == TenderPreset.EXACT) tr(S.CHANGE_EXACT) else Format.rupees(preset.amount ?: 0)
                TenderChip(label, selection == preset.name) { selection = preset.name }
            }
            TenderChip(tr(S.CHANGE_CUSTOM), selection == CUSTOM) { selection = CUSTOM }
        }

        if (selection == CUSTOM) {
            OutlinedTextField(
                value = customText,
                onValueChange = { v -> customText = v.filter { it.isDigit() }.take(6) },
                singleLine = true,
                prefix = { Text("₹") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = SandosTheme.numeric.medium,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            )
        }

        when (result) {
            is ChangeResult.ReturnChange -> {
                Text(
                    tr(S.CHANGE_RETURN, Format.rupees(result.amount)),
                    style = SandosTheme.numeric.large,
                    color = c.emerald,
                )
                if (result.notes.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        result.notes.forEach { note ->
                            Text(
                                Format.rupees(note),
                                style = SandosTheme.numeric.small,
                                color = c.textPrimary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(c.emeraldSoft)
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
            is ChangeResult.Shortfall -> Text(
                tr(S.CHANGE_SHORT, Format.rupees(result.amount)),
                style = SandosTheme.numeric.large,
                color = c.crimson,
            )
            ChangeResult.Exact -> Text(
                tr(S.CHANGE_NO_CHANGE),
                style = SandosTheme.numeric.medium,
                color = c.textSecondary,
            )
            ChangeResult.Invalid, null -> Unit
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TenderChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = SandosTheme.colors
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = SandosTheme.numeric.small, fontWeight = FontWeight.Bold) },
        modifier = Modifier.heightIn(min = 48.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = c.cardElevated,
            labelColor = c.textPrimary,
            selectedContainerColor = c.emberSoft,
            selectedLabelColor = c.ember,
        ),
    )
}

@Preview(showBackground = true)
@Composable
private fun ChangeHelperBarPreview() {
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            ChangeHelperBar(orderAmount = 415, modifier = Modifier.padding(16.dp))
        }
    }
}
