package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.spatialagents.app.backend.AgentStatus

/**
 * Minimal Cloud Crystal status indicator: crisp colored dot + semantic label directly on glass,
 * with no permanent pill border or heavy box fill.
 */
@Composable
fun StatusBadge(
    status: AgentStatus,
    modifier: Modifier = Modifier,
) {
    val accent = SpatialPalette.colorFor(status)
    Row(
        modifier = modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Text(
            text = status.label.uppercase(),
            color = accent,
            style = PicoTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
