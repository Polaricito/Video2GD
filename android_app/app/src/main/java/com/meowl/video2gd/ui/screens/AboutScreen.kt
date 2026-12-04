package com.meowl.video2gd.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PlayCircleFilled
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meowl.video2gd.BuildConfig
import com.meowl.video2gd.core.GeodeModInstaller
import com.meowl.video2gd.core.S
import com.meowl.video2gd.ui.GeodeInstallerUiState
import com.meowl.video2gd.ui.MainViewModel
import com.meowl.video2gd.ui.components.SettingsGroupCard
import com.meowl.video2gd.ui.components.SettingsInsetDivider
import com.meowl.video2gd.ui.components.SettingsNavRow
import com.meowl.video2gd.ui.components.SettingsSectionHeader
import com.meowl.video2gd.ui.theme.LocalMornyePalette

@Composable
fun AboutScreen(
    geodeState: GeodeInstallerUiState,
    lang: String,
    vm: MainViewModel,
    onBack: () -> Unit,
) {
    val p = LocalMornyePalette.current
    val isEn = S.isEn(lang)
    val context = LocalContext.current

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = p.textPrimary)
            }
            Text(
                text = if (isEn) "About" else "Acerca de",
                color = p.textPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        // Mornye-inspired App Header Card
        SettingsGroupCard {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(24.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(p.accent.copy(alpha = 0.18f)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircleFilled,
                        contentDescription = null,
                        tint = p.accent,
                        modifier = Modifier.size(44.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text("Video2GD", color = p.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Surface(
                    color = p.accent.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                        color = p.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (isEn) {
                        "Video converter, .gdvid previewer & Geode mod installer for Geometry Dash 2.2."
                    } else {
                        "Conversor de video, visor .gdvid y autoinstalador de Geode para Geometry Dash 2.2."
                    },
                    color = p.textSecondary,
                    fontSize = 13.sp,
                )
            }
        }

        SettingsSectionHeader(if (isEn) "APP & UPDATES" else "APLICACIÓN Y ACTUALIZACIONES")
        SettingsGroupCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = p.accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(if (isEn) "Version" else "Versión", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                        color = p.textSecondary,
                        fontSize = 12.sp,
                    )
                }
            }
            SettingsInsetDivider()
            val latestRel = geodeState.latestRelease
            val apkUpdateAvailable = latestRel != null &&
                GeodeModInstaller.isNewerVersion(latestRel.tagName, BuildConfig.VERSION_NAME) &&
                !latestRel.apkDownloadUrl.isNullOrBlank()

            SettingsNavRow(
                icon = Icons.Rounded.SystemUpdate,
                iconTint = if (apkUpdateAvailable) p.success else p.accent,
                title = if (apkUpdateAvailable) {
                    if (isEn) "Download update (${latestRel?.tagName})" else "Descargar actualización (${latestRel?.tagName})"
                } else {
                    if (isEn) "Check for updates" else "Buscar actualizaciones"
                },
                subtitle = geodeState.statusMessage ?: (if (isEn) "Checks GitHub Releases" else "Consulta GitHub Releases"),
                showDivider = false,
                onClick = {
                    if (apkUpdateAvailable && latestRel?.apkDownloadUrl != null) {
                        openUrl(latestRel.apkDownloadUrl)
                    } else {
                        vm.checkLatestRelease()
                    }
                },
            )
        }

        SettingsSectionHeader(if (isEn) "LINKS" else "ENLACES")
        SettingsGroupCard {
            SettingsNavRow(
                icon = Icons.Rounded.Code,
                iconTint = Color(0xFF64D2FF),
                title = if (isEn) "GitHub Repository" else "Repositorio en GitHub",
                subtitle = "github.com/Polaricito/Video2GD",
                onClick = { openUrl(GeodeModInstaller.REPO_URL) },
            )
            SettingsNavRow(
                icon = Icons.Rounded.NewReleases,
                iconTint = Color(0xFFFF9F0A),
                title = "Releases",
                subtitle = "github.com/Polaricito/Video2GD/releases",
                showDivider = false,
                onClick = { openUrl("${GeodeModInstaller.REPO_URL}/releases") },
            )
        }

        Spacer(Modifier.height(16.dp))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        ) {
            Text(
                text = "Video2GD · Meowl · MP3 powered by jump3r (LGPL)",
                color = p.textSecondary,
                fontSize = 12.sp,
            )
        }
    }
}
