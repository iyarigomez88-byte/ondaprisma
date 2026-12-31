package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TextDecrease
import androidx.compose.material.icons.rounded.TextIncrease
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.audio.LrcParser
import com.example.model.VisualizerPalette
import com.example.ui.components.RainbowWaveCanvas
import com.example.viewmodel.StudioUiState

@Composable
fun KaraokeScreen(
    state: StudioUiState,
    palette: VisualizerPalette,
    onTogglePlayPause: () -> Unit,
    onSeekToMs: (Long) -> Unit,
    onImportLyrics: () -> Unit,
    onOpenEditor: () -> Unit,
    onRequestAiLyrics: () -> Unit,
    onDismissAiBanner: () -> Unit,
    onToggleVocalMic: () -> Unit,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onAdjustFontScale: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = state.activeTrack
    val lyrics = active.lyrics
    val activeIndex = state.activeLyricIndex
    val listState = rememberLazyListState()

    LaunchedEffect(active.id, activeIndex) {
        if (activeIndex >= 0 && lyrics.isNotEmpty()) {
            val target = (activeIndex - 2).coerceAtLeast(0)
            listState.scrollToItem(target)
        } else if (lyrics.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Dimmed ambient rainbow sine wave behind karaoke stage
        RainbowWaveCanvas(
            audioFrame = state.audioFrame,
            config = state.config.copy(trailLength = 0.50f),
            palette = palette,
            ambientDimAlpha = 0.52f,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Karaoke header with track title + action buttons
            Surface(
                color = Color(0xBB0C0E1B),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, palette.primaryAccent.copy(alpha = 0.28f), RoundedCornerShape(18.dp)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Karaoke • ${active.title}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (active.lyricsEstimated && lyrics.isNotEmpty()) {
                            Text(
                                text = "Tiempos aproximados • ajusta en el editor",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.secondaryAccent,
                            )
                        }
                        Text(
                            text = "${LrcParser.formatClock(state.positionMs)} / ${LrcParser.formatClock(state.durationMs)} • ${lyrics.size} líneas",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.primaryAccent,
                        )
                    }
                    IconButton(
                        onClick = { onAdjustFontScale(-0.1f) },
                        modifier = Modifier.testTag("karaoke_font_minus"),
                    ) {
                        Icon(
                            Icons.Rounded.TextDecrease,
                            contentDescription = stringResource(R.string.cd_font_smaller),
                            tint = Color.White,
                        )
                    }
                    IconButton(
                        onClick = { onAdjustFontScale(0.1f) },
                        modifier = Modifier.testTag("karaoke_font_plus"),
                    ) {
                        Icon(
                            Icons.Rounded.TextIncrease,
                            contentDescription = stringResource(R.string.cd_font_larger),
                            tint = Color.White,
                        )
                    }
                    FilledIconButton(
                        onClick = onTogglePlayPause,
                        enabled = state.hasActiveTrack,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = palette.primaryAccent,
                            contentColor = Color.Black,
                        ),
                        modifier = Modifier.size(48.dp).testTag("karaoke_header_play_pause"),
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pausar" else "Reproducir",
                        )
                    }
                }
            }

            // Gemini AI status banner (loading / error)
            AnimatedVisibility(visible = state.lyricsAiBanner.showNotice) {
                val isErr = state.lyricsAiBanner.isError
                val borderColor = if (isErr) MaterialTheme.colorScheme.error else palette.secondaryAccent.copy(alpha = 0.7f)
                val bgColor = if (isErr) Color(0xDD2E1218) else Color(0xDD1A1530)
                Surface(
                    color = bgColor,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, borderColor, RoundedCornerShape(16.dp)),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.lyricsAiBanner.isGenerating) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = palette.secondaryAccent,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = if (isErr) MaterialTheme.colorScheme.error else palette.secondaryAccent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = state.lyricsAiBanner.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            modifier = Modifier.weight(1f),
                        )
                        run {
                            IconButton(
                                onClick = onDismissAiBanner,
                                modifier = Modifier.testTag("dismiss_ai_notice"),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = if (state.lyricsAiBanner.isGenerating) "Cancelar sincronización" else "Cerrar", tint = Color.White)
                            }
                        }
                    }
                }
            }

            // Vocal microphone pitch monitor bar (optional karaoke singing monitor)
            AnimatedVisibility(visible = state.karaokeVocalMonitor) {
                Surface(
                    color = Color(0xCC0F1222),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, palette.tertiaryAccent.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Monitor vocal en vivo",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.tertiaryAccent,
                            )
                            Text(
                                text = "${state.micVocalNote} • ${state.micVocalPitchHz.toInt()} Hz",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { state.micVocalLevel.coerceIn(0f, 1f) },
                            color = palette.primaryAccent,
                            trackColor = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        )
                    }
                }
            }

            // Main lyrics viewer
            if (lyrics.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        color = Color(0xBB0D101D),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(24.dp)),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Lyrics,
                                contentDescription = null,
                                tint = palette.primaryAccent,
                                modifier = Modifier.size(44.dp),
                            )
                            Text(
                                text = if (state.hasActiveTrack) "Sin letra. Importa LRC o sincroniza con el audio." else "Carga una canción desde Reproductor.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onImportLyrics,
                                    enabled = state.hasActiveTrack,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.primaryAccent,
                                        contentColor = Color.Black,
                                    ),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("karaoke_empty_import_button"),
                                ) {
                                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Importar LRC")
                                }
                                OutlinedButton(
                                    onClick = onOpenEditor,
                                    enabled = state.hasActiveTrack,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("karaoke_empty_edit_button"),
                                ) {
                                    Text("Escribir")
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    itemsIndexed(lyrics) { index, line ->
                        val isActive = index == activeIndex
                        val isPast = index < activeIndex
                        val fontSp = (if (isActive) 26f else 18f) * state.karaokeFontScale

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onSeekToMs(line.timeMs) }
                                .padding(horizontal = 12.dp, vertical = if (isActive) 10.dp else 4.dp)
                                .testTag("lyric_line_$index"),
                        ) {
                            if (isActive) {
                                Text(
                                    text = line.text,
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontSize = fontSp.sp,
                                        lineHeight = (fontSp * 1.28f).sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        brush = Brush.horizontalGradient(palette.colors),
                                    ),
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                // Animated rainbow karaoke progress wipe under the active line
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.72f)
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color.White.copy(alpha = 0.16f)),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(state.activeLyricProgress.coerceIn(0f, 1f))
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(Brush.horizontalGradient(palette.colors)),
                                    )
                                }
                            } else {
                                Text(
                                    text = line.text,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = fontSp.sp,
                                        lineHeight = (fontSp * 1.25f).sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = if (isPast) {
                                        Color.White.copy(alpha = 0.42f)
                                    } else {
                                        Color.White.copy(alpha = 0.72f)
                                    },
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }

            // Bottom karaoke controls bar
            Surface(
                color = Color(0xCC0D101D),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Import LRC / TXT
                        IconButton(
                            onClick = onImportLyrics,
                            enabled = state.hasActiveTrack,
                            modifier = Modifier.testTag("karaoke_import_lrc_button"),
                        ) {
                            Icon(
                                Icons.Rounded.FileUpload,
                                contentDescription = stringResource(R.string.action_import_lyrics),
                                tint = palette.primaryAccent,
                            )
                        }

                        // Vocal mic monitor toggle
                        IconButton(
                            onClick = onToggleVocalMic,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (state.karaokeVocalMonitor) {
                                        palette.tertiaryAccent.copy(alpha = 0.22f)
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .testTag("karaoke_vocal_mic_button"),
                        ) {
                            Icon(
                                imageVector = if (state.karaokeVocalMonitor) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                                contentDescription = stringResource(R.string.action_vocal_mic),
                                tint = if (state.karaokeVocalMonitor) palette.tertiaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        // Play/Pause
                        FilledIconButton(
                            onClick = onTogglePlayPause,
                            enabled = state.hasActiveTrack,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = palette.primaryAccent,
                                contentColor = Color.Black,
                            ),
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("karaoke_play_pause_button"),
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause),
                                modifier = Modifier.size(30.dp),
                            )
                        }

                        // AI Lyrics lookup
                        TextButton(
                            onClick = onRequestAiLyrics,
                            enabled = state.hasActiveTrack && !state.lyricsAiBanner.isGenerating,
                            modifier = Modifier.testTag("karaoke_ai_lyrics_button"),
                        ) {
                            Text("Auto-sync", color = if (state.hasActiveTrack) palette.secondaryAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        // Offset reset / sync
                        TextButton(
                            onClick = onResetOffset,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("karaoke_offset_reset_button"),
                        ) {
                            Text(
                                text = "${if (state.lyricOffsetMs >= 0) "+" else ""}${state.lyricOffsetMs / 1000f}s",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.primaryAccent,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = { onAdjustOffset(-500L) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("karaoke_offset_minus"),
                        ) {
                            Text("-0.5s Letra", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(
                            onClick = onOpenEditor,
                            enabled = state.hasActiveTrack,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("karaoke_sync_editor_button"),
                        ) {
                            Text("Sincronizar / Editar", color = palette.secondaryAccent)
                        }
                        TextButton(
                            onClick = { onAdjustOffset(500L) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("karaoke_offset_plus"),
                        ) {
                            Text("+0.5s Letra", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
