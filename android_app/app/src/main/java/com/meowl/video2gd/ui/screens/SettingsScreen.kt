package com.meowl.video2gd.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meowl.video2gd.BuildConfig
import com.meowl.video2gd.core.AppSettingsState
import com.meowl.video2gd.core.AppThemeMode
import com.meowl.video2gd.core.GeodeModInstaller
import com.meowl.video2gd.core.MornyeAccentColor
import com.meowl.video2gd.core.S
import com.meowl.video2gd.core.UserProfileState
import com.meowl.video2gd.ui.MainViewModel
import com.meowl.video2gd.ui.PermissionSnapshot
import com.meowl.video2gd.ui.SettingsSubRoute
import com.meowl.video2gd.ui.components.PermissionStatusRow
import com.meowl.video2gd.ui.components.ProfileAvatar
import com.meowl.video2gd.ui.components.SettingsGroupCard
import com.meowl.video2gd.ui.components.SettingsInsetDivider
import com.meowl.video2gd.ui.components.SettingsNavRow
import com.meowl.video2gd.ui.components.SettingsSectionHeader
import com.meowl.video2gd.ui.theme.LocalMornyePalette

@Composable
fun SettingsScreen(
    settings: AppSettingsState,
    profile: UserProfileState,
    perms: PermissionSnapshot,
    vm: MainViewModel,
    onRequestAllFiles: () -> Unit,
    onRequestMediaVideo: () -> Unit,
    onRequestNotifications: () -> Unit,
) {
    val p = LocalMornyePalette.current
    val lang = settings.lang
    val isEn = S.isEn(lang)

    var showModsPathDialog by remember { mutableStateOf(false) }
    var showOutPathDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
    ) {
        Text(
            text = S.navSettings(lang),
            color = p.textPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
        )

        // Top Mornye-style Local Account / Profile Card
        SettingsGroupCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { vm.openSettingsSubRoute(SettingsSubRoute.PROFILE) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                ProfileAvatar(name = profile.displayName, avatarPath = profile.avatarPath, size = 54.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.displayName,
                        color = p.textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val traitSummary = if (profile.videosConverted > 0) {
                        if (isEn) {
                            "${profile.videosConverted} videos · ${profile.totalFrames} frames · ${S.modeLabel(lang, profile.favoriteMode)}"
                        } else {
                            "${profile.videosConverted} videos · ${profile.totalFrames} frames · ${S.modeLabel(lang, profile.favoriteMode)}"
                        }
                    } else {
                        if (isEn) "Local Video2GD Account · Tap to view & edit" else "Cuenta local Video2GD · Toca para ver y editar"
                    }
                    Text(
                        text = traitSummary,
                        color = p.textSecondary,
                        fontSize = 12.sp,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = p.textSecondary,
                )
            }
        }

        // Permissions section (live status + 1-tap launch, inspired by Mornye Setup/Permissions)
        SettingsSectionHeader(if (isEn) "PERMISSIONS" else "PERMISOS")
        SettingsGroupCard {
            PermissionStatusRow(
                icon = Icons.Rounded.SdStorage,
                iconTint = Color(0xFFFF9F0A),
                title = if (isEn) "All Files Access" else "Acceso a todos los archivos",
                subtitle = if (isEn) "Required to write into Android/media/com.geode.launcher" else "Necesario para escribir en Android/media/com.geode.launcher",
                granted = perms.allFilesGranted,
                grantedLabel = if (isEn) "Granted" else "Permitido",
                actionLabel = if (isEn) "Allow" else "Permitir",
                onRequest = onRequestAllFiles,
            )
            PermissionStatusRow(
                icon = Icons.Rounded.Movie,
                iconTint = Color(0xFF0A84FF),
                title = if (isEn) "Videos & Media" else "Videos y multimedia",
                subtitle = if (isEn) "Read videos from your gallery" else "Leer videos de tu galería",
                granted = perms.mediaVideoGranted,
                grantedLabel = if (isEn) "Granted" else "Permitido",
                actionLabel = if (isEn) "Allow" else "Permitir",
                onRequest = onRequestMediaVideo,
            )
            PermissionStatusRow(
                icon = Icons.Rounded.Notifications,
                iconTint = Color(0xFFFF375F),
                title = if (isEn) "Notifications" else "Notificaciones",
                subtitle = if (isEn) "Conversion & download alerts" else "Avisos de conversión y descarga",
                granted = perms.notificationsGranted,
                grantedLabel = if (isEn) "Granted" else "Permitido",
                actionLabel = if (isEn) "Allow" else "Permitir",
                showDivider = false,
                onRequest = onRequestNotifications,
            )
        }

        // Geode & Folders
        SettingsSectionHeader(if (isEn) "GEODE & FOLDERS" else "GEODE Y CARPETAS")
        SettingsGroupCard {
            SettingsNavRow(
                icon = Icons.Rounded.Folder,
                iconTint = Color(0xFF30D158),
                title = if (isEn) "Geode mods folder" else "Carpeta mods de Geode",
                subtitle = settings.geodeModsDir,
                onClick = { showModsPathDialog = true },
            )
            SettingsNavRow(
                icon = Icons.Rounded.Folder,
                iconTint = Color(0xFF64D2FF),
                title = if (isEn) ".gdvid export folder" else "Carpeta de salida .gdvid",
                subtitle = settings.gdvidOutputDir,
                showDivider = false,
                onClick = { showOutPathDialog = true },
            )
        }

        // Appearance & Language (Mornye style)
        SettingsSectionHeader(if (isEn) "APPEARANCE & LANGUAGE" else "APARIENCIA E IDIOMA")
        SettingsGroupCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isEn) "Theme" else "Tema", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        AppThemeMode.DARK to (if (isEn) "Dark" else "Oscuro"),
                        AppThemeMode.AMOLED to "AMOLED",
                        AppThemeMode.LIGHT to (if (isEn) "Light" else "Claro"),
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { vm.setThemeMode(mode) },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = p.accent.copy(alpha = 0.22f),
                                selectedLabelColor = p.accent,
                            ),
                        )
                    }
                }

                Text(
                    text = if (isEn) "Accent color" else "Color de acento",
                    color = p.textSecondary,
                    fontSize = 12.sp,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MornyeAccentColor.entries.forEach { acc ->
                        val col = Color(if (p.isDark) acc.argbDark else acc.argbLight)
                        val selected = settings.accent == acc
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(col)
                                .then(
                                    if (selected) Modifier.border(2.5.dp, p.textPrimary, CircleShape)
                                    else Modifier,
                                )
                                .clickable { vm.setAccent(acc) },
                        )
                    }
                }
            }
            SettingsInsetDivider()
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Language, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isEn) "Language" else "Idioma", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = lang == "es",
                        onClick = { vm.setLanguage("es") },
                        label = { Text("Español") },
                    )
                    FilterChip(
                        selected = lang == "en",
                        onClick = { vm.setLanguage("en") },
                        label = { Text("English") },
                    )
                }
            }
        }

        // About (Mornye About card entry with app version)
        SettingsSectionHeader(if (isEn) "APP" else "APLICACIÓN")
        SettingsGroupCard {
            SettingsNavRow(
                icon = Icons.Rounded.Info,
                iconTint = Color(0xFFBF5AF2),
                title = if (isEn) "About Video2GD" else "Acerca de Video2GD",
                subtitle = "v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                trailingText = "v${BuildConfig.VERSION_NAME}",
                showDivider = false,
                onClick = { vm.openSettingsSubRoute(SettingsSubRoute.ABOUT) },
            )
        }
    }

    if (showModsPathDialog) {
        PathEditDialog(
            title = if (isEn) "Geode mods folder" else "Carpeta mods de Geode",
            initial = settings.geodeModsDir,
            defaultVal = GeodeModInstaller.DEFAULT_GEODE_MODS_DIR,
            isEn = isEn,
            onDismiss = { showModsPathDialog = false },
            onSave = {
                vm.setGeodeModsDir(it)
                showModsPathDialog = false
            },
        )
    }

    if (showOutPathDialog) {
        PathEditDialog(
            title = if (isEn) ".gdvid export folder" else "Carpeta de salida .gdvid",
            initial = settings.gdvidOutputDir,
            defaultVal = GeodeModInstaller.DEFAULT_GDVID_OUT_DIR,
            isEn = isEn,
            onDismiss = { showOutPathDialog = false },
            onSave = {
                vm.setGdvidOutputDir(it)
                showOutPathDialog = false
            },
        )
    }
}

@Composable
private fun PathEditDialog(
    title: String,
    initial: String,
    defaultVal: String,
    isEn: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { draft = defaultVal }) {
                    Text(if (isEn) "Restore default path" else "Restaurar ruta por defecto")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft) }) {
                Text(if (isEn) "Save" else "Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isEn) "Cancel" else "Cancelar")
            }
        },
    )
}
