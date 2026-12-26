package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.R
import com.example.model.AudioSourceMode
import com.example.model.VisualizerPalette
import com.example.model.WaveShape
import com.example.ui.components.AnimatedRainbowText
import com.example.ui.components.RainbowWaveCanvas
import com.example.ui.components.VuMeterOverlay
import com.example.viewmodel.StudioUiState

@Composable
fun VisualizerScreen(
    state: StudioUiState,
    palette: VisualizerPalette,
    onTogglePlayPause: () -> Unit,
    onOpenAudioPicker: () -> Unit,
    onSelectSource: (AudioSourceMode) -> Unit,
    onSelectShape: (WaveShape) -> Unit,
    onRequestMic: () -> Unit,
    onToggleTone: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenStudioSheet: () -> Unit,
    onOpenKaraoke: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        // Full-bleed rainbow sinusoidal canvas + LED VU meter
        RainbowWaveCanvas(
            audioFrame = state.audioFrame,
            config = state.config,
            palette = palette,
        )
        VuMeterOverlay(
            audioFrame = state.audioFrame,
            config = state.config,
            palette = palette,
        )

        if (!state.config.showHud || state.isFullscreen) {
            Surface(
                modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                color = Color.Black.copy(alpha = 0.65f),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(
                    text = state.audioFrame.signalOrigin.label,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
        }

        // Subtle tap-to-exit overlay button when fullscreen
        if (state.isFullscreen) {
            IconButton(
                onClick = onToggleFullscreen,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.5f))
                    .testTag("exit_fullscreen_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.FullscreenExit,
                    contentDescription = stringResource(R.string.cd_toggle_fullscreen),
                    tint = Color.White,
                )
            }
        }

        AnimatedVisibility(
            visible = !state.isFullscreen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top telemetry HUD
                if (state.config.showHud) {
                    StageHeaderHud(
                        state = state,
                        palette = palette,
                        onOpenStudioSheet = onOpenStudioSheet,
                        onToggleFullscreen = onToggleFullscreen,
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        IconButton(
                            onClick = onToggleFullscreen,
                            modifier = Modifier.testTag("stage_fullscreen_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fullscreen,
                                contentDescription = stringResource(R.string.cd_toggle_fullscreen),
                                tint = palette.primaryAccent,
                            )
                        }
                        IconButton(
                            onClick = onOpenStudioSheet,
                            modifier = Modifier.testTag("stage_studio_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.cd_toggle_panel),
                                tint = palette.primaryAccent,
                            )
                        }
                    }
                }

                // Bottom controls: live mini lyric ticker + source/shape pills + transport bar
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Live mini karaoke lyric pill when playing a song with lyrics
                    if (state.activeLyricLine.isNotBlank() && state.config.audioSource == AudioSourceMode.PLAYER) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.48f),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .border(
                                    width = 1.dp,
                                    brush = Brush.horizontalGradient(palette.colors),
                                    shape = RoundedCornerShape(18.dp),
                                )
                                .clickable(onClick = onOpenKaraoke)
                                .testTag("stage_lyric_ticker"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lyrics,
                                    contentDescription = null,
                                    tint = palette.primaryAccent,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = state.activeLyricLine,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }

                    // Quick shape selector row
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(WaveShape.entries) { shape ->
                            val selected = state.config.shape == shape
                            Surface(
                                color = if (selected) {
                                    palette.primaryAccent.copy(alpha = 0.24f)
                                } else {
                                    Color.Black.copy(alpha = 0.45f)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) palette.primaryAccent else Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(14.dp),
                                    )
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectShape(shape) }
                                    .testTag("shape_chip_${shape.name.lowercase()}"),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                ) {
                                    Text(
                                        text = shape.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) palette.primaryAccent else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }

                    // Floating stage control bar
                    Surface(
                        color = Color(0xCC0D0F1B),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(24.dp),
                            ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Load MP3/WAV
                            IconButton(
                                onClick = onOpenAudioPicker,
                                modifier = Modifier.testTag("stage_import_audio_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AudioFile,
                                    contentDescription = stringResource(R.string.cd_import_audio),
                                    tint = palette.tertiaryAccent,
                                )
                            }

                            // Mic toggle
                            val micSelected = state.config.audioSource == AudioSourceMode.MICROPHONE
                            IconButton(
                                onClick = {
                                    if (micSelected) {
                                        onSelectSource(AudioSourceMode.PLAYER)
                                    } else {
                                        onRequestMic()
                                    }
                                },
                                modifier = Modifier.testTag("stage_mic_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = stringResource(R.string.cd_mic_button),
                                    tint = if (micSelected) palette.secondaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            // Center Play/Pause button
                            FilledIconButton(
                                onClick = onTogglePlayPause,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = palette.primaryAccent,
                                    contentColor = Color.Black,
                                ),
                                modifier = Modifier
                                    .size(52.dp)
                                    .testTag("stage_play_pause_button"),
                            ) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_play_pause),
                                    modifier = Modifier.size(30.dp),
                                )
                            }

                            // Audible sine tone toggle
                            IconButton(
                                onClick = onToggleTone,
                                modifier = Modifier.testTag("stage_tone_toggle_button"),
                            ) {
                                Icon(
                                    imageVector = if (state.config.audibleTone) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                                    contentDescription = stringResource(R.string.cd_toggle_tone),
                                    tint = if (state.config.audibleTone) palette.primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            // Studio customization drawer
                            IconButton(
                                onClick = onOpenStudioSheet,
                                modifier = Modifier.testTag("stage_customize_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = stringResource(R.string.cd_toggle_panel),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StageHeaderHud(
    state: StudioUiState,
    palette: VisualizerPalette,
    onOpenStudioSheet: () -> Unit,
    onToggleFullscreen: () -> Unit,
) {
    Surface(
        color = Color(0xAA0C0E1A),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = palette.primaryAccent.copy(alpha = 0.25f),
                shape = RoundedCornerShape(20.dp),
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                AnimatedRainbowText(
                    text = stringResource(R.string.brand_header_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    colors = palette.colors,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.audioFrame.pitchHz > 0f) {
                        HudChip("${state.audioFrame.pitchHz.toInt()} Hz", palette.primaryAccent)
                        HudChip(state.audioFrame.noteName, palette.secondaryAccent)
                    }
                    if (state.audioFrame.signalOrigin.measured) {
                        HudChip("RMS ${state.audioFrame.peakDb.toInt()} dBFS", palette.tertiaryAccent)
                    }
                }
                Text(
                    text = state.audioFrame.signalOrigin.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.primaryAccent,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (state.config.audioSource == AudioSourceMode.PLAYER) {
                        "${state.activeTrack.format} • ${state.activeTrack.title}"
                    } else {
                        "Fuente: ${state.config.audioSource.label} • Paleta: ${palette.name}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Row {
                IconButton(
                    onClick = onToggleFullscreen,
                    modifier = Modifier.testTag("stage_fullscreen_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fullscreen,
                        contentDescription = stringResource(R.string.cd_toggle_fullscreen),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(
                    onClick = onOpenStudioSheet,
                    modifier = Modifier.testTag("stage_studio_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = stringResource(R.string.cd_toggle_panel),
                        tint = palette.primaryAccent,
                    )
                }
            }
        }
    }
}

@Composable
private fun HudChip(text: String, accent: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = accent,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(accent.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
