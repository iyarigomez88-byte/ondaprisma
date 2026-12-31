package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import kotlinx.coroutines.delay
import com.example.model.AppTab
import com.example.model.BuiltInPalettes
import com.example.ui.components.AnimatedRainbowText
import com.example.ui.components.LyricsEditorSheet
import com.example.ui.components.StudioControlSheet
import com.example.ui.screens.KaraokeScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.VisualizerScreen
import com.example.ui.theme.OndaPrismaTheme
import com.example.viewmodel.OndaPrismaViewModel

@Composable
fun OndaPrismaApp(
    viewModel: OndaPrismaViewModel,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = remember(state.config.paletteId, state.config.customLowColor, state.config.customMidColor, state.config.customHighColor) {
        BuiltInPalettes.resolve(state.config)
    }
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var micRequestForKaraoke by remember { mutableStateOf(false) }
    var showBrandSplash by remember { mutableStateOf(true) }
    var aiConsentTrackId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.syncInitialMicPermission(hasMic)
        delay(2200L)
        showBrandSplash = false
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    // Back gesture returns from fullscreen or secondary tabs to Reproductor (first tab)
    BackHandler(enabled = state.isFullscreen || state.activeTab != AppTab.PLAYER) {
        if (state.isFullscreen) {
            viewModel.toggleFullscreen()
        } else {
            viewModel.selectTab(AppTab.PLAYER)
        }
    }

    // Zero-permission SAF multi-file local audio picker for MP3, WAV, M4A, OGG, FLAC
    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                } catch (_: Exception) {
                }
            }
            viewModel.importAudioUris(uris)
        }
    }

    // Zero-permission SAF lyrics picker (.lrc / .txt)
    val lyricsPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLyricsUri(uri)
        }
    }

    // Runtime RECORD_AUDIO permission request for live mic visualizer & karaoke monitor
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onMicPermissionResult(granted = granted, forKaraoke = micRequestForKaraoke)
    }

    fun ensureMicPermission(forKaraoke: Boolean) {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            viewModel.onMicPermissionResult(granted = true, forKaraoke = forKaraoke)
        } else {
            micRequestForKaraoke = forKaraoke
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    OndaPrismaTheme(
        primaryAccent = palette.primaryAccent,
        secondaryAccent = palette.secondaryAccent,
        tertiaryAccent = palette.tertiaryAccent,
    ) {
        val consentTrack = state.tracks.firstOrNull { it.id == aiConsentTrackId }
        if (consentTrack != null) {
            AlertDialog(
                onDismissRequest = { aiConsentTrackId = null },
                title = { Text("Auto-sync con Gemini") },
                text = { Text("Se enviará el audio local completo de «${consentTrack.title}» (máx. 12 MiB) y, si existe, su letra a Firebase AI/Gemini. Se intentará alinear la letra o transcribir solo lo audible. Usa archivos que tengas autorización para procesar. Los tiempos son estimados; una respuesta inválida no reemplazará tu letra. Puede consumir datos o cuota.") },
                confirmButton = {
                    TextButton(
                        enabled = state.activeTrackId == consentTrack.id && !state.lyricsAiBanner.isGenerating,
                        onClick = {
                            aiConsentTrackId = null
                            viewModel.requestAiLyricsForActiveTrack(consentTrack.id)
                        },
                    ) { Text("Autorizar y sincronizar") }
                },
                dismissButton = { TextButton(onClick = { aiConsentTrackId = null }) { Text("Cancelar") } },
            )
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = palette.backgroundBase,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useRail && !state.isFullscreen) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xEE090B14))
                                .navigationBarsPadding(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            NavigationBar(
                                containerColor = Color.Transparent,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                windowInsets = WindowInsets(0, 0, 0, 0),
                            ) {
                                AppTab.entries.forEach { tab ->
                                    val selected = state.activeTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = {
                                            Icon(
                                                imageVector = tabIcon(tab, selected),
                                                contentDescription = tab.label,
                                            )
                                        },
                                        label = { Text(tab.label) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = Color.Black,
                                            selectedTextColor = palette.primaryAccent,
                                            indicatorColor = palette.primaryAccent,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        ),
                                        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                                    )
                                }
                            }
                            AnimatedRainbowText(
                                text = stringResource(R.string.brand_header_subtitle),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.5.sp,
                                ),
                                colors = palette.colors,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .padding(bottom = 6.dp)
                                    .testTag("footer_brand_credit"),
                            )
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useRail && !state.isFullscreen) {
                        NavigationRail(
                            containerColor = Color(0xEE090B14),
                            modifier = Modifier.fillMaxHeight(),
                        ) {
                            AppTab.entries.forEach { tab ->
                                val selected = state.activeTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = {
                                        Icon(
                                            imageVector = tabIcon(tab, selected),
                                            contentDescription = tab.label,
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}"),
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (state.activeTab) {
                            AppTab.STAGE -> VisualizerScreen(
                                state = state,
                                palette = palette,
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onOpenAudioPicker = {
                                    audioPickerLauncher.launch(arrayOf("audio/*", "text/*", "application/octet-stream"))
                                },
                                onSelectSource = viewModel::setAudioSource,
                                onSelectShape = viewModel::setWaveShape,
                                onRequestMic = { ensureMicPermission(forKaraoke = false) },
                                onToggleTone = {
                                    viewModel.updateConfig { it.copy(audibleTone = !it.audibleTone) }
                                },
                                onToggleFullscreen = viewModel::toggleFullscreen,
                                onOpenStudioSheet = { viewModel.setStudioSheetVisible(true) },
                                onOpenKaraoke = { viewModel.selectTab(AppTab.KARAOKE) },
                            )

                            AppTab.PLAYER -> PlayerScreen(
                                state = state,
                                palette = palette,
                                onImportAudio = {
                                    audioPickerLauncher.launch(arrayOf("audio/*", "text/*", "application/octet-stream"))
                                },
                                onPlayTrack = viewModel::playTrack,
                                onRemoveTrack = viewModel::removeTrack,
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onSkipNext = viewModel::skipNext,
                                onSkipPrevious = viewModel::skipPrevious,
                                onSeekFraction = { frac ->
                                    viewModel.seekTo((frac * state.durationMs).toLong())
                                },
                                onCycleLoop = viewModel::cycleLoopMode,
                                onToggleShuffle = viewModel::toggleShuffle,
                                onVolumeChange = viewModel::setVolume,
                                onSpeedChange = viewModel::setPlaybackSpeed,
                                onOpenKaraoke = { viewModel.selectTab(AppTab.KARAOKE) },
                                onRetryAiLyrics = { aiConsentTrackId = state.activeTrack.id },
                                onDismissAiBanner = viewModel::dismissLyricsAiNotice,
                            )

                            AppTab.KARAOKE -> KaraokeScreen(
                                state = state,
                                palette = palette,
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onSeekToMs = viewModel::seekToLyric,
                                onImportLyrics = {
                                    lyricsPickerLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
                                },
                                onOpenEditor = { viewModel.setLyricsEditorVisible(true) },
                                onRequestAiLyrics = { aiConsentTrackId = state.activeTrack.id },
                                onDismissAiBanner = viewModel::dismissLyricsAiNotice,
                                onToggleVocalMic = {
                                    if (state.karaokeVocalMonitor) {
                                        viewModel.toggleKaraokeVocalMonitor()
                                    } else {
                                        ensureMicPermission(forKaraoke = true)
                                    }
                                },
                                onAdjustOffset = viewModel::adjustLyricOffset,
                                onResetOffset = viewModel::resetLyricOffset,
                                onAdjustFontScale = viewModel::adjustKaraokeFontScale,
                            )
                        }
                        if (useRail && !state.isFullscreen) {
                            AnimatedRainbowText(
                                text = stringResource(R.string.brand_header_subtitle),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.5.sp,
                                ),
                                colors = palette.colors,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 8.dp)
                                    .testTag("footer_brand_credit_rail"),
                            )
                        }
                    }
                }
            }

            if (state.showStudioSheet) {
                StudioControlSheet(
                    state = state,
                    palette = palette,
                    onDismiss = { viewModel.setStudioSheetVisible(false) },
                    onUpdateConfig = viewModel::updateConfig,
                    onRequestMic = { ensureMicPermission(forKaraoke = false) },
                    onSavePreset = viewModel::saveCurrentPreset,
                    onApplyPreset = viewModel::applyPreset,
                    onDeletePreset = viewModel::deletePreset,
                    onReset = viewModel::resetVisualizer,
                )
            }

            if (state.showLyricsEditor) {
                LyricsEditorSheet(
                    state = state,
                    palette = palette,
                    onDismiss = { viewModel.setLyricsEditorVisible(false) },
                    onSaveLyrics = viewModel::updateActiveTrackLyrics,
                    onImportLyricsFile = {
                        lyricsPickerLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
                    },
                    onTogglePlayPause = viewModel::togglePlayPause,
                )
            }

            AnimatedVisibility(
                visible = showBrandSplash,
                enter = fadeIn(animationSpec = tween(250)),
                exit = fadeOut(animationSpec = tween(450)),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    palette.primaryAccent.copy(alpha = 0.22f),
                                    palette.backgroundGlow.copy(alpha = 0.65f),
                                    palette.backgroundBase,
                                )
                            )
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { showBrandSplash = false }
                        .testTag("brand_splash_overlay"),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 32.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(120.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Brush.horizontalGradient(palette.colors)),
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        AnimatedRainbowText(
                            text = stringResource(R.string.splash_brand_title),
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            colors = palette.colors,
                            cycleDurationMs = 2800,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.splash_brand_subtitle),
                            style = MaterialTheme.typography.titleSmall.copy(
                                letterSpacing = 1.4.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.STAGE -> if (selected) Icons.Rounded.GraphicEq else Icons.Outlined.GraphicEq
    AppTab.PLAYER -> if (selected) Icons.Rounded.LibraryMusic else Icons.Outlined.LibraryMusic
    AppTab.KARAOKE -> if (selected) Icons.Rounded.Lyrics else Icons.Outlined.Lyrics
}
