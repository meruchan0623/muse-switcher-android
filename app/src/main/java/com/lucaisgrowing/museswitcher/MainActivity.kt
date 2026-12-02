package com.lucaisgrowing.museswitcher

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.ValueCallback
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lucaisgrowing.museswitcher.ui.screens.BrowserWorkspaceScreen
import com.lucaisgrowing.museswitcher.ui.screens.GroupChatScreen
import com.lucaisgrowing.museswitcher.ui.screens.SkillsPluginsScreen
import com.lucaisgrowing.museswitcher.ui.screens.SyncSettingsScreen
import com.lucaisgrowing.museswitcher.ui.theme.LocalMuseColors
import com.lucaisgrowing.museswitcher.ui.theme.MuseTheme
import com.lucaisgrowing.museswitcher.ui.theme.applyEdgeToEdgeSystemBars
import com.lucaisgrowing.museswitcher.viewmodel.MainTab
import com.lucaisgrowing.museswitcher.viewmodel.MuseViewModel
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private var pendingFileChooserCallback: ValueCallback<Array<Uri>>? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val callback = pendingFileChooserCallback
        pendingFileChooserCallback = null
        callback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        applyEdgeToEdgeSystemBars(isDark = isNight)
        requestNotificationPermissionIfNeeded()

        setContent {
            val vm: MuseViewModel = viewModel()
            val state by vm.uiState.collectAsState()
            val systemDark = isSystemInDarkTheme()

            LaunchedEffect(systemDark) {
                vm.syncSystemColorScheme(systemDark)
            }

            LaunchedEffect(vm) {
                vm.setFileChooserHandler { callback ->
                    pendingFileChooserCallback?.onReceiveValue(null)
                    pendingFileChooserCallback = callback
                    if (callback != null) {
                        fileChooserLauncher.launch(arrayOf("*/*"))
                    }
                }
            }

            LaunchedEffect(state.noticeMessage) {
                if (state.noticeMessage != null) {
                    delay(2600)
                    vm.clearNotice()
                }
            }

            MuseTheme(themeMode = state.settings.theme) {
                val colors = LocalMuseColors.current

                BackHandler(
                    enabled = state.currentTab != MainTab.WORKSPACE || state.browserMeta.canGoBack
                ) {
                    if (state.currentTab != MainTab.WORKSPACE) {
                        vm.selectTab(MainTab.WORKSPACE)
                    } else if (state.browserMeta.canGoBack) {
                        vm.navigateActiveMuse("back")
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    Scaffold(
                        containerColor = colors.stageBg,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0)
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            BrowserWorkspaceScreen(state = state, actions = vm)

                            SecondaryTabOverlay(visible = state.currentTab == MainTab.GROUPS) {
                                GroupChatScreen(state = state, actions = vm)
                            }
                            SecondaryTabOverlay(visible = state.currentTab == MainTab.SKILLS) {
                                SkillsPluginsScreen(state = state, actions = vm)
                            }
                            SecondaryTabOverlay(visible = state.currentTab == MainTab.SYNC_SETTINGS) {
                                SyncSettingsScreen(state = state, actions = vm)
                            }
                        }
                    }

                    // Top Floating Notice Pill
                    AnimatedVisibility(
                        visible = !state.noticeMessage.isNullOrBlank(),
                        enter = slideInVertically { -it } + fadeIn(),
                        exit = slideOutVertically { -it } + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 52.dp, start = 20.dp, end = 20.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = colors.panelBg,
                            border = BorderStroke(1.dp, colors.borderStrong),
                            shadowElevation = 6.dp,
                            onClick = { vm.clearNotice() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier
                                        .padding(end = 7.dp)
                                        .size(16.dp)
                                )
                                Text(
                                    text = state.noticeMessage.orEmpty(),
                                    color = colors.textMain,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        pendingFileChooserCallback?.onReceiveValue(null)
        pendingFileChooserCallback = null
        super.onDestroy()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

@Composable
private fun SecondaryTabOverlay(
    visible: Boolean,
    content: @Composable () -> Unit
) {
    val colors = LocalMuseColors.current
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally { it } + fadeIn(),
        exit = slideOutHorizontally { it } + fadeOut()
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = colors.stageBg
        ) {
            content()
        }
    }
}
