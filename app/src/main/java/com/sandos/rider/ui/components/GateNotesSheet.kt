package com.sandos.rider.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DoorBack
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.DemoFixturesV11
import com.sandos.rider.data.api.GateNote
import com.sandos.rider.data.api.GateTag
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.bi
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format

private const val MAX_NOTE_CHARS = 160

private fun gateTagIcon(tag: GateTag): ImageVector = when (tag) {
    GateTag.SECURITY_ID -> Icons.Rounded.Badge
    GateTag.KEYCARD_LIFT -> Icons.Rounded.Key
    GateTag.BACK_GATE -> Icons.Rounded.DoorBack
    GateTag.CALL_AT_GATE -> Icons.Rounded.Call
}

private fun gateTagKey(tag: GateTag): S = when (tag) {
    GateTag.SECURITY_ID -> S.GATE_TAG_SECURITY_ID
    GateTag.KEYCARD_LIFT -> S.GATE_TAG_KEYCARD
    GateTag.BACK_GATE -> S.GATE_TAG_BACK_GATE
    GateTag.CALL_AT_GATE -> S.GATE_TAG_CALL
}

/** Note text in the rider's language, falling back to the other language. */
private fun localisedNote(note: GateNote, lang: Lang): String {
    val primary = if (lang == Lang.TA) note.noteTa else note.note
    val other = if (lang == Lang.TA) note.note else note.noteTa
    return primary.ifBlank { other }
}

@Composable
private fun GateTagChip(tag: GateTag) {
    val colors = SandosTheme.colors
    Row(
        Modifier
            .background(colors.cardElevated, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(gateTagIcon(tag), null, tint = colors.ember, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(5.dp))
        Text(
            tr(gateTagKey(tag)),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Compact tappable banner for the active-delivery screen: the best (most verified) gate note,
 * or a subtle "no notes · add one" state.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GateNoteCard(
    notes: List<GateNote>,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SandosTheme.colors
    val lang = LocalLang.current
    val best = notes.maxByOrNull { it.verifiedByCount }
    val shape = RoundedCornerShape(18.dp)

    if (best == null) {
        Row(
            modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(onClick = onOpen)
                .background(colors.card, shape)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.DoorBack, null, tint = colors.textMuted, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                tr(S.GATE_NONE),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textMuted,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.Add, null, tint = colors.ember, modifier = Modifier.size(20.dp))
            Text(
                bi("Add", "சேர்"),
                style = MaterialTheme.typography.labelLarge,
                color = colors.ember,
            )
        }
        return
    }

    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onOpen)
            .background(colors.card, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Rounded.VerifiedUser, null, tint = colors.emerald, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "${best.buildingName} · ${tr(S.GATE_VERIFIED_BY, best.verifiedByCount)}",
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (best.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) { best.tags.forEach { GateTagChip(it) } }
            }
            val text = localisedNote(best, lang)
            if (text.isNotBlank()) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Gate notes for a building: verified notes + navigate-to-gate, and a form to save a new gate pin.
 * The ViewModel stamps GPS when [onSave] is called.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GateNotesSheet(
    buildingName: String,
    notes: List<GateNote>,
    onSave: (List<GateTag>, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = SandosTheme.colors
    val lang = LocalLang.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selected by remember { mutableStateOf(emptyList<GateTag>()) }
    var noteText by remember { mutableStateOf("") }
    val best = notes.maxByOrNull { it.verifiedByCount }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.canvas,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(tr(S.GATE_NOTES), style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
            Text(buildingName, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)

            // (a) existing notes
            if (notes.isEmpty()) {
                Text(tr(S.GATE_NONE), style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
            } else {
                notes.sortedByDescending { it.verifiedByCount }.forEach { n ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(colors.card, RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.VerifiedUser, null, tint = colors.emerald, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                tr(S.GATE_VERIFIED_BY, n.verifiedByCount),
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.emerald,
                                modifier = Modifier.weight(1f),
                            )
                            if (n.updatedAtEpochMs > 0) {
                                Text(
                                    Format.shortDate(n.updatedAtEpochMs),
                                    style = SandosTheme.numeric.small,
                                    color = colors.textMuted,
                                )
                            }
                        }
                        if (n.tags.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) { n.tags.forEach { GateTagChip(it) } }
                        }
                        val text = localisedNote(n, lang)
                        if (text.isNotBlank()) {
                            Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                        }
                    }
                }
            }
            if (best != null) {
                Button(
                    onClick = { launchGateNavigation(context, best.actualGateLat, best.actualGateLng, buildingName) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.ember, contentColor = colors.onEmber),
                ) {
                    Icon(Icons.Rounded.Navigation, null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr(S.GATE_NAVIGATE), style = MaterialTheme.typography.titleSmall, maxLines = 2)
                }
            }

            // (b) save form
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.hairline),
            )
            Text(tr(S.GATE_SAVE), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GateTag.entries.forEach { tag ->
                    val on = tag in selected
                    FilterChip(
                        selected = on,
                        onClick = { selected = if (on) selected - tag else selected + tag },
                        modifier = Modifier.heightIn(min = 48.dp),
                        label = { Text(tr(gateTagKey(tag)), style = MaterialTheme.typography.labelLarge) },
                        leadingIcon = { Icon(gateTagIcon(tag), null, modifier = Modifier.size(18.dp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.emberSoft,
                            selectedLabelColor = colors.ember,
                            selectedLeadingIconColor = colors.ember,
                        ),
                    )
                }
            }
            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it.take(MAX_NOTE_CHARS) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(tr(S.GATE_NOTE_HINT)) },
                supportingText = {
                    Text("${noteText.length}/$MAX_NOTE_CHARS", style = SandosTheme.numeric.small, color = colors.textMuted)
                },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
            )
            Button(
                onClick = { onSave(selected, noteText.trim()) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.ember, contentColor = colors.onEmber),
            ) {
                Text(tr(S.GATE_SAVE), style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

private fun launchGateNavigation(context: Context, lat: Double, lng: Double, label: String) {
    val mapsIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$lat,$lng&mode=d"))
        .setPackage("com.google.android.apps.maps")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(mapsIntent)
    } catch (e: ActivityNotFoundException) {
        val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(label)})"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(geoIntent)
        } catch (ignored: ActivityNotFoundException) {
            // No navigation app installed.
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF100F0E, widthDp = 380)
@Composable
private fun GateNoteCardPreview() {
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GateNoteCard(
                    notes = DemoFixturesV11.gateNotes(DemoFixturesV11.OMR_TECH_PARK_KEY, System.currentTimeMillis()),
                    onOpen = {},
                )
                GateNoteCard(notes = emptyList(), onOpen = {})
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF100F0E, widthDp = 380, heightDp = 800)
@Composable
private fun GateNotesSheetPreview() {
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            GateNotesSheet(
                buildingName = "Tidel Park",
                notes = DemoFixturesV11.gateNotes(DemoFixturesV11.TIDEL_PARK_KEY, System.currentTimeMillis()),
                onSave = { _, _ -> },
                onDismiss = {},
            )
        }
    }
}
