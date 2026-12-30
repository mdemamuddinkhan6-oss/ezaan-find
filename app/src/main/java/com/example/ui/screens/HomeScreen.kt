package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.UserRecord
import com.example.device.BatteryReading
import com.example.device.DistanceFormatter
import com.example.device.LiveFixSnapshot
import com.example.device.SyncStatusSnapshot
import com.example.ui.components.BatteryBadge
import com.example.ui.components.EmbeddedOsmMap
import com.example.ui.components.SharingStatusPill
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LiveGreen
import com.example.ui.theme.SpaceGroteskFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    record: UserRecord?,
    userEmail: String?,
    emailVerified: Boolean,
    isOwnerEmail: Boolean,
    localBattery: BatteryReading,
    liveFix: LiveFixSnapshot,
    syncStatus: SyncStatusSnapshot,
    serviceRunning: Boolean,
    gpsEnabled: Boolean,
    missingPermissionHint: Boolean,
    onOpenPermissions: () -> Unit,
    onStartSharing: () -> Unit,
    onPauseSharing: () -> Unit,
    onOpenConsent: () -> Unit,
    onSendVerificationEmail: () -> Unit,
    onTestRing: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val consent = record?.consent == true; val nowState = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(System.currentTimeMillis()) }; val followState = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }; androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); nowState.value = System.currentTimeMillis() } }; val tickNowMs = nowState.value
    val sharing = record?.sharing == true && serviceRunning

    val showLat = if (liveFix.hasFix) liveFix.latitude else record?.resolvedLat ?: 0.0
    val showLng = if (liveFix.hasFix) liveFix.longitude else record?.resolvedLng ?: 0.0
    val showAcc = if (liveFix.hasFix) liveFix.accuracy else record?.accuracy ?: 0.0
    val showSpeed = if (liveFix.hasFix) liveFix.speedKmh else record?.speedKmh ?: 0.0
    val hasCoords = (showLat != 0.0 || showLng != 0.0)
    val updatedSec = if (liveFix.updatedAtMs > 0L && sharing) {
        liveFix.updatedAtMs / 1000L
    } else {
        record?.effectiveLastSeenSec
    }

    val lastSentText = if (syncStatus.lastSentAtMs > 0L) {
        val formatted = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(syncStatus.lastSentAtMs))
        String.format(Locale.US, "Last location sent: %s, accuracy %.0fm", formatted, syncStatus.lastAccuracyM)
    } else {
        "Last location sent: अभी प्रतीक्षा में"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                UserAvatar(name = record?.name ?: userEmail.orEmpty(), online = sharing, size = 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record?.name?.ifBlank { "EZAAN यूज़र" } ?: "EZAAN यूज़र",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface
                    )
                    Text(
                        text = "@${record?.userId.orEmpty()} · v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                BatteryBadge(percent = localBattery.percent, charging = localBattery.charging)
            }
        }

        if (!gpsEnabled) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = colors.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                        Icon(Icons.Rounded.GpsOff, contentDescription = null, tint = colors.onErrorContainer)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "फ़ोन का GPS / Location बंद है — लाइव लोकेशन के लिए चालू करें",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                } catch (_: Exception) {}
                            },
                            modifier = Modifier.height(48.dp)
                        ) { Text("GPS चालू करें") }
                    }
                }
            }
        }

        if (missingPermissionHint) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = colors.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = colors.onErrorContainer)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "लोकेशन अनुमति हटी हुई है — अनुमति दें",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = onOpenPermissions, modifier = Modifier.height(48.dp)) { Text("ठीक करें") }
                    }
                }
            }
        }

        if (!syncStatus.lastError.isNullOrBlank()) {
            item {
                Surface(shape = RoundedCornerShape(14.dp), color = colors.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = syncStatus.lastError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (!emailVerified) {
            item {
                Surface(shape = RoundedCornerShape(18.dp), color = colors.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(14.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.MarkEmailRead,
                            contentDescription = null,
                            tint = colors.onSecondaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (isOwnerEmail) "Admin Panel खोलने हेतु अपना ईमेल वेरीफ़ाई करें" else "ईमेल वेरीफ़ाई नहीं है",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = onSendVerificationEmail,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.secondary, contentColor = colors.onSecondary),
                            modifier = Modifier.height(48.dp).testTag("send_verification_email_button")
                        ) { Text("Verify") }
                    }
                }
            }
        }

        // Live Sharing Hero Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.surfaceContainerLowest,
                tonalElevation = 2.dp,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (sharing && consent) LiveGreen.copy(alpha = 0.5f) else colors.outlineVariant.copy(alpha = 0.6f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SharingStatusPill(consent = consent, sharing = sharing)
                        Text(
                            text = "अपडेट: ${DistanceFormatter.DistanceFormatter.formatRelativeTime(updatedSec)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = when {
                            sharing && consent -> "लाइव लोकेशन चालू है"
                            consent -> "शेयरिंग रुकी हुई है"
                            else -> "पहले सहमति आवश्यक है"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface
                    )
                    Text(
                        text = lastSentText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = SpaceGroteskFamily),
                        color = if (syncStatus.lastSentAtMs > 0L) LiveGreen else colors.onSurfaceVariant,
                        modifier = Modifier.testTag("last_location_sent_status")
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = {
                            when {
                                !consent -> onOpenConsent()
                                sharing -> onPauseSharing()
                                else -> onStartSharing()
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (sharing && consent) colors.secondary else colors.primary,
                            contentColor = if (sharing && consent) colors.onSecondary else colors.onPrimary
                        ),
                        modifier = Modifier.fillMaxWidth().height(54.dp).testTag("home_toggle_sharing_button")
                    ) {
                        Icon(
                            imageVector = if (sharing && consent) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                !consent -> "अनुमति दें"
                                sharing -> "शेयरिंग रोकें (Pause)"
                                else -> "लाइव लोकेशन चालू करें"
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            }
        }

        // Embedded OpenStreetMap Live View
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.surfaceContainerLowest,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                    ) {
                        Text("मेरी लाइव लोकेशन (OSM मैप)", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                        if (hasCoords) {
                            OutlinedButton(
                                onClick = {
                                    val uri = Uri.parse("https://maps.google.com/?q=$showLat,$showLng")
                                    try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (_: Exception) {}
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Maps")
                            }
                        }
                    }

                    Text("EZAAN Find v1.5 - last update " + DistanceFormatter.formatRelativeTime(updatedSec) + " (" + ((tickNowMs / 1000 - (updatedSec ?: 0L)).coerceAtLeast(0)) + " sec pehle)", style = MaterialTheme.typography.labelLarge); if (!sharing) { Text("Live sharing band hai ya service ruk gayi hai. Neeche Sharing ON karo, Location permission Allow all the time rakho aur GPS ON rakho. Map last mili location dikha raha hai.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }; Row { OutlinedButton(onClick = { followState.value = !followState.value }) { Text(if (followState.value) "Follow ON" else "Follow OFF - ON karo") } }; EmbeddedOsmMap(
                        EmbeddedOsmMap(latitude = showLat,
                        longitude = showLng,
                        accuracy = showAcc,
                        hasCoords = hasCoords,
                        follow = followState.value,
                        markerLabel = "आप"
                    )
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceContainerLowest,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeTelemetryRow(
                        Icons.Rounded.GpsFixed,
                        "निर्देशांक",
                        if (hasCoords) String.format(Locale.US, "%.5f, %.5f (±%.0fm)", showLat, showLng, showAcc) else "रुका हुआ"
                    )
                    HomeTelemetryRow(
                        Icons.Rounded.Speed,
                        "स्पीड",
                        if (hasCoords) String.format(Locale.US, "%.1f km/h", showSpeed) else "0.0 km/h"
                    )
                    HomeTelemetryRow(
                        Icons.Rounded.BatteryChargingFull,
                        "बैटरी",
                        "${localBattery.percent}% ${if (localBattery.charging) "(चार्ज हो रहा है)" else "(चार्जिंग बंद)"}"
                    )
                    HomeTelemetryRow(
                        Icons.Rounded.PhoneAndroid,
                        "फ़ोन मॉडल",
                        record?.deviceModel?.ifBlank { "Android" } ?: "Android"
                    )
                }
            }
        }

        item {
            Surface(shape = RoundedCornerShape(14.dp), color = colors.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "कमांड के लिए इंटरनेट चालू होना और ऐप का Force-stop न होना ज़रूरी है। फोन बंद होने पर केवल आखिरी लोकेशन दिखेगी।",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onOpenConsent,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("home_open_consent_button")
                ) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("सहमति स्क्रीन देखें")
                }

                OutlinedButton(
                    onClick = onTestRing,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("home_test_ring_button")
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("रिंग टेस्ट करें")
                }

                Button(
                    onClick = onLogout,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceContainerHigh, contentColor = colors.onSurface),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("home_logout_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("लॉग आउट")
                }
            }
        }
    }
}

@Composable
private fun HomeTelemetryRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String
) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(colors.surfaceContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.SemiBold),
            color = colors.onSurface
        )
    }
}
