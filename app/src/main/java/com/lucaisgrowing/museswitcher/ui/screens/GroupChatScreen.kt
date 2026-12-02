package com.lucaisgrowing.museswitcher.ui.screens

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lucaisgrowing.museswitcher.model.GroupChatMessage
import com.lucaisgrowing.museswitcher.model.GroupChatRecord
import com.lucaisgrowing.museswitcher.model.GroupMemberRole
import com.lucaisgrowing.museswitcher.model.GroupReplyStatus
import com.lucaisgrowing.museswitcher.model.GroupSharedSkill
import com.lucaisgrowing.museswitcher.model.GroupWorkflowMode
import com.lucaisgrowing.museswitcher.model.MemberKey
import com.lucaisgrowing.museswitcher.model.MemberKind
import com.lucaisgrowing.museswitcher.ui.components.MuseAvatarWithQuotaRing
import com.lucaisgrowing.museswitcher.ui.components.MuseBadge
import com.lucaisgrowing.museswitcher.ui.components.MuseCard
import com.lucaisgrowing.museswitcher.ui.components.MuseEmptyState
import com.lucaisgrowing.museswitcher.ui.components.MuseSectionHeader
import com.lucaisgrowing.museswitcher.ui.components.MuseSegmentedControl
import com.lucaisgrowing.museswitcher.ui.theme.LocalMuseColors
import com.lucaisgrowing.museswitcher.viewmodel.MainTab
import com.lucaisgrowing.museswitcher.viewmodel.MuseActions
import com.lucaisgrowing.museswitcher.viewmodel.MuseUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class MessageRound(
    val id: String,
    val userMessages: List<GroupChatMessage>,
    val replies: List<GroupChatMessage>
)

private data class MentionCandidate(
    val key: String,
    val label: String,
    val subtitle: String,
    val insertText: String,
    val member: MemberKey? = null
)

@Composable
fun GroupChatScreen(
    state: MuseUiState,
    actions: MuseActions,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val activeGroup = state.activeGroup
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<GroupChatRecord?>(null) }
    var showKnowledgeSheet by remember { mutableStateOf(false) }
    var showNewTopicDialog by remember { mutableStateOf(false) }
    var groupToDelete by remember { mutableStateOf<GroupChatRecord?>(null) }
    var draftValue by remember(activeGroup?.id) { mutableStateOf(TextFieldValue("")) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.stageBg)
    ) {
        GroupHeaderBar(
            state = state,
            groups = state.groupChats,
            activeGroup = activeGroup,
            onBack = { actions.selectTab(MainTab.WORKSPACE) },
            onSelectGroup = { actions.selectGroupChat(it) },
            onCreateGroup = { showCreateGroupDialog = true },
            onEditMembers = { if (activeGroup != null) editingGroup = activeGroup },
            onOpenKnowledge = { if (activeGroup != null) showKnowledgeSheet = true },
            onNewTopic = { if (activeGroup != null) showNewTopicDialog = true },
            onDeleteGroup = { if (activeGroup != null) groupToDelete = activeGroup }
        )

        if (activeGroup == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                MuseEmptyState(
                    icon = Icons.Outlined.Forum,
                    title = "暂无协作群聊",
                    subtitle = "将多个 Muse 账号与外部 API Agent 编组，开启并行讨论、交叉评审或 A2A 接力。",
                    actionLabel = "新建群聊",
                    onAction = { showCreateGroupDialog = true }
                )
            }
        } else {
            SharedContextPillBar(
                group = activeGroup,
                onClick = { showKnowledgeSheet = true }
            )

            val rounds = remember(activeGroup.messages) {
                groupMessagesByRound(activeGroup.messages)
            }
            val listState = rememberLazyListState()
            LaunchedEffect(activeGroup.id, rounds.size, activeGroup.messages.size) {
                if (rounds.isNotEmpty()) {
                    listState.animateScrollToItem(rounds.lastIndex)
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                if (activeGroup.messages.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        MuseEmptyState(
                            icon = Icons.Outlined.AutoAwesome,
                            title = "${activeGroup.name} · 就绪",
                            subtitle = "输入问题并发送，或键入 @ 指定成员按当前工作流协作。",
                            actionLabel = "配置知识库与分工",
                            onAction = { showKnowledgeSheet = true }
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(rounds, key = { it.id }) { round ->
                            GroupRoundSection(
                                round = round,
                                group = activeGroup,
                                state = state,
                                onRetry = { msgId -> actions.retryGroupMessage(activeGroup.id, msgId) },
                                onPinToContext = { msg ->
                                    actions.appendGroupSharedContext(activeGroup.id, msg.content)
                                },
                                onCopied = { actions.showNotice("已复制回复内容") }
                            )
                        }
                    }
                }
            }

            GroupComposerDock(
                state = state,
                group = activeGroup,
                draftValue = draftValue,
                onDraftChange = { draftValue = it },
                onChangeMode = { mode ->
                    actions.updateGroupWorkflow(activeGroup.id, mode, activeGroup.maxRelayHops)
                },
                onSend = {
                    val trimmed = draftValue.text.trim()
                    if (trimmed.isNotEmpty()) {
                        val targets = resolveMentionTargets(state, activeGroup, trimmed)
                        actions.sendGroupMessage(activeGroup.id, trimmed, targets)
                        draftValue = TextFieldValue("")
                    }
                }
            )
        }
    }

    if (showCreateGroupDialog) {
        GroupEditorDialog(
            state = state,
            initialGroup = null,
            onDismiss = { showCreateGroupDialog = false },
            onConfirm = { name, members ->
                actions.createGroupChat(name, members)
                showCreateGroupDialog = false
            }
        )
    }

    editingGroup?.let { group ->
        GroupEditorDialog(
            state = state,
            initialGroup = group,
            onDismiss = { editingGroup = null },
            onConfirm = { name, members ->
                actions.updateGroupChat(group.id, name, members)
                editingGroup = null
            }
        )
    }

    if (showKnowledgeSheet && activeGroup != null) {
        GroupKnowledgeBottomSheet(
            state = state,
            group = activeGroup,
            onDismiss = { showKnowledgeSheet = false },
            onEditMembers = {
                showKnowledgeSheet = false
                editingGroup = activeGroup
            },
            onDeleteGroup = {
                showKnowledgeSheet = false
                groupToDelete = activeGroup
            },
            onUpdateWorkflow = { mode, hops ->
                actions.updateGroupWorkflow(activeGroup.id, mode, hops)
            },
            onAttachGlobalSkill = { skillId ->
                actions.attachSkillToGroup(skillId, activeGroup.id)
            },
            onSaveKnowledge = { contextText, sharedSkills, memberRoles ->
                actions.updateGroupKnowledge(
                    groupId = activeGroup.id,
                    sharedContext = contextText,
                    sharedSkills = sharedSkills,
                    memberRoles = memberRoles
                )
                showKnowledgeSheet = false
            }
        )
    }

    if (showNewTopicDialog && activeGroup != null) {
        NewTopicConfirmDialog(
            groupName = activeGroup.name,
            onDismiss = { showNewTopicDialog = false },
            onConfirm = { keepContext ->
                actions.startGroupNewTopic(activeGroup.id, keepContext)
                showNewTopicDialog = false
            }
        )
    }

    groupToDelete?.let { group ->
        AlertDialog(
            onDismissRequest = { groupToDelete = null },
            title = { Text("删除群聊") },
            text = { Text("确定要删除「${group.name}」及其所有消息记录吗？") },
            confirmButton = {
                Button(
                    onClick = {
                        actions.deleteGroupChat(group.id)
                        groupToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.danger)
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { groupToDelete = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun GroupHeaderBar(
    state: MuseUiState,
    groups: List<GroupChatRecord>,
    activeGroup: GroupChatRecord?,
    onBack: () -> Unit,
    onSelectGroup: (String) -> Unit,
    onCreateGroup: () -> Unit,
    onEditMembers: () -> Unit,
    onOpenKnowledge: () -> Unit,
    onNewTopic: () -> Unit,
    onDeleteGroup: () -> Unit
) {
    val colors = LocalMuseColors.current
    var showGroupMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    Surface(
        color = colors.chromeBg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .padding(start = 4.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回工作台",
                        tint = colors.textMain,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    if (activeGroup != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showGroupMenu = true }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = activeGroup.name,
                                color = colors.textMain,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowDown,
                                contentDescription = "切换群聊",
                                tint = colors.textSub,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showGroupMenu,
                            onDismissRequest = { showGroupMenu = false }
                        ) {
                            groups.forEach { group ->
                                val selected = group.id == activeGroup.id
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = group.name,
                                                color = if (selected) colors.primary else colors.textMain,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            MuseBadge(
                                                text = "${group.members.size}",
                                                textColor = if (selected) colors.primary else colors.textSub,
                                                bgColor = if (selected) colors.primarySoft else colors.panelSubtle
                                            )
                                        }
                                    },
                                    onClick = {
                                        showGroupMenu = false
                                        onSelectGroup(group.id)
                                    }
                                )
                            }
                            if (groups.isNotEmpty()) {
                                HorizontalDivider(thickness = 0.5.dp, color = colors.border)
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "新建群聊",
                                        color = colors.primary,
                                        fontWeight = FontWeight.Medium
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = null,
                                        tint = colors.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    showGroupMenu = false
                                    onCreateGroup()
                                }
                            )
                        }
                    } else {
                        Text(
                            text = "协作群聊",
                            color = colors.textMain,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                }

                if (activeGroup != null && activeGroup.members.isNotEmpty()) {
                    StackedMemberAvatars(
                        state = state,
                        members = activeGroup.members,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                Box {
                    IconButton(
                        onClick = { showMoreMenu = true },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "群聊菜单",
                            tint = colors.textMain,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("新建群聊") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onCreateGroup()
                            }
                        )
                        if (activeGroup != null) {
                            DropdownMenuItem(
                                text = { Text("编辑群成员") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    onEditMembers()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("知识库与分工") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Tune,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    onOpenKnowledge()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("新话题") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.AddComment,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    onNewTopic()
                                }
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = colors.border)
                            DropdownMenuItem(
                                text = { Text("删除群聊", color = colors.danger) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = null,
                                        tint = colors.danger,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    onDeleteGroup()
                                }
                            )
                        }
                    }
                }
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = colors.chromeBorder.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
private fun StackedMemberAvatars(
    state: MuseUiState,
    members: List<MemberKey>,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val visible = members.take(3)
    val extra = (members.size - visible.size).coerceAtLeast(0)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy((-6).dp)
    ) {
        visible.forEach { member ->
            MemberAvatar(
                state = state,
                member = member,
                size = 24.dp,
                borderColor = colors.chromeBg
            )
        }
        if (extra > 0) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(colors.panelSubtle)
                    .border(1.5.dp, colors.chromeBg, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+$extra",
                    color = colors.textSub,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun MemberAvatar(
    state: MuseUiState,
    member: MemberKey?,
    size: Dp,
    borderColor: Color? = null
) {
    val colors = LocalMuseColors.current
    val borderMod = if (borderColor != null) {
        Modifier.border(1.5.dp, borderColor, CircleShape)
    } else {
        Modifier
    }

    if (member != null && member.kind == MemberKind.MUSE) {
        val account = state.accounts.firstOrNull { it.id == member.id }
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .then(borderMod)
        ) {
            MuseAvatarWithQuotaRing(
                account = account,
                size = size,
                showRing = false,
                showStatusDot = false
            )
        }
    } else {
        val name = if (member != null) resolveMemberName(state, member) else "A"
        val initial = name.trim().firstOrNull()?.uppercase() ?: "A"
        val (bgColor, fgColor) = when (member?.kind) {
            MemberKind.CLI -> colors.panelSubtle to colors.textSub
            else -> colors.onlineSoft to colors.online
        }
        val fontSp = (size.value * 0.42f).coerceIn(9f, 16f).sp
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(bgColor)
                .then(borderMod),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                color = fgColor,
                fontSize = fontSp,
                lineHeight = fontSp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SharedContextPillBar(
    group: GroupChatRecord,
    onClick: () -> Unit
) {
    val colors = LocalMuseColors.current
    val hasContext = group.sharedContext.isNotBlank()
    val pillText = if (hasContext) {
        "共享上下文 · ${group.sharedContext.length} 字"
    } else {
        "添加共享上下文"
    }
    val modeHint = when (group.workflowMode) {
        GroupWorkflowMode.PARALLEL -> "独立并行 · 横滑对比"
        GroupWorkflowMode.REVIEW -> "初稿 → 评审 → 定稿"
        GroupWorkflowMode.A2A_RELAY -> "上限 ${group.maxRelayHops} 跳"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.stageBg)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (hasContext) colors.primarySoft else colors.panelBg,
            border = BorderStroke(
                1.dp,
                if (hasContext) colors.primary.copy(alpha = 0.25f) else colors.border
            ),
            onClick = onClick,
            modifier = Modifier.weight(1f, fill = false)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.LibraryBooks,
                    contentDescription = null,
                    tint = if (hasContext) colors.primary else colors.textSub,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = pillText,
                    color = if (hasContext) colors.primary else colors.textSub,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = modeHint,
            color = colors.textMuted,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1
        )
    }
}

@Composable
private fun GroupRoundSection(
    round: MessageRound,
    group: GroupChatRecord,
    state: MuseUiState,
    onRetry: (String) -> Unit,
    onPinToContext: (GroupChatMessage) -> Unit,
    onCopied: () -> Unit
) {
    val colors = LocalMuseColors.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        round.userMessages.forEach { userMsg ->
            UserBubble(
                message = userMsg,
                state = state,
                modifier = Modifier.padding(horizontal = 14.dp)
            )
        }

        if (round.replies.isNotEmpty()) {
            when (group.workflowMode) {
                GroupWorkflowMode.PARALLEL -> {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(round.replies, key = { _, msg -> msg.id }) { idx, msg ->
                            ReplyCard(
                                message = msg,
                                index = idx,
                                totalReplies = round.replies.size,
                                group = group,
                                state = state,
                                onRetry = { onRetry(msg.id) },
                                onPinToContext = { onPinToContext(msg) },
                                onCopied = onCopied,
                                modifier = Modifier.width(280.dp)
                            )
                        }
                    }
                }

                GroupWorkflowMode.REVIEW -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        round.replies.forEachIndexed { idx, msg ->
                            ReplyCard(
                                message = msg,
                                index = idx,
                                totalReplies = round.replies.size,
                                group = group,
                                state = state,
                                onRetry = { onRetry(msg.id) },
                                onPinToContext = { onPinToContext(msg) },
                                onCopied = onCopied,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                GroupWorkflowMode.A2A_RELAY -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        round.replies.forEachIndexed { idx, msg ->
                            val hasPrev = idx > 0
                            val hasNext = idx < round.replies.lastIndex
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .drawBehind {
                                        val lineX = 7.dp.toPx()
                                        val dotY = 20.dp.toPx()
                                        val dotR = 4.5.dp.toPx()
                                        val strokeW = 1.5.dp.toPx()
                                        if (hasPrev) {
                                            drawLine(
                                                color = colors.borderStrong,
                                                start = Offset(lineX, 0f),
                                                end = Offset(lineX, dotY - dotR),
                                                strokeWidth = strokeW
                                            )
                                        }
                                        if (hasNext) {
                                            drawLine(
                                                color = colors.borderStrong,
                                                start = Offset(lineX, dotY + dotR),
                                                end = Offset(lineX, size.height + 8.dp.toPx()),
                                                strokeWidth = strokeW
                                            )
                                        }
                                        drawCircle(
                                            color = colors.stageBg,
                                            radius = dotR + 2.dp.toPx(),
                                            center = Offset(lineX, dotY)
                                        )
                                        drawCircle(
                                            color = colors.primary,
                                            radius = dotR,
                                            center = Offset(lineX, dotY)
                                        )
                                    }
                                    .padding(start = 20.dp)
                            ) {
                                ReplyCard(
                                    message = msg,
                                    index = idx,
                                    totalReplies = round.replies.size,
                                    group = group,
                                    state = state,
                                    onRetry = { onRetry(msg.id) },
                                    onPinToContext = { onPinToContext(msg) },
                                    onCopied = onCopied,
                                    modifier = Modifier.fillMaxWidth()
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
private fun UserBubble(
    message: GroupChatMessage,
    state: MuseUiState,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val timeText = remember(message.createdAtMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.createdAtMs))
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 310.dp),
            shape = RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp),
            color = colors.primarySoft,
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.3f))
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = message.senderName.ifBlank { "我" },
                        color = colors.primary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = timeText,
                        color = colors.textMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                SelectionContainer {
                    Text(
                        text = message.content,
                        color = colors.textMain,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (message.targets.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        message.targets.forEach { target ->
                            MuseBadge(
                                text = "@${resolveMemberName(state, target)}",
                                textColor = colors.primary,
                                bgColor = colors.cardBg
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
private fun ReplyCard(
    message: GroupChatMessage,
    index: Int,
    totalReplies: Int,
    group: GroupChatRecord,
    state: MuseUiState,
    onRetry: () -> Unit,
    onPinToContext: () -> Unit,
    onCopied: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val clipboard = LocalClipboardManager.current
    var showMoreMenu by remember(message.id) { mutableStateOf(false) }

    val (statusText, statusColor, statusBg) = when (message.status) {
        GroupReplyStatus.QUEUED -> Triple("排队", colors.textMuted, colors.panelSubtle)
        GroupReplyStatus.SENDING -> Triple("发送中", colors.primary, colors.primarySoft)
        GroupReplyStatus.STREAMING -> Triple("生成中", colors.primary, colors.primarySoft)
        GroupReplyStatus.DONE -> Triple("完成", colors.online, colors.onlineSoft)
        GroupReplyStatus.NEEDS_AUTH -> Triple("需登录", colors.warn, colors.warnSoft)
        GroupReplyStatus.ERROR -> Triple("出错", colors.danger, colors.dangerSoft)
    }

    val modeBadgeText = when (group.workflowMode) {
        GroupWorkflowMode.REVIEW -> message.stageLabel?.takeIf { it.isNotBlank() } ?: when {
            index == 0 -> "初稿"
            index == totalReplies - 1 && totalReplies > 1 -> "综合定稿"
            else -> "交叉评审"
        }
        GroupWorkflowMode.A2A_RELAY -> "接力第 ${if (message.hopDepth > 0) message.hopDepth else index + 1} 跳"
        GroupWorkflowMode.PARALLEL -> message.stageLabel?.takeIf { it.isNotBlank() }
    }

    val canPin = message.status == GroupReplyStatus.DONE && message.content.isNotBlank()
    val canRetry = message.status == GroupReplyStatus.ERROR || message.status == GroupReplyStatus.NEEDS_AUTH
    val isPinned = remember(group.sharedContext, message.content) {
        val snippet = message.content.trim()
        snippet.isNotEmpty() && group.sharedContext.contains(snippet.take(80))
    }

    MuseCard(
        modifier = modifier,
        active = isPinned,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MemberAvatar(
                state = state,
                member = message.sender,
                size = 26.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = message.senderName,
                        color = colors.textMain,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    message.sender?.let { sender ->
                        val (kindText, kindColor, kindBg) = when (sender.kind) {
                            MemberKind.MUSE -> Triple("Muse", colors.primary, colors.primarySoft)
                            MemberKind.API -> Triple("API", colors.online, colors.onlineSoft)
                            MemberKind.CLI -> Triple("CLI", colors.textSub, colors.panelSubtle)
                        }
                        MuseBadge(text = kindText, textColor = kindColor, bgColor = kindBg)
                    }
                }
            }
            MuseBadge(text = statusText, textColor = statusColor, bgColor = statusBg)
        }

        if (!modeBadgeText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MuseBadge(
                    text = modeBadgeText,
                    textColor = colors.primary,
                    bgColor = colors.primarySoft
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (message.content.isNotBlank()) {
            SelectionContainer {
                Text(
                    text = message.content,
                    color = colors.textMain,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else if (
            message.status == GroupReplyStatus.QUEUED ||
            message.status == GroupReplyStatus.SENDING ||
            message.status == GroupReplyStatus.STREAMING
        ) {
            val placeholder = when (message.status) {
                GroupReplyStatus.QUEUED -> "排队等待调度…"
                GroupReplyStatus.SENDING -> "正在发送请求…"
                else -> "正在生成回复…"
            }
            Text(
                text = placeholder,
                color = colors.textMuted,
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (!message.error.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.dangerSoft)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    text = message.error,
                    color = colors.danger,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        if (canPin || canRetry) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(thickness = 0.5.dp, color = colors.border)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (canRetry) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.primarySoft,
                        onClick = onRetry
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "重试",
                                color = colors.primary,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                if (canPin) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isPinned) colors.primarySoft else colors.panelSubtle,
                        border = BorderStroke(
                            1.dp,
                            if (isPinned) Color.Transparent else colors.border
                        ),
                        onClick = onPinToContext
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PushPin,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (isPinned) "已置顶" else "置顶为结论",
                                color = if (isPinned) colors.primary else colors.textMain,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                Box {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.panelSubtle,
                        border = BorderStroke(1.dp, colors.border),
                        onClick = { showMoreMenu = true }
                    ) {
                        Text(
                            text = "更多 ▾",
                            color = colors.textSub,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false }
                    ) {
                        if (message.content.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("复制内容") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp)
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    clipboard.setText(AnnotatedString(message.content))
                                    onCopied()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("重新生成") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onRetry()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupComposerDock(
    state: MuseUiState,
    group: GroupChatRecord,
    draftValue: TextFieldValue,
    onDraftChange: (TextFieldValue) -> Unit,
    onChangeMode: (GroupWorkflowMode) -> Unit,
    onSend: () -> Unit
) {
    val colors = LocalMuseColors.current
    var manualMentionOpen by remember(group.id) { mutableStateOf(false) }

    val atRegex = remember { Regex("(?:^|\\s)@([^\\s@]*)$") }
    val textBeforeCursor = remember(draftValue) {
        val end = draftValue.selection.end.coerceIn(0, draftValue.text.length)
        draftValue.text.substring(0, end)
    }
    val atMatch = remember(textBeforeCursor) { atRegex.find(textBeforeCursor) }
    val mentionQuery = atMatch?.groupValues?.getOrNull(1).orEmpty()
    val mentionOpen = atMatch != null || manualMentionOpen

    val allCandidates = remember(group.members, state.accounts, state.externalAgents) {
        buildList {
            add(
                MentionCandidate(
                    key = "all",
                    label = "全体",
                    subtitle = "${group.members.size} 位成员",
                    insertText = "@全体 "
                )
            )
            if (group.members.any { it.kind == MemberKind.MUSE }) {
                add(
                    MentionCandidate(
                        key = "muse",
                        label = "Muse",
                        subtitle = "仅 Muse 账号",
                        insertText = "@Muse "
                    )
                )
            }
            if (group.members.any { it.kind != MemberKind.MUSE }) {
                add(
                    MentionCandidate(
                        key = "api",
                        label = "API",
                        subtitle = "仅外部 Agent",
                        insertText = "@API "
                    )
                )
            }
            group.members.forEach { member ->
                val name = resolveMemberName(state, member)
                val kindLabel = when (member.kind) {
                    MemberKind.MUSE -> "Muse"
                    MemberKind.API -> "API"
                    MemberKind.CLI -> "CLI"
                }
                add(
                    MentionCandidate(
                        key = "${member.kind.name}:${member.id}",
                        label = name,
                        subtitle = kindLabel,
                        insertText = "@$name ",
                        member = member
                    )
                )
            }
        }
    }

    val filteredCandidates = remember(allCandidates, mentionQuery, atMatch) {
        if (atMatch == null || mentionQuery.isBlank()) {
            allCandidates
        } else {
            val q = mentionQuery.lowercase()
            allCandidates.filter { it.label.lowercase().contains(q) }
        }
    }

    val modes = remember {
        listOf(
            GroupWorkflowMode.PARALLEL to "并行",
            GroupWorkflowMode.REVIEW to "评审",
            GroupWorkflowMode.A2A_RELAY to "A2A 接力"
        )
    }
    val selectedModeIndex = modes.indexOfFirst { it.first == group.workflowMode }.coerceAtLeast(0)

    Column(modifier = Modifier.fillMaxWidth()) {
        if (mentionOpen && filteredCandidates.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                shape = RoundedCornerShape(12.dp),
                color = colors.panelBg,
                border = BorderStroke(1.dp, colors.border),
                shadowElevation = 6.dp
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp),
                    contentPadding = PaddingValues(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(filteredCandidates, key = { it.key }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    val fullText = draftValue.text
                                    val cursor = draftValue.selection.end.coerceIn(0, fullText.length)
                                    val before = fullText.substring(0, cursor)
                                    val after = fullText.substring(cursor)
                                    val match = atRegex.find(before)
                                    val newBefore = if (match != null) {
                                        val hasLeadingSpace = match.value.startsWith(" ")
                                        val startIdx = match.range.first + if (hasLeadingSpace) 1 else 0
                                        before.substring(0, startIdx) + item.insertText
                                    } else {
                                        val sep = if (before.isEmpty() || before.last().isWhitespace()) "" else " "
                                        before + sep + item.insertText
                                    }
                                    val updated = newBefore + after
                                    onDraftChange(
                                        TextFieldValue(
                                            text = updated,
                                            selection = TextRange(newBefore.length)
                                        )
                                    )
                                    manualMentionOpen = false
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (item.member != null) {
                                MemberAvatar(
                                    state = state,
                                    member = item.member,
                                    size = 20.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.AlternateEmail,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = item.label,
                                color = colors.textMain,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = item.subtitle,
                                color = colors.textMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }

        Surface(
            color = colors.chromeBg,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                    .padding(bottom = 10.dp)
            ) {
                HorizontalDivider(thickness = 0.5.dp, color = colors.chromeBorder)
                Spacer(modifier = Modifier.height(8.dp))

                MuseSegmentedControl(
                    options = modes.map { it.second },
                    selectedIndex = selectedModeIndex,
                    onSelect = { idx -> onChangeMode(modes[idx].first) },
                    modifier = Modifier.padding(horizontal = 10.dp)
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (manualMentionOpen) colors.primarySoft else colors.panelBg)
                            .border(
                                1.dp,
                                if (manualMentionOpen) colors.primary.copy(alpha = 0.45f) else colors.border,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { manualMentionOpen = !manualMentionOpen },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AlternateEmail,
                            contentDescription = "插入 @成员",
                            tint = colors.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    OutlinedTextField(
                        value = draftValue,
                        onValueChange = { next ->
                            if (manualMentionOpen && next.text != draftValue.text) {
                                manualMentionOpen = false
                            }
                            onDraftChange(next)
                        },
                        modifier = Modifier.weight(1f),
                        placeholder = {
                            Text(
                                text = "向群聊提问，输入 @ 补全成员…",
                                color = colors.textMuted,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        maxLines = 4,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = colors.panelBg,
                            unfocusedContainerColor = colors.panelBg,
                            focusedBorderColor = colors.primary,
                            unfocusedBorderColor = colors.border,
                            focusedTextColor = colors.textMain,
                            unfocusedTextColor = colors.textMain
                        )
                    )

                    val canSend = draftValue.text.isNotBlank()
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (canSend) colors.primary else colors.panelSubtle)
                            .border(
                                1.dp,
                                if (canSend) colors.primary else colors.border,
                                CircleShape
                            )
                            .clickable(enabled = canSend) {
                                manualMentionOpen = false
                                onSend()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = "发送",
                            tint = if (canSend) Color.White else colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupEditorDialog(
    state: MuseUiState,
    initialGroup: GroupChatRecord?,
    onDismiss: () -> Unit,
    onConfirm: (String, List<MemberKey>) -> Unit
) {
    val colors = LocalMuseColors.current
    var name by remember { mutableStateOf(initialGroup?.name ?: "") }
    val selectedMembers = remember {
        mutableStateListOf<MemberKey>().apply {
            if (initialGroup != null) {
                addAll(initialGroup.members)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialGroup == null) "新建群聊" else "编辑群聊成员") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("群聊名称") },
                    placeholder = { Text("例如：架构评审组") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Muse 账号成员",
                    color = colors.textSub,
                    style = MaterialTheme.typography.labelMedium
                )
                if (state.accounts.isEmpty()) {
                    Text(
                        text = "暂无 Muse 账号",
                        color = colors.textMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    state.accounts.forEach { acc ->
                        val key = MemberKey(MemberKind.MUSE, acc.id)
                        val checked = selectedMembers.contains(key)
                        MemberCheckRow(
                            state = state,
                            member = key,
                            title = acc.alias,
                            subtitle = acc.email ?: "Muse 容器",
                            checked = checked,
                            onToggle = {
                                if (checked) selectedMembers.remove(key) else selectedMembers.add(key)
                            }
                        )
                    }
                }

                Text(
                    text = "外部 API Agent",
                    color = colors.textSub,
                    style = MaterialTheme.typography.labelMedium
                )
                if (state.externalAgents.isEmpty()) {
                    Text(
                        text = "暂无外部 API Agent（可在「技能插件」页添加）",
                        color = colors.textMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    state.externalAgents.forEach { agent ->
                        val key = MemberKey(MemberKind.API, agent.id)
                        val checked = selectedMembers.contains(key)
                        MemberCheckRow(
                            state = state,
                            member = key,
                            title = agent.name,
                            subtitle = agent.model.ifBlank { agent.baseUrl },
                            checked = checked,
                            onToggle = {
                                if (checked) selectedMembers.remove(key) else selectedMembers.add(key)
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalName = name.trim().ifBlank { "未命名群聊" }
                    onConfirm(finalName, selectedMembers.toList())
                },
                enabled = selectedMembers.isNotEmpty()
            ) {
                Text(if (initialGroup == null) "创建" else "保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
private fun MemberCheckRow(
    state: MuseUiState,
    member: MemberKey,
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    val colors = LocalMuseColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (checked) colors.cardActiveBg else colors.panelSubtle)
            .border(
                1.dp,
                if (checked) colors.primary.copy(alpha = 0.5f) else colors.border,
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        MemberAvatar(state = state, member = member, size = 24.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.textMain,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = colors.textMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GroupKnowledgeBottomSheet(
    state: MuseUiState,
    group: GroupChatRecord,
    onDismiss: () -> Unit,
    onEditMembers: () -> Unit,
    onDeleteGroup: () -> Unit,
    onUpdateWorkflow: (GroupWorkflowMode, Int) -> Unit,
    onAttachGlobalSkill: (String) -> Unit,
    onSaveKnowledge: (String, List<GroupSharedSkill>, List<GroupMemberRole>) -> Unit
) {
    val colors = LocalMuseColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var sharedContext by remember(group.id) { mutableStateOf(group.sharedContext) }
    var relayHops by remember(group.id) { mutableIntStateOf(group.maxRelayHops.coerceIn(1, 5)) }
    val sharedSkills = remember(group.id) {
        mutableStateListOf<GroupSharedSkill>().apply { addAll(group.sharedSkills) }
    }
    val roleMap = remember(group.id, group.members) {
        mutableMapOf<MemberKey, String>().apply {
            group.memberRoles.forEach { put(it.member, it.role) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.panelBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MuseSectionHeader(
                title = "${group.name} · 知识库与分工",
                subtitle = "配置共享背景、群内技能与成员角色 Prompt",
                action = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = onEditMembers) {
                            Icon(Icons.Outlined.Edit, contentDescription = "编辑成员", tint = colors.textSub)
                        }
                        IconButton(onClick = onDeleteGroup) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除群聊", tint = colors.danger)
                        }
                    }
                }
            )

            MuseCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "A2A 接力最大跳数",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textMain
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.panelSubtle)
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val canDec = relayHops > 1
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(colors.panelBg)
                                .clickable(enabled = canDec) {
                                    relayHops = (relayHops - 1).coerceIn(1, 5)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Remove,
                                contentDescription = "减少跳数",
                                tint = if (canDec) colors.textMain else colors.textMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text(
                            text = "$relayHops 跳",
                            color = colors.primary,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.widthIn(min = 34.dp)
                        )
                        val canInc = relayHops < 5
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(colors.panelBg)
                                .clickable(enabled = canInc) {
                                    relayHops = (relayHops + 1).coerceIn(1, 5)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "增加跳数",
                                tint = if (canInc) colors.textMain else colors.textMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            MuseCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("共享背景上下文", style = MaterialTheme.typography.titleSmall, color = colors.textMain)
                    if (sharedContext.isNotBlank()) {
                        TextButton(onClick = { sharedContext = "" }) {
                            Text("清空", color = colors.danger)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = sharedContext,
                    onValueChange = { sharedContext = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 100.dp, max = 180.dp),
                    placeholder = { Text("输入群内共享的项目背景、约束或已置顶结论…") }
                )
            }

            MuseCard {
                Text("群内技能开关", style = MaterialTheme.typography.titleSmall, color = colors.textMain)
                Spacer(modifier = Modifier.height(8.dp))
                if (sharedSkills.isEmpty()) {
                    Text("当前群聊暂无附加技能", color = colors.textMuted, style = MaterialTheme.typography.bodySmall)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        sharedSkills.forEachIndexed { idx, skill ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(skill.name, style = MaterialTheme.typography.bodyMedium, color = colors.textMain)
                                    if (skill.description.isNotBlank()) {
                                        Text(
                                            skill.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Switch(
                                    checked = skill.enabled,
                                    onCheckedChange = { checked ->
                                        sharedSkills[idx] = skill.copy(enabled = checked)
                                    }
                                )
                            }
                        }
                    }
                }

                val unattachedSkills = state.skills.filter { global ->
                    sharedSkills.none { it.globalSkillId == global.id }
                }
                if (unattachedSkills.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("从技能库快速附加：", color = colors.textSub, style = MaterialTheme.typography.labelSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        unattachedSkills.forEach { skill ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = colors.panelSubtle,
                                border = BorderStroke(1.dp, colors.border),
                                onClick = {
                                    if (sharedSkills.none { it.globalSkillId == skill.id }) {
                                        sharedSkills.add(
                                            GroupSharedSkill(
                                                id = "local-${skill.id}",
                                                name = skill.name,
                                                description = skill.description,
                                                content = skill.content,
                                                enabled = true,
                                                globalSkillId = skill.id
                                            )
                                        )
                                    }
                                }
                            ) {
                                Text(
                                    text = "+ ${skill.name}",
                                    color = colors.primary,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            MuseCard {
                Text("成员角色分工 Prompt", style = MaterialTheme.typography.titleSmall, color = colors.textMain)
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    group.members.forEach { member ->
                        var roleText by remember(group.id, member) {
                            mutableStateOf(roleMap[member] ?: "")
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "${resolveMemberName(state, member)} (${member.kind.name})",
                                color = colors.textSub,
                                style = MaterialTheme.typography.labelMedium
                            )
                            OutlinedTextField(
                                value = roleText,
                                onValueChange = {
                                    roleText = it
                                    roleMap[member] = it
                                },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("例如：负责代码安全审查与边界分析") },
                                maxLines = 3
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("取消")
                }
                Button(
                    onClick = {
                        if (relayHops != group.maxRelayHops) {
                            onUpdateWorkflow(group.workflowMode, relayHops)
                        }
                        val roles = group.members.mapNotNull { member ->
                            val r = roleMap[member]?.trim().orEmpty()
                            if (r.isNotBlank()) GroupMemberRole(member, r) else null
                        }
                        onSaveKnowledge(sharedContext, sharedSkills.toList(), roles)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary)
                ) {
                    Text("保存设置")
                }
            }
        }
    }
}

@Composable
private fun NewTopicConfirmDialog(
    groupName: String,
    onDismiss: () -> Unit,
    onConfirm: (Boolean) -> Unit
) {
    var keepSharedContext by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("开启新话题") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("将为「$groupName」清空当前消息流并重新开始讨论。")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("保留共享上下文与技能", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = keepSharedContext,
                        onCheckedChange = { keepSharedContext = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(keepSharedContext) }) {
                Text("开启新话题")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

private fun groupMessagesByRound(messages: List<GroupChatMessage>): List<MessageRound> {
    if (messages.isEmpty()) return emptyList()
    val rounds = mutableListOf<MessageRound>()
    val currentUsers = mutableListOf<GroupChatMessage>()
    val currentReplies = mutableListOf<GroupChatMessage>()

    fun flush() {
        if (currentUsers.isNotEmpty() || currentReplies.isNotEmpty()) {
            val id = (currentUsers.firstOrNull() ?: currentReplies.first()).id
            rounds.add(
                MessageRound(
                    id = id,
                    userMessages = currentUsers.toList(),
                    replies = currentReplies.toList()
                )
            )
            currentUsers.clear()
            currentReplies.clear()
        }
    }

    messages.forEach { msg ->
        if (msg.role == "user") {
            if (currentReplies.isNotEmpty()) {
                flush()
            }
            currentUsers.add(msg)
        } else {
            currentReplies.add(msg)
        }
    }
    flush()
    return rounds
}

private fun resolveMentionTargets(
    state: MuseUiState,
    group: GroupChatRecord,
    content: String
): List<MemberKey> {
    if (!content.contains('@')) return emptyList()
    if (Regex("@(全体|all)(?=\\s|[\\p{Punct}，。！？、]|$)", RegexOption.IGNORE_CASE).containsMatchIn(content)) {
        return emptyList()
    }

    val matched = mutableListOf<MemberKey>()
    if (Regex("@muse(?=\\s|[\\p{Punct}，。！？、]|$)", RegexOption.IGNORE_CASE).containsMatchIn(content)) {
        matched.addAll(group.members.filter { it.kind == MemberKind.MUSE })
    }
    if (Regex("@api(?=\\s|[\\p{Punct}，。！？、]|$)", RegexOption.IGNORE_CASE).containsMatchIn(content)) {
        matched.addAll(group.members.filter { it.kind != MemberKind.MUSE })
    }

    val namedMembers = group.members
        .map { it to resolveMemberName(state, it).trim() }
        .filter { it.second.isNotEmpty() }
        .sortedByDescending { it.second.length }

    var searchIndex = 0
    while (searchIndex < content.length) {
        val atIdx = content.indexOf('@', startIndex = searchIndex)
        if (atIdx < 0) break
        val afterAt = content.substring(atIdx + 1)
        val hit = namedMembers.firstOrNull { (_, name) ->
            if (!afterAt.startsWith(name, ignoreCase = true)) return@firstOrNull false
            val nextChar = afterAt.getOrNull(name.length)
            nextChar == null || nextChar.isWhitespace() || !nextChar.isLetterOrDigit()
        }
        if (hit != null) {
            matched.add(hit.first)
            searchIndex = atIdx + 1 + hit.second.length
        } else {
            searchIndex = atIdx + 1
        }
    }
    return matched.distinct()
}

private fun resolveMemberName(state: MuseUiState, member: MemberKey): String {
    return when (member.kind) {
        MemberKind.MUSE -> state.accounts.firstOrNull { it.id == member.id }?.alias ?: member.id
        MemberKind.API -> state.externalAgents.firstOrNull { it.id == member.id }?.name ?: member.id
        MemberKind.CLI -> state.externalAgents.firstOrNull { it.id == member.id }?.name ?: member.id
    }
}
