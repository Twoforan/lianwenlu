package com.lianwenqi.app.data

import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ChatMessage
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.SessionPrefix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「历史对话前缀」纯逻辑的单元测试：
 * 旧数据解码兼容、历史梗概 / 正文的空值跳过与完整正文、
 * 章节范围 / 排序 / 去重，以及每轮消息的角色过滤与截止位置。
 */
class HistoryPrefixTest {

    private fun chapter(
        id: Long,
        title: String,
        summary: String = "",
        content: String = "",
        sortOrder: Int = 0
    ) = Chapter(
        id = id, bookId = 1L, title = title, summary = summary, content = content, sortOrder = sortOrder
    )

    private fun message(
        id: Long,
        role: ChatRole,
        content: String = "m$id",
        active: Boolean = true,
        chapterId: Long = 0L
    ) = ChatMessage(
        id = id, sessionId = 1L, role = role, content = content, active = active, chapterId = chapterId
    )

    // 1. 旧会话数据缺少新字段时仍能解码
    @Test
    fun oldSessionPrefix_withoutHistoryFields_decodesToDefaults() {
        val sp = SessionPrefix.decode("""{"custom":"旧前缀","initialized":true}""")
        assertEquals("旧前缀", sp.custom)
        assertTrue(sp.initialized)
        assertFalse(sp.historySummaryOn)
        assertFalse(sp.historyContentOn)
        assertFalse(sp.historyMessageOn)
        assertFalse(sp.historyAiOn)
        assertFalse(sp.historyUserOn)
    }

    // 2. 历史梗概跳过空梗概章节
    @Test
    fun renderSummary_skipsEmptySummary() {
        val chapters = listOf(
            chapter(1, "第1章", summary = "梗概一", sortOrder = 1),
            chapter(2, "第2章", summary = "   ", sortOrder = 2)
        )
        val text = HistoryChapters.renderSummary(chapters)
        assertTrue(text.contains("第1章"))
        assertTrue(text.contains("梗概：梗概一"))
        assertFalse(text.contains("第2章"))
    }

    // 3. 历史正文使用完整正文并跳过空正文章节
    @Test
    fun renderContent_usesFullContent_andSkipsEmptyContent() {
        val full = "正文开头" + "字".repeat(1500) + "正文结尾"
        val chapters = listOf(
            chapter(1, "第1章", content = full, sortOrder = 1),
            chapter(2, "第2章", content = "  ", sortOrder = 2)
        )
        val text = HistoryChapters.renderContent(chapters)
        assertTrue(text.contains(full))
        assertFalse(text.contains("第2章"))
    }

    // 4. 当前章节不会进入历史范围；章节去重并按书籍顺序排列
    @Test
    fun pickIds_excludesCurrentChapter_dedupes_andOrderFollowsBookOrder() {
        val ids = HistoryChapters.pickIds(
            messageChapterIds = listOf(3L, 1L, 1L, 0L, 2L),
            sessionChapterId = 2L,
            excludeChapterId = 3L
        )
        assertEquals(listOf(1L, 2L), ids)

        val ordered = HistoryChapters.order(
            listOf(
                chapter(3, "第3章", sortOrder = 3),
                chapter(1, "第1章", sortOrder = 1),
                chapter(2, "第2章", sortOrder = 2)
            )
        )
        assertEquals(listOf(1L, 2L, 3L), ordered.map { it.id })
    }

    // 5. 仅 AI / 仅用户 / 两者同时开启时的消息过滤
    @Test
    fun pick_filtersByRoleSwitches() {
        val messages = listOf(
            message(1, ChatRole.USER),
            message(2, ChatRole.ASSISTANT),
            message(3, ChatRole.SYSTEM),
            message(4, ChatRole.USER),
            message(5, ChatRole.ASSISTANT)
        )
        assertEquals(listOf(2L, 5L), HistoryPrefix.pick(messages, 6L, aiOn = true, userOn = false).map { it.id })
        assertEquals(listOf(1L, 4L), HistoryPrefix.pick(messages, 6L, aiOn = false, userOn = true).map { it.id })
        assertEquals(
            listOf(1L, 2L, 4L, 5L),
            HistoryPrefix.pick(messages, 6L, aiOn = true, userOn = true).map { it.id }
        )
        assertTrue(HistoryPrefix.pick(messages, 6L, aiOn = false, userOn = false).isEmpty())
    }

    // 6. 每轮消息不包含当前输入与废弃回答；已保存的中断回答仍按 active 规则参与历史
    @Test
    fun pick_excludesCurrentInput_andInactiveAssistant() {
        val messages = listOf(
            message(1, ChatRole.USER),
            message(2, ChatRole.ASSISTANT, active = false),
            message(3, ChatRole.ASSISTANT, active = true),
            message(4, ChatRole.USER, content = "本轮输入")
        )
        // 截止位置 4 为「不包含」：本轮输入不进历史
        val picked = HistoryPrefix.pick(messages, 4L, aiOn = true, userOn = true)
        assertEquals(listOf(1L, 3L), picked.map { it.id })
        assertTrue(picked.none { it.content == "本轮输入" })
    }

    @Test
    fun pick_keepsInterruptedAndStoppedRepliesButNotInactiveVersions() {
        for (prefix in listOf("【生成中断】", "（生成中断：", "（已停止）")) {
            val user = message(1, ChatRole.USER, "原问题", chapterId = 9L)
            val complete = message(2, ChatRole.ASSISTANT, "完整旧回答", chapterId = 9L)
                .copy(replyToId = user.id)
            val interrupted = message(3, ChatRole.ASSISTANT, "${prefix}连接关闭\n\n半截工具与正文", chapterId = 9L)
                .copy(replyToId = user.id)
            val nextUser = message(4, ChatRole.USER, "下一问", chapterId = 9L)
            val inactive = interrupted.copy(id = 5L, active = false, content = "废弃中断版本")
            val picked = HistoryPrefix.pick(
                listOf(user, complete, interrupted, nextUser, inactive),
                cutoffExclusive = 6L, aiOn = true, userOn = true, chapterId = 9L
            )

            assertEquals(listOf(user, complete, interrupted, nextUser), picked)
            assertEquals(
                listOf(
                    PromptLogRound("原问题", "完整旧回答"),
                    PromptLogRound(assistant = interrupted.content),
                    PromptLogRound("下一问", "")
                ),
                HistoryPrefix.rounds(picked)
            )
            val rendered = HistoryPrefix.render(picked)
            assertTrue(rendered.contains(prefix))
            assertTrue(rendered.contains("半截工具与正文"))
            assertFalse(rendered.contains("废弃中断版本"))
            assertEquals(1, picked.count { it.id == complete.id })
        }
    }

    // 7. 编辑重发、重新生成遵守历史截止位置：不含被替换分支及其之后的消息
    @Test
    fun pick_respectsCutoff_forEditAndRegenerate() {
        val messages = listOf(
            message(1, ChatRole.USER, content = "第一轮提问"),
            message(2, ChatRole.ASSISTANT, content = "第一轮回答"),
            message(3, ChatRole.USER, content = "被重新生成的那一轮提问"),
            message(4, ChatRole.ASSISTANT, content = "被替换的旧回答", active = false),
            message(5, ChatRole.USER, content = "被替换分支之后的消息")
        )
        // 对第 3 条用户消息重新生成 / 编辑重发：截止位置为该消息本身（不包含），
        // 因此既不含本轮提问，也不含它之后的旧回答与后续消息
        val picked = HistoryPrefix.pick(messages, cutoffExclusive = 3L, aiOn = true, userOn = true)
        assertEquals(listOf(1L, 2L), picked.map { it.id })
    }

    // 8. 指定章节时过滤交错消息、未绑定章节、系统消息、废弃版本与截止点之后的消息
    @Test
    fun pick_filtersByChapterAndStillHonorsRoleActivityAndExclusiveCutoff() {
        val messages = listOf(
            message(1, ChatRole.USER, content = "目标章用户", chapterId = 10L),
            message(2, ChatRole.USER, content = "其他章用户", chapterId = 20L),
            message(3, ChatRole.ASSISTANT, content = "目标章回答", chapterId = 10L),
            message(4, ChatRole.USER, content = "未绑定章节用户", chapterId = 0L),
            message(5, ChatRole.SYSTEM, content = "目标章系统消息", chapterId = 10L),
            message(6, ChatRole.ASSISTANT, content = "目标章废弃回答", active = false, chapterId = 10L),
            message(7, ChatRole.USER, content = "截止位置本身", chapterId = 10L),
            message(8, ChatRole.USER, content = "截止位置之后", chapterId = 10L)
        )

        val picked = HistoryPrefix.pick(
            messages,
            cutoffExclusive = 7L,
            aiOn = true,
            userOn = true,
            chapterId = 10L
        )

        assertEquals(listOf(1L, 3L), picked.map { it.id })
        // 未指定章节仍保留旧行为：所有章节都可进入历史（但仍过滤 SYSTEM / 废弃 AI / 截止点）。
        assertEquals(
            listOf(1L, 2L, 3L, 4L),
            HistoryPrefix.pick(messages, 7L, aiOn = true, userOn = true).map { it.id }
        )
    }

    // 9. 渲染标注角色，两个角色都关闭 / 过滤后为空时不产生内容
    @Test
    fun render_labelsRoles_andEmptyWhenNothingSelected() {
        val messages = listOf(message(1, ChatRole.USER, "你好"), message(2, ChatRole.ASSISTANT, "你好呀"))
        assertEquals("用户：你好\nAI：你好呀", HistoryPrefix.render(messages))
        assertEquals("", HistoryPrefix.render(emptyList()))
    }

    // 10. 日志轮次与实际注入消息一致
    @Test
    fun rounds_matchInjectedMessages() {
        val messages = listOf(
            message(1, ChatRole.USER, "问1"),
            message(2, ChatRole.ASSISTANT, "答1"),
            message(3, ChatRole.USER, "问2")
        )
        assertEquals(
            listOf(PromptLogRound("问1", "答1"), PromptLogRound("问2", "")),
            HistoryPrefix.rounds(messages)
        )
    }

    // 11. 普通聊天：历史重放必须拼回 promptExtra，与上一轮实际发送的 user 内容一致
    @Test
    fun replay_chatUser_includesPromptExtraExactly() {
        val msg = ChatMessage(
            id = 1,
            sessionId = 1L,
            role = ChatRole.USER,
            content = "继续写",
            promptExtra = "【本章】第1章\n梗概：前情"
        )
        val turn = HistoryReplay.of(msg)!!
        assertEquals(ChatRole.USER, turn.role)
        assertEquals("【本章】第1章\n梗概：前情\n\n继续写", turn.content)
    }

    // 12. 纯净历史不拼普通 user 的隐藏附加内容，AI 角色原样保留，默认仍兼容旧行为
    @Test
    fun replay_withoutPromptExtra_keepsUserAndAssistantRolesAndDefaultRemainsUnchanged() {
        val user = ChatMessage(
            id = 10,
            sessionId = 1L,
            role = ChatRole.USER,
            content = "继续写",
            promptExtra = "旧自动梗概"
        )
        val assistant = ChatMessage(
            id = 11,
            sessionId = 1L,
            role = ChatRole.ASSISTANT,
            content = "助手原文",
            promptExtra = "不应拼到 AI 消息"
        )
        val generatedUser = ChatMessage(
            id = 12,
            sessionId = 1L,
            role = ChatRole.USER,
            content = "生成正文\n继续写这一章",
            promptExtra = "生成消息的隐藏内容"
        )

        // 默认值保持已有行为：普通历史用户消息仍会重放附加内容。
        assertEquals("旧自动梗概\n\n继续写", HistoryReplay.of(user)!!.content)
        assertEquals("继续写", HistoryReplay.of(user, includePromptExtra = false)!!.content)
        assertEquals("助手原文", HistoryReplay.of(assistant, includePromptExtra = false)!!.content)
        // 生成标记不受纯净模式影响，仍然剥离，且不拼 promptExtra。
        assertEquals("继续写这一章", HistoryReplay.of(generatedUser, includePromptExtra = false)!!.content)
    }

    // 13. 生成轮次：实际发送的是去掉标记后的原始提示词，不重放「生成正文」标记与 promptExtra
    @Test
    fun replay_generationUser_stripsLabelAndExtra() {
        val msg = ChatMessage(
            id = 2,
            sessionId = 1L,
            role = ChatRole.USER,
            content = "生成正文\n继续写这一章",
            promptExtra = "本轮参考材料"
        )
        assertEquals("继续写这一章", HistoryReplay.of(msg)!!.content)
    }

    // 14. 生成轮次输入为空：与生成请求使用同一句兜底指令
    @Test
    fun replay_generationUser_blankPromptUsesFallback() {
        val summary = ChatMessage(
            id = 3, sessionId = 1L, role = ChatRole.USER, content = "生成梗概"
        )
        assertEquals(com.lianwenqi.app.ai.SUMMARY_FALLBACK_INPUT, HistoryReplay.of(summary)!!.content)
        val content = ChatMessage(
            id = 4, sessionId = 1L, role = ChatRole.USER, content = "生成正文\n"
        )
        assertEquals(com.lianwenqi.app.ai.CONTENT_FALLBACK_INPUT, HistoryReplay.of(content)!!.content)
    }

    // 15. 助手消息按落库原文重放，不 trim，避免空白差异破坏前缀
    @Test
    fun replay_assistant_keepsStoredBytes() {
        val msg = ChatMessage(
            id = 5, sessionId = 1L, role = ChatRole.ASSISTANT, content = "正文结尾\n\n"
        )
        assertEquals("正文结尾\n\n", HistoryReplay.of(msg)!!.content)
    }

    @Test
    fun replay_keepsInterruptedAssistantBytesAndUserTextAndQuotedMarkers() {
        for (prefix in listOf("【生成中断】", "（生成中断：")) {
            val interrupted = message(5, ChatRole.ASSISTANT, "  ${prefix}连接关闭\n\n半截工具")
            assertEquals(interrupted.content, HistoryReplay.of(interrupted)!!.content)
            assertEquals(interrupted.content, HistoryReplay.of(interrupted, includePromptExtra = false)!!.content)

            val user = interrupted.copy(role = ChatRole.USER)
            assertEquals(user.content, HistoryReplay.of(user)!!.content)
            val quotedMarker = interrupted.copy(content = "完整回答中引用 $prefix 的含义")
            assertEquals(quotedMarker.content, HistoryReplay.of(quotedMarker)!!.content)
        }
    }

    // 16. 生成正文历史采用当前生效回答日志里的梗概快照
    @Test
    fun forChapter_generatedPromptUsesSnapshotFromActiveReplyVersion() {
        val chapterId = 9L
        val user = ChatMessage(
            id = 10L,
            sessionId = 2L,
            role = ChatRole.USER,
            content = HistoryReplay.CONTENT_LABEL + "\n" + "原始生成提示词",
            promptExtra = "旧用户隐藏梗概与资料",
            chapterId = chapterId
        )
        val inactiveReply = ChatMessage(
            id = 11L,
            sessionId = 2L,
            role = ChatRole.ASSISTANT,
            content = "废弃回答",
            replyToId = user.id,
            active = false,
            chapterId = chapterId,
            promptLog = PromptLog(summary = "废弃版本梗概").encode()
        )
        val activeReply = ChatMessage(
            id = 12L,
            sessionId = 2L,
            role = ChatRole.ASSISTANT,
            content = "当前生效回答",
            replyToId = user.id,
            active = true,
            chapterId = chapterId,
            promptLog = PromptLog(summary = "当时保存的梗概").encode()
        )

        val replayed = HistoryReplay.forChapter(listOf(user, inactiveReply, activeReply))

        assertEquals(listOf(user.id, activeReply.id), replayed.map { it.id })
        assertEquals("【本章梗概】\n当时保存的梗概\n\n原始生成提示词", replayed.first().content)
        assertEquals("", replayed.first().promptExtra)
        assertEquals("当前生效回答", replayed.last().content)
    }

    @Test
    fun forChapter_interruptedReplySuppliesItsOwnSnapshotWithoutRevivingInactiveVersion() {
        for (prefix in listOf("【生成中断】", "（生成中断：")) {
            val user = message(10, ChatRole.USER, "生成正文\n原始生成提示词", chapterId = 9L)
                .copy(promptExtra = "不应重放的隐藏资料")
            val complete = message(11, ChatRole.ASSISTANT, "完整旧正文", chapterId = 9L).copy(
                replyToId = user.id,
                promptLog = PromptLog(summary = "旧成功回答的梗概快照").encode()
            )
            val interrupted = message(12, ChatRole.ASSISTANT, "${prefix}连接关闭\n\n半截工具与正文", chapterId = 9L).copy(
                replyToId = user.id,
                promptLog = PromptLog(summary = "失败回答的梗概快照").encode()
            )

            val withoutComplete = HistoryReplay.forChapter(listOf(user, interrupted))
            assertEquals(listOf(user.id, interrupted.id), withoutComplete.map { it.id })
            assertEquals("【本章梗概】\n失败回答的梗概快照\n\n原始生成提示词", withoutComplete.first().content)
            assertEquals("", withoutComplete.first().promptExtra)
            assertEquals(interrupted.content, withoutComplete.last().content)

            val withComplete = HistoryReplay.forChapter(listOf(user, complete.copy(active = false), interrupted))
            assertEquals(listOf(user.id, interrupted.id), withComplete.map { it.id })
            assertEquals(withoutComplete, withComplete)
            assertFalse(withComplete.any { it.content.contains("旧成功回答的梗概快照") || it.content == complete.content })

            // 已有生效回答时，UseCase 保存的中断稿 replyToId=0；不能抢走原回答的梗概快照。
            val detachedInterrupted = interrupted.copy(replyToId = 0L)
            val withDetachedDraft = HistoryReplay.forChapter(listOf(user, complete, detachedInterrupted))
            assertEquals(listOf(user.id, complete.id, interrupted.id), withDetachedDraft.map { it.id })
            assertEquals("【本章梗概】\n旧成功回答的梗概快照\n\n原始生成提示词", withDetachedDraft.first().content)
            assertEquals(interrupted.content, withDetachedDraft.last().content)
        }
    }

    @Test
    fun forChatChapter_filtersSessionChapterCutoffAndInactiveVersions() {
        val user = message(1, ChatRole.USER, "本章问题", chapterId = 9L)
        val interrupted = message(2, ChatRole.ASSISTANT, "【生成中断】断网，已保存部分正文", chapterId = 9L)
        val stopped = message(3, ChatRole.ASSISTANT, "（已停止）已接收正文", chapterId = 9L)
        val messages = listOf(
            user, interrupted, stopped,
            message(4, ChatRole.USER, "其他章问题", chapterId = 10L),
            message(5, ChatRole.ASSISTANT, "其他章回答", chapterId = 10L),
            message(6, ChatRole.USER, "其他会话问题", chapterId = 9L).copy(sessionId = 2L),
            message(7, ChatRole.ASSISTANT, "其他会话回答", chapterId = 9L).copy(sessionId = 2L),
            message(8, ChatRole.USER, "未绑定章节", chapterId = 0L),
            message(9, ChatRole.SYSTEM, "系统消息", chapterId = 9L),
            message(10, ChatRole.ASSISTANT, "废弃完整版本", active = false, chapterId = 9L),
            interrupted.copy(id = 11L, active = false),
            message(12, ChatRole.USER, "当前输入", chapterId = 9L),
            message(13, ChatRole.ASSISTANT, "截止位置之后", chapterId = 9L)
        )

        val replayed = HistoryReplay.forChatChapter(messages, sessionId = 1L, chapterId = 9L, cutoffExclusive = 12L)

        assertEquals(listOf(user, interrupted, stopped), replayed)
        assertEquals(listOf(ChatRole.USER, ChatRole.ASSISTANT, ChatRole.ASSISTANT), replayed.map { it.role })
        assertEquals(interrupted.content, replayed[1].content)
        assertEquals(stopped.content, replayed[2].content)
    }

    @Test
    fun forChatChapter_defaultsToUnlimitedHistoryWithoutGenerationPrefixSwitches() {
        val messages = (1L..120L).map { id ->
            message(id, if (id % 2L == 1L) ChatRole.USER else ChatRole.ASSISTANT, chapterId = 9L)
        }
        val replayed = HistoryReplay.forChatChapter(messages, 1L, 9L, 121L)
        assertEquals(messages, replayed)
        assertEquals(messages.takeLast(2), HistoryReplay.forChatChapter(messages, 1L, 9L, 121L, maxMessages = 2))
        assertEquals(messages, HistoryReplay.forChatChapter(messages, 1L, 9L, 121L, maxMessages = -1))
        assertTrue(HistoryReplay.forChatChapter(messages, 1L, 10L, 121L).isEmpty())
        assertTrue(HistoryReplay.forChatChapter(messages, 1L, 9L, 1L).isEmpty())
    }

    @Test
    fun forChatChapter_replaysStoredGenerationSnapshotButDoesNotMixOtherChapterOrSessionLogs() {
        val user = message(1, ChatRole.USER, HistoryReplay.CONTENT_LABEL, chapterId = 9L)
            .copy(promptExtra = "不可重放的旧隐藏资料")
        val reply = message(2, ChatRole.ASSISTANT, "【生成中断】本章已接收正文", chapterId = 9L).copy(
            replyToId = user.id,
            promptLog = PromptLog(summary = "本次生成梗概快照", tailContext = "不应重放的尾部参考").encode()
        )
        val wrongChapter = reply.copy(id = 3L, chapterId = 10L, promptLog = PromptLog(summary = "其他章快照").encode())
        val wrongSession = reply.copy(id = 4L, sessionId = 2L, promptLog = PromptLog(summary = "其他会话快照").encode())
        val inactive = reply.copy(id = 5L, active = false, promptLog = PromptLog(summary = "废弃版本快照").encode())
        val future = reply.copy(id = 6L, promptLog = PromptLog(summary = "截止位置之后的快照").encode())
        val replayed = HistoryReplay.forChatChapter(
            listOf(user, reply, wrongChapter, wrongSession, inactive, future), 1L, 9L, 6L
        )

        assertEquals(listOf(user.id, reply.id), replayed.map { it.id })
        assertEquals("【本章梗概】\n本次生成梗概快照\n\n" + com.lianwenqi.app.ai.CONTENT_FALLBACK_INPUT, replayed.first().content)
        assertEquals("", replayed.first().promptExtra)
        assertEquals(reply.content, replayed.last().content)
    }

    @Test
    fun forChatChapter_doesNotAddContentGenerationSnapshotToSummaryOrOrdinaryUserHistory() {
        val summaryUser = message(1, ChatRole.USER, HistoryReplay.SUMMARY_LABEL, chapterId = 9L)
            .copy(promptExtra = "旧隐藏梗概")
        val summaryReply = message(2, ChatRole.ASSISTANT, "生成的梗概", chapterId = 9L).copy(
            replyToId = summaryUser.id, promptLog = PromptLog(summary = "不能附加到梗概生成提示词").encode()
        )
        val chatUser = message(3, ChatRole.USER, "普通追问", chapterId = 9L).copy(promptExtra = "旧隐藏资料")
        val replayed = HistoryReplay.forChatChapter(listOf(summaryUser, summaryReply, chatUser), 1L, 9L, 4L)

        assertEquals(com.lianwenqi.app.ai.SUMMARY_FALLBACK_INPUT, replayed[0].content)
        assertEquals("生成的梗概", replayed[1].content)
        assertEquals("普通追问", replayed[2].content)
        assertTrue(replayed.all { it.promptExtra.isEmpty() })
        // 通用重放保持原默认行为，不能因普通发送帮助方法而改坏其他调用方。
        assertEquals("旧隐藏资料\n\n普通追问", HistoryReplay.of(chatUser)!!.content)
    }

    // 17. 空 / 损坏 / 缺失的生成快照只回放原始提示词
    @Test
    fun forChapter_blankCorruptOrMissingSnapshotDoesNotAddSummary() {
        val chapterId = 9L
        fun generatedUser(id: Long, prompt: String) = ChatMessage(
            id = id,
            sessionId = 2L,
            role = ChatRole.USER,
            content = HistoryReplay.CONTENT_LABEL + "\n" + prompt,
            promptExtra = "不应回放的旧隐藏内容",
            chapterId = chapterId
        )
        val blankLogUser = generatedUser(20L, "空日志提示词")
        val corruptLogUser = generatedUser(30L, "损坏日志提示词")
        val missingLogUser = generatedUser(40L, "缺失回答提示词")
        val messages = listOf(
            blankLogUser,
            ChatMessage(
                id = 21L,
                sessionId = 2L,
                role = ChatRole.ASSISTANT,
                content = "空日志回答",
                replyToId = blankLogUser.id,
                chapterId = chapterId,
                promptLog = PromptLog(summary = " ").encode()
            ),
            corruptLogUser,
            ChatMessage(
                id = 31L,
                sessionId = 2L,
                role = ChatRole.ASSISTANT,
                content = "损坏日志回答",
                replyToId = corruptLogUser.id,
                chapterId = chapterId,
                promptLog = "{损坏日志"
            ),
            missingLogUser
        )

        val replayedUsers = HistoryReplay.forChapter(messages).filter { it.role == ChatRole.USER }

        assertEquals(
            listOf("空日志提示词", "损坏日志提示词", "缺失回答提示词"),
            replayedUsers.map { it.content }
        )
        assertTrue(replayedUsers.all { it.promptExtra.isEmpty() })
    }

    @Test
    fun oldPromptLogWithoutTailContextDecodesWithEmptyDefault() {
        val oldLog = PromptLog.decode("""{"userPrompt":"旧请求","summary":"旧梗概"}""")!!
        assertEquals("旧请求", oldLog.userPrompt)
        assertEquals("旧梗概", oldLog.summary)
        assertEquals("", oldLog.tailContext)
    }

    @Test
    fun contentTailLogRoundTripsWithoutEnteringGenerationHistoryReplay() {
        val tail = "【尾部衔接·上一章结尾】\n只允许当轮正文参考的段落"
        val log = PromptLog(summary = "本章梗概快照", tailContext = tail)
        assertEquals(tail, PromptLog.decode(log.encode())!!.tailContext)
        val user = ChatMessage(
            id = 20L, sessionId = 2L, role = ChatRole.USER,
            content = HistoryReplay.CONTENT_LABEL + "\n本轮原始指令", chapterId = 9L
        )
        val reply = ChatMessage(
            id = 21L, sessionId = 2L, role = ChatRole.ASSISTANT,
            content = "生成的新正文", replyToId = user.id, chapterId = 9L,
            promptLog = log.encode()
        )
        val messages = listOf(user, reply)
        val sidebarReplay = HistoryReplay.forChapter(messages)
        val chatReplay = messages.mapNotNull { HistoryReplay.of(it) }

        assertTrue(sidebarReplay.first().content.contains("本章梗概快照"))
        assertTrue(sidebarReplay.none { it.content.contains(tail) || it.promptExtra.contains(tail) })
        assertTrue(chatReplay.none { it.content.contains(tail) })
        assertEquals("本轮原始指令", chatReplay.first().content)
    }

    // 18. SYSTEM 消息不进入对话历史
    @Test
    fun replay_systemMessageReturnsNull() {
        val msg = ChatMessage(
            id = 6, sessionId = 1L, role = ChatRole.SYSTEM, content = "系统"
        )
        assertNull(HistoryReplay.of(msg))
    }
}
