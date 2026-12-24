package com.example

import android.app.Application
import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.notice.NoticeManager
import com.example.feature.manga.presentation.MangaDownloadManagerScreen
import com.example.ui.components.BilingualNoticeDialog
import com.example.ui.navigation.Screen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.membership.DeviceManagementScreen
import com.example.ui.screens.membership.NpVipGalleryScreen
import com.example.ui.screens.membership.PremiumCenterScreen
import com.example.ui.screens.membership.PvWalletScreen
import com.example.ui.screens.membership.RedeemCenterScreen
import com.example.ui.screens.membership.RedeemStoreScreen
import com.example.ui.viewmodels.MembershipViewModel
import com.example.ui.theme.MovieBoxBorder
import com.example.ui.theme.MovieBoxBrandBlue
import com.example.ui.theme.MovieBoxBrandBright
import com.example.ui.theme.MovieBoxNavBarBg
import com.example.ui.theme.ProphecyVerseTheme
import com.example.ui.theme.SpaceDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodels.DownloadsViewModel
import com.example.ui.viewmodels.HomeViewModel
import com.example.ui.viewmodels.LibraryViewModel
import com.example.ui.viewmodels.PlayerViewModel
import com.example.ui.viewmodels.ProfileViewModel
import com.example.ui.viewmodels.SearchViewModel
import kotlinx.coroutines.launch

internal const val OPTIONAL_UPDATE_REMINDER_INTERVAL_MS = 24 * 60 * 60 * 1000L

internal fun shouldShowOptionalUpdatePrompt(
    optionalUpdate: com.example.data.firebase.VersionCheckState.OptionalUpdate?,
    dismissedOptionalVersionCode: Int,
    dismissedOptionalAtMs: Long,
    nowMs: Long = System.currentTimeMillis(),
    isInPipMode: Boolean = false,
    isPlayerRoute: Boolean = false,
    reminderIntervalMs: Long = OPTIONAL_UPDATE_REMINDER_INTERVAL_MS
): Boolean {
    if (optionalUpdate == null || isInPipMode || isPlayerRoute) return false
    val latestCode = optionalUpdate.config.latestVersionCode
    if (dismissedOptionalVersionCode != latestCode) return true
    if (dismissedOptionalAtMs <= 0L) return true
    return (nowMs - dismissedOptionalAtMs) >= reminderIntervalMs
}

object PipControlDispatcher {
    @Volatile
    private var activePlayerRef: java.lang.ref.WeakReference<com.example.player.PlayerManager>? = null

    fun register(manager: com.example.player.PlayerManager) {
        activePlayerRef = java.lang.ref.WeakReference(manager)
    }

    fun unregister(manager: com.example.player.PlayerManager) {
        if (activePlayerRef?.get() === manager) {
            activePlayerRef = null
        }
    }

    fun togglePlayPause() {
        activePlayerRef?.get()?.togglePlayPause()
    }

    fun rewind10() {
        activePlayerRef?.get()?.seekBy(-10_000L)
    }

    fun forward10() {
        activePlayerRef?.get()?.seekBy(10_000L)
    }
}

class MainActivity : ComponentActivity() {
    companion object {
        private const val ACTION_PIP_REWIND_10 = "com.prophecy.verse.PIP_REWIND_10"
        private const val ACTION_PIP_TOGGLE_PLAY = "com.prophecy.verse.PIP_TOGGLE_PLAY"
        private const val ACTION_PIP_FORWARD_10 = "com.prophecy.verse.PIP_FORWARD_10"
    }

    var isInPipMode by mutableStateOf(false)
        private set

    var isPlayerActive by mutableStateOf(false)
    var isVideoPlaying by mutableStateOf(false)
    var pendingNotificationRoute by mutableStateOf<String?>(null)
        private set

    private val pipActionReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
            when (intent?.action) {
                ACTION_PIP_REWIND_10 -> PipControlDispatcher.rewind10()
                ACTION_PIP_TOGGLE_PLAY -> {
                    PipControlDispatcher.togglePlayPause()
                    isVideoPlaying = !isVideoPlaying
                    refreshPipParams()
                }
                ACTION_PIP_FORWARD_10 -> PipControlDispatcher.forward10()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#141518"))
        )
        com.example.data.remote.NetworkModule.initializeHttpCache(applicationContext)
        com.example.data.d1.D1CachePolicy.init(applicationContext)
        com.example.core.security.AppIntegrityGuard.verify(applicationContext)
        com.example.ads.GlobalAdManager.getInstance(applicationContext).initialize(this)
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { com.example.data.cloudflare.CloudflareApiClient.ensureAttestedSession(applicationContext) }
        }
        pendingNotificationRoute = notificationRouteFrom(intent)

        val pipFilter = android.content.IntentFilter().apply {
            addAction(ACTION_PIP_REWIND_10)
            addAction(ACTION_PIP_TOGGLE_PLAY)
            addAction(ACTION_PIP_FORWARD_10)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(pipActionReceiver, pipFilter, android.content.Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(pipActionReceiver, pipFilter)
        }

        val ctx = applicationContext
        val am = ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        val isLowRam = am?.isLowRamDevice == true
        coil.Coil.setImageLoader {
            coil.ImageLoader.Builder(ctx)
                .okHttpClient { com.example.data.remote.NetworkModule.okHttpClient }
                .allowRgb565(isLowRam)
                .memoryCache {
                    coil.memory.MemoryCache.Builder(ctx)
                        .maxSizePercent(if (isLowRam) 0.12 else 0.25)
                        .build()
                }
                .diskCache {
                    coil.disk.DiskCache.Builder()
                        .directory(ctx.cacheDir.resolve("coil_image_cache"))
                        .maxSizeBytes(if (isLowRam) 64L * 1024L * 1024L else 150L * 1024L * 1024L)
                        .build()
                }
                .respectCacheHeaders(false)
                .build()
        }

        lifecycleScope.launch {
            com.example.data.collab.PartnersCollabRepository.initFromCache(applicationContext)
            com.example.data.d1.D1CachePolicy.refreshFromServer(applicationContext)
            com.example.data.notice.FcmTokenManager.syncCurrentToken(applicationContext)
            NoticeManager.getInstance(applicationContext).checkAndPrepareNotice(forceShow = false)
            com.example.data.firebase.AuthManager.getInstance(applicationContext).ensureGuestSignIn()
            com.example.data.firebase.AppAnalytics.getInstance(applicationContext).logEvent("app_open")
            com.example.data.firebase.CloudHistoryRepository.getInstance(applicationContext).pullCloudHistoryAndWatchlist()
        }

        val isTvDevice = com.example.core.device.DeviceTypeClassifier.isTv(applicationContext)
        requestedOrientation = if (isTvDevice) {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }

        setContent {
            val membershipRepo = remember { com.example.data.membership.MembershipRepository.getInstance(applicationContext) }
            val isGoldenTheme by membershipRepo.goldenThemeActive.collectAsStateWithLifecycle()
            val themeMode by membershipRepo.selectedThemeMode.collectAsStateWithLifecycle()
            androidx.compose.runtime.CompositionLocalProvider(
                com.example.core.device.LocalIsTvDevice provides isTvDevice
            ) {
                ProphecyVerseTheme(goldenTheme = isGoldenTheme, themeMode = themeMode) {
                    MainAppNav(
                        isInPipMode = isInPipMode,
                        notificationRoute = pendingNotificationRoute,
                        onNotificationRouteConsumed = { pendingNotificationRoute = null },
                        onEnterPip = { enterPipMode() },
                        onPlayerStateChanged = { active, playing ->
                            isPlayerActive = active
                            isVideoPlaying = playing
                            updateAutoEnterPip(active && playing)
                        }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        com.example.data.cloudflare.PresenceSocketManager.start(applicationContext)
    }

    override fun onStop() {
        com.example.data.cloudflare.PresenceSocketManager.stop()
        super.onStop()
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN &&
            isPlayerActive &&
            com.example.core.device.DeviceTypeClassifier.isTv(applicationContext)
        ) {
            when (event.keyCode) {
                android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                android.view.KeyEvent.KEYCODE_MEDIA_PLAY,
                android.view.KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    PipControlDispatcher.togglePlayPause()
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    PipControlDispatcher.forward10()
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    PipControlDispatcher.rewind10()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingNotificationRoute = notificationRouteFrom(intent)
    }

    private fun notificationRouteFrom(intent: android.content.Intent?): String? {
        if (intent == null) return null
        val dest = intent.getStringExtra("pv_destination")?.trim()?.lowercase()
        when (dest) {
            "wallet" -> return Screen.PvWallet.route
            "profile" -> return Screen.Profile.route
            "downloads" -> return Screen.Downloads.route
            "home" -> return Screen.Home.route
        }
        val animeId = intent.getStringExtra("animeId") ?: intent.getStringExtra("anime_id")
        val episodeId = intent.getStringExtra("episodeId") ?: intent.getStringExtra("episode_id")
        if (animeId.isNullOrBlank()) return null
        return if (!episodeId.isNullOrBlank()) {
            Screen.Player.createRoute(animeId, episodeId)
        } else {
            Screen.Player.createRoute(animeId, "auto")
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            com.example.data.d1.D1CachePolicy.refreshFromServer(applicationContext)
        }
        com.example.data.firebase.InstallationManager.getInstance(applicationContext).recordHeartbeat()
        com.example.data.firebase.VersionControlManager.getInstance(applicationContext).checkForUpdates()
        com.example.data.firebase.AppIconManager.getInstance(applicationContext).syncIconConfigAsync()
        com.example.ads.GlobalAdManager.getInstance(applicationContext).onActivityResumed(this, isPlayerActive)
    }

    override fun onDestroy() {
        com.example.ads.GlobalAdManager.getInstance(applicationContext).onActivityDestroyed(this)
        runCatching { unregisterReceiver(pipActionReceiver) }
        super.onDestroy()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            refreshPipParams()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (isPlayerActive && isVideoPlaying && !isInPipMode) {
                enterPipMode()
            }
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipActions(): List<android.app.RemoteAction> {
        val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        val rewindIntent = android.app.PendingIntent.getBroadcast(
            this,
            101,
            android.content.Intent(ACTION_PIP_REWIND_10).setPackage(packageName),
            flags
        )
        val playPauseIntent = android.app.PendingIntent.getBroadcast(
            this,
            102,
            android.content.Intent(ACTION_PIP_TOGGLE_PLAY).setPackage(packageName),
            flags
        )
        val forwardIntent = android.app.PendingIntent.getBroadcast(
            this,
            103,
            android.content.Intent(ACTION_PIP_FORWARD_10).setPackage(packageName),
            flags
        )

        val rewindAction = android.app.RemoteAction(
            android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_pip_replay_10),
            "Rewind 10s",
            "Rewind 10 seconds",
            rewindIntent
        )
        val playPauseAction = if (isVideoPlaying) {
            android.app.RemoteAction(
                android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_pip_pause),
                "Pause",
                "Pause playback",
                playPauseIntent
            )
        } else {
            android.app.RemoteAction(
                android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_pip_play),
                "Play",
                "Resume playback",
                playPauseIntent
            )
        }
        val forwardAction = android.app.RemoteAction(
            android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_pip_forward_10),
            "Forward 10s",
            "Forward 10 seconds",
            forwardIntent
        )
        return listOf(rewindAction, playPauseAction, forwardAction)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(autoEnter: Boolean): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .setActions(buildPipActions())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
        }
        return builder.build()
    }

    private fun refreshPipParams() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isPlayerActive) {
            try {
                setPictureInPictureParams(buildPipParams(isPlayerActive && isVideoPlaying))
            } catch (_: Exception) {
            }
        }
    }

    fun enterPipMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                enterPictureInPictureMode(buildPipParams(isPlayerActive && isVideoPlaying))
            } catch (_: Exception) {
            }
        }
    }

    private fun updateAutoEnterPip(enabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                setPictureInPictureParams(buildPipParams(enabled))
            } catch (_: Exception) {
            }
        }
    }
}

@Composable
fun MainAppNav(
    isInPipMode: Boolean = false,
    notificationRoute: String? = null,
    onNotificationRouteConsumed: () -> Unit = {},
    onEnterPip: () -> Unit = {},
    onPlayerStateChanged: (isActive: Boolean, isPlaying: Boolean) -> Unit = { _, _ -> }
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    LaunchedEffect(notificationRoute) {
        val target = notificationRoute ?: return@LaunchedEffect
        navController.navigate(target) { launchSingleTop = true }
        onNotificationRouteConsumed()
    }
    val context = LocalContext.current
    val app = context.applicationContext as Application
    val canonicalRepository = remember {
        com.example.data.repository.AnimeRepository.getInstance(context)
    }
    val navigationScope = rememberCoroutineScope()

    // Unified MovieBox Watch UX: tapping any title launches directly into Player + Info + Episodes + For You
    fun navigateToWatch(animeId: String, episodeId: String = "auto") {
        com.example.ads.GlobalAdManager.getInstance(context).showInterstitialIfReady {
            navigationScope.launch {
                val route = canonicalRepository.resolveCanonicalRoute(animeId)
                navController.navigate(
                    Screen.Player.createRoute(route.animeId, episodeId)
                ) { launchSingleTop = true }
            }
        }
    }

    val noticeManager = remember { NoticeManager.getInstance(context) }
    val isNoticeVisible by noticeManager.isNoticeVisible.collectAsStateWithLifecycle()
    val noticeContent by noticeManager.noticeContent.collectAsStateWithLifecycle()

    val versionControlManager = remember { com.example.data.firebase.VersionControlManager.getInstance(context) }
    val versionState by versionControlManager.versionState.collectAsStateWithLifecycle()

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
            contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
            onResult = { isGranted ->
                if (isGranted) {
                    com.example.data.firebase.AppAnalytics.getInstance(context).logEvent("notification_permission_granted")
                }
            }
        )
        LaunchedEffect(Unit) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val updatePrefs = remember { context.getSharedPreferences("version_control_ui", android.content.Context.MODE_PRIVATE) }
    var dismissedOptionalVersionCode by remember {
        mutableStateOf(updatePrefs.getInt("dismissed_optional_version_code", -1))
    }
    var dismissedOptionalAtMs by remember {
        mutableStateOf(updatePrefs.getLong("dismissed_optional_at_ms", 0L))
    }
    val dismissOptionalUpdate: (Int) -> Unit = { versionCode ->
        val dismissedAt = System.currentTimeMillis()
        updatePrefs.edit()
            .putInt("dismissed_optional_version_code", versionCode)
            .putLong("dismissed_optional_at_ms", dismissedAt)
            .apply()
        dismissedOptionalVersionCode = versionCode
        dismissedOptionalAtMs = dismissedAt
    }

    when (val vState = versionState) {
        is com.example.data.firebase.VersionCheckState.ForceUpdate -> {
            com.example.ui.screens.ForceUpdateScreen(versionState = vState)
            return
        }
        is com.example.data.firebase.VersionCheckState.VerificationFailed -> {
            com.example.ui.screens.ForceUpdateScreen(versionState = vState)
            return
        }
        else -> {}
    }

    // Hide bottom bar on unified watch/player screen, legacy detail redirect, or PIP mode
    val isPlayerOrDetail = currentRoute?.startsWith("player/") == true ||
        currentRoute?.startsWith("tv_player/") == true ||
        currentRoute?.startsWith("detail/") == true ||
        currentRoute?.startsWith("original_detail/") == true ||
        currentRoute?.startsWith("studio_profile/") == true ||
        currentRoute?.startsWith("artist_profile/") == true ||
        currentRoute?.startsWith("character_profile/") == true
    val shouldShowBottomBar = !isInPipMode && !isPlayerOrDetail

    val isTv = com.example.core.device.LocalIsTvDevice.current
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(SpaceDark),
        containerColor = SpaceDark,
        contentWindowInsets = androidx.compose.material3.ScaffoldDefaults.contentWindowInsets,
        bottomBar = {
            if (!isTv && shouldShowBottomBar) {
                BottomNavBar(navController = navController, currentRoute = currentRoute)
            }
        }
    ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize()) {
            if (isTv && shouldShowBottomBar) {
                com.example.ui.tv.TvNavigationRail(
                    navController = navController,
                    currentRoute = currentRoute
                )
            }
            NavHost(
                navController = navController,
                startDestination = Screen.Home.route,
                enterTransition = { fadeIn(animationSpec = tween(200)) },
                exitTransition = { fadeOut(animationSpec = tween(180)) },
                popEnterTransition = { fadeIn(animationSpec = tween(200)) },
                popExitTransition = { fadeOut(animationSpec = tween(180)) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .padding(if (isInPipMode || isPlayerOrDetail) PaddingValues(0.dp) else innerPadding)
            ) {
            composable(Screen.Home.route) {
                val homeViewModel: HomeViewModel = viewModel()
                HomeScreen(
                    viewModel = homeViewModel,
                    onAnimeClick = { animeId ->
                        navigateToWatch(animeId)
                    },
                    onPlayHistoryClick = { animeId, episodeId ->
                        navigateToWatch(animeId, episodeId)
                    },
                    onSearchClick = {
                        navController.navigate(Screen.Search.route) {
                            popUpTo(Screen.Home.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenTvChannels = { navController.navigate(Screen.TvChannels.route) },
                    onOpenTvPlayer = { channelId ->
                        navController.navigate(Screen.TvPlayer.createRoute(channelId))
                    }
                )
            }

            composable(Screen.Originals.route) {
                com.example.ui.screens.originals.OriginalsScreen(
                    onOpenProduction = { prodId ->
                        navController.navigate(Screen.OriginalDetail.createRoute(prodId))
                    },
                    onOpenStudio = { studioId ->
                        navController.navigate(Screen.StudioProfile.createRoute(studioId))
                    }
                )
            }

            composable(Screen.MusicSports.route) {
                com.example.feature.musicsports.presentation.MusicSportsScreen(
                    onUpgradeToPremium = { navController.navigate(Screen.PremiumCenter.route) }
                )
            }

            composable(
                route = Screen.OriginalDetail.route,
                arguments = listOf(navArgument("productionId") { type = NavType.StringType })
            ) { backStackEntry ->
                val prodId = backStackEntry.arguments?.getString("productionId") ?: ""
                com.example.ui.screens.originals.OriginalDetailScreen(
                    productionId = prodId,
                    onBack = { navController.popBackStack() },
                    onPlayEpisode = { pId, epId ->
                        com.example.ads.GlobalAdManager.getInstance(context).showInterstitialIfReady {
                            navController.navigate(Screen.Player.createRoute(pId, epId))
                        }
                    },
                    onOpenStudio = { sId ->
                        navController.navigate(Screen.StudioProfile.createRoute(sId))
                    },
                    onOpenArtist = { aId ->
                        navController.navigate(Screen.ArtistProfile.createRoute(aId))
                    },
                    onOpenCharacter = { cId ->
                        navController.navigate(Screen.CharacterProfile.createRoute(cId))
                    }
                )
            }

            composable(
                route = Screen.StudioProfile.route,
                arguments = listOf(navArgument("studioId") { type = NavType.StringType })
            ) { backStackEntry ->
                val studioId = backStackEntry.arguments?.getString("studioId") ?: ""
                com.example.ui.screens.originals.StudioProfileScreen(
                    studioId = studioId,
                    onBack = { navController.popBackStack() },
                    onOpenProduction = { prodId ->
                        navController.navigate(Screen.OriginalDetail.createRoute(prodId))
                    }
                )
            }

            composable(
                route = Screen.ArtistProfile.route,
                arguments = listOf(navArgument("artistId") { type = NavType.StringType })
            ) { backStackEntry ->
                val artistId = backStackEntry.arguments?.getString("artistId") ?: ""
                com.example.ui.screens.originals.ArtistProfileScreen(
                    artistId = artistId,
                    onBack = { navController.popBackStack() },
                    onOpenProduction = { prodId ->
                        navController.navigate(Screen.OriginalDetail.createRoute(prodId))
                    }
                )
            }

            composable(
                route = Screen.CharacterProfile.route,
                arguments = listOf(navArgument("characterId") { type = NavType.StringType })
            ) { backStackEntry ->
                val charId = backStackEntry.arguments?.getString("characterId") ?: ""
                com.example.ui.screens.originals.CharacterProfileScreen(
                    characterId = charId,
                    onBack = { navController.popBackStack() },
                    onOpenArtist = { aId ->
                        navController.navigate(Screen.ArtistProfile.createRoute(aId))
                    }
                )
            }

            composable(Screen.Partners.route) {
                com.example.ui.screens.PartnersScreen(
                    onOpenPartner = { partnerId ->
                        navController.navigate(Screen.PartnerProfile.createRoute(partnerId))
                    }
                )
            }

            composable(Screen.PartnerProfile.route) { backStackEntry ->
                val partnerId = backStackEntry.arguments?.getString("partnerId") ?: ""
                com.example.ui.screens.PartnerProfileScreen(
                    partnerId = partnerId,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.Search.route) {
                val searchViewModel: SearchViewModel = viewModel()
                SearchScreen(
                    viewModel = searchViewModel,
                    onAnimeClick = { animeId ->
                        navigateToWatch(animeId)
                    },
                    onOpenOriginalProduction = { prodId ->
                        navController.navigate(Screen.OriginalDetail.createRoute(prodId))
                    },
                    onOpenStudio = { studioId ->
                        navController.navigate(Screen.StudioProfile.createRoute(studioId))
                    },
                    onOpenArtist = { artistId ->
                        navController.navigate(Screen.ArtistProfile.createRoute(artistId))
                    },
                    onOpenCharacter = { charId ->
                        navController.navigate(Screen.CharacterProfile.createRoute(charId))
                    },
                    onOpenMusicSports = {
                        navController.navigate(Screen.MusicSports.route)
                    }
                )
            }

            composable(Screen.Downloads.route) {
                val downloadsViewModel: DownloadsViewModel = viewModel()
                DownloadsScreen(
                    viewModel = downloadsViewModel,
                    onPlayOffline = { aId, eId ->
                        navController.navigate(Screen.Player.createRoute(aId, eId))
                    },
                    onAnimeClick = { aId ->
                        navigateToWatch(aId)
                    },
                    onGoToMangaDownloads = {
                        navController.navigate(Screen.MangaDownloads.route)
                    }
                )
            }

            composable(Screen.MangaDownloads.route) {
                MangaDownloadManagerScreen(
                    onBack = { navController.popBackStack() },
                    onUpgradeToPremium = { navController.navigate(Screen.PremiumCenter.route) }
                )
            }

            composable(Screen.Library.route) {
                val libraryViewModel: LibraryViewModel = viewModel()
                LibraryScreen(
                    viewModel = libraryViewModel,
                    onAnimeClick = { animeId ->
                        navigateToWatch(animeId)
                    },
                    onPlayHistoryClick = { animeId, episodeId ->
                        navigateToWatch(animeId, episodeId)
                    }
                )
            }

            composable(Screen.History.route) {
                val libraryViewModel: LibraryViewModel = viewModel()
                HistoryScreen(
                    viewModel = libraryViewModel,
                    onAnimeClick = { animeId ->
                        navigateToWatch(animeId)
                    },
                    onPlayHistoryClick = { animeId, episodeId ->
                        navigateToWatch(animeId, episodeId)
                    }
                )
            }

            composable(Screen.Profile.route) {
                val profileViewModel: ProfileViewModel = viewModel()
                ProfileScreen(
                    viewModel = profileViewModel,
                    onNavigateToDownloads = { navController.navigate(Screen.Downloads.route) },
                    onNavigateToHistory = { navController.navigate(Screen.History.route) },
                    onNavigateToLibrary = { navController.navigate(Screen.Library.route) },
                    onNavigateToSettings = { navController.navigate(Screen.Settings.route) },
                    onNavigateToPremiumCenter = { navController.navigate(Screen.PremiumCenter.route) },
                    onNavigateToPvWallet = { navController.navigate(Screen.PvWallet.route) },
                    onNavigateToRedeemCenter = { navController.navigate(Screen.RedeemCenter.route) },
                    onNavigateToRedeemStore = { navController.navigate(Screen.RedeemStore.route) },
                    onNavigateToPartners = {
                        navController.navigate(Screen.Partners.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToDeviceManagement = { navController.navigate(Screen.DeviceManagement.route) },
                    onNavigateToNpVipGallery = { navController.navigate(Screen.NpVipGallery.route) },
                    onNavigateToTasks = { navController.navigate(Screen.Tasks.route) },
                    onNavigateToSupport = { navController.navigate(Screen.ContactSupport.route) },
                    onPlayHistoryItem = { aId, eId ->
                        navigateToWatch(aId, eId)
                    }
                )
            }

            composable(Screen.TvChannels.route) {
                com.example.feature.tv.TvChannelsScreen(
                    onBack = { navController.popBackStack() },
                    onChannelClick = { ch ->
                        navController.navigate(Screen.TvPlayer.createRoute(ch.id))
                    }
                )
            }

            composable(
                route = Screen.TvPlayer.route,
                arguments = listOf(navArgument("channelId") { type = NavType.StringType })
            ) { entry ->
                val chId = android.net.Uri.decode(entry.arguments?.getString("channelId").orEmpty())
                com.example.feature.tv.TvPlayerScreen(
                    channelId = chId,
                    isInPipMode = isInPipMode,
                    onEnterPip = onEnterPip,
                    onPlayerStateChanged = onPlayerStateChanged,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.Tasks.route) {
                com.example.feature.tasks.TasksScreen(
                    onBack = { navController.popBackStack() },
                    onNavigateToLogin = { navController.navigate(Screen.Profile.route) }
                )
            }

            composable(Screen.ContactSupport.route) {
                com.example.feature.tasks.ContactSupportScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.PremiumCenter.route) {
                val membershipVm: MembershipViewModel = viewModel()
                PremiumCenterScreen(
                    viewModel = membershipVm,
                    onBack = { navController.popBackStack() },
                    onNavigateToRedeemCenter = { navController.navigate(Screen.RedeemCenter.route) },
                    onNavigateToNpVipGallery = { navController.navigate(Screen.NpVipGallery.route) }
                )
            }

            composable(Screen.PvWallet.route) {
                val membershipVm: MembershipViewModel = viewModel()
                PvWalletScreen(
                    viewModel = membershipVm,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.RedeemCenter.route) {
                val membershipVm: MembershipViewModel = viewModel()
                RedeemCenterScreen(
                    viewModel = membershipVm,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.RedeemStore.route) {
                val membershipVm: MembershipViewModel = viewModel()
                RedeemStoreScreen(
                    viewModel = membershipVm,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.DeviceManagement.route) {
                val membershipVm: MembershipViewModel = viewModel()
                DeviceManagementScreen(
                    viewModel = membershipVm,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.NpVipGallery.route) {
                val membershipVm: MembershipViewModel = viewModel()
                NpVipGalleryScreen(
                    viewModel = membershipVm,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.Settings.route) {
                val libraryViewModel: LibraryViewModel = viewModel()
                SettingsScreen(viewModel = libraryViewModel)
            }

            // Legacy Detail route transparently redirects straight into Unified Watch PlayerScreen
            composable(
                route = Screen.Detail.route,
                arguments = listOf(
                    navArgument("animeId") { type = NavType.StringType },
                    navArgument("seasonNumber") { type = NavType.IntType; defaultValue = -1 }
                )
            ) { backStackEntry ->
                val animeId = backStackEntry.arguments?.getString("animeId") ?: return@composable
                val requestedSeason = backStackEntry.arguments?.getInt("seasonNumber")?.takeIf { it > 0 }
                LaunchedEffect(animeId, requestedSeason) {
                    val route = canonicalRepository.resolveCanonicalRoute(animeId, requestedSeason)
                    navController.navigate(Screen.Player.createRoute(route.animeId, "auto")) {
                        popUpTo(Screen.Detail.route) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }

            composable(
                route = Screen.Player.route,
                arguments = listOf(
                    navArgument("animeId") { type = NavType.StringType },
                    navArgument("episodeId") { type = NavType.StringType },
                    navArgument("preferredSourceId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { backStackEntry ->
                val animeId = backStackEntry.arguments?.getString("animeId") ?: return@composable
                val episodeId = backStackEntry.arguments?.getString("episodeId") ?: return@composable
                val preferredSourceId = backStackEntry.arguments?.getString("preferredSourceId")

                val playerViewModel = viewModel<PlayerViewModel>(
                    key = "player_${animeId}_${episodeId}_${preferredSourceId.orEmpty()}",
                    factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                            return PlayerViewModel(app, animeId, episodeId, preferredSourceId) as T
                        }
                    }
                )
                PlayerScreen(
                    viewModel = playerViewModel,
                    isInPipMode = isInPipMode,
                    onEnterPip = onEnterPip,
                    onPlayerStateChanged = onPlayerStateChanged,
                    onBackClick = { navController.popBackStack() },
                    onNavigateToDetail = { targetAnimeId ->
                        navigateToWatch(targetAnimeId)
                    }
                )
            }
        }
        }

        val optionalUpdate = versionState as? com.example.data.firebase.VersionCheckState.OptionalUpdate
        val showOptionalUpdate = shouldShowOptionalUpdatePrompt(
            optionalUpdate = optionalUpdate,
            dismissedOptionalVersionCode = dismissedOptionalVersionCode,
            dismissedOptionalAtMs = dismissedOptionalAtMs,
            isInPipMode = isInPipMode,
            isPlayerRoute = isPlayerOrDetail
        )

        BilingualNoticeDialog(
            noticeContent = noticeContent,
            isVisible = isNoticeVisible && !isInPipMode && !isPlayerOrDetail && !showOptionalUpdate,
            onDismiss = { noticeManager.dismissNotice() },
            onRetry = { noticeManager.retryNotices() },
            onAction = { url -> noticeManager.openNoticeAction(url, context) }
        )

        val collabState by com.example.data.collab.PartnersCollabRepository.collabConfig.collectAsState()
        var showCollabPopup by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            com.example.data.collab.PartnersCollabRepository.initFromCache(context.applicationContext)
            com.example.data.collab.PartnersCollabRepository.refreshCollabConfig(context.applicationContext)
        }
        LaunchedEffect(collabState.isAuthorized, collabState.popup.updatedAtMs, collabState.popup.isEnabled, isInPipMode, isPlayerOrDetail) {
            if (collabState.isAuthorized && !isInPipMode && !isPlayerOrDetail &&
                com.example.data.collab.PartnersCollabRepository.shouldShowPopup(context, collabState.popup)
            ) {
                showCollabPopup = true
                com.example.data.collab.PartnersCollabRepository.markPopupShown(context, collabState.popup)
            }
        }

        if (showCollabPopup && collabState.isAuthorized && !isInPipMode && !isPlayerOrDetail) {
            com.example.ui.components.CollabPopupDialog(
                popup = collabState.popup,
                onDismiss = { showCollabPopup = false }
            )
        }

        if (showOptionalUpdate) {
            val nonNullOptional = optionalUpdate!!
            com.example.ui.screens.ForceUpdateScreen(
                versionState = nonNullOptional,
                onDismissOptional = { dismissOptionalUpdate(nonNullOptional.config.latestVersionCode) }
            )
        }
    }
}

@Composable
fun BottomNavBar(
    navController: NavHostController,
    currentRoute: String?
) {
    val collabState by com.example.data.collab.PartnersCollabRepository.collabConfig.collectAsState()
    val items = buildList {
        add(NavigationItem(Screen.Home.route, "Home", Icons.Default.Explore))
        add(NavigationItem(Screen.Originals.route, "Originals", Icons.Default.Movie))
        add(NavigationItem(Screen.MusicSports.route, "Music & Sports", Icons.Default.MusicNote))
        if (collabState.isAuthorized && collabState.partnersSectionEnabled) {
            add(NavigationItem(Screen.Partners.route, "Partners", Icons.Default.Handshake))
        }
        add(NavigationItem(Screen.Downloads.route, "Downloads", Icons.Default.Download))
        add(NavigationItem(Screen.History.route, "History", Icons.Default.History))
        add(NavigationItem(Screen.Profile.route, "Me", Icons.Default.Person))
    }

    val palette = com.example.ui.theme.LocalAppThemePalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.navBarBg)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(
            thickness = 0.5.dp,
            color = palette.border
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val isSelected = currentRoute == item.route
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (currentRoute != item.route) {
                                navController.navigate(item.route) {
                                    popUpTo(Screen.Home.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        }
                        .testTag("nav_item_${item.route}")
                ) {
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .width(18.dp)
                                .height(2.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(palette.brandAccentEnd, palette.brandBright)
                                    )
                                )
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                    } else {
                        Spacer(modifier = Modifier.height(5.dp))
                    }
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = if (isSelected) palette.brandBright else TextSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.label,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) palette.brandBright else TextMuted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

data class NavigationItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)
