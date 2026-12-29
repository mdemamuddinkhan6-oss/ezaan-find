package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.NotificationsActive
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
import com.example.data.UiState
import com.example.device.DistanceFormatter
import com.example.ui.components.BatteryBadge
import com.example.ui.components.SharingStatusPill
import java.util.Locale

@Composable
fun MyDevicesScreen(
    devicesState: UiState<List<DeviceRecord>>,
    currentDeviceId: String,
    onRingDevice: (String, Boolean) -> Unit,
    onAlertDevice: (String, String) -> Unit,
    onLockDevice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    var alertTargetId by remember { mutableStateOf<String?>(null) }
    var alertText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = "मेरे डिवाइस",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface
                )
                Text(
                    text = "सिर्फ़ आपके अपने अकाउंट से जुड़े सहमत डिवाइस यहाँ दिखते हैं।",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }

        when (devicesState) {
            is UiState.Loading -> {
                item {
                    Text(
                        text = "डिवाइस लोड हो रहे हैं...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            is UiState.Error -> {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = devicesState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            is UiState.Success -> {
                if (devicesState.data.isEmpty()) {
                    item {
                        Text(
                            text = "अभी कोई डिवाइस रजिस्टर नहीं है।",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                    }
                } else {
                    items(devicesState.data, key = { it.effectiveId }) { device ->
                        MyDeviceCard(
                            device = device,
                            isThisDevice = device.effectiveId == currentDeviceId,
                            onOpenMap = {
                                if (device.hasCoords) {
                                    val url = "https://maps.google.com/?q=${device.latitude},${device.longitude}"
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                    } catch (_: Exception) {
                                    }
                                }
                            },
                            onRing = { onRingDevice(device.effectiveId, true) },
                            onAlert = {
                                alertTargetId = device.effectiveId
                                alertText = ""
                            },
                            onLock = { onLockDevice(device.effectiveId) }
                        )
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "कमांड के लिए इंटरनेट चालू होना और ऐप का Force-stop न होना ज़रूरी है। फ़ोन लॉक के लिए उस फ़ोन में Device Admin चालू होना चाहिए।",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }

    if (alertTargetId != null) {
        AlertDialog(
            onDismissRequest = { alertTargetId = null },
            title = { Text("अलर्ट संदेश भेजें") },
            text = {
                OutlinedTextField(
                    value = alertText,
                    onValueChange = { if (it.length <= 240) alertText = it },
                    label = { Text("बड़ा संदेश (अधिकतम 240 अक्षर)") },
                    placeholder = { Text("उदाहरण: यह फ़ोन खो गया है, कृपया कॉल करें") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("device_alert_message_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = alertTargetId ?: return@Button
                        onAlertDevice(id, alertText)
                        alertTargetId = null
                    },
                    modifier = Modifier.testTag("device_alert_send_button")
                ) {
                    Text("भेजें")
                }
            },
            dismissButton = {
                TextButton(onClick = { alertTargetId = null }) { Text("रद्द करें") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MyDeviceCard(
    device: DeviceRecord,
    isThisDevice: Boolean,
    onOpenMap: () -> Unit,
    onRing: () -> Unit,
    onAlert: () -> Unit,
    onLock: () -> Unit
) {
    val colors = MaterialTheme.colorScheme

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLowest,
        border = BorderStroke(
            width = if (isThisDevice) 1.5.dp else 1.dp,
            color = if (isThisDevice) colors.primary.copy(alpha = 0.6f) else colors.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("my_device_card_${device.effectiveId}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = colors.primary, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = device.deviceName.ifBlank { device.model.ifBlank { "Android फ़ोन" } },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface
                        )
                        if (isThisDevice) {
                            Surface(color = colors.primaryContainer, shape = RoundedCornerShape(50)) {
                                Text(
                                    text = "यह फ़ोन",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "${if (device.online) "ऑनलाइन" else "ऑफ़लाइन"} · v${device.appVersion}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
                BatteryBadge(percent = device.batteryLevel, charging = device.isCharging)
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SharingStatusPill(consent = device.consent, sharing = device.sharing)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = DistanceFormatter.formatRelativeTime(device.lastSeen?.seconds),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            if (device.hasCoords) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "%.5f, %.5f · %.1f km/h",
                            device.latitude, device.longitude, device.speedKmh
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.primary
                    )
                    OutlinedButton(onClick = onOpenMap, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("मैप")
                    }
                }
            }

            // Live Command Statuses
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusChip("Ring: ${device.ringStatus}", device.ringStatusReason)
                StatusChip("Alert: ${device.alertStatus}", device.alertStatusReason)
                StatusChip("Lock: ${device.lockStatus}", device.lockStatusReason)
                if (device.wipeStatus != "idle" || device.wipeStatusReason.isNotBlank()) {
                    StatusChip("Wipe: ${device.wipeStatus}", device.wipeStatusReason)
                }
            }

            // Self-service action buttons
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = onRing,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("my_device_ring_${device.effectiveId}")
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Ring", maxLines = 1)
                }
                Button(
                    onClick = onAlert,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.secondary,
                        contentColor = colors.onSecondary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("my_device_alert_${device.effectiveId}")
                ) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Alert", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onLock,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("my_device_lock_${device.effectiveId}")
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Lock", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun StatusChip(label: String, reason: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (label.contains("failed")) colors.errorContainer else colors.surfaceContainer
    ) {
        Text(
            text = if (reason.isNotBlank()) "$label ($reason)" else label,
            style = MaterialTheme.typography.labelSmall,
            color = if (label.contains("failed")) colors.onErrorContainer else colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
