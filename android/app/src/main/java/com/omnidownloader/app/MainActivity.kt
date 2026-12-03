package com.omnidownloader.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnidownloader.app.data.DownloadJobEntity
import com.omnidownloader.app.data.LocalMetrics
import com.omnidownloader.app.ui.DowniViewModel
import com.omnidownloader.app.ui.components.DowniBottomBar
import com.omnidownloader.app.ui.components.DowniNavTab
import com.omnidownloader.app.ui.components.FullScreenVaultPlayer
import com.omnidownloader.app.ui.components.InspectorModalHost
import com.omnidownloader.app.ui.components.OnboardingOverlay
import com.omnidownloader.app.ui.components.StartupPermissionsOverlay
import com.omnidownloader.app.ui.components.StatusPill
import com.omnidownloader.app.ui.screens.GrabScreen
import com.omnidownloader.app.ui.screens.HistoryScreen
import com.omnidownloader.app.ui.screens.QueueScreen
import com.omnidownloader.app.ui.screens.SettingsScreen
import com.omnidownloader.app.ui.theme.DowniPalette
import com.omnidownloader.app.ui.theme.DowniSpacing
import com.omnidownloader.app.ui.theme.DowniTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: DowniViewModel by viewModels()
    private val openTabSignal = MutableStateFlow(0 to 0) // (seq, tabIndex)
    private val pipModeFlow = MutableStateFlow(false)
    private var tabSignalSeq = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        LocalMetrics.init(applicationContext)
        val coldStartStartedAt = System.currentTimeMillis()
        val splash = installSplashScreen()
        splash.setOnExitAnimationListener { provider ->
            try {
                provider.remove()
            } catch (_: Exception) {
            }
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(DowniPalette.ObsidianHex),
            navigationBarStyle = SystemBarStyle.dark(DowniPalette.ObsidianHex)
        )
        super.onCreate(savedInstanceState)

        val startInQueue = intent?.getBooleanExtra("openQueue", false) == true
        val initialTab = intent?.getIntExtra("startTab", if (startInQueue) 1 else 0)
            ?.coerceIn(0, 3) ?: if (startInQueue) 1 else 0

        setContent {
            DowniTheme {
                DowniAppShell(
                    viewModel = viewModel,
                    initialTab = initialTab,
                    openTabSignal = openTabSignal,
                    pipModeFlow = pipModeFlow,
                    coldStartStartedAt = coldStartStartedAt
                )
            }
        }
        if (intent?.getBooleanExtra("autoPaste", false) == true) {
            viewModel.refreshClipboard()
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshClipboard()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            viewModel.refreshClipboard()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipModeFlow.value = isInPictureInPictureMode
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val hasStartTab = intent.hasExtra("startTab")
        val openQueue = intent.getBooleanExtra("openQueue", false)
        if (hasStartTab || openQueue) {
            val targetTab = intent.getIntExtra("startTab", if (openQueue) 1 else 0).coerceIn(0, 3)
            tabSignalSeq += 1
            openTabSignal.value = tabSignalSeq to targetTab
        }
        if (intent.getBooleanExtra("autoPaste", false)) {
            viewModel.refreshClipboard()
        }
    }

}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DowniAppShell(
    viewModel: DowniViewModel,
    initialTab: Int,
    openTabSignal: MutableStateFlow<Pair<Int, Int>>,
    pipModeFlow: MutableStateFlow<Boolean>,
    coldStartStartedAt: Long
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val hazeState = remember { HazeState() }
    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab) }
    var playerItem by remember { mutableStateOf<DownloadJobEntity?>(null) }
    val tabTrigger by openTabSignal.collectAsStateWithLifecycle()
    val isInPipMode by pipModeFlow.collectAsStateWithLifecycle()

    LaunchedEffect(tabTrigger) {
        if (tabTrigger.first > 0) selectedTab = tabTrigger.second
    }

    val urlInput by viewModel.urlInput.collectAsStateWithLifecycle()
    val detectedUrls by viewModel.detectedUrls.collectAsStateWithLifecycle()
    val clipboardUrl by viewModel.clipboardUrl.collectAsStateWithLifecycle()
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val inspectState by viewModel.inspectState.collectAsStateWithLifecycle()
    val loadingMorePlaylist by viewModel.loadingMorePlaylist.collectAsStateWithLifecycle()
    val vaultActionBusy by viewModel.vaultActionBusy.collectAsStateWithLifecycle()
    val engineInfo by viewModel.engineInfo.collectAsStateWithLifecycle()
    val diagChecks by viewModel.diagChecks.collectAsStateWithLifecycle()
    val diagRunning by viewModel.diagRunning.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val enginePackStatus by viewModel.enginePackStatus.collectAsStateWithLifecycle()

    val activeCount = jobs.count { it.status.isActive }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            viewModel.setSaveTreeUri(uri)
            scope.launch { snackbarHostState.showSnackbar("Save folder updated") }
        }
    }

    fun showFeedback(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(Unit) {
        // C2a: let the system measure a real "fully drawn" cold start, and
        // record it locally only if the user opted in.
        (context as? android.app.Activity)?.reportFullyDrawn()
        LocalMetrics.record(
            "cold_start_ms",
            (System.currentTimeMillis() - coldStartStartedAt).toString()
        )
        viewModel.refreshClipboard()
    }

    Scaffold(
        containerColor = DowniPalette.Obsidian,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = DowniPalette.SurfaceHighlight,
                    contentColor = DowniPalette.TextPrimary,
                    actionColor = DowniPalette.Lime,
                    shape = RoundedCornerShape(14.dp)
                )
            }
        },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DowniPalette.Obsidian,
                    titleContentColor = DowniPalette.TextPrimary
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = DowniPalette.SurfaceElevated,
                            border = BorderStroke(1.dp, DowniPalette.BorderBright),
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Image(
                                    painter = painterResource(id = R.drawable.downi_logo_foreground),
                                    contentDescription = "DOWNI",
                                    modifier = Modifier
                                        .size(32.dp)
                                        .graphicsLayer {
                                            scaleX = 1.75f
                                            scaleY = 1.75f
                                        }
                                )
                            }
                        }
                        Spacer(Modifier.width(DowniSpacing.md))
                        Text("DOWNI", fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.width(DowniSpacing.md))
                        StatusPill(
                            text = if (engineInfo != null) "ENGINE READY" else "ON DEMAND",
                            color = if (engineInfo != null) DowniPalette.Success else DowniPalette.Amber,
                            background = if (engineInfo != null) DowniPalette.SuccessDim else DowniPalette.AmberDim,
                            showDot = true
                        )
                    }
                },
                actions = {
                    StatusPill(
                        text = "v${BuildConfig.VERSION_NAME}",
                        color = DowniPalette.Cyan,
                        background = DowniPalette.CyanDim,
                        modifier = Modifier.padding(end = DowniSpacing.lg)
                    )
                }
            )
        },
        bottomBar = {
            DowniBottomBar(
                tabs = listOf(
                    DowniNavTab("Grab", Icons.Rounded.Bolt),
                    DowniNavTab("Queue", Icons.Rounded.Download, badgeCount = activeCount),
                    DowniNavTab("Vault", Icons.Rounded.History),
                    DowniNavTab("Settings", Icons.Rounded.Settings)
                ),
                selectedIndex = selectedTab,
                hazeState = hazeState,
                onSelect = { idx ->
                    if (idx != selectedTab) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedTab = idx
                        // Settings shows the engine version - load it on demand.
                        if (idx == 3) viewModel.ensureEngineInfo()
                    }
                }
            )
        }
    ) { innerPadding ->
        val bottomDockClearance = innerPadding.calculateBottomPadding()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .haze(state = hazeState)
        ) {
            when (selectedTab) {
                    0 -> GrabScreen(
                        urlInput = urlInput,
                        clipboardUrl = clipboardUrl,
                        detectedUrls = detectedUrls,
                        recentJobs = jobs,
                        onUrlChange = viewModel::updateUrlInput,
                        onClearUrl = viewModel::clearUrlInput,
                        onPaste = viewModel::pasteFromClipboard,
                        onDismissClipboard = viewModel::dismissClipboard,
                        onInspect = viewModel::inspectUrl,
                        onQuickGrab = { url ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            ensureNotificationPermission()
                            viewModel.grabQuick(url)
                            showFeedback("Added to Queue")
                        },
                        onBatchGrab = { urls ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            ensureNotificationPermission()
                            viewModel.grabBatch(urls)
                            showFeedback("Queued ${urls.size} downloads")
                        },
                        onCancelJob = { id ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.cancelJob(id)
                            showFeedback("Download cancelled")
                        },
                        onOpenQueue = { selectedTab = 1 },
                        onOpenMedia = { uri, _ ->
                            playerItem = jobs.firstOrNull { it.mediaUri == uri }
                                ?: run { viewModel.openSavedMedia(uri, "video/mp4"); null }
                        },
                        detectPlatform = viewModel::detectPlatform,
                        bottomContentPadding = bottomDockClearance
                    )

                    1 -> QueueScreen(
                        jobs = jobs,
                        onCancelJob = { id ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.cancelJob(id)
                            showFeedback("Download cancelled")
                        },
                        onCancelAll = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.cancelAll()
                            showFeedback("Cancelled all active downloads")
                        },
                        onRetry = { failed ->
                            ensureNotificationPermission()
                            viewModel.deleteHistoryItem(failed.id)
                            viewModel.grabQuick(failed.url)
                            showFeedback("Retrying download")
                        },
                        onRetryAllFailed = {
                            ensureNotificationPermission()
                            viewModel.retryAllFailed()
                        },
                        onClearFailed = {
                            viewModel.clearFailedAndCancelled()
                            showFeedback("Cleared failed & cancelled items")
                        },
                        onDismissJob = viewModel::deleteHistoryItem,
                        bottomContentPadding = bottomDockClearance
                    )

                    2 -> HistoryScreen(
                        jobs = jobs,
                        onOpenMedia = { uri, mime ->
                            playerItem = jobs.firstOrNull { it.mediaUri == uri }
                                ?: run { viewModel.openSavedMedia(uri, mime); null }
                        },
                        onShareMedia = viewModel::shareSavedMedia,
                        onRerunShield = { item, tier ->
                            viewModel.rerunVaultShield(item, tier) { msg ->
                                showFeedback(msg)
                            }
                        },
                        onReGrab = { url ->
                            ensureNotificationPermission()
                            viewModel.grabQuick(url)
                            selectedTab = 1
                            showFeedback("Re-grabbing to Queue")
                        },
                        onDeleteItem = { id ->
                            viewModel.deleteHistoryItem(id)
                            showFeedback("Removed from Vault")
                        },
                        onClearAll = {
                            viewModel.clearHistory()
                            showFeedback("Vault cleared")
                        },
                        bottomContentPadding = bottomDockClearance
                    )

                    3 -> SettingsScreen(
                        settings = settings,
                        metricsOptIn = settings.metricsOptIn,
                        onToggleMetrics = viewModel::setMetricsOptIn,
                        onCopyMetrics = viewModel::copyLocalMetrics,
                        engineInfo = engineInfo,
                        diagChecks = diagChecks,
                        diagRunning = diagRunning,
                        updateState = updateState,
                        enginePackStatus = enginePackStatus,
                        onToggleAutoUnique = viewModel::setAutoUnique,
                        onSelectShieldTier = viewModel::setShieldTier,
                        onSelectPlatformShield = viewModel::setPlatformShield,
                        onToggleClipboard = viewModel::setClipboardDetect,
                        onSelectOneTapQuality = viewModel::setOneTapQuality,
                        onChooseFolder = { folderPickerLauncher.launch(null) },
                        onResetFolder = {
                            viewModel.clearSaveFolder()
                            showFeedback("Reset to Gallery")
                        },
                        onClearCache = {
                            viewModel.clearCache()
                            showFeedback("Engine cache cleared")
                        },
                        onRunDiagnostics = viewModel::runDiagnostics,
                        onCopyDiagnostics = { report ->
                            viewModel.copyText("Diagnostics", report)
                            showFeedback("Diagnostics copied")
                        },
                        onCopyVersion = { ver ->
                            viewModel.copyText("Version", ver)
                            showFeedback("Copied $ver")
                        },
                        onCheckUpdates = viewModel::checkUpdates,
                        onCheckEnginePack = viewModel::checkEnginePack,
                        onDownloadUpdate = viewModel::downloadUpdate,
                        bottomContentPadding = bottomDockClearance
                    )
            }
        }
    }

    InspectorModalHost(
        state = inspectState,
        loadingMorePlaylist = loadingMorePlaylist,
        onDismiss = viewModel::dismissInspector,
        onLoadMorePlaylist = viewModel::loadMorePlaylist,
        onRetryInspect = { viewModel.inspectUrl() },
        onGrabBestAnyway = {
            ensureNotificationPermission()
            viewModel.dismissInspector()
            viewModel.grabQuick()
        },
        onGrabFormat = { info, fmt, subs, lang, editOpts ->
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            ensureNotificationPermission()
            viewModel.grabFromInspector(
                url = info.url,
                title = info.title,
                thumbnailUrl = info.thumbnail,
                platform = info.platform,
                formatId = fmt,
                subtitles = subs,
                subLang = lang,
                editOptions = editOpts
            )
            showFeedback("Grab started")
        },
        onGrabBatch = { urls, fmt ->
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            ensureNotificationPermission()
            viewModel.grabBatch(urls, fmt)
            showFeedback("Queued ${urls.size} downloads")
        }
    )

    playerItem?.let { activeItem ->
        FullScreenVaultPlayer(
            item = activeItem,
            actionBusy = vaultActionBusy,
            isInPipMode = isInPipMode,
            onDismiss = { playerItem = null },
            onShare = viewModel::shareSavedMedia,
            onOpenExternal = viewModel::openSavedMedia,
            onRerunShield = { item, tier ->
                viewModel.rerunVaultShield(item, tier) { msg ->
                    showFeedback(msg)
                }
            },
            onExtractAudio = { item ->
                viewModel.extractVaultAudio(item) { msg ->
                    showFeedback(msg)
                }
            }
        )
    }

    if (settings.loaded && !settings.onboardingDismissed && playerItem == null) {
        OnboardingOverlay(
            onDismiss = { viewModel.setOnboardingDismissed(true) }
        )
    } else if (
        settings.loaded &&
        settings.lastSeenVersionCode < BuildConfig.VERSION_CODE &&
        playerItem == null
    ) {
        val lifecycleOwner = LocalLifecycleOwner.current
        fun hasNotifPermission(): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

        fun hasInstallPermission(): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                context.packageManager.canRequestPackageInstalls()

        var notificationsGranted by remember { mutableStateOf(hasNotifPermission()) }
        var canInstallUpdates by remember { mutableStateOf(hasInstallPermission()) }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    notificationsGranted = hasNotifPermission()
                    canInstallUpdates = hasInstallPermission()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        StartupPermissionsOverlay(
            versionName = BuildConfig.VERSION_NAME,
            isUpdate = settings.onboardingDismissed && settings.lastSeenVersionCode in 0 until BuildConfig.VERSION_CODE,
            notificationsGranted = notificationsGranted,
            canInstallUpdates = canInstallUpdates,
            onRequestNotifications = {
                ensureNotificationPermission()
                viewModel.setLastSeenVersionCode(BuildConfig.VERSION_CODE)
            },
            onOpenInstallPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    )
                    runCatching { context.startActivity(intent) }
                }
            },
            onDismiss = { viewModel.setLastSeenVersionCode(BuildConfig.VERSION_CODE) }
        )
    }
}
