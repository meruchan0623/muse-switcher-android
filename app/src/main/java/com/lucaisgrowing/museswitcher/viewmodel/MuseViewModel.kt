package com.lucaisgrowing.museswitcher.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.webkit.ValueCallback
import android.widget.FrameLayout
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lucaisgrowing.museswitcher.BuildConfig
import com.lucaisgrowing.museswitcher.browser.BrowserPoolListener
import com.lucaisgrowing.museswitcher.browser.IdentityProbeResult
import com.lucaisgrowing.museswitcher.browser.MuseNotificationHelper
import com.lucaisgrowing.museswitcher.browser.MuseScripts
import com.lucaisgrowing.museswitcher.browser.PartitionedBrowserPool
import com.lucaisgrowing.museswitcher.browser.PluginSyncPayload
import com.lucaisgrowing.museswitcher.crypto.CookieAndCrypto
import com.lucaisgrowing.museswitcher.data.StoreRepository
import com.lucaisgrowing.museswitcher.engine.EligibleMember
import com.lucaisgrowing.museswitcher.engine.GroupEngine
import com.lucaisgrowing.museswitcher.model.*
import com.lucaisgrowing.museswitcher.network.ExternalTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.util.UUID

@Serializable
private data class ExportConversationPayload(
    val ok: Boolean = false,
    val title: String = "Muse Conversation",
    val url: String = "",
    val messages: List<ExportedMessageItem> = emptyList(),
    val error: String = ""
)

@Serializable
private data class ExportedMessageItem(
    val role: String = "assistant",
    val content: String = ""
)

@Serializable
private data class GroupJsSendResult(
    val ok: Boolean = false,
    val status: String = "",
    val error: String = ""
)

@Serializable
private data class GroupJsPollResult(
    val state: String = "streaming",
    val text: String = "",
    val error: String = ""
)

@Serializable
private data class InjectComposerResult(
    val ok: Boolean = false,
    val error: String = ""
)

class MuseViewModel(application: Application) : AndroidViewModel(application), MuseActions {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    private val repository = StoreRepository(application)
    private val notificationHelper = MuseNotificationHelper(application)

    private var store: MuseStoreFile = repository.load()
    private val cooldownUntilMs = mutableMapOf<String, Long>()
    private val groupContextSynced = mutableMapOf<String, String>()
    private val accountErrors = mutableMapOf<String, String>()
    private val accountBotStates = mutableMapOf<String, BotStatus>()
    private val syncingAccountIds = mutableSetOf<String>()
    private var warmAccountIds: List<String> = emptyList()
    private var browserMeta: BrowserPageMeta = BrowserPageMeta()

    private val _uiState = MutableStateFlow(MuseUiState())
    val uiState: StateFlow<MuseUiState> = _uiState.asStateFlow()

    private val poolListener = object : BrowserPoolListener {
        override fun onMetaChanged(accountId: String, meta: BrowserPageMeta) {
            if (store.lastActiveAccountId == accountId) {
                browserMeta = meta
                emitState()
            }
        }

        override fun onWarmPoolChanged(warmIds: List<String>) {
            warmAccountIds = warmIds
            emitState()
        }

        override fun onIdentityProbed(accountId: String, probe: IdentityProbeResult) {
            handleIdentityProbe(accountId, probe)
        }

        override fun onLightBotStatusProbed(accountId: String, status: BotStatus) {
            val prev = accountBotStates[accountId]
            if (prev != status) {
                accountBotStates[accountId] = status
                val acc = store.accounts.firstOrNull { it.id == accountId }
                if (acc != null) {
                    notificationHelper.notifyBotTransition(
                        accountId = accountId,
                        accountAlias = acc.alias,
                        prevStatus = prev,
                        nextStatus = status,
                        enabled = store.settings.desktopNotifications
                    )
                }
                emitState()
            }
        }

        override fun onPageEvent(accountId: String, eventType: String, payloadJson: String) {
            when (eventType) {
                "quota_updated" -> {
                    val detail = runCatching { json.decodeFromString<QuotaDetail>(payloadJson) }.getOrNull() ?: return
                    val rem = detail.planUsedPercent?.let { (100 - it).coerceIn(0, 100) }
                    updateAccountRecord(accountId) { acc ->
                        acc.copy(
                            quotaDetail = detail,
                            quotaText = detail.planValue.ifBlank { detail.planLabel },
                            quotaPercent = rem ?: acc.quotaPercent,
                            lastSyncedAtMs = System.currentTimeMillis(),
                            authState = AuthState.AUTH_SAFE(acc.authState)
                        )
                    }
                    persistAndEmit()
                }
                "auth_invalid" -> {
                    val acc = store.accounts.firstOrNull { it.id == accountId } ?: return
                    if (acc.authState != AuthState.LOGGED_OUT) {
                        updateAccountRecord(accountId) { it.copy(authState = AuthState.LOGGED_OUT) }
                        notificationHelper.notifySessionExpired(
                            accountId = accountId,
                            accountAlias = acc.alias,
                            enabled = store.settings.desktopNotifications
                        )
                        persistAndEmit()
                    }
                }
            }
        }

        override fun onCookiesSnapshotNeeded(accountId: String, cookies: List<CookieSpec>) {
            if (cookies.isNotEmpty()) {
                val nextVault = store.cookieVault.toMutableMap()
                nextVault[accountId] = cookies
                store = store.copy(cookieVault = nextVault)
                repository.save(store)
            }
        }

        override fun getAccountRecord(accountId: String): MuseAccountRecord? =
            store.accounts.firstOrNull { it.id == accountId }

        override fun getCookiesForAccount(accountId: String): List<CookieSpec> =
            store.cookieVault[accountId].orEmpty()

        override fun getSettings(): AppSettings = store.settings

        override fun getPluginSyncPayload(): PluginSyncPayload {
            val autoPl = store.plugins.firstOrNull { it.id == "builtin-auto-approve" }
            val autoEnabled = store.settings.autoApprove || (autoPl?.enabled == true)
            val cooldownMs = autoPl?.config?.get("cooldownMs")?.jsonPrimitive?.intOrNull ?: 4000
            val extraDanger = autoPl?.config?.get("extraDangerKeywords")?.jsonPrimitive?.content ?: ""

            val slashPl = store.plugins.firstOrNull { it.id == "builtin-quick-skill-palette" }
            val slashEnabled = slashPl?.enabled ?: true
            val slashItems = mutableListOf<PluginSlashCommand>()
            if (slashEnabled) {
                store.skills.filter { it.enabled && it.scope != SkillScope.GROUP_CHAT }.forEach { sk ->
                    slashItems.add(
                        PluginSlashCommand(
                            command = sk.slug,
                            title = sk.name,
                            description = sk.description,
                            template = sk.content
                        )
                    )
                }
                store.plugins.filter { it.enabled }.forEach { pl ->
                    slashItems.addAll(pl.slashCommands)
                }
            }

            val cssBlocks = store.plugins
                .filter { it.enabled && !it.customCss.isNullOrBlank() }
                .mapNotNull { it.customCss }
                .joinToString("\n")

            return PluginSyncPayload(
                autoApprove = autoEnabled,
                cooldownMs = cooldownMs,
                extraDanger = extraDanger,
                slashEnabled = slashEnabled,
                slashItems = slashItems,
                customCss = cssBlocks
            )
        }
    }

    private fun AuthState.Companion.AUTH_SAFE(current: AuthState): AuthState =
        if (current == AuthState.UNKNOWN) AuthState.AUTHENTICATED else current

    private val browserPool = PartitionedBrowserPool(
        context = application,
        scope = viewModelScope,
        listener = poolListener
    )

    init {
        browserPool.startPolling()
        val initialAccId = store.lastActiveAccountId
            ?.takeIf { id -> store.accounts.any { it.id == id } }
            ?: store.accounts.firstOrNull()?.id
        if (initialAccId != null) {
            selectAccount(initialAccId)
        } else {
            emitState()
        }
        if (store.settings.autoCheckUpdates) {
            viewModelScope.launch {
                runCatching { ExternalTransport.fetchLatestGithubRelease(BuildConfig.VERSION_NAME) }
                    .onSuccess { res ->
                        if (res.hasUpdate) {
                            _uiState.value = _uiState.value.copy(updateCheckResult = res)
                        }
                    }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        browserPool.destroy()
    }

    private fun buildUiState(): MuseUiState {
        val ovJson = if (store.siteAdapterOverrides.isEmpty()) {
            ""
        } else {
            runCatching { json.encodeToString(store.siteAdapterOverrides) }.getOrDefault("")
        }
        val currentState = _uiStateOrNull()
        return MuseUiState(
            appVersion = BuildConfig.VERSION_NAME,
            currentTab = currentState?.currentTab ?: MainTab.WORKSPACE,
            accounts = store.accounts,
            activeAccountId = store.lastActiveAccountId,
            warmAccountIds = warmAccountIds,
            accountErrors = accountErrors.toMap(),
            accountBotStates = accountBotStates.toMap(),
            syncingAccountIds = syncingAccountIds.toSet(),
            groupChats = store.groupChats,
            activeGroupId = store.activeGroupId ?: store.groupChats.firstOrNull()?.id,
            externalAgents = store.externalAgents,
            skills = store.skills,
            plugins = store.plugins,
            quickPrompts = store.quickPrompts,
            siteAdapters = StoreRepository.mergeSiteAdapters(store.siteAdapterOverrides),
            siteAdapterOverrideJson = ovJson,
            hasSiteAdapterOverrides = store.siteAdapterOverrides.isNotEmpty(),
            settings = store.settings,
            isolationMode = browserPool.isolationMode,
            browserMeta = browserMeta,
            showQuickPromptsBar = currentState?.showQuickPromptsBar ?: false,
            noticeMessage = currentState?.noticeMessage,
            updateCheckResult = currentState?.updateCheckResult,
            isBusy = currentState?.isBusy ?: false
        )
    }

    private fun _uiStateOrNull(): MuseUiState? = runCatching { _uiState.value }.getOrNull()

    private fun emitState() {
        _uiState.value = buildUiState()
    }

    private fun persistAndEmit() {
        repository.save(store)
        emitState()
    }

    private fun updateAccountRecord(accountId: String, transform: (MuseAccountRecord) -> MuseAccountRecord) {
        val next = store.accounts.map { if (it.id == accountId) transform(it) else it }
        store = store.copy(accounts = next)
    }

    private fun handleIdentityProbe(accountId: String, probe: IdentityProbeResult) {
        val acc = store.accounts.firstOrNull { it.id == accountId } ?: return
        var dirty = false

        if (probe.pageError.isNotBlank()) {
            if (accountErrors[accountId] != probe.pageError) {
                accountErrors[accountId] = probe.pageError
                dirty = true
            }
        } else if (accountErrors.remove(accountId) != null) {
            dirty = true
        }

        val nextBot = when (probe.botStatus) {
            "needs_auth" -> BotStatus.NEEDS_AUTH
            "working" -> BotStatus.WORKING
            else -> BotStatus.IDLE
        }
        val prevBot = accountBotStates[accountId]
        if (prevBot != nextBot) {
            accountBotStates[accountId] = nextBot
            notificationHelper.notifyBotTransition(
                accountId = accountId,
                accountAlias = acc.alias,
                prevStatus = prevBot,
                nextStatus = nextBot,
                enabled = store.settings.desktopNotifications
            )
            dirty = true
        }

        var updatedAcc = acc
        if (probe.loggedOut) {
            if (acc.authState != AuthState.LOGGED_OUT) {
                updatedAcc = updatedAcc.copy(authState = AuthState.LOGGED_OUT)
                if (acc.authState == AuthState.AUTHENTICATED) {
                    notificationHelper.notifySessionExpired(
                        accountId = accountId,
                        accountAlias = acc.alias,
                        enabled = store.settings.desktopNotifications
                    )
                }
            }
        } else if (probe.auth) {
            val cleanEmail = probe.email.trim().takeIf { it.contains("@") }
                ?: probe.typed.trim().takeIf { it.contains("@") }
            val cleanName = probe.displayName.trim().takeIf { it.isNotEmpty() }
            val cleanAvatar = probe.avatar.trim().takeIf { it.isNotEmpty() }
            val nextAlias = if (acc.autoAlias) {
                cleanName ?: cleanEmail?.substringBefore("@") ?: acc.alias
            } else {
                acc.alias
            }
            updatedAcc = updatedAcc.copy(
                authState = AuthState.AUTHENTICATED,
                email = cleanEmail ?: acc.email,
                displayName = cleanName ?: acc.displayName,
                avatarUrl = cleanAvatar ?: acc.avatarUrl,
                alias = nextAlias,
                quotaText = probe.quotaText.takeIf { it.isNotBlank() } ?: acc.quotaText,
                quotaPercent = probe.quotaPct ?: acc.quotaPercent,
                quotaDetail = probe.quotaDetail ?: acc.quotaDetail,
                lastSyncedAtMs = System.currentTimeMillis()
            )
        }

        if (updatedAcc != acc) {
            updateAccountRecord(accountId) { updatedAcc }
            persistAndEmit()
        } else if (dirty) {
            emitState()
        }
    }

    // MARK: - Navigation & Notice

    override fun selectTab(tab: MainTab) {
        _uiState.value = _uiState.value.copy(currentTab = tab)
    }

    override fun clearNotice() {
        _uiState.value = _uiState.value.copy(noticeMessage = null)
    }

    override fun showNotice(message: String) {
        _uiState.value = _uiState.value.copy(noticeMessage = message)
    }

    // MARK: - Browser Container & Accounts

    override fun attachBrowserContainer(container: FrameLayout) {
        browserPool.attachContainer(container)
    }

    override fun detachBrowserContainer(container: FrameLayout) {
        browserPool.detachContainer(container)
    }

    override fun setFileChooserHandler(handler: ((ValueCallback<Array<Uri>>?) -> Unit)?) {
        browserPool.setFileChooserHandler(handler)
    }

    fun syncSystemColorScheme(isDark: Boolean) {
        browserPool.applySystemColorScheme(isDark)
    }

    override fun selectAccount(accountId: String) {
        if (store.accounts.none { it.id == accountId }) return
        store = store.copy(lastActiveAccountId = accountId)
        persistAndEmit()
        viewModelScope.launch {
            val meta = browserPool.selectAccount(accountId)
            browserMeta = meta
            emitState()
        }
    }

    override fun createAccount(
        alias: String,
        note: String,
        proxyUrl: String?,
        timezone: String?,
        cookieText: String?,
        tags: List<String>,
        pinned: Boolean
    ) {
        viewModelScope.launch {
            runCatching {
                val id = UUID.randomUUID().toString().lowercase()
                val normalizedProxy = ExternalTransport.normalizeAccountProxy(proxyUrl)
                val cookies = if (!cookieText.isNullOrBlank()) {
                    CookieAndCrypto.parseCookieInput(cookieText)
                } else {
                    emptyList()
                }
                val expiry = if (cookies.isNotEmpty()) CookieAndCrypto.summarizeCookieExpiry(cookies) else null
                val emailHint = if (cookies.isNotEmpty()) CookieAndCrypto.extractEmailHintFromCookies(cookies) else null
                val cleanAlias = alias.trim().ifEmpty { emailHint?.substringBefore("@") ?: "Muse 账号 ${store.accounts.size + 1}" }

                val record = MuseAccountRecord(
                    id = id,
                    alias = cleanAlias,
                    email = emailHint,
                    note = note.trim(),
                    autoAlias = alias.trim().isEmpty(),
                    proxyUrl = normalizedProxy,
                    timezone = timezone?.trim()?.takeIf { it.isNotEmpty() },
                    authState = if (cookies.isNotEmpty()) AuthState.AUTHENTICATED else AuthState.UNKNOWN,
                    cookieExpiresAtMs = expiry?.expiresAtMs,
                    cookieSessionOnly = expiry?.sessionOnly ?: false,
                    pinned = pinned,
                    tags = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                )
                val nextVault = store.cookieVault.toMutableMap()
                if (cookies.isNotEmpty()) {
                    nextVault[id] = cookies
                    browserPool.writeCookies(id, cookies)
                }
                store = store.copy(
                    accounts = store.accounts + record,
                    lastActiveAccountId = id,
                    cookieVault = nextVault
                )
                persistAndEmit()
                selectAccount(id)
                showNotice("已创建账号「$cleanAlias」")
            }.onFailure { err ->
                showNotice(err.message ?: "创建账号失败")
            }
        }
    }

    override fun updateAccount(
        accountId: String,
        alias: String,
        note: String,
        proxyUrl: String?,
        timezone: String?,
        cookieText: String?,
        tags: List<String>,
        pinned: Boolean
    ) {
        viewModelScope.launch {
            runCatching {
                val existing = store.accounts.firstOrNull { it.id == accountId } ?: error("未找到账号")
                val normalizedProxy = ExternalTransport.normalizeAccountProxy(proxyUrl)
                val cookies = if (!cookieText.isNullOrBlank()) {
                    CookieAndCrypto.parseCookieInput(cookieText)
                } else {
                    null
                }
                val expiry = cookies?.let { CookieAndCrypto.summarizeCookieExpiry(it) }
                val cleanAlias = alias.trim().ifEmpty { existing.alias }
                val updated = existing.copy(
                    alias = cleanAlias,
                    autoAlias = if (alias.trim().isNotEmpty() && alias.trim() != existing.alias) false else existing.autoAlias,
                    note = note.trim(),
                    proxyUrl = normalizedProxy,
                    timezone = timezone?.trim()?.takeIf { it.isNotEmpty() },
                    cookieExpiresAtMs = expiry?.expiresAtMs ?: existing.cookieExpiresAtMs,
                    cookieSessionOnly = expiry?.sessionOnly ?: existing.cookieSessionOnly,
                    pinned = pinned,
                    tags = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                )
                val nextVault = store.cookieVault.toMutableMap()
                if (cookies != null && cookies.isNotEmpty()) {
                    nextVault[accountId] = cookies
                    browserPool.writeCookies(accountId, cookies)
                }
                updateAccountRecord(accountId) { updated }
                store = store.copy(cookieVault = nextVault)
                persistAndEmit()
                browserPool.applySettingsToAll()
                if (cookies != null && cookies.isNotEmpty()) {
                    browserPool.reload(accountId)
                }
                showNotice("已更新账号「$cleanAlias」")
            }.onFailure { err ->
                showNotice(err.message ?: "更新账号失败")
            }
        }
    }

    override fun deleteAccount(accountId: String) {
        val acc = store.accounts.firstOrNull { it.id == accountId } ?: return
        browserPool.removeAccountFromPool(accountId)
        val remaining = store.accounts.filterNot { it.id == accountId }
        val nextActive = if (store.lastActiveAccountId == accountId) remaining.firstOrNull()?.id else store.lastActiveAccountId
        val nextVault = store.cookieVault.toMutableMap().apply { remove(accountId) }
        val nextGroups = store.groupChats.map { g ->
            g.copy(members = g.members.filterNot { it.kind == MemberKind.MUSE && it.id == accountId })
        }
        store = store.copy(
            accounts = remaining,
            lastActiveAccountId = nextActive,
            cookieVault = nextVault,
            groupChats = nextGroups
        )
        accountErrors.remove(accountId)
        accountBotStates.remove(accountId)
        persistAndEmit()
        if (nextActive != null && nextActive != store.lastActiveAccountId) {
            selectAccount(nextActive)
        } else if (nextActive != null) {
            viewModelScope.launch {
                browserMeta = browserPool.selectAccount(nextActive)
                emitState()
            }
        }
        showNotice("已删除账号「${acc.alias}」")
    }

    override fun togglePinAccount(accountId: String) {
        val target = store.accounts.firstOrNull { it.id == accountId } ?: return
        val nextPinned = !target.pinned
        val updated = store.accounts.map { if (it.id == accountId) it.copy(pinned = nextPinned) else it }
        val arranged = if (nextPinned) {
            val pinnedItem = updated.first { it.id == accountId }
            listOf(pinnedItem) + updated.filterNot { it.id == accountId }
        } else {
            updated
        }
        store = store.copy(accounts = arranged)
        persistAndEmit()
    }

    override fun reorderAccounts(orderedIds: List<String>) {
        val reordered = StoreRepository.reorderAccountsByIds(store.accounts, orderedIds)
        if (reordered.map { it.id } == store.accounts.map { it.id }) return
        store = store.copy(accounts = reordered)
        persistAndEmit()
    }

    override fun clearAccountSession(accountId: String) {
        viewModelScope.launch {
            browserPool.clearAccountSession(accountId)
            val nextVault = store.cookieVault.toMutableMap().apply { remove(accountId) }
            updateAccountRecord(accountId) {
                it.copy(
                    authState = AuthState.LOGGED_OUT,
                    quotaText = null,
                    quotaPercent = null,
                    quotaDetail = null,
                    cookieExpiresAtMs = null
                )
            }
            store = store.copy(cookieVault = nextVault)
            persistAndEmit()
            showNotice("已清理该账号会话，请重新登录")
        }
    }

    override fun refreshAccountQuota(accountId: String?) {
        val targetId = accountId ?: store.lastActiveAccountId ?: return
        viewModelScope.launch {
            syncingAccountIds.add(targetId)
            emitState()
            try {
                browserPool.ensureWarmAccount(targetId, foreground = targetId == store.lastActiveAccountId)
                browserPool.evaluateJs(
                    targetId,
                    "window.__museRefreshBackendQuota && window.__museRefreshBackendQuota(true); window.__museVerifySession && window.__museVerifySession(true);"
                )
                delay(1500)
                val raw = browserPool.evaluateJs(targetId, MuseScripts.identityProbeJs)
                if (!raw.isNullOrBlank()) {
                    runCatching { json.decodeFromString<IdentityProbeResult>(raw) }
                        .onSuccess { handleIdentityProbe(targetId, it) }
                }
            } finally {
                syncingAccountIds.remove(targetId)
                emitState()
            }
        }
    }

    override fun exportAccountCookies(accountId: String, format: String, onResult: (String, Int) -> Unit) {
        viewModelScope.launch {
            val cookies = browserPool.readCookies(accountId).ifEmpty { store.cookieVault[accountId].orEmpty() }
            val text = CookieAndCrypto.exportCookies(cookies, format)
            onResult(text, cookies.size)
        }
    }

    override fun testProxy(proxyUrl: String, onResult: (ProxyTestResult) -> Unit) {
        viewModelScope.launch {
            val res = ExternalTransport.testAccountProxy(proxyUrl)
            onResult(res)
        }
    }

    // MARK: - Active Browser Actions

    override fun reloadActiveMuse() {
        val activeId = store.lastActiveAccountId ?: return
        browserPool.reload(activeId)
    }

    override fun navigateActiveMuse(action: String) {
        val activeId = store.lastActiveAccountId ?: return
        browserPool.navigate(activeId, action)
    }

    override fun getActiveMuseUrl(): String {
        val activeId = store.lastActiveAccountId ?: return PartitionedBrowserPool.HOME_URL
        return browserPool.getAccountUrl(activeId)
    }

    override fun switchToBestQuotaAccount() {
        val activeId = store.lastActiveAccountId
        val candidates = store.accounts.filter { it.id != activeId }
        val best = GroupEngine.selectBestQuotaAccount(
            accounts = candidates,
            activeAccountId = null,
            cooldownUntilMs = cooldownUntilMs,
            preferStickyActive = false
        )
        if (best == null) {
            showNotice("暂无其他可用的已登录账号")
            return
        }
        selectAccount(best.id)
        showNotice("已切换至额度最充裕的「${best.alias}」")
    }

    override fun continueConversationOnBestAccount() {
        val curId = store.lastActiveAccountId
        if (curId == null) {
            showNotice("请先打开正在聊天的 Muse 账号")
            return
        }
        val candidates = store.accounts.filter { it.id != curId }
        val best = GroupEngine.selectBestQuotaAccount(
            accounts = candidates,
            activeAccountId = null,
            cooldownUntilMs = cooldownUntilMs,
            preferStickyActive = false
        )
        if (best == null) {
            showNotice("暂无其他可用的已登录账号可接力续聊")
            return
        }
        continueConversationOnAccount(best.id)
    }

    override fun continueConversationOnAccount(targetAccountId: String) {
        val curId = store.lastActiveAccountId
        if (curId == null) {
            showNotice("请先打开正在聊天的 Muse 账号")
            return
        }
        if (targetAccountId == curId) {
            showNotice("请选择其他目标账号以接力续聊")
            return
        }
        val target = store.accounts.firstOrNull { it.id == targetAccountId }
        if (target == null) {
            showNotice("未找到目标账号")
            return
        }
        viewModelScope.launch {
            val raw = browserPool.evaluateJs(curId, MuseScripts.exportConversationJs)
            val payload = raw?.let { runCatching { json.decodeFromString<ExportConversationPayload>(it) }.getOrNull() }
            val msgs = payload?.messages.orEmpty().filter { it.content.isNotBlank() }
            if (msgs.isEmpty()) {
                showNotice("当前页面未提取到对话记录，请先在对话页使用续聊")
                return@launch
            }
            val recent = msgs.takeLast(8)
            val chunks = recent.map { m ->
                "[${m.role.uppercase()}]: ${m.content.trim().take(900)}"
            }
            val joined = chunks.joinToString("\n\n").take(3600)
            val handoff = """
                以下是我在上一个会话中正在进行的上下文，请直接承接并继续协助（无需重复总结背景）：

                $joined

                ---
                请确认已了解以上背景，接下来我继续提问：
            """.trimIndent()

            val clipboard = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Muse Handoff", handoff))

            selectAccount(targetAccountId)
            repeat(24) {
                if (browserPool.isAccountReady(targetAccountId)) return@repeat
                delay(250)
            }
            delay(450)
            val injectRaw = browserPool.evaluateJs(
                targetAccountId,
                MuseScripts.buildInjectComposerJs(handoff, autoSubmit = false)
            )
            val injectRes = injectRaw?.let { runCatching { json.decodeFromString<InjectComposerResult>(it) }.getOrNull() }
            if (injectRes?.ok == true) {
                showNotice("已切至「${target.alias}」并将最近对话上下文填入输入框（同时已备份到剪贴板）")
            } else {
                val hint = injectRes?.error?.ifBlank { "可手动粘贴" } ?: "可手动粘贴"
                showNotice("已切至「${target.alias}」并将上下文备份到剪贴板（$hint）")
            }
        }
    }

    override fun injectTextToActiveMuse(text: String, autoSubmit: Boolean) {
        val activeId = store.lastActiveAccountId ?: return
        viewModelScope.launch {
            val raw = browserPool.evaluateJs(activeId, MuseScripts.buildInjectComposerJs(text, autoSubmit))
            val res = raw?.let { runCatching { json.decodeFromString<InjectComposerResult>(it) }.getOrNull() }
            if (res?.ok != true) {
                showNotice(res?.error?.ifBlank { "注入失败" } ?: "未在当前页面找到 Muse 输入框")
            } else {
                selectTab(MainTab.WORKSPACE)
            }
        }
    }

    override fun exportActiveConversation(onResult: (String?, Int) -> Unit) {
        val activeId = store.lastActiveAccountId
        if (activeId == null) {
            onResult(null, 0)
            return
        }
        viewModelScope.launch {
            val raw = browserPool.evaluateJs(activeId, MuseScripts.exportConversationJs)
            val payload = raw?.let { runCatching { json.decodeFromString<ExportConversationPayload>(it) }.getOrNull() }
            if (payload == null || !payload.ok || payload.messages.isEmpty()) {
                onResult(null, 0)
                return@launch
            }
            val md = buildString {
                appendLine("# ${payload.title}")
                if (payload.url.isNotBlank()) appendLine("> 来源：${payload.url}")
                appendLine()
                for (m in payload.messages) {
                    val label = when (m.role.lowercase()) {
                        "user" -> "## 用户"
                        "assistant" -> "## Muse"
                        else -> "## 内容"
                    }
                    appendLine(label)
                    appendLine(m.content)
                    appendLine()
                }
            }
            onResult(md, payload.messages.size)
        }
    }

    // MARK: - Quick Prompts

    override fun toggleQuickPromptsBar() {
        _uiState.value = _uiState.value.copy(showQuickPromptsBar = !_uiState.value.showQuickPromptsBar)
    }

    override fun upsertQuickPrompt(id: String?, label: String, content: String) {
        val cleanLabel = label.trim().take(20)
        val cleanContent = content.trim().take(2000)
        if (cleanLabel.isEmpty() || cleanContent.isEmpty()) {
            showNotice("指令名称与内容不能为空")
            return
        }
        val next = if (!id.isNullOrBlank() && store.quickPrompts.any { it.id == id }) {
            store.quickPrompts.map { if (it.id == id) it.copy(label = cleanLabel, content = cleanContent) else it }
        } else {
            store.quickPrompts + QuickPromptRecord(id = UUID.randomUUID().toString().lowercase(), label = cleanLabel, content = cleanContent)
        }
        store = store.copy(quickPrompts = next)
        persistAndEmit()
    }

    override fun deleteQuickPrompt(id: String) {
        store = store.copy(quickPrompts = store.quickPrompts.filterNot { it.id == id })
        persistAndEmit()
    }

    // MARK: - Group Chat

    override fun selectGroupChat(groupId: String?) {
        store = store.copy(activeGroupId = groupId)
        persistAndEmit()
    }

    override fun createGroupChat(name: String, members: List<MemberKey>) {
        val cleanName = name.trim().ifEmpty { "AI 协作群 ${store.groupChats.size + 1}" }
        val newGroup = GroupChatRecord(
            id = UUID.randomUUID().toString().lowercase(),
            name = cleanName,
            members = members.distinct()
        )
        store = store.copy(
            groupChats = store.groupChats + newGroup,
            activeGroupId = newGroup.id
        )
        persistAndEmit()
        showNotice("已创建群聊「$cleanName」")
    }

    override fun updateGroupChat(groupId: String, name: String, members: List<MemberKey>) {
        val cleanName = name.trim()
        store = store.copy(
            groupChats = store.groupChats.map { g ->
                if (g.id == groupId) g.copy(name = cleanName.ifEmpty { g.name }, members = members.distinct()) else g
            }
        )
        persistAndEmit()
    }

    override fun deleteGroupChat(groupId: String) {
        val remaining = store.groupChats.filterNot { it.id == groupId }
        val nextActive = if (store.activeGroupId == groupId) remaining.firstOrNull()?.id else store.activeGroupId
        store = store.copy(groupChats = remaining, activeGroupId = nextActive)
        persistAndEmit()
    }

    override fun updateGroupKnowledge(
        groupId: String,
        sharedContext: String,
        sharedSkills: List<GroupSharedSkill>,
        memberRoles: List<GroupMemberRole>
    ) {
        store = store.copy(
            groupChats = store.groupChats.map { g ->
                if (g.id == groupId) g.copy(sharedContext = sharedContext, sharedSkills = sharedSkills, memberRoles = memberRoles) else g
            }
        )
        persistAndEmit()
    }

    override fun appendGroupSharedContext(groupId: String, snippet: String) {
        val clean = snippet.trim()
        if (clean.isEmpty()) return
        store = store.copy(
            groupChats = store.groupChats.map { g ->
                if (g.id == groupId) {
                    val nextCtx = if (g.sharedContext.isBlank()) clean else "${g.sharedContext.trim()}\n\n$clean"
                    g.copy(sharedContext = nextCtx.take(6000))
                } else g
            }
        )
        persistAndEmit()
        showNotice("已置顶到群共享上下文")
    }

    override fun pinLatestRoundConclusion(groupId: String) {
        val group = store.groupChats.firstOrNull { it.id == groupId } ?: return
        val summary = GroupEngine.summarizeLatestRound(group)
        if (summary.isNullOrBlank()) {
            showNotice("暂无可置顶的本轮已完成结论")
            return
        }
        appendGroupSharedContext(groupId, summary)
    }

    override fun updateGroupWorkflow(groupId: String, workflowMode: GroupWorkflowMode, maxRelayHops: Int) {
        store = store.copy(
            groupChats = store.groupChats.map { g ->
                if (g.id == groupId) g.copy(workflowMode = workflowMode, maxRelayHops = maxRelayHops.coerceIn(1, 5)) else g
            }
        )
        persistAndEmit()
    }

    override fun startGroupNewTopic(groupId: String, keepSharedContext: Boolean) {
        store = store.copy(
            groupChats = store.groupChats.map { g ->
                if (g.id == groupId) {
                    g.copy(
                        messages = emptyList(),
                        sharedContext = if (keepSharedContext) g.sharedContext else ""
                    )
                } else g
            }
        )
        groupContextSynced.keys.removeAll { it.startsWith("$groupId|") }
        persistAndEmit()
    }

    private fun resolveEligibleMembers(group: GroupChatRecord): List<EligibleMember> {
        return group.members.mapNotNull { key ->
            when (key.kind) {
                MemberKind.MUSE -> store.accounts.firstOrNull { it.id == key.id }?.let { EligibleMember(key, it.alias) }
                MemberKind.API, MemberKind.CLI -> store.externalAgents.firstOrNull { it.id == key.id }?.let { EligibleMember(key, it.name) }
            }
        }
    }

    override fun sendGroupMessage(groupId: String, content: String, targetMembers: List<MemberKey>) {
        val cleanContent = content.trim()
        val group = store.groupChats.firstOrNull { it.id == groupId } ?: return
        if (cleanContent.isEmpty()) return
        val eligible = resolveEligibleMembers(group)
        if (eligible.isEmpty()) {
            showNotice("当前群聊没有可用的成员")
            return
        }

        val targetKeys = GroupEngine.resolveDispatchTargets(group, cleanContent, targetMembers, eligible)
        val dispatchList = targetKeys.mapNotNull { k -> eligible.firstOrNull { it.key == k } }
        if (dispatchList.isEmpty()) {
            showNotice("未匹配到可分发的群聊成员")
            return
        }

        val ts = System.currentTimeMillis()
        val userMsg = GroupChatMessage(
            id = UUID.randomUUID().toString().lowercase(),
            role = "user",
            sender = null,
            senderName = "我",
            content = cleanContent,
            createdAtMs = ts,
            status = GroupReplyStatus.DONE,
            targets = dispatchList.map { it.key }
        )

        val jobs = mutableListOf<Pair<EligibleMember, String>>()
        val total = dispatchList.size
        val assistantMsgs = dispatchList.mapIndexed { idx, member ->
            val stage = if (group.workflowMode == GroupWorkflowMode.REVIEW && total >= 2) {
                when {
                    idx == 0 -> "方案初稿"
                    idx == total - 1 && total >= 3 -> "综合定稿"
                    else -> "交叉评审"
                }
            } else null
            val mid = UUID.randomUUID().toString().lowercase()
            jobs.add(member to mid)
            GroupChatMessage(
                id = mid,
                role = "assistant",
                sender = member.key,
                senderName = member.alias,
                content = "",
                createdAtMs = ts + idx + 1,
                status = GroupReplyStatus.QUEUED,
                stageLabel = stage
            )
        }

        store = store.copy(
            groupChats = store.groupChats.map { g ->
                if (g.id == groupId) g.copy(messages = g.messages + userMsg + assistantMsgs) else g
            }
        )
        persistAndEmit()

        when {
            group.workflowMode == GroupWorkflowMode.REVIEW && jobs.size >= 2 -> {
                viewModelScope.launch { runReviewPipeline(groupId, cleanContent, jobs) }
            }
            group.workflowMode == GroupWorkflowMode.A2A_RELAY -> {
                val visited = jobs.map { it.first.key }
                for ((member, msgId) in jobs) {
                    viewModelScope.launch {
                        runA2aChain(groupId, member, msgId, cleanContent, hopDepth = 0, visited = visited)
                    }
                }
            }
            else -> {
                for ((member, msgId) in jobs) {
                    viewModelScope.launch {
                        runSingleMemberTurn(groupId, member, msgId, cleanContent, stageInstruction = null, hopDepth = 0)
                    }
                }
            }
        }
    }

    override fun retryGroupMessage(groupId: String, messageId: String) {
        val group = store.groupChats.firstOrNull { it.id == groupId } ?: return
        val mIdx = group.messages.indexOfFirst { it.id == messageId && it.role == "assistant" }
        if (mIdx < 0) return
        val msg = group.messages[mIdx]
        val sender = msg.sender ?: return
        val userContent = group.messages.take(mIdx).lastOrNull { it.role == "user" }?.content ?: return
        val member = EligibleMember(sender, msg.senderName)
        updateGroupMsg(groupId, messageId, status = GroupReplyStatus.QUEUED, content = "", error = null, persist = true)
        viewModelScope.launch {
            runSingleMemberTurn(groupId, member, messageId, userContent, stageInstruction = null, hopDepth = msg.hopDepth)
        }
    }

    private suspend fun runReviewPipeline(
        groupId: String,
        rawContent: String,
        jobs: List<Pair<EligibleMember, String>>
    ) {
        val draftJob = jobs[0]
        val draftInstr = GroupEngine.buildReviewStageInstruction("draft", "", draftJob.first.alias)
        val draftReply = runSingleMemberTurn(groupId, draftJob.first, draftJob.second, rawContent, draftInstr, hopDepth = 0)
        if (draftReply == null) {
            for ((_, restId) in jobs.drop(1)) {
                updateGroupMsg(groupId, restId, status = GroupReplyStatus.ERROR, error = "初稿失败，评审已跳过", persist = true)
            }
            return
        }
        val hasSynth = jobs.size >= 3
        val critiqueJobs = if (hasSynth) jobs.subList(1, jobs.size - 1) else jobs.drop(1)
        val critInstr = GroupEngine.buildReviewStageInstruction("critique", draftReply, draftJob.first.alias)
        val critiques = mutableListOf<Pair<String, String>>()
        for ((member, msgId) in critiqueJobs) {
            val reply = runSingleMemberTurn(groupId, member, msgId, rawContent, critInstr, hopDepth = 0)
            if (reply != null) {
                critiques.add(member.alias to reply)
            }
        }
        if (hasSynth) {
            val synthJob = jobs.last()
            val synthInstr = GroupEngine.buildReviewStageInstruction("synthesis", draftReply, draftJob.first.alias, critiques)
            runSingleMemberTurn(groupId, synthJob.first, synthJob.second, rawContent, synthInstr, hopDepth = 0)
        }
    }

    private suspend fun runA2aChain(
        groupId: String,
        member: EligibleMember,
        msgId: String,
        rawContent: String,
        hopDepth: Int,
        visited: List<MemberKey>
    ) {
        val reply = runSingleMemberTurn(groupId, member, msgId, rawContent, stageInstruction = null, hopDepth = hopDepth) ?: return
        val group = store.groupChats.firstOrNull { it.id == groupId } ?: return
        val eligible = resolveEligibleMembers(group)
        val nextKeys = GroupEngine.resolveRelayNextTargets(
            replyContent = reply,
            currentMember = member.key,
            eligible = eligible,
            groupMembers = group.members,
            hopDepth = hopDepth,
            maxRelayHops = group.maxRelayHops
        ).filter { !visited.contains(it) }.take(2)

        for (nk in nextKeys) {
            val nextM = eligible.firstOrNull { it.key == nk } ?: continue
            val nextMsgId = UUID.randomUUID().toString().lowercase()
            val relayMsg = GroupChatMessage(
                id = nextMsgId,
                role = "assistant",
                sender = nextM.key,
                senderName = nextM.alias,
                content = "",
                createdAtMs = System.currentTimeMillis(),
                status = GroupReplyStatus.QUEUED,
                stageLabel = "A2A 接力 #${hopDepth + 1}",
                hopDepth = hopDepth + 1
            )
            store = store.copy(
                groupChats = store.groupChats.map { g ->
                    if (g.id == groupId) g.copy(messages = g.messages + relayMsg) else g
                }
            )
            persistAndEmit()
            val handoff = "前序成员「${member.alias}」向你接力：\n---\n${reply.take(3200)}\n---\n原始问题：$rawContent"
            runA2aChain(groupId, nextM, nextMsgId, handoff, hopDepth + 1, visited + nk)
        }
    }

    private suspend fun runSingleMemberTurn(
        groupId: String,
        member: EligibleMember,
        msgId: String,
        rawContent: String,
        stageInstruction: String?,
        hopDepth: Int
    ): String? {
        val group = store.groupChats.firstOrNull { it.id == groupId } ?: return null
        val eligible = resolveEligibleMembers(group)
        val roleText = group.memberRoles.firstOrNull { it.member == member.key }?.role.orEmpty()
        val fp = "${group.sharedContext}|${group.sharedSkills.filter { it.enabled }.joinToString(",") { it.name }}|$roleText"
        val syncKey = "$groupId|${member.key.kind}:${member.key.id}"
        val includeK = member.key.kind != MemberKind.MUSE || groupContextSynced[syncKey] != fp

        val prompts = GroupEngine.buildGroupMemberPrompt(
            group = group,
            memberKey = member.key,
            memberAlias = member.alias,
            eligible = eligible,
            rawUserContent = rawContent,
            stageInstruction = stageInstruction,
            includeKnowledge = includeK,
            hopDepth = hopDepth
        )

        updateGroupMsg(groupId, msgId, status = GroupReplyStatus.SENDING, error = null)

        return try {
            when (member.key.kind) {
                MemberKind.API -> {
                    val agent = store.externalAgents.firstOrNull { it.id == member.key.id }
                        ?: throw IllegalStateException("外部 API 成员已被删除")
                    val reply = ExternalTransport.executeOpenAiApiTurn(
                        agent = agent,
                        systemPrompt = prompts.systemPrompt,
                        userPrompt = prompts.userPrompt
                    ) { partial ->
                        viewModelScope.launch(Dispatchers.Main) {
                            updateGroupMsg(groupId, msgId, status = GroupReplyStatus.STREAMING, content = partial)
                        }
                    }
                    updateGroupMsg(groupId, msgId, status = GroupReplyStatus.DONE, content = reply, error = null, persist = true)
                    reply
                }
                MemberKind.CLI -> {
                    updateGroupMsg(
                        groupId,
                        msgId,
                        status = GroupReplyStatus.ERROR,
                        error = "Android 端暂不支持本地 CLI 成员，请改用 Muse 账号或 OpenAI 兼容 API",
                        persist = true
                    )
                    null
                }
                MemberKind.MUSE -> {
                    val accountId = member.key.id
                    browserPool.ensureWarmAccount(accountId, foreground = accountId == store.lastActiveAccountId)
                    repeat(40) {
                        if (browserPool.isAccountReady(accountId)) return@repeat
                        delay(350)
                    }
                    val host = runCatching { URI(browserPool.getAccountUrl(accountId)).host }.getOrNull() ?: "muse.ai"
                    val adapter = StoreRepository.resolveAdapterForHost(store.siteAdapterOverrides, host)
                    val jobId = "job_${UUID.randomUUID().toString().take(8)}"

                    val sendRaw = browserPool.evaluateJs(
                        accountId,
                        MuseScripts.buildGroupSendJs(adapter, jobId, prompts.combinedWebPrompt)
                    ) ?: "{}"
                    val sendObj = runCatching { json.decodeFromString<GroupJsSendResult>(sendRaw) }.getOrDefault(GroupJsSendResult())
                    if (!sendObj.ok) {
                        val status = if (sendObj.status == "needs_auth") GroupReplyStatus.NEEDS_AUTH else GroupReplyStatus.ERROR
                        cooldownUntilMs[accountId] = System.currentTimeMillis() + 120_000L
                        updateGroupMsg(groupId, msgId, status = status, error = sendObj.error.ifBlank { "发送失败" }, persist = true)
                        return null
                    }

                    groupContextSynced[syncKey] = fp
                    updateGroupMsg(groupId, msgId, status = GroupReplyStatus.STREAMING)

                    repeat(150) {
                        delay(700)
                        val pollRaw = browserPool.evaluateJs(accountId, MuseScripts.buildGroupPollJs(adapter, jobId)) ?: return@repeat
                        val pollObj = runCatching { json.decodeFromString<GroupJsPollResult>(pollRaw) }.getOrNull() ?: return@repeat
                        when (pollObj.state) {
                            "streaming" -> {
                                if (pollObj.text.isNotEmpty()) {
                                    updateGroupMsg(groupId, msgId, status = GroupReplyStatus.STREAMING, content = pollObj.text)
                                }
                            }
                            "done" -> {
                                cooldownUntilMs.remove(accountId)
                                updateGroupMsg(groupId, msgId, status = GroupReplyStatus.DONE, content = pollObj.text, error = null, persist = true)
                                return pollObj.text
                            }
                            "needs_auth" -> {
                                updateGroupMsg(groupId, msgId, status = GroupReplyStatus.NEEDS_AUTH, content = pollObj.text, error = pollObj.error.ifBlank { "需要授权确认" }, persist = true)
                                return null
                            }
                            else -> {
                                cooldownUntilMs[accountId] = System.currentTimeMillis() + 120_000L
                                updateGroupMsg(groupId, msgId, status = GroupReplyStatus.ERROR, error = pollObj.error.ifBlank { "回复异常" }, persist = true)
                                return null
                            }
                        }
                    }
                    cooldownUntilMs[accountId] = System.currentTimeMillis() + 120_000L
                    updateGroupMsg(groupId, msgId, status = GroupReplyStatus.ERROR, error = "等待回复超时", persist = true)
                    null
                }
            }
        } catch (err: Throwable) {
            updateGroupMsg(groupId, msgId, status = GroupReplyStatus.ERROR, error = err.message ?: "执行失败", persist = true)
            null
        }
    }

    private fun updateGroupMsg(
        groupId: String,
        msgId: String,
        status: GroupReplyStatus? = null,
        content: String? = null,
        error: String? = null,
        persist: Boolean = false
    ) {
        store = store.copy(
            groupChats = store.groupChats.map { g ->
                if (g.id != groupId) g
                else g.copy(
                    messages = g.messages.map { m ->
                        if (m.id != msgId) m
                        else m.copy(
                            status = status ?: m.status,
                            content = content ?: m.content,
                            error = if (status == GroupReplyStatus.DONE || status == GroupReplyStatus.QUEUED) null else (error ?: m.error)
                        )
                    }
                )
            }
        )
        if (persist) persistAndEmit() else emitState()
    }

    // MARK: - External Agents

    override fun upsertExternalAgent(id: String?, name: String, baseUrl: String, apiKey: String, model: String) {
        val cleanName = name.trim()
        val cleanBase = baseUrl.trim()
        if (cleanName.isEmpty() || cleanBase.isEmpty()) {
            showNotice("名称与 Base URL 不能为空")
            return
        }
        val next = if (!id.isNullOrBlank() && store.externalAgents.any { it.id == id }) {
            store.externalAgents.map {
                if (it.id == id) it.copy(name = cleanName, baseUrl = cleanBase, apiKey = apiKey.trim(), model = model.trim()) else it
            }
        } else {
            store.externalAgents + ExternalAgentRecord(
                id = UUID.randomUUID().toString().lowercase(),
                kind = ExternalAgentKind.OPENAI_API,
                name = cleanName,
                baseUrl = cleanBase,
                apiKey = apiKey.trim(),
                model = model.trim().ifEmpty { "gpt-4o-mini" }
            )
        }
        store = store.copy(externalAgents = next)
        persistAndEmit()
        showNotice("已保存外部 API Agent「$cleanName」")
    }

    override fun deleteExternalAgent(id: String) {
        store = store.copy(
            externalAgents = store.externalAgents.filterNot { it.id == id },
            groupChats = store.groupChats.map { g ->
                g.copy(members = g.members.filterNot { it.kind != MemberKind.MUSE && it.id == id })
            }
        )
        persistAndEmit()
    }

    override fun testExternalAgent(agent: ExternalAgentRecord, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val (ok, msg) = ExternalTransport.testExternalAgentConnection(agent)
            onResult(ok, msg)
        }
    }

    // MARK: - Skills & Plugins

    override fun upsertSkill(
        id: String?,
        name: String,
        slug: String,
        description: String,
        category: String,
        scope: SkillScope,
        content: String,
        enabled: Boolean
    ) {
        val cleanName = name.trim()
        val cleanContent = content.trim()
        if (cleanName.isEmpty() || cleanContent.isEmpty()) {
            showNotice("Skill 名称与内容不能为空")
            return
        }
        val cleanSlug = slug.trim().ifEmpty { CookieAndCrypto.slugifySkillName(cleanName) }
        val next = if (!id.isNullOrBlank() && store.skills.any { it.id == id }) {
            store.skills.map {
                if (it.id == id) it.copy(
                    name = cleanName,
                    slug = cleanSlug,
                    description = description.trim(),
                    category = category.trim().ifEmpty { "通用" },
                    scope = scope,
                    content = cleanContent,
                    enabled = enabled,
                    updatedAtMs = System.currentTimeMillis()
                ) else it
            }
        } else {
            store.skills + SkillRecord(
                id = UUID.randomUUID().toString().lowercase(),
                name = cleanName,
                slug = cleanSlug,
                description = description.trim(),
                category = category.trim().ifEmpty { "通用" },
                scope = scope,
                content = cleanContent,
                enabled = enabled
            )
        }
        store = store.copy(skills = next)
        persistAndEmit()
        viewModelScope.launch { browserPool.syncPluginsToAll() }
    }

    override fun toggleSkill(id: String, enabled: Boolean) {
        store = store.copy(skills = store.skills.map { if (it.id == id) it.copy(enabled = enabled) else it })
        persistAndEmit()
        viewModelScope.launch { browserPool.syncPluginsToAll() }
    }

    override fun deleteSkill(id: String) {
        store = store.copy(skills = store.skills.filterNot { it.id == id })
        persistAndEmit()
        viewModelScope.launch { browserPool.syncPluginsToAll() }
    }

    override fun importSkillMarkdown(rawMarkdown: String, filename: String?) {
        runCatching {
            val parsed = CookieAndCrypto.parseSkillMarkdown(rawMarkdown, filename ?: "skill.md")
            val existingIdx = store.skills.indexOfFirst { it.slug == parsed.slug }
            val next = if (existingIdx >= 0) {
                store.skills.toMutableList().apply { this[existingIdx] = parsed.copy(id = this[existingIdx].id) }
            } else {
                store.skills + parsed
            }
            store = store.copy(skills = next)
            persistAndEmit()
            viewModelScope.launch { browserPool.syncPluginsToAll() }
            showNotice("已导入 Skill「${parsed.name}」")
        }.onFailure { err ->
            showNotice(err.message ?: "导入 SKILL.md 失败")
        }
    }

    override fun exportSkillMarkdown(id: String, onResult: (String, String) -> Unit) {
        val sk = store.skills.firstOrNull { it.id == id } ?: return
        onResult("${sk.slug}.md", CookieAndCrypto.serializeSkillMarkdown(sk))
    }

    override fun attachSkillToGroup(skillId: String, groupId: String) {
        val sk = store.skills.firstOrNull { it.id == skillId } ?: return
        store = store.copy(
            groupChats = store.groupChats.map { g ->
                if (g.id != groupId) g
                else {
                    val already = g.sharedSkills.any { it.globalSkillId == sk.id || it.name == sk.name }
                    if (already) g else g.copy(
                        sharedSkills = g.sharedSkills + GroupSharedSkill(
                            id = UUID.randomUUID().toString().lowercase(),
                            name = sk.name,
                            description = sk.description,
                            content = sk.content,
                            enabled = true,
                            globalSkillId = sk.id
                        )
                    )
                }
            }
        )
        persistAndEmit()
        showNotice("已将「${sk.name}」附加到群聊")
    }

    override fun togglePlugin(pluginId: String, enabled: Boolean) {
        store = store.copy(
            plugins = store.plugins.map { if (it.id == pluginId) it.copy(enabled = enabled, updatedAtMs = System.currentTimeMillis()) else it }
        )
        persistAndEmit()
        viewModelScope.launch { browserPool.syncPluginsToAll() }
    }

    override fun updatePluginConfig(pluginId: String, customCss: String?) {
        store = store.copy(
            plugins = store.plugins.map { if (it.id == pluginId) it.copy(customCss = customCss, updatedAtMs = System.currentTimeMillis()) else it }
        )
        persistAndEmit()
        viewModelScope.launch { browserPool.syncPluginsToAll() }
    }

    override fun installCustomPlugin(rawJson: String) {
        runCatching {
            val plugin = CookieAndCrypto.validateCustomPluginManifest(rawJson)
            val next = store.plugins.filterNot { it.id == plugin.id } + plugin
            store = store.copy(plugins = next)
            persistAndEmit()
            viewModelScope.launch { browserPool.syncPluginsToAll() }
            showNotice("已安装插件「${plugin.name}」")
        }.onFailure { err ->
            showNotice(err.message ?: "插件 JSON 格式无效")
        }
    }

    override fun exportPluginJson(pluginId: String, onResult: (String, String) -> Unit) {
        val pl = store.plugins.firstOrNull { it.id == pluginId } ?: return
        onResult("${pl.id}.json", json.encodeToString(pl))
    }

    override fun deletePlugin(pluginId: String) {
        val pl = store.plugins.firstOrNull { it.id == pluginId } ?: return
        if (pl.builtin) {
            showNotice("内置插件不可删除，可选择关闭开关")
            return
        }
        store = store.copy(plugins = store.plugins.filterNot { it.id == pluginId })
        persistAndEmit()
        viewModelScope.launch { browserPool.syncPluginsToAll() }
    }

    override fun runPluginWebhook(pluginId: String, webhookId: String, input: String) {
        val pl = store.plugins.firstOrNull { it.id == pluginId } ?: return
        val wh = pl.webhooks.firstOrNull { it.id == webhookId } ?: return
        val activeAcc = store.accounts.firstOrNull { it.id == store.lastActiveAccountId }
        val activeUrl = getActiveMuseUrl()
        viewModelScope.launch {
            runCatching {
                ExternalTransport.executePluginWebhook(
                    action = wh,
                    input = input,
                    account = activeAcc?.alias.orEmpty(),
                    url = activeUrl
                )
            }.onSuccess { result ->
                if (wh.insertMode == "append_composer" && store.lastActiveAccountId != null) {
                    injectTextToActiveMuse(result, autoSubmit = false)
                    showNotice("Webhook 返回结果已填入输入框")
                } else {
                    showNotice(result.take(120))
                }
            }.onFailure { err ->
                showNotice(err.message ?: "Webhook 执行失败")
            }
        }
    }

    // MARK: - Sync & Settings

    override fun updateSettings(transform: (AppSettings) -> AppSettings) {
        store = store.copy(settings = transform(store.settings))
        persistAndEmit()
        viewModelScope.launch {
            browserPool.applySettingsToAll()
            browserPool.syncPluginsToAll()
        }
    }

    override fun saveSiteAdapterOverrides(rawJson: String) {
        runCatching {
            val overrides = StoreRepository.parseSiteAdapterOverrides(rawJson)
            store = store.copy(siteAdapterOverrides = overrides)
            persistAndEmit()
            showNotice("已保存 ${overrides.size} 条站点适配规则")
        }.onFailure { err ->
            showNotice(err.message ?: "站点适配 JSON 格式无效")
        }
    }

    override fun resetSiteAdapterOverrides() {
        store = store.copy(siteAdapterOverrides = emptyList())
        persistAndEmit()
        showNotice("已恢复默认站点适配规则")
    }

    private suspend fun buildBackupPayload(): BackupPayload {
        val ckMap = mutableMapOf<String, List<CookieSpec>>()
        for (acc in store.accounts) {
            val live = browserPool.readCookies(acc.id)
            ckMap[acc.id] = live.ifEmpty { store.cookieVault[acc.id].orEmpty() }
        }
        return BackupPayload(
            version = 1,
            exportedAtMs = System.currentTimeMillis(),
            accounts = store.accounts,
            accountCookies = ckMap,
            groupChats = store.groupChats,
            externalAgents = store.externalAgents,
            skills = store.skills,
            plugins = store.plugins,
            siteAdapterOverrides = store.siteAdapterOverrides,
            quickPrompts = store.quickPrompts,
            settings = store.settings
        )
    }

    private suspend fun mergeBackupPayload(payload: BackupPayload): SyncImportSummary {
        var addedAccounts = 0
        var updatedAccounts = 0
        var importedCookieAccounts = 0
        var mergedGroups = 0
        var mergedExternalAgents = 0
        var mergedSkills = 0
        var mergedPlugins = 0

        val nextAccounts = store.accounts.toMutableList()
        val nextVault = store.cookieVault.toMutableMap()

        for (acc in payload.accounts) {
            val idx = nextAccounts.indexOfFirst { it.id == acc.id }
            if (idx >= 0) {
                val cur = nextAccounts[idx]
                nextAccounts[idx] = cur.copy(
                    email = acc.email ?: cur.email,
                    proxyUrl = acc.proxyUrl ?: cur.proxyUrl,
                    timezone = acc.timezone ?: cur.timezone,
                    note = acc.note.ifBlank { cur.note }
                )
                updatedAccounts++
            } else {
                nextAccounts.add(acc)
                addedAccounts++
            }
            val cookies = payload.accountCookies[acc.id].orEmpty()
            if (cookies.isNotEmpty()) {
                nextVault[acc.id] = cookies
                val written = browserPool.writeCookies(acc.id, cookies)
                if (written > 0) importedCookieAccounts++
            }
        }

        val nextExt = store.externalAgents.toMutableList()
        payload.externalAgents.filter { e -> nextExt.none { it.id == e.id } }.forEach {
            nextExt.add(it); mergedExternalAgents++
        }

        val nextGroups = store.groupChats.toMutableList()
        payload.groupChats.filter { g -> nextGroups.none { it.id == g.id } }.forEach {
            nextGroups.add(it); mergedGroups++
        }

        val nextSkills = store.skills.toMutableList()
        payload.skills.filter { sk -> nextSkills.none { it.slug == sk.slug } }.forEach {
            nextSkills.add(it); mergedSkills++
        }

        val nextPlugins = store.plugins.toMutableList()
        payload.plugins.filter { pl -> !pl.builtin && nextPlugins.none { it.id == pl.id } }.forEach {
            nextPlugins.add(it); mergedPlugins++
        }

        store = store.copy(
            accounts = nextAccounts,
            cookieVault = nextVault,
            externalAgents = nextExt,
            groupChats = nextGroups,
            skills = nextSkills,
            plugins = nextPlugins,
            lastActiveAccountId = store.lastActiveAccountId ?: nextAccounts.firstOrNull()?.id
        )
        persistAndEmit()
        browserPool.syncPluginsToAll()

        return SyncImportSummary(
            addedAccounts = addedAccounts,
            updatedAccounts = updatedAccounts,
            importedCookieAccounts = importedCookieAccounts,
            mergedGroups = mergedGroups,
            mergedExternalAgents = mergedExternalAgents,
            mergedSkills = mergedSkills,
            mergedPlugins = mergedPlugins
        )
    }

    override fun exportEncryptedBackup(passphrase: String, onResult: (ByteArray?, String?) -> Unit) {
        viewModelScope.launch {
            runCatching {
                val payload = buildBackupPayload()
                withContext(Dispatchers.Default) {
                    CookieAndCrypto.encryptBackupBytes(payload, passphrase)
                }
            }.onSuccess { bytes ->
                onResult(bytes, null)
            }.onFailure { err ->
                onResult(null, err.message ?: "加密备份失败")
            }
        }
    }

    override fun importEncryptedBackup(
        rawBytes: ByteArray,
        passphrase: String,
        onResult: (SyncImportSummary?, String?) -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                val payload = withContext(Dispatchers.Default) {
                    CookieAndCrypto.decryptBackupEnvelope(rawBytes, passphrase)
                }
                mergeBackupPayload(payload)
            }.onSuccess { summary ->
                onResult(summary, null)
            }.onFailure { err ->
                onResult(null, err.message ?: "解密备份失败")
            }
        }
    }

    override fun importLegacyChromeExport(rawBytes: ByteArray, onResult: (Int, String?) -> Unit) {
        viewModelScope.launch {
            runCatching {
                val legacyAccounts = CookieAndCrypto.parseLegacyChromeExtensionExport(rawBytes)
                var count = 0
                val nextAccounts = store.accounts.toMutableList()
                val nextVault = store.cookieVault.toMutableMap()
                for (item in legacyAccounts) {
                    val id = UUID.randomUUID().toString().lowercase()
                    val expiry = CookieAndCrypto.summarizeCookieExpiry(item.cookies)
                    val email = CookieAndCrypto.extractEmailHintFromCookies(item.cookies)
                    nextAccounts.add(
                        MuseAccountRecord(
                            id = id,
                            alias = item.alias.ifBlank { email?.substringBefore("@") ?: "导入账号" },
                            email = email,
                            note = item.note,
                            createdAtMs = item.savedAt,
                            authState = if (item.cookies.isNotEmpty()) AuthState.AUTHENTICATED else AuthState.UNKNOWN,
                            cookieExpiresAtMs = expiry.expiresAtMs,
                            cookieSessionOnly = expiry.sessionOnly
                        )
                    )
                    if (item.cookies.isNotEmpty()) {
                        nextVault[id] = item.cookies
                        browserPool.writeCookies(id, item.cookies)
                    }
                    count++
                }
                store = store.copy(
                    accounts = nextAccounts,
                    cookieVault = nextVault,
                    lastActiveAccountId = store.lastActiveAccountId ?: nextAccounts.firstOrNull()?.id
                )
                persistAndEmit()
                count
            }.onSuccess { count ->
                onResult(count, null)
            }.onFailure { err ->
                onResult(0, err.message ?: "导入旧版 Chrome 导出失败")
            }
        }
    }

    override fun testWebDav(cfg: WebDavConfig, onResult: (WebDavTestResult) -> Unit) {
        viewModelScope.launch {
            val res = runCatching { ExternalTransport.testWebDavConnection(cfg) }
                .getOrElse { err ->
                    WebDavTestResult(
                        ok = false,
                        remoteUrl = cfg.url,
                        fileExists = false,
                        message = err.message ?: "连接测试异常"
                    )
                }
            onResult(res)
        }
    }

    override fun pushWebDav(cfg: WebDavConfig, passphrase: String, onResult: (WebDavPushResult?, String?) -> Unit) {
        viewModelScope.launch {
            runCatching {
                val payload = buildBackupPayload()
                ExternalTransport.pushEncryptedWebDav(cfg, payload, passphrase)
            }.onSuccess { res ->
                onResult(res, null)
            }.onFailure { err ->
                onResult(null, err.message ?: "WebDAV 推送失败")
            }
        }
    }

    override fun pullWebDav(cfg: WebDavConfig, passphrase: String, onResult: (SyncImportSummary?, String?) -> Unit) {
        viewModelScope.launch {
            runCatching {
                val payload = ExternalTransport.pullEncryptedWebDav(cfg, passphrase)
                mergeBackupPayload(payload)
            }.onSuccess { summary ->
                onResult(summary, null)
            }.onFailure { err ->
                onResult(null, err.message ?: "WebDAV 拉取失败")
            }
        }
    }

    override fun checkForUpdates() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true)
            try {
                val res = ExternalTransport.fetchLatestGithubRelease(BuildConfig.VERSION_NAME)
                _uiState.value = _uiState.value.copy(updateCheckResult = res, isBusy = false)
            } catch (err: Throwable) {
                _uiState.value = _uiState.value.copy(isBusy = false)
                showNotice(err.message ?: "检查更新失败")
            }
        }
    }
}
