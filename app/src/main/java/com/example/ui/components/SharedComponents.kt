package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ChargingBoltGold
import com.example.ui.theme.LiveGreen
import com.example.ui.theme.LowBatteryRed
import com.example.ui.theme.PausedSlate
import com.example.ui.theme.SpaceGroteskFamily

@Composable
fun UserAvatar(
    name: String,
    online: Boolean,
    size: Dp = 46.dp,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val initials = name.trim()
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifBlank { "?" }

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(if (online) colors.primaryContainer else colors.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initials,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = if (online) colors.onPrimaryContainer else colors.onSurfaceVariant
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(13.dp)
                .clip(CircleShape)
                .background(colors.surfaceContainerLowest)
                .padding(2.dp)
                .clip(CircleShape)
                .background(if (online) LiveGreen else PausedSlate)
        )
    }
}

@Composable
fun SharingStatusPill(
    consent: Boolean,
    sharing: Boolean,
    modifier: Modifier = Modifier
) {
    val (bg, fg, label, icon) = when {
        consent && sharing -> StatusVisual(LiveGreen.copy(alpha = 0.14f), LiveGreen, "LIVE · लाइव", null)
        consent && !sharing -> StatusVisual(PausedSlate.copy(alpha = 0.14f), PausedSlate, "PAUSED · रुका", Icons.Rounded.PauseCircle)
        else -> StatusVisual(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            "CONSENT OFF · बंद",
            Icons.Rounded.Shield
        )
    }
    Surface(color = bg, shape = RoundedCornerShape(50), modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            if (icon == null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(fg)
                )
            } else {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
            }
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = fg
            )
        }
    }
}

private data class StatusVisual(
    val bg: Color,
    val fg: Color,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector?
)

@Composable
fun BatteryBadge(
    percent: Int,
    charging: Boolean,
    modifier: Modifier = Modifier
) {
    val safePct = percent.coerceIn(0, 100)
    val tint = when {
        charging -> ChargingBoltGold
        safePct <= 20 -> LowBatteryRed
        safePct <= 45 -> Color(0xFFD97706)
        else -> LiveGreen
    }
    val icon = when {
        charging -> Icons.Rounded.BatteryChargingFull
        safePct <= 20 -> Icons.Rounded.BatteryAlert
        else -> Icons.Rounded.BatteryStd
    }
    Surface(color = tint.copy(alpha = 0.12f), shape = RoundedCornerShape(10.dp), modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(icon, contentDescription = "Battery $safePct percent", tint = tint, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(3.dp))
            Text("$safePct%", style = MaterialTheme.typography.labelMedium, color = tint)
        }
    }
}
