package com.lucaisgrowing.museswitcher.ui.screens

import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.lucaisgrowing.museswitcher.model.AuthState
import com.lucaisgrowing.museswitcher.model.MuseAccountRecord
import com.lucaisgrowing.museswitcher.model.QuickPromptRecord
import com.lucaisgrowing.museswitcher.ui.components.MuseAvatarWithQuotaRing
import com.lucaisgrowing.museswitcher.ui.components.MuseBadge
import com.lucaisgrowing.museswitcher.ui.components.MuseCard
import com.lucaisgrowing.museswitcher.ui.components.MuseEmptyState
import com.lucaisgrowing.museswitcher.ui.components.remainingQuotaPercent
import com.lucaisgrowing.museswitcher.ui.theme.LocalMuseColors
import com.lucaisgrowing.museswitcher.viewmodel.MainTab
import com.lucaisgrowing.museswitcher.viewmodel.MuseActions
import com.lucaisgrowing.museswitcher.viewmodel.MuseUiState
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.tanh

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BrowserWorkspaceScreen(
    state: MuseUiState,
    actions: MuseActions
) {
    val colors = LocalMuseColors.current
    val clipboard = LocalClipboardManager.current

    var showAccountSheet by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<MuseAccountRecord?>(null) }
    var showCreateAccount by remember { mutableStateOf(false) }
    var cookieAccount by remember { mutableStateOf<MuseAccountRecord?>(null) }
    var showControlCenter by remember { mutableStateOf(false) }
    var showPromptsManager by remember { mutableStateOf(false) }

    val activeAccount = state.activeAccount
    val pageError = state.browserMeta.errorMessage
        ?: state.activeAccountId?.let { state.accountErrors[it] }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.stageBg)
    ) {
        // 52.dp Top Chrome Bar + Collapsible Quick Prompts Bar
        Surface(
            color = colors.chromeBg,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(start = 8.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left: Centered Account Carousel with smooth edge fade scrims
                    BackgroundlessAccountCarousel(
                        accounts = state.accounts,
                        activeAccountId = state.activeAccountId,
                        onSelectAccount = { actions.selectAccount(it) },
                        onOpenSwitcher = { showAccountSheet = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    // Right: 3 Compact Navigation Icons
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { actions.toggleQuickPromptsBar() },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (state.showQuickPromptsBar) colors.primarySoft else Color.Transparent
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = "快捷 Prompt",
                                    tint = if (state.showQuickPromptsBar) colors.primary else colors.textSub,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        CompactNavIcon(
                            icon = Icons.Rounded.Forum,
                            contentDescription = "群聊",
                            onClick = { actions.selectTab(MainTab.GROUPS) }
                        )

                        Box {
                            CompactNavIcon(
                                icon = Icons.Rounded.MoreVert,
                                contentDescription = "控制中心",
                                onClick = { showControlCenter = true }
                            )
                            if (state.updateCheckResult?.hasUpdate == true) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 6.dp, end = 6.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(colors.danger)
                                )
                            }
                        }
                    }
                }

                // Collapsible Quick Prompts Capsule Bar
                AnimatedVisibility(
                    visible = state.showQuickPromptsBar,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 6.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LazyRow(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(end = 6.dp)
                        ) {
                            items(state.quickPrompts, key = { it.id }) { prompt ->
                                QuickPromptCapsule(
                                    prompt = prompt,
                                    onTap = {
                                        actions.injectTextToActiveMuse(prompt.content, autoSubmit = false)
                                    },
                                    onLongPress = {
                                        actions.injectTextToActiveMuse(prompt.content, autoSubmit = true)
                                    }
                                )
                            }

                            item {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = colors.panelSubtle,
                                    border = BorderStroke(1.dp, colors.border),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable { showPromptsManager = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = "管理快捷 Prompt",
                                            tint = colors.textSub,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "管理",
                                            color = colors.textSub,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }
                            }
                        }

                        IconButton(
                            onClick = { actions.toggleQuickPromptsBar() },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                contentDescription = "收起",
                                tint = colors.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = colors.chromeBorder.copy(alpha = 0.7f)
                )
            }
        }

        // Full-bleed WebView Stage
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    FrameLayout(context).also { container ->
                        actions.attachBrowserContainer(container)
                    }
                },
                onRelease = { container ->
                    actions.detachBrowserContainer(container)
                }
            )

            // 2.dp Linear Progress Bar
            androidx.compose.animation.AnimatedVisibility(
                visible = state.browserMeta.isLoading && state.browserMeta.progress in 1..99,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                LinearProgressIndicator(
                    progress = { (state.browserMeta.progress.coerceIn(0, 100)) / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = colors.primary,
                    trackColor = Color.Transparent
                )
            }

            // Logged-out light top banner
            androidx.compose.animation.AnimatedVisibility(
                visible = activeAccount?.authState == AuthState.LOGGED_OUT && pageError.isNullOrBlank(),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.panelBg.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, colors.warn.copy(alpha = 0.45f)),
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(colors.warnSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PersonOutline,
                                contentDescription = null,
                                tint = colors.warn,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = "当前账号未登录或会话已过期",
                            color = colors.textMain,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { showAccountSheet = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("切号", color = colors.primary, style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(
                            onClick = { actions.navigateActiveMuse("account_center") },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("去登录", color = colors.warn, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            // Empty State or Network / Page Error Recovery Card
            if (activeAccount == null && pageError.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.stageBg)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    MuseEmptyState(
                        icon = Icons.Rounded.Language,
                        title = "尚未添加 Muse 账号",
                        subtitle = "新建一个 Muse 账号即可打开工作台，或前往「同步设置」通过 WebDAV 拉取备份。",
                        actionLabel = "新建账号",
                        onAction = { showCreateAccount = true }
                    )
                }
            } else if (!pageError.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.stageBg.copy(alpha = 0.88f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    MuseCard(modifier = Modifier.widthIn(max = 360.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(colors.dangerSoft),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiOff,
                                    contentDescription = null,
                                    tint = colors.danger,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "页面加载受阻",
                                    color = colors.textMain,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = pageError,
                                    color = colors.textSub,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showAccountSheet = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, colors.border)
                            ) {
                                Text("切换账号", color = colors.textMain)
                            }
                            Button(
                                onClick = { actions.reloadActiveMuse() },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primary,
                                    contentColor = Color.White
                                )
                            ) {
                                Text("重新加载")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showControlCenter) {
        ControlCenterSheet(
            state = state,
            actions = actions,
            onCopyText = { text -> clipboard.setText(AnnotatedString(text)) },
            onDismiss = { showControlCenter = false }
        )
    }

    if (showAccountSheet) {
        AccountSwitcherSheet(
            state = state,
            actions = actions,
            onDismiss = { showAccountSheet = false },
            onCreateAccount = { showCreateAccount = true },
            onEditAccount = { editingAccount = it },
            onOpenCookies = { cookieAccount = it }
        )
    }

    if (showCreateAccount) {
        AccountEditorDialog(
            existing = null,
            actions = actions,
            onDismiss = { showCreateAccount = false }
        )
    }

    editingAccount?.let { target ->
        AccountEditorDialog(
            existing = target,
            actions = actions,
            onDismiss = { editingAccount = null }
        )
    }

    cookieAccount?.let { target ->
        CookieImportExportDialog(
            account = target,
            actions = actions,
            onDismiss = { cookieAccount = null }
        )
    }

    if (showPromptsManager) {
        QuickPromptsManagerDialog(
            prompts = state.quickPrompts,
            actions = actions,
            onDismiss = { showPromptsManager = false }
        )
    }
}

@Composable
private fun BackgroundlessAccountCarousel(
    accounts: List<MuseAccountRecord>,
    activeAccountId: String?,
    onSelectAccount: (String) -> Unit,
    onOpenSwitcher: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val density = LocalDensity.current

    if (accounts.isEmpty()) {
        Box(
            modifier = modifier.background(Color.Transparent),
            contentAlignment = Alignment.CenterStart
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = colors.panelSubtle.copy(alpha = 0.85f),
                border = BorderStroke(0.75.dp, colors.border.copy(alpha = 0.7f)),
                modifier = Modifier
                    .padding(start = 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onOpenSwitcher)
            ) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    MuseAvatarWithQuotaRing(
                        account = null,
                        size = 26.dp,
                        showRing = false,
                        showStatusDot = false,
                        dotBorderColor = colors.panelSubtle
                    )
                    Text(
                        text = "添加账号",
                        color = colors.textSub,
                        fontSize = 13.5.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        return
    }

    val activeIdx = accounts.indexOfFirst { it.id == activeAccountId }.let { if (it >= 0) it else 0 }
    val active = accounts[activeIdx]
    val prev = if (accounts.size >= 3) accounts[(activeIdx - 1 + accounts.size) % accounts.size] else null
    val next = if (accounts.size >= 2) accounts[(activeIdx + 1) % accounts.size] else null

    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestAccounts by rememberUpdatedState(accounts)
    val latestActiveId by rememberUpdatedState(activeAccountId)
    val latestOnSelect by rememberUpdatedState(onSelectAccount)

    var dragPx by remember { mutableFloatStateOf(0f) }
    var isSettling by remember { mutableStateOf(false) }
    val settleAnim = remember { Animatable(0f) }

    val stepPx = with(density) { 58.dp.toPx() }
    val thresholdPx = with(density) { 22.dp.toPx() }
    val maxDragPx = with(density) { 68.dp.toPx() }
    val minFlingDragPx = with(density) { 8.dp.toPx() }

    val edgeScrimColor = colors.chromeBg
    val leftFadeBrush = remember(edgeScrimColor) {
        Brush.horizontalGradient(
            0.00f to edgeScrimColor,
            0.28f to edgeScrimColor.copy(alpha = 0.84f),
            0.58f to edgeScrimColor.copy(alpha = 0.42f),
            0.82f to edgeScrimColor.copy(alpha = 0.12f),
            1.00f to Color.Transparent
        )
    }
    val rightFadeBrush = remember(edgeScrimColor) {
        Brush.horizontalGradient(
            0.00f to Color.Transparent,
            0.18f to edgeScrimColor.copy(alpha = 0.12f),
            0.42f to edgeScrimColor.copy(alpha = 0.42f),
            0.72f to edgeScrimColor.copy(alpha = 0.84f),
            1.00f to edgeScrimColor
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .background(Color.Transparent)
            .clipToBounds()
            .then(
                if (accounts.size >= 2) {
                    Modifier.pointerInput(Unit) {
                        val velocityTracker = VelocityTracker()
                        var totalDrag = 0f
                        var triggeredHaptic = false
                        detectHorizontalDragGestures(
                            onDragStart = {
                                if (isSettling) return@detectHorizontalDragGestures
                                totalDrag = 0f
                                triggeredHaptic = false
                                velocityTracker.resetTracking()
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                if (isSettling) return@detectHorizontalDragGestures
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                totalDrag += dragAmount
                                dragPx = maxDragPx * tanh(totalDrag / (maxDragPx * 1.4f))
                                if (!triggeredHaptic && abs(totalDrag) >= thresholdPx) {
                                    triggeredHaptic = true
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            },
                            onDragEnd = {
                                if (isSettling) return@detectHorizontalDragGestures
                                val vx = velocityTracker.calculateVelocity().x
                                val curList = latestAccounts
                                val shouldSwitch = curList.size >= 2 && (
                                    abs(totalDrag) >= thresholdPx ||
                                        (abs(vx) >= 320f && abs(totalDrag) >= minFlingDragPx)
                                    )
                                if (shouldSwitch) {
                                    val swipeLeft = if (abs(totalDrag) >= minFlingDragPx) totalDrag < 0f else vx < 0f
                                    val curIdx = curList.indexOfFirst { it.id == latestActiveId }
                                        .let { if (it >= 0) it else 0 }
                                    val nextIdx = if (swipeLeft) {
                                        (curIdx + 1) % curList.size
                                    } else {
                                        (curIdx - 1 + curList.size) % curList.size
                                    }
                                    val targetId = curList[nextIdx].id
                                    val slideTarget = if (swipeLeft) -stepPx else stepPx
                                    isSettling = true
                                    scope.launch {
                                        try {
                                            settleAnim.snapTo(dragPx)
                                            settleAnim.animateTo(
                                                targetValue = slideTarget,
                                                animationSpec = tween(durationMillis = 135, easing = FastOutSlowInEasing)
                                            ) {
                                                dragPx = value
                                            }
                                            latestOnSelect(targetId)
                                            dragPx = 0f
                                        } finally {
                                            isSettling = false
                                        }
                                    }
                                } else {
                                    isSettling = true
                                    scope.launch {
                                        try {
                                            settleAnim.snapTo(dragPx)
                                            settleAnim.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(
                                                    dampingRatio = 0.82f,
                                                    stiffness = Spring.StiffnessMedium
                                                )
                                            ) {
                                                dragPx = value
                                            }
                                        } finally {
                                            isSettling = false
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                if (isSettling) return@detectHorizontalDragGestures
                                isSettling = true
                                scope.launch {
                                    try {
                                        settleAnim.snapTo(dragPx)
                                        settleAnim.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = 0.82f,
                                                stiffness = Spring.StiffnessMedium
                                            )
                                        ) {
                                            dragPx = value
                                        }
                                    } finally {
                                        isSettling = false
                                    }
                                }
                            }
                        )
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = if (accounts.size >= 2) Alignment.Center else Alignment.CenterStart
    ) {
        val sideFadeWidth = (maxWidth * 0.13f).coerceIn(22.dp, 34.dp)
        val activeLabelMaxWidth = when {
            accounts.size >= 3 -> (maxWidth - 136.dp).coerceIn(78.dp, 132.dp)
            accounts.size == 2 -> (maxWidth - 102.dp).coerceIn(96.dp, 152.dp)
            else -> (maxWidth - 56.dp).coerceIn(112.dp, 180.dp)
        }
        val activePillBg = colors.panelSubtle.copy(alpha = if (colors.isDark) 0.78f else 0.9f)
        val activePillBorder = colors.border.copy(alpha = if (colors.isDark) 0.8f else 0.72f)

        Row(
            modifier = Modifier
                .then(if (accounts.size == 1) Modifier.padding(start = 4.dp) else Modifier)
                .graphicsLayer { translationX = dragPx },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (prev != null) {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            val p = (dragPx / stepPx).coerceIn(-1f, 1f)
                            val scale: Float
                            val a: Float
                            if (p >= 0f) {
                                scale = 0.86f + (1.0f - 0.86f) * p
                                a = 0.62f + (1.0f - 0.62f) * p
                            } else {
                                val t = -p
                                scale = 0.86f - (0.86f - 0.70f) * t
                                a = 0.62f * (1f - t)
                            }
                            transformOrigin = TransformOrigin.Center
                            scaleX = scale
                            scaleY = scale
                            alpha = a
                        }
                        .clip(CircleShape)
                        .clickable { onSelectAccount(prev.id) }
                        .padding(2.dp)
                ) {
                    MuseAvatarWithQuotaRing(
                        account = prev,
                        size = 24.dp,
                        dotBorderColor = colors.chromeBg
                    )
                }
            } else if (accounts.size == 2) {
                // Keep active pill visually balanced when only 2 accounts exist
                Spacer(modifier = Modifier.width(20.dp))
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = activePillBg,
                border = BorderStroke(0.75.dp, activePillBorder),
                modifier = Modifier
                    .graphicsLayer {
                        val t = abs((dragPx / stepPx).coerceIn(-1f, 1f))
                        val scale = 1.0f - (1.0f - 0.90f) * t
                        transformOrigin = TransformOrigin.Center
                        scaleX = scale
                        scaleY = scale
                        alpha = 1.0f - (1.0f - 0.56f) * t
                    }
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onOpenSwitcher)
            ) {
                Row(
                    modifier = Modifier.padding(start = 5.dp, end = 11.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    MuseAvatarWithQuotaRing(
                        account = active,
                        size = 28.dp,
                        dotBorderColor = colors.panelSubtle
                    )
                    Text(
                        text = active.alias,
                        color = colors.textMain,
                        fontSize = 13.5.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = activeLabelMaxWidth)
                    )
                }
            }

            if (next != null) {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            val p = (dragPx / stepPx).coerceIn(-1f, 1f)
                            val scale: Float
                            val a: Float
                            if (p <= 0f) {
                                val t = -p
                                scale = 0.86f + (1.0f - 0.86f) * t
                                a = 0.62f + (1.0f - 0.62f) * t
                            } else {
                                scale = 0.86f - (0.86f - 0.70f) * p
                                a = 0.62f * (1f - p)
                            }
                            transformOrigin = TransformOrigin.Center
                            scaleX = scale
                            scaleY = scale
                            alpha = a
                        }
                        .clip(CircleShape)
                        .clickable { onSelectAccount(next.id) }
                        .padding(2.dp)
                ) {
                    MuseAvatarWithQuotaRing(
                        account = next,
                        size = 24.dp,
                        dotBorderColor = colors.chromeBg
                    )
                }
            }
        }

        if (prev != null || (accounts.size >= 2 && dragPx != 0f)) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(sideFadeWidth)
                    .background(leftFadeBrush)
            )
        }

        if (next != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(sideFadeWidth)
                    .background(rightFadeBrush)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickPromptCapsule(
    prompt: QuickPromptRecord,
    onTap: () -> Unit,
    onLongPress: () -> Unit
) {
    val colors = LocalMuseColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val holdProgress = remember { Animatable(0f) }

    LaunchedEffect(isPressed) {
        if (isPressed) {
            holdProgress.snapTo(0f)
            holdProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 500, easing = LinearEasing)
            )
        } else {
            holdProgress.snapTo(0f)
        }
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = colors.panelBg,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onTap,
                onLongClick = onLongPress
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (holdProgress.value > 0f) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .align(Alignment.CenterStart)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(holdProgress.value.coerceIn(0f, 1f))
                            .background(colors.primarySoft.copy(alpha = 0.9f))
                    )
                }
            }
            Text(
                text = prompt.label,
                color = colors.textMain,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ControlCenterSheet(
    state: MuseUiState,
    actions: MuseActions,
    onCopyText: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalMuseColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val activeAccount = state.activeAccount
    val currentUrl = state.browserMeta.url.ifBlank { actions.getActiveMuseUrl() }
    val pageError = state.browserMeta.errorMessage
        ?: state.activeAccountId?.let { state.accountErrors[it] }

    val (statusLabel, statusTextColor, statusBgColor) = when {
        !pageError.isNullOrBlank() -> Triple("加载受阻", colors.danger, colors.dangerSoft)
        activeAccount?.authState == AuthState.LOGGED_OUT -> Triple("需登录", colors.warn, colors.warnSoft)
        state.browserMeta.isLoading -> Triple("加载中", colors.primary, colors.primarySoft)
        else -> Triple("已就绪", colors.online, colors.onlineSoft)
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "控制中心",
                color = colors.textMain,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            // ① Page Row: Current URL + Status Badge + 5 Quick Navigation Buttons
            MuseCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = currentUrl,
                        color = colors.textSub,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    MuseBadge(
                        text = statusLabel,
                        textColor = statusTextColor,
                        bgColor = statusBgColor
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ControlNavCell(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        label = "后退",
                        enabled = state.browserMeta.canGoBack,
                        onClick = {
                            onDismiss()
                            actions.navigateActiveMuse("back")
                        },
                        modifier = Modifier.weight(1f)
                    )
                    ControlNavCell(
                        icon = Icons.AutoMirrored.Rounded.ArrowForward,
                        label = "前进",
                        enabled = state.browserMeta.canGoForward,
                        onClick = {
                            onDismiss()
                            actions.navigateActiveMuse("forward")
                        },
                        modifier = Modifier.weight(1f)
                    )
                    ControlNavCell(
                        icon = Icons.Rounded.Refresh,
                        label = "刷新",
                        enabled = true,
                        onClick = {
                            onDismiss()
                            actions.reloadActiveMuse()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    ControlNavCell(
                        icon = Icons.Rounded.Home,
                        label = "首页",
                        enabled = true,
                        onClick = {
                            onDismiss()
                            actions.navigateActiveMuse("home")
                        },
                        modifier = Modifier.weight(1f)
                    )
                    ControlNavCell(
                        icon = Icons.Rounded.Layers,
                        label = "Spaces",
                        enabled = true,
                        onClick = {
                            onDismiss()
                            actions.navigateActiveMuse("spaces")
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // ② Entry Grid: Skills & Plugins / Sync & Settings
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ControlEntryCard(
                    icon = Icons.Rounded.Extension,
                    title = "技能与插件",
                    subtitle = "Skill / CSS / Agent",
                    showBadgeDot = false,
                    onClick = {
                        onDismiss()
                        actions.selectTab(MainTab.SKILLS)
                    },
                    modifier = Modifier.weight(1f)
                )
                ControlEntryCard(
                    icon = Icons.Rounded.Tune,
                    title = "同步与设置",
                    subtitle = "云同步 / 外观 / 备份",
                    showBadgeDot = state.updateCheckResult?.hasUpdate == true,
                    onClick = {
                        onDismiss()
                        actions.selectTab(MainTab.SYNC_SETTINGS)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            // ③ Action List
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.cardBg,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ControlActionRow(
                        icon = Icons.Rounded.Sync,
                        title = "同步当前号额度",
                        trailingText = activeAccount?.remainingQuotaPercent()?.let { "$it%" } ?: "—",
                        onClick = {
                            onDismiss()
                            actions.refreshAccountQuota(activeAccount?.id)
                        }
                    )
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = colors.border.copy(alpha = 0.7f),
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                    ControlActionRow(
                        icon = Icons.Rounded.Download,
                        title = "导出对话 Markdown",
                        onClick = {
                            onDismiss()
                            actions.exportActiveConversation { md, count ->
                                if (md.isNullOrBlank()) {
                                    actions.showNotice("当前页面暂无可导出的对话")
                                } else {
                                    onCopyText(md)
                                    actions.showNotice("已复制 $count 条对话 Markdown")
                                }
                            }
                        }
                    )
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = colors.border.copy(alpha = 0.7f),
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                    ControlActionRow(
                        icon = Icons.Rounded.ContentCopy,
                        title = "复制当前链接",
                        onClick = {
                            onDismiss()
                            val url = actions.getActiveMuseUrl().ifBlank { state.browserMeta.url }
                            onCopyText(url)
                            actions.showNotice("已复制链接")
                        }
                    )
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = colors.border.copy(alpha = 0.7f),
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                actions.updateSettings { it.copy(desktopUserAgent = !it.desktopUserAgent) }
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DesktopWindows,
                            contentDescription = null,
                            tint = colors.textSub,
                            modifier = Modifier.size(19.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "桌面版 UA",
                                color = colors.textMain,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (state.settings.desktopUserAgent) "当前：桌面浏览器标识" else "当前：移动浏览器标识",
                                color = colors.textMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        Switch(
                            checked = state.settings.desktopUserAgent,
                            onCheckedChange = { enabled ->
                                actions.updateSettings { it.copy(desktopUserAgent = enabled) }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlNavCell(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (enabled) colors.panelSubtle else colors.panelSubtle.copy(alpha = 0.45f),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabled) colors.textMain else colors.textMuted.copy(alpha = 0.4f),
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                color = if (enabled) colors.textSub else colors.textMuted.copy(alpha = 0.45f),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ControlEntryCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    showBadgeDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBg,
        border = BorderStroke(1.dp, colors.border),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.primarySoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = colors.textMain,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        color = colors.textMuted,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (showBadgeDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 8.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(colors.danger)
                )
            }
        }
    }
}

@Composable
private fun ControlActionRow(
    icon: ImageVector,
    title: String,
    trailingText: String? = null,
    onClick: () -> Unit
) {
    val colors = LocalMuseColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.textSub,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = title,
            color = colors.textMain,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                color = colors.textMuted,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@Composable
private fun CompactNavIcon(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val colors = LocalMuseColors.current
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(38.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) colors.textSub else colors.textMuted.copy(alpha = 0.45f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun QuickPromptsManagerDialog(
    prompts: List<QuickPromptRecord>,
    actions: MuseActions,
    onDismiss: () -> Unit
) {
    val colors = LocalMuseColors.current
    var editingId by remember { mutableStateOf<String?>(null) }
    var label by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var showForm by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panelBg,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("快捷 Prompt 胶囊", color = colors.textMain, style = MaterialTheme.typography.titleMedium)
                TextButton(
                    onClick = {
                        editingId = null
                        label = ""
                        content = ""
                        showForm = true
                    }
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("新增")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "单击胶囊填入输入框，长按直接发送。",
                    color = colors.textMuted,
                    style = MaterialTheme.typography.bodySmall
                )

                if (showForm) {
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("胶囊标题") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("Prompt 内容") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showForm = false }) {
                            Text("取消", color = colors.textSub)
                        }
                        Button(
                            enabled = label.isNotBlank() && content.isNotBlank(),
                            onClick = {
                                actions.upsertQuickPrompt(editingId, label.trim(), content.trim())
                                showForm = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = Color.White)
                        ) {
                            Text("保存")
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(prompts, key = { it.id }) { item ->
                        MuseCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.label,
                                        color = colors.textMain,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = item.content,
                                        color = colors.textMuted,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        editingId = item.id
                                        label = item.label
                                        content = item.content
                                        showForm = true
                                    },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "编辑", tint = colors.textSub, modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { actions.deleteQuickPrompt(item.id) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = colors.danger, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("完成", color = colors.primary)
            }
        }
    )
}
