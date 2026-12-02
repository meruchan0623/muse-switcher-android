package com.lucaisgrowing.museswitcher.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lucaisgrowing.museswitcher.model.IsolationMode
import com.lucaisgrowing.museswitcher.model.SyncImportSummary
import com.lucaisgrowing.museswitcher.model.ThemeMode
import com.lucaisgrowing.museswitcher.model.WebDavConfig
import com.lucaisgrowing.museswitcher.model.WebDavTestResult
import com.lucaisgrowing.museswitcher.network.ExternalTransport
import com.lucaisgrowing.museswitcher.ui.components.MuseAvatarWithQuotaRing
import com.lucaisgrowing.museswitcher.ui.components.MuseBadge
import com.lucaisgrowing.museswitcher.ui.components.MuseCard
import com.lucaisgrowing.museswitcher.ui.components.MuseSectionHeader
import com.lucaisgrowing.museswitcher.ui.components.MuseSegmentedControl
import com.lucaisgrowing.museswitcher.ui.components.MuseTopBar
import com.lucaisgrowing.museswitcher.ui.theme.LocalMuseColors
import com.lucaisgrowing.museswitcher.viewmodel.MainTab
import com.lucaisgrowing.museswitcher.viewmodel.MuseActions
import com.lucaisgrowing.museswitcher.viewmodel.MuseUiState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

private enum class SettingsSubPage(val title: String) {
    CLOUD_SYNC("云同步"),
    BACKUP("加密备份"),
    APPEARANCE("外观"),
    CONTAINERS("容器与连接"),
    AUTOMATION("通知与自动化"),
    ADVANCED("高级"),
    ABOUT("关于与更新")
}

private enum class PassphraseAction {
    EXPORT_BACKUP,
    IMPORT_BACKUP,
    WEBDAV_PUSH,
    WEBDAV_PULL
}

@Composable
fun SyncSettingsScreen(
    state: MuseUiState,
    actions: MuseActions,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val context = LocalContext.current

    var currentSubPage by rememberSaveable { mutableStateOf<SettingsSubPage?>(null) }

    BackHandler(enabled = currentSubPage != null) {
        currentSubPage = null
    }

    var pendingPassphraseAction by rememberSaveable { mutableStateOf<PassphraseAction?>(null) }
    var pendingExportPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingImportPath by rememberSaveable { mutableStateOf<String?>(null) }
    var lastSummary by remember { mutableStateOf<SyncImportSummary?>(null) }
    var syncStatusText by remember { mutableStateOf<String?>(null) }

    var davUrl by remember(state.settings.webdav.url) { mutableStateOf(state.settings.webdav.url) }
    var davUser by remember(state.settings.webdav.username) { mutableStateOf(state.settings.webdav.username) }
    var davPass by remember(state.settings.webdav.password) { mutableStateOf(state.settings.webdav.password) }
    var davFile by remember(state.settings.webdav.filename) {
        mutableStateOf(state.settings.webdav.filename.ifBlank { "muse-switcher-sync.musebackup" })
    }
    var isTestingDav by remember { mutableStateOf(false) }
    var davTestResult by remember { mutableStateOf<WebDavTestResult?>(null) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val path = pendingExportPath
        pendingExportPath = null
        val bytes = path?.let { readAndDeleteTempBytes(it) }
        if (uri != null && bytes != null) {
            val ok = writeBytesToUri(context, uri, bytes)
            actions.showNotice(if (ok) "已导出加密备份 (${bytes.size} B)" else "写入备份文件失败")
        } else if (uri != null) {
            actions.showNotice("备份缓存已过期，请重新导出")
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val bytes = readBytesFromUri(context, uri)
            val tmpPath = bytes?.let { writeTempBytes(context, "import_backup.tmp", it) }
            if (tmpPath != null) {
                pendingImportPath = tmpPath
                pendingPassphraseAction = PassphraseAction.IMPORT_BACKUP
            } else {
                actions.showNotice("无法读取所选备份文件")
            }
        }
    }

    val legacyChromeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val bytes = readBytesFromUri(context, uri)
            if (bytes != null) {
                actions.importLegacyChromeExport(bytes) { count, err ->
                    if (err != null) {
                        syncStatusText = "旧版导入失败：$err"
                        actions.showNotice("旧版导入失败：$err")
                    } else {
                        syncStatusText = "成功导入 $count 个旧版 Chrome 账号"
                        actions.showNotice("已导入 $count 个账号")
                    }
                }
            } else {
                actions.showNotice("无法读取所选 JSON 文件")
            }
        }
    }

    fun currentWebDavConfig(): WebDavConfig = ExternalTransport.sanitizeWebDavConfig(
        WebDavConfig(
            url = davUrl,
            username = davUser,
            password = davPass,
            filename = davFile
        )
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.stageBg)
            .navigationBarsPadding()
            .imePadding()
    ) {
        AnimatedContent(
            targetState = currentSubPage,
            transitionSpec = {
                if (targetState != null && initialState == null) {
                    (slideInHorizontally { it } + fadeIn()) togetherWith
                        (slideOutHorizontally { -it / 3 } + fadeOut())
                } else if (targetState == null && initialState != null) {
                    (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith
                        (slideOutHorizontally { it } + fadeOut())
                } else {
                    fadeIn() togetherWith fadeOut()
                }
            },
            label = "SettingsNavigation",
            modifier = Modifier.fillMaxSize()
        ) { subPage ->
            if (subPage == null) {
                SettingsHomePage(
                    state = state,
                    syncStatusText = syncStatusText,
                    onBackToWorkspace = { actions.selectTab(MainTab.WORKSPACE) },
                    onNavigate = { currentSubPage = it }
                )
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    MuseTopBar(
                        title = subPage.title,
                        onBack = { currentSubPage = null }
                    )
                    when (subPage) {
                        SettingsSubPage.CLOUD_SYNC -> CloudSyncSubPage(
                            state = state,
                            actions = actions,
                            davUrl = davUrl,
                            onDavUrlChange = { davUrl = it },
                            davUser = davUser,
                            onDavUserChange = { davUser = it },
                            davPass = davPass,
                            onDavPassChange = { davPass = it },
                            davFile = davFile,
                            onDavFileChange = { davFile = it },
                            isTestingDav = isTestingDav,
                            davTestResult = davTestResult,
                            syncStatusText = syncStatusText,
                            lastSummary = lastSummary,
                            currentWebDavConfig = ::currentWebDavConfig,
                            onTestWebDav = { cfg ->
                                davUrl = cfg.url
                                davUser = cfg.username
                                davFile = cfg.filename
                                isTestingDav = true
                                actions.testWebDav(cfg) { res ->
                                    isTestingDav = false
                                    davTestResult = res
                                }
                            },
                            onSaveWebDav = { cfg ->
                                davUrl = cfg.url
                                davUser = cfg.username
                                davFile = cfg.filename
                                actions.updateSettings { it.copy(webdav = cfg) }
                                actions.showNotice("已保存 WebDAV 配置")
                            },
                            onRequestPassphrase = { action ->
                                val cfg = currentWebDavConfig()
                                actions.updateSettings { it.copy(webdav = cfg) }
                                pendingPassphraseAction = action
                            },
                            modifier = Modifier.weight(1f)
                        )

                        SettingsSubPage.BACKUP -> BackupSubPage(
                            syncStatusText = syncStatusText,
                            lastSummary = lastSummary,
                            onExportBackup = { pendingPassphraseAction = PassphraseAction.EXPORT_BACKUP },
                            onImportBackup = { importBackupLauncher.launch(arrayOf("*/*")) },
                            onImportLegacyChrome = {
                                legacyChromeLauncher.launch(arrayOf("application/json", "*/*"))
                            },
                            modifier = Modifier.weight(1f)
                        )

                        SettingsSubPage.APPEARANCE -> AppearanceSubPage(
                            state = state,
                            actions = actions,
                            modifier = Modifier.weight(1f)
                        )

                        SettingsSubPage.CONTAINERS -> ContainersSubPage(
                            state = state,
                            actions = actions,
                            modifier = Modifier.weight(1f)
                        )

                        SettingsSubPage.AUTOMATION -> AutomationSubPage(
                            state = state,
                            actions = actions,
                            modifier = Modifier.weight(1f)
                        )

                        SettingsSubPage.ADVANCED -> AdvancedSubPage(
                            state = state,
                            actions = actions,
                            modifier = Modifier.weight(1f)
                        )

                        SettingsSubPage.ABOUT -> AboutSubPage(
                            state = state,
                            actions = actions,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    pendingPassphraseAction?.let { action ->
        PassphraseInputDialog(
            title = when (action) {
                PassphraseAction.EXPORT_BACKUP -> "设置加密口令"
                PassphraseAction.IMPORT_BACKUP -> "输入解密口令"
                PassphraseAction.WEBDAV_PUSH -> "设置推送加密口令"
                PassphraseAction.WEBDAV_PULL -> "输入拉取解密口令"
            },
            onDismiss = {
                pendingPassphraseAction = null
                pendingImportPath?.let { readAndDeleteTempBytes(it) }
                pendingImportPath = null
            },
            onConfirm = { passphrase ->
                pendingPassphraseAction = null
                when (action) {
                    PassphraseAction.EXPORT_BACKUP -> {
                        actions.exportEncryptedBackup(passphrase) { bytes, err ->
                            if (bytes != null) {
                                val tmpPath = writeTempBytes(context, "export_backup.tmp", bytes)
                                if (tmpPath != null) {
                                    pendingExportPath = tmpPath
                                    exportBackupLauncher.launch("muse-switcher-backup.musebackup")
                                } else {
                                    actions.showNotice("写入临时备份缓存失败")
                                }
                            } else {
                                actions.showNotice(err ?: "导出加密失败")
                            }
                        }
                    }

                    PassphraseAction.IMPORT_BACKUP -> {
                        val path = pendingImportPath
                        pendingImportPath = null
                        val bytes = path?.let { readAndDeleteTempBytes(it) }
                        if (bytes == null) {
                            actions.showNotice("备份文件缓存已失效，请重新选择")
                        } else {
                            actions.importEncryptedBackup(bytes, passphrase) { summary, err ->
                                if (summary != null) {
                                    lastSummary = summary
                                    syncStatusText = "本地加密备份导入成功"
                                    actions.showNotice("已导入加密备份")
                                } else {
                                    syncStatusText = "导入失败：${err ?: "口令或文件格式错误"}"
                                    actions.showNotice(err ?: "解密失败")
                                }
                            }
                        }
                    }

                    PassphraseAction.WEBDAV_PUSH -> {
                        actions.pushWebDav(currentWebDavConfig(), passphrase) { res, err ->
                            if (res != null) {
                                syncStatusText = "WebDAV 推送成功（${res.accountCount} 账号，${res.sizeBytes} B）"
                                actions.showNotice("WebDAV 推送成功")
                            } else {
                                syncStatusText = "WebDAV 推送失败：${err ?: "未知错误"}"
                                actions.showNotice(err ?: "推送失败")
                            }
                        }
                    }

                    PassphraseAction.WEBDAV_PULL -> {
                        actions.pullWebDav(currentWebDavConfig(), passphrase) { summary, err ->
                            if (summary != null) {
                                lastSummary = summary
                                syncStatusText = "WebDAV 拉取并合并成功"
                                actions.showNotice("WebDAV 拉取成功")
                            } else {
                                syncStatusText = "WebDAV 拉取失败：${err ?: "未知错误"}"
                                actions.showNotice(err ?: "拉取失败")
                            }
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun SettingsHomePage(
    state: MuseUiState,
    syncStatusText: String?,
    onBackToWorkspace: () -> Unit,
    onNavigate: (SettingsSubPage) -> Unit
) {
    val colors = LocalMuseColors.current
    val settings = state.settings

    val webdavHost = remember(settings.webdav.url) {
        val raw = settings.webdav.url.trim()
        if (raw.isEmpty()) null
        else runCatching { Uri.parse(raw).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: raw
    }
    val cloudSummary = syncStatusText ?: webdavHost ?: "未配置"

    val themeSummary = when (settings.theme) {
        ThemeMode.SYSTEM -> "跟随系统"
        ThemeMode.LIGHT -> "浅色"
        ThemeMode.DARK -> "深色"
    }

    val enabledPrefCount = listOf(
        settings.pauseBackgroundConnections,
        settings.autoApprove,
        settings.desktopNotifications,
        settings.desktopUserAgent,
        settings.isolateSameProxyKeepAlive
    ).count { it }

    val hasUpdate = state.updateCheckResult?.hasUpdate == true
    val aboutSummary = if (hasUpdate) {
        val latest = state.updateCheckResult?.latestVersion?.takeIf { it.isNotBlank() }
        if (latest != null) "v${state.appVersion} · 发现新版本 $latest" else "v${state.appVersion} · 发现新版本"
    } else {
        "v${state.appVersion}"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        MuseTopBar(
            title = "同步与设置",
            onBack = onBackToWorkspace
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                SettingsGroupSection(title = "同步与数据") {
                    SettingsMenuRow(
                        icon = Icons.Outlined.CloudSync,
                        title = "云同步",
                        summary = cloudSummary,
                        onClick = { onNavigate(SettingsSubPage.CLOUD_SYNC) }
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = colors.border)
                    SettingsMenuRow(
                        icon = Icons.Outlined.Shield,
                        title = "加密备份",
                        summary = "PBKDF2 + AES-256-GCM",
                        onClick = { onNavigate(SettingsSubPage.BACKUP) }
                    )
                }
            }

            item {
                SettingsGroupSection(title = "外观与运行") {
                    SettingsMenuRow(
                        icon = Icons.Outlined.Palette,
                        title = "外观",
                        summary = themeSummary,
                        onClick = { onNavigate(SettingsSubPage.APPEARANCE) }
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = colors.border)
                    SettingsMenuRow(
                        icon = Icons.Outlined.Layers,
                        title = "容器与连接",
                        summary = "已预热 ${state.warmAccountIds.size}/${settings.sameProxyWarmLimit}",
                        onClick = { onNavigate(SettingsSubPage.CONTAINERS) }
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = colors.border)
                    SettingsMenuRow(
                        icon = Icons.Outlined.Notifications,
                        title = "通知与自动化",
                        summary = "5 项偏好开关 · 已开启 $enabledPrefCount 项",
                        onClick = { onNavigate(SettingsSubPage.AUTOMATION) }
                    )
                }
            }

            item {
                SettingsGroupSection(title = "高级与关于") {
                    SettingsMenuRow(
                        icon = Icons.Outlined.WarningAmber,
                        iconTint = colors.warn,
                        iconBg = colors.warnSoft,
                        title = "高级",
                        summary = if (state.hasSiteAdapterOverrides) "已覆写" else "Site Adapter JSON 覆写",
                        onClick = { onNavigate(SettingsSubPage.ADVANCED) }
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = colors.border)
                    SettingsMenuRow(
                        icon = Icons.Outlined.Info,
                        title = "关于与更新",
                        summary = aboutSummary,
                        showDot = hasUpdate,
                        onClick = { onNavigate(SettingsSubPage.ABOUT) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupSection(
    title: String,
    content: @Composable () -> Unit
) {
    val colors = LocalMuseColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            color = colors.textMuted,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        MuseCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(0.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsMenuRow(
    icon: ImageVector,
    title: String,
    summary: String,
    onClick: () -> Unit,
    iconTint: Color = LocalMuseColors.current.primary,
    iconBg: Color = LocalMuseColors.current.panelSubtle,
    showDot: Boolean = false
) {
    val colors = LocalMuseColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    color = colors.textMain,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showDot) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(colors.danger)
                    )
                }
            }
            Text(
                text = summary,
                color = colors.textMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun CloudSyncSubPage(
    state: MuseUiState,
    actions: MuseActions,
    davUrl: String,
    onDavUrlChange: (String) -> Unit,
    davUser: String,
    onDavUserChange: (String) -> Unit,
    davPass: String,
    onDavPassChange: (String) -> Unit,
    davFile: String,
    onDavFileChange: (String) -> Unit,
    isTestingDav: Boolean,
    davTestResult: WebDavTestResult?,
    syncStatusText: String?,
    lastSummary: SyncImportSummary?,
    currentWebDavConfig: () -> WebDavConfig,
    onTestWebDav: (WebDavConfig) -> Unit,
    onSaveWebDav: (WebDavConfig) -> Unit,
    onRequestPassphrase: (PassphraseAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val isConfigured = state.settings.webdav.url.isNotBlank()
    var isEditingConfig by remember(isConfigured) { mutableStateOf(!isConfigured) }
    var showDavPass by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MuseCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = syncStatusText ?: if (isConfigured) "WebDAV 云同步已就绪" else "尚未配置 WebDAV",
                        color = colors.textMain,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    MuseBadge(
                        text = if (isConfigured) "已配置" else "未配置",
                        textColor = if (isConfigured) colors.online else colors.warn,
                        bgColor = if (isConfigured) colors.onlineSoft else colors.warnSoft
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "公网地址强制 HTTPS；账号、Cookie 与群聊均在本地加密后上传。",
                    color = colors.textSub,
                    style = MaterialTheme.typography.bodySmall
                )

                lastSummary?.let { s ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "最近合并：新增 ${s.addedAccounts} · 更新 ${s.updatedAccounts} · Cookie ${s.importedCookieAccounts} · 群聊 ${s.mergedGroups} · 技能 ${s.mergedSkills} · 插件 ${s.mergedPlugins}",
                        color = colors.textMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        if (davUrl.isBlank()) {
                            isEditingConfig = true
                            actions.showNotice("请先填写 WebDAV 目录 URL")
                        } else {
                            onRequestPassphrase(PassphraseAction.WEBDAV_PULL)
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("立即同步")
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (davUrl.isBlank()) {
                                isEditingConfig = true
                                actions.showNotice("请先填写 WebDAV 目录 URL")
                            } else {
                                onRequestPassphrase(PassphraseAction.WEBDAV_PUSH)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("加密推送")
                    }
                    OutlinedButton(
                        onClick = {
                            if (davUrl.isBlank()) {
                                isEditingConfig = true
                                actions.showNotice("请先填写 WebDAV 目录 URL")
                            } else {
                                onRequestPassphrase(PassphraseAction.WEBDAV_PULL)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("加密拉取")
                    }
                }
            }
        }

        item {
            MuseCard(modifier = Modifier.fillMaxWidth()) {
                if (!isEditingConfig && isConfigured) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "WebDAV 配置",
                            color = colors.textMain,
                            style = MaterialTheme.typography.titleMedium
                        )
                        TextButton(
                            onClick = { isEditingConfig = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("编辑配置")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    KeyValueRow("目录 URL", davUrl)
                    Spacer(modifier = Modifier.height(4.dp))
                    KeyValueRow("用户名", davUser.ifBlank { "未填写" })
                    Spacer(modifier = Modifier.height(4.dp))
                    KeyValueRow("远端文件", davFile)
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { onTestWebDav(currentWebDavConfig()) },
                        enabled = !isTestingDav,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isTestingDav) "测试中…" else "测试连接")
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "编辑 WebDAV 配置",
                            color = colors.textMain,
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (isConfigured) {
                            TextButton(
                                onClick = { isEditingConfig = false },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("收起")
                            }
                        } else {
                            MuseBadge(
                                text = "公网强制 HTTPS",
                                textColor = colors.textSub,
                                bgColor = colors.panelSubtle
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = davUrl,
                            onValueChange = onDavUrlChange,
                            label = { Text("WebDAV 目录 URL") },
                            placeholder = { Text("https://dav.example.com/muse/") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = davUser,
                            onValueChange = onDavUserChange,
                            label = { Text("用户名") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = davPass,
                            onValueChange = onDavPassChange,
                            label = { Text("密码 / 应用专用密码") },
                            singleLine = true,
                            visualTransformation = if (showDavPass) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showDavPass = !showDavPass }) {
                                    Icon(
                                        imageVector = if (showDavPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = "显示/隐藏密码"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = davFile,
                            onValueChange = onDavFileChange,
                            label = { Text("远端文件名") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onTestWebDav(currentWebDavConfig()) },
                            enabled = !isTestingDav,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isTestingDav) "测试中…" else "测试连接")
                        }
                        Button(
                            onClick = {
                                val cfg = currentWebDavConfig()
                                onSaveWebDav(cfg)
                                if (cfg.url.isNotBlank()) {
                                    isEditingConfig = false
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("保存配置")
                        }
                    }
                }

                davTestResult?.let { res ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (res.ok) colors.onlineSoft else colors.dangerSoft)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "${if (res.ok) "连接正常" else "连接失败"}：${res.message}",
                            color = if (res.ok) colors.online else colors.danger,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyValueRow(label: String, value: String) {
    val colors = LocalMuseColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = colors.textMuted,
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = value,
            color = colors.textMain,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}

@Composable
private fun BackupSubPage(
    syncStatusText: String?,
    lastSummary: SyncImportSummary?,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onImportLegacyChrome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MuseCard(modifier = Modifier.fillMaxWidth()) {
                MuseSectionHeader(
                    title = "加密备份文件 (.musebackup)",
                    subtitle = "PBKDF2-SHA256 + AES-256-GCM 端到端加密，与 macOS 桌面版完全互通",
                    action = {
                        MuseBadge(
                            text = "AES-256-GCM",
                            textColor = colors.primary,
                            bgColor = colors.primarySoft
                        )
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onExportBackup,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("导出备份")
                    }
                    OutlinedButton(
                        onClick = onImportBackup,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("导入备份")
                    }
                }
            }
        }

        item {
            MuseCard(modifier = Modifier.fillMaxWidth()) {
                MuseSectionHeader(
                    title = "旧版 Chrome 扩展导入",
                    subtitle = "兼容导入旧版浏览器扩展导出的账号与 Cookie JSON 文件"
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onImportLegacyChrome,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("选择旧版 Chrome 导出 JSON")
                }
            }
        }

        if (syncStatusText != null || lastSummary != null) {
            item {
                MuseCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "最近导入统计",
                            color = colors.textMain,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        MuseBadge(
                            text = "已完成",
                            textColor = colors.online,
                            bgColor = colors.onlineSoft
                        )
                    }
                    syncStatusText?.let {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(it, color = colors.textSub, style = MaterialTheme.typography.bodySmall)
                    }
                    lastSummary?.let { s ->
                        Spacer(modifier = Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SummaryStatCell("新增账号", s.addedAccounts, Modifier.weight(1f))
                                SummaryStatCell("更新账号", s.updatedAccounts, Modifier.weight(1f))
                                SummaryStatCell("Cookie", s.importedCookieAccounts, Modifier.weight(1f))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SummaryStatCell("群聊", s.mergedGroups, Modifier.weight(1f))
                                SummaryStatCell("技能", s.mergedSkills, Modifier.weight(1f))
                                SummaryStatCell("插件", s.mergedPlugins, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStatCell(label: String, value: Int, modifier: Modifier = Modifier) {
    val colors = LocalMuseColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.panelSubtle)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value.toString(),
            color = colors.textMain,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            color = colors.textMuted,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun AppearanceSubPage(
    state: MuseUiState,
    actions: MuseActions,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val settings = state.settings
    val themes = listOf(
        ThemeMode.SYSTEM to "跟随系统",
        ThemeMode.LIGHT to "浅色",
        ThemeMode.DARK to "深色"
    )
    val activeLabel = themes.firstOrNull { it.first == settings.theme }?.second ?: "跟随系统"

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MuseCard(modifier = Modifier.fillMaxWidth()) {
                MuseSectionHeader(
                    title = "主题模式",
                    subtitle = "Muse Atelier 暖白象牙 / 黑曜石板"
                )
                Spacer(modifier = Modifier.height(10.dp))
                MuseSegmentedControl(
                    options = themes.map { it.second },
                    selectedIndex = themes.indexOfFirst { it.first == settings.theme }.coerceAtLeast(0),
                    onSelect = { idx ->
                        actions.updateSettings { it.copy(theme = themes[idx].first) }
                    }
                )
                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                        .background(colors.stageBg)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.chromeBg)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (colors.isDark) "ObsidianSlate 深色" else "WarmIvory 浅色",
                            color = colors.textMain,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = activeLabel,
                            color = colors.primary,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = colors.chromeBorder)
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.End)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.primary)
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "对比当前账号额度与响应延迟",
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.Start)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.cardBg)
                                .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = if (colors.isDark) {
                                    "已切换至黑曜石板深色，与工作台实时同步。"
                                } else {
                                    "已切换至暖白象牙浅色，与工作台实时同步。"
                                },
                                color = colors.textMain,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = colors.primarySoft
                            ) {
                                Text(
                                    text = "主按钮预览",
                                    color = colors.primary,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContainersSubPage(
    state: MuseUiState,
    actions: MuseActions,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val settings = state.settings
    val warmLimit = settings.sameProxyWarmLimit.coerceIn(1, 6)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MuseCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "同代理预热上限",
                            color = colors.textMain,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "范围 1 ~ 6 个 WebView 容器",
                            color = colors.textMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.panelSubtle)
                            .padding(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = {
                                val next = (warmLimit - 1).coerceAtLeast(1)
                                actions.updateSettings { it.copy(sameProxyWarmLimit = next) }
                            },
                            enabled = warmLimit > 1,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.panelBg)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Remove,
                                contentDescription = "减少",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = warmLimit.toString(),
                            color = colors.textMain,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        IconButton(
                            onClick = {
                                val next = (warmLimit + 1).coerceAtMost(6)
                                actions.updateSettings { it.copy(sameProxyWarmLimit = next) }
                            },
                            enabled = warmLimit < 6,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.panelBg)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "增加",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            MuseCard(modifier = Modifier.fillMaxWidth()) {
                MuseSectionHeader(
                    title = "已预热容器 (${state.warmAccountIds.size}/$warmLimit)"
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (state.warmAccountIds.isEmpty()) {
                    Text(
                        text = "暂无已预热容器",
                        color = colors.textMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.warmAccountIds.forEachIndexed { idx, accId ->
                            if (idx > 0) {
                                HorizontalDivider(thickness = 0.5.dp, color = colors.border)
                            }
                            val account = state.accounts.firstOrNull { it.id == accId }
                            val alias = account?.alias ?: accId
                            val isActive = accId == state.activeAccountId
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MuseAvatarWithQuotaRing(
                                    account = account,
                                    size = 30.dp,
                                    dotBorderColor = colors.cardBg
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = alias,
                                        color = colors.textMain,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (isActive) "当前活跃 · 正在保活" else "后台待命 · Cookie 已挂载",
                                        color = colors.textMuted,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                MuseBadge(
                                    text = if (isActive) "活跃" else "待命",
                                    textColor = if (isActive) colors.primary else colors.textSub,
                                    bgColor = if (isActive) colors.primarySoft else colors.panelSubtle
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            MuseCard(modifier = Modifier.fillMaxWidth(), active = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Security,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "分隔浏览器隔离诊断",
                            color = colors.textMain,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    val isNative = state.isolationMode == IsolationMode.NATIVE_PROFILE
                    MuseBadge(
                        text = if (isNative) "NATIVE_PROFILE" else "SNAPSHOT_FALLBACK",
                        textColor = if (isNative) colors.online else colors.warn,
                        bgColor = if (isNative) colors.onlineSoft else colors.warnSoft
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (state.isolationMode == IsolationMode.NATIVE_PROFILE) {
                        "当前处于原生独立容器模式（WebView MultiProfile）：每个账号拥有独立的 Cookie 与站点存储空间，切换零串号。"
                    } else {
                        "当前处于快照隔离模式（SNAPSHOT_FALLBACK）：WebView 内核暂不支持 MultiProfile，切换账号时自动序列化并恢复 CookieVault。"
                    },
                    color = colors.textSub,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun AutomationSubPage(
    state: MuseUiState,
    actions: MuseActions,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val settings = state.settings

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MuseCard(modifier = Modifier.fillMaxWidth()) {
                PreferenceSwitchRow(
                    title = "后台静默",
                    subtitle = "切出活跃页面后暂停非活跃容器网络与定时任务",
                    checked = settings.pauseBackgroundConnections,
                    onCheckedChange = { v -> actions.updateSettings { it.copy(pauseBackgroundConnections = v) } }
                )
                HorizontalDivider(thickness = 0.5.dp, color = colors.border)
                PreferenceSwitchRow(
                    title = "安全自动审批",
                    subtitle = "自动确认页面内的非破坏性交互提示",
                    checked = settings.autoApprove,
                    onCheckedChange = { v -> actions.updateSettings { it.copy(autoApprove = v) } }
                )
                HorizontalDivider(thickness = 0.5.dp, color = colors.border)
                PreferenceSwitchRow(
                    title = "系统通知",
                    subtitle = "回复完成、群聊定稿或登录态失效时发送通知",
                    checked = settings.desktopNotifications,
                    onCheckedChange = { v -> actions.updateSettings { it.copy(desktopNotifications = v) } }
                )
                HorizontalDivider(thickness = 0.5.dp, color = colors.border)
                PreferenceSwitchRow(
                    title = "桌面版 UA",
                    subtitle = "以桌面端浏览器 User-Agent 加载网页",
                    checked = settings.desktopUserAgent,
                    onCheckedChange = { v -> actions.updateSettings { it.copy(desktopUserAgent = v) } }
                )
                HorizontalDivider(thickness = 0.5.dp, color = colors.border)
                PreferenceSwitchRow(
                    title = "同代理保活隔离",
                    subtitle = "相同代理出口下优先复用单活跃连接以降低特征碰撞",
                    checked = settings.isolateSameProxyKeepAlive,
                    onCheckedChange = { v -> actions.updateSettings { it.copy(isolateSameProxyKeepAlive = v) } }
                )
            }
        }
    }
}

@Composable
private fun AdvancedSubPage(
    state: MuseUiState,
    actions: MuseActions,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    var siteAdapterText by remember(state.siteAdapterOverrideJson) {
        mutableStateOf(state.siteAdapterOverrideJson)
    }
    var jsonError by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.dangerSoft)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = colors.danger,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "危险区：错误的 Site Adapter 选择器 JSON 会导致自动填表与发送失败，修改前请确认字段格式。",
                    color = colors.danger,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        item {
            MuseCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Site Adapter JSON 覆写",
                        color = colors.textMain,
                        style = MaterialTheme.typography.titleMedium
                    )
                    MuseBadge(
                        text = if (state.hasSiteAdapterOverrides) "已覆写" else "内置默认 (${state.siteAdapters.size})",
                        textColor = if (state.hasSiteAdapterOverrides) colors.primary else colors.textSub,
                        bgColor = if (state.hasSiteAdapterOverrides) colors.primarySoft else colors.panelSubtle
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = siteAdapterText,
                    onValueChange = {
                        siteAdapterText = it
                        jsonError = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 280.dp),
                    placeholder = { Text("粘贴 SiteAdapterConfig[] JSON 数组以覆写默认选择器…") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                )

                jsonError?.let { err ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.dangerSoft)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = err,
                            color = colors.danger,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            actions.resetSiteAdapterOverrides()
                            siteAdapterText = ""
                            jsonError = null
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("恢复默认")
                    }
                    Button(
                        onClick = {
                            val trimmed = siteAdapterText.trim()
                            if (trimmed.isEmpty()) {
                                jsonError = null
                                actions.saveSiteAdapterOverrides("")
                            } else {
                                val parsed = runCatching { Json.parseToJsonElement(trimmed) }
                                val elem = parsed.getOrNull()
                                if (elem == null) {
                                    jsonError = "JSON 解析失败：${parsed.exceptionOrNull()?.message ?: "格式无效"}"
                                } else if (elem !is JsonArray) {
                                    jsonError = "格式错误：根节点必须是 SiteAdapterConfig[] JSON 数组"
                                } else {
                                    jsonError = null
                                    actions.saveSiteAdapterOverrides(trimmed)
                                }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("保存覆写")
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutSubPage(
    state: MuseUiState,
    actions: MuseActions,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val uriHandler = LocalUriHandler.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MuseCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SystemUpdate,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Muse Switcher Android",
                                color = colors.textMain,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "当前版本 v${state.appVersion}",
                                color = colors.textMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { actions.checkForUpdates() },
                        enabled = !state.isBusy,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("检查 GitHub 更新")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(thickness = 0.5.dp, color = colors.border)
                PreferenceSwitchRow(
                    title = "自动检查更新",
                    subtitle = "启动应用时自动检查 GitHub Release 新版本",
                    checked = state.settings.autoCheckUpdates,
                    onCheckedChange = { v -> actions.updateSettings { it.copy(autoCheckUpdates = v) } }
                )

                state.updateCheckResult?.let { res ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (res.hasUpdate) colors.primarySoft else colors.panelSubtle)
                            .border(
                                1.dp,
                                if (res.hasUpdate) colors.primary.copy(alpha = 0.4f) else colors.border,
                                RoundedCornerShape(10.dp)
                            )
                            .padding(10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = res.message,
                                color = colors.textMain,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            if (!res.releaseNotes.isNullOrBlank()) {
                                Text(
                                    text = res.releaseNotes.take(220),
                                    color = colors.textSub,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            if (res.hasUpdate && !res.releaseUrl.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                TextButton(
                                    onClick = { uriHandler.openUri(res.releaseUrl) },
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text("前往 GitHub Release 下载 →", color = colors.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreferenceSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalMuseColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                color = colors.textMain,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                color = colors.textMuted,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PassphraseInputDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = passphrase,
                onValueChange = { passphrase = it },
                label = { Text("备份加密口令") },
                singleLine = true,
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { visible = !visible }) {
                        Icon(
                            imageVector = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = "显示/隐藏口令"
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(passphrase) },
                enabled = passphrase.isNotBlank()
            ) {
                Text("确认")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

private fun readBytesFromUri(context: Context, uri: Uri): ByteArray? {
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    }.getOrNull()
}

private fun writeBytesToUri(context: Context, uri: Uri, bytes: ByteArray): Boolean {
    return runCatching {
        val out = context.contentResolver.openOutputStream(uri) ?: return false
        out.use { it.write(bytes) }
        true
    }.getOrDefault(false)
}

private fun writeTempBytes(context: Context, filename: String, bytes: ByteArray): String? {
    return runCatching {
        val file = java.io.File(context.cacheDir, filename)
        file.writeBytes(bytes)
        file.absolutePath
    }.getOrNull()
}

private fun readAndDeleteTempBytes(path: String): ByteArray? {
    return runCatching {
        val file = java.io.File(path)
        if (!file.exists()) return null
        val data = file.readBytes()
        file.delete()
        data
    }.getOrNull()
}
