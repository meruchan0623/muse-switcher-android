package com.lucaisgrowing.museswitcher

import com.lucaisgrowing.museswitcher.crypto.CookieAndCrypto
import com.lucaisgrowing.museswitcher.data.StoreRepository
import com.lucaisgrowing.museswitcher.engine.EligibleMember
import com.lucaisgrowing.museswitcher.engine.GroupEngine
import com.lucaisgrowing.museswitcher.model.*
import com.lucaisgrowing.museswitcher.network.ExternalTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

class CoreEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun backupEncryption_splits16ByteTag_andRoundTrips() {
        val payload = BackupPayload(
            exportedAtMs = 1_700_000_000_000L,
            accounts = listOf(
                MuseAccountRecord(
                    id = "acc-1",
                    alias = "主号",
                    email = "user@example.org",
                    authState = AuthState.AUTHENTICATED,
                    quotaPercent = 80
                )
            ),
            accountCookies = mapOf(
                "acc-1" to listOf(
                    CookieSpec(
                        name = "session_token",
                        value = "secret-val",
                        domain = ".muse.ai",
                        httpOnly = true,
                        secure = true,
                        expirationDate = 1_900_000_000.0
                    )
                )
            ),
            skills = StoreRepository.defaultSkills(1_700_000_000_000L),
            quickPrompts = StoreRepository.defaultQuickPrompts()
        )

        val env = CookieAndCrypto.encryptBackupPayload(payload, "muse-pass-1234")
        assertEquals("muse-switcher-backup-v1", env.format)
        assertEquals("pbkdf2-sha256", env.kdf)
        assertEquals(120_000, env.iterations)
        assertEquals(16, Base64.getDecoder().decode(env.salt).size)
        assertEquals(12, Base64.getDecoder().decode(env.iv).size)
        assertEquals(16, Base64.getDecoder().decode(env.tag).size)
        assertTrue(Base64.getDecoder().decode(env.ciphertext).isNotEmpty())
        assertEquals(1, env.summary.accountCount)
        assertEquals(1, env.summary.cookieAccountCount)

        val rawBytes = CookieAndCrypto.encryptBackupBytes(payload, "muse-pass-1234")
        val restored = CookieAndCrypto.decryptBackupEnvelope(rawBytes, "muse-pass-1234")
        assertEquals(1, restored.accounts.size)
        assertEquals("主号", restored.accounts[0].alias)
        assertEquals("secret-val", restored.accountCookies["acc-1"]?.first()?.value)
        assertEquals(4, restored.quickPrompts.size)
    }

    @Test
    fun backupDecryption_wrongPassphraseThrows() {
        val payload = BackupPayload(
            accounts = listOf(MuseAccountRecord(id = "a1", alias = "Test"))
        )
        val rawBytes = CookieAndCrypto.encryptBackupBytes(payload, "correct-pass")
        val err = assertThrows(IllegalArgumentException::class.java) {
            CookieAndCrypto.decryptBackupEnvelope(rawBytes, "wrong-pass")
        }
        assertTrue(err.message?.contains("解密失败") == true)
    }

    @Test
    fun cookieParsing_supportsJsonNetscapeAndHeader_andFiltersDomains() {
        val futureSec = (System.currentTimeMillis() / 1000.0) + 86400.0 * 30

        // 1. JSON format (including non-muse domain that should be filtered)
        val jsonInput = """
            [
              {"name":"c_user","value":"12345","domain":".muse.ai","path":"/","secure":true,"httpOnly":true,"expirationDate":$futureSec},
              {"name":"other_site","value":"abc","domain":".google.com","path":"/","secure":true,"expirationDate":$futureSec}
            ]
        """.trimIndent()
        val fromJson = CookieAndCrypto.parseCookieInput(jsonInput)
        assertEquals(1, fromJson.size)
        assertEquals("c_user", fromJson[0].name)
        assertTrue(fromJson[0].httpOnly)

        // 2. Netscape cookies.txt format roundtrip
        val netscape = CookieAndCrypto.formatCookiesAsNetscape(fromJson)
        val fromNetscape = CookieAndCrypto.parseCookieInput(netscape)
        assertEquals(1, fromNetscape.size)
        assertEquals("c_user", fromNetscape[0].name)
        assertEquals("12345", fromNetscape[0].value)
        assertTrue(fromNetscape[0].httpOnly)

        // 3. HTTP Cookie: header format
        val headerInput = "Cookie: sid=xyz123; __Host-auth=token999"
        val fromHeader = CookieAndCrypto.parseCookieInput(headerInput)
        assertEquals(2, fromHeader.size)
        assertEquals("sid", fromHeader[0].name)
        assertEquals("muse.ai", fromHeader[1].domain)
        assertEquals(true, fromHeader[1].hostOnly)

        val headerOut = CookieAndCrypto.formatCookiesAsHeader(fromHeader)
        assertTrue(headerOut.contains("sid=xyz123"))
        assertTrue(headerOut.contains("__Host-auth=token999"))
    }

    @Test
    fun cookieExpiryAndEmailHint_andLegacyChromeImport() {
        val nowMs = 1_700_000_000_000L
        val futureSec = (nowMs / 1000.0) + 3600.0
        // JWT payload: {"email":"alice.dev@gmail.com"} -> eyJlbWFpbCI6ImFsaWNlLmRldkBnbWFpbC5jb20ifQ
        val jwt = "eyJhbGciOiJub25lIn0.eyJlbWFpbCI6ImFsaWNlLmRldkBnbWFpbC5jb20ifQ.sig"
        val cookies = listOf(
            CookieSpec(name = "_ga", value = "GA1.2.1", domain = ".muse.ai", expirationDate = futureSec + 99999),
            CookieSpec(name = "auth_jwt", value = jwt, domain = ".muse.ai", httpOnly = true, expirationDate = futureSec)
        )
        val summary = CookieAndCrypto.summarizeCookieExpiry(cookies, nowMs)
        assertFalse(summary.sessionOnly)
        assertEquals((futureSec * 1000.0).toLong(), summary.expiresAtMs)

        val email = CookieAndCrypto.extractEmailHintFromCookies(cookies)
        assertEquals("alice.dev@gmail.com", email)

        val legacyJson = """
            {
              "profiles": {
                "p1": {
                  "name": "Chrome一号",
                  "note": "work",
                  "savedAt": 1700000000000,
                  "cookies": [{"name":"xs","value":"v1","domain":".muse.ai"}]
                }
              }
            }
        """.trimIndent().toByteArray()
        val legacy = CookieAndCrypto.parseLegacyChromeExtensionExport(legacyJson)
        assertEquals(1, legacy.size)
        assertEquals("Chrome一号", legacy[0].alias)
        assertEquals("xs", legacy[0].cookies[0].name)
    }

    @Test
    fun skillMarkdown_parseAndSerializeRoundtrip() {
        val md = """
            ---
            name: "架构审校"
            slug: "arch-check"
            description: "检查并发与安全边界"
            category: "工程"
            scope: "group_chat"
            enabled: true
            ---

            请重点核查并发竞争、事务一致性和权限边界。
        """.trimIndent()

        val parsed = CookieAndCrypto.parseSkillMarkdown(md)
        assertEquals("架构审校", parsed.name)
        assertEquals("arch-check", parsed.slug)
        assertEquals(SkillScope.GROUP_CHAT, parsed.scope)
        assertTrue(parsed.enabled)
        assertTrue(parsed.content.contains("并发竞争"))

        val serialized = CookieAndCrypto.serializeSkillMarkdown(parsed)
        val reparsed = CookieAndCrypto.parseSkillMarkdown(serialized)
        assertEquals(parsed.name, reparsed.name)
        assertEquals(parsed.slug, reparsed.slug)
        assertEquals(parsed.scope, reparsed.scope)
        assertEquals(parsed.content, reparsed.content)
    }

    @Test
    fun groupEngine_quotaEvaluationAndStickyCooldownSelection() {
        val unlimited = MuseAccountRecord(
            id = "u1",
            alias = "无限",
            authState = AuthState.AUTHENTICATED,
            quotaDetail = QuotaDetail(planValue = "无限额度")
        )
        assertEquals(0, GroupEngine.evaluateAccountQuota(unlimited).tier)
        assertFalse(GroupEngine.evaluateAccountQuota(unlimited).depleted)

        val planDepletedWithExtra = MuseAccountRecord(
            id = "e1",
            alias = "有额外额度",
            authState = AuthState.AUTHENTICATED,
            quotaDetail = QuotaDetail(
                planValue = "已用尽",
                planUsedPercent = 100,
                extraValue = "剩余 60%",
                extraUsedPercent = 40
            )
        )
        val evalExtra = GroupEngine.evaluateAccountQuota(planDepletedWithExtra)
        assertFalse(evalExtra.depleted)
        assertTrue(evalExtra.stickyOk)
        assertEquals(2, evalExtra.tier)
        assertEquals(40, evalExtra.effectiveUsedPercent)

        val lowQuota = MuseAccountRecord(
            id = "l1",
            alias = "低额度",
            authState = AuthState.AUTHENTICATED,
            quotaPercent = 10 // 90% used >= 85%
        )
        val evalLow = GroupEngine.evaluateAccountQuota(lowQuota)
        assertFalse(evalLow.depleted)
        assertFalse(evalLow.stickyOk)
        assertEquals(4, evalLow.tier)

        val now = 1_000_000L
        val healthy = MuseAccountRecord(
            id = "h1",
            alias = "健康",
            authState = AuthState.AUTHENTICATED,
            quotaPercent = 70 // 30% used
        )
        // If healthy is in 120s cooldown, selectBestQuotaAccount picks planDepletedWithExtra over it
        val picked = GroupEngine.selectBestQuotaAccount(
            accounts = listOf(healthy, planDepletedWithExtra, lowQuota),
            activeAccountId = "l1",
            cooldownUntilMs = mapOf("h1" to now + 60_000L),
            nowMs = now
        )
        assertEquals("e1", picked?.id)
    }

    @Test
    fun groupEngine_atMentionRoutingAndStrip() {
        val m1 = MemberKey(MemberKind.MUSE, "acc-1")
        val m2 = MemberKey(MemberKind.API, "api-1")
        val eligible = listOf(
            EligibleMember(m1, "Muse 主号"),
            EligibleMember(m2, "DeepSeek")
        )

        val parsed = GroupEngine.parseAtMentions("请 @DeepSeek 和 @muse 帮我看下 test@example.com", eligible)
        assertFalse(parsed.mentionAll)
        assertEquals(listOf(m2), parsed.keys)
        assertEquals(listOf("muse"), parsed.channels)

        val stripped = GroupEngine.stripRoutingMentions("@DeepSeek @muse 请分析性能瓶颈", eligible)
        assertEquals("请分析性能瓶颈", stripped)

        val parsedAll = GroupEngine.parseAtMentions("@全体成员 汇总结论", eligible)
        assertTrue(parsedAll.mentionAll)
    }

    @Test
    fun storeRepository_atomicPersistenceAndDefaults() {
        val file = File(tempFolder.root, "muse-store.json")
        val repo = StoreRepository(file)

        val initial = repo.load()
        assertEquals(4, initial.quickPrompts.size)
        assertEquals("总结要点", initial.quickPrompts[0].label)
        assertEquals(5, initial.plugins.count { it.builtin })

        val updated = initial.copy(
            accounts = listOf(MuseAccountRecord(id = "a1", alias = "测试号"))
        )
        repo.save(updated)

        assertTrue(file.exists())
        assertFalse(File(tempFolder.root, "muse-store.json.tmp").exists())

        val reloaded = repo.load()
        assertEquals(1, reloaded.accounts.size)
        assertEquals("测试号", reloaded.accounts[0].alias)

        val museAdapter = StoreRepository.resolveAdapterForHost(emptyList(), "www.muse.ai")
        assertEquals("muse", museAdapter.id)
        val fallbackAdapter = StoreRepository.resolveAdapterForHost(emptyList(), "other.example.com")
        assertEquals("generic", fallbackAdapter.id)
    }

    @Test
    fun storeRepository_reorderAccountsByIds_persistsOrderAndPreservesMissing() {
        val file = File(tempFolder.root, "reorder-store.json")
        val repo = StoreRepository(file)
        val initialAccounts = listOf(
            MuseAccountRecord(id = "a1", alias = "账号1"),
            MuseAccountRecord(id = "a2", alias = "账号2"),
            MuseAccountRecord(id = "a3", alias = "账号3"),
            MuseAccountRecord(id = "a4", alias = "账号4")
        )

        val reordered = StoreRepository.reorderAccountsByIds(
            accounts = initialAccounts,
            orderedIds = listOf("a3", "a1", "unknown-id", "a3")
        )
        assertEquals(listOf("a3", "a1", "a2", "a4"), reordered.map { it.id })

        val store = repo.load().copy(accounts = reordered)
        repo.save(store)
        val reloaded = repo.load()
        assertEquals(listOf("a3", "a1", "a2", "a4"), reloaded.accounts.map { it.id })
    }

    @Test
    fun externalTransport_validationHelpers() {
        assertEquals(
            "socks5://127.0.0.1:7890",
            ExternalTransport.normalizeAccountProxy("  socks5://127.0.0.1:7890 ")
        )
        assertThrows(IllegalArgumentException::class.java) {
            ExternalTransport.normalizeAccountProxy("ftp://127.0.0.1:21")
        }

        assertEquals(
            "https://dav.example.com/sync/muse-switcher-sync.musebackup",
            ExternalTransport.resolveWebDavUrl(WebDavConfig(url = "https://dav.example.com/sync/"))
        )
        assertThrows(IllegalArgumentException::class.java) {
            ExternalTransport.resolveWebDavUrl(WebDavConfig(url = "http://dav.example.com/sync"))
        }
        assertEquals(
            "http://192.168.1.10:5005/muse-switcher-sync.musebackup",
            ExternalTransport.resolveWebDavUrl(WebDavConfig(url = "http://192.168.1.10:5005"))
        )
        assertEquals(
            "http://172.16.10.2:8080/dav/muse-switcher-sync.musebackup",
            ExternalTransport.resolveWebDavUrl(WebDavConfig(url = "http://172.16.10.2:8080/dav"))
        )

        // Strip invisible BOM / zero-width chars in URL, username, filename while preserving password spaces
        val dirtyCfg = WebDavConfig(
            url = "\uFEFFhttps://cloud.example.com/remote.php/dav/files/admin\uFEFF\u200B ",
            username = " admin\uFEFF ",
            password = " my pass\uFEFF\u200B ",
            filename = "\uFEFFsync.musebackup\u200B"
        )
        val cleanCfg = ExternalTransport.sanitizeWebDavConfig(dirtyCfg)
        assertEquals("https://cloud.example.com/remote.php/dav/files/admin", cleanCfg.url)
        assertEquals("admin", cleanCfg.username)
        assertEquals(" my pass ", cleanCfg.password)
        assertEquals("sync.musebackup", cleanCfg.filename)
        assertEquals(
            "https://cloud.example.com/remote.php/dav/files/admin/sync.musebackup",
            ExternalTransport.resolveWebDavUrl(dirtyCfg)
        )

        // testWebDavConnection returns failure result (never throws) on invalid/empty/public HTTP URL
        runBlocking {
            val emptyRes = ExternalTransport.testWebDavConnection(WebDavConfig(url = ""))
            assertFalse(emptyRes.ok)
            val httpPublicRes = ExternalTransport.testWebDavConnection(WebDavConfig(url = "http://dav.example.com/sync"))
            assertFalse(httpPublicRes.ok)
            assertTrue(httpPublicRes.message.contains("HTTPS"))
        }

        // StoreRepository cleans persisted WebDAV BOM on load
        val storeFile = File(tempFolder.root, "dirty-webdav-store.json")
        val repo = StoreRepository(storeFile)
        val dirtyStore = repo.load().copy(
            settings = AppSettings(
                webdav = WebDavConfig(url = "https://cloud.example.com/dav/admin\uFEFF")
            )
        )
        repo.save(dirtyStore)
        assertEquals("https://cloud.example.com/dav/admin", repo.load().settings.webdav.url)

        assertTrue(ExternalTransport.compareSemver("1.3.0", "v1.3.1") < 0)
        assertEquals(0, ExternalTransport.compareSemver("v1.3.0", "1.3.0"))
        assertTrue(ExternalTransport.compareSemver("1.4.0", "1.3.9") > 0)
    }
}
