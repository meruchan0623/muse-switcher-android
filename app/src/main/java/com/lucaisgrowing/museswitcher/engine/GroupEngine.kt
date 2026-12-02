package com.lucaisgrowing.museswitcher.engine

import com.lucaisgrowing.museswitcher.model.*

data class EligibleMember(
    val key: MemberKey,
    val alias: String
)

data class BuiltMemberPrompt(
    val systemPrompt: String,
    val userPrompt: String,
    val combinedWebPrompt: String
)

object GroupEngine {

    const val AUTO_ROUTE_STICKY_MAX_USED_PCT = 85
    const val AUTO_ROUTE_COOLDOWN_MS = 120_000L

    private fun isDepletedText(s: String?): Boolean {
        val v = (s ?: "").lowercase()
        return v.contains("已用尽") ||
            v.contains("耗尽") ||
            v.contains("depleted") ||
            v == "0%" ||
            v == "已使用 100%"
    }

    private fun isLowText(s: String?): Boolean {
        val v = (s ?: "").lowercase()
        return v.contains("偏低") || v.contains("low")
    }

    private fun isUnlimitedText(s: String?): Boolean {
        val v = (s ?: "").lowercase()
        return v.contains("无限") || v.contains("unlimited")
    }

    fun evaluateAccountQuota(acc: MuseAccountRecord): AccountQuotaEval {
        val d = acc.quotaDetail
        if (d != null) {
            if (isUnlimitedText(d.planValue)) {
                return AccountQuotaEval(depleted = false, stickyOk = true, tier = 0, effectiveUsedPercent = 0)
            }
            val planDepleted = (d.planUsedPercent ?: -1) >= 100 || isDepletedText(d.planValue)
            val planLow = !planDepleted &&
                ((d.planUsedPercent ?: -1) >= AUTO_ROUTE_STICKY_MAX_USED_PCT || isLowText(d.planValue))
            val hasExtra = d.extraLabel != null || d.extraValue != null || d.extraUsedPercent != null
            val extraDepleted = hasExtra &&
                ((d.extraUsedPercent ?: -1) >= 100 || isDepletedText(d.extraValue))
            val extraLow = hasExtra && !extraDepleted &&
                ((d.extraUsedPercent ?: -1) >= AUTO_ROUTE_STICKY_MAX_USED_PCT || isLowText(d.extraValue))

            if (planDepleted) {
                if (hasExtra && !extraDepleted) {
                    return AccountQuotaEval(
                        depleted = false,
                        stickyOk = !extraLow,
                        tier = if (extraLow) 4 else 2,
                        effectiveUsedPercent = d.extraUsedPercent ?: if (extraLow) 90 else 35
                    )
                }
                return AccountQuotaEval(depleted = true, stickyOk = false, tier = 9, effectiveUsedPercent = 100)
            }

            return AccountQuotaEval(
                depleted = false,
                stickyOk = !planLow,
                tier = if (planLow) 4 else 1,
                effectiveUsedPercent = d.planUsedPercent ?: if (planLow) 90 else 40
            )
        }

        if (isDepletedText(acc.quotaText)) {
            return AccountQuotaEval(depleted = true, stickyOk = false, tier = 9, effectiveUsedPercent = 100)
        }
        val rem = acc.quotaPercent
        if (rem != null) {
            val used = (100 - rem).coerceIn(0, 100)
            if (used >= 100) {
                return AccountQuotaEval(depleted = true, stickyOk = false, tier = 9, effectiveUsedPercent = 100)
            }
            val low = used >= AUTO_ROUTE_STICKY_MAX_USED_PCT || isLowText(acc.quotaText)
            return AccountQuotaEval(
                depleted = false,
                stickyOk = !low,
                tier = if (low) 4 else 2,
                effectiveUsedPercent = used
            )
        }

        return AccountQuotaEval(depleted = false, stickyOk = true, tier = 3, effectiveUsedPercent = 50)
    }

    /**
     * 120s 冷却粘性智能选号：
     * - 排除 logged_out 与已耗尽账号，优先选择未处于 120s 冷却期内且额度最优的账号。
     * - 若当前激活账号 stickyOk 且不在冷却期、且未要求强制切换，可保持当前账号（粘性）。
     */
    fun selectBestQuotaAccount(
        accounts: List<MuseAccountRecord>,
        activeAccountId: String? = null,
        cooldownUntilMs: Map<String, Long> = emptyMap(),
        nowMs: Long = System.currentTimeMillis(),
        preferStickyActive: Boolean = true
    ): MuseAccountRecord? {
        val candidates = accounts.filter { it.authState != AuthState.LOGGED_OUT }
        if (candidates.isEmpty()) return null

        val evaluated = candidates.map { acc ->
            val eval = evaluateAccountQuota(acc)
            val inCooldown = (cooldownUntilMs[acc.id] ?: 0L) > nowMs
            Triple(acc, eval, inCooldown)
        }

        if (preferStickyActive && activeAccountId != null) {
            val active = evaluated.firstOrNull { it.first.id == activeAccountId }
            if (active != null && !active.second.depleted && active.second.stickyOk && !active.third) {
                return active.first
            }
        }

        val sorted = evaluated
            .filter { !it.second.depleted }
            .sortedWith(
                compareBy<Triple<MuseAccountRecord, AccountQuotaEval, Boolean>> { it.third } // not in cooldown first
                    .thenBy { it.second.tier }
                    .thenBy { it.second.effectiveUsedPercent }
                    .thenByDescending { it.first.authState == AuthState.AUTHENTICATED }
                    .thenByDescending { it.first.pinned }
            )

        return sorted.firstOrNull()?.first
    }

    private fun isAsciiAlnum(c: Char?): Boolean {
        if (c == null) return false
        return c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9'
    }

    fun parseAtMentions(content: String, eligible: List<EligibleMember>): ParsedMentions {
        val sorted = eligible.sortedByDescending { it.alias.length }
        val keys = mutableListOf<MemberKey>()
        val channels = mutableListOf<String>()
        var mentionAll = false
        var i = 0

        while (i < content.length) {
            val ch = content[i]
            if (ch != '@' && ch != '＠') {
                i++
                continue
            }
            if (i > 0 && isAsciiAlnum(content[i - 1])) {
                i++
                continue
            }
            val after = content.substring(i + 1)
            val lowerAfter = after.lowercase()

            if (after.startsWith("全体成员") ||
                after.startsWith("全体") ||
                after.startsWith("所有人") ||
                (lowerAfter.startsWith("all") && !isAsciiAlnum(after.getOrNull(3)))
            ) {
                mentionAll = true
                i++
                continue
            }

            var matched = false
            for (m in sorted) {
                if (m.alias.isNotEmpty() && lowerAfter.startsWith(m.alias.lowercase())) {
                    if (!keys.contains(m.key)) keys.add(m.key)
                    i += 1 + m.alias.length
                    matched = true
                    break
                }
            }
            if (matched) continue

            for (chKind in listOf("muse", "api", "cli")) {
                if (lowerAfter.startsWith(chKind) && !isAsciiAlnum(after.getOrNull(chKind.length))) {
                    if (!channels.contains(chKind)) channels.add(chKind)
                    i += 1 + chKind.length
                    matched = true
                    break
                }
            }
            if (!matched) i++
        }

        return ParsedMentions(mentionAll = mentionAll, keys = keys, channels = channels)
    }

    fun stripRoutingMentions(content: String, eligible: List<EligibleMember>): String {
        val aliases = (eligible.map { it.alias } + listOf("全体成员", "全体", "所有人", "all", "muse", "api", "cli"))
            .filter { it.isNotEmpty() }
            .sortedByDescending { it.length }

        val out = StringBuilder()
        var i = 0
        while (i < content.length) {
            val ch = content[i]
            if (ch == '@' || ch == '＠') {
                val after = content.substring(i + 1)
                val lowerAfter = after.lowercase()
                val hit = aliases.firstOrNull { lowerAfter.startsWith(it.lowercase()) }
                if (hit != null) {
                    i += 1 + hit.length
                    while (i < content.length && (content[i] == ' ' || content[i] == '\t' || content[i] == '、')) {
                        i++
                    }
                    continue
                }
            }
            out.append(ch)
            i++
        }

        val cleaned = out.toString().trim(' ', '\t', '\n', '\r', '，', ',', '、', '：', ':')
        return cleaned.ifEmpty { content.trim() }
    }

    fun resolveDispatchTargets(
        group: GroupChatRecord,
        content: String,
        explicitTargets: List<MemberKey>,
        eligible: List<EligibleMember>
    ): List<MemberKey> {
        if (explicitTargets.isNotEmpty()) {
            return explicitTargets.distinct().filter { tk -> group.members.contains(tk) }
        }
        val parsed = parseAtMentions(content, eligible)
        if (parsed.mentionAll) return group.members
        val selected = mutableListOf<MemberKey>()
        for (k in parsed.keys) {
            if (group.members.contains(k) && !selected.contains(k)) selected.add(k)
        }
        for (ch in parsed.channels) {
            val kind = when (ch) {
                "muse" -> MemberKind.MUSE
                "api" -> MemberKind.API
                "cli" -> MemberKind.CLI
                else -> null
            } ?: continue
            for (m in group.members) {
                if (m.kind == kind && !selected.contains(m)) selected.add(m)
            }
        }
        return selected.ifEmpty { group.members }
    }

    fun buildGroupMemberPrompt(
        group: GroupChatRecord,
        memberKey: MemberKey,
        memberAlias: String,
        eligible: List<EligibleMember>,
        rawUserContent: String,
        stageInstruction: String?,
        includeKnowledge: Boolean,
        hopDepth: Int = 0
    ): BuiltMemberPrompt {
        val cleanQ = stripRoutingMentions(rawUserContent, eligible)
        val myRole = group.memberRoles.firstOrNull { it.member == memberKey }?.role?.trim().orEmpty()
        val enabledSkills = group.sharedSkills.filter { it.enabled && it.content.trim().isNotEmpty() }

        val sys = mutableListOf<String>()
        if (includeKnowledge) {
            if (myRole.isNotEmpty()) {
                sys.add("你的群聊角色：$myRole（请侧重从该视角回答）。")
            }
            val ctx = group.sharedContext.trim()
            if (ctx.isNotEmpty()) {
                sys.add("[共享上下文]\n${ctx.take(3200)}")
            }
            if (enabledSkills.isNotEmpty()) {
                val lines = enabledSkills.joinToString("\n") { "- 《${it.name}》：${it.content}" }
                sys.add("[已启用技能]\n${lines.take(4200)}")
            }
        }

        if (group.workflowMode == GroupWorkflowMode.A2A_RELAY && hopDepth < group.maxRelayHops) {
            val peers = eligible.filter { it.key != memberKey }.map { "@${it.alias}" }
            if (peers.isNotEmpty()) {
                sys.add(
                    "[A2A 接力规则] 你是「$memberAlias」。若需要其他成员补充或验证，可在回复末尾用 ${peers.joinToString(" / ")} 点名接力（剩余 ${group.maxRelayHops - hopDepth} 跳）。"
                )
            }
        }

        val st = stageInstruction?.trim().orEmpty()
        if (st.isNotEmpty()) {
            sys.add("[阶段要求]\n$st")
        }

        val sysPrompt = sys.joinToString("\n\n")
        if (sysPrompt.isEmpty()) {
            return BuiltMemberPrompt(systemPrompt = "", userPrompt = cleanQ, combinedWebPrompt = cleanQ)
        }
        val combined = listOf(
            sysPrompt,
            "[当前问题]\n$cleanQ",
            "（请直接回答「当前问题」，不要复述上方方括号标题）"
        ).joinToString("\n\n")

        return BuiltMemberPrompt(systemPrompt = sysPrompt, userPrompt = cleanQ, combinedWebPrompt = combined)
    }

    fun buildReviewStageInstruction(
        stage: String,
        draftText: String,
        draftAuthor: String,
        critiques: List<Pair<String, String>> = emptyList()
    ): String {
        if (stage == "draft") {
            return "你负责「方案初稿」阶段：请先给出一份结构清晰、可落地的首版方案或核心解答，供后续成员交叉评审。"
        }
        if (stage == "critique") {
            return "你负责「交叉评审」阶段。以下是「$draftAuthor」提交的方案初稿：\n---\n${draftText.take(3500)}\n---\n请重点指出遗漏、边界风险或可优化点，并提出具体改进建议。"
        }
        val summary = critiques.joinToString("\n\n") { (author, text) ->
            "【$author 评审意见】\n${text.take(1800)}"
        }
        return "你负责「综合定稿」阶段。以下是「$draftAuthor」初稿与评审意见：\n--- 初稿 ---\n${draftText.take(2500)}\n--- 评审意见 ---\n${summary.take(4000)}\n---\n请吸收合理建议输出最终定稿结论。"
    }

    fun resolveRelayNextTargets(
        replyContent: String,
        currentMember: MemberKey,
        eligible: List<EligibleMember>,
        groupMembers: List<MemberKey>,
        hopDepth: Int,
        maxRelayHops: Int
    ): List<MemberKey> {
        if (hopDepth >= maxRelayHops) return emptyList()
        val parsed = parseAtMentions(replyContent, eligible)
        val candidates = mutableListOf<MemberKey>()
        if (parsed.mentionAll) {
            candidates.addAll(groupMembers)
        } else {
            candidates.addAll(parsed.keys)
            for (ch in parsed.channels) {
                val kind = when (ch) {
                    "muse" -> MemberKind.MUSE
                    "api" -> MemberKind.API
                    "cli" -> MemberKind.CLI
                    else -> null
                } ?: continue
                groupMembers.filter { it.kind == kind }.forEach { candidates.add(it) }
            }
        }
        return candidates.distinct().filter { it != currentMember && groupMembers.contains(it) }
    }

    fun summarizeLatestRound(group: GroupChatRecord): String? {
        val lastUserIdx = group.messages.indexOfLast { it.role == "user" }
        if (lastUserIdx < 0) return null
        val userMsg = group.messages[lastUserIdx]
        val replies = group.messages.drop(lastUserIdx + 1)
            .filter { it.role == "assistant" && it.status == GroupReplyStatus.DONE && it.content.trim().isNotEmpty() }
        if (replies.isEmpty()) return null

        val topic = userMsg.content.replace(Regex("\\s+"), " ").take(42)
        val lines = mutableListOf("[本轮结论汇总 · $topic]")
        for (r in replies) {
            val snip = r.content.replace(Regex("\\s+"), " ").take(320)
            val st = r.stageLabel?.let { "（$it）" } ?: ""
            lines.add("- ${r.senderName}$st: $snip")
        }
        return lines.joinToString("\n")
    }
}
