package com.lucaisgrowing.museswitcher.data

import android.content.Context
import com.lucaisgrowing.museswitcher.model.*
import com.lucaisgrowing.museswitcher.network.ExternalTransport
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.io.File
import java.io.IOException

class StoreRepository(
    private val storeFile: File
) {
    constructor(context: Context) : this(File(context.filesDir, "muse-store.json"))

    private val lock = Any()

    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = true
            isLenient = true
        }

        val compactJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = false
            isLenient = true
        }

        fun defaultQuickPrompts(): List<QuickPromptRecord> = listOf(
            QuickPromptRecord(
                id = "qp-summary",
                label = "总结要点",
                content = "请将以上内容提炼为 3~5 条核心结论，并列出下一步行动建议。"
            ),
            QuickPromptRecord(
                id = "qp-verify",
                label = "核查来源",
                content = "请核查上述结论的关键事实、数据与原始来源，标注存疑之处。"
            ),
            QuickPromptRecord(
                id = "qp-table",
                label = "转成表格",
                content = "请将以上信息整理成结构清晰的 Markdown 对比表格，突出核心差异。"
            ),
            QuickPromptRecord(
                id = "qp-deep",
                label = "继续深入",
                content = "请基于刚才的结论继续深入分析底层原因、潜在风险与可执行方案。"
            )
        )

        fun defaultSkills(ts: Long = System.currentTimeMillis()): List<SkillRecord> = listOf(
            SkillRecord(
                id = "preset-concise-zh",
                name = "极致简洁中文",
                slug = "concise",
                description = "约束回复直接给结论和关键点，禁止寒暄和铺垫。",
                category = "通用",
                content = "统一使用简体中文回复；直接给结论、关键依据和可执行方案，禁止客套和冗余铺垫。",
                enabled = true,
                scope = SkillScope.GLOBAL,
                updatedAtMs = ts
            ),
            SkillRecord(
                id = "preset-arch-review",
                name = "架构与风险评审",
                slug = "arch-review",
                description = "从稳定性、边界情况、安全性和性能四个维度输出意见。",
                category = "工程",
                content = "分析技术方案时优先检查边界情况、并发竞争、权限安全与资源占用，明确指出取舍、潜在风险和可落地的修复建议。",
                enabled = false,
                scope = SkillScope.GLOBAL,
                updatedAtMs = ts
            ),
            SkillRecord(
                id = "preset-fact-check",
                name = "交叉事实核查",
                slug = "fact-check",
                description = "要求先指出前序发言或前提中的漏洞，再补充新结论。",
                category = "评审",
                content = "若共享上下文或前序成员发言存在事实错误、逻辑矛盾、假设漏洞或遗漏，请先逐条指出并修正，再给出补充判断。",
                enabled = false,
                scope = SkillScope.GROUP_CHAT,
                updatedAtMs = ts
            ),
            SkillRecord(
                id = "preset-deep-research",
                name = "深度调研报告",
                slug = "research",
                description = "结构化输出背景、多维对比表、核心结论与来源标注。",
                category = "调研",
                content = "请以结构化调研报告格式回答：1) 核心结论摘要（3条以内）；2) 关键维度对比表；3) 风险与盲区；4) 推荐下一步行动。",
                enabled = false,
                scope = SkillScope.GLOBAL,
                updatedAtMs = ts
            ),
            SkillRecord(
                id = "preset-code-refactor",
                name = "代码重构专家",
                slug = "refactor",
                description = "聚焦可读性、模块化、类型安全与最小变更原则。",
                category = "工程",
                content = "审查或重构代码时遵循最小变更原则：优先消除隐蔽 bug、边界漏洞和重复逻辑，保持接口向后兼容，并附上关键改动说明与测试建议。",
                enabled = false,
                scope = SkillScope.MUSE_CHAT,
                updatedAtMs = ts
            )
        )

        fun defaultBuiltinPlugins(ts: Long = System.currentTimeMillis()): List<PluginRecord> = listOf(
            PluginRecord(
                id = "builtin-auto-approve",
                name = "工具权限自动审批",
                version = "1.0.0",
                description = "自动识别 Muse 页面中的工具/命令单次授权弹窗并点击「允许」，严格拦截删除、退出登录、支付、改密等高危操作。",
                author = "Muse Switcher",
                builtin = true,
                enabled = false,
                category = "automation",
                config = mapOf(
                    "preferSingleAllow" to JsonPrimitive(true),
                    "cooldownMs" to JsonPrimitive(4000),
                    "extraDangerKeywords" to JsonPrimitive("")
                ),
                updatedAtMs = ts
            ),
            PluginRecord(
                id = "builtin-quick-skill-palette",
                name = "页内 Skill 快捷指令 (/slash)",
                version = "1.0.0",
                description = "在 Muse 对话框中输入 / 触发全局 Skill 与插件快捷指令补全，一键展开技能模板，并支持顶栏快捷注入。",
                author = "Muse Switcher",
                builtin = true,
                enabled = true,
                category = "prompt",
                config = mapOf("triggerPrefix" to JsonPrimitive("/")),
                slashCommands = listOf(
                    PluginSlashCommand(
                        command = "summary",
                        title = "总结要点",
                        description = "将当前内容提炼为 3-5 条核心结论",
                        template = "请将以下内容提炼为 3~5 条核心结论，并列出待办事项：\n\n{{input}}"
                    ),
                    PluginSlashCommand(
                        command = "translate",
                        title = "中英互译（信达雅）",
                        description = "自动识别语言并给出自然流畅的译文",
                        template = "请将以下内容自然流畅地翻译（中文翻英文，其他语言翻简体中文），保留术语准确性：\n\n{{input}}"
                    )
                ),
                updatedAtMs = ts
            ),
            PluginRecord(
                id = "builtin-conversation-exporter",
                name = "Muse 对话导出 Markdown",
                version = "1.0.0",
                description = "一键提取当前 Muse 会话的完整消息记录，导出为结构化 Markdown 文件。",
                author = "Muse Switcher",
                builtin = true,
                enabled = true,
                category = "automation",
                config = mapOf("includeTimestamp" to JsonPrimitive(true)),
                updatedAtMs = ts
            ),
            PluginRecord(
                id = "builtin-custom-theme-css",
                name = "Muse 页面布局与样式增强",
                version = "1.0.0",
                description = "向 Muse 页面安全注入自定义 CSS（如宽屏对话、紧凑排版、隐藏冗余横幅等）。",
                author = "Muse Switcher",
                builtin = true,
                enabled = false,
                category = "ui",
                config = mapOf("wideChat" to JsonPrimitive(true)),
                customCss = "/* Muse 宽屏阅读增强 */\nmain [class*='max-w-'] { max-width: 1080px !important; }",
                updatedAtMs = ts
            ),
            PluginRecord(
                id = "builtin-quota-keepalive",
                name = "后台保活与额度自动巡检",
                version = "1.0.0",
                description = "定时检测已登录 Muse 账号的会话有效性与订阅/额外额度，支持后台预热秒切与可选同代理隔离。",
                author = "Muse Switcher",
                builtin = true,
                enabled = true,
                category = "automation",
                config = mapOf(
                    "intervalMins" to JsonPrimitive(15),
                    "isolateSameProxy" to JsonPrimitive(false)
                ),
                updatedAtMs = ts
            )
        )

        fun ensureBuiltinPlugins(existing: List<PluginRecord>): List<PluginRecord> {
            val defaults = defaultBuiltinPlugins()
            val byId = existing.associateBy { it.id }.toMutableMap()
            val out = mutableListOf<PluginRecord>()
            for (def in defaults) {
                val prev = byId.remove(def.id)
                if (prev != null) {
                    val mergedConfig = def.config.toMutableMap()
                    mergedConfig.putAll(prev.config)
                    out.add(prev.copy(builtin = true, config = mergedConfig))
                } else {
                    out.add(def)
                }
            }
            existing.filter { !it.builtin }.forEach { out.add(it) }
            return out
        }

        fun builtinSiteAdapters(): List<SiteAdapterConfig> = listOf(
            SiteAdapterConfig(
                id = "muse",
                name = "Muse · Meta",
                hostPatterns = listOf("muse.ai", "*.muse.ai"),
                composerSelectors = listOf(
                    "textarea[placeholder*=\"消息\"]",
                    "textarea[placeholder*=\"Message\" i]",
                    "textarea"
                ),
                sendButtonSelectors = listOf(
                    "button[aria-label*=\"发送\"]",
                    "button[title*=\"发送\"]",
                    "button[aria-label*=\"Send\" i]",
                    "button[type=\"submit\"]"
                ),
                stopButtonSelectors = listOf(
                    "button[aria-label*=\"停止\"]",
                    "button[aria-label*=\"Stop\" i]",
                    "button[data-testid*=\"stop\" i]"
                ),
                messageListSelectors = listOf("[data-testid=\"message-list\"]"),
                assistantMessageSelectors = listOf(
                    "[data-message-author-role=\"assistant\"]",
                    "[data-testid*=\"assistant\" i]"
                ),
                newChatSelectors = listOf(
                    "button[aria-label*=\"新对话\"]",
                    "button[aria-label*=\"New chat\" i]",
                    "a[aria-label*=\"New chat\" i]"
                ),
                newChatUrl = "https://muse.ai/",
                threadUrlPatterns = listOf("/c/", "/chat/", "/thread/", "/s/"),
                transientStatusWords = listOf(
                    "正在预热", "预热中", "空闲中", "已连接", "连接中", "正在连接", "仍在发送中", "发送中",
                    "努力工作中", "工作中", "努力思考中", "检索中", "正在检索", "正在回复", "回复中",
                    "正在分析", "分析中", "正在查询", "查询中", "正在处理", "处理中", "正在生成", "生成中",
                    "正在准备", "准备中", "搜索中", "正在搜索", "正在搜索网页", "正在联网搜索",
                    "Researching channels", "Researching", "Searching", "加载中", "待命中"
                ),
                chatApiPatterns = listOf("/api/", "/events", "/chat", "/view"),
                preferEnterSubmit = false,
                asyncAgent = true
            ),
            SiteAdapterConfig(
                id = "generic",
                name = "通用适配兜底",
                hostPatterns = listOf("*"),
                composerSelectors = listOf("textarea", "[contenteditable=\"true\"]", "[role=\"textbox\"]"),
                sendButtonSelectors = listOf(
                    "button[data-testid*=\"send\" i]",
                    "button[aria-label*=\"Send\" i]",
                    "button[aria-label*=\"发送\"]",
                    "button[type=\"submit\"]"
                ),
                stopButtonSelectors = listOf(
                    "button[aria-label*=\"Stop\" i]",
                    "button[aria-label*=\"停止\"]",
                    "button[data-testid*=\"stop\" i]",
                    "[aria-busy=\"true\"]"
                ),
                messageListSelectors = listOf(
                    "[data-testid=\"message-list\"]",
                    "[data-testid*=\"chat-messages\" i]",
                    "[data-testid*=\"message-feed\" i]"
                ),
                assistantMessageSelectors = listOf(
                    "[data-message-author-role=\"assistant\"]",
                    "[data-role=\"assistant\"]",
                    "[data-testid*=\"assistant\" i]"
                ),
                newChatSelectors = listOf(
                    "button[aria-label*=\"New chat\" i]",
                    "button[aria-label*=\"新对话\"]",
                    "button[aria-label*=\"新建\"]"
                ),
                newChatUrl = null,
                threadUrlPatterns = listOf("/c/", "/chat/", "/app/", "/s/", "cid="),
                transientStatusWords = emptyList(),
                chatApiPatterns = listOf("/api/", "/chat", "/conversation", "/completion", "/generate", "/stream"),
                preferEnterSubmit = false,
                asyncAgent = false
            )
        )

        fun hostMatchesPattern(host: String, pattern: String): Boolean {
            val h = host.trim().lowercase()
            val p = pattern.trim().lowercase()
            if (p.isEmpty()) return false
            if (p == "*") return true
            if (p.startsWith("*.")) {
                val suffix = p.drop(2)
                return h == suffix || h.endsWith(".$suffix")
            }
            return h == p
        }

        fun parseSiteAdapterOverrides(rawJson: String): List<SiteAdapterConfig> {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return emptyList()
            val root = try {
                json.parseToJsonElement(trimmed)
            } catch (e: Exception) {
                throw IllegalArgumentException("站点适配 JSON 语法错误: ${e.message}")
            }
            val arr: JsonArray = when (root) {
                is JsonArray -> root
                is JsonObject -> root["adapters"] as? JsonArray
                    ?: throw IllegalArgumentException("站点适配 JSON 必须是数组或包含 adapters 数组的对象")
                else -> throw IllegalArgumentException("站点适配 JSON 必须是数组或包含 adapters 数组的对象")
            }

            return arr.map { item ->
                val obj = item as? JsonObject
                    ?: throw IllegalArgumentException("站点适配规则条目必须是对象")
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (id.isEmpty() || name.isEmpty()) {
                    throw IllegalArgumentException("每个站点适配规则都必须包含非空的 id 和 name")
                }
                fun strList(key: String): List<String> {
                    val el = obj[key] as? JsonArray ?: return emptyList()
                    return el.mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }.filter { it.isNotEmpty() }
                }
                val hostPatterns = strList("hostPatterns")
                if (hostPatterns.isEmpty()) {
                    throw IllegalArgumentException("站点规则「$id」至少需要一个 hostPatterns")
                }
                SiteAdapterConfig(
                    id = id,
                    name = name,
                    hostPatterns = hostPatterns,
                    composerSelectors = strList("composerSelectors"),
                    sendButtonSelectors = strList("sendButtonSelectors"),
                    stopButtonSelectors = strList("stopButtonSelectors"),
                    messageListSelectors = strList("messageListSelectors"),
                    assistantMessageSelectors = strList("assistantMessageSelectors"),
                    newChatSelectors = strList("newChatSelectors"),
                    newChatUrl = obj["newChatUrl"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() },
                    threadUrlPatterns = strList("threadUrlPatterns"),
                    transientStatusWords = strList("transientStatusWords"),
                    chatApiPatterns = strList("chatApiPatterns"),
                    preferEnterSubmit = obj["preferEnterSubmit"]?.jsonPrimitive?.booleanOrNull ?: false,
                    asyncAgent = obj["asyncAgent"]?.jsonPrimitive?.booleanOrNull ?: false
                )
            }
        }

        fun mergeSiteAdapters(overrides: List<SiteAdapterConfig>): List<SiteAdapterConfig> {
            val result = builtinSiteAdapters().toMutableList()
            for (ov in overrides) {
                val idx = result.indexOfFirst { it.id == ov.id }
                if (idx >= 0) {
                    result[idx] = ov
                } else {
                    val genericIdx = result.indexOfFirst { it.id == "generic" }
                    if (genericIdx >= 0) result.add(genericIdx, ov) else result.add(ov)
                }
            }
            return result
        }

        fun reorderAccountsByIds(
            accounts: List<MuseAccountRecord>,
            orderedIds: List<String>
        ): List<MuseAccountRecord> {
            if (accounts.size <= 1 || orderedIds.isEmpty()) return accounts
            val byId = accounts.associateBy { it.id }
            val seen = LinkedHashSet<String>(accounts.size)
            val reordered = ArrayList<MuseAccountRecord>(accounts.size)
            for (id in orderedIds) {
                if (seen.add(id)) {
                    byId[id]?.let { reordered.add(it) }
                }
            }
            for (acc in accounts) {
                if (seen.add(acc.id)) {
                    reordered.add(acc)
                }
            }
            return reordered
        }

        fun resolveAdapterForHost(overrides: List<SiteAdapterConfig>, host: String): SiteAdapterConfig {
            val adapters = mergeSiteAdapters(overrides)
            for (adapter in adapters) {
                if (adapter.id == "generic") continue
                if (adapter.hostPatterns.any { hostMatchesPattern(host, it) }) {
                    return adapter
                }
            }
            return adapters.firstOrNull { it.id == "generic" } ?: builtinSiteAdapters().last()
        }
    }

    fun load(): MuseStoreFile = synchronized(lock) {
        if (!storeFile.exists()) {
            return createDefaultStore()
        }
        return try {
            val raw = storeFile.readText(Charsets.UTF_8)
            val parsed = json.decodeFromString<MuseStoreFile>(raw)
            normalizeStore(parsed)
        } catch (_: Exception) {
            createDefaultStore()
        }
    }

    fun save(store: MuseStoreFile) = synchronized(lock) {
        val parent = storeFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val normalized = normalizeStore(store)
        val serialized = json.encodeToString(normalized)
        val tmpFile = File(storeFile.parentFile, "${storeFile.name}.tmp")
        tmpFile.writeText(serialized, Charsets.UTF_8)
        if (storeFile.exists() && !storeFile.delete()) {
            // Fallback: try renameTo directly (POSIX renameTo replaces atomically)
        }
        if (!tmpFile.renameTo(storeFile)) {
            // Secondary fallback if renameTo fails on some filesystems
            tmpFile.copyTo(storeFile, overwrite = true)
            if (!tmpFile.delete()) {
                tmpFile.deleteOnExit()
            }
            if (!storeFile.exists()) {
                throw IOException("无法写入存储文件：${storeFile.absolutePath}")
            }
        }
    }

    private fun createDefaultStore(): MuseStoreFile {
        val ts = System.currentTimeMillis()
        return MuseStoreFile(
            version = 1,
            accounts = emptyList(),
            lastActiveAccountId = null,
            groupChats = emptyList(),
            activeGroupId = null,
            externalAgents = emptyList(),
            skills = defaultSkills(ts),
            plugins = defaultBuiltinPlugins(ts),
            quickPrompts = defaultQuickPrompts(),
            siteAdapterOverrides = emptyList(),
            settings = AppSettings(),
            cookieVault = emptyMap()
        )
    }

    private fun normalizeStore(store: MuseStoreFile): MuseStoreFile {
        val plugins = ensureBuiltinPlugins(store.plugins)
        val quickPrompts = store.quickPrompts.ifEmpty { defaultQuickPrompts() }
        val skills = store.skills.ifEmpty { defaultSkills() }
        val cleanWebdav = ExternalTransport.sanitizeWebDavConfig(store.settings.webdav)
        return store.copy(
            plugins = plugins,
            quickPrompts = quickPrompts,
            skills = skills,
            settings = store.settings.copy(webdav = cleanWebdav)
        )
    }
}
