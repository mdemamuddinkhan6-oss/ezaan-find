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
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.VerifiedUser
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ui.i18n.AppLanguage
import com.example.data.EzaanRepository
import com.example.data.UiState
import com.example.device.BatteryReader
import com.example.device.PermissionChecker
import com.example.device.RingAlarmPlayer
import com.example.device.TrackingStateBus
import com.example.service.EzaanTrackingService
import com.example.ui.MainViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.performLogout
import com.example.ui.screens.AdminScreen
import com.example.ui.screens.ConsentScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PermissionsScreen
import com.example.ui.screens.RingReceiverOverlay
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
    HOME("tab_home", "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    PERMISSIONS("tab_permissions", "Access", Icons.Rounded.VerifiedUser, Icons.Outlined.VerifiedUser),
    ADMIN("tab_admin", "Admin", Icons.Rounded.AdminPanelSettings, Icons.Outlined.AdminPanelSettings)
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

    val viewModel: MainViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                MainViewModel(
                    repository = EzaanRepository(db),
                    currentUserId = user.uid,
                    currentUser = user
                )
            }
        }
    )

    val myRecordState by viewModel.myRecord.collectAsStateWithLifecycle()
    val adminUsersState by viewModel.adminUsers.collectAsStateWithLifecycle()
    val localBattery by viewModel.localBattery.collectAsStateWithLifecycle()
    val serviceRunning by TrackingStateBus.serviceRunning.collectAsStateWithLifecycle()
    val serviceRingActive by TrackingStateBus.ringActive.collectAsStateWithLifecycle()
    val testRingActive by viewModel.testRingActive.collectAsStateWithLifecycle()

    val record = (myRecordState as? UiState.Success)?.data
    var currentTab by remember { mutableStateOf(AppTab.HOME) }
    var showConsentScreen by remember { mutableStateOf(false) }
    var consentAutoPrompted by remember { mutableStateOf(false) }
    var permissionSnapshot by remember { mutableStateOf(PermissionChecker.snapshot(context)) }
    var emailVerified by remember { mutableStateOf(user.isEmailVerified) }

    val tabs = remember(viewModel.isAdmin) {
        if (viewModel.isAdmin) AppTab.entries else listOf(AppTab.HOME, AppTab.PERMISSIONS)
    }

    BackHandler(enabled = currentTab != AppTab.HOME && !showConsentScreen) {
        currentTab = AppTab.HOME
    }

    // Refresh permissions & emailVerified whenever returning from Android settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionSnapshot = PermissionChecker.snapshot(context)
                viewModel.updateLocalBattery(BatteryReader.read(context))
                scope.launch {
                    try {
                        user.reload().await()
                        emailVerified = user.isEmailVerified
                    } catch (_: Exception) {
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Prompt consent screen once on first load if user has not consented yet
    LaunchedEffect(myRecordState) {
        val loaded = myRecordState as? UiState.Success ?: return@LaunchedEffect
        if (!consentAutoPrompted && loaded.data != null && !loaded.data.consent) {
            consentAutoPrompted = true
            showConsentScreen = true
        }
    }

    // Periodically refresh local battery reading in UI
    LaunchedEffect(Unit) {
        while (true) {
            viewModel.updateLocalBattery(BatteryReader.read(context))
            delay(20_000L)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.toastEvents.collect { msg -> snackbarHostState.showSnackbar(msg) }
    }

    // Local test ring alarm lifecycle
    LaunchedEffect(testRingActive) {
        if (testRingActive) testAlarmPlayer.start() else testAlarmPlayer.stop()
    }
    DisposableEffect(Unit) {
        onDispose { testAlarmPlayer.stop() }
    }

    // Permission launchers
    val fineLocationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionSnapshot = PermissionChecker.snapshot(context)
    }

    val backgroundLocationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        permissionSnapshot = PermissionChecker.snapshot(context)
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        permissionSnapshot = PermissionChecker.snapshot(context)
    }

    val sendVerification: () -> Unit = {
        scope.launch {
            try {
                user.sendEmailVerification().await()
                viewModel.notifyMessage("Verification link sent to ${user.email}")
            } catch (e: Exception) {
                viewModel.notifyMessage(e.localizedMessage ?: "Failed to send verification email")
            }
        }
    }

    val startTrackingIfReady: () -> Unit = {
        if (!permissionSnapshot.fineLocation) {
            currentTab = AppTab.PERMISSIONS
            fineLocationLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
            viewModel.notifyMessage("Grant location permission first / लोकेशन अनुमति दें")
        } else {
            viewModel.setSharing(sharing = true, consent = true)
            EzaanTrackingService.start(context)
        }
    }

    if (showConsentScreen) {
        ConsentScreen(
            onAgree = {
                showConsentScreen = false
                viewModel.setConsent(true) {
                    if (!permissionSnapshot.fineLocation || !permissionSnapshot.backgroundLocation) {
                        currentTab = AppTab.PERMISSIONS
                    } else {
                        EzaanTrackingService.start(context)
                        viewModel.setSharing(sharing = true, consent = true)
                    }
                }
            },
            onNotNow = {
                showConsentScreen = false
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
                            isAdmin = viewModel.isAdmin,
                            localBattery = localBattery,
                            serviceRunning = serviceRunning,
                            onStartSharing = startTrackingIfReady,
                            onPauseSharing = {
                                EzaanTrackingService.pauseAndStop(context)
                                viewModel.setSharing(sharing = false, consent = true)
                            },
                            onOpenConsent = { showConsentScreen = true },
                            onSendVerificationEmail = sendVerification,
                            onTestRing = { viewModel.startTestRing() },
                            onLogout = {
                                testAlarmPlayer.stop()
                                EzaanTrackingService.pauseAndStop(context)
                                performLogout(context) {}
                            }
                        )

                        AppTab.PERMISSIONS -> PermissionsScreen(
                            snapshot = permissionSnapshot,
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
                                    val intent = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    )
                                    try {
                                        context.startActivity(intent)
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
                            onRequestDndAccess = {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                                } catch (_: Exception) {
                                }
                            }
                        )

                        AppTab.ADMIN -> AdminScreen(
                            usersState = adminUsersState,
                            emailVerified = emailVerified,
                            onSendVerificationEmail = sendVerification,
                            onRingUser = { uid, cmd -> viewModel.sendAdminRingCommand(uid, cmd) }
                        )
                    }
                }
            }
        }
    }

    // Real foreground-service ring alert OR local test ring alert
    if (serviceRingActive) {
        RingReceiverOverlay(
            senderName = "Admin Ring Alert",
            note = "Loud alarm active · बंद करने के लिए Stop दबाएं",
            isTestMode = false,
            lang = AppLanguage.BOTH,
            onAcknowledge = { EzaanTrackingService.stopRing(context) },
            onStop = { EzaanTrackingService.stopRing(context) }
        )
    } else if (testRingActive) {
        RingReceiverOverlay(
            senderName = record?.name?.ifBlank { "EZAAN Find" } ?: "EZAAN Find",
            note = "Max-volume alarm test · रिंग टेस्ट चालू है",
            isTestMode = true,
            lang = AppLanguage.BOTH,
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
