package com.auralis.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.auralis.app.ingest.FileSizePolicy
import com.auralis.app.model.AppThemeMode
import com.auralis.app.model.UserPreferences
import com.auralis.app.model.formatByteSize
import com.auralis.app.ui.CacheStatsUiState
import com.auralis.app.ui.theme.colorSchemeFor

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    cacheStats: CacheStatsUiState,
    onSelectTheme: (AppThemeMode) -> Unit,
    onChangeSkipIntervals: (Int, Int) -> Unit,
    onToggleReadAlong: (Boolean) -> Unit,
    onTogglePrefetch: (Boolean) -> Unit,
    onToggleSleepFade: (Boolean) -> Unit,
    onChangeMaxUploadMb: (Int) -> Unit,
    onChangeMaxCacheMb: (Int) -> Unit,
    onClearCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Column {
                Text("Personalize", style = MaterialTheme.typography.displaySmall)
                Text(
                    "Tailor Auralis's look, upload ceiling, audio cache, and listening ergonomics.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Inviting Theme Picker
        item {
            Text("Visual Atmosphere", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppThemeMode.entries.forEach { mode ->
                    val scheme = colorSchemeFor(mode)
                    val selected = preferences.themeMode == mode
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectTheme(mode) },
                        shape = RoundedCornerShape(18.dp),
                        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.size(22.dp).clip(CircleShape).background(scheme.background))
                                Box(Modifier.size(22.dp).clip(CircleShape).background(scheme.primary))
                                Box(Modifier.size(22.dp).clip(CircleShape).background(scheme.secondary))
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mode.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    mode.subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selected) {
                                Text(
                                    "Active",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Substantial Document Upload Limit & Local Audio Cache
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Large Book Uploads & Storage", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Streaming ingestion reads huge PDFs, EPUBs, and DOCX files page-by-page without freezing your phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Max Document Upload Limit: ${preferences.maxUploadSizeMb} MB" +
                            if (preferences.maxUploadSizeMb >= 1024) " (1 GB)" else "",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Slider(
                        value = preferences.maxUploadSizeMb.toFloat(),
                        onValueChange = { onChangeMaxUploadMb(((it.toInt() + 25) / 50) * 50) },
                        valueRange = FileSizePolicy.MIN_CONFIGURABLE_LIMIT_MB.toFloat()..FileSizePolicy.MAX_CONFIGURABLE_LIMIT_MB.toFloat()
                    )

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Offline Narration Cache Limit: ${preferences.maxAudioCacheMb} MB",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Currently storing ${cacheStats.fileCount} cached passages (${formatByteSize(cacheStats.totalBytes)}) for instant offline replay.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = preferences.maxAudioCacheMb.toFloat(),
                        onValueChange = { onChangeMaxCacheMb(((it.toInt() + 64) / 128) * 128) },
                        valueRange = 256f..4096f
                    )
                    OutlinedButton(
                        onClick = onClearCache,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors()
                    ) {
                        Text("Clear Cached Audio")
                    }
                }
            }
        }

        // Custom Skip Intervals
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Skip Button Intervals", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(10.dp))
                    Text("Rewind Jump", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(10, 15, 30, 45).forEach { sec ->
                            FilterChip(
                                selected = preferences.skipBackwardSec == sec,
                                onClick = { onChangeSkipIntervals(sec, preferences.skipForwardSec) },
                                label = { Text("-${sec}s") }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Forward Jump", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 30, 45, 60).forEach { sec ->
                            FilterChip(
                                selected = preferences.skipForwardSec == sec,
                                onClick = { onChangeSkipIntervals(preferences.skipBackwardSec, sec) },
                                label = { Text("+${sec}s") }
                            )
                        }
                    }
                }
            }
        }

        // Listening Comfort Toggles
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Listening Comfort", style = MaterialTheme.typography.titleLarge)
                    SettingSwitchRow(
                        title = "Show Read-Along Passage",
                        subtitle = "Display synchronized text while listening so you can follow along.",
                        checked = preferences.showReadAlongText,
                        onCheckedChange = onToggleReadAlong
                    )
                    SettingSwitchRow(
                        title = "Smart Next-Passage Prefetch",
                        subtitle = "Pre-synthesize the upcoming passage in the background for seamless transitions.",
                        checked = preferences.autoPrefetchNextChunk,
                        onCheckedChange = onTogglePrefetch
                    )
                    SettingSwitchRow(
                        title = "Sleep Timer Gentle Fade-Out",
                        subtitle = "Gradually soften narration over the final 10 seconds.",
                        checked = preferences.sleepFadeOutEnabled,
                        onCheckedChange = onToggleSleepFade
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
