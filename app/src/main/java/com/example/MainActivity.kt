package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ai.configureAppCheck
import com.example.audio.AudiobookAppContainer
import com.example.data.BookEntity
import com.example.data.StudioSettings
import com.example.firebase.CloudSyncRepository
import com.example.firebase.authStateFlow
import com.example.firebase.signOutFromGoogle
import com.example.ui.MainViewModel
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.ThemePickerBottomSheet
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BookDetailScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.screens.VoicesScreen
import com.example.ui.theme.AppThemePalette
import com.example.ui.theme.FolioVoiceTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import java.io.File

private object Routes {
    const val LIBRARY = "library"
    const val STUDIO = "studio"
    const val VOICES = "voices"
    const val BOOK_DETAIL = "book_detail/{bookId}"
    const val PLAYER = "player/{bookId}"

    fun bookDetail(bookId: Long) = "book_detail/$bookId"
    fun player(bookId: Long) = "player/$bookId"
}

private data class TopLevelTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)

        // Optimized edge-to-edge + display cutout handling for flagship punch-hole AMOLED screens
        // (Samsung Galaxy S26 Ultra & OnePlus 12)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        enableEdgeToEdge()

        setContent {
            val preferences = remember { AudiobookAppContainer.getInstance(this@MainActivity).preferences }
            val settings by preferences.settingsFlow.collectAsStateWithLifecycle(
                initialValue = StudioSettings()
            )
            val currentUser by remember { Firebase.auth.authStateFlow() }
                .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

            LaunchedEffect(settings.darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (settings.darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (settings.darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
            }

            val activePalette = remember(settings.themePaletteId) {
                AppThemePalette.fromId(settings.themePaletteId)
            }
            FolioVoiceTheme(
                darkTheme = settings.darkTheme,
                palette = activePalette
            ) {
                val signedInUser = currentUser
                if (signedInUser == null) {
                    AuthScreen(
                        onAuthSuccess = { /* authStateFlow updates currentUser reactively */ }
                    )
                } else {
                    key(signedInUser.uid) {
                        val viewModel: MainViewModel = viewModel(
                            key = signedInUser.uid,
                            factory = viewModelFactory {
                                initializer {
                                    val app = checkNotNull(
                                        this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]
                                    )
                                    val db = FirebaseFirestore.getInstance(
                                        app.getString(R.string.firestore_database_id)
                                    )
                                    val displayName = signedInUser.displayName?.takeIf { it.isNotBlank() }
                                        ?: signedInUser.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                                        ?: "Sonos PDF Reader"
                                    MainViewModel(
                                        appContext = app.applicationContext,
                                        cloudRepository = CloudSyncRepository(db),
                                        currentUserId = signedInUser.uid,
                                        currentUserName = displayName,
                                        currentUserEmail = signedInUser.email
                                    )
                                }
                            }
                        )
                        FolioVoiceApp(viewModel = viewModel)
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        com.example.audio.AudiobookAppContainer.getInstance(this)
            .audioEngine
            .flushPlaybackProgress()
    }
}

@Composable
private fun FolioVoiceApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val appScope = rememberCoroutineScope()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val books by viewModel.books.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val cloudBooksState by viewModel.cloudBooksState.collectAsStateWithLifecycle()
    val cloudBookmarksState by viewModel.cloudBookmarksState.collectAsStateWithLifecycle()
    val cloudLessonBriefsState by viewModel.cloudLessonBriefsState.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val synthesisState by viewModel.synthesisState.collectAsStateWithLifecycle()
    val ttsStatus by viewModel.ttsStatus.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val lessonBriefState by viewModel.lessonBriefState.collectAsStateWithLifecycle()
    val studyQaState by viewModel.studyQaState.collectAsStateWithLifecycle()
    val aiCleanChapterState by viewModel.aiCleanChapterState.collectAsStateWithLifecycle()
    val activePalette = remember(settings.themePaletteId) {
        AppThemePalette.fromId(settings.themePaletteId)
    }
    var showThemePickerSheet by remember { mutableStateOf(false) }

    // Request POST_NOTIFICATIONS once on Android 13+ so lock-screen media controls appear reliably
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Playback works either way; granted enables lock-screen MediaStyle notification */ }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // SAF Document Picker for PDF, EPUB, and MOBI (zero storage permissions required)
    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importDocument(uri)
        }
    }

    // SAF WAV Export Picker
    var pendingExportBook by remember { mutableStateOf<BookEntity?>(null) }
    val exportWavLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/wav")
    ) { uri ->
        val book = pendingExportBook
        if (uri != null && book != null) {
            viewModel.exportAudiobookToUri(book.id, uri)
        }
        pendingExportBook = null
    }

    fun launchDocumentPicker() {
        openDocumentLauncher.launch(
            arrayOf(
                "application/pdf",
                "application/epub+zip",
                "application/x-mobipocket-ebook",
                "application/octet-stream",
                "*/*"
            )
        )
    }

    fun exportBookAudio(book: BookEntity) {
        pendingExportBook = book
        val safeName = book.title
            .replace(Regex("[^a-zA-Z0-9._ -]"), "")
            .trim()
            .take(40)
            .ifBlank { "Sonos_PDF_Audiobook" }
        exportWavLauncher.launch("$safeName.wav")
    }

    fun shareBookAudio(book: BookEntity) {
        val path = book.combinedAudioPath
        if (path.isNullOrBlank() || !File(path).exists()) {
            viewModel.showSnackbar("Build the audiobook first before sharing.")
            return
        }
        runCatching {
            val file = File(path)
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "audio/wav"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_SUBJECT, book.title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share Audiobook"))
        }.onFailure {
            viewModel.showSnackbar("Could not share audio file: ${it.message}")
        }
    }

    // Surface snackbar messages from import, synthesis, or playback
    LaunchedEffect(importState.snackbarMessage) {
        importState.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }
    LaunchedEffect(synthesisState.lastError, synthesisState.completedBookId) {
        synthesisState.lastError?.let { err ->
            snackbarHostState.showSnackbar(err)
            viewModel.clearSynthesisMessage()
        }
        if (synthesisState.completedBookId != null) {
            snackbarHostState.showSnackbar("Audiobook WAV ready to play or export!")
            viewModel.clearSynthesisMessage()
        }
    }
    LaunchedEffect(playbackState.errorMessage) {
        playbackState.errorMessage?.let { err ->
            snackbarHostState.showSnackbar(err)
            viewModel.clearPlaybackError()
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val topLevelTabs = remember {
        listOf(
            TopLevelTab(Routes.LIBRARY, R.string.nav_library, Icons.AutoMirrored.Filled.LibraryBooks, Icons.AutoMirrored.Outlined.LibraryBooks),
            TopLevelTab(Routes.STUDIO, R.string.nav_studio, Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq),
            TopLevelTab(Routes.VOICES, R.string.nav_voices, Icons.Filled.RecordVoiceOver, Icons.Outlined.RecordVoiceOver)
        )
    }
    val isTopLevel = currentRoute in topLevelTabs.map { it.route }
    val showMiniPlayer = isTopLevel && playbackState.activeBookId != null

    fun navigateTopLevel(route: String) {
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

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavRail && isTopLevel) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    topLevelTabs.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTopLevel(tab.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = stringResource(tab.labelRes)
                                )
                            },
                            label = { Text(stringResource(tab.labelRes)) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.testTag("nav_${tab.route}")
                        )
                    }
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useNavRail && isTopLevel) {
                        Column {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                thickness = 1.dp
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp
                            ) {
                                topLevelTabs.forEach { tab ->
                                    val selected = currentRoute == tab.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTopLevel(tab.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = stringResource(tab.labelRes)
                                            )
                                        },
                                        label = { Text(stringResource(tab.labelRes)) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag("nav_${tab.route}")
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.LIBRARY,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(Routes.LIBRARY) {
                            LibraryScreen(
                                books = books,
                                importState = importState,
                                playbackState = playbackState,
                                synthesisState = synthesisState,
                                smartCleanupEnabled = settings.smartCleanupEnabled,
                                hasMiniPlayer = showMiniPlayer,
                                onImportClick = { launchDocumentPicker() },
                                onTrySampleClick = { viewModel.importSampleEpub() },
                                onBookClick = { bookId ->
                                    navController.navigate(Routes.bookDetail(bookId))
                                },
                                onQuickPlayClick = { bookId ->
                                    ensureNotificationPermission()
                                    viewModel.openAndPlayBook(bookId, autoPlay = true)
                                    navController.navigate(Routes.player(bookId))
                                },
                                onResumeActiveBook = { bookId ->
                                    ensureNotificationPermission()
                                    viewModel.openAndPlayBook(bookId, autoPlay = true)
                                    navController.navigate(Routes.player(bookId))
                                },
                                onOpenThemePicker = { showThemePickerSheet = true }
                            )
                        }

                        composable(Routes.STUDIO) {
                            StudioScreen(
                                books = books,
                                settings = settings,
                                ttsStatus = ttsStatus,
                                synthesisState = synthesisState,
                                hasMiniPlayer = showMiniPlayer,
                                onToggleSmartCleanup = viewModel::setSmartCleanupEnabled,
                                onToggleAiStudyCleanup = viewModel::setAiStudyCleanupEnabled,
                                onToggleReaderModeDefault = viewModel::setReaderModeDefault,
                                onOpenVoicesTab = { navigateTopLevel(Routes.VOICES) },
                                onBuildAudiobook = { bookId ->
                                    ensureNotificationPermission()
                                    viewModel.startAudiobookBuild(bookId)
                                },
                                onCancelBuild = viewModel::cancelAudiobookBuild,
                                onPlayBook = { bookId ->
                                    ensureNotificationPermission()
                                    viewModel.openAndPlayBook(bookId, autoPlay = true)
                                    navController.navigate(Routes.player(bookId))
                                },
                                onExportBookAudio = ::exportBookAudio,
                                onShareBookAudio = ::shareBookAudio
                            )
                        }

                        composable(Routes.VOICES) {
                            VoicesScreen(
                                settings = settings,
                                activePalette = activePalette,
                                ttsStatus = ttsStatus,
                                hasMiniPlayer = showMiniPlayer,
                                userName = viewModel.currentUserName,
                                userEmail = viewModel.currentUserEmail,
                                cloudBooksState = cloudBooksState,
                                cloudBookmarksState = cloudBookmarksState,
                                cloudLessonBriefsState = cloudLessonBriefsState,
                                onSyncLibraryNow = viewModel::syncAllLocalBooksToCloud,
                                onSignOut = {
                                    signOutFromGoogle(
                                        credentialManager = credentialManager,
                                        scope = appScope,
                                        onBeforeSignOut = { viewModel.prepareForSignOut() }
                                    )
                                },
                                onSelectEngine = viewModel::selectTtsEngine,
                                onSelectVoice = viewModel::selectVoice,
                                onPreviewVoice = viewModel::previewVoice,
                                onSpeechRateChange = viewModel::setSpeechRate,
                                onPitchChange = viewModel::setPitch,
                                onToggleDarkTheme = viewModel::setDarkTheme,
                                onSelectThemePalette = viewModel::setThemePalette
                            )
                        }

                        composable(
                            route = Routes.BOOK_DETAIL,
                            arguments = listOf(navArgument("bookId") { type = NavType.LongType })
                        ) { entry ->
                            val bookId = entry.arguments?.getLong("bookId") ?: return@composable
                            val book by viewModel.observeBook(bookId).collectAsStateWithLifecycle(initialValue = null)
                            val chapters by viewModel.observeChapters(bookId).collectAsStateWithLifecycle(initialValue = emptyList())
                            val bookmarks by viewModel.observeBookmarks(bookId).collectAsStateWithLifecycle(initialValue = emptyList())

                            BookDetailScreen(
                                book = book,
                                chapters = chapters,
                                bookmarks = bookmarks,
                                synthesisState = synthesisState,
                                onBack = { navController.popBackStack() },
                                onListenNow = {
                                    ensureNotificationPermission()
                                    viewModel.openAndPlayBook(bookId, autoPlay = true)
                                    navController.navigate(Routes.player(bookId))
                                },
                                onPlayChapter = { chapterIndex ->
                                    ensureNotificationPermission()
                                    viewModel.openAndPlayBook(bookId, chapterIndex = chapterIndex, autoPlay = true)
                                    navController.navigate(Routes.player(bookId))
                                },
                                onPlayBookmark = { bm ->
                                    ensureNotificationPermission()
                                    viewModel.openAndPlayBook(
                                        bookId = bookId,
                                        chapterIndex = bm.chapterIndex,
                                        paragraphIndex = bm.paragraphIndex,
                                        positionMs = bm.positionMs.takeIf { it > 0L },
                                        autoPlay = true
                                    )
                                    navController.navigate(Routes.player(bookId))
                                },
                                onDeleteBookmark = viewModel::deleteBookmark,
                                onBuildAudiobook = {
                                    ensureNotificationPermission()
                                    viewModel.startAudiobookBuild(bookId)
                                },
                                onExportAudio = ::exportBookAudio,
                                onShareAudio = ::shareBookAudio,
                                onDeleteBook = {
                                    viewModel.deleteBook(bookId)
                                    navController.popBackStack()
                                }
                            )
                        }

                        composable(
                            route = Routes.PLAYER,
                            arguments = listOf(navArgument("bookId") { type = NavType.LongType })
                        ) { entry ->
                            val bookId = entry.arguments?.getLong("bookId") ?: return@composable
                            LaunchedEffect(bookId) {
                                viewModel.ensureBookLoaded(bookId)
                            }
                            PlayerScreen(
                                playbackState = playbackState,
                                ttsStatus = ttsStatus,
                                defaultReaderMode = settings.readerModeDefault,
                                readerFontScale = settings.readerFontScale,
                                lessonBriefState = lessonBriefState,
                                studyQaState = studyQaState,
                                aiCleanChapterState = aiCleanChapterState,
                                onBack = { navController.popBackStack() },
                                onTogglePlayPause = {
                                    ensureNotificationPermission()
                                    viewModel.togglePlayPause()
                                },
                                onSeekMs = viewModel::seekToMs,
                                onSkipDeltaMs = viewModel::skipDeltaMs,
                                onPreviousChapter = viewModel::previousChapter,
                                onNextChapter = viewModel::nextChapter,
                                onSelectChapter = { idx -> viewModel.selectChapter(idx, autoPlay = true) },
                                onJumpToParagraph = viewModel::jumpToParagraph,
                                onRepeatParagraph = viewModel::repeatCurrentParagraph,
                                onParagraphPauseChange = viewModel::setParagraphPauseMs,
                                onSwitchMode = viewModel::switchPlaybackMode,
                                onSpeechRateChange = viewModel::setSpeechRate,
                                onSelectVoice = viewModel::selectVoice,
                                onAddBookmark = { viewModel.addCurrentBookmark() },
                                onSetSleepTimer = viewModel::setSleepTimerMinutes,
                                onReaderFontScaleChange = viewModel::setReaderFontScale,
                                onGenerateLessonBrief = viewModel::generateActiveChapterBrief,
                                onAskChapterQuestion = viewModel::askActiveChapterQuestion,
                                onAiDeepCleanChapter = viewModel::aiDeepCleanActiveChapter,
                                onListenCompanionText = viewModel::listenToCompanionText,
                                onStopCompanionSpeech = viewModel::stopCompanionSpeech
                            )
                        }
                    }

                    // Persistent Mini Player floating cleanly above bottom bar
                    if (showMiniPlayer) {
                        MiniPlayerBar(
                            playbackState = playbackState,
                            onTogglePlayPause = {
                                ensureNotificationPermission()
                                viewModel.togglePlayPause()
                            },
                            onOpenPlayer = {
                                playbackState.activeBookId?.let { id ->
                                    navController.navigate(Routes.player(id))
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }

    if (showThemePickerSheet) {
        ThemePickerBottomSheet(
            selectedPalette = activePalette,
            darkTheme = settings.darkTheme,
            onSelectPalette = viewModel::setThemePalette,
            onToggleDarkTheme = viewModel::setDarkTheme,
            onDismiss = { showThemePickerSheet = false }
        )
    }
}
