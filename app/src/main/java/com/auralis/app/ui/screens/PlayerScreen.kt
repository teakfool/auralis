package com.auralis.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auralis.app.audio.PlaybackUiState
import com.auralis.app.model.AmbientSoundscape
import com.auralis.app.model.BookmarkItem
import com.auralis.app.model.UserPreferences
import com.auralis.app.tts.BufferQueueState
import com.auralis.app.ui.components.BookCoverArt
import com.auralis.app.ui.components.WaveformVisualizer

private enum class PlayerSheet { NONE, SPEED, CHAPTERS, SLEEP, AMBIENT, BOOKMARKS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    playbackState: PlaybackUiState,
    bufferState: BufferQueueState,
    preferences: UserPreferences,
    bookmarks: List<BookmarkItem>,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipBackward: () -> Unit,
    onSkipForward: () -> Unit,
    onPreviousPassage: () -> Unit,
    onNextPassage: () -> Unit,
    onSeekWithinChunk: (Float) -> Unit,
    onSelectChapter: (Int) -> Unit,
    onPrebufferChapter: (Int) -> Unit,
    onJumpToBookmark: (BookmarkItem) -> Unit,
    onAddBookmark: (String) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onChangeSpeed: (Float) -> Unit,
    onChangeSleepTimer: (Int) -> Unit,
    onToggleSleepFade: (Boolean) -> Unit,
    onChangeAmbient: (AmbientSoundscape) -> Unit,
    onChangeAmbientVolume: (Float) -> Unit,
    onToggleReadAlong: (Boolean) -> Unit,
    onOpenVoiceStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val book = playbackState.activeBook ?: return
    var activeSheet by remember { mutableStateOf(PlayerSheet.NONE) }
    var showAddBookmarkDialog by remember { mutableStateOf(false) }

    val coverPrimary = Color(book.coverPalette.primaryHex)
    val bufferedAheadCount = (1..3).count { offset ->
        (playbackState.currentChunkIndex + offset) in bufferState.bufferedChunkIndices
    }
    val currentPage = playbackState.currentChunk?.pageIndex ?: 0

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        coverPrimary.copy(alpha = 0.24f),
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.background
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Minimize player", modifier = Modifier.size(30.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = playbackState.currentChapter?.title ?: "Now Listening",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val engineLabel = (playbackState.activeEngineUsed ?: preferences.engineType).displayName
                    val bufferChip = when {
                        bufferState.prebufferingChapterTitle != null ->
                            "Pre-buffering ${bufferState.chapterProgressDone}/${bufferState.chapterProgressTotal}"
                        bufferedAheadCount > 0 -> "$bufferedAheadCount buffered ahead"
                        playbackState.lastFromCache -> "Instant Cache"
                        else -> "Streaming"
                    }
                    Text(
                        text = "$engineLabel · $bufferChip",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable(onClick = onOpenVoiceStudio)
                    )
                }
                IconButton(onClick = { onToggleReadAlong(!preferences.showReadAlongText) }) {
                    Icon(
                        imageVector = Icons.Filled.Subtitles,
                        contentDescription = "Toggle Read-Along Text",
                        tint = if (preferences.showReadAlongText) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            playbackState.statusBanner?.let { banner ->
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = banner,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Cover Art or Compact Cover + Synchronized Read-Along Passage Card
            if (preferences.showReadAlongText && playbackState.currentChunk != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BookCoverArt(
                        title = book.title,
                        author = book.author,
                        palette = book.coverPalette,
                        formatLabel = book.format.displayLabel,
                        compact = true,
                        cornerRadius = 16.dp,
                        modifier = Modifier
                            .width(74.dp)
                            .height(98.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = book.author,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        WaveformVisualizer(
                            isPlaying = playbackState.isPlaying,
                            barColor = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(24.dp)
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    )
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "READ-ALONG PASSAGE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = buildString {
                                    if (currentPage > 0) append("Page $currentPage · ")
                                    append("Part ${playbackState.currentChunkIndex + 1} of ${playbackState.chunks.size}")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = playbackState.currentChunk?.text.orEmpty(),
                            fontFamily = FontFamily.Serif,
                            fontSize = 16.5.sp,
                            lineHeight = 26.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                BookCoverArt(
                    title = book.title,
                    author = book.author,
                    palette = book.coverPalette,
                    formatLabel = book.format.displayLabel,
                    cornerRadius = 26.dp,
                    modifier = Modifier
                        .width(210.dp)
                        .height(274.dp)
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = book.author,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                WaveformVisualizer(
                    isPlaying = playbackState.isPlaying,
                    barColor = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(34.dp)
                )
            }

            Spacer(Modifier.height(18.dp))

            // Passage progress slider
            val sliderFraction = if (playbackState.currentDurationMs > 0L) {
                (playbackState.currentPositionMs.toFloat() / playbackState.currentDurationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            Slider(
                value = sliderFraction,
                onValueChange = onSeekWithinChunk,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatMillis(playbackState.currentPositionMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${(playbackState.bookProgressFraction * 100).toInt()}% of book",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = formatMillis(playbackState.currentDurationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(16.dp))

            // Primary transport controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPreviousPassage) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous passage", modifier = Modifier.size(30.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = onSkipBackward) {
                        Icon(Icons.Filled.FastRewind, contentDescription = "Rewind", modifier = Modifier.size(30.dp))
                    }
                    Text("-${preferences.skipBackwardSec}s", style = MaterialTheme.typography.labelSmall)
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 6.dp,
                    modifier = Modifier.size(74.dp)
                ) {
                    IconButton(onClick = onTogglePlayPause, modifier = Modifier.fillMaxSize()) {
                        if (playbackState.isSynthesizing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = onSkipForward) {
                        Icon(Icons.Filled.FastForward, contentDescription = "Forward", modifier = Modifier.size(30.dp))
                    }
                    Text("+${preferences.skipForwardSec}s", style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = onNextPassage) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next passage", modifier = Modifier.size(30.dp))
                }
            }

            Spacer(Modifier.height(22.dp))

            // Customization action bar
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp, horizontal = 6.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    PlayerQuickAction(
                        icon = Icons.Filled.Speed,
                        label = String.format("%.2fx", preferences.playbackSpeed).removeSuffix("0x").let {
                            if (it.endsWith(".")) "${it}0x" else it
                        },
                        highlighted = preferences.playbackSpeed != 1.0f,
                        onClick = { activeSheet = PlayerSheet.SPEED }
                    )
                    PlayerQuickAction(
                        icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                        label = "Chapters",
                        highlighted = false,
                        onClick = { activeSheet = PlayerSheet.CHAPTERS }
                    )
                    PlayerQuickAction(
                        icon = Icons.Filled.Bedtime,
                        label = when {
                            playbackState.stopAtEndOfChapter -> "Ch. End"
                            playbackState.sleepTimerRemainingSec > 0 -> "${(playbackState.sleepTimerRemainingSec + 59) / 60}m"
                            else -> "Sleep"
                        },
                        highlighted = playbackState.sleepTimerRemainingSec > 0 || playbackState.stopAtEndOfChapter,
                        onClick = { activeSheet = PlayerSheet.SLEEP }
                    )
                    PlayerQuickAction(
                        icon = Icons.Filled.Spa,
                        label = if (preferences.ambientSoundscape == AmbientSoundscape.NONE) "Ambience" else "On",
                        highlighted = preferences.ambientSoundscape != AmbientSoundscape.NONE,
                        onClick = { activeSheet = PlayerSheet.AMBIENT }
                    )
                    PlayerQuickAction(
                        icon = Icons.Filled.BookmarkAdd,
                        label = "Clips (${bookmarks.size})",
                        highlighted = bookmarks.isNotEmpty(),
                        onClick = { activeSheet = PlayerSheet.BOOKMARKS }
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (activeSheet != PlayerSheet.NONE) {
        ModalBottomSheet(onDismissRequest = { activeSheet = PlayerSheet.NONE }) {
            when (activeSheet) {
                PlayerSheet.SPEED -> SpeedCustomizationSheet(
                    speed = preferences.playbackSpeed,
                    onChangeSpeed = onChangeSpeed
                )
                PlayerSheet.CHAPTERS -> ChaptersListSheet(
                    playbackState = playbackState,
                    bufferState = bufferState,
                    onSelectChapter = {
                        onSelectChapter(it)
                        activeSheet = PlayerSheet.NONE
                    },
                    onPrebufferChapter = onPrebufferChapter
                )
                PlayerSheet.SLEEP -> SleepTimerSheet(
                    currentMinutes = preferences.sleepTimerMinutes,
                    fadeOutEnabled = preferences.sleepFadeOutEnabled,
                    onSelectMinutes = {
                        onChangeSleepTimer(it)
                        activeSheet = PlayerSheet.NONE
                    },
                    onToggleFade = onToggleSleepFade
                )
                PlayerSheet.AMBIENT -> AmbientSoundscapeSheet(
                    selected = preferences.ambientSoundscape,
                    volume = preferences.ambientVolume,
                    onSelect = onChangeAmbient,
                    onVolumeChange = onChangeAmbientVolume
                )
                PlayerSheet.BOOKMARKS -> BookmarksSheet(
                    bookmarks = bookmarks,
                    onAddClick = { showAddBookmarkDialog = true },
                    onJump = {
                        onJumpToBookmark(it)
                        activeSheet = PlayerSheet.NONE
                    },
                    onDelete = onDeleteBookmark
                )
                PlayerSheet.NONE -> Unit
            }
        }
    }

    if (showAddBookmarkDialog) {
        var noteText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddBookmarkDialog = false },
            title = { Text("Save Listening Bookmark") },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Optional note or quote reflection") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onAddBookmark(noteText)
                    showAddBookmarkDialog = false
                }) { Text("Save Clip") }
            },
            dismissButton = {
                TextButton(onClick = { showAddBookmarkDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PlayerQuickAction(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (highlighted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SpeedCustomizationSheet(
    speed: Float,
    onChangeSpeed: (Float) -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text("Narration Speed", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(4.dp))
        Text(
            text = String.format("%.2fx — fine-tune to match your mood", speed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Slider(
            value = speed,
            onValueChange = { onChangeSpeed((it * 20).toInt() / 20f) },
            valueRange = 0.5f..3.0f
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(0.85f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { preset ->
                FilterChip(
                    selected = kotlin.math.abs(speed - preset) < 0.03f,
                    onClick = { onChangeSpeed(preset) },
                    label = { Text("${preset}x") }
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ChaptersListSheet(
    playbackState: PlaybackUiState,
    bufferState: BufferQueueState,
    onSelectChapter: (Int) -> Unit,
    onPrebufferChapter: (Int) -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text("Chapters (${playbackState.chapters.size})", style = MaterialTheme.typography.headlineSmall)
        if (bufferState.prebufferingChapterTitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Pre-buffering ${bufferState.prebufferingChapterTitle}: ${bufferState.chapterProgressDone}/${bufferState.chapterProgressTotal} passages...",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary
            )
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            modifier = Modifier.height(320.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(playbackState.chapters, key = { it.id }) { chapter ->
                val isCurrent = chapter.index == playbackState.currentChapter?.index
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectChapter(chapter.index) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = chapter.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                            )
                            Text(
                                text = "${chapter.wordCount} words · ~${(chapter.estimatedDurationSec / 60).coerceAtLeast(1)} min",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { onPrebufferChapter(chapter.index) }) {
                                Text("Buffer", style = MaterialTheme.typography.labelLarge)
                            }
                            if (isCurrent) {
                                Text(
                                    "Playing",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun SleepTimerSheet(
    currentMinutes: Int,
    fadeOutEnabled: Boolean,
    onSelectMinutes: (Int) -> Unit,
    onToggleFade: (Boolean) -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text("Sleep Timer", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        val options = listOf(0 to "Off", 10 to "10 min", 15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "60 min", -1 to "End of Chapter")
        options.chunked(3).forEach { rowItems ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { (mins, label) ->
                    FilterChip(
                        selected = currentMinutes == mins,
                        onClick = { onSelectMinutes(mins) },
                        label = { Text(label) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Gentle 10-second fade out", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Softly lowers volume before pausing so you drift off peacefully.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = fadeOutEnabled, onCheckedChange = onToggleFade)
        }
        Spacer(Modifier.height(22.dp))
    }
}

@Composable
private fun AmbientSoundscapeSheet(
    selected: AmbientSoundscape,
    volume: Float,
    onSelect: (AmbientSoundscape) -> Unit,
    onVolumeChange: (Float) -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text("Background Soundscape", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Layer calming procedural ambience behind your narrator.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        AmbientSoundscape.entries.forEach { sound ->
            val active = selected == sound
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clickable { onSelect(sound) }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(sound.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(sound.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (active) {
                        Text("Active", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        if (selected != AmbientSoundscape.NONE) {
            Spacer(Modifier.height(10.dp))
            Text("Ambience Level: ${(volume * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
            Slider(value = volume, onValueChange = onVolumeChange, valueRange = 0.04f..0.6f)
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun BookmarksSheet(
    bookmarks: List<BookmarkItem>,
    onAddClick: () -> Unit,
    onJump: (BookmarkItem) -> Unit,
    onDelete: (String) -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Bookmarks & Clips", style = MaterialTheme.typography.headlineSmall)
            Button(onClick = onAddClick, shape = RoundedCornerShape(14.dp)) {
                Text("+ Save Moment")
            }
        }
        Spacer(Modifier.height(12.dp))
        if (bookmarks.isEmpty()) {
            Text(
                "Tap '+ Save Moment' whenever a line inspires you.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 20.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.height(280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(bookmarks, key = { it.id }) { bm ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onJump(bm) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bm.note, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Ch. ${bm.chapterIndex + 1} · \"${bm.snippet}\"",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onDelete(bm.id) }) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove")
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

private fun formatMillis(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60
    val secs = totalSec % 60
    return String.format("%d:%02d", mins, secs)
}
