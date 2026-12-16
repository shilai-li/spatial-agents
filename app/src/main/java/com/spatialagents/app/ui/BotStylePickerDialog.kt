package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.spatialagents.app.spatial.BotStyleOption

/**
 * Cloud Crystal modal picker letting users switch live between:
 * - Role-matched Grok-style [BotStyleOption.SWARM_BLOBS]
 * - Classic [BotStyleOption.CUTE_DOT]
 * - Any of the 10 individual squishy 3D bot models (`bot_01`..`bot_10`).
 */
@Composable
fun BotStylePickerDialog(
    selectedStyle: BotStyleOption,
    onSelect: (BotStyleOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val featured = listOf(BotStyleOption.SWARM_BLOBS, BotStyleOption.CUTE_DOT)
    val blobPairs = BotStyleOption.TEN_BLOB_STYLES.chunked(2)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SpatialPalette.ScrimBg)
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 580.dp, max = 720.dp)
                .heightIn(max = 620.dp)
                .crystalSurface(
                    cornerRadius = 26.dp,
                    fill = SpatialPalette.PanelBg,
                    borderWidth = 1.2.dp,
                )
                .clickable(enabled = false, onClick = {})
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "3D Bot Style Studio",
                        color = SpatialPalette.TextPrimary,
                        style = PicoTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Applies live to the 3D Hub Orbit, pop-out 3D Pods, and MR Room Mode.",
                        color = SpatialPalette.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
                Button(
                    onClick = onDismiss,
                    size = ButtonDefaults.Small,
                    colors = CrystalButtons.borderless(),
                ) {
                    Text("Done", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            HorizontalDivider(color = SpatialPalette.CardBorder)

            // Featured modes: Swarm Blobs (Mix) & Cute Dot
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (opt in featured) {
                    BotStyleOptionCard(
                        option = opt,
                        selected = opt == selectedStyle,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelect(opt) },
                    )
                }
            }

            Text(
                text = "10 SQUISHY 3D BOT STYLES",
                color = SpatialPalette.TextMuted,
                style = PicoTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )

            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(blobPairs) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (opt in pair) {
                            BotStyleOptionCard(
                                option = opt,
                                selected = opt == selectedStyle,
                                modifier = Modifier.weight(1f),
                                onClick = { onSelect(opt) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BotStyleOptionCard(
    option: BotStyleOption,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val swatch = Color(option.accentHex)
    Row(
        modifier = modifier
            .crystalSurface(
                cornerRadius = 16.dp,
                fill = if (selected) swatch.copy(alpha = 0.16f) else SpatialPalette.SubCardBg,
                borderColor = if (selected) swatch.copy(alpha = 0.85f) else SpatialPalette.CardBorder,
                borderWidth = if (selected) 1.5.dp else 1.dp,
                hoverable = true,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(swatch)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = option.displayName,
                color = SpatialPalette.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = option.subtitle,
                color = SpatialPalette.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Text(
                text = "Active",
                color = swatch,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
