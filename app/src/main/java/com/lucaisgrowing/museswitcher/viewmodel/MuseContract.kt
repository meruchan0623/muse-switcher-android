package com.lucaisgrowing.museswitcher.viewmodel

import android.net.Uri
import android.webkit.WebView
import android.widget.FrameLayout
import com.lucaisgrowing.museswitcher.model.*
import kotlinx.coroutines.flow.StateFlow

enum class MainTab(val title: String) {
    WORKSPACE("工作台"),
    GROUPS("群聊"),
    SKILLS("技能插件"),
    SYNC_SETTINGS("同步设置")
}

data class BrowserPageMeta(
    val title: String = "Muse",
    val url: String = "https://muse.ai/",
    val progress: Int = 100,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val errorMessage: String? = null
)

data class MuseUiState(
    val appVersion: String = "1.3.0",
    val currentTab: MainTab = MainTab.WORKSPACE,
    val accounts: List<MuseAccountRecord> = emptyList(),
    val activeAccountId: String? = null,
    val warmAccountIds: List<String> = emptyList(),
    val accountErrors: Map<String, String> = emptyMap(),
    val accountBotStates: Map<String, BotStatus> = emptyMap(),
    val syncingAccountIds: Set<String> = emptySet(),
    val groupChats: List<GroupChatRecord> = emptyList(),
    val activeGroupId: String? = null,
    val externalAgents: List<ExternalAgentRecord> = emptyList(),
    val skills: List<SkillRecord> = emptyList(),
    val plugins: List<PluginRecord> = emptyList(),
    val quickPrompts: List<QuickPromptRecord> = emptyList(),
    val siteAdapters: List<SiteAdapterConfig> = emptyList(),
    val siteAdapterOverrideJson: String = "",
    val hasSiteAdapterOverrides: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val isolationMode: IsolationMode = IsolationMode.SNAPSHOT_FALLBACK,
    val browserMeta: BrowserPageMeta = BrowserPageMeta(),
    val showQuickPromptsBar: Boolean = false,
    val noticeMessage: String? = null,
    val updateCheckResult: UpdateCheckResult? = null,
    val isBusy: Boolean = false
) {
    val activeAccount: MuseAccountRecord?
        get() = accounts.firstOrNull { it.id == activeAccountId }

    val activeGroup: GroupChatRecord?
        get() = groupChats.firstOrNull { it.id == activeGroupId } ?: groupChats.firstOrNull()
}

interface MuseActions {
    fun selectTab(tab: MainTab)
    fun clearNotice()
    fun showNotice(message: String)

    // Account & Browser Workspace
    fun attachBrowserContainer(container: FrameLayout)
    fun detachBrowserContainer(container: FrameLayout)
    fun setFileChooserHandler(handler: ((android.webkit.ValueCallback<Array<Uri>>?) -> Unit)?)
    fun selectAccount(accountId: String)
    fun createAccount(
        alias: String,
        note: String,
        proxyUrl: String?,
        timezone: String?,
        cookieText: String?,
        tags: List<String>,
        pinned: Boolean
    )
    fun updateAccount(
        accountId: String,
        alias: String,
        note: String,
        proxyUrl: String?,
        timezone: String?,
        cookieText: String?,
        tags: List<String>,
        pinned: Boolean
    )
    fun deleteAccount(accountId: String)
    fun togglePinAccount(accountId: String)
    fun reorderAccounts(orderedIds: List<String>)
    fun clearAccountSession(accountId: String)
    fun refreshAccountQuota(accountId: String? = null)
    fun exportAccountCookies(accountId: String, format: String, onResult: (String, Int) -> Unit)
    fun testProxy(proxyUrl: String, onResult: (ProxyTestResult) -> Unit)

    fun reloadActiveMuse()
    fun navigateActiveMuse(action: String) // "back" | "forward" | "home" | "spaces" | "account_center"
    fun getActiveMuseUrl(): String
    fun switchToBestQuotaAccount()
    fun continueConversationOnBestAccount()
    fun continueConversationOnAccount(targetAccountId: String)
    fun injectTextToActiveMuse(text: String, autoSubmit: Boolean = false)
    fun exportActiveConversation(onResult: (String?, Int) -> Unit)

    // Quick Prompts
    fun toggleQuickPromptsBar()
    fun upsertQuickPrompt(id: String?, label: String, content: String)
    fun deleteQuickPrompt(id: String)

    // Group Chat
    fun selectGroupChat(groupId: String?)
    fun createGroupChat(name: String, members: List<MemberKey>)
    fun updateGroupChat(groupId: String, name: String, members: List<MemberKey>)
    fun deleteGroupChat(groupId: String)
    fun updateGroupKnowledge(
        groupId: String,
        sharedContext: String,
        sharedSkills: List<GroupSharedSkill>,
        memberRoles: List<GroupMemberRole>
    )
    fun appendGroupSharedContext(groupId: String, snippet: String)
    fun pinLatestRoundConclusion(groupId: String)
    fun updateGroupWorkflow(groupId: String, workflowMode: GroupWorkflowMode, maxRelayHops: Int)
    fun startGroupNewTopic(groupId: String, keepSharedContext: Boolean)
    fun sendGroupMessage(groupId: String, content: String, targetMembers: List<MemberKey> = emptyList())
    fun retryGroupMessage(groupId: String, messageId: String)

    // External Agents
    fun upsertExternalAgent(
        id: String?,
        name: String,
        baseUrl: String,
        apiKey: String,
        model: String
    )
    fun deleteExternalAgent(id: String)
    fun testExternalAgent(agent: ExternalAgentRecord, onResult: (Boolean, String) -> Unit)

    // Skills & Plugins
    fun upsertSkill(
        id: String?,
        name: String,
        slug: String,
        description: String,
        category: String,
        scope: SkillScope,
        content: String,
        enabled: Boolean
    )
    fun toggleSkill(id: String, enabled: Boolean)
    fun deleteSkill(id: String)
    fun importSkillMarkdown(rawMarkdown: String, filename: String? = null)
    fun exportSkillMarkdown(id: String, onResult: (String, String) -> Unit)
    fun attachSkillToGroup(skillId: String, groupId: String)

    fun togglePlugin(pluginId: String, enabled: Boolean)
    fun updatePluginConfig(pluginId: String, customCss: String?)
    fun installCustomPlugin(rawJson: String)
    fun exportPluginJson(pluginId: String, onResult: (String, String) -> Unit)
    fun deletePlugin(pluginId: String)
    fun runPluginWebhook(pluginId: String, webhookId: String, input: String)

    // Sync & Settings
    fun updateSettings(transform: (AppSettings) -> AppSettings)
    fun saveSiteAdapterOverrides(rawJson: String)
    fun resetSiteAdapterOverrides()
    fun exportEncryptedBackup(passphrase: String, onResult: (ByteArray?, String?) -> Unit)
    fun importEncryptedBackup(rawBytes: ByteArray, passphrase: String, onResult: (SyncImportSummary?, String?) -> Unit)
    fun importLegacyChromeExport(rawBytes: ByteArray, onResult: (Int, String?) -> Unit)
    fun testWebDav(cfg: WebDavConfig, onResult: (WebDavTestResult) -> Unit)
    fun pushWebDav(cfg: WebDavConfig, passphrase: String, onResult: (WebDavPushResult?, String?) -> Unit)
    fun pullWebDav(cfg: WebDavConfig, passphrase: String, onResult: (SyncImportSummary?, String?) -> Unit)
    fun checkForUpdates()
}
