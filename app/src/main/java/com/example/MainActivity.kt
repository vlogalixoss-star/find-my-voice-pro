package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationSearching
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.local.AppDatabase
import com.example.data.local.UserPreferencesRepository
import com.example.data.remote.GoogleAuthManager
import com.example.data.remote.RemoteRecoveryRepository
import com.example.data.remote.authStateFlow
import com.example.service.LocationRecoveryService
import com.example.ui.components.GlassBackdrop
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.stringsFor
import com.example.ui.navigation.AppRoute
import com.example.ui.screens.AlertHistoryScreen
import com.example.ui.screens.DeviceDetailsScreen
import com.example.ui.screens.HelpScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MapScreen
import com.example.ui.screens.PrivacySecurityScreen
import com.example.ui.screens.RecoverPhoneScreen
import com.example.ui.screens.RecoveryCardScreen
import com.example.ui.screens.SensitivityScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SoundTestScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.VoiceSetupScreen
import com.example.ui.screens.WakeWordSetupScreen
import com.example.ui.screens.WelcomeScreen
import com.example.ui.theme.FindMyVoiceTheme
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.viewmodel.LocalVoiceViewModel
import com.example.ui.viewmodel.RemoteRecoveryViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FindMyVoiceRootApp()
        }
    }
}

private data class TopLevelTab(
    val route: AppRoute,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

@Composable
private fun FindMyVoiceRootApp() {
    val context = LocalContext.current.applicationContext
    val activityContext = LocalContext.current
    val scope = rememberCoroutineScope()

    val prefsRepo = remember(context) { UserPreferencesRepository(context) }
    val db = remember(context) { AppDatabase.getInstance(context) }

    val localVoiceViewModel: LocalVoiceViewModel = viewModel(
        factory = viewModelFactory {
            initializer { LocalVoiceViewModel(context, prefsRepo, db) }
        }
    )

    val settings by localVoiceViewModel.settings.collectAsStateWithLifecycle()
    val currentUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    // Silent startup Credential Manager attempt (never blocks local voice finding)
    LaunchedEffect(Unit) {
        val credentialManager = CredentialManager.create(activityContext)
        GoogleAuthManager.attemptAutoSignIn(
            context = activityContext,
            credentialManager = credentialManager,
            scope = scope,
            onAuthSuccess = {},
            onUnauthenticated = {}
        )
    }

    // Auth-gated RemoteRecoveryViewModel strictly scoped per signed-in user UID
    val remoteViewModel: RemoteRecoveryViewModel? = if (currentUser != null) {
        val uid = currentUser!!.uid
        key(uid) {
            viewModel<RemoteRecoveryViewModel>(
                key = "remote_vm_$uid",
                factory = viewModelFactory {
                    initializer {
                        RemoteRecoveryViewModel(
                            remoteRepo = RemoteRecoveryRepository(context),
                            prefsRepo = prefsRepo,
                            currentUserId = uid
                        )
                    }
                }
            )
        }
    } else {
        null
    }

    // Sync device record automatically when signed in and start LocationRecoveryService if user opted in
    LaunchedEffect(currentUser?.uid, settings.deviceId, settings.locationSharingEnabled) {
        val uid = currentUser?.uid
        if (uid != null && remoteViewModel != null && settings.deviceId.isNotBlank()) {
            if (settings.lastSyncedUid != uid) {
                remoteViewModel.syncCurrentDeviceToCloud(settings)
            }
            if (settings.locationSharingEnabled) {
                val fineOk = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                val coarseOk = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                if (fineOk || coarseOk) {
                    LocationRecoveryService.start(context)
                }
            }
        }
    }

    val localizedStrings = remember(settings.language) { stringsFor(settings.language) }
    val layoutDir = if (settings.language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDir,
        LocalAppStrings provides localizedStrings
    ) {
        FindMyVoiceTheme(
            themePreference = settings.themePreference,
            lowPowerVisuals = settings.lowPowerVisuals
        ) {
            val navController = rememberNavController()
            val backStackEntry by navController.currentBackStackEntryAsState()
            val currentDest = backStackEntry?.destination

            val topTabs = listOf(
                TopLevelTab(AppRoute.Home, localizedStrings.navHome, Icons.Rounded.Home, "nav_home"),
                TopLevelTab(AppRoute.RecoverPhone, localizedStrings.navFindLost, Icons.Rounded.LocationSearching, "nav_recover"),
                TopLevelTab(AppRoute.RecoveryCard, localizedStrings.navMyCard, Icons.Rounded.QrCode2, "nav_card"),
                TopLevelTab(AppRoute.Settings, localizedStrings.navSettings, Icons.Rounded.Settings, "nav_settings")
            )

            val showTopLevelNav = currentDest?.let { dest ->
                dest.hasRoute<AppRoute.Home>() ||
                    dest.hasRoute<AppRoute.RecoverPhone>() ||
                    dest.hasRoute<AppRoute.RecoveryCard>() ||
                    dest.hasRoute<AppRoute.Settings>()
            } ?: false

            fun navigateToTab(route: AppRoute) {
                navController.navigate(route) {
                    popUpTo(AppRoute.Home) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }

            GlassBackdrop {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useNavRail = showTopLevelNav && maxWidth >= 600.dp

                    Row(modifier = Modifier.fillMaxSize()) {
                        if (useNavRail) {
                            GlassNavigationRail(
                                tabs = topTabs,
                                isSelected = { tab ->
                                    when (tab.route) {
                                        AppRoute.Home -> currentDest?.hasRoute<AppRoute.Home>() == true
                                        AppRoute.RecoverPhone -> currentDest?.hasRoute<AppRoute.RecoverPhone>() == true
                                        AppRoute.RecoveryCard -> currentDest?.hasRoute<AppRoute.RecoveryCard>() == true
                                        AppRoute.Settings -> currentDest?.hasRoute<AppRoute.Settings>() == true
                                        else -> false
                                    }
                                },
                                onSelect = ::navigateToTab
                            )
                        }

                        Scaffold(
                            modifier = Modifier.weight(1f),
                            containerColor = Color.Transparent,
                            contentWindowInsets = WindowInsets(0, 0, 0, 0),
                            bottomBar = {
                                if (showTopLevelNav && !useNavRail) {
                                    GlassBottomBar(
                                        tabs = topTabs,
                                        isSelected = { tab ->
                                            when (tab.route) {
                                                AppRoute.Home -> currentDest?.hasRoute<AppRoute.Home>() == true
                                                AppRoute.RecoverPhone -> currentDest?.hasRoute<AppRoute.RecoverPhone>() == true
                                                AppRoute.RecoveryCard -> currentDest?.hasRoute<AppRoute.RecoveryCard>() == true
                                                AppRoute.Settings -> currentDest?.hasRoute<AppRoute.Settings>() == true
                                                else -> false
                                            }
                                        },
                                        onSelect = ::navigateToTab
                                    )
                                }
                            }
                        ) { innerPadding ->
                            NavHost(
                                navController = navController,
                                startDestination = AppRoute.Splash,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                // 1. Splash
                                composable<AppRoute.Splash> {
                                    SplashScreen(
                                        onboardingCompleted = settings.onboardingCompleted,
                                        onNavigateNext = { goToHome ->
                                            val next = if (goToHome) AppRoute.Home else AppRoute.Welcome
                                            navController.navigate(next) {
                                                popUpTo(AppRoute.Splash) { inclusive = true }
                                            }
                                        }
                                    )
                                }

                                // 2. Welcome
                                composable<AppRoute.Welcome> {
                                    WelcomeScreen(
                                        currentLanguage = settings.language,
                                        onSelectLanguage = { localVoiceViewModel.setLanguage(it) },
                                        onStartSetup = {
                                            navController.navigate(AppRoute.WakeWordSetup(isOnboarding = true))
                                        },
                                        onSkipToHome = {
                                            localVoiceViewModel.completeOnboarding()
                                            navController.navigate(AppRoute.Home) {
                                                popUpTo(AppRoute.Welcome) { inclusive = true }
                                            }
                                        }
                                    )
                                }

                                // 3. Wake Word Setup
                                composable<AppRoute.WakeWordSetup> { entry ->
                                    val args = entry.toRoute<AppRoute.WakeWordSetup>()
                                    WakeWordSetupScreen(
                                        viewModel = localVoiceViewModel,
                                        isOnboarding = args.isOnboarding,
                                        onBack = if (args.isOnboarding) null else {
                                            { navController.popBackStack() }
                                        },
                                        onContinueToCard = {
                                            navController.navigate(AppRoute.RecoveryCard) {
                                                popUpTo(AppRoute.Welcome) { inclusive = true }
                                            }
                                        },
                                        onContinueToHome = {
                                            navController.navigate(AppRoute.Home) {
                                                popUpTo(navController.graph.findStartDestination().id) { inclusive = false }
                                            }
                                        }
                                    )
                                }

                                // 4. Home
                                composable<AppRoute.Home> {
                                    HomeScreen(
                                        viewModel = localVoiceViewModel,
                                        onOpenWakeWord = { navController.navigate(AppRoute.WakeWordSetup(isOnboarding = false)) },
                                        onOpenVoiceSetup = { navController.navigate(AppRoute.VoiceSetup) },
                                        onOpenSoundTest = { navController.navigate(AppRoute.SoundTest) },
                                        onOpenSensitivity = { navController.navigate(AppRoute.Sensitivity) },
                                        onOpenRecoveryCard = { navigateToTab(AppRoute.RecoveryCard) },
                                        onOpenRecoverPhone = { navigateToTab(AppRoute.RecoverPhone) },
                                        onOpenHistory = { navController.navigate(AppRoute.AlertHistory) },
                                        onOpenPrivacy = { navController.navigate(AppRoute.PrivacySecurity) },
                                        onOpenHelp = { navController.navigate(AppRoute.Help) },
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .statusBarsPadding()
                                            .padding(innerPadding)
                                    )
                                }

                                // 5. Voice & Ringtone Setup
                                composable<AppRoute.VoiceSetup> {
                                    Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                                        VoiceSetupScreen(
                                            viewModel = localVoiceViewModel,
                                            onBack = { navController.popBackStack() },
                                            onOpenSoundTest = { navController.navigate(AppRoute.SoundTest) }
                                        )
                                    }
                                }

                                // 6. Sound Test
                                composable<AppRoute.SoundTest> {
                                    Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                                        SoundTestScreen(
                                            viewModel = localVoiceViewModel,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }
                                }

                                // 7. Sensitivity Settings
                                composable<AppRoute.Sensitivity> {
                                    Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                                        SensitivityScreen(
                                            viewModel = localVoiceViewModel,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }
                                }

                                // 8. Phone Identity & Recovery Card
                                composable<AppRoute.RecoveryCard> {
                                    RecoveryCardScreen(
                                        localViewModel = localVoiceViewModel,
                                        remoteViewModel = remoteViewModel,
                                        currentUser = currentUser,
                                        onBack = if (navController.previousBackStackEntry != null) {
                                            { navController.popBackStack() }
                                        } else null,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .statusBarsPadding()
                                            .padding(innerPadding)
                                    )
                                }

                                // 9. Recover My Phone
                                composable<AppRoute.RecoverPhone> {
                                    RecoverPhoneScreen(
                                        currentUser = currentUser,
                                        remoteViewModel = remoteViewModel,
                                        onBack = null,
                                        onOpenDeviceDetails = { devId ->
                                            navController.navigate(AppRoute.DeviceDetails(deviceId = devId))
                                        },
                                        onOpenMap = { devId ->
                                            navController.navigate(AppRoute.MapView(deviceId = devId))
                                        },
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .statusBarsPadding()
                                            .padding(innerPadding)
                                    )
                                }

                                // 10. Interactive Map
                                composable<AppRoute.MapView> { entry ->
                                    val args = entry.toRoute<AppRoute.MapView>()
                                    Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                                        MapScreen(
                                            deviceId = args.deviceId,
                                            remoteViewModel = remoteViewModel,
                                            onBack = { navController.popBackStack() },
                                            onOpenDetails = { devId ->
                                                navController.navigate(AppRoute.DeviceDetails(deviceId = devId))
                                            }
                                        )
                                    }
                                }

                                // 11. Device Details & Remote Controls
                                composable<AppRoute.DeviceDetails> { entry ->
                                    val args = entry.toRoute<AppRoute.DeviceDetails>()
                                    Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                                        DeviceDetailsScreen(
                                            deviceId = args.deviceId,
                                            remoteViewModel = remoteViewModel,
                                            onBack = { navController.popBackStack() },
                                            onOpenMap = { devId ->
                                                navController.navigate(AppRoute.MapView(deviceId = devId))
                                            },
                                            onSignedOut = {
                                                navController.popBackStack(AppRoute.Home, inclusive = false)
                                            }
                                        )
                                    }
                                }

                                // 12. Alert & Recovery History
                                composable<AppRoute.AlertHistory> {
                                    Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                                        AlertHistoryScreen(
                                            localViewModel = localVoiceViewModel,
                                            remoteViewModel = remoteViewModel,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }
                                }

                                // 13. Privacy & Security
                                composable<AppRoute.PrivacySecurity> {
                                    Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                                        PrivacySecurityScreen(
                                            localViewModel = localVoiceViewModel,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }
                                }

                                // 14. Help & Guide
                                composable<AppRoute.Help> {
                                    Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                                        HelpScreen(
                                            onBack = { navController.popBackStack() }
                                        )
                                    }
                                }

                                // 15. General Settings
                                composable<AppRoute.Settings> {
                                    SettingsScreen(
                                        localViewModel = localVoiceViewModel,
                                        currentUser = currentUser,
                                        onOpenPrivacy = { navController.navigate(AppRoute.PrivacySecurity) },
                                        onOpenHelp = { navController.navigate(AppRoute.Help) },
                                        onBack = null,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .statusBarsPadding()
                                            .padding(innerPadding)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassBottomBar(
    tabs: List<TopLevelTab>,
    isSelected: (TopLevelTab) -> Boolean,
    onSelect: (AppRoute) -> Unit
) {
    val tokens = LocalGlassTokens.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(BorderStroke(1.dp, tokens.borderHighlight), RoundedCornerShape(24.dp)),
        color = tokens.cardFillElevated,
        tonalElevation = 0.dp
    ) {
        NavigationBar(
            containerColor = Color.Transparent,
            windowInsets = WindowInsets(0, 0, 0, 0)
        ) {
            tabs.forEach { tab ->
                val selected = isSelected(tab)
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelect(tab.route) },
                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                    label = {
                        Text(
                            text = tab.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = tokens.accentCyan,
                        selectedTextColor = tokens.accentCyan,
                        indicatorColor = tokens.accentCyan.copy(alpha = 0.16f),
                        unselectedIconColor = tokens.textSecondary,
                        unselectedTextColor = tokens.textSecondary
                    ),
                    modifier = Modifier.testTag(tab.testTag)
                )
            }
        }
    }
}

@Composable
private fun GlassNavigationRail(
    tabs: List<TopLevelTab>,
    isSelected: (TopLevelTab) -> Boolean,
    onSelect: (AppRoute) -> Unit
) {
    val tokens = LocalGlassTokens.current
    NavigationRail(
        modifier = Modifier
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .background(tokens.cardFillElevated)
            .border(BorderStroke(1.dp, tokens.borderSubtle)),
        containerColor = Color.Transparent
    ) {
        tabs.forEach { tab ->
            val selected = isSelected(tab)
            NavigationRailItem(
                selected = selected,
                onClick = { onSelect(tab.route) },
                icon = { Icon(tab.icon, contentDescription = tab.label) },
                label = {
                    Text(
                        text = tab.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = tokens.accentCyan,
                    selectedTextColor = tokens.accentCyan,
                    indicatorColor = tokens.accentCyan.copy(alpha = 0.16f),
                    unselectedIconColor = tokens.textSecondary,
                    unselectedTextColor = tokens.textSecondary
                ),
                modifier = Modifier.testTag(tab.testTag)
            )
        }
    }
}
