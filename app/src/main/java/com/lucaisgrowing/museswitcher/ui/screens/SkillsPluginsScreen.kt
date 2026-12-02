package com.lucaisgrowing.museswitcher.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lucaisgrowing.museswitcher.model.ExternalAgentRecord
import com.lucaisgrowing.museswitcher.model.PluginRecord
import com.lucaisgrowing.museswitcher.model.PluginWebhookAction
import com.lucaisgrowing.museswitcher.model.SkillRecord
import com.lucaisgrowing.museswitcher.model.SkillScope
import com.lucaisgrowing.museswitcher.ui.components.MuseBadge
import com.lucaisgrowing.museswitcher.ui.components.MuseCard
import com.lucaisgrowing.museswitcher.ui.components.MuseEmptyState
import com.lucaisgrowing.museswitcher.ui.components.MuseSegmentedControl
import com.lucaisgrowing.museswitcher.ui.components.MuseTopBar
import com.lucaisgrowing.museswitcher.ui.theme.LocalMuseColors
import com.lucaisgrowing.museswitcher.viewmodel.MainTab
import com.lucaisgrowing.museswitcher.viewmodel.MuseActions
import com.lucaisgrowing.museswitcher.viewmodel.MuseUiState
import java.net.URI

private enum class AgentTestStatus {
    TESTING,
    OK,
    ERROR
}

private data class AgentTestState(
    val status: AgentTestStatus,
    val message: String
)

@Composable
fun SkillsPluginsScreen(
    state: MuseUiState,
    actions: MuseActions,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val context = LocalContext.current

    var subTabIndex by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddMenu by remember { mutableStateOf(false) }

    // Skill dialogs & SAF state
    var showNewSkillDialog by remember { mutableStateOf(false) }
    var editingSkill by remember { mutableStateOf<SkillRecord?>(null) }
    var skillToDelete by remember { mutableStateOf<SkillRecord?>(null) }
    var skillToAttach by remember { mutableStateOf<SkillRecord?>(null) }
    var pendingSkillExportContent by rememberSaveable { mutableStateOf<String?>(null) }

    // Plugin dialogs & SAF state
    var showInstallPluginDialog by rememberSaveable { mutableStateOf(false) }
    var editingCssPlugin by remember { mutableStateOf<PluginRecord?>(null) }
    var webhookTriggerTarget by remember { mutableStateOf<Pair<PluginRecord, PluginWebhookAction>?>(null) }
    var pluginToDelete by remember { mutableStateOf<PluginRecord?>(null) }
    var pendingPluginExportJson by rememberSaveable { mutableStateOf<String?>(null) }

    // External Agent dialogs & inline test state
    var showNewAgentDialog by remember { mutableStateOf(false) }
    var editingAgent by remember { mutableStateOf<ExternalAgentRecord?>(null) }
    var agentToDelete by remember { mutableStateOf<ExternalAgentRecord?>(null) }
    var agentTestStates by remember { mutableStateOf<Map<String, AgentTestState>>(emptyMap()) }

    val importSkillLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val raw = readTextFromUri(context, uri)
            val filename = resolveDisplayName(context, uri)
            if (raw != null) {
                actions.importSkillMarkdown(raw, filename)
            } else {
                actions.showNotice("无法读取所选 Markdown 文件")
            }
        }
    }

    val exportSkillLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        val content = pendingSkillExportContent
        pendingSkillExportContent = null
        if (uri != null && content != null) {
            val ok = writeTextToUri(context, uri, content)
            actions.showNotice(if (ok) "已导出 SKILL.md" else "导出 SKILL.md 失败")
        }
    }

    val exportPluginJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val json = pendingPluginExportJson
        pendingPluginExportJson = null
        if (uri != null && json != null) {
            val ok = writeTextToUri(context, uri, json)
            actions.showNotice(if (ok) "已导出插件 JSON" else "导出插件失败")
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.stageBg)
            .navigationBarsPadding()
    ) {
        MuseTopBar(
            title = "技能与插件",
            onBack = { actions.selectTab(MainTab.WORKSPACE) },
            trailing = {
                Box {
                    IconButton(onClick = { showAddMenu = true }) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "添加",
                            tint = colors.textMain
                        )
                    }
                    DropdownMenu(
                        expanded = showAddMenu,
                        onDismissRequest = { showAddMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("新建 Skill") },
                            leadingIcon = {
                                Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showAddMenu = false
                                subTabIndex = 0
                                showNewSkillDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("导入 .md") },
                            leadingIcon = {
                                Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showAddMenu = false
                                subTabIndex = 0
                                importSkillLauncher.launch(arrayOf("text/markdown", "text/plain", "*/*"))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("安装 JSON 插件") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Extension, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showAddMenu = false
                                subTabIndex = 1
                                showInstallPluginDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("添加外部 API Agent") },
                            leadingIcon = {
                                Icon(Icons.Outlined.SmartToy, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showAddMenu = false
                                subTabIndex = 2
                                showNewAgentDialog = true
                            }
                        )
                    }
                }
            },
            bottomContent = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactSearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = "搜索技能、插件或外部 Agent..."
                    )
                    MuseSegmentedControl(
                        options = listOf("技能", "插件", "外部 Agent"),
                        selectedIndex = subTabIndex,
                        onSelect = { subTabIndex = it }
                    )
                }
            }
        )

        when (subTabIndex) {
            0 -> SkillsTabContent(
                state = state,
                actions = actions,
                searchQuery = searchQuery,
                onClearSearch = { searchQuery = "" },
                onCreateSkill = { showNewSkillDialog = true },
                onEditSkill = { editingSkill = it },
                onAttachSkill = { skill ->
                    if (state.groupChats.isEmpty()) {
                        actions.showNotice("请先在「群聊」页创建一个群聊")
                    } else if (state.groupChats.size == 1) {
                        actions.attachSkillToGroup(skill.id, state.groupChats.first().id)
                    } else {
                        skillToAttach = skill
                    }
                },
                onExportSkill = { skill ->
                    actions.exportSkillMarkdown(skill.id) { filename, content ->
                        pendingSkillExportContent = content
                        exportSkillLauncher.launch(filename)
                    }
                },
                onDeleteSkill = { skillToDelete = it },
                modifier = Modifier.weight(1f)
            )

            1 -> PluginsTabContent(
                state = state,
                actions = actions,
                searchQuery = searchQuery,
                onClearSearch = { searchQuery = "" },
                onInstallPlugin = { showInstallPluginDialog = true },
                onEditCss = { editingCssPlugin = it },
                onTriggerWebhook = { plugin, wh -> webhookTriggerTarget = plugin to wh },
                onExportPlugin = { plugin ->
                    actions.exportPluginJson(plugin.id) { filename, rawJson ->
                        pendingPluginExportJson = rawJson
                        exportPluginJsonLauncher.launch(filename)
                    }
                },
                onDeletePlugin = { pluginToDelete = it },
                modifier = Modifier.weight(1f)
            )

            else -> ExternalAgentsTabContent(
                state = state,
                searchQuery = searchQuery,
                testStates = agentTestStates,
                onClearSearch = { searchQuery = "" },
                onCreateAgent = { showNewAgentDialog = true },
                onTestAgent = { agent ->
                    agentTestStates = agentTestStates + (
                        agent.id to AgentTestState(AgentTestStatus.TESTING, "正在探测接口...")
                    )
                    actions.testExternalAgent(agent) { ok, msg ->
                        agentTestStates = agentTestStates + (
                            agent.id to AgentTestState(
                                status = if (ok) AgentTestStatus.OK else AgentTestStatus.ERROR,
                                message = msg.ifBlank { if (ok) "连接正常" else "连接失败" }
                            )
                        )
                    }
                },
                onEditAgent = { editingAgent = it },
                onDeleteAgent = { agentToDelete = it },
                modifier = Modifier.weight(1f)
            )
        }
    }

    // Skill dialogs
    if (showNewSkillDialog || editingSkill != null) {
        SkillEditorDialog(
            initialSkill = editingSkill,
            onDismiss = {
                showNewSkillDialog = false
                editingSkill = null
            },
            onSave = { name, slug, desc, category, scope, content, enabled ->
                actions.upsertSkill(
                    id = editingSkill?.id,
                    name = name,
                    slug = slug,
                    description = desc,
                    category = category,
                    scope = scope,
                    content = content,
                    enabled = enabled
                )
                showNewSkillDialog = false
                editingSkill = null
            }
        )
    }

    skillToAttach?.let { skill ->
        AlertDialog(
            onDismissRequest = { skillToAttach = null },
            title = { Text("附加「${skill.name}」到群聊") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.groupChats.forEach { group ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colors.panelSubtle,
                            border = BorderStroke(1.dp, colors.border),
                            onClick = {
                                actions.attachSkillToGroup(skill.id, group.id)
                                skillToAttach = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = group.name,
                                color = colors.textMain,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { skillToAttach = null }) { Text("取消") }
            }
        )
    }

    skillToDelete?.let { skill ->
        ConfirmDeleteDialog(
            title = "删除技能",
            message = "确定删除技能「${skill.name}」吗？",
            onDismiss = { skillToDelete = null },
            onConfirm = {
                actions.deleteSkill(skill.id)
                skillToDelete = null
            }
        )
    }

    // Plugin dialogs
    if (showInstallPluginDialog) {
        PluginInstallDialog(
            onDismiss = { showInstallPluginDialog = false },
            onInstall = { rawJson ->
                actions.installCustomPlugin(rawJson)
                showInstallPluginDialog = false
            }
        )
    }

    editingCssPlugin?.let { plugin ->
        var cssText by remember(plugin.id) { mutableStateOf(plugin.customCss ?: "") }
        AlertDialog(
            onDismissRequest = { editingCssPlugin = null },
            title = { Text("${plugin.name} · Custom CSS") },
            text = {
                OutlinedTextField(
                    value = cssText,
                    onValueChange = { cssText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 260.dp),
                    placeholder = { Text("/* 输入注入 Muse 页面的 CSS 规则 */") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    actions.updatePluginConfig(plugin.id, cssText.ifBlank { null })
                    editingCssPlugin = null
                }) {
                    Text("保存 CSS")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingCssPlugin = null }) { Text("取消") }
            }
        )
    }

    webhookTriggerTarget?.let { (plugin, webhook) ->
        var input by remember(plugin.id, webhook.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { webhookTriggerTarget = null },
            title = { Text("触发 Webhook · ${webhook.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (webhook.description.isNotBlank()) {
                        Text(webhook.description, style = MaterialTheme.typography.bodySmall, color = colors.textSub)
                    }
                    Text("${webhook.method} ${webhook.url}", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text("输入参数（可选）") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    actions.runPluginWebhook(plugin.id, webhook.id, input)
                    webhookTriggerTarget = null
                }) {
                    Text("执行")
                }
            },
            dismissButton = {
                TextButton(onClick = { webhookTriggerTarget = null }) { Text("取消") }
            }
        )
    }

    pluginToDelete?.let { plugin ->
        ConfirmDeleteDialog(
            title = "删除插件",
            message = "确定删除插件「${plugin.name}」吗？",
            onDismiss = { pluginToDelete = null },
            onConfirm = {
                actions.deletePlugin(plugin.id)
                pluginToDelete = null
            }
        )
    }

    // External Agent dialogs
    if (showNewAgentDialog || editingAgent != null) {
        ExternalAgentEditorDialog(
            initialAgent = editingAgent,
            onDismiss = {
                showNewAgentDialog = false
                editingAgent = null
            },
            onSave = { name, baseUrl, apiKey, model ->
                actions.upsertExternalAgent(
                    id = editingAgent?.id,
                    name = name,
                    baseUrl = baseUrl,
                    apiKey = apiKey,
                    model = model
                )
                showNewAgentDialog = false
                editingAgent = null
            }
        )
    }

    agentToDelete?.let { agent ->
        ConfirmDeleteDialog(
            title = "删除外部 Agent",
            message = "确定删除「${agent.name}」吗？",
            onDismiss = { agentToDelete = null },
            onConfirm = {
                actions.deleteExternalAgent(agent.id)
                agentToDelete = null
            }
        )
    }
}

@Composable
private fun CompactSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .clip(shape)
            .background(colors.inputBg)
            .border(0.75.dp, colors.border, shape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(17.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    color = colors.textMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.textMain),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "清空搜索",
                    tint = colors.textMuted,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryState(
    isFiltered: Boolean,
    emptyIcon: ImageVector,
    emptyTitle: String,
    emptySubtitle: String,
    emptyActionLabel: String,
    noMatchTitle: String,
    onClearSearch: () -> Unit,
    onEmptyAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isFiltered) {
            MuseEmptyState(
                icon = Icons.Outlined.Search,
                title = noMatchTitle,
                subtitle = "试试更换关键词或清空搜索条件。",
                actionLabel = "清空搜索",
                onAction = onClearSearch
            )
        } else {
            MuseEmptyState(
                icon = emptyIcon,
                title = emptyTitle,
                subtitle = emptySubtitle,
                actionLabel = emptyActionLabel,
                onAction = onEmptyAction
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkillsTabContent(
    state: MuseUiState,
    actions: MuseActions,
    searchQuery: String,
    onClearSearch: () -> Unit,
    onCreateSkill: () -> Unit,
    onEditSkill: (SkillRecord) -> Unit,
    onAttachSkill: (SkillRecord) -> Unit,
    onExportSkill: (SkillRecord) -> Unit,
    onDeleteSkill: (SkillRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val q = searchQuery.trim().lowercase()
    val filteredSkills = remember(state.skills, q) {
        if (q.isEmpty()) {
            state.skills
        } else {
            state.skills.filter { skill ->
                skill.name.lowercase().contains(q) ||
                    skill.description.lowercase().contains(q) ||
                    skill.slug.lowercase().contains(q)
            }
        }
    }

    if (filteredSkills.isEmpty()) {
        EmptyLibraryState(
            isFiltered = q.isNotEmpty(),
            emptyIcon = Icons.Outlined.AutoFixHigh,
            emptyTitle = "暂无 SKILL.md 技能",
            emptySubtitle = "支持导入标准 YAML frontmatter 的 .md 技能文件，或直接新建提示词技能。",
            emptyActionLabel = "新建 Skill",
            noMatchTitle = "未找到匹配技能",
            onClearSearch = onClearSearch,
            onEmptyAction = onCreateSkill,
            modifier = modifier
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(filteredSkills, key = { it.id }) { skill ->
            var menuExpanded by remember(skill.id) { mutableStateOf(false) }

            MuseCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = skill.name,
                                color = colors.textMain,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            MuseBadge(
                                text = when (skill.scope) {
                                    SkillScope.GLOBAL -> "全局"
                                    SkillScope.MUSE_CHAT -> "Muse 对话"
                                    SkillScope.GROUP_CHAT -> "群聊"
                                },
                                textColor = colors.primary,
                                bgColor = colors.primarySoft,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                        if (skill.description.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = skill.description,
                                color = colors.textSub,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Switch(
                        checked = skill.enabled,
                        onCheckedChange = { actions.toggleSkill(skill.id, it) }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.primarySoft,
                        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.25f)),
                        onClick = {
                            actions.injectTextToActiveMuse(skill.content, autoSubmit = false)
                            actions.showNotice("已将「${skill.name}」填入 Muse 输入框")
                        }
                    ) {
                        Text(
                            text = "填入 Muse",
                            color = colors.primary,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreHoriz,
                                contentDescription = "更多操作",
                                tint = colors.textSub,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("附加到群聊") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Forum, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    menuExpanded = false
                                    onAttachSkill(skill)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("编辑") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    menuExpanded = false
                                    onEditSkill(skill)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("导出 .md") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    menuExpanded = false
                                    onExportSkill(skill)
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("删除", color = colors.danger) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = null,
                                        tint = colors.danger,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDeleteSkill(skill)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PluginsTabContent(
    state: MuseUiState,
    actions: MuseActions,
    searchQuery: String,
    onClearSearch: () -> Unit,
    onInstallPlugin: () -> Unit,
    onEditCss: (PluginRecord) -> Unit,
    onTriggerWebhook: (PluginRecord, PluginWebhookAction) -> Unit,
    onExportPlugin: (PluginRecord) -> Unit,
    onDeletePlugin: (PluginRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val q = searchQuery.trim().lowercase()
    val filteredPlugins = remember(state.plugins, q) {
        if (q.isEmpty()) {
            state.plugins
        } else {
            state.plugins.filter { plugin ->
                plugin.name.lowercase().contains(q) ||
                    plugin.description.lowercase().contains(q) ||
                    plugin.slashCommands.any { cmd ->
                        cmd.command.lowercase().contains(q) || cmd.title.lowercase().contains(q)
                    }
            }
        }
    }

    if (filteredPlugins.isEmpty()) {
        EmptyLibraryState(
            isFiltered = q.isNotEmpty(),
            emptyIcon = Icons.Outlined.Extension,
            emptyTitle = "暂无插件",
            emptySubtitle = "安装自定义 JSON 插件以扩展 Custom CSS、Slash 命令或 Webhook 动作。",
            emptyActionLabel = "安装 JSON 插件",
            noMatchTitle = "未找到匹配插件",
            onClearSearch = onClearSearch,
            onEmptyAction = onInstallPlugin,
            modifier = modifier
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(filteredPlugins, key = { it.id }) { plugin ->
            var menuExpanded by remember(plugin.id) { mutableStateOf(false) }

            MuseCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = plugin.name,
                                color = colors.textMain,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            MuseBadge(
                                text = "v${plugin.version}",
                                textColor = colors.textSub,
                                bgColor = colors.panelSubtle,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                        if (plugin.description.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = plugin.description,
                                color = colors.textSub,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Switch(
                        checked = plugin.enabled,
                        onCheckedChange = { actions.togglePlugin(plugin.id, it) }
                    )
                }

                if (plugin.slashCommands.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Slash 命令",
                        color = colors.textMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        plugin.slashCommands.forEach { cmd ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = colors.primarySoft,
                                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.25f)),
                                onClick = {
                                    actions.injectTextToActiveMuse(cmd.template, autoSubmit = false)
                                    actions.showNotice("已填入 /${cmd.command}")
                                }
                            ) {
                                Text(
                                    text = "/${cmd.command} · ${cmd.title}",
                                    color = colors.primary,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                if (plugin.webhooks.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Webhook 动作",
                        color = colors.textMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        plugin.webhooks.forEach { wh ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = colors.panelSubtle,
                                border = BorderStroke(1.dp, colors.border),
                                onClick = { onTriggerWebhook(plugin, wh) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Bolt,
                                        contentDescription = null,
                                        tint = colors.warn,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = wh.name,
                                        color = colors.textMain,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!plugin.customCss.isNullOrBlank()) {
                        MuseBadge(
                            text = "已配置 Custom CSS",
                            textColor = colors.textSub,
                            bgColor = colors.panelSubtle
                        )
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreHoriz,
                                contentDescription = "更多操作",
                                tint = colors.textSub,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (plugin.customCss.isNullOrBlank()) "添加 Custom CSS" else "编辑 Custom CSS") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    menuExpanded = false
                                    onEditCss(plugin)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("导出 JSON") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    menuExpanded = false
                                    onExportPlugin(plugin)
                                }
                            )
                            if (!plugin.builtin) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("删除", color = colors.danger) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = null,
                                            tint = colors.danger,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onDeletePlugin(plugin)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExternalAgentsTabContent(
    state: MuseUiState,
    searchQuery: String,
    testStates: Map<String, AgentTestState>,
    onClearSearch: () -> Unit,
    onCreateAgent: () -> Unit,
    onTestAgent: (ExternalAgentRecord) -> Unit,
    onEditAgent: (ExternalAgentRecord) -> Unit,
    onDeleteAgent: (ExternalAgentRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val q = searchQuery.trim().lowercase()
    val filteredAgents = remember(state.externalAgents, q) {
        if (q.isEmpty()) {
            state.externalAgents
        } else {
            state.externalAgents.filter { agent ->
                agent.name.lowercase().contains(q) ||
                    agent.model.lowercase().contains(q) ||
                    agent.baseUrl.lowercase().contains(q)
            }
        }
    }

    if (filteredAgents.isEmpty()) {
        EmptyLibraryState(
            isFiltered = q.isNotEmpty(),
            emptyIcon = Icons.Outlined.SmartToy,
            emptyTitle = "暂无外部 API Agent",
            emptySubtitle = "接入任意 OpenAI 兼容接口（DeepSeek / OpenAI / 本地网关），加入群聊参与多智能体协作。",
            emptyActionLabel = "添加 API Agent",
            noMatchTitle = "未找到匹配 Agent",
            onClearSearch = onClearSearch,
            onEmptyAction = onCreateAgent,
            modifier = modifier
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(filteredAgents, key = { it.id }) { agent ->
            var menuExpanded by remember(agent.id) { mutableStateOf(false) }
            val testState = testStates[agent.id]
            val isTesting = testState?.status == AgentTestStatus.TESTING

            MuseCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = agent.name,
                        color = colors.textMain,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    MuseBadge(
                        text = agent.model.ifBlank { "default" },
                        textColor = colors.online,
                        bgColor = colors.onlineSoft,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = extractHostOrFallback(agent.baseUrl),
                    color = colors.textMuted,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (testState != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val (bgColor, textColor) = when (testState.status) {
                        AgentTestStatus.TESTING -> colors.panelSubtle to colors.textSub
                        AgentTestStatus.OK -> colors.onlineSoft to colors.online
                        AgentTestStatus.ERROR -> colors.dangerSoft to colors.danger
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(bgColor)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = testState.message,
                            color = textColor,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.panelSubtle,
                        border = BorderStroke(1.dp, colors.border),
                        enabled = !isTesting,
                        onClick = { onTestAgent(agent) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                tint = if (isTesting) colors.textMuted else colors.textSub,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isTesting) "测试中..." else "测试连接",
                                color = if (isTesting) colors.textMuted else colors.textMain,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreHoriz,
                                contentDescription = "更多操作",
                                tint = colors.textSub,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("编辑") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    menuExpanded = false
                                    onEditAgent(agent)
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("删除", color = colors.danger) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = null,
                                        tint = colors.danger,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDeleteAgent(agent)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfirmDeleteDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val colors = LocalMuseColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = colors.danger)
            ) {
                Text("删除")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun SkillEditorDialog(
    initialSkill: SkillRecord?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, SkillScope, String, Boolean) -> Unit
) {
    val colors = LocalMuseColors.current
    var name by remember { mutableStateOf(initialSkill?.name ?: "") }
    var slug by remember { mutableStateOf(initialSkill?.slug ?: "") }
    var description by remember { mutableStateOf(initialSkill?.description ?: "") }
    var category by remember { mutableStateOf(initialSkill?.category ?: "通用") }
    var scope by remember { mutableStateOf(initialSkill?.scope ?: SkillScope.GLOBAL) }
    var content by remember { mutableStateOf(initialSkill?.content ?: "") }
    var enabled by remember { mutableStateOf(initialSkill?.enabled ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialSkill == null) "新建 Skill" else "编辑 Skill") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("技能名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = slug,
                    onValueChange = { slug = it },
                    label = { Text("Slug（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("分类") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("简短说明") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                val scopes = listOf(
                    SkillScope.GLOBAL to "全局",
                    SkillScope.MUSE_CHAT to "Muse 对话",
                    SkillScope.GROUP_CHAT to "群聊"
                )
                MuseSegmentedControl(
                    options = scopes.map { it.second },
                    selectedIndex = scopes.indexOfFirst { it.first == scope }.coerceAtLeast(0),
                    onSelect = { scope = scopes[it].first }
                )

                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Skill 正文 (Markdown)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 110.dp, max = 180.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("启用此技能", color = colors.textMain, style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalName = name.trim().ifBlank { "未命名技能" }
                    val finalSlug = slug.trim().ifBlank {
                        finalName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "custom-skill" }
                    }
                    onSave(finalName, finalSlug, description.trim(), category.trim().ifBlank { "通用" }, scope, content, enabled)
                },
                enabled = content.isNotBlank()
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun PluginInstallDialog(
    onDismiss: () -> Unit,
    onInstall: (String) -> Unit
) {
    val context = LocalContext.current
    var rawJson by remember { mutableStateOf("") }
    val jsonPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            readTextFromUri(context, uri)?.let { rawJson = it }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入 / 安装 JSON 插件") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { jsonPicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("从文件选择 .json")
                }
                OutlinedTextField(
                    value = rawJson,
                    onValueChange = { rawJson = it },
                    label = { Text("或直接粘贴插件 JSON") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 240.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onInstall(rawJson) },
                enabled = rawJson.isNotBlank()
            ) {
                Text("安装")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun ExternalAgentEditorDialog(
    initialAgent: ExternalAgentRecord?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(initialAgent?.name ?: "") }
    var baseUrl by remember { mutableStateOf(initialAgent?.baseUrl ?: "https://api.openai.com/v1") }
    var apiKey by remember { mutableStateOf(initialAgent?.apiKey ?: "") }
    var model by remember { mutableStateOf(initialAgent?.model ?: "gpt-4o-mini") }
    var showKey by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialAgent == null) "添加外部 API Agent" else "编辑 API Agent") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称") },
                    placeholder = { Text("例如：DeepSeek 架构师") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    placeholder = { Text("https://api.openai.com/v1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = "显示/隐藏 Key"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model") },
                    placeholder = { Text("gpt-4o-mini") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        name.trim().ifBlank { model.trim().ifBlank { "API Agent" } },
                        baseUrl.trim(),
                        apiKey.trim(),
                        model.trim()
                    )
                },
                enabled = baseUrl.isNotBlank() && model.isNotBlank()
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

private fun extractHostOrFallback(baseUrl: String): String {
    val raw = baseUrl.trim()
    if (raw.isEmpty()) return "未配置 Base URL"
    return runCatching {
        val normalized = if (raw.contains("://")) raw else "https://$raw"
        val uri = URI(normalized)
        val host = uri.host?.takeIf { it.isNotBlank() }
        when {
            host != null && uri.port != -1 -> "$host:${uri.port}"
            host != null -> host
            else -> raw
        }
    }.getOrDefault(raw)
}

private fun readTextFromUri(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
    }.getOrNull()
}

private fun writeTextToUri(context: Context, uri: Uri, text: String): Boolean {
    return runCatching {
        val out = context.contentResolver.openOutputStream(uri) ?: return false
        out.bufferedWriter(Charsets.UTF_8).use { it.write(text) }
        true
    }.getOrDefault(false)
}

private fun resolveDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()
}
