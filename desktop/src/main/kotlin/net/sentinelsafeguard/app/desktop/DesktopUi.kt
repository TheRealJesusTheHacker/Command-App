package net.sentinelsafeguard.app.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import net.sentinelsafeguard.app.ui.TierLogic
import net.sentinelsafeguard.app.ui.theme.SentinelDangerBright
import net.sentinelsafeguard.app.ui.theme.SentinelGreen
import net.sentinelsafeguard.app.ui.theme.SentinelGreenDim
import net.sentinelsafeguard.app.ui.theme.SentinelMuted
import net.sentinelsafeguard.app.ui.theme.SentinelOutline
import net.sentinelsafeguard.app.ui.theme.SentinelSurface
import net.sentinelsafeguard.app.ui.theme.SentinelSurfaceHigh
import net.sentinelsafeguard.app.ui.theme.SentinelSurfaceLow
import net.sentinelsafeguard.app.ui.theme.SentinelSurfaceTop

// ---------------------------------------------------------------------------
// Desktop 1.1.0 shared component kit — the phone's Emerald Depth
// language as reusable desktop pieces, so every screen draws from
// the same cards, tiers, chips and bands instead of ad-hoc
// styling. Reduced-motion: the makeover adds NO custom animation
// specs anywhere; state changes are Material's own subtle
// transitions or instant cuts.
// ---------------------------------------------------------------------------

private val HandCursor = PointerIcon(java.awt.Cursor(java.awt.Cursor.HAND_CURSOR))

/** Surface tier a card sits on (the phone's elevation language). */
enum class CardTier { LOW, BASE, HIGH, TOP }

/** The one card: tier fill, hairline outline, shared 16dp shape. */
@Composable
fun SentinelCard(
    modifier: Modifier = Modifier,
    tier: CardTier = CardTier.BASE,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val fill = when (tier) {
        CardTier.LOW -> SentinelSurfaceLow
        CardTier.BASE -> SentinelSurface
        CardTier.HIGH -> SentinelSurfaceHigh
        CardTier.TOP -> SentinelSurfaceTop
    }
    val colors = CardDefaults.cardColors(containerColor = fill)
    val border = BorderStroke(1.dp, SentinelOutline)
    val shape = MaterialTheme.shapes.medium
    if (onClick == null) {
        Card(modifier, shape = shape, colors = colors, border = border, content = content)
    } else {
        Card(
            onClick = onClick,
            modifier = modifier.pointerHoverIcon(HandCursor),
            shape = shape, colors = colors, border = border, content = content,
        )
    }
}

/** Screen header: monospace eyebrow over the bold title — the
 *  brand voice the phone's screens use — with room for actions. */
@Composable
fun ScreenHeader(
    title: String,
    eyebrow: String? = null,
    actions: @Composable (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            if (eyebrow != null) {
                Text(
                    eyebrow.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = SentinelGreenDim,
                )
            }
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        if (actions != null) actions()
    }
}

/** Section label inside a screen (monospace, muted). */
@Composable
fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = SentinelMuted,
        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
    )
}

data class StatCell(val label: String, val value: String)

/** Stat band: top-tier cards with display numerals — the phone's
 *  instrument readouts. */
@Composable
fun StatBand(cells: List<StatCell>, modifier: Modifier = Modifier) {
    if (cells.isEmpty()) return
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (cell in cells) {
            SentinelCard(Modifier.weight(1f), tier = CardTier.TOP) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        cell.value,
                        style = MaterialTheme.typography.displaySmall,
                        color = SentinelGreen,
                    )
                    Text(
                        cell.label.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = SentinelMuted,
                    )
                }
            }
        }
    }
}

enum class ChipTone { NEUTRAL, GOOD, WARN, BAD }

/** Small status chip on the high tier (the phone's MirrorChip
 *  family), tone carried by the text colour. */
@Composable
fun StatusChip(text: String, tone: ChipTone = ChipTone.NEUTRAL) {
    val fg = when (tone) {
        ChipTone.NEUTRAL -> SentinelMuted
        ChipTone.GOOD -> SentinelGreen
        ChipTone.WARN -> MaterialTheme.colorScheme.tertiary
        ChipTone.BAD -> SentinelDangerBright
    }
    Card(
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.cardColors(containerColor = SentinelSurfaceHigh),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/** Client tier chip — Family rides the top tier in green (never
 *  charged), Friends the high tier (20% off line), Standard
 *  renders nothing (the unmarked default). The tier comes from
 *  the shared TierLogic derivation, exactly as the phone
 *  computes it (tierState first, record flags as fallback). */
@Composable
fun TierChip(tier: TierLogic.Tier) {
    if (tier == TierLogic.Tier.STANDARD) return
    val fill = if (tier == TierLogic.Tier.FAMILY) SentinelSurfaceTop else SentinelSurfaceHigh
    Card(
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.cardColors(containerColor = fill),
    ) {
        Text(
            TierLogic.label(tier).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = SentinelGreen,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/** Drawer rail item: muted icon at rest, emerald when active,
 *  active row filled with the top tier — the hunt18 drawer
 *  treatment from the phone. */
@Composable
fun RailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val fill = when {
        selected -> SentinelSurfaceTop
        hovered -> SentinelSurfaceHigh
        else -> Color.Transparent
    }
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().pointerHoverIcon(HandCursor).hoverable(interaction),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = fill),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) SentinelGreen else SentinelMuted,
                modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

/** Styled scrollbar in the theme's colours (desktop finish). */
@Composable
fun SentinelScrollbar(adapter: androidx.compose.foundation.v2.ScrollbarAdapter, modifier: Modifier = Modifier) {
    VerticalScrollbar(
        adapter = adapter,
        modifier = modifier,
        style = ScrollbarStyle(
            minimalHeight = 48.dp,
            thickness = 10.dp,
            shape = MaterialTheme.shapes.small,
            hoverDurationMillis = 300,
            unhoverColor = SentinelSurfaceHigh,
            hoverColor = SentinelGreenDim,
        ),
    )
}

@Composable
fun LazyScrollbar(state: LazyListState, modifier: Modifier = Modifier) {
    SentinelScrollbar(rememberScrollbarAdapter(state), modifier)
}

@Composable
fun PlainScrollbar(state: ScrollState, modifier: Modifier = Modifier) {
    SentinelScrollbar(rememberScrollbarAdapter(state), modifier)
}

/** USD from cents, the estate's established format. */
fun formatUsd(cents: Long): String =
    if (cents < 0) "-" + formatUsd(-cents)
    else "${cents / 100}.${(cents % 100).toString().padStart(2, '0')} USD"

/**
 * Structured renderer for server JSON — label/value rows and
 * nested cards instead of a raw text dump, for payloads whose
 * shape is the server's (CToS case detail, OSINT results).
 * Values are the server's own; long lists truncate with an
 * honest count line, never silently.
 */
@Composable
fun JsonTree(element: JsonElement, depth: Int = 0) {
    when (element) {
        is JsonObject -> {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                for ((key, value) in element.entries) {
                    if (value is JsonNull) continue
                    if (value is JsonPrimitive) {
                        Row {
                            Text(
                                key,
                                style = MaterialTheme.typography.labelMedium,
                                color = SentinelMuted,
                                modifier = Modifier.width(170.dp),
                            )
                            Text(value.content, style = MaterialTheme.typography.bodyMedium)
                        }
                    } else {
                        Text(
                            key,
                            style = MaterialTheme.typography.labelMedium,
                            color = SentinelMuted,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Box(Modifier.padding(start = 12.dp)) { JsonTree(value, depth + 1) }
                    }
                }
            }
        }
        is JsonArray -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val shown = element.take(50)
                for (item in shown) {
                    if (item is JsonPrimitive) {
                        Text("• ${item.content}", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        SentinelCard(Modifier.fillMaxWidth(), tier = CardTier.LOW) {
                            Box(Modifier.padding(10.dp)) { JsonTree(item, depth + 1) }
                        }
                    }
                }
                if (element.size > shown.size) {
                    Text(
                        "… and ${element.size - shown.size} more (list truncated in this view)",
                        style = MaterialTheme.typography.bodySmall,
                        color = SentinelMuted,
                    )
                }
            }
        }
        is JsonPrimitive -> Text(element.content, style = MaterialTheme.typography.bodyMedium)
        JsonNull -> Unit
    }
}

/** Recessed well for secondary payloads (keeps the base black
 *  from swallowing long structured content). */
@Composable
fun WellCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    SentinelCard(modifier, tier = CardTier.LOW, content = content)
}
