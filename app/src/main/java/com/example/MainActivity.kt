package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.EzaanRepository
import com.example.data.UiState
import com.example.device.BatteryReader
import com.example.device.DeviceAdminHelper
import com.example.device.DevicePrefs
import com.example.device.PermissionChecker
import com.example.device.RingAlarmPlayer
import com.example.device.TrackingStateBus
import com.example.service.EzaanTrackingService
import com.example.ui.MainViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.performLogout
import com.example.ui.i18n.AppLanguage
import com.example.ui.screens.AdminScreen
import com.example.ui.screens.ConsentScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MyDevicesScreen
import com.example.ui.screens.RingReceiverOverlay
import com.example.ui.screens.SurakshaScreen
import com.example.ui.theme.EzaanTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            EzaanTheme {
                EzaanAppRoot()
            }
        }
    }
}

private enum class AppTab(
    val tag: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("tab_home", "होम", Icons.Rounded.Home, Icons.Outlined.Home),
    DEVICES("tab_devices", "मेरे डिवाइस", Icons.Rounded.Devices, Icons.Outlined.Devices),
    SURAKSHA("tab_suraksha", "सुरक्षा", Icons.Rounded.Shield, Icons.Outlined.Shield),
    ADMIN("tab_admin", "एडमिन", Icons.Rounded.AdminPanelSettings, Icons.Outlined.AdminPanelSettings)
}

@Composable
private fun EzaanAppRoot() {
    val context = LocalContext.current
    var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }
    val authRepository = remember(context) { EzaanRepository(context) }

    DisposableEffect(Unit) {
        val auth = Firebase.auth
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            repository = authRepository,
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        key(user.uid) {
            AuthenticatedEzaanApp(user = user)
        }
    }
}

@Composable
private fun AuthenticatedEzaanApp(user: FirebaseUser) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val testAlarmPlayer = remember(context) { RingAlarmPlayer(context) }
    val deviceId = remember(context) { DevicePrefs.getDeviceId(context) }

    val viewModel: MainViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                MainViewModel(
                    repository = EzaanRepository(db),
                    currentUserId = user.uid,
                    deviceId = DevicePrefs.getDeviceId(app),
                    currentUser = user
                )
            }
        }
    )

    val myRecordState by viewModel.myRecord.collectAsStateWithLifecycle()
    val myDevicesState by viewModel.myDevices.collectAsStateWithLifecycle()
    val adminUsersState by viewModel.adminUsers.collectAsStateWithLifecycle()
    val adminDevicesByUser by viewModel.adminDevicesByUser.collectAsStateWithLifecycle()
    val localBattery by viewModel.localBattery.collectAsStateWithLifecycle()
    val serviceRunning by TrackingStateBus.serviceRunning.collectAsStateWithLifecycle()
    val serviceRingActive by TrackingStateBus.ringActive.collectAsStateWithLifecycle()
    val alertState by TrackingStateBus.alertState.collectAsStateWithLifecycle()
    val liveFix by TrackingStateBus.liveFix.collectAsStateWithLifecycle()
    val syncStatus by TrackingStateBus.syncStatus.collectAsStateWithLifecycle()
    val isVerifiedAdmin by viewModel.isVerifiedAdmin.collectAsStateWithLifecycle()
    val testRingActive by viewModel.testRingActive.collectAsStateWithLifecycle()

    val record = (myRecordState as? UiState.Success)?.data
    val myDevicesList = (myDevicesState as? UiState.Success)?.data.orEmpty()

    var currentTab by remember { mutableStateOf(AppTab.HOME) }
    var showConsentScreen by remember { mutableStateOf(false) }
    var consentAutoPrompted by remember { mutableStateOf(false) }
    var permissionSnapshot by remember { mutableStateOf(PermissionChecker.snapshot(context)) }
    var ringConsent by remember { mutableStateOf(DevicePrefs.isRingConsent(context)) }
    var alertConsent by remember { mutableStateOf(DevicePrefs.isAlertConsent(context)) }
    var emailVerified by remember { mutableStateOf(user.isEmailVerified) }
    var missingPermHint by remember { mutableStateOf(false) }

    val tabs = remember(isVerifiedAdmin) {
        if (isVerifiedAdmin) AppTab.entries else listOf(AppTab.HOME, AppTab.DEVICES, AppTab.SURAKSHA)
    }

    LaunchedEffect(isVerifiedAdmin) {
        if (!isVerifiedAdmin && currentTab == AppTab.ADMIN) {
            currentTab = AppTab.HOME
        }
    }

    BackHandler(enabled = currentTab != AppTab.HOME && !showConsentScreen) {
        currentTab = AppTab.HOME
    }

    // Register own device & auto-resume foreground tracking if consented + sharing ON + permission granted
    LaunchedEffect(user.uid) {
        DevicePrefs.setActiveUid(context, user.uid)
        val snap = PermissionChecker.snapshot(context)
        permissionSnapshot = snap
        val bat = BatteryReader.read(context)
        viewModel.updateLocalBattery(bat)

        val persistedConsent = DevicePrefs.isConsentGiven(context)
        val persistedSharing = DevicePrefs.isSharingEnabled(context)

        viewModel.ensureDeviceRegistered(
            battery = bat,
            consent = persistedConsent,
            sharing = persistedSharing && snap.fineLocation,
            deviceAdminGranted = snap.deviceAdminGranted,
            alertConsent = alertConsent,
            ringConsent = ringConsent
        )
        viewModel.syncSecuritySettings(
            deviceAdminGranted = snap.deviceAdminGranted,
            alertConsent = DevicePrefs.isAlertConsent(context),
            ringConsent = DevicePrefs.isRingConsent(context)
        )

        if (persistedConsent && persistedSharing) {
            if (snap.fineLocation) {
                missingPermHint = false
                EzaanTrackingService.start(context)
            } else {
                missingPermHint = true
                viewModel.notifyMessage("लोकेशन अनुमति हटाई गई है — सुरक्षा टैब से दोबारा दें")
            }
        }
    }

    // Refresh permissions, Device Admin, and emailVerified on resume
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val snap = PermissionChecker.snapshot(context)
                permissionSnapshot = snap
                viewModel.updateLocalBattery(BatteryReader.read(context))
                viewModel.syncSecuritySettings(
                    deviceAdminGranted = snap.deviceAdminGranted,
                    alertConsent = DevicePrefs.isAlertConsent(context),
                    ringConsent = DevicePrefs.isRingConsent(context)
                )
                if (DevicePrefs.isConsentGiven(context) && DevicePrefs.isSharingEnabled(context) && snap.fineLocation) {
                    missingPermHint = false
                    if (!TrackingStateBus.serviceRunning.value) {
                        EzaanTrackingService.start(context)
                    }
                }
                scope.launch {
                    try {
                        user.reload().await()
                        emailVerified = user.isEmailVerified
                        viewModel.updateEmailVerified(user.isEmailVerified)
                    } catch (_: Exception) {
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Prompt consent once if not consented yet
    LaunchedEffect(myRecordState) {
        val loaded = myRecordState as? UiState.Success ?: return@LaunchedEffect
        val remoteConsent = loaded.data?.consent == true
        if (remoteConsent && !DevicePrefs.isConsentGiven(context)) {
            DevicePrefs.setConsentGiven(context, true)
        }
        if (!consentAutoPrompted && loaded.data != null && !remoteConsent && !DevicePrefs.isConsentGiven(context)) {
            consentAutoPrompted = true
            showConsentScreen = true
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            viewModel.updateLocalBattery(BatteryReader.read(context))
            delay(20_000L)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.toastEvents.collect { msg -> snackbarHostState.showSnackbar(msg) }
    }

    LaunchedEffect(testRingActive) {
        if (testRingActive) testAlarmPlayer.start() else testAlarmPlayer.stop()
    }
    DisposableEffect(Unit) {
        onDispose { testAlarmPlayer.stop() }
    }

    // Permission & Device Admin launchers
    val fineLocationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissionSnapshot = PermissionChecker.snapshot(context) }

    val backgroundLocationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permissionSnapshot = PermissionChecker.snapshot(context) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permissionSnapshot = PermissionChecker.snapshot(context) }

    val deviceAdminLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val snap = PermissionChecker.snapshot(context)
        permissionSnapshot = snap
        viewModel.syncSecuritySettings(snap.deviceAdminGranted, alertConsent, ringConsent)
        viewModel.notifyMessage(if (snap.deviceAdminGranted) "Device Admin चालू हुआ" else "Device Admin चालू नहीं हुआ")
    }

    val sendVerification: () -> Unit = {
        scope.launch {
            try {
                user.sendEmailVerification().await()
                viewModel.notifyMessage("वेरीफ़िकेशन लिंक ${user.email} पर भेजा गया")
            } catch (e: Exception) {
                viewModel.notifyMessage(e.localizedMessage ?: "ईमेल नहीं भेजा जा सका")
            }
        }
    }

    val startTrackingIfReady: () -> Unit = {
        val snap = PermissionChecker.snapshot(context)
        permissionSnapshot = snap
        if (!snap.fineLocation) {
            currentTab = AppTab.SURAKSHA
            fineLocationLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
            viewModel.notifyMessage("पहले लोकेशन अनुमति दें")
        } else if (!snap.gpsEnabled) {
            TrackingStateBus.setSyncError("फ़ोन का GPS / Location बंद है — कृपया इसे चालू करें।")
            viewModel.notifyMessage("फ़ोन का GPS / Location बंद है — कृपया चालू करें")
            try {
                context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            } catch (_: Exception) {
            }
        } else {
            missingPermHint = false
            TrackingStateBus.clearSyncError()
            DevicePrefs.setConsentGiven(context, true)
            DevicePrefs.setSharingEnabled(context, true)
            viewModel.setSharing(sharing = true, consent = true)
            EzaanTrackingService.start(context)
        }
    }

    if (record?.blocked == true && !isVerifiedAdmin) { LaunchedEffect(record?.uid) { EzaanTrackingService.pauseAndStop(context); DevicePrefs.setSharingEnabled(context, false) }; Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { Text(text = "Aapka account admin ne block kar diya hai. Location sharing band hai. Admin se sampark karein.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("blocked_user_message")) }; return }; if (showConsentScreen) {
        ConsentScreen(
            onAgree = {
                showConsentScreen = false
                DevicePrefs.setConsentGiven(context, true)
                viewModel.setConsent(true) {
                    val snap = PermissionChecker.snapshot(context)
                    permissionSnapshot = snap
                    if (!snap.fineLocation || !snap.backgroundLocation) {
                        currentTab = AppTab.SURAKSHA
                    } else {
                        DevicePrefs.setSharingEnabled(context, true)
                        EzaanTrackingService.start(context)
                        viewModel.setSharing(sharing = true, consent = true)
                    }
                }
            },
            onNotNow = {
                showConsentScreen = false
                DevicePrefs.setConsentGiven(context, false)
                DevicePrefs.setSharingEnabled(context, false)
                EzaanTrackingService.pauseAndStop(context)
                viewModel.setConsent(false)
            }
        )
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        tabs.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag("${tab.tag}_rail")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        AppTab.HOME -> HomeScreen(
                            record = record,
                            userEmail = user.email,
                            emailVerified = emailVerified,
                            isOwnerEmail = viewModel.isOwnerEmail,
                            localBattery = localBattery,
                            liveFix = liveFix,
                            syncStatus = syncStatus,
                            serviceRunning = serviceRunning,
                            gpsEnabled = permissionSnapshot.gpsEnabled,
                            missingPermissionHint = missingPermHint,
                            onOpenPermissions = { currentTab = AppTab.SURAKSHA },
                            onStartSharing = startTrackingIfReady,
                            onPauseSharing = {
                                DevicePrefs.setSharingEnabled(context, false)
                                EzaanTrackingService.pauseAndStop(context)
                                viewModel.setSharing(sharing = false, consent = true)
                            },
                            onOpenConsent = { showConsentScreen = true },
                            onSendVerificationEmail = sendVerification,
                            onTestRing = { viewModel.startTestRing() },
                            onLogout = {
                                testAlarmPlayer.stop()
                                DevicePrefs.clearSessionKeepingDeviceId(context)
                                EzaanTrackingService.pauseAndStop(context)
                                performLogout(context) {}
                            }
                        )

                        AppTab.DEVICES -> MyDevicesScreen(
                            devicesState = myDevicesState,
                            currentDeviceId = deviceId,
                            onRingDevice = { targetId, ring -> viewModel.sendOwnDeviceRing(targetId, ring) },
                            onAlertDevice = { targetId, msg -> viewModel.sendOwnDeviceAlert(targetId, msg) },
                            onLockDevice = { targetId -> viewModel.sendOwnDeviceLock(targetId) }
                        )

                        AppTab.SURAKSHA -> SurakshaScreen(
                            snapshot = permissionSnapshot,
                            currentUser = user,
                            currentDeviceId = deviceId,
                            myDevices = myDevicesList,
                            ringConsent = ringConsent,
                            alertConsent = alertConsent,
                            onToggleRingConsent = { enabled ->
                                ringConsent = enabled
                                DevicePrefs.setRingConsent(context, enabled)
                                viewModel.syncSecuritySettings(permissionSnapshot.deviceAdminGranted, alertConsent, enabled)
                            },
                            onToggleAlertConsent = { enabled ->
                                alertConsent = enabled
                                DevicePrefs.setAlertConsent(context, enabled)
                                viewModel.syncSecuritySettings(permissionSnapshot.deviceAdminGranted, enabled, ringConsent)
                            },
                            onRequestFineLocation = {
                                fineLocationLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            },
                            onRequestBackgroundLocation = {
                                if (!permissionSnapshot.fineLocation) {
                                    fineLocationLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                                    Build.VERSION.SDK_INT < Build.VERSION_CODES.R
                                ) {
                                    backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                                } else {
                                    try {
                                        context.startActivity(
                                            Intent(
                                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                Uri.fromParts("package", context.packageName, null)
                                            )
                                        )
                                    } catch (_: Exception) {
                                    }
                                }
                            },
                            onRequestNotifications = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onRequestBatteryExemption = {
                                val intent = Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}")
                                )
                                try {
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    try {
                                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                    } catch (_: Exception) {
                                    }
                                }
                            },
                            onRequestFullScreenIntent = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                    val intent = Intent(
                                        Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                    try {
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                    }
                                } else {
                                    viewModel.notifyMessage("इस Android वर्ज़न में फुल-स्क्रीन अलर्ट पहले से चालू है")
                                }
                            },
                            onRequestDndAccess = {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                                } catch (_: Exception) {
                                }
                            },
                            onEnableDeviceAdmin = {
                                try {
                                    deviceAdminLauncher.launch(DeviceAdminHelper.createEnableAdminIntent(context))
                                } catch (_: Exception) {
                                    viewModel.notifyMessage("Device Admin सेटिंग नहीं खुल सकी")
                                }
                            },
                            onDisableDeviceAdmin = {
                                DeviceAdminHelper.disableAdmin(context)
                                val snap = PermissionChecker.snapshot(context)
                                permissionSnapshot = snap
                                viewModel.syncSecuritySettings(snap.deviceAdminGranted, alertConsent, ringConsent)
                                viewModel.notifyMessage("Device Admin बंद कर दिया गया")
                            },
                            onTriggerRemoteWipe = { targetId -> viewModel.sendOwnDeviceWipe(targetId) },
                            onShowMessage = { msg -> viewModel.notifyMessage(msg) }
                        )

                        AppTab.ADMIN -> AdminScreen(
                            usersState = adminUsersState,
                            devicesByUser = adminDevicesByUser,
                            emailVerified = emailVerified,
                            onSendVerificationEmail = sendVerification,
                            onRingUser = { uid, cmd -> viewModel.sendAdminRingUser(uid, cmd) },
                            onAlertUser = { uid, msg -> viewModel.sendAdminAlertUser(uid, msg) },
                            onLockUser = { uid -> viewModel.sendAdminLockUser(uid) },
                            onRingDevice = { uid, devId, cmd -> viewModel.sendAdminRingDevice(uid, devId, cmd) },
                            onAlertDevice = { uid, devId, msg -> viewModel.sendAdminAlertDevice(uid, devId, msg) },
                            onLockDevice = { uid, devId -> viewModel.sendAdminLockDevice(uid, devId) }, onSetUserBlocked = { user, blocked -> viewModel.setUserBlocked(user, blocked) }, onDeleteUserData = { user -> viewModel.deleteUserData(user) }, onRefresh = { viewModel.refreshAdminData() }
                        )
                    }
                }
            }
        }
    }

    if (alertState.active) {
        Dialog(
            onDismissRequest = { EzaanTrackingService.stopAlert(context) },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            FullScreenAlertContent(
                message = alertState.message.ifBlank { "ज़रूरी अलर्ट!" },
                onStop = { EzaanTrackingService.stopAlert(context) }
            )
        }
    } else if (serviceRingActive) {
        RingReceiverOverlay(
            senderName = "EZAAN Find Ring",
            note = "तेज़ अलार्म बज रहा है · बंद करने के लिए Stop दबाएं",
            isTestMode = false,
            lang = AppLanguage.HI,
            onAcknowledge = { EzaanTrackingService.stopRing(context) },
            onStop = { EzaanTrackingService.stopRing(context) }
        )
    } else if (testRingActive) {
        RingReceiverOverlay(
            senderName = record?.name?.ifBlank { "EZAAN Find" } ?: "EZAAN Find",
            note = "रिंग टेस्ट चालू है",
            isTestMode = true,
            lang = AppLanguage.HI,
            onAcknowledge = {
                testAlarmPlayer.stop()
                viewModel.stopTestRing()
            },
            onStop = {
                testAlarmPlayer.stop()
                viewModel.stopTestRing()
            }
        )
    }
}
