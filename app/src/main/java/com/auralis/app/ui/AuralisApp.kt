package com.auralis.app.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auralis.app.model.DocumentFormat
import com.auralis.app.ui.components.MiniPlayerBar
import com.auralis.app.ui.screens.HomeScreen
import com.auralis.app.ui.screens.LibraryScreen
import com.auralis.app.ui.screens.PlayerScreen
import com.auralis.app.ui.screens.SettingsScreen
import com.auralis.app.ui.screens.VoiceStudioScreen
import com.auralis.app.ui.theme.AuralisTheme

private enum class AuralisTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    LIBRARY("Library", Icons.AutoMirrored.Filled.LibraryBooks),
    VOICES("Voices", Icons.Filled.AutoAwesome),
    SETTINGS("Personalize", Icons.Filled.Tune)
}

@Composable
fun AuralisApp(vm: AuralisViewModel = viewModel()) {
    val context = LocalContext.current
    val preferences by vm.preferences.collectAsState()
    val books by vm.books.collectAsState()
    val playbackState by vm.playbackState.collectAsState()
    val bufferState by vm.bufferState.collectAsState()
    val bookmarks by vm.activeBookBookmarks.collectAsState()
    val importState by vm.importState.collectAsState()
    val cacheStats by vm.cacheStats.collectAsState()
    val kokoroInstalledPacks by vm.kokoroInstalledPacks.collectAsState()
    val kokoroDownloadState by vm.kokoroDownloadState.collectAsState()

    var currentTab by remember { mutableStateOf(AuralisTab.HOME) }
    var isPlayerExpanded by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(importState.lastToast) {
        val msg = importState.lastToast ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.dismissToast()
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            vm.importSingleDocument(uri)
        }
    }

    val openFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            vm.syncLocalFolder(treeUri)
        }
    }

    val launchUpload = {
        openDocumentLauncher.launch(DocumentFormat.supportedMimeTypes)
    }
    val launchFolderSync = {
        openFolderLauncher.launch(null)
    }

    AuralisTheme(themeMode = preferences.themeMode) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    Column {
                        if (playbackState.activeBook != null && !isPlayerExpanded) {
                            MiniPlayerBar(
                                playbackState = playbackState,
                                onOpenPlayer = { isPlayerExpanded = true },
                                onTogglePlayPause = { vm.playbackController.togglePlayPause() },
                                onSkipForward = { vm.playbackController.skipForward() }
                            )
                        }
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 4.dp
                        ) {
                            AuralisTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = currentTab == tab,
                                    onClick = { currentTab = tab },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) }
                                )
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
                    when (currentTab) {
                        AuralisTab.HOME -> HomeScreen(
                            books = books,
                            preferences = preferences,
                            onBookClick = { book ->
                                vm.openAndPlay(book)
                                isPlayerExpanded = true
                            },
                            onToggleFavorite = vm::toggleFavorite,
                            onUploadClick = launchUpload,
                            onSyncFolderClick = launchFolderSync,
                            onOpenVoiceStudio = { currentTab = AuralisTab.VOICES }
                        )
                        AuralisTab.LIBRARY -> LibraryScreen(
                            books = books,
                            preferences = preferences,
                            onBookClick = { book ->
                                vm.openAndPlay(book)
                                isPlayerExpanded = true
                            },
                            onUploadClick = launchUpload,
                            onSyncFolderClick = launchFolderSync,
                            onUpdateBookDetails = vm::updateBookDetails,
                            onDeleteBook = vm::deleteBook
                        )
                        AuralisTab.VOICES -> VoiceStudioScreen(
                            preferences = preferences,
                            kokoroInstalledPacks = kokoroInstalledPacks,
                            kokoroDownloadState = kokoroDownloadState,
                            onSelectEngine = vm::setEngine,
                            onSelectVoice = vm::setVoice,
                            onSelectKokoroVoice = vm::setKokoroVoice,
                            onSelectKokoroPack = vm::selectKokoroPack,
                            onDownloadKokoroPack = vm::downloadKokoroPack,
                            onDeleteKokoroPack = vm::deleteKokoroPack,
                            onSelectStylePreset = vm::setStylePreset,
                            onChangeCustomStyle = vm::setCustomStyle,
                            onChangeApiKey = vm::setGeminiApiKey,
                            onChangePitch = vm::setVoicePitch,
                            onChangeParagraphPause = vm::setParagraphPause
                        )
                        AuralisTab.SETTINGS -> SettingsScreen(
                            preferences = preferences,
                            cacheStats = cacheStats,
                            onSelectTheme = vm::setTheme,
                            onChangeSkipIntervals = vm::setSkipIntervals,
                            onToggleReadAlong = vm::setShowReadAlong,
                            onTogglePrefetch = vm::setAutoPrefetch,
                            onToggleSleepFade = vm::setSleepFadeOut,
                            onChangeMaxUploadMb = vm::setMaxUploadSizeMb,
                            onChangeMaxCacheMb = vm::setMaxAudioCacheMb,
                            onClearCache = vm::clearAudioCache
                        )
                    }

                    // Live document import progress overlay pill
                    if (importState.isImporting) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(16.dp),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shadowElevation = 8.dp
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = importState.message.ifBlank { "Importing document..." },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "${(importState.progress * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { importState.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            // Full-screen immersive audiobook player overlay
            AnimatedVisibility(
                visible = isPlayerExpanded && playbackState.activeBook != null,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    PlayerScreen(
                        playbackState = playbackState,
                        bufferState = bufferState,
                        preferences = preferences,
                        bookmarks = bookmarks,
                        onClose = { isPlayerExpanded = false },
                        onTogglePlayPause = { vm.playbackController.togglePlayPause() },
                        onSkipBackward = { vm.playbackController.skipBackward() },
                        onSkipForward = { vm.playbackController.skipForward() },
                        onPreviousPassage = { vm.playbackController.previousPassage() },
                        onNextPassage = { vm.playbackController.nextPassage() },
                        onSeekWithinChunk = { vm.playbackController.seekWithinCurrentChunk(it) },
                        onSelectChapter = { vm.playbackController.seekToChapter(it) },
                        onPrebufferChapter = { vm.playbackController.prebufferChapter(it) },
                        onJumpToBookmark = { bm ->
                            vm.playbackController.seekToChunk(bm.chunkIndex, bm.positionMs)
                        },
                        onAddBookmark = vm::addBookmarkForCurrentMoment,
                        onDeleteBookmark = vm::deleteBookmark,
                        onChangeSpeed = vm::setPlaybackSpeed,
                        onChangeSleepTimer = vm::setSleepTimer,
                        onToggleSleepFade = vm::setSleepFadeOut,
                        onChangeAmbient = vm::setAmbientSoundscape,
                        onChangeAmbientVolume = vm::setAmbientVolume,
                        onToggleReadAlong = vm::setShowReadAlong,
                        onOpenVoiceStudio = {
                            isPlayerExpanded = false
                            currentTab = AuralisTab.VOICES
                        }
                    )
                }
            }
        }
    }
}
