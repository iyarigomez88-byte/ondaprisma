package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.LrcParser
import com.example.model.VisualizerPalette
import com.example.viewmodel.StudioUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsEditorSheet(
    state: StudioUiState,
    palette: VisualizerPalette,
    onDismiss: () -> Unit,
    onSaveLyrics: (String) -> Unit,
    onImportLyricsFile: () -> Unit,
    onTogglePlayPause: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draftText by remember(state.activeTrack.id, state.activeTrack.rawLrc) {
        mutableStateOf(
            if (state.activeTrack.rawLrc.isNotBlank()) {
                state.activeTrack.rawLrc
            } else {
                LrcParser.formatToLrc(state.activeTrack.lyrics)
            }
        )
    }

    // Live Tap-to-Sync mode state
    var syncMode by remember { mutableStateOf(false) }
    var syncCursor by remember { mutableIntStateOf(0) }
    val plainLines = remember(draftText) {
        draftText.lines()
            .map { it.replace(Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]"""), "").trim() }
            .filter { it.isNotBlank() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Editor y sincronización LRC",
                        style = MaterialTheme.typography.headlineSmall,
                        color = palette.primaryAccent,
                    )
                    Text(
                        text = state.activeTrack.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("lyrics_editor_close"),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close_panel))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onImportLyricsFile,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("editor_import_lrc_button"),
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Importar .lrc/.txt")
                }
                OutlinedButton(
                    onClick = {
                        syncMode = !syncMode
                        syncCursor = 0
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("editor_toggle_sync_mode"),
                ) {
                    Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (syncMode) "Editar texto" else "Tap-to-Sync")
                }
            }

            if (syncMode) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Tiempo actual: ${LrcParser.formatTimestamp(state.positionMs)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.primaryAccent,
                        )
                        val currentLineText = plainLines.getOrNull(syncCursor)
                            ?: "Todas las líneas están marcadas. Pulsa Guardar."
                        Text(
                            text = currentLineText,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onTogglePlayPause,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                            ) {
                                Text(if (state.isPlaying) "Pausar audio" else "Reproducir audio")
                            }
                            Button(
                                onClick = {
                                    if (syncCursor in plainLines.indices) {
                                        val stamp = "[${LrcParser.formatTimestamp(state.positionMs)}]${plainLines[syncCursor]}"
                                        val updatedLines = draftText.lines().toMutableList()
                                        var plainIdx = 0
                                        for (i in updatedLines.indices) {
                                            val stripped = updatedLines[i]
                                                .replace(Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]"""), "")
                                                .trim()
                                            if (stripped.isNotBlank()) {
                                                if (plainIdx == syncCursor) {
                                                    updatedLines[i] = stamp
                                                    break
                                                }
                                                plainIdx++
                                            }
                                        }
                                        draftText = updatedLines.joinToString("\n")
                                        syncCursor++
                                    }
                                },
                                enabled = syncCursor < plainLines.size,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.secondaryAccent,
                                    contentColor = Color.Black,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("editor_mark_line_button"),
                            ) {
                                Text("Marcar (${(syncCursor + 1).coerceAtMost(plainLines.size)}/${plainLines.size})")
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    label = { Text("Letra (texto plano o formato [mm:ss.xx])") },
                    minLines = 8,
                    maxLines = 14,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lyrics_text_input"),
                )
            }

            Button(
                onClick = {
                    onSaveLyrics(draftText)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primaryAccent,
                    contentColor = Color.Black,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("lyrics_save_button"),
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Guardar letra en Karaoke")
            }
        }
    }
}
