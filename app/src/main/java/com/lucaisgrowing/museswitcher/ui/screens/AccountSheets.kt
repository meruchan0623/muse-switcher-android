package com.lucaisgrowing.museswitcher.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lucaisgrowing.museswitcher.model.AuthState
import com.lucaisgrowing.museswitcher.model.MuseAccountRecord
import com.lucaisgrowing.museswitcher.model.ProxyTestResult
import com.lucaisgrowing.museswitcher.ui.components.MuseAvatarWithQuotaRing
import com.lucaisgrowing.museswitcher.ui.components.MuseBadge
import com.lucaisgrowing.museswitcher.ui.components.MuseCard
import com.lucaisgrowing.museswitcher.ui.components.MuseEmptyState
import com.lucaisgrowing.museswitcher.ui.components.MuseSegmentedControl
import com.lucaisgrowing.museswitcher.ui.components.quotaRingColor
import com.lucaisgrowing.museswitcher.ui.components.remainingQuotaPercent
import com.lucaisgrowing.museswitcher.ui.theme.LocalMuseColors
import com.lucaisgrowing.museswitcher.viewmodel.MuseActions
import com.lucaisgrowing.museswitcher.viewmodel.MuseUiState
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSwitcherSheet(
    state: MuseUiState,
    actions: MuseActions,
    onDismiss: () -> Unit,
    onCreateAccount: () -> Unit,
    onEditAccount: (MuseAccountRecord) -> Unit,
    onOpenCookies: (MuseAccountRecord) -> Unit
) {
    val colors = LocalMuseColors.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState()
    var searchQuery by remember { mutableStateOf("") }
    var deleteCandidate by remember { mutableStateOf<MuseAccountRecord?>(null) }
    var showContinueDialog by remember { mutableStateOf(false) }

    var workingAccounts by remember { mutableStateOf(state.accounts) }
    var draggedAccountId by remember { mutableStateOf<String?>(null) }
    var dragDeltaY by remember { mutableFloatStateOf(0f) }
    var autoScrollVelocity by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(state.accounts, draggedAccountId) {
        if (draggedAccountId == null) {
            workingAccounts = state.accounts
        }
    }

    val isSearching = searchQuery.trim().isNotEmpty()
    val canReorder = !isSearching && workingAccounts.size >= 2
    val latestStateAccounts by rememberUpdatedState(state.accounts)
    val latestActions by rememberUpdatedState(actions)

    val displayedAccounts = remember(workingAccounts, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            workingAccounts
        } else {
            workingAccounts.filter { acc ->
                acc.alias.lowercase().contains(q) ||
                    (acc.email?.lowercase()?.contains(q) == true) ||
                    acc.note.lowercase().contains(q) ||
                    acc.tags.any { it.lowercase().contains(q) }
            }
        }
    }

    fun trySwapDraggedItem() {
        val activeDragId = draggedAccountId ?: return
        val visibleItems = listState.layoutInfo.visibleItemsInfo
        val currentItem = visibleItems.firstOrNull { it.key == activeDragId } ?: return
        val currentIdx = workingAccounts.indexOfFirst { it.id == activeDragId }
        if (currentIdx < 0 || currentItem.index != currentIdx) return

        val draggedCenterY = currentItem.offset + currentItem.size / 2f + dragDeltaY
        val targetItem = when {
            dragDeltaY > 0f -> {
                visibleItems
                    .filter { it.index > currentItem.index }
                    .firstOrNull { draggedCenterY > it.offset + it.size / 2f }
            }
            dragDeltaY < 0f -> {
                visibleItems
                    .filter { it.index < currentItem.index }
                    .lastOrNull { draggedCenterY < it.offset + it.size / 2f }
            }
            else -> null
        } ?: return

        val targetIdx = targetItem.index.coerceIn(0, workingAccounts.lastIndex)
        if (targetIdx == currentIdx) return

        val mutable = workingAccounts.toMutableList()
        val moved = mutable.removeAt(currentIdx)
        mutable.add(targetIdx, moved)
        workingAccounts = mutable
        dragDeltaY -= (targetItem.offset - currentItem.offset)
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    LaunchedEffect(draggedAccountId) {
        while (draggedAccountId != null) {
            val v = autoScrollVelocity
            if (v != 0f) {
                val consumed = listState.scrollBy(v)
                if (consumed != 0f) {
                    trySwapDraggedItem()
                }
            }
            delay(16)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.panelBg,
        contentColor = colors.textMain,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.borderStrong)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "切换账号",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textMain
                    )
                    MuseBadge(
                        text = "${state.accounts.size}",
                        textColor = colors.textSub,
                        bgColor = colors.panelSubtle
                    )
                }
                Button(
                    onClick = onCreateAccount,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("新建账号", style = MaterialTheme.typography.labelLarge)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Search box
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = {
                    Text(
                        "搜索别名、邮箱、备注或标签",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清除",
                                tint = colors.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.inputBg,
                    unfocusedContainerColor = colors.inputBg,
                    focusedBorderColor = colors.primary,
                    unfocusedBorderColor = colors.border,
                    focusedTextColor = colors.textMain,
                    unfocusedTextColor = colors.textMain
                )
            )

            if (canReorder) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "长按账号卡片可上下拖动排序，顺序将同步至顶部切换器",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (displayedAccounts.isEmpty()) {
                MuseEmptyState(
                    icon = Icons.Rounded.Search,
                    title = "没有匹配的账号",
                    subtitle = "尝试调整搜索关键词，或直接新建账号",
                    actionLabel = "新建账号",
                    onAction = onCreateAccount
                )
            } else {
                val edgeScrollZonePx = with(density) { 48.dp.toPx() }
                val maxAutoScrollStepPx = with(density) { 10.dp.toPx() }

                LazyColumn(
                    state = listState,
                    userScrollEnabled = draggedAccountId == null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .then(
                            if (canReorder) {
                                Modifier.pointerInput(Unit) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val longPress = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture

                                        val hit = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                            val y = longPress.position.y.toInt()
                                            y in item.offset..(item.offset + item.size)
                                        }
                                        val id = hit?.key as? String ?: return@awaitEachGesture

                                        draggedAccountId = id
                                        dragDeltaY = 0f
                                        autoScrollVelocity = 0f
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                                        var finishedNormally = false
                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) {
                                                    change.consume()
                                                    finishedNormally = true
                                                    break
                                                }
                                                val deltaY = change.positionChange().y
                                                change.consume()
                                                if (deltaY != 0f) {
                                                    dragDeltaY += deltaY
                                                    trySwapDraggedItem()
                                                }

                                                val layoutInfo = listState.layoutInfo
                                                val currentItem = layoutInfo.visibleItemsInfo
                                                    .firstOrNull { it.key == draggedAccountId }
                                                if (currentItem != null) {
                                                    val topEdge = currentItem.offset + dragDeltaY
                                                    val bottomEdge = topEdge + currentItem.size
                                                    val vpStart = layoutInfo.viewportStartOffset.toFloat()
                                                    val vpEnd = layoutInfo.viewportEndOffset.toFloat()
                                                    autoScrollVelocity = when {
                                                        bottomEdge > vpEnd - edgeScrollZonePx -> {
                                                            val ratio = ((bottomEdge - (vpEnd - edgeScrollZonePx)) / edgeScrollZonePx)
                                                                .coerceIn(0f, 1f)
                                                            maxAutoScrollStepPx * ratio
                                                        }
                                                        topEdge < vpStart + edgeScrollZonePx -> {
                                                            val ratio = (((vpStart + edgeScrollZonePx) - topEdge) / edgeScrollZonePx)
                                                                .coerceIn(0f, 1f)
                                                            -maxAutoScrollStepPx * ratio
                                                        }
                                                        else -> 0f
                                                    }
                                                } else {
                                                    autoScrollVelocity = 0f
                                                }
                                            }
                                        } finally {
                                            val finalIds = workingAccounts.map { it.id }
                                            val prevIds = latestStateAccounts.map { it.id }
                                            draggedAccountId = null
                                            dragDeltaY = 0f
                                            autoScrollVelocity = 0f
                                            if (finishedNormally) {
                                                if (finalIds != prevIds) {
                                                    latestActions.reorderAccounts(finalIds)
                                                }
                                            } else {
                                                workingAccounts = latestStateAccounts
                                            }
                                        }
                                    }
                                }
                            } else {
                                Modifier
                            }
                        ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 14.dp)
                ) {
                    items(displayedAccounts, key = { it.id }) { account ->
                        val isActive = account.id == state.activeAccountId
                        val isDragging = account.id == draggedAccountId
                        val dragElevationPx = with(density) { 10.dp.toPx() }
                        val itemModifier = if (isDragging) {
                            Modifier
                                .zIndex(1f)
                                .graphicsLayer {
                                    translationY = dragDeltaY
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                    shadowElevation = dragElevationPx
                                    shape = RoundedCornerShape(14.dp)
                                }
                        } else {
                            Modifier.animateItem()
                        }

                        AccountSheetCard(
                            account = account,
                            isActive = isActive,
                            isDragging = isDragging,
                            modifier = itemModifier,
                            onSelect = {
                                if (draggedAccountId == null) {
                                    actions.selectAccount(account.id)
                                    onDismiss()
                                }
                            },
                            onContinueConversation = {
                                if (isActive) {
                                    showContinueDialog = true
                                } else {
                                    actions.continueConversationOnAccount(account.id)
                                    onDismiss()
                                }
                            },
                            onTogglePin = { actions.togglePinAccount(account.id) },
                            onEdit = { onEditAccount(account) },
                            onCookies = { onOpenCookies(account) },
                            onSyncQuota = { actions.refreshAccountQuota(account.id) },
                            onClearSession = { actions.clearAccountSession(account.id) },
                            onDelete = { deleteCandidate = account }
                        )
                    }
                }
            }
        }
    }

    if (showContinueDialog) {
        ContinueConversationDialog(
            state = state,
            actions = actions,
            onDismissDialog = { showContinueDialog = false },
            onDismissSheet = onDismiss,
            onCreateAccount = onCreateAccount
        )
    }

    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = colors.panelBg,
            title = { Text("删除账号", color = colors.textMain) },
            text = {
                Text(
                    "确定要删除「${target.alias}」及其本地 Cookie 与会话状态吗？此操作不可撤销。",
                    color = colors.textSub
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        actions.deleteAccount(target.id)
                        deleteCandidate = null
                    }
                ) {
                    Text("删除", color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("取消", color = colors.textSub)
                }
            }
        )
    }
}

@Composable
private fun AccountSheetCard(
    account: MuseAccountRecord,
    isActive: Boolean,
    isDragging: Boolean = false,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit,
    onContinueConversation: () -> Unit,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onCookies: () -> Unit,
    onSyncQuota: () -> Unit,
    onClearSession: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LocalMuseColors.current
    var menuExpanded by remember { mutableStateOf(false) }

    val remainingPct = account.remainingQuotaPercent()
    val emailTrimmed = account.email?.trim()?.takeIf { it.isNotEmpty() }
    val noteTrimmed = account.note.trim().takeIf { it.isNotEmpty() }
    val hasProxy = !account.proxyUrl.isNullOrBlank()
    val subtitle = buildList {
        if (emailTrimmed != null) add(emailTrimmed)
        else if (noteTrimmed != null) add(noteTrimmed)
        if (hasProxy) add("代理")
    }.joinToString(" · ")

    val continueGradient = remember {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFF6D28D9),
                Color(0xFF2563EB),
                Color(0xFF0D9488)
            )
        )
    }

    MuseCard(
        modifier = modifier,
        active = isActive || isDragging,
        contentPadding = PaddingValues(start = 11.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
        onClick = onSelect
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MuseAvatarWithQuotaRing(
                account = account,
                size = 36.dp,
                dotBorderColor = if (isActive) colors.cardActiveBg else colors.cardBg
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = account.alias,
                        color = colors.textMain,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (account.pinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "已置顶",
                            tint = colors.primary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    if (isActive) {
                        MuseBadge(
                            text = "当前",
                            textColor = colors.primary,
                            bgColor = colors.primarySoft
                        )
                    }
                }

                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = colors.textMuted,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (remainingPct != null) {
                    val barColor = quotaRingColor(remainingPct, colors)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(colors.textMuted.copy(alpha = 0.22f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(remainingPct / 100f)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(barColor)
                            )
                        }
                        Text(
                            text = "剩余 $remainingPct%",
                            color = colors.textSub,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "更多操作",
                        tint = colors.textSub,
                        modifier = Modifier.size(20.dp)
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = colors.panelBg
                ) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(continueGradient)
                            .clickable {
                                menuExpanded = false
                                onContinueConversation()
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "跨号续聊",
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = colors.border
                    )

                    DropdownMenuItem(
                        text = { Text("编辑", color = colors.textMain) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                tint = colors.textSub,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Cookie", color = colors.textMain) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Cookie,
                                contentDescription = null,
                                tint = colors.textSub,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onCookies()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (account.pinned) "取消置顶" else "置顶",
                                color = colors.textMain
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (account.pinned) Icons.Outlined.PushPin else Icons.Rounded.PushPin,
                                contentDescription = null,
                                tint = colors.textSub,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onTogglePin()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("清除会话", color = colors.textMain) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = colors.textSub,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onClearSession()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("刷新额度", color = colors.textMain) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = colors.textSub,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onSyncQuota()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("删除", color = colors.danger) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = colors.danger,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueConversationDialog(
    state: MuseUiState,
    actions: MuseActions,
    onDismissDialog: () -> Unit,
    onDismissSheet: () -> Unit,
    onCreateAccount: () -> Unit
) {
    val colors = LocalMuseColors.current
    val candidates = remember(state.accounts, state.activeAccountId) {
        state.accounts
            .filter { it.id != state.activeAccountId }
            .sortedWith(
                compareByDescending<MuseAccountRecord> { it.authState == AuthState.AUTHENTICATED }
                    .thenByDescending { it.remainingQuotaPercent() ?: 100 }
            )
    }

    if (candidates.isEmpty()) {
        AlertDialog(
            onDismissRequest = onDismissDialog,
            containerColor = colors.panelBg,
            title = {
                Text(
                    text = "跨号续聊 · 选择目标账号",
                    color = colors.textMain,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "暂无其他可续聊的目标账号",
                        color = colors.textMain,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "请先新建或导入至少一个其他 Muse 账号",
                        color = colors.textMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDismissDialog()
                        onCreateAccount()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = Color.White
                    )
                ) {
                    Text("新建账号")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDialog) {
                    Text("取消", color = colors.textSub)
                }
            }
        )
        return
    }

    val recommendedId = candidates.first().id
    var selectedId by remember(candidates) { mutableStateOf(recommendedId) }
    val selected = candidates.firstOrNull { it.id == selectedId } ?: candidates.first()
    val srcLabel = state.activeAccount?.alias ?: "当前账号"

    AlertDialog(
        onDismissRequest = onDismissDialog,
        containerColor = colors.panelBg,
        title = {
            Text(
                text = "跨号续聊 · 选择目标账号",
                color = colors.textMain,
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.panelSubtle)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "将提取「$srcLabel」最近对话上下文（同时备份到剪贴板），切号后自动填入目标账号输入框。",
                        color = colors.textSub,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(candidates, key = { it.id }) { acc ->
                        val isSelected = acc.id == selected.id
                        val rem = acc.remainingQuotaPercent()
                        val subParts = buildList {
                            if (rem != null) add("剩余 $rem%")
                            acc.email?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
                        }.joinToString(" · ")

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) colors.cardActiveBg else colors.cardBg,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelected) colors.primary else colors.border
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selectedId = acc.id }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MuseAvatarWithQuotaRing(
                                    account = acc,
                                    size = 32.dp,
                                    dotBorderColor = if (isSelected) colors.cardActiveBg else colors.cardBg
                                )

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Text(
                                            text = acc.alias,
                                            color = colors.textMain,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (acc.id == recommendedId) {
                                            MuseBadge(
                                                text = "推荐",
                                                textColor = colors.primary,
                                                bgColor = colors.primarySoft
                                            )
                                        }
                                        if (acc.authState == AuthState.LOGGED_OUT) {
                                            MuseBadge(
                                                text = "需登录",
                                                textColor = colors.danger,
                                                bgColor = colors.dangerSoft
                                            )
                                        }
                                    }
                                    if (subParts.isNotBlank()) {
                                        Text(
                                            text = subParts,
                                            color = colors.textMuted,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .border(
                                            width = 1.5.dp,
                                            color = if (isSelected) colors.primary else colors.borderStrong,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(colors.primary)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    actions.continueConversationOnAccount(selected.id)
                    onDismissDialog()
                    onDismissSheet()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = "切到「${selected.alias}」续聊",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissDialog) {
                Text("取消", color = colors.textSub)
            }
        }
    )
}

@Composable
fun AccountEditorDialog(
    existing: MuseAccountRecord?,
    actions: MuseActions,
    onDismiss: () -> Unit
) {
    val colors = LocalMuseColors.current
    var alias by remember(existing) { mutableStateOf(existing?.alias ?: "") }
    var note by remember(existing) { mutableStateOf(existing?.note ?: "") }
    var tagsText by remember(existing) { mutableStateOf(existing?.tags?.joinToString(", ") ?: "") }
    var pinned by remember(existing) { mutableStateOf(existing?.pinned ?: false) }
    var advancedExpanded by remember { mutableStateOf(false) }
    var proxyUrl by remember(existing) { mutableStateOf(existing?.proxyUrl ?: "") }
    var timezone by remember(existing) { mutableStateOf(existing?.timezone ?: "") }
    var cookieText by remember { mutableStateOf("") }
    var testingProxy by remember { mutableStateOf(false) }
    var proxyTestResult by remember { mutableStateOf<ProxyTestResult?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panelBg,
        title = {
            Text(
                text = if (existing == null) "新建账号" else "编辑账号",
                color = colors.textMain,
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = alias,
                    onValueChange = { alias = it },
                    label = { Text("别名") },
                    placeholder = { Text("如：主力号 / 工作号") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注") },
                    placeholder = { Text("可选用途说明") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("标签 (逗号分隔)") },
                    placeholder = { Text("主力, Pro, 团队") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("置顶显示", color = colors.textMain, style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = pinned, onCheckedChange = { pinned = it })
                }

                // Collapsible advanced settings
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.panelSubtle,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { advancedExpanded = !advancedExpanded }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "高级设置（代理 / 时区 / Cookie）",
                            color = colors.textMain,
                            style = MaterialTheme.typography.labelLarge
                        )
                        Icon(
                            imageVector = if (advancedExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (advancedExpanded) "收起高级设置" else "展开高级设置",
                            tint = colors.textSub,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = advancedExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.panelSubtle)
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = proxyUrl,
                            onValueChange = {
                                proxyUrl = it
                                proxyTestResult = null
                            },
                            label = { Text("代理地址 (可选)") },
                            placeholder = { Text("http://127.0.0.1:7890 或 socks5://...") },
                            singleLine = true,
                            trailingIcon = {
                                TextButton(
                                    enabled = !testingProxy,
                                    onClick = {
                                        testingProxy = true
                                        actions.testProxy(proxyUrl.trim()) { res ->
                                            testingProxy = false
                                            proxyTestResult = res
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Speed,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(if (testingProxy) "测试中" else "测试连接")
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        proxyTestResult?.let { res ->
                            MuseBadge(
                                text = if (res.ok) "连通 ${res.latencyMs}ms · ${res.message}" else "失败 · ${res.message}",
                                textColor = if (res.ok) colors.online else colors.danger,
                                bgColor = if (res.ok) colors.onlineSoft else colors.dangerSoft
                            )
                        }
                        OutlinedTextField(
                            value = timezone,
                            onValueChange = { timezone = it },
                            label = { Text("时区 (可选)") },
                            placeholder = { Text("Asia/Shanghai") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = cookieText,
                            onValueChange = { cookieText = it },
                            label = { Text(if (existing == null) "导入 Cookie (可选)" else "覆盖 Cookie (留空保留原值)") },
                            placeholder = { Text("支持 JSON / Netscape / Cookie Header") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val tags = tagsText.split(",", "，").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    val cleanAlias = alias.trim().ifEmpty { "Muse 账号" }
                    if (existing == null) {
                        actions.createAccount(
                            alias = cleanAlias,
                            note = note.trim(),
                            proxyUrl = proxyUrl.trim().ifEmpty { null },
                            timezone = timezone.trim().ifEmpty { null },
                            cookieText = cookieText.trim().ifEmpty { null },
                            tags = tags,
                            pinned = pinned
                        )
                    } else {
                        actions.updateAccount(
                            accountId = existing.id,
                            alias = cleanAlias,
                            note = note.trim(),
                            proxyUrl = proxyUrl.trim().ifEmpty { null },
                            timezone = timezone.trim().ifEmpty { null },
                            cookieText = cookieText.trim().ifEmpty { null },
                            tags = tags,
                            pinned = pinned
                        )
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = Color.White)
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = colors.textSub)
            }
        }
    )
}

@Composable
fun CookieImportExportDialog(
    account: MuseAccountRecord,
    actions: MuseActions,
    onDismiss: () -> Unit
) {
    val colors = LocalMuseColors.current
    val clipboard = LocalClipboardManager.current
    var modeIndex by remember { mutableIntStateOf(0) }
    var formatIndex by remember { mutableIntStateOf(0) }
    var exportedText by remember { mutableStateOf("") }
    var exportedCount by remember { mutableIntStateOf(0) }
    var importText by remember { mutableStateOf("") }

    val formats = listOf("json" to "JSON", "netscape" to "Netscape", "header" to "Header")

    LaunchedEffect(account.id, modeIndex, formatIndex) {
        if (modeIndex == 0) {
            val fmt = formats[formatIndex].first
            actions.exportAccountCookies(account.id, fmt) { text, count ->
                exportedText = text
                exportedCount = count
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panelBg,
        title = {
            Text(
                text = "${account.alias} · Cookie",
                color = colors.textMain,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MuseSegmentedControl(
                    options = listOf("导出 Cookie", "导入 Cookie"),
                    selectedIndex = modeIndex,
                    onSelect = { modeIndex = it }
                )

                if (modeIndex == 0) {
                    MuseSegmentedControl(
                        options = formats.map { it.second },
                        selectedIndex = formatIndex,
                        onSelect = { formatIndex = it }
                    )
                    Text(
                        text = "共 $exportedCount 条 Cookie",
                        color = colors.textMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 110.dp, max = 210.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.inputBg)
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp)
                    ) {
                        Text(
                            text = exportedText.ifBlank { "(当前账号暂无可导出的 Cookie)" },
                            color = colors.textMain,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        label = { Text("粘贴 Cookie 内容") },
                        placeholder = { Text("支持 JSON 数组、Netscape cookies.txt 或 Cookie: 请求头") },
                        minLines = 5,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            if (modeIndex == 0) {
                Button(
                    enabled = exportedText.isNotBlank(),
                    onClick = {
                        clipboard.setText(AnnotatedString(exportedText))
                        actions.showNotice("已复制 $exportedCount 条 Cookie")
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = Color.White)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("复制")
                }
            } else {
                Button(
                    enabled = importText.isNotBlank(),
                    onClick = {
                        actions.updateAccount(
                            accountId = account.id,
                            alias = account.alias,
                            note = account.note,
                            proxyUrl = account.proxyUrl,
                            timezone = account.timezone,
                            cookieText = importText.trim(),
                            tags = account.tags,
                            pinned = account.pinned
                        )
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = Color.White)
                ) {
                    Text("导入并保存")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭", color = colors.textSub)
            }
        }
    )
}
