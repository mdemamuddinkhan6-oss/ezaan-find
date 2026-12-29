package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.ui.components.EmbeddedOsmMap
import com.example.ui.components.SharingStatusPill
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LiveGreen
import com.example.ui.theme.SpaceGroteskFamily
import kotlinx.coroutines.delay
import java.util.Locale

private const val STALE_THRESHOLD_SECONDS = 120L

private enum class TrackHealth(val label: String) {
    LIVE("लाइव"),
    STALE("पुराना (Stale)"),
    OFFLINE("ऑफ़लाइन")
}

private data class SelectedTrackTarget(
    val uid: String,
    val deviceId: String? // null = legacy user record
)

private fun resolveHealth(online: Boolean, sharing: Boolean, updatedSec: Long, nowSec: Long): TrackHealth {
    if (!online || !sharing) return TrackHealth.OFFLINE
    if (updatedSec <= 0L) return TrackHealth.STALE
    val age = (nowSec - updatedSec).coerceAtLeast(0L)
    return if (age > STALE_THRESHOLD_SECONDS) TrackHealth.STALE else TrackHealth.LIVE
}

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
    onLockDevice: (String, String) -> Unit, onSetUserBlocked: (UserRecord, Boolean) -> Unit = { _, _ -> }, onDeleteUserData: (UserRecord) -> Unit = {}, onRefresh: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current

    var searchQuery by remember { mutableStateOf("") }
    var selectedTarget by remember { mutableStateOf<SelectedTrackTarget?>(null) }
    var followEnabled by remember { mutableStateOf(true) }
    var alertTarget by remember { mutableStateOf<Pair<String, String?>?>(null) } // uid to optional deviceId
    var alertText by remember { mutableStateOf("") }; var deleteTarget by remember { mutableStateOf<UserRecord?>(null) }
    var nowSeconds by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }

    // 1-second ticker so "X सेकंड पहले" and Live/Stale labels stay accurate in real time.
    LaunchedEffect(Unit) {
        while (true) {
            nowSeconds = System.currentTimeMillis() / 1000L
            delay(1_000L)
        }
    }

    val openGoogleMaps: (Double, Double) -> Unit = { lat, lng ->
        val uri = Uri.parse("https://maps.google.com/?q=$lat,$lng")
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {
        }
    }

    val allUsers = (usersState as? UiState.Success)?.data.orEmpty()
    val filteredUsers = remember(allUsers, devicesByUser, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) {
            allUsers
        } else {
            allUsers.filter { user ->
                val userMatches = user.userId.lowercase(Locale.ROOT).contains(q) ||
                    user.name.lowercase(Locale.ROOT).contains(q) ||
                    user.mobile.lowercase(Locale.ROOT).contains(q) ||
                    user.email.lowercase(Locale.ROOT).contains(q)
                val deviceMatches = devicesByUser[user.uid].orEmpty().any { dev ->
                    dev.deviceName.lowercase(Locale.ROOT).contains(q) ||
                        dev.model.lowercase(Locale.ROOT).contains(q)
                }
                userMatches || deviceMatches
            }
        }
    }

    // Resolve live tracking state for the currently selected user/device from real-time snapshots.
    val activeTrackUser = remember(allUsers, selectedTarget) {
        selectedTarget?.let { target -> allUsers.firstOrNull { it.uid == target.uid } }
    }
    val activeTrackDevice = remember(devicesByUser, selectedTarget) {
        val target = selectedTarget
        if (target?.deviceId != null) {
            devicesByUser[target.uid].orEmpty().firstOrNull { it.effectiveId == target.deviceId }
        } else {
            null
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "एडमिन पैनल (Verified Owner)",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface
                )
                Text(
                    text = "लाइव ट्रैकिंग · Ring / Alert / Lock · दूसरे यूज़र का Wipe बंद है",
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
                        Text(
                            text = "एडमिन एक्सेस के लिए ईमेल वेरीफ़ाई होना ज़रूरी है।",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onErrorContainer
                        )
                        Button(onClick = onSendVerificationEmail, modifier = Modifier.height(48.dp)) {
                            Text("वेरीफ़िकेशन ईमेल भेजें")
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("User ID, नाम या मोबाइल नंबर से खोजें") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Search") },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_search_input")) }; item { OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth().testTag("admin_refresh_button")) { Text("Refresh") } }; item { Spacer(Modifier.height(0.dp)
            )
        }

        // Live Tracking Panel (shown when a device or user is selected)
        if (selectedTarget != null && activeTrackUser != null) {
            item(key = "live_tracker_panel") {
                val isDevice = activeTrackDevice != null
                val title = if (isDevice) {
                    "${activeTrackUser.name} · ${activeTrackDevice!!.deviceName.ifBlank { activeTrackDevice.model }}"
                } else {
                    "${activeTrackUser.name} (@${activeTrackUser.userId})"
                }
                val lat = if (isDevice) activeTrackDevice!!.latitude else activeTrackUser.resolvedLat
                val lng = if (isDevice) activeTrackDevice!!.longitude else activeTrackUser.resolvedLng
                val acc = if (isDevice) activeTrackDevice!!.accuracy else activeTrackUser.accuracy
                val speedKmh = if (isDevice) activeTrackDevice!!.speedKmh else activeTrackUser.speedKmh
                val online = if (isDevice) activeTrackDevice!!.online else activeTrackUser.online
                val sharing = if (isDevice) (activeTrackDevice!!.sharing && activeTrackDevice.consent) else activeTrackUser.sharingLive
                val updatedSec = if (isDevice) {
                    activeTrackDevice!!.effectiveLocationUpdatedSec
                } else {
                    activeTrackUser.effectiveLastSeenSec
                }
                val hasCoords = sharing && (lat != 0.0 || lng != 0.0)
                val health = resolveHealth(online, sharing, updatedSec, nowSeconds)
                val markerLabel = if (isDevice) {
                    activeTrackDevice!!.deviceName.ifBlank { activeTrackUser.name }
                } else {
                    activeTrackUser.name
                }

                LiveTrackingPanel(
                    title = title,
                    health = health,
                    latitude = lat,
                    longitude = lng,
                    accuracy = acc,
                    speedKmh = speedKmh,
                    hasCoords = hasCoords,
                    updatedSec = updatedSec,
                    nowSeconds = nowSeconds,
                    followEnabled = followEnabled,
                    markerLabel = markerLabel,
                    onToggleFollow = { followEnabled = !followEnabled },
                    onOpenGoogleMaps = { openGoogleMaps(lat, lng) },
                    onClose = { selectedTarget = null }
                )
            }
        }

        when (usersState) {
            is UiState.Loading -> {
                item {
                    Text("डेटा लोड हो रहा है...", color = colors.onSurfaceVariant)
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
                            usersState.message,
                            color = colors.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            is UiState.Success -> {
                if (filteredUsers.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (searchQuery.isBlank()) "अभी कोई यूज़र नहीं मिला।" else "खोज के अनुसार कोई यूज़र/डिवाइस नहीं मिला।",
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(filteredUsers, key = { it.uid.ifBlank { it.userId } }) { user ->
                        val devices = devicesByUser[user.uid].orEmpty()
                        AdminUserCard(
                            user = user,
                            devices = devices,
                            nowSeconds = nowSeconds,
                            selectedTarget = selectedTarget,
                            onTrackUser = {
                                selectedTarget = SelectedTrackTarget(user.uid, null)
                                followEnabled = true
                            },
                            onTrackDevice = { devId ->
                                selectedTarget = SelectedTrackTarget(user.uid, devId)
                                followEnabled = true
                            },
                            onOpenMaps = openGoogleMaps,
                            onRingUser = { onRingUser(user.uid, RingCommand.RING) },
                            onAlertUser = { alertTarget = user.uid to null; alertText = "" },
                            onLockUser = { onLockUser(user.uid) },
                            onRingDevice = { devId -> onRingDevice(user.uid, devId, RingCommand.RING) },
                            onAlertDevice = { devId -> alertTarget = user.uid to devId; alertText = "" },
                            onLockDevice = { devId -> onLockDevice(user.uid, devId) }, onToggleBlocked = { onSetUserBlocked(user, !user.blocked) }, onDeleteData = { deleteTarget = user }
                        )
                    }
                }
            }
        }
    }

    if (deleteTarget != null) { AlertDialog(onDismissRequest = { deleteTarget = null }, title = { Text("User data delete karein?") }, text = { Text(deleteTarget!!.name + " (@" + deleteTarget!!.userId + ") ka sirf app data record Firestore se delete hoga. Phone wipe/reset nahi hoga.") }, confirmButton = { Button(onClick = { val target = deleteTarget!!; deleteTarget = null; onDeleteUserData(target) }, modifier = Modifier.testTag("admin_delete_confirm_button")) { Text("Delete karein") } }, dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Band karein") } }) }; if (alertTarget != null) {
        if (alertTarget != null) { AlertDialog(onDismissRequest = { alertTarget = null },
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
                Button(
                    onClick = {
                        val (uid, devId) = alertTarget ?: return@Button
                        if (devId == null) onAlertUser(uid, alertText) else onAlertDevice(uid, devId, alertText)
                        alertTarget = null
                    },
                    modifier = Modifier.height(48.dp)
                ) { Text("भेजें") }
            },
            dismissButton = {
                TextButton(
                    onClick = { alertTarget = null },
                    modifier = Modifier.height(48.dp)
                ) { Text("रद्द करें") }
            }
        )
    }
}

    } @Composable
 private fun LiveTrackingPanel(
    title: String,
    health: TrackHealth,
    latitude: Double,
    longitude: Double,
    accuracy: Double,
    speedKmh: Double,
    hasCoords: Boolean,
    updatedSec: Long,
    nowSeconds: Long,
    followEnabled: Boolean,
    markerLabel: String,
    onToggleFollow: () -> Unit,
    onOpenGoogleMaps: () -> Unit,
    onClose: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainerLowest,
        border = BorderStroke(1.5.dp, colors.primary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_live_tracking_panel")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.GpsFixed, contentDescription = null, tint = colors.primary)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                    Text(
                        text = "अंतिम अपडेट: ${DistanceFormatter.formatRelativeTime(updatedSec, nowSeconds)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
                HealthPill(health = health)
                IconButton(onClick = onClose, modifier = Modifier.testTag("admin_close_tracker_button")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close map")
                }
            }

            EmbeddedOsmMap(
                latitude = latitude,
                longitude = longitude,
                accuracy = accuracy,
                hasCoords = hasCoords,
                follow = followEnabled,
                markerLabel = markerLabel,
                modifier = Modifier.height(240.dp)
            )

            if (hasCoords) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = String.format(Locale.US, "%.5f, %.5f (±%.0fm)", latitude, longitude, accuracy),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Medium
                        ),
                        color = colors.primary,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                    Text(
                        text = String.format(Locale.US, "%.1f km/h", speedKmh),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = SpaceGroteskFamily),
                        color = colors.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    text = if (health == TrackHealth.OFFLINE) {
                        "डिवाइस ऑफ़लाइन है या लाइव शेयरिंग बंद है।"
                    } else {
                        "GPS लोकेशन की प्रतीक्षा है।"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = followEnabled,
                    onClick = onToggleFollow,
                    leadingIcon = {
                        Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text(if (followEnabled) "ऑटो-सेंटर चालू" else "ऑटो-सेंटर बंद") },
                    modifier = Modifier.height(48.dp).testTag("admin_follow_toggle")
                )
                Spacer(Modifier.weight(1f))
                if (hasCoords) {
                    OutlinedButton(
                        onClick = onOpenGoogleMaps,
                        modifier = Modifier.height(48.dp).testTag("admin_open_gmaps_button")
                    ) {
                        Icon(Icons.Rounded.Directions, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Google Maps")
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthPill(health: TrackHealth) {
    val colors = MaterialTheme.colorScheme
    val (bg, fg, dot) = when (health) {
        TrackHealth.LIVE -> Triple(LiveGreen.copy(alpha = 0.14f), LiveGreen, LiveGreen)
        TrackHealth.STALE -> Triple(colors.tertiaryContainer, colors.onTertiaryContainer, colors.tertiary)
        TrackHealth.OFFLINE -> Triple(colors.errorContainer, colors.onErrorContainer, colors.error)
    }
    Surface(shape = RoundedCornerShape(999.dp), color = bg) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dot)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = health.label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = fg
            )
        }
    }
}

@Composable
private fun AdminUserCard(
    user: UserRecord,
    devices: List<DeviceRecord>,
    nowSeconds: Long,
    selectedTarget: SelectedTrackTarget?,
    onTrackUser: () -> Unit,
    onTrackDevice: (String) -> Unit,
    onOpenMaps: (Double, Double) -> Unit,
    onRingUser: () -> Unit,
    onAlertUser: () -> Unit,
    onLockUser: () -> Unit,
    onRingDevice: (String) -> Unit,
    onAlertDevice: (String) -> Unit,
    onLockDevice: (String) -> Unit, onToggleBlocked: () -> Unit = {}, onDeleteData: () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val userHealth = resolveHealth(user.online, user.sharingLive, user.effectiveLastSeenSec, nowSeconds)
    val userSelected = selectedTarget?.uid == user.uid && selectedTarget.deviceId == null

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainerLowest,
        border = BorderStroke(
            width = if (userSelected) 1.5.dp else 1.dp,
            color = if (userSelected) colors.primary else colors.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_user_card_${user.userId}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(name = user.name, online = userHealth == TrackHealth.LIVE, size = 44.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(user.name, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                    Text(
                        "@${user.userId} · ${user.deviceModel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
                BatteryBadge(percent = user.batteryPercent, charging = user.resolvedCharging)
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                HealthPill(health = userHealth)
                SharingStatusPill(consent = user.consent, sharing = user.sharing)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                Text(
                    text = DistanceFormatter.formatRelativeTime(user.effectiveLastSeenSec, nowSeconds),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Phone, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                Text(user.mobile, style = MaterialTheme.typography.labelSmall.copy(fontFamily = SpaceGroteskFamily))
                Text(
                    text = "· R:${user.ringStatus} A:${user.alertStatus} L:${user.lockStatus}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onTrackUser,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("लाइव मैप")
                }
                if (user.hasCoords) {
                    OutlinedButton(
                        onClick = { onOpenMaps(user.resolvedLat, user.resolvedLng) },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Directions, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Maps")
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onRingUser, modifier = Modifier.weight(1f).height(48.dp)) {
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

            if (user.blocked) { Text(text = "BLOCKED — sharing band hai", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }; Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton(onClick = onToggleBlocked, modifier = Modifier.weight(1f).testTag("admin_block_button_" + user.uid)) { Text(if (user.blocked) "Unblock" else "Block") }; OutlinedButton(onClick = onDeleteData, modifier = Modifier.weight(1f).testTag("admin_delete_button_" + user.uid)) { Text("Data Delete") } }; if (devices.isNotEmpty()) {
                Text(
                    "डिवाइस (${devices.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant
                )
                devices.forEach { dev ->
                    val devHealth = resolveHealth(dev.online, dev.sharingLive, dev.effectiveLocationUpdatedSec, nowSeconds)
                    val devSelected = selectedTarget?.uid == user.uid && selectedTarget.deviceId == dev.effectiveId
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (devSelected) colors.primaryContainer.copy(alpha = 0.4f) else colors.surfaceContainerLow,
                        border = if (devSelected) BorderStroke(1.dp, colors.primary) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onTrackDevice(dev.effectiveId) }
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.primary)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${dev.deviceName.ifBlank { dev.model }} · ${dev.batteryLevel}%${if (dev.isCharging) " ⚡" else ""}",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                HealthPill(health = devHealth)
                            }
                            Text(
                                text = "अंतिम अपडेट: ${DistanceFormatter.formatRelativeTime(dev.effectiveLocationUpdatedSec, nowSeconds)}" +
                                    if (dev.hasCoords) String.format(Locale.US, " · %.4f, %.4f", dev.latitude, dev.longitude) else "",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = SpaceGroteskFamily),
                                color = colors.onSurfaceVariant
                            )
                            Text(
                                text = buildString {
                                    append("R:${dev.ringStatus}")
                                    if (dev.ringStatusReason.isNotBlank()) append("(${dev.ringStatusReason})")
                                    append(" · A:${dev.alertStatus}")
                                    if (dev.alertStatusReason.isNotBlank()) append("(${dev.alertStatusReason})")
                                    append(" · L:${dev.lockStatus}")
                                    if (dev.lockStatusReason.isNotBlank()) append("(${dev.lockStatusReason})")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(onClick = { onTrackDevice(dev.effectiveId) }, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Text("ट्रैक", maxLines = 1)
                                }
                                OutlinedButton(onClick = { onRingDevice(dev.effectiveId) }, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Text("Ring", maxLines = 1)
                                }
                                OutlinedButton(onClick = { onAlertDevice(dev.effectiveId) }, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Text("Alert", maxLines = 1)
                                }
                                OutlinedButton(onClick = { onLockDevice(dev.effectiveId) }, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Text("Lock", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
