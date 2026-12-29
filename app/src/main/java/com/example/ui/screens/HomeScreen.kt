package com.example.ui.screens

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
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.UserRecord
import com.example.device.BatteryReading
import com.example.device.DistanceFormatter
import com.example.ui.components.BatteryBadge
import com.example.ui.components.SharingStatusPill
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LiveGreen
import com.example.ui.theme.SpaceGroteskFamily

@Composable
fun HomeScreen(
    record: UserRecord?,
    userEmail: String?,
    emailVerified: Boolean,
    isAdmin: Boolean,
    localBattery: BatteryReading,
    serviceRunning: Boolean,
    onStartSharing: () -> Unit,
    onPauseSharing: () -> Unit,
    onOpenConsent: () -> Unit,
    onSendVerificationEmail: () -> Unit,
    onTestRing: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val consent = record?.consent == true
    val sharing = record?.sharing == true && serviceRunning

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                UserAvatar(name = record?.name ?: userEmail.orEmpty(), online = sharing, size = 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record?.name?.ifBlank { "EZAAN User" } ?: "EZAAN User",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface
                    )
                    Text(
                        text = buildString {
                            if (!record?.userId.isNullOrBlank()) append("@${record?.userId} · ")
                            append(userEmail.orEmpty())
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }

        // Unverified email notice (crucial for admin mdemamuddinkhan6@gmail.com)
        if (!emailVerified) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MarkEmailRead,
                            contentDescription = null,
                            tint = colors.onSecondaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isAdmin) "Verify admin email to unlock all users" else "Email not verified yet",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSecondaryContainer
                            )
                            Text(
                                text = "Tap to send verification link",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        Button(
                            onClick = onSendVerificationEmail,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.secondary,
                                contentColor = colors.onSecondary
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("send_verification_email_button")
                        ) {
                            Text("Verify")
                        }
                    }
                }
            }
        }

        // Live Sharing Hero Card
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = colors.surfaceContainerLowest,
                tonalElevation = 2.dp,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (sharing && consent) LiveGreen.copy(alpha = 0.45f) else colors.outlineVariant.copy(alpha = 0.6f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SharingStatusPill(consent = consent, sharing = sharing)
                        BatteryBadge(percent = localBattery.percent, charging = localBattery.charging)
                    }

                    Spacer(Modifier.height(14.dp))

                    Text(
                        text = when {
                            sharing && consent -> "Foreground tracking active"
                            consent -> "Sharing is paused"
                            else -> "Waiting for your consent"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface
                    )
                    Text(
                        text = when {
                            sharing && consent -> "नोटिफिकेशन चालू है — लोकेशन और बैटरी साझा हो रही है"
                            consent -> "लोकेशन अभी रुकी हुई है (Cleared)"
                            else -> "साझा करने से पहले आपकी सहमति आवश्यक है"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )

                    Spacer(Modifier.height(16.dp))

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
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("home_toggle_sharing_button")
                    ) {
                        Icon(
                            imageVector = if (sharing && consent) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                !consent -> "Review Consent · अनुमति दें"
                                sharing -> "Pause Sharing · शेयरिंग रोकें"
                                else -> "Start Live Sharing · लाइव करें"
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            }
        }

        // Telemetry Details Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.surfaceContainerLowest,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TelemetryRow(
                        icon = Icons.Rounded.GpsFixed,
                        label = "Last Location · लोकेशन",
                        value = if (record?.hasCoords == true) {
                            String.format(
                                java.util.Locale.US,
                                "%.5f, %.5f (±%.0fm)",
                                record.lat,
                                record.lng,
                                record.accuracy
                            )
                        } else {
                            "Cleared / रुका हुआ"
                        }
                    )
                    TelemetryRow(
                        icon = Icons.Rounded.BatteryChargingFull,
                        label = "Battery · बैटरी",
                        value = "${localBattery.percent}% ${if (localBattery.charging) "(Charging)" else "(Unplugged)"}"
                    )
                    TelemetryRow(
                        icon = Icons.Rounded.PhoneAndroid,
                        label = "Device · फ़ोन मॉडल",
                        value = record?.deviceModel?.ifBlank { "Android" } ?: "Android"
                    )
                    TelemetryRow(
                        icon = Icons.Rounded.Shield,
                        label = "Last Sync · अंतिम अपडेट",
                        value = DistanceFormatter.formatRelativeTime(record?.lastSeen?.seconds)
                    )
                }
            }
        }

        // Actions Card
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onOpenConsent,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("home_open_consent_button")
                ) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Consent Screen · सहमति देखें", style = MaterialTheme.typography.labelLarge)
                }

                OutlinedButton(
                    onClick = onTestRing,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("home_test_ring_button")
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Test Max-Volume Ring · रिंग टेस्ट", style = MaterialTheme.typography.labelLarge)
                }

                Button(
                    onClick = onLogout,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.surfaceContainerHigh,
                        contentColor = colors.onSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("home_logout_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Logout · लॉग आउट", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun TelemetryRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String
) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = colors.onSurface
            )
        }
    }
}
