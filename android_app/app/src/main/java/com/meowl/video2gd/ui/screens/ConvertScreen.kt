package com.meowl.video2gd.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meowl.video2gd.core.AppCatalog
import com.meowl.video2gd.core.GdvidConstants
import com.meowl.video2gd.core.S
import com.meowl.video2gd.ui.ConvertUiState
import com.meowl.video2gd.ui.MainViewModel
import com.meowl.video2gd.ui.components.SettingsGroupCard
import com.meowl.video2gd.ui.components.SettingsInsetDivider
import com.meowl.video2gd.ui.components.SettingsSectionHeader
import com.meowl.video2gd.ui.components.SettingsToggleRow
import com.meowl.video2gd.ui.theme.LocalMornyePalette
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConvertScreen(
    state: ConvertUiState,
    lang: String,
    vm: MainViewModel,
    onOpenExportedInViewer: (String) -> Unit,
) {
    val p = LocalMornyePalette.current
    val isEn = S.isEn(lang)
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uri: Uri? = if (res.resultCode == Activity.RESULT_OK) res.data?.data else null
        if (uri != null) vm.onVideoPicked(uri)
    }

    fun launchChooserForVideo() {
        val getContent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
        }
        val chooser = Intent.createChooser(
            getContent,
            if (isEn) "Choose Video with..." else "Elegir Video con...",
        )
        videoPicker.launch(chooser)
    }

    var presetMenuOpen by remember { mutableStateOf(false) }
    var objMenuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
    ) {
        Text(
            text = if (isEn) "Video2GD Converter" else "Conversor Video2GD",
            color = p.textPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
        )

        SettingsGroupCard {
            Column(modifier = Modifier.padding(16.dp)) {
                Button(
                    onClick = ::launchChooserForVideo,
                    enabled = !state.busy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Rounded.Movie, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isEn) "Choose Video (.mp4 / .mkv / .gif)" else "Elegir Video (.mp4 / .mkv / .gif)",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(10.dp))
                val info = state.videoInfo
                Text(
                    text = if (info == null) {
                        if (isEn) "No video selected" else "Ningún video seleccionado"
                    } else {
                        val aud = if (info.hasAudio) (if (isEn) "with audio" else "con audio") else (if (isEn) "no audio" else "sin audio")
                        "${info.displayName} (${info.width}×${info.height}, ${String.format(Locale.US, "%.1f", info.fps)} fps, ${String.format(Locale.US, "%.2f", info.durationSec)}s, $aud)"
                    },
                    color = if (info == null) p.textSecondary else p.textPrimary,
                    fontSize = 13.sp,
                )
            }
        }

        SettingsSectionHeader(if (isEn) "LEVEL & TRIM" else "NIVEL Y RECORTE")
        SettingsGroupCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = state.levelName,
                    onValueChange = { txt -> vm.updateConvertField { it.copy(levelName = txt) } },
                    label = { Text(if (isEn) "Level name" else "Nombre del nivel") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = state.startSecStr,
                        onValueChange = { txt -> vm.updateConvertField { it.copy(startSecStr = txt) } },
                        label = { Text(if (isEn) "Start (s)" else "Inicio (s)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = state.endSecStr,
                        onValueChange = { txt -> vm.updateConvertField { it.copy(endSecStr = txt) } },
                        label = { Text(if (isEn) "End (s)" else "Fin (s)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        SettingsSectionHeader(if (isEn) "PRESET & MODE" else "PRESET Y MODO")
        SettingsGroupCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val curPreset = AppCatalog.presets.find { it.key == state.selectedPresetKey } ?: AppCatalog.presets[2]
                BoxDropdownButton(
                    title = if (isEn) "Quick preset" else "Preset rápido",
                    value = if (isEn) curPreset.labelEn else curPreset.labelEs,
                    onClick = { presetMenuOpen = true },
                )
                DropdownMenu(expanded = presetMenuOpen, onDismissRequest = { presetMenuOpen = false }) {
                    AppCatalog.presets.forEach { preset ->
                        DropdownMenuItem(
                            text = { Text(if (isEn) preset.labelEn else preset.labelEs) },
                            onClick = {
                                presetMenuOpen = false
                                vm.applyPreset(preset)
                            },
                        )
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 1, 2).forEach { modeId ->
                        val selected = state.mode == modeId
                        FilterChip(
                            selected = selected,
                            onClick = { vm.updateConvertField { it.copy(mode = modeId) } },
                            label = { Text(S.modeLabel(lang, modeId)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = p.accent.copy(alpha = 0.22f),
                                selectedLabelColor = p.accent,
                            ),
                        )
                    }
                }
            }
        }

        SettingsSectionHeader(if (isEn) "RESOLUTION & ASPECT FIT" else "RESOLUCIÓN Y AJUSTE")
        SettingsGroupCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.widthStr,
                        onValueChange = { txt -> vm.updateConvertField { it.copy(widthStr = txt) } },
                        label = { Text(if (isEn) "Width" else "Ancho") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = state.heightStr,
                        onValueChange = { txt -> vm.updateConvertField { it.copy(heightStr = txt) } },
                        label = { Text(if (isEn) "Height" else "Alto") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = state.fpsStr,
                        onValueChange = { txt -> vm.updateConvertField { it.copy(fpsStr = txt) } },
                        label = { Text("FPS") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.9f),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("contain", "cover", "stretch").forEach { f ->
                            FilterChip(
                                selected = state.fitMode == f,
                                onClick = { vm.updateConvertField { it.copy(fitMode = f) } },
                                label = { Text(S.fitLabel(lang, f), fontSize = 12.sp) },
                            )
                        }
                    }
                    TextButton(onClick = { vm.autoAspectHeight() }) {
                        Icon(Icons.Rounded.AspectRatio, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Auto")
                    }
                }
            }
        }

        SettingsSectionHeader(if (isEn) "GD OBJECT & OPTIONS" else "OBJETO GD Y OPCIONES")
        SettingsGroupCard {
            val curObj = AppCatalog.gdObjects.find { it.first == state.pixelObjectId }
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BoxDropdownButton(
                    title = if (isEn) "Pixel Object" else "Item GD para píxeles",
                    value = if (curObj != null) {
                        if (isEn) curObj.third else curObj.second
                    } else {
                        "Custom ID ${state.pixelObjectId}"
                    },
                    onClick = { objMenuOpen = true },
                )
                DropdownMenu(expanded = objMenuOpen, onDismissRequest = { objMenuOpen = false }) {
                    AppCatalog.gdObjects.forEach { (id, esName, enName) ->
                        DropdownMenuItem(
                            text = { Text(if (isEn) enName else esName) },
                            onClick = {
                                objMenuOpen = false
                                vm.updateConvertField { it.copy(pixelObjectId = id) }
                            },
                        )
                    }
                }

                if (state.mode == GdvidConstants.MODE_VANILLA_RGB) {
                    Text(
                        text = if (isEn) "RGB Delta Threshold: ${state.deltaThreshold}" else "Umbral Delta RGB: ${state.deltaThreshold}",
                        color = p.textPrimary,
                        fontSize = 13.sp,
                    )
                    Slider(
                        value = state.deltaThreshold.toFloat(),
                        onValueChange = { v -> vm.updateConvertField { it.copy(deltaThreshold = v.toInt()) } },
                        valueRange = 0f..45f,
                    )
                }

                if (state.mode == GdvidConstants.MODE_VANILLA_RECTS) {
                    Text(
                        text = if (isEn) "Palette Colors: ${state.paletteSize}" else "Colores de paleta: ${state.paletteSize}",
                        color = p.textPrimary,
                        fontSize = 13.sp,
                    )
                    Slider(
                        value = state.paletteSize.toFloat(),
                        onValueChange = { v -> vm.updateConvertField { it.copy(paletteSize = v.toInt()) } },
                        valueRange = 2f..32f,
                        enabled = !state.bwMode,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.bwMode,
                            onClick = { vm.updateConvertField { it.copy(bwMode = !it.bwMode) } },
                            label = { Text(if (isEn) "B/W" else "B/N") },
                        )
                        FilterChip(
                            selected = state.skipBg,
                            onClick = { vm.updateConvertField { it.copy(skipBg = !it.skipBg) } },
                            label = { Text(if (isEn) "Optimize BG" else "Fondo") },
                        )
                        FilterChip(
                            selected = state.dither,
                            onClick = { vm.updateConvertField { it.copy(dither = !it.dither) } },
                            label = { Text("Dither") },
                        )
                    }
                }
            }
            SettingsInsetDivider()
            SettingsToggleRow(
                icon = Icons.Rounded.AudioFile,
                iconTint = p.accent,
                title = if (isEn) "Embed MP3 audio inside .gdvid" else "Incluir audio MP3 dentro del .gdvid",
                checked = state.includeAudio,
                showDivider = false,
                onCheckedChange = { chk -> vm.updateConvertField { it.copy(includeAudio = chk) } },
            )
        }

        state.report?.let { rep ->
            SettingsSectionHeader(if (isEn) "GD OBJECT ESTIMATOR" else "ESTIMADOR DE OBJETOS GD")
            SettingsGroupCard {
                val sevColor = when (rep.severity) {
                    "green" -> p.success
                    "yellow" -> p.warning
                    else -> p.danger
                }
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.GridView, contentDescription = null, tint = sevColor, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(rep.statusLabel, color = sevColor, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                    Text(
                        text = if (isEn) {
                            "Screen: ${rep.screenObjects} | Triggers: ${rep.triggerObjects} | Total: ${rep.totalObjects}\nColor Channels: ${rep.colorChannelsUsed} | Group IDs: ${rep.groupIdsUsed} | Est. .gdvid: ${String.format(Locale.US, "%.1f", rep.estimatedGdvidKb)} KB"
                        } else {
                            "Pantalla: ${rep.screenObjects} | Triggers: ${rep.triggerObjects} | Total: ${rep.totalObjects}\nCanales Color: ${rep.colorChannelsUsed} | Group IDs: ${rep.groupIdsUsed} | Tam. est.: ${String.format(Locale.US, "%.1f", rep.estimatedGdvidKb)} KB"
                        },
                        color = p.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Button(
                onClick = { vm.exportGdvid() },
                enabled = !state.busy && state.videoInfo != null,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isEn) "Convert & Export .gdvid" else "Convertir y Exportar .gdvid",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (state.busy) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { state.progress },
                    color = p.accent,
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                )
            }

            if (state.statusText.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(state.statusText, color = p.textSecondary, fontSize = 12.sp)
            }

            state.lastExportedPath?.let { outPath ->
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { onOpenExportedInViewer(outPath) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isEn) "Preview in .gdvid Viewer" else "Previsualizar en Visor .gdvid")
                }
            }
        }
    }
}

@Composable
private fun BoxDropdownButton(
    title: String,
    value: String,
    onClick: () -> Unit,
) {
    val p = LocalMornyePalette.current
    Surface(
        onClick = onClick,
        color = p.elevatedCard,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Icon(Icons.Rounded.Tune, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = p.textSecondary, fontSize = 11.sp)
                Text(value, color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = p.textSecondary, modifier = Modifier.size(18.dp))
        }
    }
}
