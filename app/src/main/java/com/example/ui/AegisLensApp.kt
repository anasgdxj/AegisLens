package com.example.ui

import android.app.Application
import android.app.Activity
import android.os.Build
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.media.projection.MediaProjectionConfig
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.accessibility.AegisAppGuardService
import com.example.vpn.AegisVisualShieldService
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.ManageSearch
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.ManageSearch
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.local.db.AegisDatabase
import com.example.data.local.prefs.AegisPreferencesDataSource
import com.example.data.remote.AegisFirestoreRepository
import com.example.data.remote.DemoCloudSyncRepository
import com.example.data.repository.DataStorePreferencesRepository
import com.example.data.repository.RoomAuditRepository
import com.example.data.repository.RoomRuleRepository
import com.example.domain.model.AegisSettings
import com.example.domain.model.AppLanguage
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.authStateFlow
import com.example.ui.auth.signOutFromGoogle
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.DnsRulesScreen
import com.example.ui.screens.FocusAuditScreen
import com.example.ui.screens.SafeInspectorScreen
import com.example.ui.theme.AegisLensTheme
import com.example.ui.viewmodel.AegisViewModel
import com.example.ui.viewmodel.CloudUiState
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

object AegisRoutes {
    const val ROUTE_DASHBOARD = "dashboard"
    const val ROUTE_DNS_RULES = "dns_rules"
    const val ROUTE_INSPECTOR = "inspector"
    const val ROUTE_FOCUS_AUDIT = "focus_audit"
    const val ROUTE_DIAGNOSTICS = "diagnostics"
}

private data class NavDestinationItem(
    val route: String,
    val labelEn: String,
    val labelAr: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val AegisNavItems = listOf(
    NavDestinationItem(
        route = AegisRoutes.ROUTE_DASHBOARD,
        labelEn = "Shield",
        labelAr = "الدرع",
        selectedIcon = Icons.Rounded.Shield,
        unselectedIcon = Icons.Outlined.Shield
    ),
    NavDestinationItem(
        route = AegisRoutes.ROUTE_DNS_RULES,
        labelEn = "DNS Rules",
        labelAr = "قواعد DNS",
        selectedIcon = Icons.Rounded.Dns,
        unselectedIcon = Icons.Outlined.Dns
    ),
    NavDestinationItem(
        route = AegisRoutes.ROUTE_INSPECTOR,
        labelEn = "Inspector",
        labelAr = "الفاحص",
        selectedIcon = Icons.Rounded.ManageSearch,
        unselectedIcon = Icons.Outlined.ManageSearch
    ),
    NavDestinationItem(
        route = AegisRoutes.ROUTE_FOCUS_AUDIT,
        labelEn = "Focus",
        labelAr = "التركيز",
        selectedIcon = Icons.Rounded.Timer,
        unselectedIcon = Icons.Outlined.Timer
    ),
    NavDestinationItem(
        route = AegisRoutes.ROUTE_DIAGNOSTICS,
        labelEn = "Diagnostics",
        labelAr = "التشخيص",
        selectedIcon = Icons.Rounded.HealthAndSafety,
        unselectedIcon = Icons.Outlined.HealthAndSafety
    )
)

@Composable
fun AegisLensRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefsDataSource = remember(context) {
        AegisPreferencesDataSource(context.applicationContext)
    }
    val appSettings by prefsDataSource.settingsFlow.collectAsStateWithLifecycle(
        initialValue = AegisSettings()
    )

    // Firebase is optional for local-first use. A missing google-services.json must not crash startup.
    val firebaseAuth: FirebaseAuth? = remember(context) {
        FirebaseApp.getApps(context).firstOrNull()?.let { firebaseApp ->
            runCatching { FirebaseAuth.getInstance(firebaseApp) }.getOrNull()
        }
    }
    val authState: Flow<FirebaseUser?> = remember(firebaseAuth) {
        firebaseAuth?.authStateFlow() ?: flowOf(null)
    }
    val currentUser by authState.collectAsStateWithLifecycle(
        initialValue = firebaseAuth?.currentUser
    )

    val isArabic = appSettings.language == AppLanguage.ARABIC
    val systemDark = isSystemInDarkTheme()
    val useDarkTheme = appSettings.darkThemeOverride ?: systemDark
    val layoutDirection = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        AegisLensTheme(darkTheme = useDarkTheme) {
            val user = currentUser
            val isLocalDemo = firebaseAuth == null

            if (user == null && !isLocalDemo) {
                AuthScreen(
                    isArabic = isArabic,
                    onToggleLanguage = {
                        scope.launch {
                            prefsDataSource.update { previous ->
                                previous.copy(
                                    language = if (previous.language == AppLanguage.ENGLISH) {
                                        AppLanguage.ARABIC
                                    } else {
                                        AppLanguage.ENGLISH
                                    }
                                )
                            }
                        }
                    },
                    onAuthSuccess = {}
                )
            } else {
                val userId = user?.uid ?: "local-demo"
                key(userId) {
                    val aegisViewModel: AegisViewModel = viewModel(
                        key = userId,
                        factory = viewModelFactory {
                            initializer {
                                val app = checkNotNull(this[APPLICATION_KEY]) as Application
                                val database = AegisDatabase.getInstance(app)
                                val cloudRepository = if (user == null) {
                                    DemoCloudSyncRepository()
                                } else {
                                    val databaseId = app.getString(R.string.firestore_database_id)
                                    val firestore = FirebaseFirestore.getInstance(databaseId)
                                    AegisFirestoreRepository(
                                        firestore,
                                        checkNotNull(firebaseAuth)
                                    )
                                }

                                AegisViewModel(
                                    appContext = app,
                                    currentUserId = userId,
                                    ruleRepository = RoomRuleRepository(database.dnsRuleDao()),
                                    auditRepository = RoomAuditRepository(
                                        database.auditEventDao(),
                                        database.focusSessionDao()
                                    ),
                                    preferencesRepository = DataStorePreferencesRepository(
                                        AegisPreferencesDataSource(app)
                                    ),
                                    cloudSyncRepository = cloudRepository
                                )
                            }
                        }
                    )

                    AegisLensApp(
                        viewModel = aegisViewModel,
                        userEmail = user?.email,
                        isDemoMode = isLocalDemo
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AegisLensApp(
    viewModel: AegisViewModel,
    userEmail: String? = null,
    isDemoMode: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context, isDemoMode) {
        if (isDemoMode) null else CredentialManager.create(context)
    }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val auditEvents by viewModel.auditEvents.collectAsStateWithLifecycle()
    val weeklySummary by viewModel.weeklySummary.collectAsStateWithLifecycle()
    val cloudRulesState by viewModel.cloudRulesState.collectAsStateWithLifecycle()
    val isVpnRunning by viewModel.isVpnRunning.collectAsStateWithLifecycle()
    val nowTickMs by viewModel.nowTickMs.collectAsStateWithLifecycle()
    val focusTimer by viewModel.focusTimer.collectAsStateWithLifecycle()
    val mediaState by viewModel.mediaInspector.collectAsStateWithLifecycle()
    val browserState by viewModel.safeBrowser.collectAsStateWithLifecycle()
    val videoAnalysisState by viewModel.videoAnalysisState.collectAsStateWithLifecycle()
    val selectedVideoName by viewModel.selectedVideoName.collectAsStateWithLifecycle()
    val advisorState by viewModel.advisorState.collectAsStateWithLifecycle()
    val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
    val transientNotice by viewModel.transientNotice.collectAsStateWithLifecycle()

    val isArabic = settings.language == AppLanguage.ARABIC
    val systemDark = isSystemInDarkTheme()
    val useDarkTheme = settings.darkThemeOverride ?: systemDark

    val snackbarHostState = remember { SnackbarHostState() }
    val captureCancelledMessage = stringResource(R.string.visual_shield_capture_cancelled)
    val accessibilityRequiredMessage = stringResource(R.string.visual_shield_accessibility_required)
    val isVisualShieldRunning by AegisVisualShieldService.isRunning.collectAsStateWithLifecycle()
    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val captureData = result.data
        if (result.resultCode == Activity.RESULT_OK && captureData != null) {
            runCatching {
                val serviceIntent = Intent(context, AegisVisualShieldService::class.java).apply {
                    putExtra(AegisVisualShieldService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(AegisVisualShieldService.EXTRA_RESULT_DATA, captureData)
                }
                ContextCompat.startForegroundService(context, serviceIntent)
            }.onFailure {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (isArabic) "تعذر بدء الحماية البصرية: ${it.message.orEmpty()}"
                        else "Could not start visual protection: ${it.message.orEmpty()}"
                    )
                }
            }
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(captureCancelledMessage)
            }
        }
    }
    LaunchedEffect(transientNotice) {
        val msg = transientNotice
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeNotice()
        }
    }

    LaunchedEffect(cloudRulesState) {
        if (cloudRulesState is CloudUiState.Error) {
            snackbarHostState.showSnackbar((cloudRulesState as CloudUiState.Error).message)
        }
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AegisRoutes.ROUTE_DASHBOARD

    fun navigateSingleTop(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = when {
                                isDemoMode && isArabic -> "AegisLens • محلي"
                                isDemoMode -> "AegisLens • Demo"
                                isArabic -> "AegisLens • درع بصري"
                                else -> "AegisLens"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    actions = {
                        IconButton(
                            onClick = { viewModel.toggleLanguage() },
                            modifier = Modifier.testTag("toggle_language_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = if (isArabic) "Switch to English" else "التبديل إلى العربية"
                            )
                        }
                        IconButton(
                            onClick = { viewModel.toggleDarkTheme(useDarkTheme) },
                            modifier = Modifier.testTag("toggle_theme_button")
                        ) {
                            Icon(
                                imageVector = if (useDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = if (isArabic) "تبديل المظهر" else "Toggle Theme"
                            )
                        }
                        if (!isDemoMode) {
                            IconButton(
                                onClick = {
                                    signOutFromGoogle(checkNotNull(credentialManager), scope)
                                },
                                modifier = Modifier.testTag("sign_out_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = if (isArabic) {
                                        "تسجيل الخروج (${userEmail.orEmpty()})"
                                    } else {
                                        "Sign out (${userEmail.orEmpty()})"
                                    }
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar {
                        AegisNavItems.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateSingleTop(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = if (isArabic) item.labelAr else item.labelEn
                                    )
                                },
                                label = { Text(if (isArabic) item.labelAr else item.labelEn) },
                                modifier = Modifier.testTag("nav_${item.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail {
                        AegisNavItems.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateSingleTop(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = if (isArabic) item.labelAr else item.labelEn
                                    )
                                },
                                label = { Text(if (isArabic) item.labelAr else item.labelEn) },
                                modifier = Modifier.testTag("rail_${item.route}")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = AegisRoutes.ROUTE_DASHBOARD,
                    modifier = Modifier.weight(1f),
                    enterTransition = { fadeIn(animationSpec = tween(180)) },
                    exitTransition = { fadeOut(animationSpec = tween(180)) }
                ) {
                    composable(AegisRoutes.ROUTE_DASHBOARD) {
                        DashboardScreen(
                            settings = settings,
                            nowTickMs = nowTickMs,
                            isVpnRunning = isVpnRunning,
                            activeRuleCount = rules.count { it.isEnabled },
                            weeklySummary = weeklySummary,
                            onToggleShield = viewModel::setShieldActive,
                            onToggleDns = viewModel::setDnsFilterEnabled,
                            onToggleMediaBlur = viewModel::setMediaBlurEnabled,
                            onSensitivityChange = viewModel::setSensitivityThreshold,
                            onSelectProfile = viewModel::applyProfile,
                            onNavigateToInspector = { navigateSingleTop(AegisRoutes.ROUTE_INSPECTOR) },
                            onNavigateToDiagnostics = { navigateSingleTop(AegisRoutes.ROUTE_DIAGNOSTICS) },
                            onActivateCommitmentLock = viewModel::activateCommitmentLock,
                            isVisualShieldRunning = isVisualShieldRunning,
                            onStartVisualShield = {
                                if (!isAegisAccessibilityEnabled(context)) {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                    }
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            accessibilityRequiredMessage
                                        )
                                    }
                                } else {
                                    val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                    val captureIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                        manager.createScreenCaptureIntent(
                                            MediaProjectionConfig.createConfigForDefaultDisplay()
                                        )
                                    } else {
                                        manager.createScreenCaptureIntent()
                                    }
                                    projectionLauncher.launch(captureIntent)
                                }
                            },
                            onStopVisualShield = {
                                context.stopService(Intent(context, AegisVisualShieldService::class.java))
                            }
                        )
                    }

                    composable(AegisRoutes.ROUTE_DNS_RULES) {
                        DnsRulesScreen(
                            settings = settings,
                            rules = rules,
                            isVpnRunning = isVpnRunning,
                            prepareVpnIntent = viewModel::prepareVpnIntent,
                            onStartVpn = viewModel::startLocalVpnService,
                            onStopVpn = viewModel::stopLocalVpnService,
                            onToggleCategory = viewModel::toggleCategory,
                            onAddRule = viewModel::addDnsRule,
                            onToggleRule = viewModel::toggleDnsRule,
                            onDeleteRule = viewModel::deleteDnsRule
                        )
                    }

                    composable(AegisRoutes.ROUTE_INSPECTOR) {
                        SafeInspectorScreen(
                            settings = settings,
                            browserState = browserState,
                            mediaState = mediaState,
                            videoAnalysisState = videoAnalysisState,
                            selectedVideoName = selectedVideoName,
                            onUrlInputChange = viewModel::updateBrowserInput,
                            onNavigateBrowser = viewModel::navigateSafeBrowser,
                            onAllowBypass = viewModel::allowTemporaryBypass,
                            onInspectImageUri = viewModel::inspectPickedImageUri,
                            onInspectBitmap = viewModel::inspectBitmap,
                            onSetCloudVisionAssist = viewModel::setUseCloudVisionAssist,
                            onSelectOverlayMode = viewModel::setOverlayMode,
                            onToggleManualReveal = viewModel::toggleManualReveal,
                            onAnalyzeVideoUri = viewModel::analyzePickedVideo
                        )
                    }

                    composable(AegisRoutes.ROUTE_FOCUS_AUDIT) {
                        FocusAuditScreen(
                            settings = settings,
                            nowTickMs = nowTickMs,
                            timerState = focusTimer,
                            auditEvents = auditEvents,
                            onSelectDuration = viewModel::selectFocusDuration,
                            onToggleTimer = viewModel::toggleFocusTimer,
                            onCompleteNow = viewModel::completeFocusSessionNow,
                            onSetCooldownMinutes = viewModel::setCooldownDuration,
                            onActivateCommitmentLock = viewModel::activateCommitmentLock,
                            onClearAuditLog = viewModel::clearAuditLogs
                        )
                    }

                    composable(AegisRoutes.ROUTE_DIAGNOSTICS) {
                        DiagnosticsScreen(
                            settings = settings,
                            diagnostics = diagnostics,
                            advisorState = advisorState,
                            onRefreshDiagnostics = viewModel::refreshDiagnostics,
                            onAskDeepAdvisor = viewModel::askDeepAdvisor
                        )
                    }
                }
            }
        }
    }
}

private fun isAegisAccessibilityEnabled(context: android.content.Context): Boolean {
    val expected = ComponentName(context, AegisAppGuardService::class.java)
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ).orEmpty()
    return enabledServices.split(':').any { flattened ->
        ComponentName.unflattenFromString(flattened) == expected
    }
}
