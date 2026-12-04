package com.meowl.video2gd.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meowl.video2gd.core.S
import com.meowl.video2gd.ui.GeodeInstallerUiState
import com.meowl.video2gd.ui.MainViewModel
import com.meowl.video2gd.ui.PermissionSnapshot
import com.meowl.video2gd.ui.components.SettingsGroupCard
import com.meowl.video2gd.ui.components.SettingsSectionHeader
import com.meowl.video2gd.ui.theme.LocalMornyePalette

@Composable
fun GeodeInstallerScreen(
    state: GeodeInstallerUiState,
    modsDirPath: String,
    perms: PermissionSnapshot,
    lang: String,
    vm: MainViewModel,
    onRequestAllFilesPermission: () -> Unit,
) {
    val p = LocalMornyePalette.current
    val isEn = S.isEn(lang)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
    ) {
        Text(
            text = if (isEn) "Geode Auto-Installer" else "Autoinstalador Geode",
            color = p.textPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
        )

        if (!perms.allFilesGranted) {
            SettingsGroupCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = p.warning)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isEn) "\"All files access\" required" else "Permiso \"Acceso a todos los archivos\" requerido",
                            color = p.warning,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                        )
                    }
                    Text(
                        text = if (isEn) {
                            "Android 11+ requires All Files Access so Video2GD can write meowl.video2gd.geode directly into Geode's mods folder."
                        } else {
                            "Android 11+ requiere Acceso a todos los archivos para guardar meowl.video2gd.geode directamente en la carpeta de mods de Geode."
                        },
                        color = p.textSecondary,
                        fontSize = 12.sp,
                    )
                    Button(
                        onClick = onRequestAllFilesPermission,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = p.warning),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (isEn) "Grant All Files Access" else "Permitir Acceso a Archivos", color = p.onAccent)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        SettingsGroupCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = p.accent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Extension,
                            contentDescription = null,
                            tint = p.accent,
                            modifier = Modifier.padding(10.dp).size(26.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("meowl.video2gd.geode", color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        val installedVer = state.installedMod.version
                        val statusStr = if (state.installedMod.exists) {
                            if (isEn) "Installed: ${installedVer ?: "unknown"} (${state.installedMod.sizeBytes / 1024} KB)"
                            else "Instalado: ${installedVer ?: "desconocida"} (${state.installedMod.sizeBytes / 1024} KB)"
                        } else {
                            if (isEn) "Not installed yet" else "Aún no instalado"
                        }
                        Text(
                            text = statusStr,
                            color = if (state.installedMod.exists) p.success else p.textSecondary,
                            fontSize = 13.sp,
                        )
                    }
                    if (state.installedMod.exists) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = p.success)
                    }
                }

                Text(
                    text = if (isEn) "Target folder:\n$modsDirPath" else "Ruta destino:\n$modsDirPath",
                    color = p.textSecondary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )

                state.latestRelease?.let { rel ->
                    Text(
                        text = if (isEn) {
                            "Latest GitHub Release: ${rel.tagName} (${rel.modSizeBytes / 1024} KB)"
                        } else {
                            "Última Release en GitHub: ${rel.tagName} (${rel.modSizeBytes / 1024} KB)"
                        },
                        color = p.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                Button(
                    onClick = { vm.downloadAndInstallLatestMod() },
                    enabled = !state.installing && perms.allFilesGranted,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isEn) "Download & Install Latest Release" else "Descargar e Instalar Última Release",
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                OutlinedButton(
                    onClick = { vm.checkLatestRelease() },
                    enabled = !state.checking && !state.installing,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isEn) "Check GitHub for Updates" else "Buscar Actualizaciones en GitHub")
                }

                if (state.installing) {
                    LinearProgressIndicator(
                        progress = { state.downloadProgress },
                        color = p.accent,
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                    )
                }

                state.statusMessage?.let { msg ->
                    Text(msg, color = p.success, fontSize = 12.sp)
                }
                state.error?.let { err ->
                    Text(err, color = p.danger, fontSize = 12.sp)
                }
            }
        }

        SettingsSectionHeader(if (isEn) "HOW TO USE ON ANDROID (GEODE)" else "GUÍA RÁPIDA EN ANDROID (GEODE)")
        SettingsGroupCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isEn) {
                        "1. Open Geode Launcher once so its game folders exist.\n" +
                            "2. Grant \"All files access\" in Settings and tap \"Download & Install Latest Release\" above.\n" +
                            "3. Launch Geometry Dash via Geode, go to Create -> My Levels and tap the blue Video2GD button on the left to pick your .gdvid file."
                    } else {
                        "1. Abre Geode Launcher al menos una vez para crear las carpetas del juego.\n" +
                            "2. Otorga \"Acceso a todos los archivos\" en Ajustes y pulsa \"Descargar e Instalar Última Release\" arriba.\n" +
                            "3. Abre Geometry Dash desde Geode, entra a Mis Niveles y pulsa el botón azul de Video2GD a la izquierda para elegir tu .gdvid."
                    },
                    color = p.textSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
        }
    }
}
