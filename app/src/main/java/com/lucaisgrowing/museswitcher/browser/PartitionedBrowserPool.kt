package com.lucaisgrowing.museswitcher.browser

import android.annotation.SuppressLint
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.annotation.Keep
import androidx.webkit.ProfileStore
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.lucaisgrowing.museswitcher.model.AppSettings
import com.lucaisgrowing.museswitcher.model.AuthState
import com.lucaisgrowing.museswitcher.model.BotStatus
import com.lucaisgrowing.museswitcher.model.CookieSpec
import com.lucaisgrowing.museswitcher.model.IsolationMode
import com.lucaisgrowing.museswitcher.model.MuseAccountRecord
import com.lucaisgrowing.museswitcher.model.PluginSlashCommand
import com.lucaisgrowing.museswitcher.model.QuotaDetail
import com.lucaisgrowing.museswitcher.viewmodel.BrowserPageMeta
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.Executor
import kotlin.coroutines.resume

@Serializable
data class IdentityProbeResult(
    val auth: Boolean = false,
    val loggedOut: Boolean = false,
    val staleSession: Boolean = false,
    val pageError: String = "",
    val email: String = "",
    val emailAuthoritative: Boolean = false,
    val typed: String = "",
    val displayName: String = "",
    val avatar: String = "",
    val botStatus: String = "idle",
    val quotaText: String = "",
    val quotaPct: Int? = null,
    val quotaDetail: QuotaDetail? = null
)

interface BrowserPoolListener {
    fun onMetaChanged(accountId: String, meta: BrowserPageMeta)
    fun onWarmPoolChanged(warmIds: List<String>)
    fun onIdentityProbed(accountId: String, probe: IdentityProbeResult)
    fun onLightBotStatusProbed(accountId: String, status: BotStatus)
    fun onPageEvent(accountId: String, eventType: String, payloadJson: String)
    fun onCookiesSnapshotNeeded(accountId: String, cookies: List<CookieSpec>)
    fun getAccountRecord(accountId: String): MuseAccountRecord?
    fun getCookiesForAccount(accountId: String): List<CookieSpec>
    fun getSettings(): AppSettings
    fun getPluginSyncPayload(): PluginSyncPayload
}

data class PluginSyncPayload(
    val autoApprove: Boolean,
    val cooldownMs: Int,
    val extraDanger: String,
    val slashEnabled: Boolean,
    val slashItems: List<PluginSlashCommand>,
    val customCss: String
)

class PartitionedBrowserPool(
    private val context: Context,
    private val scope: CoroutineScope,
    private val listener: BrowserPoolListener
) {
    companion object {
        const val HOME_URL = "https://muse.ai/"
        const val SPACES_URL = "https://muse.ai/spaces"
        const val ACCOUNT_CENTER_URL = "https://accountscenter.meta.com/"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private val ALLOWED_SCRIPT_ORIGINS = setOf(
            "https://muse.ai",
            "https://*.muse.ai",
            "https://accountscenter.meta.com"
        )
        private const val MUSE_DARK_BG = 0xFF17171A.toInt()
        private const val MUSE_LIGHT_BG = 0xFFFCFCFC.toInt()
        private val DESKTOP_LAYOUT_COOKIE_NAMES = setOf("wd", "viewport")

        internal fun shouldSkipCookieForMode(cookieName: String, desktopUserAgent: Boolean): Boolean {
            return !desktopUserAgent && cookieName.trim().lowercase() in DESKTOP_LAYOUT_COOKIE_NAMES
        }
    }

    private data class WarmEntry(
        val accountId: String,
        val webView: WebView,
        val cookieManager: CookieManager,
        var defaultUserAgent: String,
        var proxyKey: String,
        var lastUsedMs: Long = System.currentTimeMillis(),
        var ready: Boolean = false,
        var meta: BrowserPageMeta = BrowserPageMeta()
    )

    @Keep
    private inner class MuseAndroidBridge(private val accountId: String) {
        @Keep
        @JavascriptInterface
        fun onPageEvent(eventType: String, payloadJson: String) {
            scope.launch(Dispatchers.Main) {
                listener.onPageEvent(accountId, eventType, payloadJson)
            }
        }
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mainExecutor = Executor { runnable -> scope.launch(Dispatchers.Main) { runnable.run() } }

    val isolationMode: IsolationMode = if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
        IsolationMode.NATIVE_PROFILE
    } else {
        IsolationMode.SNAPSHOT_FALLBACK
    }

    private val warmPool = LinkedHashMap<String, WarmEntry>()
    private val fallbackLocalStorageSnapshots = mutableMapOf<String, String>()
    private var attachedContainer: FrameLayout? = null
    private var activeAccountId: String? = null
    private var currentProxyApplied: String? = null
    private var fileChooserHandler: ((ValueCallback<Array<Uri>>?) -> Unit)? = null
    private var pollingJob: Job? = null
    private var systemDarkOverride: Boolean? = null

    private val componentCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            val isDark = (newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            applySystemColorScheme(isDark)
        }

        override fun onLowMemory() = Unit
    }

    init {
        context.registerComponentCallbacks(componentCallbacks)
    }

    fun applySystemColorScheme(isDark: Boolean) {
        if (systemDarkOverride == isDark) return
        systemDarkOverride = isDark
        scope.launch(Dispatchers.Main) {
            for (entry in warmPool.values) {
                syncThemeCookie(entry.cookieManager, isDark)
                applyDarkModeSettings(entry.webView, isDark)
                if (entry.ready) {
                    syncColorSchemeJs(entry.webView, isDark)
                }
            }
        }
    }

    fun startPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                delay(2000L)
                val activeId = activeAccountId
                if (activeId != null) {
                    val activeEntry = warmPool[activeId]
                    if (activeEntry != null && activeEntry.ready) {
                        val raw = evaluateJsInternal(activeEntry.webView, MuseScripts.identityProbeJs)
                        if (!raw.isNullOrBlank()) {
                            runCatching {
                                json.decodeFromString<IdentityProbeResult>(raw)
                            }.onSuccess { probe ->
                                listener.onIdentityProbed(activeId, probe)
                            }
                        }
                    }
                }
                if (isolationMode == IsolationMode.NATIVE_PROFILE) {
                    for ((id, entry) in warmPool.toMap()) {
                        if (id == activeId || !entry.ready) continue
                        val rawStatus = evaluateJsInternal(entry.webView, MuseScripts.lightBotStatusProbeJs)
                        val status = when (rawStatus?.trim()?.trim('"')) {
                            "needs_auth" -> BotStatus.NEEDS_AUTH
                            "working" -> BotStatus.WORKING
                            else -> BotStatus.IDLE
                        }
                        listener.onLightBotStatusProbed(id, status)
                    }
                }
            }
        }
    }

    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    fun setFileChooserHandler(handler: ((ValueCallback<Array<Uri>>?) -> Unit)?) {
        fileChooserHandler = handler
    }

    fun attachContainer(container: FrameLayout) {
        attachedContainer = container
        val activeId = activeAccountId ?: return
        val entry = warmPool[activeId] ?: return
        mountToContainer(entry.webView, container)
    }

    fun detachContainer(container: FrameLayout) {
        if (attachedContainer === container) {
            container.removeAllViews()
            attachedContainer = null
        }
    }

    suspend fun selectAccount(accountId: String): BrowserPageMeta = withContext(Dispatchers.Main) {
        val prevId = activeAccountId
        if (prevId != null && prevId != accountId) {
            val prevEntry = warmPool[prevId]
            if (prevEntry != null) {
                if (isolationMode == IsolationMode.SNAPSHOT_FALLBACK) {
                    snapshotFallbackAccount(prevId, prevEntry.webView)
                } else if (listener.getSettings().pauseBackgroundConnections) {
                    evaluateJsInternal(prevEntry.webView, "window.__museSetBgSuspended && window.__museSetBgSuspended(true);")
                }
                (prevEntry.webView.parent as? ViewGroup)?.removeView(prevEntry.webView)
            }
        }

        activeAccountId = accountId
        val account = listener.getAccountRecord(accountId)
        applyProxyForAccount(account?.proxyUrl)

        val entry = ensureWarmEntry(accountId, foreground = true)
        entry.lastUsedMs = System.currentTimeMillis()
        applySettingsToEntry(entry, account)
        attachedContainer?.let { mountToContainer(entry.webView, it) }
        if (entry.ready) {
            evaluateJsInternal(entry.webView, "window.__museSetBgSuspended && window.__museSetBgSuspended(false);")
            syncPluginsToEntry(entry)
        }
        listener.onWarmPoolChanged(warmPool.keys.toList())
        entry.meta
    }

    suspend fun ensureWarmAccount(accountId: String, foreground: Boolean): Boolean = withContext(Dispatchers.Main) {
        val entry = ensureWarmEntry(accountId, foreground)
        entry.ready
    }

    suspend fun evaluateJs(accountId: String, script: String): String? = withContext(Dispatchers.Main) {
        val entry = warmPool[accountId] ?: return@withContext null
        evaluateJsInternal(entry.webView, script)
    }

    fun isAccountReady(accountId: String): Boolean = warmPool[accountId]?.ready == true

    fun getAccountUrl(accountId: String): String = warmPool[accountId]?.meta?.url ?: HOME_URL

    fun reload(accountId: String) {
        scope.launch(Dispatchers.Main) {
            warmPool[accountId]?.webView?.reload()
        }
    }

    fun navigate(accountId: String, action: String) {
        scope.launch(Dispatchers.Main) {
            val wv = warmPool[accountId]?.webView ?: return@launch
            when (action) {
                "back" -> if (wv.canGoBack()) wv.goBack()
                "forward" -> if (wv.canGoForward()) wv.goForward()
                "home" -> wv.loadUrl(HOME_URL)
                "spaces" -> wv.loadUrl(SPACES_URL)
                "account_center" -> wv.loadUrl(ACCOUNT_CENTER_URL)
            }
        }
    }

    suspend fun syncPluginsToAll() = withContext(Dispatchers.Main) {
        for (entry in warmPool.values) {
            syncPluginsToEntry(entry)
        }
    }

    suspend fun applySettingsToAll() = withContext(Dispatchers.Main) {
        val activeAcc = activeAccountId?.let { listener.getAccountRecord(it) }
        applyProxyForAccount(activeAcc?.proxyUrl)
        for ((id, entry) in warmPool) {
            applySettingsToEntry(entry, listener.getAccountRecord(id))
            if (id != activeAccountId && listener.getSettings().pauseBackgroundConnections) {
                evaluateJsInternal(entry.webView, "window.__museSetBgSuspended && window.__museSetBgSuspended(true);")
            } else {
                evaluateJsInternal(entry.webView, "window.__museSetBgSuspended && window.__museSetBgSuspended(false);")
            }
        }
    }

    suspend fun clearAccountSession(accountId: String) = withContext(Dispatchers.Main) {
        val entry = warmPool[accountId]
        val cm = getCookieManagerForAccount(accountId)
        clearCookies(cm)
        fallbackLocalStorageSnapshots.remove(accountId)
        if (entry != null) {
            evaluateJsInternal(entry.webView, "try{localStorage.clear();sessionStorage.clear();}catch(_){}")
            entry.webView.clearCache(true)
            entry.webView.loadUrl(HOME_URL)
        }
    }

    suspend fun writeCookies(accountId: String, cookies: List<CookieSpec>): Int = withContext(Dispatchers.Main) {
        if (isolationMode == IsolationMode.SNAPSHOT_FALLBACK && accountId != activeAccountId) {
            listener.onCookiesSnapshotNeeded(accountId, cookies)
            return@withContext cookies.size
        }
        val cm = getCookieManagerForAccount(accountId)
        cm.setAcceptCookie(true)
        val useDesktop = listener.getSettings().desktopUserAgent
        if (!useDesktop) {
            clearStaleDesktopViewportCookies(cm)
        }
        var count = 0
        for (c in cookies) {
            if (shouldSkipCookieForMode(c.name, useDesktop)) continue
            val cleanDomain = c.domain.trim()
            if (cleanDomain.isEmpty()) continue
            val host = cleanDomain.removePrefix(".")
            val scheme = if (c.secure) "https" else "http"
            val url = "$scheme://$host${c.path.ifBlank { "/" }}"
            val sb = StringBuilder()
            sb.append("${c.name}=${c.value}; Path=${c.path.ifBlank { "/" }}")
            if (c.hostOnly != true) {
                sb.append("; Domain=$cleanDomain")
            }
            if (c.secure) sb.append("; Secure")
            if (c.httpOnly) sb.append("; HttpOnly")
            c.expirationDate?.let { exp ->
                if (exp > 0) {
                    val maxAge = ((exp * 1000.0 - System.currentTimeMillis()) / 1000.0).toLong()
                    if (maxAge > 0) sb.append("; Max-Age=$maxAge")
                }
            }
            cm.setCookie(url, sb.toString())
            count++
        }
        cm.flush()
        count
    }

    suspend fun readCookies(accountId: String): List<CookieSpec> = withContext(Dispatchers.Main) {
        if (isolationMode == IsolationMode.SNAPSHOT_FALLBACK && accountId != activeAccountId) {
            return@withContext listener.getCookiesForAccount(accountId)
        }
        val cm = getCookieManagerForAccount(accountId)
        val rawMuse = cm.getCookie("https://muse.ai/") ?: ""
        val rawMeta = cm.getCookie("https://accountscenter.meta.com/") ?: ""
        val result = mutableListOf<CookieSpec>()
        parseCookieHeaderInto(rawMuse, ".muse.ai", result)
        parseCookieHeaderInto(rawMeta, ".meta.com", result)
        result
    }

    fun removeAccountFromPool(accountId: String) {
        scope.launch(Dispatchers.Main) {
            val removed = warmPool.remove(accountId)
            if (removed != null) {
                (removed.webView.parent as? ViewGroup)?.removeView(removed.webView)
                removed.webView.destroy()
            }
            if (activeAccountId == accountId) {
                activeAccountId = null
            }
            fallbackLocalStorageSnapshots.remove(accountId)
            listener.onWarmPoolChanged(warmPool.keys.toList())
        }
    }

    fun destroy() {
        runCatching { context.unregisterComponentCallbacks(componentCallbacks) }
        stopPolling()
        for (entry in warmPool.values) {
            (entry.webView.parent as? ViewGroup)?.removeView(entry.webView)
            entry.webView.destroy()
        }
        warmPool.clear()
        attachedContainer = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun ensureWarmEntry(accountId: String, foreground: Boolean): WarmEntry {
        warmPool[accountId]?.let { existing ->
            existing.lastUsedMs = System.currentTimeMillis()
            return existing
        }

        val account = listener.getAccountRecord(accountId)
        val proxyKey = account?.proxyUrl?.trim().orEmpty()

        if (isolationMode == IsolationMode.SNAPSHOT_FALLBACK) {
            // Single container fallback: destroy any existing WebView first
            for (old in warmPool.values.toList()) {
                (old.webView.parent as? ViewGroup)?.removeView(old.webView)
                old.webView.destroy()
            }
            warmPool.clear()
        } else {
            val limit = listener.getSettings().sameProxyWarmLimit.coerceIn(1, 5)
            val sameProxyEntries = warmPool.values.filter { it.proxyKey == proxyKey && it.accountId != activeAccountId }
            if (sameProxyEntries.size >= limit) {
                val victim = sameProxyEntries.minByOrNull { it.lastUsedMs }
                if (victim != null) {
                    warmPool.remove(victim.accountId)
                    (victim.webView.parent as? ViewGroup)?.removeView(victim.webView)
                    victim.webView.destroy()
                }
            }
            if (warmPool.size >= 5) {
                val victim = warmPool.values.filter { it.accountId != activeAccountId }.minByOrNull { it.lastUsedMs }
                if (victim != null) {
                    warmPool.remove(victim.accountId)
                    (victim.webView.parent as? ViewGroup)?.removeView(victim.webView)
                    victim.webView.destroy()
                }
            }
        }

        // Create WebView; in MULTI_PROFILE mode setProfile MUST be called before settings or loadUrl!
        val wv = WebView(context)
        val cookieManager: CookieManager
        if (isolationMode == IsolationMode.NATIVE_PROFILE) {
            val profileName = "muse_$accountId"
            WebViewCompat.setProfile(wv, profileName)
            cookieManager = ProfileStore.getInstance().getOrCreateProfile(profileName).cookieManager
        } else {
            cookieManager = CookieManager.getInstance()
            clearCookies(cookieManager)
            val savedCookies = listener.getCookiesForAccount(accountId)
            if (savedCookies.isNotEmpty()) {
                writeCookies(accountId, savedCookies)
            }
        }
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(wv, true)
        val initialDark = isSystemDarkMode()
        syncThemeCookie(cookieManager, initialDark)

        val settings = wv.settings
        val defaultUa = settings.userAgentString
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = true
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(false)
        settings.mediaPlaybackRequiresUserGesture = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        applyDarkModeSettings(wv, initialDark)
        val useDesktop = listener.getSettings().desktopUserAgent
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = useDesktop
        if (useDesktop) {
            settings.userAgentString = DESKTOP_UA
        } else {
            clearStaleDesktopViewportCookies(cookieManager)
        }

        wv.addJavascriptInterface(MuseAndroidBridge(accountId), "__museAndroidBridge")

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            val initScripts = buildInitScriptList(account?.timezone)
            initScripts.forEach { js ->
                runCatching {
                    WebViewCompat.addDocumentStartJavaScript(wv, js, ALLOWED_SCRIPT_ORIGINS)
                }
            }
        }

        val entry = WarmEntry(
            accountId = accountId,
            webView = wv,
            cookieManager = cookieManager,
            defaultUserAgent = defaultUa,
            proxyKey = proxyKey
        )

        wv.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                entry.ready = false
                entry.meta = entry.meta.copy(
                    url = url ?: entry.meta.url,
                    isLoading = true,
                    progress = 15,
                    errorMessage = null,
                    canGoBack = view.canGoBack(),
                    canGoForward = view.canGoForward()
                )
                listener.onMetaChanged(accountId, entry.meta)
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    val acc = listener.getAccountRecord(accountId)
                    buildInitScriptList(acc?.timezone).forEach { view.evaluateJavascript(it, null) }
                }
                if (isolationMode == IsolationMode.SNAPSHOT_FALLBACK) {
                    val lsJson = fallbackLocalStorageSnapshots[accountId]
                    if (!lsJson.isNullOrBlank()) {
                        val escaped = MuseScripts.jsonString(lsJson)
                        view.evaluateJavascript(
                            "(() => { try { const d = JSON.parse($escaped); for (const [k,v] of Object.entries(d)) localStorage.setItem(k, v); } catch(_){} })();",
                            null
                        )
                    }
                }
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                entry.ready = true
                entry.meta = entry.meta.copy(
                    title = view.title?.takeIf { it.isNotBlank() } ?: entry.meta.title,
                    url = url ?: entry.meta.url,
                    isLoading = false,
                    progress = 100,
                    canGoBack = view.canGoBack(),
                    canGoForward = view.canGoForward()
                )
                listener.onMetaChanged(accountId, entry.meta)
                val acc = listener.getAccountRecord(accountId)
                buildInitScriptList(acc?.timezone).forEach { view.evaluateJavascript(it, null) }
                syncColorSchemeJs(view)
                scope.launch(Dispatchers.Main) {
                    syncPluginsToEntry(entry)
                    if (!foreground && listener.getSettings().pauseBackgroundConnections) {
                        evaluateJsInternal(view, "window.__museSetBgSuspended && window.__museSetBgSuspended(true);")
                    }
                }
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    entry.meta = entry.meta.copy(
                        isLoading = false,
                        errorMessage = error?.description?.toString() ?: "页面加载失败"
                    )
                    listener.onMetaChanged(accountId, entry.meta)
                }
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                super.onProgressChanged(view, newProgress)
                entry.meta = entry.meta.copy(
                    progress = newProgress,
                    isLoading = newProgress < 100,
                    canGoBack = view?.canGoBack() ?: entry.meta.canGoBack,
                    canGoForward = view?.canGoForward() ?: entry.meta.canGoForward
                )
                listener.onMetaChanged(accountId, entry.meta)
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                super.onReceivedTitle(view, title)
                if (!title.isNullOrBlank()) {
                    entry.meta = entry.meta.copy(title = title)
                    listener.onMetaChanged(accountId, entry.meta)
                }
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                val handler = fileChooserHandler
                if (handler != null) {
                    handler(filePathCallback)
                    return true
                }
                filePathCallback?.onReceiveValue(null)
                return false
            }
        }

        warmPool[accountId] = entry
        prepareViewportBeforeLoad(wv, foreground)
        wv.loadUrl(HOME_URL)
        return entry
    }

    private fun buildInitScriptList(timezone: String?): List<String> {
        val list = mutableListOf(
            MuseScripts.colorSchemeBridgeInitJs(isSystemDarkMode()),
            MuseScripts.backgroundRafInitJs,
            MuseScripts.backgroundSuspendInitJs,
            MuseScripts.netHookInitJs,
            MuseScripts.runtimeInitJs
        )
        if (!timezone.isNullOrBlank()) {
            list.add(0, MuseScripts.timezoneOverrideJs(timezone))
        }
        return list
    }

    private suspend fun syncPluginsToEntry(entry: WarmEntry) {
        val payload = listener.getPluginSyncPayload()
        val js = MuseScripts.buildSyncPluginsJs(
            autoApprove = payload.autoApprove,
            cooldownMs = payload.cooldownMs,
            extraDanger = payload.extraDanger,
            slashEnabled = payload.slashEnabled,
            slashItems = payload.slashItems,
            customCss = payload.customCss
        )
        evaluateJsInternal(entry.webView, js)
    }

    private fun applySettingsToEntry(entry: WarmEntry, account: MuseAccountRecord?) {
        val isDark = isSystemDarkMode()
        syncThemeCookie(entry.cookieManager, isDark)
        applyDarkModeSettings(entry.webView, isDark)
        val useDesktop = listener.getSettings().desktopUserAgent
        val targetUa = if (useDesktop) DESKTOP_UA else entry.defaultUserAgent
        entry.webView.settings.loadWithOverviewMode = useDesktop
        if (entry.webView.settings.userAgentString != targetUa) {
            entry.webView.settings.userAgentString = targetUa
            if (!useDesktop) {
                clearStaleDesktopViewportCookies(entry.cookieManager)
            }
            if (entry.ready) {
                entry.webView.reload()
            }
        }
        entry.proxyKey = account?.proxyUrl?.trim().orEmpty()
    }

    private fun isSystemDarkMode(): Boolean {
        systemDarkOverride?.let { return it }
        return (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    private fun applyDarkModeSettings(webView: WebView, isDark: Boolean = isSystemDarkMode()) {
        webView.setBackgroundColor(if (isDark) MUSE_DARK_BG else MUSE_LIGHT_BG)
        val settings = webView.settings
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, true)
        } else if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
            @Suppress("DEPRECATION")
            WebSettingsCompat.setForceDark(settings, WebSettingsCompat.FORCE_DARK_AUTO)
            if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK_STRATEGY)) {
                @Suppress("DEPRECATION")
                WebSettingsCompat.setForceDarkStrategy(
                    settings,
                    WebSettingsCompat.DARK_STRATEGY_PREFER_WEB_THEME_OVER_USER_AGENT_DARKENING
                )
            }
        }
    }

    private fun syncThemeCookie(cm: CookieManager, isDark: Boolean) {
        val mode = if (isDark) "dark" else "light"
        val existingRaw = cm.getCookie(HOME_URL).orEmpty()
        val existingThemeVal = existingRaw.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("theme=") }
            ?.substringAfter("theme=")
        val nextJson = runCatching {
            if (!existingThemeVal.isNullOrBlank()) {
                val decoded = URLDecoder.decode(existingThemeVal, "UTF-8")
                if (decoded.startsWith("{") && decoded.endsWith("}")) {
                    val modeRegex = Regex("\"mode\"\\s*:\\s*\"[^\"]*\"")
                    if (modeRegex.containsMatchIn(decoded)) {
                        modeRegex.replace(decoded, "\"mode\":\"$mode\"")
                    } else if (decoded == "{}") {
                        "{\"mode\":\"$mode\"}"
                    } else {
                        "{\"mode\":\"$mode\"," + decoded.drop(1)
                    }
                } else {
                    "{\"mode\":\"$mode\"}"
                }
            } else {
                "{\"mode\":\"$mode\"}"
            }
        }.getOrDefault("{\"mode\":\"$mode\"}")
        val encoded = URLEncoder.encode(nextJson, "UTF-8")
        cm.setCookie(HOME_URL, "theme=$encoded; Path=/; Max-Age=31536000; SameSite=Lax; Secure")
        cm.flush()
    }

    private fun syncColorSchemeJs(webView: WebView, isDark: Boolean = isSystemDarkMode()) {
        webView.evaluateJavascript(MuseScripts.colorSchemeSyncJs(isDark), null)
    }

    private fun clearStaleDesktopViewportCookies(cm: CookieManager) {
        cm.setCookie(HOME_URL, "wd=; Path=/; Max-Age=0")
        cm.setCookie(HOME_URL, "wd=; Path=/; Domain=.muse.ai; Max-Age=0")
        cm.setCookie(HOME_URL, "viewport=; Path=/; Max-Age=0")
        cm.setCookie(HOME_URL, "viewport=; Path=/; Domain=.muse.ai; Max-Age=0")
        cm.flush()
    }

    private fun prepareViewportBeforeLoad(wv: WebView, foreground: Boolean) {
        val container = attachedContainer
        if (foreground && container != null) {
            mountToContainer(wv, container)
        }
        val targetW = container?.width?.takeIf { it > 0 }
            ?: context.resources.displayMetrics.widthPixels
        val targetH = container?.height?.takeIf { it > 0 }
            ?: context.resources.displayMetrics.heightPixels
        if (targetW > 0 && targetH > 0 && (wv.width != targetW || wv.height != targetH)) {
            wv.measure(
                View.MeasureSpec.makeMeasureSpec(targetW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(targetH, View.MeasureSpec.EXACTLY)
            )
            wv.layout(0, 0, targetW, targetH)
        }
    }

    private fun applyProxyForAccount(proxyUrl: String?) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        val clean = proxyUrl?.trim().orEmpty()
        if (clean == (currentProxyApplied ?: "")) return
        currentProxyApplied = clean
        if (clean.isEmpty()) {
            runCatching {
                ProxyController.getInstance().clearProxyOverride(mainExecutor) {}
            }
        } else {
            runCatching {
                val config = ProxyConfig.Builder()
                    .addProxyRule(clean)
                    .build()
                ProxyController.getInstance().setProxyOverride(config, mainExecutor) {}
            }
        }
    }

    private suspend fun snapshotFallbackAccount(accountId: String, wv: WebView) {
        val cookies = readCookies(accountId)
        listener.onCookiesSnapshotNeeded(accountId, cookies)
        val lsRaw = evaluateJsInternal(
            wv,
            "(() => { try { return JSON.stringify(Object.assign({}, localStorage)); } catch(_) { return '{}'; } })();"
        )
        if (!lsRaw.isNullOrBlank()) {
            fallbackLocalStorageSnapshots[accountId] = lsRaw
        }
        evaluateJsInternal(wv, "try{localStorage.clear();sessionStorage.clear();}catch(_){}")
        clearCookies(CookieManager.getInstance())
    }

    private fun getCookieManagerForAccount(accountId: String): CookieManager {
        return if (isolationMode == IsolationMode.NATIVE_PROFILE) {
            ProfileStore.getInstance().getOrCreateProfile("muse_$accountId").cookieManager
        } else {
            CookieManager.getInstance()
        }
    }

    private fun clearCookies(cm: CookieManager) {
        cm.removeAllCookies(null)
        cm.flush()
    }

    private fun parseCookieHeaderInto(rawHeader: String, domain: String, out: MutableList<CookieSpec>) {
        if (rawHeader.isBlank()) return
        rawHeader.split(";").forEach { part ->
            val idx = part.indexOf('=')
            if (idx > 0) {
                val name = part.substring(0, idx).trim()
                val value = part.substring(idx + 1).trim()
                if (name.isNotEmpty() && out.none { it.name == name && it.domain == domain }) {
                    out.add(CookieSpec(name = name, value = value, domain = domain, path = "/", secure = true))
                }
            }
        }
    }

    private fun mountToContainer(wv: WebView, container: FrameLayout) {
        if (wv.parent === container) return
        (wv.parent as? ViewGroup)?.removeView(wv)
        container.removeAllViews()
        container.addView(
            wv,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
    }

    private suspend fun evaluateJsInternal(wv: WebView, script: String): String? =
        suspendCancellableCoroutine { cont ->
            wv.evaluateJavascript(script) { raw ->
                if (!cont.isActive) return@evaluateJavascript
                if (raw == null || raw == "null") {
                    cont.resume(null)
                } else if (raw.startsWith("\"") && raw.endsWith("\"")) {
                    val unquoted = runCatching { json.decodeFromString<String>(raw) }.getOrNull() ?: raw
                    cont.resume(unquoted)
                } else {
                    cont.resume(raw)
                }
            }
        }
}
