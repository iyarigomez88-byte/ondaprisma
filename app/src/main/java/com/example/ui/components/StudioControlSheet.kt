package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AudioSourceMode
import com.example.model.BackgroundStyle
import com.example.model.BuiltInPalettes
import com.example.model.SavedPreset
import com.example.model.VisualizerConfig
import com.example.model.VisualizerPalette
import com.example.model.VuColorMode
import com.example.model.VuLayout
import com.example.model.WaveShape
import com.example.viewmodel.StudioUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StudioControlSheet(
    state: StudioUiState,
    palette: VisualizerPalette,
    onDismiss: () -> Unit,
    onUpdateConfig: ((VisualizerConfig) -> VisualizerConfig) -> Unit,
    onRequestMic: () -> Unit,
    onSavePreset: (String) -> Unit,
    onApplyPreset: (SavedPreset) -> Unit,
    onDeletePreset: (String) -> Unit,
    onReset: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Forma", "Paleta", "Vúmetro", "Audio")
    val config = state.config

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Estudio OndaPrisma",
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.primaryAccent,
                )
                Row {
                    IconButton(
                        onClick = onReset,
                        modifier = Modifier.testTag("studio_reset_button"),
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = stringResource(R.string.action_reset))
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("studio_close_button"),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close_panel))
                    }
                }
            }

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
                contentColor = palette.primaryAccent,
            ) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(title, style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier.testTag("studio_tab_$idx"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (selectedTab) {
                    0 -> ShapeControlsTab(config, palette, onUpdateConfig)
                    1 -> PaletteAndPresetsTab(
                        config = config,
                        palette = palette,
                        presets = state.presets,
                        onUpdateConfig = onUpdateConfig,
                        onSavePreset = onSavePreset,
                        onApplyPreset = onApplyPreset,
                        onDeletePreset = onDeletePreset,
                    )
                    2 -> VuMeterControlsTab(config, palette, onUpdateConfig)
                    3 -> AudioControlsTab(config, palette, onUpdateConfig, onRequestMic)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShapeControlsTab(
    config: VisualizerConfig,
    palette: VisualizerPalette,
    onUpdateConfig: ((VisualizerConfig) -> VisualizerConfig) -> Unit,
) {
    SectionTitle("Forma de la onda")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WaveShape.entries.forEach { shape ->
            FilterChip(
                selected = config.shape == shape,
                onClick = { onUpdateConfig { it.copy(shape = shape) } },
                label = { Text(shape.label) },
                modifier = Modifier.height(48.dp),
            )
        }
    }

    SectionTitle("Fondo del escenario")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BackgroundStyle.entries.forEach { style ->
            FilterChip(
                selected = config.backgroundStyle == style,
                onClick = { onUpdateConfig { it.copy(backgroundStyle = style) } },
                label = { Text(style.label) },
                modifier = Modifier.height(48.dp),
            )
        }
    }

    LabeledSlider("Estela luminosa", config.trailLength, 0f..1f, "${(config.trailLength * 100).toInt()}%", palette) { v ->
        onUpdateConfig { it.copy(trailLength = v) }
    }
    LabeledSlider("Brillo neón", config.glowIntensity, 0f..1.4f, "${(config.glowIntensity * 100).toInt()}%", palette) { v ->
        onUpdateConfig { it.copy(glowIntensity = v) }
    }
    LabeledSlider("Grosor línea", config.lineThickness, 1.2f..8f, "${"%.1f".format(config.lineThickness)} dp", palette) { v ->
        onUpdateConfig { it.copy(lineThickness = v) }
    }
    LabeledSlider("Rotación", config.rotationSpeed, 0f..1.2f, "${(config.rotationSpeed * 100).toInt()}%", palette) { v ->
        onUpdateConfig { it.copy(rotationSpeed = v) }
    }

    ToggleRow("Espejo simétrico", config.mirrorWave) { checked ->
        onUpdateConfig { it.copy(mirrorWave = checked) }
    }
    ToggleRow("Pulso de beat", config.beatPulse) { checked ->
        onUpdateConfig { it.copy(beatPulse = checked) }
    }
    ToggleRow("Mostrar HUD técnico", config.showHud) { checked ->
        onUpdateConfig { it.copy(showHud = checked) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaletteAndPresetsTab(
    config: VisualizerConfig,
    palette: VisualizerPalette,
    presets: List<SavedPreset>,
    onUpdateConfig: ((VisualizerConfig) -> VisualizerConfig) -> Unit,
    onSavePreset: (String) -> Unit,
    onApplyPreset: (SavedPreset) -> Unit,
    onDeletePreset: (String) -> Unit,
) {
    var presetName by remember { mutableStateOf("") }

    SectionTitle("Paletas cromáticas")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BuiltInPalettes.all.forEach { pal ->
            val selected = config.paletteId == pal.id
            Surface(
                color = if (selected) pal.primaryAccent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .height(48.dp)
                    .border(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) pal.primaryAccent else Color.White.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(14.dp),
                    )
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onUpdateConfig { it.copy(paletteId = pal.id) } }
                    .testTag("palette_chip_${pal.id}"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 24.dp, height = 10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Brush.horizontalGradient(pal.colors))
                    )
                    Text(
                        text = pal.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) pal.primaryAccent else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    // Custom 3-stop swatches
    SectionTitle("Paleta personalizada")
    val swatchOptions = listOf(
        Color(0xFFFF1744), Color(0xFFFF6D00), Color(0xFFFFD600),
        Color(0xFF00E676), Color(0xFF00E5FF), Color(0xFF7B2FF7), Color(0xFFFF2E93),
    )
    ColorStopRow("Graves", swatchOptions, config.customLowColor) { col ->
        onUpdateConfig { it.copy(paletteId = "custom", customLowColor = col) }
    }
    ColorStopRow("Medios", swatchOptions, config.customMidColor) { col ->
        onUpdateConfig { it.copy(paletteId = "custom", customMidColor = col) }
    }
    ColorStopRow("Agudos", swatchOptions, config.customHighColor) { col ->
        onUpdateConfig { it.copy(paletteId = "custom", customHighColor = col) }
    }

    SectionTitle("Guardar escena actual")
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = presetName,
            onValueChange = { presetName = it },
            placeholder = { Text("Nombre de escena...") },
            singleLine = true,
            modifier = Modifier
                .weight(1f)
                .testTag("preset_name_input"),
        )
        Button(
            onClick = {
                onSavePreset(presetName)
                presetName = ""
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.primaryAccent,
                contentColor = Color.Black,
            ),
            modifier = Modifier
                .height(48.dp)
                .testTag("save_preset_button"),
        ) {
            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Guardar")
        }
    }

    SectionTitle("Escenas guardadas")
    presets.forEach { preset ->
        val pPal = BuiltInPalettes.resolve(preset.config)
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { onApplyPreset(preset) },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 28.dp, height = 14.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(Brush.horizontalGradient(pPal.colors))
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(preset.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${preset.config.shape.label} • ${pPal.name} • ${preset.config.vuLayout.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = { onDeletePreset(preset.id) },
                    modifier = Modifier.testTag("delete_preset_${preset.id}"),
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_preset),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorStopRow(
    label: String,
    swatches: List<Color>,
    selectedArgb: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp))
        swatches.forEach { color ->
            val isSelected = color.toArgb() == selectedArgb
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(
                        width = if (isSelected) 3.dp else 1.dp,
                        color = if (isSelected) Color.White else Color.Black.copy(alpha = 0.4f),
                        shape = CircleShape,
                    )
                    .clickable { onSelect(color.toArgb()) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VuMeterControlsTab(
    config: VisualizerConfig,
    palette: VisualizerPalette,
    onUpdateConfig: ((VisualizerConfig) -> VisualizerConfig) -> Unit,
) {
    ToggleRow("Mostrar vúmetro LED", config.vuEnabled) { checked ->
        onUpdateConfig { it.copy(vuEnabled = checked) }
    }

    SectionTitle("Estilo de vúmetro")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VuLayout.entries.forEach { layout ->
            FilterChip(
                selected = config.vuLayout == layout,
                onClick = { onUpdateConfig { it.copy(vuLayout = layout) } },
                label = { Text(layout.label) },
                modifier = Modifier.height(48.dp),
            )
        }
    }

    SectionTitle("Color de segmentos")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VuColorMode.entries.forEach { mode ->
            FilterChip(
                selected = config.vuColorMode == mode,
                onClick = { onUpdateConfig { it.copy(vuColorMode = mode) } },
                label = { Text(mode.label) },
                modifier = Modifier.height(48.dp),
            )
        }
    }

    LabeledSlider("Segmentos LED", config.vuSegments.toFloat(), 8f..30f, "${config.vuSegments}", palette) { v ->
        onUpdateConfig { it.copy(vuSegments = v.toInt()) }
    }
    LabeledSlider("Separación LED", config.vuGapDp, 1f..7f, "${"%.1f".format(config.vuGapDp)} dp", palette) { v ->
        onUpdateConfig { it.copy(vuGapDp = v) }
    }
    LabeledSlider("Brillo de LEDs", config.vuGlow, 0f..1.2f, "${(config.vuGlow * 100).toInt()}%", palette) { v ->
        onUpdateConfig { it.copy(vuGlow = v) }
    }
    ToggleRow("Retención de pico", config.vuPeakHold) { checked ->
        onUpdateConfig { it.copy(vuPeakHold = checked) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudioControlsTab(
    config: VisualizerConfig,
    palette: VisualizerPalette,
    onUpdateConfig: ((VisualizerConfig) -> VisualizerConfig) -> Unit,
    onRequestMic: () -> Unit,
) {
    SectionTitle("Fuente de onda")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AudioSourceMode.entries.forEach { mode ->
            FilterChip(
                selected = config.audioSource == mode,
                onClick = {
                    if (mode == AudioSourceMode.MICROPHONE) {
                        onRequestMic()
                    } else {
                        onUpdateConfig { it.copy(audioSource = mode) }
                    }
                },
                label = { Text(mode.label) },
                modifier = Modifier.height(48.dp),
            )
        }
    }

    ToggleRow("Tono sinusoidal audible (Seno/Barrido/Acorde)", config.audibleTone) { checked ->
        onUpdateConfig { it.copy(audibleTone = checked) }
    }
    LabeledSlider("Frecuencia", config.sineFrequencyHz, 80f..880f, "${config.sineFrequencyHz.toInt()} Hz", palette) { v ->
        onUpdateConfig { it.copy(sineFrequencyHz = v) }
    }
    LabeledSlider("Amplitud", config.sineAmplitude, 0.1f..1f, "${(config.sineAmplitude * 100).toInt()}%", palette) { v ->
        onUpdateConfig { it.copy(sineAmplitude = v) }
    }
    LabeledSlider("Armónicos", config.harmonics, 0f..1f, "${(config.harmonics * 100).toInt()}%", palette) { v ->
        onUpdateConfig { it.copy(harmonics = v) }
    }
    LabeledSlider("Velocidad onda", config.sweepSpeed, 0.05f..1.5f, "${"%.2f".format(config.sweepSpeed)}x", palette) { v ->
        onUpdateConfig { it.copy(sweepSpeed = v) }
    }
    LabeledSlider("Sensibilidad", config.reactivity, 0.4f..2.2f, "${"%.1f".format(config.reactivity)}x", palette) { v ->
        onUpdateConfig { it.copy(reactivity = v) }
    }
    ToggleRow("Ganancia inteligente", config.smartGain) { checked ->
        onUpdateConfig { it.copy(smartGain = checked) }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    readout: String,
    palette: VisualizerPalette,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(readout, style = MaterialTheme.typography.labelMedium, color = palette.primaryAccent)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = palette.primaryAccent,
                activeTrackColor = palette.primaryAccent,
            ),
        )
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable { onCheckedChange(!checked) },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
