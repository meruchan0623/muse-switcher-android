package com.lucaisgrowing.museswitcher.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
enum class MemberKind {
    @SerialName("muse") MUSE,
    @SerialName("api") API,
    @SerialName("cli") CLI
}

@Serializable
enum class AuthState {
    @SerialName("unknown") UNKNOWN,
    @SerialName("authenticated") AUTHENTICATED,
    @SerialName("logged_out") LOGGED_OUT
}

@Serializable
enum class ThemeMode {
    @SerialName("system") SYSTEM,
    @SerialName("light") LIGHT,
    @SerialName("dark") DARK
}

@Serializable
enum class AppSection {
    @SerialName("accounts") ACCOUNTS,
    @SerialName("groups") GROUPS,
    @SerialName("skills_plugins") SKILLS_PLUGINS,
    @SerialName("sync") SYNC,
    @SerialName("settings") SETTINGS
}

@Serializable
enum class BotStatus {
    @SerialName("idle") IDLE,
    @SerialName("working") WORKING,
    @SerialName("needs_auth") NEEDS_AUTH
}

@Serializable
enum class ExternalAgentKind {
    @SerialName("openai_api") OPENAI_API,
    @SerialName("local_cli") LOCAL_CLI
}

@Serializable
enum class SkillScope {
    @SerialName("global") GLOBAL,
    @SerialName("muse_chat") MUSE_CHAT,
    @SerialName("group_chat") GROUP_CHAT
}

@Serializable
enum class GroupReplyStatus {
    @SerialName("queued") QUEUED,
    @SerialName("sending") SENDING,
    @SerialName("streaming") STREAMING,
    @SerialName("done") DONE,
    @SerialName("needs_auth") NEEDS_AUTH,
    @SerialName("error") ERROR
}

@Serializable
enum class GroupWorkflowMode {
    @SerialName("parallel") PARALLEL,
    @SerialName("review") REVIEW,
    @SerialName("a2a_relay") A2A_RELAY
}

@Serializable
enum class IsolationMode {
    NATIVE_PROFILE,
    SNAPSHOT_FALLBACK
}

@Serializable
data class MemberKey(
    val kind: MemberKind,
    val id: String
)

@Serializable
data class QuotaDetail(
    val planLabel: String = "基础额度",
    val planValue: String = "",
    val planSubtext: String? = null,
    val planUsedPercent: Int? = null,
    val extraLabel: String? = null,
    val extraValue: String? = null,
    val extraSubtext: String? = null,
    val extraUsedPercent: Int? = null
)

@Serializable
data class MuseAccountRecord(
    val id: String,
    val alias: String,
    val email: String? = null,
    val displayName: String? = null,
    val note: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val autoAlias: Boolean = true,
    val proxyUrl: String? = null,
    val timezone: String? = null,
    val avatarUrl: String? = null,
    val quotaText: String? = null,
    val quotaPercent: Int? = null,
    val quotaDetail: QuotaDetail? = null,
    val authState: AuthState = AuthState.UNKNOWN,
    val cookieExpiresAtMs: Long? = null,
    val cookieSessionOnly: Boolean = false,
    val lastSyncedAtMs: Long? = null,
    val pinned: Boolean = false,
    val tags: List<String> = emptyList()
)

@Serializable
data class QuickPromptRecord(
    val id: String,
    val label: String,
    val content: String
)

@Serializable
data class AccountPageError(
    val accountId: String,
    val message: String
)

@Serializable
data class AccountBotState(
    val accountId: String,
    val status: BotStatus = BotStatus.IDLE
)

@Serializable
data class ExternalAgentRecord(
    val id: String,
    val kind: ExternalAgentKind = ExternalAgentKind.OPENAI_API,
    val name: String,
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "",
    val command: String = "",
    val args: List<String> = emptyList(),
    val workdir: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class SkillRecord(
    val id: String,
    val name: String,
    val slug: String,
    val description: String = "",
    val category: String = "通用",
    val content: String,
    val enabled: Boolean = true,
    val scope: SkillScope = SkillScope.GLOBAL,
    val sourcePath: String? = null,
    val pluginId: String? = null,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class PluginSlashCommand(
    val command: String,
    val title: String,
    val description: String = "",
    val template: String
)

@Serializable
data class PluginWebhookAction(
    val id: String,
    val name: String,
    val description: String = "",
    val url: String,
    val method: String = "POST",
    val headers: Map<String, String> = emptyMap(),
    val bodyTemplate: String = "",
    val insertMode: String = "append_composer"
)

@Serializable
data class BundledSkillDef(
    val name: String,
    val slug: String? = null,
    val description: String = "",
    val category: String? = null,
    val content: String
)

@Serializable
data class PluginRecord(
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val description: String = "",
    val author: String = "community",
    val builtin: Boolean = false,
    val enabled: Boolean = true,
    val category: String = "prompt",
    val config: Map<String, JsonElement> = emptyMap(),
    val customCss: String? = null,
    val slashCommands: List<PluginSlashCommand> = emptyList(),
    val webhooks: List<PluginWebhookAction> = emptyList(),
    val bundledSkills: List<BundledSkillDef> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class GroupSharedSkill(
    val id: String,
    val name: String,
    val description: String = "",
    val content: String,
    val enabled: Boolean = true,
    val globalSkillId: String? = null
)

@Serializable
data class GroupMemberRole(
    val member: MemberKey,
    val role: String
)

@Serializable
data class GroupThreadBinding(
    val member: MemberKey,
    val threadUrl: String,
    val updatedAtMs: Long
)

@Serializable
data class GroupChatMessage(
    val id: String,
    val role: String, // "user" | "assistant"
    val sender: MemberKey? = null,
    val senderName: String,
    val content: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val status: GroupReplyStatus = GroupReplyStatus.DONE,
    val targets: List<MemberKey> = emptyList(),
    val error: String? = null,
    val stageLabel: String? = null,
    val hopDepth: Int = 0,
    val autoRoutedChannel: String? = null
)

@Serializable
data class GroupChatRecord(
    val id: String,
    val name: String,
    val members: List<MemberKey> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis(),
    val messages: List<GroupChatMessage> = emptyList(),
    val sharedContext: String = "",
    val sharedSkills: List<GroupSharedSkill> = emptyList(),
    val memberRoles: List<GroupMemberRole> = emptyList(),
    val workflowMode: GroupWorkflowMode = GroupWorkflowMode.PARALLEL,
    val maxRelayHops: Int = 2,
    val threadBindings: List<GroupThreadBinding> = emptyList()
)

@Serializable
data class SiteAdapterConfig(
    val id: String,
    val name: String,
    val hostPatterns: List<String> = emptyList(),
    val composerSelectors: List<String> = emptyList(),
    val sendButtonSelectors: List<String> = emptyList(),
    val stopButtonSelectors: List<String> = emptyList(),
    val messageListSelectors: List<String> = emptyList(),
    val assistantMessageSelectors: List<String> = emptyList(),
    val newChatSelectors: List<String> = emptyList(),
    val newChatUrl: String? = null,
    val threadUrlPatterns: List<String> = emptyList(),
    val transientStatusWords: List<String> = emptyList(),
    val chatApiPatterns: List<String> = emptyList(),
    val preferEnterSubmit: Boolean = false,
    val asyncAgent: Boolean = false
)

@Serializable
data class WebDavConfig(
    val url: String = "",
    val username: String = "",
    val password: String = "",
    val filename: String = "muse-switcher-sync.musebackup"
)

@Serializable
data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val desktopUserAgent: Boolean = false,
    val autoApprove: Boolean = true,
    val isolateSameProxyKeepAlive: Boolean = true,
    val sameProxyWarmLimit: Int = 2,
    val pauseBackgroundConnections: Boolean = true,
    val desktopNotifications: Boolean = true,
    val silentSyncIntervalMins: Int = 15,
    val webdav: WebDavConfig = WebDavConfig(),
    val autoCheckUpdates: Boolean = true
)

@Serializable
data class CookieSpec(
    val name: String,
    val value: String,
    val domain: String,
    val path: String = "/",
    val secure: Boolean = true,
    val httpOnly: Boolean = false,
    val sameSite: String? = "lax",
    val expirationDate: Double? = null,
    val hostOnly: Boolean? = null,
    val session: Boolean? = null
)

@Serializable
data class CookieExpirySummary(
    val expiresAtMs: Long? = null,
    val sessionOnly: Boolean = false
)

@Serializable
data class ProxyTestResult(
    val ok: Boolean,
    val latencyMs: Long,
    val statusCode: Int? = null,
    val targetHost: String = "muse.ai",
    val usedProxy: Boolean = false,
    val message: String
)

@Serializable
data class SyncImportSummary(
    val addedAccounts: Int,
    val updatedAccounts: Int,
    val importedCookieAccounts: Int,
    val mergedGroups: Int,
    val mergedExternalAgents: Int,
    val mergedSkills: Int,
    val mergedPlugins: Int
)

@Serializable
data class WebDavTestResult(
    val ok: Boolean,
    val remoteUrl: String,
    val fileExists: Boolean,
    val message: String
)

@Serializable
data class WebDavPushResult(
    val remoteUrl: String,
    val accountCount: Int,
    val cookieAccountCount: Int,
    val sizeBytes: Int
)

@Serializable
data class UpdateCheckResult(
    val currentVersion: String,
    val latestVersion: String? = null,
    val hasUpdate: Boolean = false,
    val releaseTitle: String? = null,
    val releaseNotes: String? = null,
    val releaseUrl: String? = null,
    val message: String
)

@Serializable
data class BackupPayload(
    val version: Int = 1,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val accounts: List<MuseAccountRecord> = emptyList(),
    val accountCookies: Map<String, List<CookieSpec>> = emptyMap(),
    val groupChats: List<GroupChatRecord> = emptyList(),
    val externalAgents: List<ExternalAgentRecord> = emptyList(),
    val skills: List<SkillRecord> = emptyList(),
    val plugins: List<PluginRecord> = emptyList(),
    val siteAdapterOverrides: List<SiteAdapterConfig> = emptyList(),
    val quickPrompts: List<QuickPromptRecord> = emptyList(),
    val settings: AppSettings? = null
)

@Serializable
data class EncryptedBackupSummary(
    val accountCount: Int = 0,
    val cookieAccountCount: Int = 0,
    val groupCount: Int = 0,
    val skillCount: Int = 0,
    val pluginCount: Int = 0
)

@Serializable
data class EncryptedBackupEnvelope(
    val format: String = "muse-switcher-backup-v1",
    val kdf: String = "pbkdf2-sha256",
    val iterations: Int = 120_000,
    val salt: String,
    val iv: String,
    val tag: String,
    val ciphertext: String,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val summary: EncryptedBackupSummary = EncryptedBackupSummary()
)

@Serializable
data class MuseStoreFile(
    val version: Int = 1,
    val accounts: List<MuseAccountRecord> = emptyList(),
    val lastActiveAccountId: String? = null,
    val groupChats: List<GroupChatRecord> = emptyList(),
    val activeGroupId: String? = null,
    val externalAgents: List<ExternalAgentRecord> = emptyList(),
    val skills: List<SkillRecord> = emptyList(),
    val plugins: List<PluginRecord> = emptyList(),
    val quickPrompts: List<QuickPromptRecord> = emptyList(),
    val siteAdapterOverrides: List<SiteAdapterConfig> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val cookieVault: Map<String, List<CookieSpec>> = emptyMap()
)

@Serializable
data class LegacyChromeAccount(
    val alias: String,
    val note: String = "",
    val savedAt: Long = System.currentTimeMillis(),
    val cookies: List<CookieSpec> = emptyList()
)

data class AccountQuotaEval(
    val depleted: Boolean,
    val stickyOk: Boolean,
    val tier: Int,
    val effectiveUsedPercent: Int
)

data class ParsedMentions(
    val mentionAll: Boolean,
    val keys: List<MemberKey>,
    val channels: List<String>
)
