package com.meowl.video2gd.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meowl.video2gd.core.S
import com.meowl.video2gd.ui.MainViewModel
import com.meowl.video2gd.ui.ViewerUiState
import com.meowl.video2gd.ui.components.SettingsGroupCard
import com.meowl.video2gd.ui.components.SettingsSectionHeader
import com.meowl.video2gd.ui.theme.LocalMornyePalette
import java.util.Locale

@Composable
fun ViewerScreen(
    state: ViewerUiState,
    lang: String,
    vm: MainViewModel,
) {
    val p = LocalMornyePalette.current
    val isEn = S.isEn(lang)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) vm.openGdvidFromUri(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
    ) {
        Text(
            text = if (isEn) ".gdvid Viewer" else "Visor .gdvid",
            color = p.textPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
        )

        SettingsGroupCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isEn) "Open .gdvid File" else "Abrir Archivo .gdvid",
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                val gd = state.gdvid
                Text(
                    text = if (gd == null) {
                        if (isEn) "Select any .gdvid file to preview pixels and audio" else "Selecciona cualquier .gdvid para ver los píxeles y audio"
                    } else {
                        val aud = if (gd.audioMp3.isNotEmpty()) (if (isEn) "with audio" else "con audio") else (if (isEn) "no audio" else "sin audio")
                        "${state.fileName ?: gd.name} · ${gd.width}×${gd.height} @ ${String.format(Locale.US, "%.1f", gd.fps)} fps · ${gd.frameCount} frames · $aud"
                    },
                    color = if (gd == null) p.textSecondary else p.textPrimary,
                    fontSize = 13.sp,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        val gd = state.gdvid
        val aspect = if (gd != null && gd.height > 0) gd.width.toFloat() / gd.height.toFloat() else (16f / 9f)
        SettingsGroupCard {
            Column(modifier = Modifier.padding(14.dp)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect.coerceIn(0.45f, 2.4f))
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black),
                ) {
                    if (state.loading) {
                        CircularProgressIndicator(color = p.accent)
                    } else if (gd != null && state.decodedFrames.isNotEmpty()) {
                        val safeIdx = state.currentFrameIdx.coerceIn(0, state.decodedFrames.size - 1)
                        val rgb = state.decodedFrames[safeIdx]
                        val bmp = remember(gd, safeIdx) {
                            rgbBytesToBitmap(rgb, gd.width, gd.height).asImageBitmap()
                        }
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawImage(
                                image = bmp,
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                                filterQuality = FilterQuality.None,
                            )
                        }
                    } else {
                        Text(
                            text = state.error ?: (if (isEn) "No preview loaded" else "Sin vista previa"),
                            color = if (state.error != null) p.danger else p.textSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }

                if (gd != null && state.decodedFrames.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    val maxIdx = maxOf(1, state.decodedFrames.size - 1)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Button(
                            onClick = { vm.toggleViewerPlay() },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = p.accent),
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Slider(
                            value = state.currentFrameIdx.toFloat(),
                            onValueChange = { vm.seekViewerFrame(it.toInt()) },
                            valueRange = 0f..maxIdx.toFloat(),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${state.currentFrameIdx + 1}/${state.decodedFrames.size}",
                            color = p.textSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }

        state.gdvid?.let { loaded ->
            SettingsSectionHeader(if (isEn) "FILE DETAILS" else "DETALLES DEL ARCHIVO")
            SettingsGroupCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${S.modeLabel(lang, loaded.mode)} · Object ID ${loaded.pixelObjectId}",
                        color = p.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                    )
                    state.report?.let { rep ->
                        Text(
                            text = if (isEn) {
                                "Total GD Objects: ${rep.totalObjects} (${rep.screenObjects} screen + ${rep.triggerObjects} triggers)"
                            } else {
                                "Total Objetos GD: ${rep.totalObjects} (${rep.screenObjects} pantalla + ${rep.triggerObjects} triggers)"
                            },
                            color = p.textSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    if (loaded.audioMp3.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { vm.exportViewerMp3ToOutput() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.MusicNote, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (isEn) "Extract Embedded .mp3" else "Extraer .mp3 Embebido")
                        }
                    }
                }
            }
        }

        state.message?.let { msg ->
            Spacer(Modifier.height(10.dp))
            Text(
                text = msg,
                color = p.success,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}

private fun rgbBytesToBitmap(rgb: ByteArray, w: Int, h: Int): Bitmap {
    val px = IntArray(w * h)
    var src = 0
    for (i in px.indices) {
        if (src + 2 >= rgb.size) break
        val r = rgb[src++].toInt() and 0xFF
        val g = rgb[src++].toInt() and 0xFF
        val b = rgb[src++].toInt() and 0xFF
        px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
}
