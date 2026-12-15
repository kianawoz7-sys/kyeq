package dev.kyeq.poc.feature.player

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.kyeq.poc.BuildConfig
import dev.kyeq.poc.core.player.*
import dev.kyeq.poc.core.spotify.KyEqMediaNotificationService
import dev.kyeq.poc.feature.appearance.BackgroundAnimation
import dev.kyeq.poc.feature.appearance.BackgroundStyle
import dev.kyeq.poc.feature.appearance.DEFAULT_NAV_TABS
import dev.kyeq.poc.feature.appearance.PlayerTab
import dev.kyeq.poc.feature.appearance.UiPreferences
import dev.kyeq.poc.feature.home.KyEqTheme
import dev.kyeq.poc.feature.home.KyIcon
import dev.kyeq.poc.feature.home.KySymbol
import dev.kyeq.poc.feature.home.SongArtworkThumbnail
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private class MorphBoundsHolder {
    var songsArt: Rect = Rect.Zero
    var songsTitle: Rect = Rect.Zero
    var miniArt: Rect = Rect.Zero
    var miniTitle: Rect = Rect.Zero
    var miniBar: Rect = Rect.Zero
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    vm: PlayerViewModel = viewModel(),
) {
    val localPlayer by vm.playback.collectAsStateWithLifecycle()
    val library by vm.library.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val localArt by vm.artwork.collectAsStateWithLifecycle()
    // Mode Lokal (FLAC offline) selalu terisolasi penuh; Mode Spotify Companion membaca sesi
    // media eksternal lewat MediaSessionManager tanpa menyentuh antrean atau history lokal.
    val mediaCompanion = dev.kyeq.poc.KyEqGraph.mediaCompanion
    val companionState by mediaCompanion.state.collectAsStateWithLifecycle()
    val eqMode by dev.kyeq.poc.KyEqGraph.externalEq.mode.collectAsStateWithLifecycle()
    var showSpotify by rememberSaveable { mutableStateOf(false) }
    val player = localPlayer
    val art = localArt
    fun routeCommand(command: String) = vm.actions.command(command)
    fun routeSeek(positionMs: Long) = vm.actions.seek(positionMs)
    fun routeShuffle(mode: ShuffleMode) = vm.actions.shuffleMode(mode)
    fun routeRepeat(mode: RepeatMode) = vm.actions.repeat(mode)
    val outputLabel by vm.outputDeviceLabel.collectAsStateWithLifecycle()
    val appearance by vm.appearance.collectAsStateWithLifecycle()
    val dsp by vm.dsp.collectAsStateWithLifecycle()
    val lyrics by vm.lyrics.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()

    val ui = appearance.ui
    val effectiveTabs = remember(ui.activeTabs, stats.playlists.isNotEmpty()) {
        val base = ui.activeTabs.filterNot { it == PlayerTab.COLLECTION }.ifEmpty { DEFAULT_NAV_TABS }
        if (stats.playlists.isNotEmpty()) base + PlayerTab.COLLECTION else base
    }
    var activeTab by rememberSaveable { mutableStateOf(PlayerTab.HOME) }
    if (activeTab !in effectiveTabs) activeTab = effectiveTabs.firstOrNull() ?: PlayerTab.HOME

    var showFoldersSheet by rememberSaveable { mutableStateOf(false) }
    var showQueueSheet by rememberSaveable { mutableStateOf(false) }
    var showFullNowPlaying by rememberSaveable { mutableStateOf(false) }
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showEqualizer by rememberSaveable { mutableStateOf(false) }
    var lyricsCovering by remember { mutableStateOf(false) }
    var collectionOverlay by rememberSaveable { mutableStateOf<CollectionDestination?>(null) }
    var settingsOverlay by rememberSaveable { mutableStateOf<SettingsDestination?>(null) }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
    val context = LocalContext.current
    var showPermissionOnboarding by remember { mutableStateOf(StartupPermissions.shouldShowOnboarding(context)) }

    val importIndividualAudioFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        vm.importFiles(it.map { u -> u.toString() })
    }
    val lrcPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importLyrics(uri)
    }
    LaunchedEffect(showLyrics, player.current?.id) {
        if (showLyrics && player.current != null) vm.loadLyricsForCurrent()
    }
    // Warm cover thumbnails (disk cache -> memory) for the first screenfuls as soon as the library is known,
    // so lists open with artwork already in place instead of filling in row by row.
    val firstSongsKey = library.songs.size to library.songs.firstOrNull()?.id
    LaunchedEffect(firstSongsKey) {
        if (library.songs.isNotEmpty()) {
            dev.kyeq.poc.feature.home.prewarmArtworkThumbnails(
                context,
                library.songs.take(80).map { it.artworkUri to it.uri },
            )
        }
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) { vm.actions.connect(); mediaCompanion.refresh() }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    fun play(songs: List<LocalSong>, index: Int) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        vm.actions.play(songs, index)
    }

    fun shufflePlay(songs: List<LocalSong>, index: Int = -1) {
        if (songs.isEmpty()) return
        vm.actions.shuffle(true)
        // Start on a random song; the service then shuffles the rest of the queue around it.
        play(songs, if (index in songs.indices) index else songs.indices.random())
    }

    // Lyrics and the standalone Equalizer page own their back handling (animated close).
    BackHandler(enabled = settingsOverlay != null || collectionOverlay != null || drawerState.isOpen) {
        when {
            settingsOverlay != null -> settingsOverlay = if (settingsOverlay == SettingsDestination.HUB) null else SettingsDestination.HUB
            collectionOverlay != null -> collectionOverlay = null
            drawerState.isOpen -> drawerScope.launch { drawerState.close() }
        }
    }

    val hostView = androidx.compose.ui.platform.LocalView.current
    val keepAwake = showFullNowPlaying && ui.keepScreenOnNowPlaying
    DisposableEffect(keepAwake) {
        hostView.keepScreenOn = keepAwake
        onDispose { hostView.keepScreenOn = false }
    }

    val queueToast = remember { mutableStateOf<QueueToast?>(null) }
    val queueActions = remember(vm) {
        QueueActions(
            playNext = { s -> vm.actions.playNext(s); queueToast.value = QueueToast("Diputar berikutnya", s, KySymbol.NEXT) },
            enqueue = { s -> vm.actions.enqueue(s); queueToast.value = QueueToast("Ditambahkan ke antrean", s, KySymbol.QUEUE) },
        )
    }

    KyEqTheme(appearance.theme, art, ui) { CompositionLocalProvider(LocalQueueActions provides queueActions) {
        if (showPermissionOnboarding) {
            PermissionOnboardingScreen(
                onComplete = {
                    StartupPermissions.markOnboardingDone(context)
                    showPermissionOnboarding = false
                },
            )
            return@CompositionLocalProvider
        }
        val colors = MaterialTheme.colorScheme
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = colors.surface.copy(alpha = 0.94f),
                    drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
                    modifier = Modifier.widthIn(max = 310.dp),
                ) {
                    PlayerDrawerContent(
                        ui = ui,
                        songCount = library.songs.size,
                        totalSizeBytes = library.totalSizeBytes,
                        onSpotify = { drawerScope.launch { drawerState.close() }; settingsOverlay = null; collectionOverlay = null; showSpotify = true },
                        onScanLibrary = { drawerScope.launch { drawerState.close() }; showFoldersSheet = true },
                        onCollection = { dest -> drawerScope.launch { drawerState.close() }; settingsOverlay = null; collectionOverlay = dest },
                        onEqualizer = { drawerScope.launch { drawerState.close() }; showEqualizer = true },
                        onSettings = { drawerScope.launch { drawerState.close() }; collectionOverlay = null; settingsOverlay = SettingsDestination.HUB },
                    )
                }
            },
        ) {
            Box(Modifier.fillMaxSize().testTag("local-player")) {
                val backdropLayer = rememberGraphicsLayer()
                var rootOrigin by remember { mutableStateOf(Offset.Zero) }
                var rootHeightPx by remember { mutableIntStateOf(0) }
                val morphBounds = remember(player.current?.id) { MorphBoundsHolder() }
                val npDismissProgress = remember { mutableFloatStateOf(1f) }
                fun isSongsRowOnScreen(): Boolean {
                    val rect = morphBounds.songsArt
                    return !showSpotify &&
                        activeTab == PlayerTab.SONGS &&
                        rect != Rect.Zero &&
                        rect.bottom > 0f &&
                        rect.top < (rootHeightPx * 0.86f).coerceAtLeast(360f)
                }
                val bottomChromeHeight = (if (player.current != null) 88.dp else 0.dp) + 104.dp
                val overlaysCoveringHome = showFullNowPlaying || showSpotify || showEqualizer || showLyrics
                val animatedBackdropActive = ui.backgroundStyle == BackgroundStyle.MESH && ui.backgroundAnimation != BackgroundAnimation.NONE
                val needsMainBackdrop = Build.VERSION.SDK_INT >= 31 && (ui.liquidGlass || ui.miniGlass) && !overlaysCoveringHome && !animatedBackdropActive
                when {
                    settingsOverlay != null -> {
                        val dest = settingsOverlay!!
                        val needsSettingsBackdrop = Build.VERSION.SDK_INT >= 31 && (ui.liquidGlass || ui.miniGlass) && !animatedBackdropActive &&
                            (dest == SettingsDestination.BOTTOM_NAV || dest == SettingsDestination.MINI_PLAYER)
                        Box(
                            Modifier
                                .fillMaxSize()
                                .onGloballyPositioned {
                                    rootOrigin = it.positionInRoot()
                                    rootHeightPx = it.size.height
                                }
                                .drawWithContent {
                                    if (needsSettingsBackdrop) {
                                        backdropLayer.record { this@drawWithContent.drawContent() }
                                        drawLayer(backdropLayer)
                                    } else {
                                        drawContent()
                                    }
                                }
                        ) {
                            PlayerBackdrop(ui)
                        }
                        AnimatedContent(
                            targetState = dest,
                            transitionSpec = {
                                val forward = targetState != SettingsDestination.HUB
                                val dir = if (forward) 1 else -1
                                (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { w -> dir * w / 5 } +
                                    fadeIn(tween(220, delayMillis = 40))) togetherWith
                                    (slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { w -> -dir * w / 8 } +
                                        fadeOut(tween(160)))
                            },
                            label = "settings page",
                        ) { page ->
                        PlayerSettingsScreen(
                            destination = page,
                            appearance = appearance,
                            dsp = dsp,
                            outputLabel = outputLabel,
                            onTheme = vm::setTheme,
                            onUpdateUi = vm::updateUi,
                            onUpdateDspRealtime = vm::updateDspRealtime,
                            onUpdateDsp = vm::updateDsp,
                            onError = vm::reportError,
                            onNavigate = { settingsOverlay = it },
                            onBack = {
                                settingsOverlay = if (page == SettingsDestination.HUB) null else SettingsDestination.HUB
                            },
                            onOpenFolders = { showFoldersSheet = true },
                            backdropLayer = if (needsSettingsBackdrop) backdropLayer else null,
                            rootOrigin = rootOrigin,
                            currentSong = player.current,
                            currentArtwork = art,
                            hasPlaylists = stats.playlists.isNotEmpty(),
                        )
                        }
                    }
                    collectionOverlay != null -> {
                        PlayerBackdrop(ui)
                        CollectionOverlayScreen(
                            destination = collectionOverlay!!,
                            ui = ui,
                            library = library,
                            stats = stats,
                            onBack = { collectionOverlay = null },
                            onPlay = ::play,
                            onEnqueue = queueActions.enqueue,
                            onToggleFavorite = vm::toggleFavorite,
                            onCreatePlaylist = vm::createPlaylist,
                            onDeletePlaylist = vm::deletePlaylist,
                            onAddToPlaylist = vm::addToPlaylist,
                            onRemoveFromPlaylist = vm::removeFromPlaylist,
                        )
                    }
                    else -> {
                        val activeTabs = effectiveTabs
                        val pagerState = rememberPagerState(
                            initialPage = activeTabs.indexOf(activeTab).coerceAtLeast(0),
                            pageCount = { activeTabs.size },
                        )
                        val pagerScope = rememberCoroutineScope()
                        var isNavScrubbing by remember { mutableStateOf(false) }
                        var navScrubFraction by remember { mutableFloatStateOf(activeTabs.indexOf(activeTab).coerceAtLeast(0).toFloat()) }
                        var snapTargetPage by remember { mutableStateOf<Int?>(null) }
                        var programmaticPaging by remember { mutableStateOf(false) }

                        LaunchedEffect(pagerState.settledPage, activeTabs) {
                            activeTabs.getOrNull(pagerState.settledPage)?.let { activeTab = it }
                        }
                        LaunchedEffect(activeTabs) {
                            val idx = activeTabs.indexOf(activeTab).coerceAtLeast(0)
                            if (pagerState.currentPage != idx) pagerState.scrollToPage(idx)
                        }
                        LaunchedEffect(isNavScrubbing) {
                            if (isNavScrubbing) {
                                snapshotFlow { navScrubFraction }.collect { frac ->
                                    val clamped = frac.coerceIn(0f, (activeTabs.size - 1).coerceAtLeast(0).toFloat())
                                    val page = clamped.roundToInt().coerceIn(0, activeTabs.lastIndex)
                                    val offset = (clamped - page).coerceIn(-0.5f, 0.5f)
                                    pagerState.scrollToPage(page, offset)
                                }
                            } else {
                                val target = snapTargetPage ?: return@LaunchedEffect
                                snapTargetPage = null
                                programmaticPaging = true
                                try {
                                    pagerState.animateScrollToPage(
                                        target.coerceIn(0, activeTabs.lastIndex),
                                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                                    )
                                } finally {
                                    programmaticPaging = false
                                }
                            }
                        }
                        LaunchedEffect(pagerState.isScrollInProgress, isNavScrubbing) {
                            if (!isNavScrubbing && !pagerState.isScrollInProgress && abs(pagerState.currentPageOffsetFraction) > 0.002f) {
                                val nearest = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                    .roundToInt().coerceIn(0, activeTabs.lastIndex)
                                programmaticPaging = true
                                try {
                                    pagerState.animateScrollToPage(
                                        nearest,
                                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                                    )
                                } finally {
                                    programmaticPaging = false
                                }
                            }
                        }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .onGloballyPositioned {
                                    rootOrigin = it.positionInRoot()
                                    rootHeightPx = it.size.height
                                }
                                .drawWithContent {
                                    if (needsMainBackdrop) {
                                        backdropLayer.record { this@drawWithContent.drawContent() }
                                        drawLayer(backdropLayer)
                                    } else {
                                        drawContent()
                                    }
                                }
                        ) {
                            PlayerBackdrop(ui, active = !overlaysCoveringHome && !pagerState.isScrollInProgress && !isNavScrubbing)
                            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                                HorizontalPager(
                                    state = pagerState,
                                    beyondViewportPageCount = 1,
                                    key = { activeTabs[it] },
                                    modifier = Modifier.fillMaxSize(),
                                ) { page ->
                                    when (activeTabs[page]) {
                                        PlayerTab.HOME -> HomeTab(
                                            ui = ui,
                                            library = library,
                                            stats = stats,
                                            outputLabel = outputLabel,
                                            bottomPadding = bottomChromeHeight,
                                            onOpenDrawer = { drawerScope.launch { drawerState.open() } },
                                            onOpenEqualizer = { showEqualizer = true },
                                            onOpenFolders = { showFoldersSheet = true },
                                            onPlay = ::play,
                                            onShufflePlay = ::shufflePlay,
                                        )
                                        PlayerTab.SONGS -> SongsTab(
                                            ui = ui,
                                            library = library,
                                            favoriteIds = stats.favoriteIds,
                                            playlists = stats.playlists,
                                            bottomPadding = bottomChromeHeight,
                                            onOpenDrawer = { drawerScope.launch { drawerState.open() } },
                                            onOpenFolders = { showFoldersSheet = true },
                                            onImportFiles = { importIndividualAudioFiles.launch(arrayOf("audio/*")) },
                                            onRescan = vm::scan,
                                            onPlay = ::play,
                                            onShufflePlay = { shufflePlay(it) },
                                            onEnqueue = queueActions.enqueue,
                                            onToggleFavorite = vm::toggleFavorite,
                                            onAddToPlaylist = vm::addToPlaylist,
                                            onCreatePlaylist = vm::createPlaylist,
                                            currentSongId = player.current?.id,
                                            onUpdateUi = vm::updateUi,
                                            onActiveArtworkBounds = { morphBounds.songsArt = it },
                                            onActiveTextBounds = { morphBounds.songsTitle = it },
                                            isMorphingActiveSongProvider = {
                                                showFullNowPlaying && isSongsRowOnScreen() && npDismissProgress.floatValue in 0.005f..0.995f
                                            },
                                        )
                                        PlayerTab.ARTISTS -> CollectionBrowserTab(
                                            ui = ui,
                                            section = LibrarySection.ARTISTS,
                                            library = library,
                                            favoriteIds = stats.favoriteIds,
                                            playlists = stats.playlists,
                                            bottomPadding = bottomChromeHeight,
                                            onOpenDrawer = { drawerScope.launch { drawerState.open() } },
                                            onPlay = ::play,
                                            onShufflePlay = { shufflePlay(it) },
                                            onEnqueue = queueActions.enqueue,
                                            onToggleFavorite = vm::toggleFavorite,
                                            onAddToPlaylist = vm::addToPlaylist,
                                            onCreatePlaylist = vm::createPlaylist,
                                        )
                                        PlayerTab.ALBUMS -> CollectionBrowserTab(
                                            ui = ui,
                                            section = LibrarySection.ALBUMS,
                                            library = library,
                                            favoriteIds = stats.favoriteIds,
                                            playlists = stats.playlists,
                                            bottomPadding = bottomChromeHeight,
                                            onOpenDrawer = { drawerScope.launch { drawerState.open() } },
                                            onPlay = ::play,
                                            onShufflePlay = { shufflePlay(it) },
                                            onEnqueue = queueActions.enqueue,
                                            onToggleFavorite = vm::toggleFavorite,
                                            onAddToPlaylist = vm::addToPlaylist,
                                            onCreatePlaylist = vm::createPlaylist,
                                        )
                                        PlayerTab.FOLDERS -> FoldersTab(
                                            ui = ui,
                                            library = library,
                                            currentArtworkUri = player.current?.artworkUri,
                                            favoriteIds = stats.favoriteIds,
                                            playlists = stats.playlists,
                                            bottomPadding = bottomChromeHeight,
                                            onOpenFolders = { showFoldersSheet = true },
                                            onImportFiles = { importIndividualAudioFiles.launch(arrayOf("audio/*")) },
                                            onPlay = ::play,
                                            onShufflePlay = { shufflePlay(it) },
                                            onEnqueue = queueActions.enqueue,
                                            onToggleFavorite = vm::toggleFavorite,
                                            onAddToPlaylist = vm::addToPlaylist,
                                            onCreatePlaylist = vm::createPlaylist,
                                        )
                                        PlayerTab.COLLECTION -> CollectionTab(
                                            ui = ui,
                                            library = library,
                                            stats = stats,
                                            bottomPadding = bottomChromeHeight,
                                            onOpenDrawer = { drawerScope.launch { drawerState.open() } },
                                            onPlay = ::play,
                                            onShufflePlay = { shufflePlay(it) },
                                            onEnqueue = queueActions.enqueue,
                                            onToggleFavorite = vm::toggleFavorite,
                                            onCreatePlaylist = vm::createPlaylistAndOpen,
                                            onRenamePlaylist = vm::renamePlaylist,
                                            onSetPlaylistCover = vm::setPlaylistCover,
                                            onDeletePlaylist = vm::deletePlaylist,
                                            onAddToPlaylist = vm::addToPlaylist,
                                            onRemoveFromPlaylist = vm::removeFromPlaylist,
                                        )
                                    }
                                }
                            }
                        }

                        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                            (error ?: player.error)?.let { err ->
                                Surface(
                                    Modifier.align(Alignment.TopCenter).padding(top = 60.dp, start = 16.dp, end = 16.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    color = colors.errorContainer,
                                ) {
                                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(err, style = MaterialTheme.typography.bodySmall, color = colors.onErrorContainer, modifier = Modifier.weight(1f))
                                        TextButton({ vm.dismissError() }) { Text("Tutup") }
                                    }
                                }
                            }

                            Column(
                                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                val companionSong = companionState.snapshot.current
                                AnimatedVisibility(
                                    visible = companionState.active &&
                                        companionState.snapshot.playing &&
                                        !localPlayer.playing &&
                                        !showSpotify &&
                                        !showFullNowPlaying &&
                                        companionSong != null,
                                    enter = fadeIn() + slideInVertically { it / 2 },
                                    exit = fadeOut() + slideOutVertically { it / 2 },
                                ) {
                                    if (companionSong != null) {
                                        Surface(
                                            onClick = { showSpotify = true },
                                            shape = RoundedCornerShape(18.dp),
                                            color = Color(0xFF102016).copy(alpha = 0.94f),
                                            border = BorderStroke(1.dp, Color(0xFF1ED760).copy(alpha = 0.42f)),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Surface(
                                                    modifier = Modifier.size(36.dp),
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = Color(0xFF1ED760).copy(alpha = 0.16f),
                                                ) {
                                                    val bmp = companionState.artwork
                                                    if (bmp != null && !bmp.isRecycled) {
                                                        Image(
                                                            bitmap = bmp.asImageBitmap(),
                                                            contentDescription = companionSong.displayTitle,
                                                            modifier = Modifier.fillMaxSize(),
                                                            contentScale = ContentScale.Crop,
                                                        )
                                                    } else {
                                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                            KyIcon(KySymbol.SPOTIFY, Modifier.size(18.dp), Color(0xFF1ED760))
                                                        }
                                                    }
                                                }
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        companionSong.displayTitle,
                                                        color = Color(0xFFF3F6F4),
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        "${companionState.sourceAppName ?: "Spotify"} · Tap untuk Seekbar & EQ",
                                                        color = Color(0xFF1ED760),
                                                        fontSize = 11.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { mediaCompanion.togglePlayPause() },
                                                    modifier = Modifier.size(34.dp),
                                                ) {
                                                    KyIcon(
                                                        if (companionState.snapshot.playing) KySymbol.PAUSE else KySymbol.PLAY,
                                                        Modifier.size(18.dp),
                                                        Color(0xFFF3F6F4),
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { mediaCompanion.next() },
                                                    modifier = Modifier.size(34.dp),
                                                ) {
                                                    KyIcon(KySymbol.NEXT, Modifier.size(18.dp), Color(0xFFF3F6F4))
                                                }
                                            }
                                        }
                                    }
                                }
                                AnimatedVisibility(
                                    visible = player.current != null,
                                    enter = fadeIn() + slideInVertically { it / 2 },
                                    exit = fadeOut() + slideOutVertically { it / 2 },
                                ) {
                                    // Card-collapse mode: the Now Playing card *becomes* the Mini-Player, so hide the real one
                                    // (kept laid out so miniBarRect / miniArtRect stay accurate) to avoid a doubled bar.
                                    // Lyrics always collapses onto the Mini-Player, so keep it hidden while Lyrics is up.
                                    val hideRealMini = (showLyrics && player.current != null) || (showFullNowPlaying && !isSongsRowOnScreen())
                                    FloatingMiniPlayer(
                                        ui = ui,
                                        player = player,
                                        artwork = art,
                                        onExpand = { showFullNowPlaying = true },
                                        onCommand = ::routeCommand,
                                        modifier = Modifier.graphicsLayer { alpha = if (hideRealMini) 0f else 1f },
                                        onArtworkBounds = { morphBounds.miniArt = it },
                                        onTextBounds = { morphBounds.miniTitle = it },
                                        onBarBounds = { morphBounds.miniBar = it },
                                        backdropLayer = if (needsMainBackdrop) backdropLayer else null,
                                        rootOrigin = rootOrigin,
                                    )
                                }
                                FloatingBottomNavBar(
                                    ui = ui,
                                    activeTab = activeTab,
                                    tabs = activeTabs,
                                    onSelect = { tab ->
                                        activeTab = tab
                                        val idx = activeTabs.indexOf(tab)
                                        if (idx >= 0) {
                                            isNavScrubbing = false
                                            snapTargetPage = null
                                            pagerScope.launch {
                                                programmaticPaging = true
                                                try {
                                                    pagerState.animateScrollToPage(
                                                        idx,
                                                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                                                    )
                                                } finally {
                                                    programmaticPaging = false
                                                }
                                            }
                                        }
                                    },
                                    pagerFractionProvider = {
                                        (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                            .coerceIn(0f, (activeTabs.size - 1).coerceAtLeast(0).toFloat())
                                    },
                                    isPagerScrollingProvider = {
                                        pagerState.isScrollInProgress && !programmaticPaging && !isNavScrubbing
                                    },
                                    onScrubStart = { frac ->
                                        navScrubFraction = frac
                                        snapTargetPage = null
                                        isNavScrubbing = true
                                    },
                                    onScrubMove = { frac ->
                                        navScrubFraction = frac
                                    },
                                    onScrubEnd = { targetIdx ->
                                        activeTabs.getOrNull(targetIdx)?.let { activeTab = it }
                                        snapTargetPage = targetIdx
                                        isNavScrubbing = false
                                    },
                                    backdropLayer = if (needsMainBackdrop) backdropLayer else null,
                                    rootOrigin = rootOrigin,
                                )
                            }
                        }
                    }
                }

                if (showSpotify) {
                    val eqSession by dev.kyeq.poc.KyEqGraph.externalEq.attachedSession.collectAsStateWithLifecycle()
                    SpotifyModeScreen(
                        ui = ui,
                        companion = companionState,
                        eqMode = eqMode,
                        eqSession = eqSession,
                        dsp = dsp,
                        onRequestNotificationAccess = {
                            KyEqMediaNotificationService.openNotificationAccessSettings(context)
                        },
                        onRefresh = mediaCompanion::refresh,
                        onSelectSession = mediaCompanion::selectSession,
                        onTogglePlay = mediaCompanion::togglePlayPause,
                        onNext = mediaCompanion::next,
                        onPrevious = mediaCompanion::previous,
                        onSeek = mediaCompanion::seekTo,
                        onExternalEqChange = { v -> vm.updateDsp { it.copy(externalEq = v) } },
                        onOpenEqualizer = { showEqualizer = true },
                        onClose = { showSpotify = false },
                    )
                }

                if (showFullNowPlaying && player.current != null) {
                    val rowOnScreen = isSongsRowOnScreen()
                    val targetLibraryArtRect = if (rowOnScreen) morphBounds.songsArt else morphBounds.miniArt
                    val targetLibraryTitleRect = if (rowOnScreen && morphBounds.songsTitle != Rect.Zero) morphBounds.songsTitle else morphBounds.miniTitle
                    // Hidden (not removed) once Lyrics covers the screen, so Lyrics' collapse reveals the library.
                    val npHidden = showLyrics && lyricsCovering
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (npHidden) 0f else 1f }) {
                    FullNowPlayingOverlay(
                        ui = ui,
                        player = player,
                        artwork = art,
                        isFavorite = player.current?.id in stats.favoriteIds,
                        onDismiss = { showQueueSheet = false; showFullNowPlaying = false; npDismissProgress.floatValue = 1f },
                        onCommand = ::routeCommand,
                        onSeek = ::routeSeek,
                        onShuffle = ::routeShuffle,
                        onRepeat = ::routeRepeat,
                        onToggleFavorite = { player.current?.id?.let(vm::toggleFavorite) },
                        onOpenLyrics = { showLyrics = true; vm.loadLyricsForCurrent() },
                        onOpenQueue = { showQueueSheet = true },
                        onOpenEqualizer = { showEqualizer = true },
                        onImportLyrics = { lrcPicker.launch(arrayOf("*/*")) },
                        onRefetchLyrics = { showLyrics = true; vm.refetchLyrics() },
                        showQueue = showQueueSheet,
                        onQueueVisibleChange = { showQueueSheet = it },
                        onPlayQueueIndex = vm.actions::playQueueIndex,
                        onRemoveQueueIndex = vm.actions::remove,
                        libraryArtRect = targetLibraryArtRect,
                        libraryTitleRect = targetLibraryTitleRect,
                        useCardCollapse = !rowOnScreen,
                        miniBarRect = morphBounds.miniBar,
                        dismissProgressHolder = npDismissProgress,
                    )
                    }
                }

                if (showLyrics && player.current != null) {
                    // Closing Lyrics collapses it into the Mini-Player exactly like Now Playing does.
                    MiniCollapseHost(
                        player = player,
                        artwork = art,
                        miniBarRect = morphBounds.miniBar,
                        miniArtRect = morphBounds.miniArt,
                        miniTitleRect = morphBounds.miniTitle,
                        pageBackground = Color(0xFF100C0A),
                        pageTextColor = Color.White,
                        onClosed = {
                            showLyrics = false
                            lyricsCovering = false
                            showQueueSheet = false
                            showFullNowPlaying = false
                        },
                        onCoveringChange = { lyricsCovering = it },
                        miniCornerDp = if (ui.miniGlass) 28 else ui.miniCornerDp,
                    ) {
                        LyricsOverlay(
                            ui = ui,
                            player = player,
                            artwork = art,
                            lyrics = lyrics,
                            onDismiss = requestClose,
                            onSeek = ::routeSeek,
                            onAdjustOffset = vm::adjustLyricsOffset,
                            onResetOffset = vm::resetLyricsOffset,
                            onRefetchOnline = vm::refetchLyrics,
                            onImportLrc = { lrcPicker.launch(arrayOf("*/*")) },
                            onClearLyrics = vm::clearLyrics,
                            headerDragModifier = dragHandle,
                            headerArtModifier = sharedArt,
                            headerTextModifier = sharedText,
                        )
                    }
                }

                if (showEqualizer) {
                    // Opened from Now Playing: its own page on top, Now Playing stays underneath (no jump to Settings).
                    StandaloneEqualizerPage(
                        ui = ui,
                        dsp = dsp,
                        outputLabel = outputLabel,
                        onUpdateDspRealtime = vm::updateDspRealtime,
                        onUpdateDsp = vm::updateDsp,
                        onError = vm::reportError,
                        onClose = { showEqualizer = false },
                    )
                }

                QueueToastHost(
                    toast = queueToast.value,
                    bottomPadding = if (showFullNowPlaying || showLyrics) 120.dp else bottomChromeHeight + 8.dp,
                )
            }
        }

        if (showFoldersSheet) {
            MusicFoldersSheet(
                state = library,
                actionError = error,
                onDismiss = { showFoldersSheet = false },
                onFolderSelected = { uri -> vm.dismissError(); vm.addFolder(uri) },
                onRescan = vm::rescanFolder,
                onRemove = vm::removeFolder,
                onSubfolders = vm::scanSubfolders,
            )
        }
    } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayerDrawerContent(
    ui: UiPreferences,
    songCount: Int,
    totalSizeBytes: Long,
    onSpotify: () -> Unit,
    onScanLibrary: () -> Unit,
    onCollection: (CollectionDestination) -> Unit,
    onEqualizer: () -> Unit,
    onSettings: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlassCard(ui, shape = RoundedCornerShape(24.dp)) {
            Row(
                // Long press = shortcut into Mode Spotify (replaces the old USB probe entry).
                Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = onSpotify).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(colors.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center) {
                    KyIcon(KySymbol.MUSIC, Modifier.size(26.dp), colors.primary)
                }
                Column {
                    Text("kyEQ", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("$songCount lagu", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    Text(formatStorageSize(totalSizeBytes), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DrawerPillRow(ui, KySymbol.REFRESH, "Pindai Pustaka", onScanLibrary)
            DrawerPillRow(ui, KySymbol.PLAYLIST, "Playlist") { onCollection(CollectionDestination.PLAYLISTS) }
            DrawerPillRow(ui, KySymbol.HEART_FILLED, "Favorit") { onCollection(CollectionDestination.FAVORITES) }
            DrawerPillRow(ui, KySymbol.HISTORY, "Riwayat") { onCollection(CollectionDestination.HISTORY) }
            DrawerPillRow(ui, KySymbol.STATS, "Statistik Putar") { onCollection(CollectionDestination.STATS) }
            DrawerPillRow(ui, KySymbol.EQ, "Equalizer", onEqualizer)
            DrawerPillRow(ui, KySymbol.SPOTIFY, "Mode Spotify", onSpotify)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassCard(ui, shape = RoundedCornerShape(24.dp), modifier = Modifier.weight(1f), onClick = onEqualizer) {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Text("Equalizer", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
            GlassCard(ui, shape = RoundedCornerShape(24.dp), modifier = Modifier.weight(1f), onClick = onSettings) {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Text("Pengaturan", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Text("© kyEQ Player", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun DrawerPillRow(ui: UiPreferences, icon: KySymbol, label: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    GlassCard(ui, shape = RoundedCornerShape(20.dp), onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(colors.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center) {
                KyIcon(icon, Modifier.size(18.dp), colors.primary)
            }
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            KyIcon(KySymbol.CHEVRON, Modifier.size(16.dp), colors.onSurfaceVariant)
        }
    }
}

@Composable
fun FloatingBottomNavBar(
    ui: UiPreferences,
    activeTab: PlayerTab,
    onSelect: (PlayerTab) -> Unit,
    modifier: Modifier = Modifier,
    tabs: List<PlayerTab> = ui.activeTabs,
    pagerFractionProvider: (() -> Float)? = null,
    isPagerScrollingProvider: (() -> Boolean)? = null,
    onScrubStart: ((Float) -> Unit)? = null,
    onScrubMove: ((Float) -> Unit)? = null,
    onScrubEnd: ((Int) -> Unit)? = null,
    backdropLayer: GraphicsLayer? = null,
    rootOrigin: Offset = Offset.Zero,
) {
    if (tabs.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(ui.navCornerDp.dp)
    val pillShape = RoundedCornerShape((ui.navCornerDp - 6).coerceAtLeast(14).dp)
    val widthFraction = (ui.navWidthPercent.coerceIn(75, 100) / 100f)
    val glassAlpha = (ui.navGlassOpacity.coerceIn(25, 85) / 100f)
    val refraction = (ui.navGlassRefraction.coerceIn(0, 100) / 100f)

    val selectedIndex = tabs.indexOf(activeTab).coerceAtLeast(0)
    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    var barOrigin by remember { mutableStateOf(Offset.Zero) }
    var iconsOrigin by remember { mutableStateOf(Offset.Zero) }
    val navIconsLayer = rememberGraphicsLayer()
    val shaderHolder = remember { if (Build.VERSION.SDK_INT >= 33) LiquidGlassShaderHolder() else null }

    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember(tabs) { mutableFloatStateOf(selectedIndex.toFloat()) }

    val pagerScrolling by remember(isPagerScrollingProvider) {
        derivedStateOf { isPagerScrollingProvider?.invoke() == true }
    }
    val showLoupeTarget = if (dragging) 1f else if (ui.liquidGlass && pagerScrolling) 0.96f else 0f

    val smoothPillFraction by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "glass-lens-rest",
    )
    val loupeProgress by animateFloatAsState(
        targetValue = showLoupeTarget,
        animationSpec = tween(durationMillis = if (showLoupeTarget > 0.5f) 150 else 180, easing = FastOutSlowInEasing),
        label = "glass-loupe-progress",
    )

    val frostedAvailable = ui.liquidGlass && backdropLayer != null && Build.VERSION.SDK_INT >= 31
    val barColor = if (frostedAvailable) Color.Transparent
    else colors.surface.copy(alpha = if (ui.liquidGlass) glassAlpha else 0.94f)

    val border = when {
        ui.navBorder -> BorderStroke(1.dp, colors.primary.copy(alpha = 0.50f))
        ui.liquidGlass -> BorderStroke(
            1.dp,
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.30f + 0.24f * refraction),
                    Color.White.copy(alpha = 0.10f),
                )
            ),
        )
        else -> BorderStroke(1.dp, colors.onSurface.copy(alpha = 0.08f))
    }

    fun tabSymbol(tab: PlayerTab): KySymbol = when (tab) {
        PlayerTab.HOME -> KySymbol.HOME
        PlayerTab.SONGS -> KySymbol.MUSIC
        PlayerTab.ARTISTS -> KySymbol.ARTIST
        PlayerTab.ALBUMS -> KySymbol.ALBUM
        PlayerTab.FOLDERS -> KySymbol.FOLDER
        PlayerTab.COLLECTION -> KySymbol.PLAYLIST
    }

    Box(
        modifier = modifier.fillMaxWidth(widthFraction).testTag("bottom-nav"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    barOrigin = coords.positionInRoot()
                    barSize = coords.size
                },
            shape = shape,
            color = barColor,
            border = border,
            tonalElevation = 0.dp,
        ) {
            Box(Modifier.fillMaxWidth()) {
                if (frostedAvailable) {
                    val blurEffect = remember(density.density) {
                        if (Build.VERSION.SDK_INT >= 31) createFrostedBlurEffect(30f * density.density * 0.5f)
                        else null
                    }
                    Box(
                        Modifier
                            .matchParentSize()
                            .graphicsLayer { if (blurEffect != null) renderEffect = blurEffect }
                            .drawBehind {
                                translate(-(barOrigin.x - rootOrigin.x), -(barOrigin.y - rootOrigin.y)) {
                                    drawLayer(backdropLayer!!)
                                }
                            }
                    )
                    Box(
                        Modifier.matchParentSize()
                            .background(colors.surface.copy(alpha = (glassAlpha * 0.64f).coerceIn(0.16f, 0.64f)))
                    )
                }

                if (ui.liquidGlass) {
                    Box(
                        Modifier.matchParentSize().background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.16f * refraction),
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.06f * refraction),
                                )
                            )
                        )
                    )
                }

                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .onSizeChanged { rowSize = it }
                        .pointerInput(tabs) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val count = tabs.size.coerceAtLeast(1)
                                val tabW = (rowSize.width.toFloat() / count).coerceAtLeast(1f)
                                fun frac(x: Float) = ((x / tabW) - 0.5f).coerceIn(0f, (count - 1).toFloat())
                                val downTime = System.currentTimeMillis()
                                var captured = false
                                var abortedVertical = false
                                dragFraction = frac(down.position.x)
                                var lastHapticIdx = dragFraction.roundToInt().coerceIn(0, count - 1)
                                try {
                                    while (true) {
                                        val event = if (!captured) {
                                            withTimeoutOrNull(180L) { awaitPointerEvent() }
                                        } else {
                                            awaitPointerEvent()
                                        }
                                        if (event == null) {
                                            captured = true
                                            dragging = true
                                            onScrubStart?.invoke(dragFraction)
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            continue
                                        }
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                        if (change == null || !change.pressed) break
                                        val dx = change.position.x - down.position.x
                                        val dy = change.position.y - down.position.y
                                        val heldMs = System.currentTimeMillis() - downTime
                                        if (!captured) {
                                            if (abs(dy) > 20f && abs(dy) > abs(dx) * 1.3f && heldMs < 150L) {
                                                abortedVertical = true
                                                break
                                            }
                                            if (abs(dx) > 10f || heldMs >= 180L) {
                                                captured = true
                                                dragging = true
                                                onScrubStart?.invoke(dragFraction)
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                        if (captured) {
                                            val nextFrac = frac(change.position.x)
                                            dragFraction = nextFrac
                                            onScrubMove?.invoke(nextFrac)
                                            val idx = nextFrac.roundToInt().coerceIn(0, count - 1)
                                            if (idx != lastHapticIdx) {
                                                lastHapticIdx = idx
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            change.consume()
                                        }
                                    }
                                    val targetIdx = dragFraction.roundToInt().coerceIn(0, count - 1)
                                    if (!abortedVertical && !captured) {
                                        onSelect(tabs[targetIdx])
                                    }
                                } finally {
                                    val finalIdx = dragFraction.roundToInt().coerceIn(0, count - 1)
                                    dragging = false
                                    if (captured) {
                                        if (onScrubEnd != null) onScrubEnd(finalIdx)
                                        else onSelect(tabs[finalIdx])
                                    }
                                }
                            }
                        },
                ) {
                    val pillAlpha = (1f - loupeProgress).coerceIn(0f, 1f)
                    if (ui.showTabPill && pillAlpha > 0.01f && rowSize.width > 0 && rowSize.height > 0) {
                        val tabWidthPx = rowSize.width.toFloat() / tabs.size
                        val pillWidthDp = with(density) { (tabWidthPx * 0.94f).toDp() }
                        val pillHeightDp = with(density) { rowSize.height.toDp() }
                        val pillBrush = if (ui.liquidGlass) {
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = (0.18f + 0.14f * refraction) * pillAlpha),
                                    colors.primary.copy(alpha = 0.22f * pillAlpha),
                                    Color.White.copy(alpha = 0.06f * pillAlpha),
                                )
                            )
                        } else {
                            Brush.verticalGradient(
                                listOf(colors.primary.copy(alpha = 0.22f * pillAlpha), colors.primary.copy(alpha = 0.18f * pillAlpha))
                            )
                        }
                        Box(
                            Modifier
                                .width(pillWidthDp)
                                .height(pillHeightDp)
                                .graphicsLayer {
                                    val activePillPos = when {
                                        dragging -> dragFraction
                                        pagerFractionProvider != null && (pagerScrolling || abs(pagerFractionProvider() - selectedIndex.toFloat()) > 0.001f) ->
                                            pagerFractionProvider()
                                        else -> smoothPillFraction
                                    }
                                    translationX = activePillPos * tabWidthPx + tabWidthPx * 0.03f
                                }
                                .clip(pillShape)
                                .background(pillBrush)
                                .then(
                                    if (ui.liquidGlass) Modifier.border(
                                        1.dp,
                                        Color.White.copy(alpha = (0.28f * refraction) * pillAlpha),
                                        pillShape,
                                    ) else Modifier
                                )
                        )
                    }

                    Row(
                        Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { iconsOrigin = it.positionInRoot() }
                            .drawWithContent {
                                if (loupeProgress > 0.01f && Build.VERSION.SDK_INT >= 33) {
                                    navIconsLayer.record { this@drawWithContent.drawContent() }
                                    drawLayer(navIconsLayer)
                                } else {
                                    drawContent()
                                }
                            },
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val focusedIdx = if (dragging) dragFraction.roundToInt().coerceIn(0, tabs.lastIndex) else selectedIndex
                        tabs.forEachIndexed { index, tab ->
                            val selected = index == focusedIdx
                            val scale by animateFloatAsState(
                                targetValue = if (selected) 1.04f else 1f,
                                animationSpec = tween(160, easing = FastOutSlowInEasing),
                                label = tab.name,
                            )
                            val contentColor by animateColorAsState(
                                if (selected) colors.primary else colors.onSurfaceVariant,
                                tween(140),
                                label = "Tab content",
                            )
                            Box(
                                Modifier
                                    .weight(1f)
                                    .graphicsLayer { scaleX = scale; scaleY = scale }
                                    .clip(pillShape)
                                    .padding(vertical = if (ui.showNavLabels) 10.dp else 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    KyIcon(tabSymbol(tab), Modifier.size(20.dp), contentColor)
                                    if (ui.showNavLabels) {
                                        Text(
                                            tab.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = contentColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Unclipped Big Optical Liquid Glass Loupe Overlay (Zero-Recompile AGSL on API 33+, Canvas fallback API 29-32)
        if (loupeProgress > 0.01f && rowSize.width > 0 && barSize.height > 0) {
            val tabWidthPx = rowSize.width.toFloat() / tabs.size
            val padPx = with(density) { 8.dp.toPx() }
            // Lens is only 5% larger than the resting tab pill (pill = 94% of a tab wide, full row tall),
            // so it reads as the pill swelling under the finger rather than a separate oversized bubble.
            val lensGrow = 1.05f
            val loupeW = with(density) { (tabWidthPx * 0.94f * lensGrow).toDp() }
            val loupeH = with(density) { (rowSize.height * lensGrow).toDp() }
            val loupeWPx = with(density) { loupeW.toPx() }
            val loupeHPx = with(density) { loupeH.toPx() }
            val currentLensFraction = if (dragging) {
                dragFraction
            } else {
                (pagerFractionProvider?.invoke() ?: selectedIndex.toFloat()).coerceIn(0f, (tabs.size - 1).toFloat())
            }
            val centerX = padPx + (currentLensFraction + 0.5f) * tabWidthPx
            val xOffset = (centerX - loupeWPx / 2f).roundToInt()
            val popScale = 0.86f + 0.14f * loupeProgress

            val glassEffect = if (Build.VERSION.SDK_INT >= 33 && shaderHolder != null && loupeWPx > 8f && loupeHPx > 8f) {
                shaderHolder.renderEffect(
                    widthPx = loupeWPx,
                    heightPx = loupeHPx,
                    cornerRadiusPx = loupeHPx / 2f,
                    zoom = 1.15f + 0.08f * loupeProgress,
                    refractionPx = (18f + 22f * refraction) * density.density * 0.5f,
                    dispersionPx = (6f + 12f * refraction) * density.density * 0.5f,
                    tint = colors.surface,
                    tintAlpha = 0.08f,
                )
            } else null

            Box(Modifier.matchParentSize()) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(x = xOffset, y = 0) }
                        .requiredSize(loupeW, loupeH)
                        .graphicsLayer {
                            scaleX = popScale
                            scaleY = popScale
                            alpha = loupeProgress.coerceIn(0f, 1f)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                Canvas(Modifier.fillMaxSize()) {
                    val corner = CornerRadius(size.height / 2f, size.height / 2f)
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.24f),
                        topLeft = Offset(0f, 4.dp.toPx()),
                        size = size,
                        cornerRadius = corner,
                    )
                }

                if (glassEffect != null) {
                    val loupeRootX = barOrigin.x + xOffset
                    val loupeRootY = barOrigin.y + (barSize.height - loupeHPx) / 2f
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { renderEffect = glassEffect }
                            .drawBehind {
                                if (backdropLayer != null) {
                                    translate(-(loupeRootX - rootOrigin.x), -(loupeRootY - rootOrigin.y)) {
                                        drawLayer(backdropLayer)
                                    }
                                } else {
                                    drawRect(colors.background)
                                }
                                drawRect(colors.surface.copy(alpha = 0.22f))
                                translate(-(loupeRootX - iconsOrigin.x), -(loupeRootY - iconsOrigin.y)) {
                                    drawLayer(navIconsLayer)
                                }
                            }
                    )
                } else {
                    val hoveredTab = tabs[currentLensFraction.roundToInt().coerceIn(0, tabs.lastIndex)]
                    Canvas(Modifier.fillMaxSize()) {
                        val corner = CornerRadius(size.height / 2f, size.height / 2f)
                        drawRoundRect(
                            brush = Brush.radialGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.28f),
                                    colors.surface.copy(alpha = 0.48f),
                                    colors.primary.copy(alpha = 0.22f),
                                )
                            ),
                            cornerRadius = corner,
                        )
                        drawRoundRect(
                            brush = Brush.sweepGradient(
                                listOf(
                                    Color(0xFFFF6B9D),
                                    Color(0xFFFFD166),
                                    Color(0xFF7BE8FF),
                                    Color(0xFFA78BFA),
                                    Color(0xFFFF6B9D),
                                )
                            ),
                            cornerRadius = corner,
                            alpha = 0.55f * refraction,
                            style = Stroke(2.4.dp.toPx()),
                        )
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.72f),
                            cornerRadius = corner,
                            style = Stroke(1.4.dp.toPx()),
                        )
                    }
                    Column(
                        Modifier.graphicsLayer { scaleX = 1.08f; scaleY = 1.08f },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        KyIcon(tabSymbol(hoveredTab), Modifier.size(22.dp), colors.primary)
                        if (ui.showNavLabels) {
                            Text(hoveredTab.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
                        }
                        }
                    }
                }
            }
        }
    }
}
