package com.lucaisgrowing.museswitcher.network

import com.lucaisgrowing.museswitcher.crypto.CookieAndCrypto
import com.lucaisgrowing.museswitcher.data.StoreRepository
import com.lucaisgrowing.museswitcher.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object ExternalTransport {

    private const val GITHUB_LATEST_RELEASE_URL =
        "https://api.github.com/repos/lucaisgrowing/muse-switcher/releases/latest"

    private val json = StoreRepository.json
    private val compactJson = StoreRepository.compactJson
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val sharedClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    // MARK: - Proxy Normalization & Speed Test

    fun normalizeAccountProxy(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val uri = runCatching { URI(trimmed) }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        val host = uri?.host
        val port = uri?.port ?: -1
        if (uri == null || scheme !in setOf("http", "https", "socks5") || host.isNullOrEmpty() || port !in 1..65535) {
            throw IllegalArgumentException("代理格式无效，示例：http://127.0.0.1:7890 或 socks5://127.0.0.1:7890")
        }
        return "$scheme://$host:$port"
    }

    suspend fun testAccountProxy(rawProxy: String?): ProxyTestResult = withContext(Dispatchers.IO) {
        val proxyUrl = normalizeAccountProxy(rawProxy)
        val targetHost = "muse.ai"
        val startMs = System.currentTimeMillis()

        val client = if (proxyUrl == null) {
            sharedClient.newBuilder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
                .build()
        } else {
            val uri = URI(proxyUrl)
            val proxyType = if (uri.scheme.equals("socks5", ignoreCase = true)) {
                Proxy.Type.SOCKS
            } else {
                Proxy.Type.HTTP
            }
            val proxy = Proxy(proxyType, InetSocketAddress(uri.host, uri.port))
            sharedClient.newBuilder()
                .proxy(proxy)
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
                .build()
        }

        val req = Request.Builder()
            .url("https://muse.ai/")
            .head()
            .build()

        try {
            client.newCall(req).execute().use { resp ->
                val ms = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                val code = resp.code
                val msg = if (proxyUrl == null) {
                    "系统网络连通 · $ms ms (HTTP $code)"
                } else {
                    "代理连通 · $ms ms (HTTP $code)"
                }
                ProxyTestResult(
                    ok = true,
                    latencyMs = ms,
                    statusCode = code,
                    targetHost = targetHost,
                    usedProxy = proxyUrl != null,
                    message = msg
                )
            }
        } catch (e: Exception) {
            val ms = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
            val errDesc = e.message ?: e.javaClass.simpleName
            val msg = if (proxyUrl == null) {
                "连接失败（$errDesc，耗时 $ms ms）"
            } else {
                "代理不可用（$errDesc，耗时 $ms ms）"
            }
            ProxyTestResult(
                ok = false,
                latencyMs = ms,
                statusCode = null,
                targetHost = targetHost,
                usedProxy = proxyUrl != null,
                message = msg
            )
        }
    }

    // MARK: - Macro Template & Plugin Webhook

    fun renderMacroTemplate(template: String, input: String, account: String, url: String): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return template
            .replace("{{input}}", input)
            .replace("{{selection}}", "")
            .replace("{{account}}", account)
            .replace("{{url}}", url)
            .replace("{{date}}", dateStr)
    }

    suspend fun executePluginWebhook(
        action: PluginWebhookAction,
        input: String,
        account: String,
        url: String
    ): String = withContext(Dispatchers.IO) {
        val renderedUrl = renderMacroTemplate(action.url, input, account, url)
        val parsed = runCatching { URI(renderedUrl) }.getOrNull()
        val host = parsed?.host?.lowercase()
        if (parsed == null || host.isNullOrEmpty()) {
            throw IllegalArgumentException("Webhook URL 无效")
        }
        val method = action.method.uppercase()
        val builder = Request.Builder().url(renderedUrl)
        for ((k, v) in action.headers) {
            builder.header(k, v)
        }
        if (method == "POST") {
            val bodyStr = renderMacroTemplate(action.bodyTemplate, input, account, url)
            builder.post(bodyStr.toRequestBody(jsonMediaType))
        } else {
            builder.method(method, null)
        }

        val client = sharedClient.newBuilder()
            .callTimeout(30, TimeUnit.SECONDS)
            .build()

        client.newCall(builder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("Webhook HTTP ${resp.code}: ${text.take(200)}")
            }
            val parsedObj = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            if (parsedObj != null) {
                for (k in listOf("result", "output", "text", "message")) {
                    val s = parsedObj[k]?.jsonPrimitive?.contentOrNull
                    if (!s.isNullOrEmpty()) return@withContext s
                }
            }
            val trimmed = text.trim()
            trimmed.ifEmpty { "Webhook 执行成功" }
        }
    }

    // MARK: - OpenAI-Compatible API (Streaming SSE + Non-Streaming JSON Fallback)

    suspend fun executeOpenAiApiTurn(
        agent: ExternalAgentRecord,
        systemPrompt: String,
        userPrompt: String,
        onProgress: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val cleanBase = agent.baseUrl.trim().trimEnd('/')
        if (cleanBase.isEmpty()) {
            throw IllegalArgumentException("API Base URL 无效")
        }
        val endpointStr = if (cleanBase.endsWith("/chat/completions")) {
            cleanBase
        } else {
            "$cleanBase/chat/completions"
        }

        val messages = buildJsonArray {
            val sysTrimmed = systemPrompt.trim()
            if (sysTrimmed.isNotEmpty()) {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", sysTrimmed)
                })
            }
            add(buildJsonObject {
                put("role", "user")
                put("content", userPrompt)
            })
        }

        val bodyObj = buildJsonObject {
            put("model", agent.model)
            put("stream", true)
            put("messages", messages)
        }

        val reqBuilder = Request.Builder()
            .url(endpointStr)
            .post(compactJson.encodeToString(bodyObj).toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")

        val apiKey = agent.apiKey.trim()
        if (apiKey.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }

        val client = sharedClient.newBuilder()
            .callTimeout(120, TimeUnit.SECONDS)
            .build()

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val status = resp.code
            val body = resp.body ?: throw IOException("API 未返回响应体")
            if (status !in 200..299) {
                val errBody = body.string().take(240)
                throw IOException("HTTP $status: $errBody")
            }

            val ct = (resp.header("Content-Type") ?: "").lowercase()
            if (!ct.contains("event-stream") && ct.contains("json")) {
                val full = body.string()
                val obj = runCatching { json.parseToJsonElement(full).jsonObject }.getOrNull()
                val choices = obj?.get("choices") as? JsonArray
                val firstChoice = choices?.firstOrNull() as? JsonObject
                val content = (firstChoice?.get("message") as? JsonObject)
                    ?.get("content")?.jsonPrimitive?.contentOrNull
                if (!content.isNullOrBlank()) {
                    val clean = content.trim()
                    onProgress(clean)
                    return@withContext clean
                }
                throw IOException("API 返回 JSON 缺少有效回复内容")
            }

            val acc = StringBuilder()
            var lastEmitMs = 0L
            body.charStream().buffered().use { reader ->
                while (true) {
                    val rawLine = reader.readLine() ?: break
                    val line = rawLine.trim()
                    if (!line.startsWith("data:")) continue
                    val payload = line.drop(5).trim()
                    if (payload.isEmpty() || payload == "[DONE]") continue
                    val obj = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: continue
                    val choices = obj["choices"] as? JsonArray ?: continue
                    val c0 = choices.firstOrNull() as? JsonObject ?: continue
                    val piece = (c0["delta"] as? JsonObject)?.get("content")?.jsonPrimitive?.contentOrNull
                        ?: (c0["message"] as? JsonObject)?.get("content")?.jsonPrimitive?.contentOrNull
                        ?: c0["text"]?.jsonPrimitive?.contentOrNull
                    if (!piece.isNullOrEmpty()) {
                        acc.append(piece)
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= 160L) {
                            lastEmitMs = now
                            onProgress(acc.toString().trim())
                        }
                    }
                }
            }

            val finalOut = acc.toString().trim()
            if (finalOut.isEmpty()) {
                throw IOException("模型 API 未返回有效回复")
            }
            onProgress(finalOut)
            finalOut
        }
    }

    suspend fun testExternalAgentConnection(agent: ExternalAgentRecord): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            if (agent.kind == ExternalAgentKind.LOCAL_CLI) {
                return@withContext false to "Android 端暂不支持本地 CLI 连接测试"
            }

            val apiKey = agent.apiKey.trim()
            fun redactSecret(raw: String): String =
                if (apiKey.length >= 4) raw.replace(apiKey, "***") else raw

            var cleanBase = cleanUrlField(agent.baseUrl).trimEnd('/')
            if (cleanBase.endsWith("/chat/completions", ignoreCase = true)) {
                cleanBase = cleanBase.dropLast("/chat/completions".length).trimEnd('/')
            } else if (cleanBase.endsWith("/models", ignoreCase = true)) {
                cleanBase = cleanBase.dropLast("/models".length).trimEnd('/')
            }

            val baseHttpUrl = cleanBase.toHttpUrlOrNull()
            if (cleanBase.isEmpty() || baseHttpUrl == null ||
                (baseHttpUrl.scheme != "http" && baseHttpUrl.scheme != "https")
            ) {
                return@withContext false to "API Base URL 格式无效，请填写 http:// 或 https:// 地址"
            }

            val modelsUrl = baseHttpUrl.newBuilder()
                .addPathSegment("models")
                .build()

            val reqBuilder = Request.Builder()
                .url(modelsUrl)
                .get()
                .header("Accept", "application/json")
            if (apiKey.isNotEmpty()) {
                reqBuilder.header("Authorization", "Bearer $apiKey")
            }

            val client = sharedClient.newBuilder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .callTimeout(15, TimeUnit.SECONDS)
                .build()

            val startMs = System.currentTimeMillis()
            try {
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    val ms = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                    val code = resp.code
                    val bodyStr = resp.body?.string().orEmpty()

                    when (code) {
                        in 200..299 -> {
                            val modelCount = runCatching {
                                val obj = json.parseToJsonElement(bodyStr).jsonObject
                                (obj["data"] as? JsonArray)?.size
                            }.getOrNull()
                            val countSuffix = if (modelCount != null) "，发现 $modelCount 个模型" else ""
                            true to "连接成功 · $ms ms (HTTP $code$countSuffix)"
                        }
                        401, 403 -> false to "认证失败（HTTP $code，耗时 $ms ms），请检查 API Key 或访问权限"
                        404 -> false to "端点不存在（HTTP 404，耗时 $ms ms），未找到 /models 接口，请检查 Base URL（如是否缺少 /v1）"
                        405 -> false to "请求方法不被允许（HTTP 405，耗时 $ms ms），服务端不支持 GET /models 探测，请核对 Base URL"
                        429 -> false to "请求限流（HTTP 429，耗时 $ms ms），接口可达但当前触发频率限制"
                        else -> {
                            val errDetail = runCatching {
                                val obj = json.parseToJsonElement(bodyStr).jsonObject
                                (obj["error"] as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
                                    ?: obj["message"]?.jsonPrimitive?.contentOrNull
                            }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                                ?: bodyStr.replace(Regex("\\s+"), " ").trim().take(80).takeIf { it.isNotEmpty() }
                            val suffix = errDetail?.let { "：${redactSecret(it)}" }.orEmpty()
                            false to "连接失败（HTTP $code，耗时 $ms ms）$suffix"
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val ms = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                val desc = redactSecret(e.message ?: e.javaClass.simpleName)
                false to "连接失败（$desc，耗时 $ms ms）"
            }
        }

    // MARK: - WebDAV Sync (HTTPS enforced on public networks)

    private val INVISIBLE_URL_CHARS = Regex("[\\uFEFF\\u200B-\\u200D\\u2060\\u0000-\\u001F\\u007F]")
    private val INVISIBLE_PASSWORD_CHARS = Regex("[\\uFEFF\\u200B-\\u200D\\u2060\\r\\n]")
    private val DAV_XML_MEDIA_TYPE = "application/xml; charset=utf-8".toMediaType()
    private const val PROPFIND_DEPTH0_BODY =
        "<?xml version=\"1.0\" encoding=\"utf-8\"?><d:propfind xmlns:d=\"DAV:\"><d:prop><d:resourcetype/></d:prop></d:propfind>"

    private fun cleanUrlField(raw: String): String =
        raw.replace(INVISIBLE_URL_CHARS, "").replace('\u00A0', ' ').trim()

    fun sanitizeWebDavConfig(cfg: WebDavConfig): WebDavConfig {
        val cleanUrl = cleanUrlField(cfg.url)
        val cleanUser = cleanUrlField(cfg.username)
        val cleanPass = cfg.password.replace(INVISIBLE_PASSWORD_CHARS, "")
        val cleanFile = cleanUrlField(cfg.filename).trim('/', ' ')
            .ifBlank { "muse-switcher-sync.musebackup" }
        return WebDavConfig(
            url = cleanUrl,
            username = cleanUser,
            password = cleanPass,
            filename = cleanFile
        )
    }

    private fun isPrivateOrLanHost(host: String): Boolean {
        val h = host.lowercase()
        if (h == "localhost" || h == "127.0.0.1" || h == "::1" || h.endsWith(".local")) return true
        if (h.startsWith("192.168.") || h.startsWith("10.")) return true
        if (h.startsWith("172.")) {
            val second = h.removePrefix("172.").substringBefore('.').toIntOrNull()
            if (second != null && second in 16..31) return true
        }
        return false
    }

    private fun logWebDav(msg: String) {
        runCatching { android.util.Log.i("MuseWebDAV", msg) }
    }

    fun resolveWebDavUrl(cfg: WebDavConfig): String {
        val cleanCfg = sanitizeWebDavConfig(cfg)
        val base = cleanCfg.url
        if (base.isEmpty()) throw IllegalArgumentException("WebDAV 地址格式无效")
        val httpUrl = base.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("WebDAV 地址格式无效")
        val scheme = httpUrl.scheme.lowercase()
        val host = httpUrl.host
        if (scheme != "https" && !(scheme == "http" && isPrivateOrLanHost(host))) {
            throw IllegalArgumentException("公网 WebDAV 仅支持 HTTPS（局域网支持 HTTP）")
        }
        val fname = cleanCfg.filename
        val clean = httpUrl.newBuilder().query(null).fragment(null).build().toString().trimEnd('/')
        return if (clean.endsWith("/$fname")) clean else "$clean/$fname"
    }

    fun webDavAuthHeader(cfg: WebDavConfig): String? {
        val cleanCfg = sanitizeWebDavConfig(cfg)
        if (cleanCfg.username.isEmpty() && cleanCfg.password.isEmpty()) return null
        val raw = "${cleanCfg.username}:${cleanCfg.password}".toByteArray(StandardCharsets.UTF_8)
        return "Basic ${Base64.getEncoder().encodeToString(raw)}"
    }

    private fun buildPropfindRequest(url: String, authHeader: String?): Request {
        val builder = Request.Builder()
            .url(url)
            .method("PROPFIND", PROPFIND_DEPTH0_BODY.toRequestBody(DAV_XML_MEDIA_TYPE))
            .header("Depth", "0")
            .header("Content-Type", "application/xml; charset=utf-8")
        authHeader?.let { builder.header("Authorization", it) }
        return builder.build()
    }

    private fun probeWebDavParentDirectory(
        client: OkHttpClient,
        fileUrl: String,
        authHeader: String?
    ): WebDavTestResult {
        val dirUrl = fileUrl.substringBeforeLast('/') + "/"
        val propReq = buildPropfindRequest(dirUrl, authHeader)
        client.newCall(propReq).execute().use { dirResp ->
            val dirCode = dirResp.code
            logWebDav("PROPFIND $dirUrl -> HTTP $dirCode")
            return when (dirCode) {
                200, 207 -> WebDavTestResult(
                    ok = true,
                    remoteUrl = fileUrl,
                    fileExists = false,
                    message = "连接成功，目录可访问，云端尚无备份文件（上传后自动创建）"
                )
                401, 403 -> WebDavTestResult(
                    ok = false,
                    remoteUrl = fileUrl,
                    fileExists = false,
                    message = "认证或目录权限失败（HTTP $dirCode），请检查用户名、应用密码与目录权限"
                )
                404 -> WebDavTestResult(
                    ok = false,
                    remoteUrl = fileUrl,
                    fileExists = false,
                    message = "WebDAV 目录不存在（HTTP 404），请检查目录 URL 是否正确"
                )
                405, 501 -> {
                    val optBuilder = Request.Builder().url(dirUrl).method("OPTIONS", null)
                    authHeader?.let { optBuilder.header("Authorization", it) }
                    client.newCall(optBuilder.build()).execute().use { optResp ->
                        val optCode = optResp.code
                        logWebDav("OPTIONS $dirUrl -> HTTP $optCode")
                        val hasDav = optResp.header("DAV") != null
                        val allowPut = (optResp.header("Allow") ?: "").contains("PUT", ignoreCase = true)
                        if (optCode in 200..299 && (hasDav || allowPut)) {
                            WebDavTestResult(
                                ok = true,
                                remoteUrl = fileUrl,
                                fileExists = false,
                                message = "连接成功，云端尚无备份文件（上传后自动创建）"
                            )
                        } else {
                            WebDavTestResult(
                                ok = false,
                                remoteUrl = fileUrl,
                                fileExists = false,
                                message = "服务器不支持 WebDAV（HTTP $optCode）"
                            )
                        }
                    }
                }
                else -> WebDavTestResult(
                    ok = false,
                    remoteUrl = fileUrl,
                    fileExists = false,
                    message = "目录探测失败（HTTP $dirCode）"
                )
            }
        }
    }

    suspend fun testWebDavConnection(cfg: WebDavConfig): WebDavTestResult = withContext(Dispatchers.IO) {
        val cleanCfg = sanitizeWebDavConfig(cfg)
        var resolvedUrl = cleanCfg.url
        try {
            val url = resolveWebDavUrl(cleanCfg)
            resolvedUrl = url
            val authHeader = webDavAuthHeader(cleanCfg)
            val reqBuilder = Request.Builder().url(url).head()
            authHeader?.let { reqBuilder.header("Authorization", it) }

            val client = sharedClient.newBuilder()
                .callTimeout(12, TimeUnit.SECONDS)
                .build()

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val code = resp.code
                logWebDav("HEAD $url -> HTTP $code")
                when (code) {
                    200, 204 -> WebDavTestResult(
                        ok = true,
                        remoteUrl = url,
                        fileExists = true,
                        message = "连接成功，云端已存在同步文件"
                    )
                    404 -> probeWebDavParentDirectory(client, url, authHeader)
                    405, 501 -> {
                        val filePropReq = buildPropfindRequest(url, authHeader)
                        client.newCall(filePropReq).execute().use { propResp ->
                            val propCode = propResp.code
                            logWebDav("PROPFIND $url -> HTTP $propCode")
                            when (propCode) {
                                200, 207 -> WebDavTestResult(
                                    ok = true,
                                    remoteUrl = url,
                                    fileExists = true,
                                    message = "连接成功，云端已存在同步文件"
                                )
                                404 -> probeWebDavParentDirectory(client, url, authHeader)
                                401, 403 -> WebDavTestResult(
                                    ok = false,
                                    remoteUrl = url,
                                    fileExists = false,
                                    message = "认证失败（HTTP $propCode），请检查用户名与应用密码"
                                )
                                else -> WebDavTestResult(
                                    ok = false,
                                    remoteUrl = url,
                                    fileExists = false,
                                    message = "服务器返回 HTTP $propCode"
                                )
                            }
                        }
                    }
                    401, 403 -> WebDavTestResult(
                        ok = false,
                        remoteUrl = url,
                        fileExists = false,
                        message = "认证失败（HTTP $code），请检查用户名与应用密码"
                    )
                    else -> WebDavTestResult(
                        ok = false,
                        remoteUrl = url,
                        fileExists = false,
                        message = "服务器返回 HTTP $code"
                    )
                }
            }
        } catch (e: Exception) {
            logWebDav("TEST $resolvedUrl -> ERROR ${e.javaClass.simpleName}: ${e.message}")
            WebDavTestResult(
                ok = false,
                remoteUrl = resolvedUrl,
                fileExists = false,
                message = if (e is IllegalArgumentException) {
                    e.message ?: "WebDAV 地址格式无效"
                } else {
                    "无法连接 WebDAV：${e.message ?: e.javaClass.simpleName}"
                }
            )
        }
    }

    suspend fun pushEncryptedWebDav(
        cfg: WebDavConfig,
        payload: BackupPayload,
        passphrase: String
    ): WebDavPushResult = withContext(Dispatchers.IO) {
        val cleanCfg = sanitizeWebDavConfig(cfg)
        val url = resolveWebDavUrl(cleanCfg)
        val env = CookieAndCrypto.encryptBackupPayload(payload, passphrase)
        val bodyBytes = json.encodeToString(env).toByteArray(StandardCharsets.UTF_8)

        val reqBuilder = Request.Builder()
            .url(url)
            .put(bodyBytes.toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json; charset=utf-8")
        webDavAuthHeader(cleanCfg)?.let { reqBuilder.header("Authorization", it) }

        val client = sharedClient.newBuilder()
            .callTimeout(30, TimeUnit.SECONDS)
            .build()

        client.newCall(reqBuilder.build()).execute().use { resp ->
            logWebDav("PUT $url -> HTTP ${resp.code}")
            if (!resp.isSuccessful) {
                throw IOException("WebDAV 上传失败（HTTP ${resp.code}）")
            }
            WebDavPushResult(
                remoteUrl = url,
                accountCount = env.summary.accountCount,
                cookieAccountCount = env.summary.cookieAccountCount,
                sizeBytes = bodyBytes.size
            )
        }
    }

    suspend fun pullEncryptedWebDav(cfg: WebDavConfig, passphrase: String): BackupPayload =
        withContext(Dispatchers.IO) {
            val cleanCfg = sanitizeWebDavConfig(cfg)
            val url = resolveWebDavUrl(cleanCfg)
            val reqBuilder = Request.Builder().url(url).get()
            webDavAuthHeader(cleanCfg)?.let { reqBuilder.header("Authorization", it) }

            val client = sharedClient.newBuilder()
                .callTimeout(30, TimeUnit.SECONDS)
                .build()

            client.newCall(reqBuilder.build()).execute().use { resp ->
                logWebDav("GET $url -> HTTP ${resp.code}")
                if (resp.code == 404) {
                    throw IOException("云端尚未找到备份文件，请先上传")
                }
                if (!resp.isSuccessful) {
                    throw IOException("WebDAV 拉取失败（HTTP ${resp.code}）")
                }
                val bytes = resp.body?.bytes() ?: throw IOException("WebDAV 返回空内容")
                CookieAndCrypto.decryptBackupEnvelope(bytes, passphrase)
            }
        }

    // MARK: - GitHub Releases Check (lucaisgrowing/muse-switcher)

    fun cleanVersionString(raw: String): String {
        val s = raw.trim()
        return if (s.startsWith("v") || s.startsWith("V")) s.drop(1) else s
    }

    fun compareSemver(a: String, b: String): Int {
        val pa = cleanVersionString(a).substringBefore("-")
        val pb = cleanVersionString(b).substringBefore("-")
        val ca = pa.split(".").map { it.toIntOrNull() ?: 0 }
        val cb = pb.split(".").map { it.toIntOrNull() ?: 0 }
        val n = maxOf(ca.size, cb.size)
        for (i in 0 until n) {
            val va = if (i < ca.size) ca[i] else 0
            val vb = if (i < cb.size) cb[i] else 0
            if (va != vb) return if (va < vb) -1 else 1
        }
        return 0
    }

    suspend fun fetchLatestGithubRelease(currentVersion: String): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url(GITHUB_LATEST_RELEASE_URL)
                .get()
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "MuseSwitcher/$currentVersion")
                .build()

            val client = sharedClient.newBuilder()
                .callTimeout(15, TimeUnit.SECONDS)
                .build()

            try {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val msg = if (resp.code == 404) {
                            "仓库暂未发布任何 Release"
                        } else {
                            "检查更新失败（HTTP ${resp.code}）"
                        }
                        return@withContext UpdateCheckResult(
                            currentVersion = currentVersion,
                            message = msg
                        )
                    }
                    val bodyStr = resp.body?.string().orEmpty()
                    val obj = runCatching { json.parseToJsonElement(bodyStr).jsonObject }.getOrNull()
                    val tagName = obj?.get("tag_name")?.jsonPrimitive?.contentOrNull
                    if (obj == null || tagName.isNullOrBlank()) {
                        return@withContext UpdateCheckResult(
                            currentVersion = currentVersion,
                            message = "无法解析 Release 数据"
                        )
                    }

                    val latest = cleanVersionString(tagName)
                    val releaseTitle = obj["name"]?.jsonPrimitive?.contentOrNull ?: tagName
                    val releaseNotes = obj["body"]?.jsonPrimitive?.contentOrNull ?: ""
                    val releaseUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull
                        ?: "https://github.com/lucaisgrowing/muse-switcher/releases"
                    val hasUpdate = compareSemver(currentVersion, latest) < 0

                    UpdateCheckResult(
                        currentVersion = currentVersion,
                        latestVersion = latest,
                        hasUpdate = hasUpdate,
                        releaseTitle = releaseTitle,
                        releaseNotes = releaseNotes,
                        releaseUrl = releaseUrl,
                        message = if (hasUpdate) "发现新版本 v$latest" else "当前已是最新版本（v$currentVersion）"
                    )
                }
            } catch (e: Exception) {
                UpdateCheckResult(
                    currentVersion = currentVersion,
                    message = "检查更新失败：${e.message ?: e.javaClass.simpleName}"
                )
            }
        }
}
