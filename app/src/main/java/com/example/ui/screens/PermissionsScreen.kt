package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DoNotDisturbOff
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.device.PermissionSnapshot
import com.example.ui.theme.LiveGreen

@Composable
fun PermissionsScreen(
    snapshot: PermissionSnapshot,
    onRequestFineLocation: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onRequestDndAccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(bottom = 4.dp)) {
                Text(
                    text = "Permissions · अनुमतियां",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface
                )
                Text(
                    text = "Tap each row to grant in Android settings",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }

        item {
            PermissionOneLineCard(
                icon = Icons.Rounded.LocationOn,
                title = "Fine Location · सटीक लोकेशन",
                granted = snapshot.fineLocation,
                optional = false,
                onClick = onRequestFineLocation,
                testTag = "perm_fine_location"
            )
        }
        item {
            PermissionOneLineCard(
                icon = Icons.Rounded.GpsFixed,
                title = "Background · Allow all the time",
                granted = snapshot.backgroundLocation,
                optional = false,
                onClick = onRequestBackgroundLocation,
                testTag = "perm_background_location"
            )
        }
        item {
            PermissionOneLineCard(
                icon = Icons.Rounded.Notifications,
                title = "Notifications · लाइव नोटिफिकेशन",
                granted = snapshot.notifications,
                optional = false,
                onClick = onRequestNotifications,
                testTag = "perm_notifications"
            )
        }
        item {
            PermissionOneLineCard(
                icon = Icons.Rounded.BatterySaver,
                title = "Battery Exemption · बैटरी छूट",
                granted = snapshot.batteryExemption,
                optional = false,
                onClick = onRequestBatteryExemption,
                testTag = "perm_battery"
            )
        }
        item {
            PermissionOneLineCard(
                icon = Icons.Rounded.DoNotDisturbOff,
                title = "DND Access (Optional) · रिंग के लिए",
                granted = snapshot.dndAccess,
                optional = true,
                onClick = onRequestDndAccess,
                testTag = "perm_dnd"
            )
        }

        item {
            Spacer(Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Phone switched off or no internet = only the last saved location is available. SMS OTP needs Firebase Blaze billing and is not faked.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }
    }
}

@Composable
private fun PermissionOneLineCard(
    icon: ImageVector,
    title: String,
    granted: Boolean,
    optional: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerLowest,
        border = BorderStroke(
            width = 1.dp,
            color = if (granted) LiveGreen.copy(alpha = 0.45f) else colors.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (granted) LiveGreen.copy(alpha = 0.14f) else colors.primaryContainer.copy(alpha = 0.6f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (granted) LiveGreen else colors.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            if (granted) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Granted",
                    tint = LiveGreen,
                    modifier = Modifier.size(24.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (optional) "Optional" else "Needed",
                    tint = if (optional) colors.outline else colors.secondary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}
