package com.meowl.video2gd

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.meowl.video2gd.core.S
import com.meowl.video2gd.ui.AppTab
import com.meowl.video2gd.ui.MainViewModel
import com.meowl.video2gd.ui.SettingsSubRoute
import com.meowl.video2gd.ui.screens.AboutScreen
import com.meowl.video2gd.ui.screens.ConvertScreen
import com.meowl.video2gd.ui.screens.GeodeInstallerScreen
import com.meowl.video2gd.ui.screens.ProfileScreen
import com.meowl.video2gd.ui.screens.SettingsScreen
import com.meowl.video2gd.ui.screens.ViewerScreen
import com.meowl.video2gd.ui.theme.LocalMornyePalette
import com.meowl.video2gd.ui.theme.Video2GDTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vm.handleIncomingIntent(intent)

        setContent {
            val settings by vm.settings.collectAsState()
            val profile by vm.profile.collectAsState()
            val perms by vm.permissions.collectAsState()
            val activeTab by vm.activeTab.collectAsState()
            val settingsRoute by vm.settingsRoute.collectAsState()
            val convertState by vm.convert.collectAsState()
            val viewerState by vm.viewer.collectAsState()
            val geodeState by vm.geode.collectAsState()

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        vm.refreshPermissions()
                        vm.refreshInstalledModStatus()
                        vm.refreshAvailableGdvidFiles()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions(),
            ) {
                vm.refreshPermissions()
            }

            fun requestAllFiles() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val uri = Uri.parse("package:$packageName")
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, uri)
                    runCatching { startActivity(intent) }.onFailure {
                        startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                } else {
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        ),
                    )
                }
            }

            fun requestMediaVideo() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionLauncher.launch(arrayOf(Manifest.permission.READ_MEDIA_VIDEO))
                } else {
                    permissionLauncher.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
                }
            }

            fun requestNotifications() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                } else {
                    vm.refreshPermissions()
                }
            }

            Video2GDTheme(themeMode = settings.themeMode, accentChoice = settings.accent) {
                val p = LocalMornyePalette.current
                val lang = settings.lang

                Scaffold(
                    containerColor = p.background,
                    bottomBar = {
                        NavigationBar(
                            containerColor = p.groupCard,
                            tonalElevation = 0.dp,
                        ) {
                            listOf(
                                Triple(AppTab.CONVERT, S.navConvert(lang), Icons.Rounded.AutoAwesome),
                                Triple(AppTab.VIEWER, S.navViewer(lang), Icons.Rounded.PlayCircle),
                                Triple(AppTab.GEODE, S.navGeode(lang), Icons.Rounded.Extension),
                                Triple(AppTab.SETTINGS, S.navSettings(lang), Icons.Rounded.Settings),
                            ).forEach { (tab, label, icon) ->
                                NavigationBarItem(
                                    selected = activeTab == tab,
                                    onClick = { vm.selectTab(tab) },
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = { Text(label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = p.accent,
                                        selectedTextColor = p.accent,
                                        indicatorColor = p.accent.copy(alpha = 0.16f),
                                        unselectedIconColor = p.textSecondary,
                                        unselectedTextColor = p.textSecondary,
                                    ),
                                )
                            }
                        }
                    },
                ) { paddingValues ->
                    Box(modifier = Modifier.padding(paddingValues)) {
                        when (activeTab) {
                            AppTab.CONVERT -> ConvertScreen(
                                state = convertState,
                                lang = lang,
                                vm = vm,
                                onOpenExportedInViewer = { path ->
                                    vm.openGdvidFromPath(path)
                                    vm.selectTab(AppTab.VIEWER)
                                },
                            )
                            AppTab.VIEWER -> ViewerScreen(
                                state = viewerState,
                                lang = lang,
                                vm = vm,
                            )
                            AppTab.GEODE -> GeodeInstallerScreen(
                                state = geodeState,
                                modsDirPath = settings.geodeModsDir,
                                perms = perms,
                                lang = lang,
                                vm = vm,
                                onRequestAllFilesPermission = ::requestAllFiles,
                            )
                            AppTab.SETTINGS -> when (settingsRoute) {
                                SettingsSubRoute.MAIN -> SettingsScreen(
                                    settings = settings,
                                    profile = profile,
                                    perms = perms,
                                    vm = vm,
                                    onRequestAllFiles = ::requestAllFiles,
                                    onRequestMediaVideo = ::requestMediaVideo,
                                    onRequestNotifications = ::requestNotifications,
                                )
                                SettingsSubRoute.PROFILE -> ProfileScreen(
                                    profile = profile,
                                    lang = lang,
                                    vm = vm,
                                    onBack = { vm.openSettingsSubRoute(SettingsSubRoute.MAIN) },
                                )
                                SettingsSubRoute.ABOUT -> AboutScreen(
                                    geodeState = geodeState,
                                    lang = lang,
                                    vm = vm,
                                    onBack = { vm.openSettingsSubRoute(SettingsSubRoute.MAIN) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        vm.handleIncomingIntent(intent)
    }
}
