package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.dhanno.DhannoMasterBrain
import com.example.dhanno.ai.PlaceholderAiRepository
import com.example.dhanno.engines.UnconfiguredFirebaseCloudSyncAdapter
import com.example.dhanno.expansion.LocalOnlyFutureFeatureCloudStore
import com.example.dhanno.firebase.FirebaseAiLogicRepository
import com.example.dhanno.firebase.FirestoreCloudSyncAdapter
import com.example.dhanno.firebase.FutureFeatureFirestoreSync
import com.example.dhanno.firebase.configureAppCheck
import com.example.dhanno.firebase.signOutFromGoogle
import com.example.dhanno.memory.DhannoDatabase
import com.example.dhanno.ui.AgentsToolsTab
import com.example.dhanno.ui.AuthScreen
import com.example.dhanno.ui.BrainChatTab
import com.example.dhanno.ui.ExpansionEcosystemScreen
import com.example.dhanno.ui.FinanceTradingTab
import com.example.dhanno.ui.FutureExpansionScreen
import com.example.dhanno.ui.MasterHubScreen
import com.example.dhanno.ui.MemoryTab
import com.example.dhanno.ui.SystemHealthTab
import com.example.dhanno.ui.UniversalOperatorScreen
import com.example.dhanno.viewmodel.BrainViewModel
import com.example.ui.theme.MyApplicationTheme
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE setContent, ViewModels, or Firebase ops.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        val database = DhannoDatabase.getInstance(applicationContext)
        // Firebase configuration is optional for the local/offline app. A CI debug APK may
        // intentionally be built without google-services.json; never crash before showing UI.
        val firebaseReady = FirebaseApp.getApps(this).isNotEmpty()
        val firestore = if (firebaseReady) {
            runCatching {
                FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
            }.getOrNull()
        } else {
            null
        }

        setContent {
            MyApplicationTheme {
                DhannoAuthGateHost(
                    database = database,
                    firestore = firestore,
                )
            }
        }
    }
}

@Composable
private fun DhannoAuthGateHost(
    database: DhannoDatabase,
    firestore: FirebaseFirestore?,
) {
    val context = LocalContext.current
    // If Firebase is not configured, open a fully local session instead of crashing
    // while trying to access FirebaseAuth/Firestore during Activity startup.
    if (firestore == null || FirebaseApp.getApps(context).isEmpty()) {
        val localBrain = remember {
            DhannoMasterBrain(
                database = database,
                appContext = context.applicationContext,
                aiRepository = PlaceholderAiRepository(),
                cloudSyncAdapter = UnconfiguredFirebaseCloudSyncAdapter(),
                featureCloudStore = LocalOnlyFutureFeatureCloudStore(),
            )
        }
        val localVm: BrainViewModel = viewModel(
            key = "local_offline_mode_no_firebase",
            factory = viewModelFactory {
                initializer { BrainViewModel(localBrain) }
            },
        )
        DhannoBrainConsoleHost(
            viewModel = localVm,
            isSignedIn = false,
            userDisplayName = "Local Mode",
        )
        return
    }
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var continueInLocalMode by remember { mutableStateOf(true) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
            if (auth.currentUser != null) {
                continueInLocalMode = false
            }
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val signedInUser = currentUser
    when {
        signedInUser != null -> {
            val uid = signedInUser.uid
            // Key both composable tree and ViewModel by uid so account switches cleanly reset state & listeners.
            key(uid) {
                val masterBrain = remember(uid) {
                    DhannoMasterBrain(
                        database = database,
                        appContext = context.applicationContext,
                        aiRepository = FirebaseAiLogicRepository(),
                        cloudSyncAdapter = FirestoreCloudSyncAdapter(firestore, Firebase.auth),
                        featureCloudStore = FutureFeatureFirestoreSync(firestore, Firebase.auth),
                    )
                }
                val vm: BrainViewModel = viewModel(
                    key = uid,
                    factory = viewModelFactory {
                        initializer { BrainViewModel(masterBrain) }
                    },
                )
                DhannoBrainConsoleHost(
                    viewModel = vm,
                    isSignedIn = true,
                    userDisplayName = signedInUser.displayName ?: signedInUser.email ?: "Owner",
                    onSignOut = {
                        signOutFromGoogle(
                            credentialManager = credentialManager,
                            scope = scope,
                            onSignOutComplete = { currentUser = null },
                        )
                    },
                )
            }
        }
        continueInLocalMode -> {
            // Strict zero-trust local mode: NO Firestore adapter or queries while signed out!
            key("local_offline_mode") {
                val localBrain = remember {
                    DhannoMasterBrain(
                        database = database,
                        appContext = context.applicationContext,
                        aiRepository = PlaceholderAiRepository(),
                        cloudSyncAdapter = UnconfiguredFirebaseCloudSyncAdapter(),
                        featureCloudStore = LocalOnlyFutureFeatureCloudStore(),
                    )
                }
                val vm: BrainViewModel = viewModel(
                    key = "local_offline_mode",
                    factory = viewModelFactory {
                        initializer { BrainViewModel(localBrain) }
                    },
                )
                DhannoBrainConsoleHost(
                    viewModel = vm,
                    isSignedIn = false,
                    userDisplayName = "Local Mode",
                    onRequestSignIn = { continueInLocalMode = false },
                    onSignInSuccess = {
                        continueInLocalMode = false
                        currentUser = Firebase.auth.currentUser
                    },
                )
            }
        }
        else -> {
            AuthScreen(
                onAuthSuccess = {
                    continueInLocalMode = false
                    currentUser = Firebase.auth.currentUser
                },
                onContinueLocal = { continueInLocalMode = true },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DhannoBrainConsoleHost(
    viewModel: BrainViewModel,
    isSignedIn: Boolean = false,
    userDisplayName: String = "Owner",
    onSignOut: (() -> Unit)? = null,
    onRequestSignIn: (() -> Unit)? = null,
    onSignInSuccess: () -> Unit = {},
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showFutureCenter by remember { mutableStateOf(false) }
    var showMasterHub by remember { mutableStateOf(false) }
    var showEcosystemCenter by remember { mutableStateOf(false) }
    var showOperator by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val toastBanner by viewModel.toastBanner.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val currentMood by viewModel.currentMood.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val avatarStyle by viewModel.avatarStyle.collectAsStateWithLifecycle()
    val isProcessing by viewModel.isProcessing.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()

    LaunchedEffect(toastBanner) {
        val msg = toastBanner
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    if (selectedTab != 0 && !showFutureCenter && !showMasterHub && !showEcosystemCenter && !showOperator) {
        BackHandler { selectedTab = 0 }
    }

    val tabs = listOf(
        "Brain" to Icons.Filled.AutoAwesome,
        "Agents" to Icons.Filled.Hub,
        "Memory" to Icons.Filled.Memory,
        "Trade" to Icons.Filled.AccountBalance,
        "System" to Icons.Filled.HealthAndSafety,
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (showFutureCenter || showMasterHub || showEcosystemCenter || showOperator) {
                        IconButton(
                            onClick = {
                                when {
                                    showOperator -> showOperator = false
                                    showEcosystemCenter -> showEcosystemCenter = false
                                    showFutureCenter -> showFutureCenter = false
                                    else -> showMasterHub = false
                                }
                            },
                            modifier = Modifier.testTag("overlay_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                            )
                        }
                    }
                },
                title = {
                    Text(
                        text = when {
                            showOperator -> "Universal AI Operator"
                            showEcosystemCenter -> "Self-Upgrade & Ecosystem"
                            showFutureCenter -> "Future Features & Expansion"
                            showMasterHub -> "DHANNO Master Hub"
                            else -> "DHANNO AI • Master Brain"
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                actions = {
                    if (!showOperator) {
                        IconButton(
                            onClick = { showOperator = true },
                            modifier = Modifier.testTag("open_operator_topbar"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.RocketLaunch,
                                contentDescription = "Open Universal AI Operator (25 Agents)",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (!showFutureCenter && !showMasterHub && !showEcosystemCenter && !showOperator) {
                        IconButton(
                            onClick = { showMasterHub = true },
                            modifier = Modifier.testTag("open_master_hub_topbar"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DashboardCustomize,
                                contentDescription = "Open Owner Control Center & Hub",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (!showEcosystemCenter) {
                        IconButton(
                            onClick = { showEcosystemCenter = true },
                            modifier = Modifier.testTag("open_ecosystem_topbar"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Build,
                                contentDescription = "Open Self-Upgrade, API Market, Plugins & Code Lab",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (!showFutureCenter) {
                        IconButton(
                            onClick = { showFutureCenter = true },
                            modifier = Modifier.testTag("open_future_center_topbar"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Extension,
                                contentDescription = "Open Future Features & Expansion Center",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (isSignedIn && onSignOut != null) {
                        IconButton(
                            onClick = onSignOut,
                            modifier = Modifier.testTag("sign_out_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = "Sign out ($userDisplayName)",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else if (!isSignedIn && onRequestSignIn != null) {
                        IconButton(
                            onClick = onRequestSignIn,
                            modifier = Modifier.testTag("connect_firebase_topbar_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudOff,
                                contentDescription = "Local Mode — tap to connect Firebase",
                                tint = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.primary,
                ),
            )
        },
        bottomBar = {
            if (!showFutureCenter && !showMasterHub && !showEcosystemCenter && !showOperator) {
                NavigationBar(
                    windowInsets = WindowInsets.navigationBars,
                    containerColor = MaterialTheme.colorScheme.surface,
                ) {
                    tabs.forEachIndexed { idx, (label, icon) ->
                        NavigationBarItem(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("nav_tab_${label.lowercase()}"),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when {
                showOperator -> UniversalOperatorScreen(
                    viewModel = viewModel,
                    onBack = { showOperator = false },
                )
                showEcosystemCenter -> ExpansionEcosystemScreen(
                    viewModel = viewModel,
                    onOpenFutureCenter = {
                        showEcosystemCenter = false
                        showFutureCenter = true
                    },
                    onBack = { showEcosystemCenter = false },
                )
                showFutureCenter -> FutureExpansionScreen(
                    viewModel = viewModel,
                    isSignedIn = isSignedIn,
                    onBack = { showFutureCenter = false },
                )
                showMasterHub -> MasterHubScreen(
                    viewModel = viewModel,
                    onOpenFutureCenter = { showFutureCenter = true },
                    onOpenEcosystemCenter = { showEcosystemCenter = true },
                    onOpenOperator = { showOperator = true },
                    onBack = { showMasterHub = false },
                )
                else -> when (selectedTab) {
                    0 -> BrainChatTab(
                        messages = messages,
                        currentMood = currentMood,
                        isProcessing = isProcessing,
                        isOnline = isOnline,
                        statusBanner = viewModel.aiStatusBanner,
                        onSend = viewModel::sendMessage,
                        onToggleOnline = viewModel::toggleConnectivity,
                        voiceState = voiceState,
                        avatarStyle = avatarStyle,
                    )
                    1 -> AgentsToolsTab(viewModel)
                    2 -> MemoryTab(viewModel)
                    3 -> FinanceTradingTab(viewModel)
                    else -> SystemHealthTab(
                        viewModel = viewModel,
                        isSignedIn = isSignedIn,
                        onSignInSuccess = onSignInSuccess,
                        onOpenFutureCenter = { showFutureCenter = true },
                        onOpenMasterHub = { showMasterHub = true },
                    )
                }
            }
        }
    }
}
