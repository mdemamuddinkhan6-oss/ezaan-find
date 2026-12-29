package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.DeviceRecord
import com.example.data.RingCommand
import com.example.data.UiState
import com.example.data.UserRecord
import com.example.device.DistanceFormatter
import com.example.ui.components.BatteryBadge
import com.example.ui.components.SharingStatusPill
import com.example.ui.components.UserAvatar
import com.example.ui.theme.SpaceGroteskFamily
import java.util.Locale

@Composable
fun AdminScreen(
    usersState: UiState<List<UserRecord>>,
    devicesByUser: Map<String, List<DeviceRecord>>,
    emailVerified: Boolean,
    onSendVerificationEmail: () -> Unit,
    onRingUser: (String, RingCommand) -> Unit,
    onAlertUser: (String, String) -> Unit,
    onLockUser: (String) -> Unit,
    onRingDevice: (String, String, RingCommand) -> Unit,
    onAlertDevice: (String, String, String) -> Unit,
    onLockDevice: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    var alertTarget by remember { mutableStateOf<Pair<String, String?>?>(null) } // uid to optional deviceId
    var alertText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = "एडमिन पैनल",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface
                )
                Text(
                    text = "सभी यूज़र और उनके डिवाइस — केवल Ring / Alert / Lock (Wipe नहीं)",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }

        if (!emailVerified) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.MarkEmailRead, contentDescription = null, tint = colors.onErrorContainer)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "पहले एडमिन ईमेल वेरीफ़ाई करें",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onErrorContainer
                            )
                        }
                        Button(onClick = onSendVerificationEmail) {
                            Text("वेरीफ़िकेशन ईमेल भेजें")
                        }
                    }
                }
            }
        }

        when (usersState) {
            is UiState.Loading -> {
                item { Text("लोड हो रहा है...", color = colors.onSurfaceVariant) }
            }

            is UiState.Error -> {
                item {
                    Surface(shape = RoundedCornerShape(16.dp), color = colors.errorContainer, modifier = Modifier.fillMaxWidth()) {
                        Text(usersState.message, color = colors.onErrorContainer, modifier = Modifier.padding(14.dp))
                    }
                }
            }

            is UiState.Success -> {
                if (usersState.data.isEmpty()) {
                    item { Text("अभी कोई यूज़र नहीं मिला।", color = colors.onSurfaceVariant) }
                } else {
                    items(usersState.data, key = { it.uid.ifBlank { it.userId } }) { user ->
                        val devices = devicesByUser[user.uid].orEmpty()
                        AdminUserCard(
                            user = user,
                            devices = devices,
                            onOpenMaps = { lat, lng, name ->
                                val uri = Uri.parse("https://maps.google.com/?q=$lat,$lng")
                                try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (_: Exception) {}
                            },
                            onRingUser = { onRingUser(user.uid, RingCommand.RING) },
                            onAlertUser = { alertTarget = user.uid to null; alertText = "" },
                            onLockUser = { onLockUser(user.uid) },
                            onRingDevice = { devId -> onRingDevice(user.uid, devId, RingCommand.RING) },
                            onAlertDevice = { devId -> alertTarget = user.uid to devId; alertText = "" },
                            onLockDevice = { devId -> onLockDevice(user.uid, devId) }
                        )
                    }
                }
            }
        }
    }

    if (alertTarget != null) {
        AlertDialog(
            onDismissRequest = { alertTarget = null },
            title = { Text("अलर्ट संदेश भेजें") },
            text = {
                OutlinedTextField(
                    value = alertText,
                    onValueChange = { if (it.length <= 240) alertText = it },
                    label = { Text("संदेश (अधिकतम 240 अक्षर)") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val (uid, devId) = alertTarget ?: return@Button
                    if (devId == null) onAlertUser(uid, alertText) else onAlertDevice(uid, devId, alertText)
                    alertTarget = null
                }) { Text("भेजें") }
            },
            dismissButton = {
                TextButton(onClick = { alertTarget = null }) { Text("रद्द करें") }
            }
        )
    }
}

@Composable
private fun AdminUserCard(
    user: UserRecord,
    devices: List<DeviceRecord>,
    onOpenMaps: (Double, Double, String) -> Unit,
    onRingUser: () -> Unit,
    onAlertUser: () -> Unit,
    onLockUser: () -> Unit,
    onRingDevice: (String) -> Unit,
    onAlertDevice: (String) -> Unit,
    onLockDevice: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth().testTag("admin_user_card_${user.userId}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(name = user.name, online = user.online, size = 44.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(user.name, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                    Text("@${user.userId} · ${user.deviceModel}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                BatteryBadge(percent = user.batteryPercent, charging = user.charging)
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SharingStatusPill(consent = user.consent, sharing = user.sharing)
                Icon(Icons.Rounded.Phone, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                Text(user.mobile, style = MaterialTheme.typography.labelSmall.copy(fontFamily = SpaceGroteskFamily))
                Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                Text(DistanceFormatter.formatRelativeTime(user.lastSeen?.seconds), style = MaterialTheme.typography.labelSmall)
            }

            if (user.hasCoords) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = String.format(Locale.US, "%.5f, %.5f (±%.0fm)", user.lat, user.lng, user.accuracy),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Medium),
                        color = colors.primary
                    )
                    OutlinedButton(onClick = { onOpenMaps(user.lat, user.lng, user.name) }, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Rounded.Directions, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Maps")
                    }
                }
            }

            // Legacy User-level Ring / Alert / Lock
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = onRingUser, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Ring", maxLines = 1)
                }
                Button(
                    onClick = onAlertUser,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.secondary, contentColor = colors.onSecondary),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Alert", maxLines = 1)
                }
                OutlinedButton(onClick = onLockUser, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Lock", maxLines = 1)
                }
            }

            if (devices.isNotEmpty()) {
                Text("डिवाइस (${devices.size})", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                devices.forEach { dev ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.primary)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${dev.deviceName.ifBlank { dev.model }} · ${dev.batteryLevel}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = DistanceFormatter.formatRelativeTime(dev.lastSeen?.seconds),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "R:${dev.ringStatus} A:${dev.alertStatus} L:${dev.lockStatus}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { onRingDevice(dev.effectiveId) }, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Text("Ring")
                                }
                                OutlinedButton(onClick = { onAlertDevice(dev.effectiveId) }, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Text("Alert")
                                }
                                OutlinedButton(onClick = { onLockDevice(dev.effectiveId) }, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Text("Lock")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
