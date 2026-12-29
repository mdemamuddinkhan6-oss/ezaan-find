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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DoNotDisturbOff
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.DeviceRecord
import com.example.device.DeviceAdminHelper
import com.example.device.PermissionSnapshot
import com.example.ui.theme.LiveGreen
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
fun SurakshaScreen(
    snapshot: PermissionSnapshot,
    currentUser: FirebaseUser,
    currentDeviceId: String,
    myDevices: List<DeviceRecord>,
    ringConsent: Boolean,
    alertConsent: Boolean,
    onToggleRingConsent: (Boolean) -> Unit,
    onToggleAlertConsent: (Boolean) -> Unit,
    onRequestFineLocation: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onRequestFullScreenIntent: () -> Unit,
    onRequestDndAccess: () -> Unit,
    onEnableDeviceAdmin: () -> Unit,
    onDisableDeviceAdmin: () -> Unit,
    onTriggerRemoteWipe: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showWipeDialog by remember { mutableStateOf(false) }
    var selectedTargetId by remember(currentDeviceId) { mutableStateOf(currentDeviceId) }
    var wipePassword by remember { mutableStateOf("") }
    var resetWord by remember { mutableStateOf("") }
    var wipeBusy by remember { mutableStateOf(false) }
    var wipeError by remember { mutableStateOf<String?>(null) }

    val openFindMyDevice = {
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(DeviceAdminHelper.GOOGLE_FIND_MY_DEVICE_URL))
            )
        } catch (_: Exception) {
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(bottom = 2.dp)) {
                Text(
                    text = "मेरा फ़ोन / सुरक्षा",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface
                )
                Text(
                    text = "अनुमतियाँ, Device Admin और फ़ोन सुरक्षा सेटिंग्स",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }

        // Permissions
        item {
            PermissionRowCard(Icons.Rounded.LocationOn, "सटीक लोकेशन (Fine Location)", snapshot.fineLocation, false, onRequestFineLocation, "perm_fine_location")
        }
        item {
            PermissionRowCard(Icons.Rounded.GpsFixed, "हमेशा लोकेशन (Allow all the time)", snapshot.backgroundLocation, false, onRequestBackgroundLocation, "perm_background_location")
        }
        item {
            PermissionRowCard(Icons.Rounded.Notifications, "नोटिफिकेशन (Notifications)", snapshot.notifications, false, onRequestNotifications, "perm_notifications")
        }
        item {
            PermissionRowCard(Icons.Rounded.BatterySaver, "बैटरी छूट (Battery Optimization)", snapshot.batteryExemption, false, onRequestBatteryExemption, "perm_battery")
        }
        item {
            PermissionRowCard(Icons.Rounded.Fullscreen, "फुल-स्क्रीन अलर्ट (Android 14+)", snapshot.fullScreenIntent, true, onRequestFullScreenIntent, "perm_fullscreen_intent")
        }
        item {
            PermissionRowCard(Icons.Rounded.DoNotDisturbOff, "DND एक्सेस (Optional, रिंग हेतु)", snapshot.dndAccess, true, onRequestDndAccess, "perm_dnd")
        }

        // Device Admin Section
        item {
            Spacer(Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceContainerLowest,
                border = BorderStroke(
                    1.dp,
                    if (snapshot.deviceAdminGranted) LiveGreen.copy(alpha = 0.5f) else colors.outlineVariant.copy(alpha = 0.6f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AdminPanelSettings,
                            contentDescription = null,
                            tint = if (snapshot.deviceAdminGranted) LiveGreen else colors.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Device Admin सुरक्षा", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                            Text(
                                text = if (snapshot.deviceAdminGranted) "स्थिति: सक्रिय (चालू)" else "स्थिति: बंद",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (snapshot.deviceAdminGranted) LiveGreen else colors.error
                            )
                        }
                    }
                    Text(
                        text = "यह आपकी स्पष्ट अनुमति से केवल फ़ोन लॉक करने और आपके अपने पासवर्ड + RESET कन्फर्मेशन पर फैक्टरी रीसेट की सुविधा देता है।",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    Button(
                        onClick = if (snapshot.deviceAdminGranted) onDisableDeviceAdmin else onEnableDeviceAdmin,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (snapshot.deviceAdminGranted) colors.surfaceContainerHigh else colors.primary,
                            contentColor = if (snapshot.deviceAdminGranted) colors.onSurface else colors.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("device_admin_toggle_button")
                    ) {
                        Text(if (snapshot.deviceAdminGranted) "Device Admin बंद करें" else "Device Admin चालू करें")
                    }
                }
            }
        }

        // Command Consents synced to device + user doc
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceContainerLowest,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("कमांड सहमति", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("रिंग अलार्म अनुमति", style = MaterialTheme.typography.bodyMedium)
                            Text("तेज़ आवाज़ में फ़ोन बजाने हेतु", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                        Switch(checked = ringConsent, onCheckedChange = onToggleRingConsent, modifier = Modifier.testTag("switch_ring_consent"))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("फुल-स्क्रीन अलर्ट अनुमति", style = MaterialTheme.typography.bodyMedium)
                            Text("बड़े संदेश और आवाज़ के लिए", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                        Switch(checked = alertConsent, onCheckedChange = onToggleAlertConsent, modifier = Modifier.testTag("switch_alert_consent"))
                    }
                }
            }
        }

        // DANGER ZONE: Factory Reset / Wipe (Strictly Own Phone Self-Service, NEVER Admin)
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.errorContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, colors.error.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = colors.error)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "खतरा क्षेत्र: फैक्टरी रीसेट (Wipe)",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.onErrorContainer
                        )
                    }
                    Text(
                        text = "सावधान! सारा डेटा (फ़ोटो, ऐप, सेटिंग) हमेशा के लिए मिट जाएगा। यह केवल आप खुद अपने पासवर्ड और 'RESET' लिखकर चला सकते हैं — एडमिन कभी नहीं।",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onErrorContainer
                    )
                    Button(
                        onClick = {
                            wipePassword = ""
                            resetWord = ""
                            wipeError = null
                            selectedTargetId = currentDeviceId
                            showWipeDialog = true
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.error,
                            contentColor = colors.onError
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("open_wipe_dialog_button")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("अपना फ़ोन रीसेट करें")
                    }
                    OutlinedButton(
                        onClick = openFindMyDevice,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Google Find My Device खोलें")
                    }
                }
            }
        }

        // Honest limits footer
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "सीमाएं: कमांड के लिए इंटरनेट और ऐप का Force-stop न होना ज़रूरी है। फोन बंद होने पर केवल आखिरी लोकेशन दिखेगी। SMS OTP के लिए Firebase Blaze बिलिंग चाहिए (नकली OTP नहीं है)।",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }

    if (showWipeDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!wipeBusy) {
                    wipePassword = ""
                    resetWord = ""
                    showWipeDialog = false
                }
            },
            title = { Text("फ़ोन फैक्टरी रीसेट कन्फर्म करें") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "सारा डेटा मिट जाएगा और वापस नहीं आएगा।",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error
                    )
                    if (myDevices.size > 1) {
                        Text("कौन सा अपना फ़ोन?", style = MaterialTheme.typography.labelMedium)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            myDevices.forEach { dev ->
                                FilterChip(
                                    selected = selectedTargetId == dev.effectiveId,
                                    onClick = { selectedTargetId = dev.effectiveId },
                                    label = {
                                        Text(
                                            if (dev.effectiveId == currentDeviceId) "यह फ़ोन (${dev.model})"
                                            else dev.deviceName.ifBlank { dev.model }
                                        )
                                    }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = wipePassword,
                        onValueChange = { wipePassword = it },
                        label = { Text("अपना पासवर्ड दोबारा डालें") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().testTag("wipe_password_input")
                    )
                    OutlinedTextField(
                        value = resetWord,
                        onValueChange = { resetWord = it },
                        label = { Text("पक्का करने के लिए RESET लिखें") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("wipe_reset_word_input")
                    )
                    if (wipeError != null) {
                        Text(wipeError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = colors.error)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !wipeBusy && wipePassword.isNotBlank() && resetWord == "RESET",
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.error,
                        contentColor = colors.onError
                    ),
                    onClick = {
                        wipeError = null
                        val enteredPassword = wipePassword
                        wipePassword = "" // clear immediately from UI state
                        val email = currentUser.email
                        if (email.isNullOrBlank()) {
                            wipeError = "अकाउंट ईमेल नहीं मिला।"
                            return@Button
                        }
                        wipeBusy = true
                        scope.launch {
                            try {
                                val cred = EmailAuthProvider.getCredential(email, enteredPassword)
                                currentUser.reauthenticate(cred).await()
                                if (selectedTargetId == currentDeviceId) {
                                    if (!DeviceAdminHelper.isAdminActive(context)) {
                                        wipeError = "Device Admin बंद है — कृपया इसे चालू करें या Google Find My Device इस्तेमाल करें।"
                                    } else {
                                        val res = DeviceAdminHelper.wipeNow(context)
                                        if (res.isFailure) {
                                            wipeError = res.exceptionOrNull()?.message
                                                ?: "Android policy ने wipe रोका — Google Find My Device इस्तेमाल करें।"
                                        } else {
                                            showWipeDialog = false
                                        }
                                    }
                                } else {
                                    onTriggerRemoteWipe(selectedTargetId)
                                    onShowMessage("दूसरे फ़ोन पर रीसेट आदेश भेजा गया")
                                    showWipeDialog = false
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                wipeError = "पासवर्ड गलत है या सत्यापन फेल हुआ।"
                            } finally {
                                wipeBusy = false
                                resetWord = ""
                            }
                        }
                    },
                    modifier = Modifier.testTag("wipe_confirm_button")
                ) {
                    if (wipeBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = colors.onError, strokeWidth = 2.dp)
                    } else {
                        Text("रीसेट करें")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !wipeBusy,
                    onClick = {
                        wipePassword = ""
                        resetWord = ""
                        showWipeDialog = false
                    }
                ) { Text("रद्द करें") }
            }
        )
    }
}

@Composable
private fun PermissionRowCard(
    icon: ImageVector,
    title: String,
    granted: Boolean,
    optional: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLowest,
        border = BorderStroke(
            1.dp,
            if (granted) LiveGreen.copy(alpha = 0.45f) else colors.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (granted) LiveGreen.copy(alpha = 0.14f) else colors.primaryContainer.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = if (granted) LiveGreen else colors.primary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.onSurface, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            if (granted) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = "अनुमति मिली", tint = LiveGreen, modifier = Modifier.size(24.dp))
            } else {
                Icon(
                    Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (optional) "वैकल्पिक" else "ज़रूरी",
                    tint = if (optional) colors.outline else colors.secondary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}
