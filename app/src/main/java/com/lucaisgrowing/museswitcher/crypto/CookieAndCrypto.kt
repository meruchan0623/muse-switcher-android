package com.lucaisgrowing.museswitcher.crypto

import com.lucaisgrowing.museswitcher.data.StoreRepository
import com.lucaisgrowing.museswitcher.model.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object CookieAndCrypto {

    private const val BACKUP_FORMAT = "muse-switcher-backup-v1"
    private const val BACKUP_KDF = "pbkdf2-sha256"
    private const val PBKDF2_ITERATIONS = 120_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val TAG_BYTES = 16

    val MUSE_ALLOWED_COOKIE_DOMAINS: List<String> = listOf(
        "muse.ai", "meta.com", "meta.ai", "metaaiusercontent.com", "ecto1usercontent.com",
        "meta-agents-apps.workers.dev", "facebook.com", "fbsbx.com", "fbcdn.net", "fb.com",
        "instagram.com", "cdninstagram.com", "appleid.apple.com", "idmsa.apple.com"
    )

    private val secureRandom = SecureRandom()
    private val json = StoreRepository.json

    // MARK: - Domain Matching

    fun hostMatchesDomain(host: String, domain: String): Boolean {
        val h = host.trim().trimStart('.').lowercase()
        val d = domain.trim().trimStart('.').lowercase()
        if (h.isEmpty() || d.isEmpty()) return false
        return h == d || h.endsWith(".$d")
    }

    fun isMuseAllowedCookieDomain(domain: String): Boolean {
        return MUSE_ALLOWED_COOKIE_DOMAINS.any { hostMatchesDomain(domain, it) }
    }

    // MARK: - Cookie Parsing & Export

    fun parseCookieInput(
        rawText: String,
        defaultDomain: String = ".muse.ai",
        nowSec: Double = System.currentTimeMillis() / 1000.0
    ): List<CookieSpec> {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            throw IllegalArgumentException("Cookie 内容为空")
        }

        val rawSpecs = mutableListOf<CookieSpec>()

        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            val root = try {
                json.parseToJsonElement(trimmed)
            } catch (_: Exception) {
                throw IllegalArgumentException("Cookie JSON 语法无效，请检查粘贴内容")
            }
            val arr: JsonArray = when (root) {
                is JsonArray -> root
                is JsonObject -> root["cookies"] as? JsonArray
                    ?: throw IllegalArgumentException("JSON 必须是 Cookie 数组或包含 cookies 数组的对象")
                else -> throw IllegalArgumentException("JSON 必须是 Cookie 数组或包含 cookies 数组的对象")
            }
            for (el in arr) {
                val item = el as? JsonObject ?: continue
                val name = item["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.isEmpty()) continue
                val value = item["value"]?.jsonPrimitive?.contentOrNull ?: ""
                var domain = item["domain"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (domain.isEmpty()) {
                    val urlStr = item["url"]?.jsonPrimitive?.contentOrNull
                    if (!urlStr.isNullOrBlank()) {
                        domain = runCatching { URI(urlStr).host }.getOrNull().orEmpty()
                    }
                }
                if (domain.isEmpty()) domain = defaultDomain
                val rawPath = item["path"]?.jsonPrimitive?.contentOrNull ?: "/"
                val path = if (name.startsWith("__Host-")) "/" else if (rawPath.startsWith("/")) rawPath else "/"

                var exp: Double? = null
                for (k in listOf("expirationDate", "expires", "expiry")) {
                    val n = item[k]?.jsonPrimitive?.doubleOrNull
                    if (n != null && n > 0) {
                        exp = if (n > 1e11) n / 1000.0 else n
                        break
                    }
                }
                val hostOnly = item["hostOnly"]?.jsonPrimitive?.booleanOrNull ?: name.startsWith("__Host-")
                val cleanDomain = if (hostOnly) domain.trimStart('.') else domain
                val secure = (item["secure"]?.jsonPrimitive?.booleanOrNull ?: false) ||
                    name.startsWith("__Host-") || name.startsWith("__Secure-")
                val httpOnly = item["httpOnly"]?.jsonPrimitive?.booleanOrNull ?: false
                val sameSite = (item["sameSite"]?.jsonPrimitive?.contentOrNull ?: "unspecified").lowercase()
                val session = (item["session"]?.jsonPrimitive?.booleanOrNull ?: false) || exp == null

                rawSpecs.add(
                    CookieSpec(
                        name = name,
                        value = value,
                        domain = cleanDomain,
                        path = path,
                        secure = secure,
                        httpOnly = httpOnly,
                        sameSite = sameSite,
                        expirationDate = exp,
                        hostOnly = hostOnly,
                        session = session
                    )
                )
            }
        } else if (trimmed.contains("\t") && trimmed.lines().any { line ->
                val s = line.replace(Regex("^#HttpOnly_", RegexOption.IGNORE_CASE), "")
                !s.startsWith("#") && s.split("\t").size >= 7
            }
        ) {
            for (rawLine in trimmed.lines()) {
                val line = rawLine.trim()
                if (line.isEmpty()) continue
                val isHttpOnly = line.lowercase().startsWith("#httponly_")
                if (line.startsWith("#") && !isHttpOnly) continue
                val body = if (isHttpOnly) line.drop(10) else line
                val parts = body.split("\t")
                if (parts.size < 7) continue
                val name = parts[5].trim()
                if (name.isEmpty()) continue
                val value = parts.drop(6).joinToString("\t")
                val includeSub = parts[1].trim().equals("TRUE", ignoreCase = true)
                val rawDom = parts[0].trim()
                val hostOnly = name.startsWith("__Host-") || (!includeSub && !rawDom.startsWith("."))
                val domain = if (hostOnly) rawDom.trimStart('.') else rawDom
                val expVal = parts[4].trim().toDoubleOrNull()
                val exp = if (expVal != null && expVal > 0) {
                    if (expVal > 1e11) expVal / 1000.0 else expVal
                } else {
                    null
                }
                val rawPath = parts[2].trim()
                val path = if (name.startsWith("__Host-")) "/" else if (rawPath.isEmpty()) "/" else rawPath
                val secure = parts[3].trim().equals("TRUE", ignoreCase = true) ||
                    name.startsWith("__Host-") || name.startsWith("__Secure-")

                rawSpecs.add(
                    CookieSpec(
                        name = name,
                        value = value,
                        domain = domain,
                        path = path,
                        secure = secure,
                        httpOnly = isHttpOnly,
                        sameSite = "lax",
                        expirationDate = exp,
                        hostOnly = hostOnly,
                        session = exp == null
                    )
                )
            }
        } else {
            var cleaned = trimmed
            if (cleaned.lowercase().startsWith("cookie:")) {
                cleaned = cleaned.drop(7)
            }
            cleaned = cleaned.replace("\r\n", "; ").replace("\n", "; ")
            for (seg in cleaned.split(";")) {
                val s = seg.trim()
                val eq = s.indexOf('=')
                if (eq <= 0) continue
                val name = s.substring(0, eq).trim()
                val value = s.substring(eq + 1).trim()
                if (name.isEmpty()) continue
                val isHost = name.startsWith("__Host-")
                rawSpecs.add(
                    CookieSpec(
                        name = name,
                        value = value,
                        domain = if (isHost) defaultDomain.trimStart('.') else defaultDomain,
                        path = "/",
                        secure = true,
                        httpOnly = false,
                        sameSite = "lax",
                        expirationDate = null,
                        hostOnly = isHost,
                        session = true
                    )
                )
            }
        }

        var skippedOutOfScope = 0
        var skippedExpired = 0
        val dedup = LinkedHashMap<String, CookieSpec>()
        for (spec in rawSpecs) {
            if (!isMuseAllowedCookieDomain(spec.domain)) {
                skippedOutOfScope++
                continue
            }
            val exp = spec.expirationDate
            if (exp != null && exp <= nowSec) {
                skippedExpired++
                continue
            }
            val key = "${spec.domain.lowercase()}|${spec.path}|${spec.name}"
            dedup[key] = spec
        }

        val cookies = dedup.values.toList()
        if (cookies.isEmpty()) {
            if (skippedOutOfScope > 0) {
                throw IllegalArgumentException("未找到属于 muse.ai / meta.com 域名的有效 Cookie（已过滤 $skippedOutOfScope 个其他站点 Cookie）")
            }
            if (skippedExpired > 0) {
                throw IllegalArgumentException("解析到的 $skippedExpired 个 Cookie 均已过期，请重新导出")
            }
            throw IllegalArgumentException("未能解析出有效 Cookie，支持 JSON、Netscape cookies.txt 或 Cookie 请求头")
        }
        return cookies
    }

    fun formatCookiesAsJson(cookies: List<CookieSpec>): String {
        return json.encodeToString(cookies)
    }

    fun formatCookiesAsNetscape(cookies: List<CookieSpec>): String {
        val lines = mutableListOf("# Netscape HTTP Cookie File", "# Exported by Muse Switcher")
        for (c in cookies) {
            val prefix = if (c.httpOnly) "#HttpOnly_" else ""
            val includeSub = if (c.hostOnly != true && c.domain.startsWith(".")) "TRUE" else "FALSE"
            val secure = if (c.secure) "TRUE" else "FALSE"
            val exp = c.expirationDate?.toLong()?.toString() ?: "0"
            lines.add("$prefix${c.domain}\t$includeSub\t${c.path}\t$secure\t$exp\t${c.name}\t${c.value}")
        }
        return lines.joinToString("\n")
    }

    fun formatCookiesAsHeader(cookies: List<CookieSpec>, targetHost: String = "muse.ai"): String {
        val matched = cookies.filter { hostMatchesDomain(targetHost, it.domain) }
        val list = matched.ifEmpty { cookies }
        return list.joinToString("; ") { "${it.name}=${it.value}" }
    }

    fun exportCookies(cookies: List<CookieSpec>, format: String, targetHost: String = "muse.ai"): String {
        return when (format.lowercase()) {
            "netscape", "txt", "cookies.txt" -> formatCookiesAsNetscape(cookies)
            "header", "cookie" -> formatCookiesAsHeader(cookies, targetHost)
            else -> formatCookiesAsJson(cookies)
        }
    }

    // MARK: - Expiry Summary & Email Hint

    private val noiseExact = setOf(
        "_ga", "_gid", "_gat", "_fbp", "_fbc", "_ttclid", "_uetsid", "_uetvid", "_clck", "_clsk",
        "__cf_bm", "cf_clearance", "__cfduid", "_cfuvid", "__cflb", "ak_bmsc", "bm_sz", "bm_sv",
        "_abck", "aws-waf-token", "hubspotutk", "_rdt_uuid", "_pin_unauth", "muc_ads",
        "locale", "lang", "theme", "color_scheme", "tz", "timezone", "dpr", "wd", "viewport",
        "datr", "sb", "fr", "oai-did", "device_id", "did", "client_id", "guest_id", "anon_id"
    )
    private val noisePrefixes = listOf(
        "_ga_", "_gid_", "_gat_", "_gcl_", "_hj", "_pk_", "_ym_", "_dd_s",
        "ajs_", "amplitude_", "mp_", "ph_", "intercom-", "__hs", "__cf", "cf_",
        "incap_ses_", "visid_incap_"
    )
    private val noiseSubstrings = listOf(
        "csrf", "xsrf", "analytics", "telemetry", "sentry", "datadog", "intercom"
    )
    private val authKeywords = listOf(
        "session", "sess", "token", "auth", "jwt", "refresh", "oauth", "oidc", "sso", "login", "credential", "bearer"
    )

    private fun isNoiseCookieName(name: String): Boolean {
        val lower = name.trim().lowercase()
        if (lower.isEmpty()) return true
        if (noiseExact.contains(lower)) return true
        if (noisePrefixes.any { lower.startsWith(it) }) return true
        return noiseSubstrings.any { lower.contains(it) }
    }

    private fun isAuthCookieName(name: String): Boolean {
        val lower = name.trim().lowercase()
        if (authKeywords.any { lower.contains(it) }) return true
        return lower in setOf("sid", "c_user", "xs") ||
            lower.endsWith(".sid") || lower.endsWith("_sid") || lower.endsWith("-sid") ||
            lower.startsWith("__secure-") || lower.startsWith("__host-")
    }

    fun summarizeCookieExpiry(
        cookies: List<CookieSpec>,
        nowMs: Long = System.currentTimeMillis()
    ): CookieExpirySummary {
        data class ValidEntry(val httpOnly: Boolean, val auth: Boolean, val expMs: Long?)

        val valid = mutableListOf<ValidEntry>()
        for (c in cookies) {
            if (isNoiseCookieName(c.name)) continue
            val expMs = if (c.session == true || c.expirationDate == null) null else (c.expirationDate * 1000.0).toLong()
            if (expMs != null && expMs <= nowMs) continue
            valid.add(ValidEntry(c.httpOnly, isAuthCookieName(c.name), expMs))
        }
        if (valid.isEmpty()) return CookieExpirySummary(expiresAtMs = null, sessionOnly = false)

        fun pickTimed(pred: (ValidEntry) -> Boolean): CookieExpirySummary? {
            var maxExp: Long? = null
            for (v in valid) {
                if (pred(v) && v.expMs != null) {
                    maxExp = if (maxExp == null) v.expMs else maxOf(maxExp, v.expMs)
                }
            }
            return maxExp?.let { CookieExpirySummary(expiresAtMs = it, sessionOnly = false) }
        }

        return pickTimed { it.httpOnly && it.auth }
            ?: pickTimed { it.auth }
            ?: pickTimed { it.httpOnly }
            ?: pickTimed { true }
            ?: CookieExpirySummary(expiresAtMs = null, sessionOnly = true)
    }

    private val emailRegex = Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")
    private val badEmailPrefixRegex = Regex(
        "^(support|privacy|help|legal|press|noreply|no-reply|info|security|contact|abuse|feedback|sales|terms|hello|team|admin)@",
        RegexOption.IGNORE_CASE
    )
    private val emailKeys = setOf(
        "email", "user_email", "userEmail", "contact_email", "contactEmail",
        "primary_email", "primaryEmail", "email_address", "emailAddress",
        "billing_email", "billingEmail", "customer_email", "customerEmail",
        "login_email", "loginEmail", "account_email", "accountEmail",
        "verified_email", "verifiedEmail", "display_label", "displayLabel",
        "contact_point", "contactPoint", "sub", "preferred_username", "upn"
    )

    fun extractEmailHintFromCookies(cookies: List<CookieSpec>): String? {
        val candidates = mutableListOf<String>()

        fun scan(s: String) {
            if (!s.contains("@")) return
            for (m in emailRegex.findAll(s)) {
                val email = m.value.lowercase()
                if (email.endsWith("@example.com") || email.endsWith("@sentry.io")) continue
                if (badEmailPrefixRegex.containsMatchIn(email)) continue
                if (!candidates.contains(email)) candidates.add(email)
            }
        }

        fun scanJson(el: JsonElement, depth: Int) {
            if (depth > 6) return
            when (el) {
                is JsonObject -> {
                    for ((k, v) in el) {
                        if (k in emailKeys && v is JsonPrimitive && v.isString) {
                            scan(v.content)
                        } else if (v is JsonObject || v is JsonArray) {
                            scanJson(v, depth + 1)
                        }
                    }
                }
                is JsonArray -> {
                    for (item in el.take(20)) {
                        scanJson(item, depth + 1)
                    }
                }
                else -> Unit
            }
        }

        for (c in cookies) {
            val dec = runCatching { URLDecoder.decode(c.value, StandardCharsets.UTF_8.name()) }.getOrDefault(c.value)
            scan(c.value)
            if (dec != c.value) scan(dec)
            val trimmed = dec.trim()
            val dotParts = trimmed.split(".")
            val segs = when {
                dotParts.size >= 3 -> listOf(dotParts[1], dotParts[2])
                !trimmed.contains(".") -> listOf(trimmed)
                else -> emptyList()
            }
            for (seg in segs) {
                if (seg.length !in 12..8192) continue
                var b64 = seg.replace('-', '+').replace('_', '/')
                val rem = b64.length % 4
                if (rem > 0) b64 += "=".repeat(4 - rem)
                val data = runCatching { Base64.getDecoder().decode(b64) }.getOrNull() ?: continue
                val txt = data.toString(StandardCharsets.UTF_8)
                val parsed = runCatching { json.parseToJsonElement(txt) }.getOrNull()
                if (parsed != null) {
                    scanJson(parsed, 0)
                } else if (txt.contains("@")) {
                    scan(txt)
                }
            }
        }

        return candidates.firstOrNull {
            !it.endsWith("@muse.ai") && !it.endsWith("@meta.com") && !it.endsWith("@facebook.com")
        } ?: candidates.firstOrNull()
    }

    // MARK: - SKILL.md Parser & Serializer

    fun slugifySkillName(name: String): String {
        val lower = name.trim().lowercase()
        val replaced = lower.replace(Regex("[^a-z0-9\\u4e00-\\u9fa5_-]+"), "-").trim('-')
        return if (replaced.isEmpty()) "skill" else replaced.take(32)
    }

    fun parseSkillMarkdown(
        raw: String,
        fallbackName: String = "未命名技能",
        sourcePath: String? = null
    ): SkillRecord {
        val text = raw.replace("\uFEFF", "").trim()
        if (text.isEmpty()) {
            throw IllegalArgumentException("SKILL.md 内容为空")
        }

        val fm = mutableMapOf<String, String>()
        var body = text

        if (text.startsWith("---")) {
            val lines = text.lines()
            val endIdx = lines.drop(1).indexOfFirst { it.trim() == "---" }.let { if (it >= 0) it + 1 else -1 }
            if (endIdx > 0) {
                for (line in lines.subList(1, endIdx)) {
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val k = line.substring(0, colon).trim().lowercase()
                        var v = line.substring(colon + 1).trim()
                        if ((v.startsWith("\"") && v.endsWith("\"") && v.length >= 2) ||
                            (v.startsWith("'") && v.endsWith("'") && v.length >= 2)
                        ) {
                            v = v.substring(1, v.length - 1)
                        }
                        fm[k] = v
                    }
                }
                body = lines.drop(endIdx + 1).joinToString("\n").trim()
            }
        }

        var name = fm["name"]?.trim().orEmpty()
        if (name.isEmpty()) {
            for (line in body.lines()) {
                val t = line.trim()
                if (t.startsWith("# ")) {
                    name = t.drop(2).trim()
                    break
                }
            }
        }
        if (name.isEmpty()) name = fallbackName
        name = name.take(48)
        if (body.isEmpty()) {
            throw IllegalArgumentException("技能「$name」缺少指令正文")
        }

        val scope = when (fm["scope"]?.lowercase()) {
            "muse_chat" -> SkillScope.MUSE_CHAT
            "group_chat" -> SkillScope.GROUP_CHAT
            else -> SkillScope.GLOBAL
        }

        return SkillRecord(
            id = UUID.randomUUID().toString().lowercase(),
            name = name,
            slug = slugifySkillName(fm["slug"] ?: name),
            description = (fm["description"] ?: "").take(160),
            category = (fm["category"] ?: "自定义").take(24),
            content = body.take(6000),
            enabled = fm["enabled"] != "false",
            scope = scope,
            sourcePath = sourcePath,
            pluginId = null,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun serializeSkillMarkdown(skill: SkillRecord): String {
        fun esc(s: String): String = s.replace("\n", " ").replace("\"", "\\\"")
        val scopeStr = when (skill.scope) {
            SkillScope.GLOBAL -> "global"
            SkillScope.MUSE_CHAT -> "muse_chat"
            SkillScope.GROUP_CHAT -> "group_chat"
        }
        return listOf(
            "---",
            "name: \"${esc(skill.name)}\"",
            "slug: \"${esc(skill.slug)}\"",
            "description: \"${esc(skill.description)}\"",
            "category: \"${esc(skill.category)}\"",
            "scope: \"$scopeStr\"",
            "enabled: ${if (skill.enabled) "true" else "false"}",
            "---",
            "",
            skill.content.trim(),
            ""
        ).joinToString("\n")
    }

    // MARK: - Custom Plugin Manifest Validation

    fun validateCustomPluginManifest(rawJson: String): PluginRecord {
        val obj = try {
            json.parseToJsonElement(rawJson.trim()).jsonObject
        } catch (_: Exception) {
            throw IllegalArgumentException("插件 JSON 语法无效，必须是合法 JSON 对象")
        }
        val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (name.isEmpty()) throw IllegalArgumentException("插件缺少有效的 name 字段")

        val rawId = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val id = if (rawId.isNotEmpty() && !rawId.startsWith("builtin-")) {
            rawId.replace(Regex("[^a-zA-Z0-9._-]"), "-").take(48)
        } else {
            "plugin-${slugifySkillName(name)}-${UUID.randomUUID().toString().take(6).lowercase()}"
        }

        val customCss = obj["customCss"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

        val slashCommands = (obj["slashCommands"] as? JsonArray)?.mapNotNull { el ->
            val sc = el as? JsonObject ?: return@mapNotNull null
            val cmd = sc["command"]?.jsonPrimitive?.contentOrNull?.trim('/', ' ', '\t').orEmpty()
            val tpl = sc["template"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (cmd.isEmpty() || tpl.isEmpty()) return@mapNotNull null
            PluginSlashCommand(
                command = cmd.take(32),
                title = (sc["title"]?.jsonPrimitive?.contentOrNull ?: cmd).take(48),
                description = (sc["description"]?.jsonPrimitive?.contentOrNull ?: "").take(120),
                template = tpl.take(4000)
            )
        }.orEmpty()

        val webhooks = (obj["webhooks"] as? JsonArray)?.mapNotNull { el ->
            val wh = el as? JsonObject ?: return@mapNotNull null
            val wName = wh["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val wUrlStr = wh["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (wName.isEmpty() || wUrlStr.isEmpty()) return@mapNotNull null
            val parsed = runCatching { URI(wUrlStr) }.getOrNull()
            val host = parsed?.host?.lowercase()
            if (parsed == null || host.isNullOrEmpty()) {
                throw IllegalArgumentException("Webhook「$wName」URL 格式无效")
            }
            val scheme = parsed.scheme?.lowercase()
            val isLocal = scheme == "http" && host in setOf("localhost", "127.0.0.1", "::1")
            if (scheme != "https" && !isLocal) {
                throw IllegalArgumentException("Webhook「$wName」仅允许 https:// 或本机 http://localhost")
            }
            val headers = (wh["headers"] as? JsonObject)
                ?.mapNotNull { (k, v) -> v.jsonPrimitive.contentOrNull?.let { k to it } }
                ?.toMap()
                ?: emptyMap()
            val wId = wh["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }
                ?: "wh-${UUID.randomUUID().toString().take(8).lowercase()}"
            PluginWebhookAction(
                id = wId,
                name = wName.take(48),
                description = (wh["description"]?.jsonPrimitive?.contentOrNull ?: "").take(120),
                url = parsed.toString(),
                method = if (wh["method"]?.jsonPrimitive?.contentOrNull?.uppercase() == "GET") "GET" else "POST",
                headers = headers,
                bodyTemplate = wh["bodyTemplate"]?.jsonPrimitive?.contentOrNull
                    ?: "{\"input\": \"{{input}}\", \"account\": \"{{account}}\"}",
                insertMode = wh["insertMode"]?.jsonPrimitive?.contentOrNull ?: "append_composer"
            )
        }.orEmpty()

        val bundledSkills = (obj["bundledSkills"] as? JsonArray)?.mapNotNull { el ->
            val bs = el as? JsonObject ?: return@mapNotNull null
            val sName = bs["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val sContent = bs["content"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (sName.isEmpty() || sContent.isEmpty()) return@mapNotNull null
            BundledSkillDef(
                name = sName.take(48),
                slug = slugifySkillName(bs["slug"]?.jsonPrimitive?.contentOrNull ?: sName),
                description = (bs["description"]?.jsonPrimitive?.contentOrNull ?: "").take(160),
                category = bs["category"]?.jsonPrimitive?.contentOrNull ?: name,
                content = sContent.take(6000)
            )
        }.orEmpty()

        if (customCss == null && slashCommands.isEmpty() && webhooks.isEmpty() && bundledSkills.isEmpty()) {
            throw IllegalArgumentException("自定义插件至少需包含 customCss、slashCommands、webhooks 或 bundledSkills 之一")
        }

        return PluginRecord(
            id = id,
            name = name.take(48),
            version = obj["version"]?.jsonPrimitive?.contentOrNull ?: "1.0.0",
            description = (obj["description"]?.jsonPrimitive?.contentOrNull ?: "").take(240),
            author = obj["author"]?.jsonPrimitive?.contentOrNull ?: "自定义",
            builtin = false,
            enabled = obj["enabled"]?.jsonPrimitive?.booleanOrNull ?: true,
            category = obj["category"]?.jsonPrimitive?.contentOrNull ?: "bundle",
            config = emptyMap(),
            customCss = customCss,
            slashCommands = slashCommands,
            webhooks = webhooks,
            bundledSkills = bundledSkills,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    // MARK: - AES-256-GCM Backup (.musebackup / muse-switcher-backup-v1)

    private fun pbkdf2Sha256(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        val keyBytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(keyBytes, "AES")
    }

    fun encryptBackupPayload(payload: BackupPayload, passphrase: String): EncryptedBackupEnvelope {
        val pass = passphrase.trim()
        if (pass.length < 4) {
            throw IllegalArgumentException("加密口令长度至少需要 4 位")
        }

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val key = pbkdf2Sha256(pass, salt, PBKDF2_ITERATIONS)

        val plaintext = json.encodeToString(payload).toByteArray(StandardCharsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val combined = cipher.doFinal(plaintext)

        // Java Cipher AES/GCM appends the 16-byte authentication tag at the end of ciphertext
        val cipherLen = combined.size - TAG_BYTES
        val ciphertextBytes = combined.copyOfRange(0, cipherLen)
        val tagBytes = combined.copyOfRange(cipherLen, combined.size)

        val b64Enc = Base64.getEncoder()
        val cookieCount = payload.accountCookies.values.count { it.isNotEmpty() }

        return EncryptedBackupEnvelope(
            format = BACKUP_FORMAT,
            kdf = BACKUP_KDF,
            iterations = PBKDF2_ITERATIONS,
            salt = b64Enc.encodeToString(salt),
            iv = b64Enc.encodeToString(iv),
            tag = b64Enc.encodeToString(tagBytes),
            ciphertext = b64Enc.encodeToString(ciphertextBytes),
            exportedAtMs = payload.exportedAtMs,
            summary = EncryptedBackupSummary(
                accountCount = payload.accounts.size,
                cookieAccountCount = cookieCount,
                groupCount = payload.groupChats.size,
                skillCount = payload.skills.size,
                pluginCount = payload.plugins.count { !it.builtin }
            )
        )
    }

    fun encryptBackupBytes(payload: BackupPayload, passphrase: String): ByteArray {
        val env = encryptBackupPayload(payload, passphrase)
        return json.encodeToString(env).toByteArray(StandardCharsets.UTF_8)
    }

    fun decryptBackupEnvelope(rawBytes: ByteArray, passphrase: String): BackupPayload {
        val pass = passphrase.trim()
        if (pass.length < 4) {
            throw IllegalArgumentException("请输入至少 4 位解密口令")
        }
        val rawStr = rawBytes.toString(StandardCharsets.UTF_8)
        val env = try {
            json.decodeFromString<EncryptedBackupEnvelope>(rawStr)
        } catch (_: Exception) {
            throw IllegalArgumentException("不支持的备份文件格式（需要 .musebackup）")
        }
        if (env.format != BACKUP_FORMAT) {
            throw IllegalArgumentException("不支持的备份文件格式（需要 .musebackup）")
        }

        val b64Dec = Base64.getDecoder()
        val salt: ByteArray
        val iv: ByteArray
        val tag: ByteArray
        val ct: ByteArray
        try {
            salt = b64Dec.decode(env.salt)
            iv = b64Dec.decode(env.iv)
            tag = b64Dec.decode(env.tag)
            ct = b64Dec.decode(env.ciphertext)
        } catch (_: Exception) {
            throw IllegalArgumentException("备份文件数据损坏")
        }

        if (iv.size != IV_BYTES || tag.size != TAG_BYTES) {
            throw IllegalArgumentException("备份文件数据损坏")
        }

        val key = pbkdf2Sha256(pass, salt, maxOf(10_000, env.iterations))
        val combined = ByteArray(ct.size + tag.size)
        System.arraycopy(ct, 0, combined, 0, ct.size)
        System.arraycopy(tag, 0, combined, ct.size, tag.size)

        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            val plain = cipher.doFinal(combined)
            json.decodeFromString<BackupPayload>(plain.toString(StandardCharsets.UTF_8))
        } catch (_: Exception) {
            throw IllegalArgumentException("解密失败：口令不正确或文件已损坏")
        }
    }

    // MARK: - Legacy Chrome Extension Export

    fun parseLegacyChromeExtensionExport(rawBytes: ByteArray): List<LegacyChromeAccount> {
        val rawStr = rawBytes.toString(StandardCharsets.UTF_8)
        val obj = runCatching { json.parseToJsonElement(rawStr).jsonObject }.getOrNull()
            ?: throw IllegalArgumentException("未检测到旧版 Chrome 扩展的 profiles 字段")
        val profiles = obj["profiles"] as? JsonObject
            ?: throw IllegalArgumentException("未检测到旧版 Chrome 扩展的 profiles 字段")

        val out = mutableListOf<LegacyChromeAccount>()
        for (valEl in profiles.values) {
            val p = valEl as? JsonObject ?: continue
            val rawCookies = p["cookies"] as? JsonArray ?: JsonArray(emptyList())
            val cookies = rawCookies.mapNotNull { cEl ->
                val c = cEl as? JsonObject ?: return@mapNotNull null
                val name = c["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.isEmpty()) return@mapNotNull null
                CookieSpec(
                    name = name,
                    value = c["value"]?.jsonPrimitive?.contentOrNull ?: "",
                    domain = c["domain"]?.jsonPrimitive?.contentOrNull ?: ".muse.ai",
                    path = c["path"]?.jsonPrimitive?.contentOrNull ?: "/",
                    secure = c["secure"]?.jsonPrimitive?.booleanOrNull ?: true,
                    httpOnly = c["httpOnly"]?.jsonPrimitive?.booleanOrNull ?: false,
                    sameSite = c["sameSite"]?.jsonPrimitive?.contentOrNull,
                    expirationDate = c["expirationDate"]?.jsonPrimitive?.doubleOrNull,
                    hostOnly = c["hostOnly"]?.jsonPrimitive?.booleanOrNull,
                    session = c["session"]?.jsonPrimitive?.booleanOrNull
                )
            }
            val rawName = p["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val alias = rawName.ifEmpty { "导入账号" }
            val note = p["note"]?.jsonPrimitive?.contentOrNull ?: ""
            val savedAt = p["savedAt"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis()
            out.add(LegacyChromeAccount(alias = alias, note = note, savedAt = savedAt, cookies = cookies))
        }
        if (out.isEmpty()) {
            throw IllegalArgumentException("旧版扩展备份中没有可导入的账号")
        }
        return out
    }
}
