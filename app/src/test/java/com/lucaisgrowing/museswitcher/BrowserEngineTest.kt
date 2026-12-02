package com.lucaisgrowing.museswitcher

import com.lucaisgrowing.museswitcher.browser.MuseScripts
import com.lucaisgrowing.museswitcher.browser.PartitionedBrowserPool
import com.lucaisgrowing.museswitcher.data.StoreRepository
import com.lucaisgrowing.museswitcher.engine.EligibleMember
import com.lucaisgrowing.museswitcher.engine.GroupEngine
import com.lucaisgrowing.museswitcher.model.*
import org.junit.Assert.*
import org.junit.Test

class BrowserEngineTest {

    @Test
    fun `site adapter matching handles exact host wildcard subdomain custom override and generic fallback`() {
        val customAdapter = SiteAdapterConfig(
            id = "custom-claude",
            name = "Custom Claude",
            hostPatterns = listOf("claude.ai", "*.anthropic.com"),
            composerSelectors = listOf("div.ProseMirror")
        )
        val adapters = StoreRepository.mergeSiteAdapters(listOf(customAdapter))

        val museExact = MuseScripts.resolveAdapterForHost(adapters, "muse.ai")
        assertEquals("muse", museExact.id)

        val museSub = MuseScripts.resolveAdapterForHost(adapters, "app.muse.ai")
        assertEquals("muse", museSub.id)

        val claudeMatch = MuseScripts.resolveAdapterForHost(adapters, "claude.ai")
        assertEquals("custom-claude", claudeMatch.id)

        val anthropicSub = MuseScripts.resolveAdapterForHost(adapters, "console.anthropic.com")
        assertEquals("custom-claude", anthropicSub.id)

        val genericFallback = MuseScripts.resolveAdapterForHost(adapters, "unknown-ai-site.example.org")
        assertEquals("generic", genericFallback.id)
    }

    @Test
    fun `js injection builders safely serialize prompts quotes and adapter config`() {
        val tzJs = MuseScripts.timezoneOverrideJs("Asia/Tokyo")
        assertTrue(tzJs.contains("\"Asia/Tokyo\""))
        assertTrue(tzJs.contains("Intl.DateTimeFormat"))

        val bridgeDark = MuseScripts.colorSchemeBridgeInitJs(true)
        assertTrue(bridgeDark.contains("window.__museSystemDark = true;"))
        assertTrue(bridgeDark.contains("prefers-color-scheme"))
        assertTrue(bridgeDark.contains("MutationObserver"))

        val darkJs = MuseScripts.colorSchemeSyncJs(true)
        assertTrue(darkJs.contains("__museApplySystemColorScheme(true)"))
        assertTrue(darkJs.contains("classList.add('dark')"))

        val lightJs = MuseScripts.colorSchemeSyncJs(false)
        assertTrue(lightJs.contains("__museApplySystemColorScheme(false)"))
        assertTrue(lightJs.contains("classList.add('light')"))

        val adapter = StoreRepository.resolveAdapterForHost(emptyList(), "muse.ai")
        val promptWithSpecialChars = "第一行 \"引用\"\n第二行 '单引号' \\反斜杠"
        val sendJs = MuseScripts.buildGroupSendJs(adapter, "job_1234", promptWithSpecialChars)
        assertTrue(sendJs.contains("\"job_1234\""))
        assertTrue(sendJs.contains("window.__museGroupJobs"))
        assertTrue(sendJs.contains("textarea"))
        assertTrue(sendJs.contains("\\\"引用\\\""))

        val pollJs = MuseScripts.buildGroupPollJs(adapter, "job_1234")
        assertTrue(pollJs.contains("\"job_1234\""))
        assertTrue(pollJs.contains("quietMs >= 3200"))

        val injectAuto = MuseScripts.buildInjectComposerJs("总结要点", autoSubmit = true)
        assertTrue(injectAuto.contains("const autoSubmit = true;"))
        assertTrue(injectAuto.contains("\"总结要点\""))

        val injectManual = MuseScripts.buildInjectComposerJs("继续深入", autoSubmit = false)
        assertTrue(injectManual.contains("const autoSubmit = false;"))

        val syncJs = MuseScripts.buildSyncPluginsJs(
            autoApprove = true,
            cooldownMs = 3500,
            extraDanger = "drop table,rm -rf",
            slashEnabled = true,
            slashItems = listOf(PluginSlashCommand("sum", "总结", "快速总结", "请总结：{{input}}")),
            customCss = "body { font-size: 14px; }"
        )
        assertTrue(syncJs.contains("window.__museAutoApprove = true;"))
        assertTrue(syncJs.contains("window.__museAutoApproveCooldownMs = 3500;"))
        assertTrue(syncJs.contains("\"command\":\"sum\""))
        assertTrue(syncJs.contains("font-size: 14px;"))
    }

    @Test
    fun `group prompt builder constructs parallel review and a2a relay prompts properly`() {
        val m1 = MemberKey(MemberKind.MUSE, "acc-1")
        val m2 = MemberKey(MemberKind.API, "api-1")
        val eligible = listOf(
            EligibleMember(m1, "Muse主号"),
            EligibleMember(m2, "GPT助手")
        )
        val baseGroup = GroupChatRecord(
            id = "grp-1",
            name = "架构评审群",
            members = listOf(m1, m2),
            sharedContext = "项目采用 Kotlin + Jetpack Compose",
            sharedSkills = listOf(
                GroupSharedSkill("sk-1", "严格校验", "", "必须列出边界条件", enabled = true),
                GroupSharedSkill("sk-2", "禁用技能", "", "不应出现", enabled = false)
            ),
            memberRoles = listOf(GroupMemberRole(m1, "架构师")),
            workflowMode = GroupWorkflowMode.A2A_RELAY,
            maxRelayHops = 2
        )

        val built = GroupEngine.buildGroupMemberPrompt(
            group = baseGroup,
            memberKey = m1,
            memberAlias = "Muse主号",
            eligible = eligible,
            rawUserContent = "@Muse主号 请评估多容器隔离方案",
            stageInstruction = null,
            includeKnowledge = true,
            hopDepth = 0
        )

        assertTrue(built.systemPrompt.contains("你的群聊角色：架构师"))
        assertTrue(built.systemPrompt.contains("Kotlin + Jetpack Compose"))
        assertTrue(built.systemPrompt.contains("《严格校验》"))
        assertFalse(built.systemPrompt.contains("禁用技能"))
        assertTrue(built.systemPrompt.contains("[A2A 接力规则]"))
        assertTrue(built.systemPrompt.contains("@GPT助手"))
        assertEquals("请评估多容器隔离方案", built.userPrompt)
        assertTrue(built.combinedWebPrompt.contains("[当前问题]\n请评估多容器隔离方案"))

        val critiqueInstr = GroupEngine.buildReviewStageInstruction(
            stage = "critique",
            draftText = "初稿内容",
            draftAuthor = "Muse主号"
        )
        assertTrue(critiqueInstr.contains("交叉评审"))
        assertTrue(critiqueInstr.contains("Muse主号"))
        assertTrue(critiqueInstr.contains("初稿内容"))

        val relayNext = GroupEngine.resolveRelayNextTargets(
            replyContent = "我已经完成初步分析，请 @GPT助手 补充测试方案。",
            currentMember = m1,
            eligible = eligible,
            groupMembers = baseGroup.members,
            hopDepth = 0,
            maxRelayHops = 2
        )
        assertEquals(listOf(m2), relayNext)
    }

    @Test
    fun `mobile mode skips desktop viewport hint cookies`() {
        assertTrue(PartitionedBrowserPool.shouldSkipCookieForMode("wd", false))
        assertTrue(PartitionedBrowserPool.shouldSkipCookieForMode("viewport", false))
        assertFalse(PartitionedBrowserPool.shouldSkipCookieForMode("wd", true))
        assertFalse(PartitionedBrowserPool.shouldSkipCookieForMode("c_user", false))
    }
}
