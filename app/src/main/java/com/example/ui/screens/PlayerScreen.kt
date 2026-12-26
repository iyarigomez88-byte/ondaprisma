package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.LrcParser
import com.example.model.AudioTrackItem
import com.example.model.LoopMode
import com.example.model.TrackSourceType
import com.example.model.VisualizerPalette
import com.example.ui.components.RainbowWaveCanvas
import com.example.ui.components.WaveformSeekBar
import com.example.viewmodel.StudioUiState

@Composable
fun PlayerScreen(
    state: StudioUiState,
    palette: VisualizerPalette,
    onImportAudio: () -> Unit,
    onPlayTrack: (String) -> Unit,
    onRemoveTrack: (String) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onCycleLoop: () -> Unit,
    onToggleShuffle: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onOpenKaraoke: () -> Unit,
    onRetryAiLyrics: () -> Unit,
    onDismissAiBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = state.activeTrack

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(palette.backgroundBase),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header + Load MP3/WAV button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Reproductor local MP3 / WAV",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Audio + LRC/TXT del mismo nombre",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onImportAudio,
                    enabled = !state.isImportingAudio,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primaryAccent,
                        contentColor = Color.Black,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("player_import_audio_button"),
                ) {
                    if (state.isImportingAudio) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.Black,
                        )
                    } else {
                        Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Cargar", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Now Playing Card with live rainbow sine preview + waveform seek bar
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        brush = Brush.horizontalGradient(palette.colors.map { it.copy(alpha = 0.55f) }),
                        shape = RoundedCornerShape(24.dp),
                    ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Mini live rainbow visualizer banner
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(132.dp)
                            .clip(RoundedCornerShape(18.dp)),
                    ) {
                        RainbowWaveCanvas(
                            audioFrame = state.audioFrame,
                            config = state.config.copy(trailLength = 0.55f),
                            palette = palette,
                            ambientDimAlpha = 0.14f,
                        )
                        Surface(
                            color = Color.Black.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp),
                        ) {
                            Text(
                                text = active.format,
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.primaryAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                        if (active.lyrics.isNotEmpty()) {
                            Surface(
                                color = Color.Black.copy(alpha = 0.58f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .clickable(onClick = onOpenKaraoke)
                                    .testTag("player_open_karaoke_badge"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Lyrics,
                                        contentDescription = null,
                                        tint = palette.secondaryAccent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = state.activeLyricLine.ifBlank { "Abrir Karaoke" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    // Title + artist
                    Column {
                        Text(
                            text = active.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = active.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Gemini lyrics status banner
                    val aiBanner = state.lyricsAiBanner
                    if (aiBanner.showNotice) {
                        Surface(
                            color = if (aiBanner.isError) {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                            } else {
                                palette.primaryAccent.copy(alpha = 0.14f)
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = 1.dp,
                                    color = if (aiBanner.isError) {
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                                    } else {
                                        palette.primaryAccent.copy(alpha = 0.45f)
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .testTag("player_ai_lyrics_banner"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (aiBanner.isGenerating) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = palette.primaryAccent,
                                    )
                                } else if (aiBanner.isError) {
                                    Icon(
                                        Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Text(
                                    text = aiBanner.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (aiBanner.isError) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (aiBanner.isError) {
                                    TextButton(
                                        onClick = onRetryAiLyrics,
                                        modifier = Modifier.testTag("player_retry_ai_lyrics"),
                                    ) {
                                        Text("Reintentar", style = MaterialTheme.typography.labelMedium)
                                    }
                                    IconButton(
                                        onClick = onDismissAiBanner,
                                        modifier = Modifier.testTag("player_dismiss_ai_banner"),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.cd_dismiss),
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = state.audioFrame.signalOrigin.label + " • " + when {
                            !state.hasActiveTrack -> "Biblioteca vacía"
                            active.waveformEstimated -> "Envolvente no verificada"
                            else -> "Envolvente analizada"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    WaveformSeekBar(
                        waveform = if (active.waveformEstimated && active.sourceType != TrackSourceType.DEMO_SYNTH) emptyList() else active.waveform,
                        progress = state.progressFraction,
                        palette = palette,
                        onSeekFraction = onSeekFraction,
                        modifier = Modifier.testTag("player_waveform_seekbar"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = LrcParser.formatClock(state.positionMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.primaryAccent,
                        )
                        Text(
                            text = LrcParser.formatClock(state.durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    // Transport buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onToggleShuffle,
                            modifier = Modifier.testTag("player_shuffle_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = stringResource(R.string.cd_shuffle),
                                tint = if (state.shuffleEnabled) palette.primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = onSkipPrevious,
                            enabled = state.hasActiveTrack,
                            modifier = Modifier.testTag("player_prev_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = stringResource(R.string.cd_prev_track),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        FilledIconButton(
                            onClick = onTogglePlayPause,
                            enabled = state.hasActiveTrack,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = palette.primaryAccent,
                                contentColor = Color.Black,
                            ),
                            modifier = Modifier
                                .size(62.dp)
                                .testTag("player_play_pause_button"),
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause),
                                modifier = Modifier.size(34.dp),
                            )
                        }
                        IconButton(
                            onClick = onSkipNext,
                            enabled = state.hasActiveTrack,
                            modifier = Modifier.testTag("player_next_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = stringResource(R.string.cd_next_track),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        IconButton(
                            onClick = onCycleLoop,
                            modifier = Modifier.testTag("player_loop_button"),
                        ) {
                            Icon(
                                imageVector = if (state.loopMode == LoopMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                contentDescription = stringResource(R.string.cd_loop),
                                tint = if (state.loopMode != LoopMode.OFF) palette.secondaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // Volume + Speed row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            Icons.Rounded.VolumeUp,
                            contentDescription = stringResource(R.string.label_volume),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Slider(
                            value = state.volume,
                            onValueChange = onVolumeChange,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.primaryAccent,
                                activeTrackColor = palette.primaryAccent,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("player_volume_slider"),
                        )
                        Text(
                            text = "${(state.volume * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    // Playback speed chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Vel:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        listOf(0.75f, 1.0f, 1.25f, 1.5f).forEach { speed ->
                            val selected = kotlin.math.abs(state.playbackSpeed - speed) < 0.05f
                            FilterChip(
                                selected = selected,
                                onClick = { onSpeedChange(speed) },
                                label = { Text("${speed}x", style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("speed_chip_${(speed * 100).toInt()}"),
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenKaraoke,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("player_go_karaoke_button"),
                    ) {
                        Icon(Icons.Rounded.Lyrics, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Abrir en Modo Karaoke")
                    }
                }
            }
        }

        // Queue title
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${stringResource(R.string.label_queue)} (${state.tracks.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        items(state.tracks, key = { it.id }) { track ->
            QueueTrackRow(
                track = track,
                isActive = track.id == state.activeTrackId,
                isPlaying = state.isPlaying && track.id == state.activeTrackId,
                palette = palette,
                onClick = { onPlayTrack(track.id) },
                onRemove = if (track.sourceType == TrackSourceType.LOCAL_FILE) {
                    { onRemoveTrack(track.id) }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun QueueTrackRow(
    track: AudioTrackItem,
    isActive: Boolean,
    isPlaying: Boolean,
    palette: VisualizerPalette,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    Surface(
        color = if (isActive) palette.primaryAccent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (isActive) palette.primaryAccent else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(16.dp),
            )
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("queue_track_${track.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (isActive) {
                            Brush.linearGradient(palette.colors)
                        } else {
                            Brush.linearGradient(listOf(Color(0xFF1F233A), Color(0xFF282E4A)))
                        }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = if (isActive) Color.Black else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isActive) palette.primaryAccent else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${track.format} • ${LrcParser.formatClock(track.durationMs)} • ${if (track.lyrics.isNotEmpty()) "${track.lyrics.size} líneas" else "Sin letra"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onRemove != null) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("remove_track_${track.id}"),
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_track),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
