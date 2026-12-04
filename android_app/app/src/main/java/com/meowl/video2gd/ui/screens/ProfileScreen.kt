package com.meowl.video2gd.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meowl.video2gd.core.S
import com.meowl.video2gd.core.UserProfileState
import com.meowl.video2gd.ui.MainViewModel
import com.meowl.video2gd.ui.components.ProfileAvatar
import com.meowl.video2gd.ui.components.SettingsGroupCard
import com.meowl.video2gd.ui.components.SettingsSectionHeader
import com.meowl.video2gd.ui.components.StatTile
import com.meowl.video2gd.ui.theme.LocalMornyePalette
import java.util.Locale

@Composable
fun ProfileScreen(
    profile: UserProfileState,
    lang: String,
    vm: MainViewModel,
    onBack: () -> Unit,
) {
    val p = LocalMornyePalette.current
    val isEn = S.isEn(lang)
    var showEditDialog by remember { mutableStateOf(false) }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) vm.updateAvatarUri(uri)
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
                text = if (isEn) "Account & Stats" else "Cuenta y Estadísticas",
                color = p.textPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        // Mornye-style Centered Profile Header Card
        SettingsGroupCard {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(20.dp),
            ) {
                ProfileAvatar(name = profile.displayName, avatarPath = profile.avatarPath, size = 86.dp)
                Spacer(Modifier.height(12.dp))
                Text(profile.displayName, color = p.textPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(profile.bio, color = p.textSecondary, fontSize = 13.sp)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { avatarPicker.launch("image/*") },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.PhotoCamera, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (isEn) "Photo" else "Foto")
                    }
                    OutlinedButton(
                        onClick = { showEditDialog = true },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (isEn) "Edit Name" else "Editar")
                    }
                }
            }
        }

        SettingsSectionHeader(if (isEn) "ALL TIME" else "HISTORIAL TOTAL")
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile(
                    value = profile.videosConverted.toString(),
                    label = if (isEn) "Videos" else "Videos",
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    value = formatCompactNumber(profile.totalFrames),
                    label = "Frames",
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile(
                    value = String.format(Locale.US, "%.1fs", profile.totalDurationSec),
                    label = if (isEn) "Total duration" else "Duración total",
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    value = S.modeLabel(lang, profile.favoriteMode),
                    label = if (isEn) "Favorite mode" else "Modo favorito",
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile(
                    value = "${profile.activeDays}",
                    label = if (isEn) "Active days" else "Días activos",
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    value = "${profile.modInstallsCount}",
                    label = if (isEn) "Mod installs" else "Instalaciones Geode",
                    modifier = Modifier.weight(1f),
                )
            }
        }

        SettingsSectionHeader(if (isEn) "MODE DISTRIBUTION" else "USO POR MODO")
        SettingsGroupCard {
            val total = maxOf(1, profile.mode0Count + profile.mode1Count + profile.mode2Count)
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ModeUsageBar("Realtime (Mod)", profile.mode0Count, total, p.accent)
                ModeUsageBar("Vanilla RGB (899)", profile.mode1Count, total, Color(0xFF30D158))
                ModeUsageBar("Vanilla Rects (1049)", profile.mode2Count, total, Color(0xFFFF9F0A))
                if (profile.lastVideoName.isNotBlank()) {
                    Text(
                        text = if (isEn) "Last export: ${profile.lastVideoName}" else "Último archivo: ${profile.lastVideoName}",
                        color = p.textSecondary,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            OutlinedButton(
                onClick = { vm.resetProfileStats() },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (isEn) "Reset local statistics" else "Reiniciar estadísticas locales", color = p.danger)
            }
        }
    }

    if (showEditDialog) {
        var nameDraft by remember { mutableStateOf(profile.displayName) }
        var bioDraft by remember { mutableStateOf(profile.bio) }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text(if (isEn) "Edit Local Profile" else "Editar Perfil Local") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { nameDraft = it },
                        label = { Text(if (isEn) "Display name" else "Nombre") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = bioDraft,
                        onValueChange = { bioDraft = it },
                        label = { Text(if (isEn) "Subtitle / Bio" else "Descripción") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.updateProfileIdentity(nameDraft, bioDraft)
                        showEditDialog = false
                    },
                ) {
                    Text(if (isEn) "Save" else "Guardar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) {
                    Text(if (isEn) "Cancel" else "Cancelar")
                }
            },
        )
    }
}

@Composable
private fun ModeUsageBar(label: String, count: Int, total: Int, barColor: Color) {
    val p = LocalMornyePalette.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = p.textPrimary, fontSize = 13.sp)
            Text("$count", color = p.textSecondary, fontSize = 13.sp)
        }
        LinearProgressIndicator(
            progress = { count.toFloat() / total.toFloat() },
            color = barColor,
            modifier = Modifier.fillMaxWidth().height(6.dp),
        )
    }
}

private fun formatCompactNumber(v: Long): String = when {
    v >= 1_000_000 -> String.format(Locale.US, "%.1fM", v / 1_000_000f)
    v >= 1_000 -> String.format(Locale.US, "%.1fK", v / 1_000f)
    else -> v.toString()
}
