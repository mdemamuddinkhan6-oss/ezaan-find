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
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.RingCommand
import com.example.data.RingStatus
import com.example.data.UiState
import com.example.data.UserRecord
import com.example.device.DistanceFormatter
import com.example.ui.components.BatteryBadge
import com.example.ui.components.SharingStatusPill
import com.example.ui.components.UserAvatar
import com.example.ui.theme.SpaceGroteskFamily

@Composable
fun AdminScreen(
    usersState: UiState<List<UserRecord>>,
    emailVerified: Boolean,
    onSendVerificationEmail: () -> Unit,
    onRingUser: (String, RingCommand) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Admin Console · एडमिन",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface
                )
                Text(
                    text = "All registered users & remote ring command",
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
                                text = "Email verification required by Firestore rules",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onErrorContainer
                            )
                        }
                        Text(
                            text = "Verify mdemamuddinkhan6@gmail.com to read all users and send ringCommand updates.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onErrorContainer
                        )
                        Button(onClick = onSendVerificationEmail) {
                            Text("Send Verification Email")
                        }
                    }
                }
            }
        }

        when (usersState) {
            is UiState.Loading -> {
                item {
                    Text(
                        text = "Loading users... / लोड हो रहा है...",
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
                            text = usersState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            is UiState.Success -> {
                if (usersState.data.isEmpty()) {
                    item {
                        Text(
                            text = "No users found yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                    }
                } else {
                    items(usersState.data, key = { it.uid.ifBlank { it.userId } }) { user ->
                        AdminUserCard(
                            user = user,
                            onOpenMaps = {
                                if (user.hasCoords) {
                                    val uri = Uri.parse(
                                        "geo:${user.lat},${user.lng}?q=${user.lat},${user.lng}(${Uri.encode(user.name)})"
                                    )
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                    } catch (_: Exception) {
                                        try {
                                            context.startActivity(
                                                Intent(
                                                    Intent.ACTION_VIEW,
                                                    Uri.parse("https://maps.google.com/?q=${user.lat},${user.lng}")
                                                )
                                            )
                                        } catch (_: Exception) {
                                        }
                                    }
                                }
                            },
                            onRing = { onRingUser(user.uid, RingCommand.RING) },
                            onStop = { onRingUser(user.uid, RingCommand.STOP) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminUserCard(
    user: UserRecord,
    onOpenMaps: () -> Unit,
    onRing: () -> Unit,
    onStop: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val isRinging = user.parsedRingStatus == RingStatus.RINGING || user.parsedRingCommand == RingCommand.RING

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainerLowest,
        border = BorderStroke(
            width = if (isRinging) 1.6.dp else 1.dp,
            color = if (isRinging) colors.secondary else colors.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_user_card_${user.userId}")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(name = user.name, online = user.online, size = 46.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(user.name, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                    Text(
                        text = "@${user.userId} · ${user.deviceModel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
                BatteryBadge(percent = user.batteryPercent, charging = user.charging)
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SharingStatusPill(consent = user.consent, sharing = user.sharing)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = colors.surfaceContainer
                ) {
                    Text(
                        text = "Ring: ${user.ringStatus}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Phone, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                    Text(user.mobile, style = MaterialTheme.typography.labelSmall.copy(fontFamily = SpaceGroteskFamily), color = colors.onSurface)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = DistanceFormatter.formatRelativeTime(user.lastSeen?.seconds),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            if (user.hasCoords) {
                Text(
                    text = String.format(
                        java.util.Locale.US,
                        "Lat %.5f, Lng %.5f (±%.0fm)",
                        user.lat, user.lng, user.accuracy
                    ),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Medium
                    ),
                    color = colors.primary
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onOpenMaps,
                    enabled = user.hasCoords,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.Directions, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Maps")
                }
                Button(
                    onClick = if (isRinging) onStop else onRing,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRinging) colors.error else colors.secondary,
                        contentColor = if (isRinging) colors.onError else colors.onSecondary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("admin_ring_btn_${user.userId}")
                ) {
                    Icon(
                        imageVector = if (isRinging) Icons.Rounded.NotificationsOff else Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(if (isRinging) "Stop · बंद" else "Ring · रिंग")
                }
            }
        }
    }
}
