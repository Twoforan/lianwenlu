package com.lianwenqi.app.agent.tool

import com.lianwenqi.app.agent.data.AgentToolExecutionRepository
import com.lianwenqi.app.agent.data.jsonPayload
import com.lianwenqi.app.agent.preview.AgentGenerationAction
import com.lianwenqi.app.agent.preview.SavedAgentContent
import com.lianwenqi.app.agent.rules.AgentPreferenceRule
import com.lianwenqi.app.agent.rules.AgentPreferenceRuleLoadException
import com.lianwenqi.app.agent.rules.AgentPreferenceRulePrompt
import com.lianwenqi.app.ai.ChapterGenerationRequestSnapshot
import com.lianwenqi.app.ai.ChapterGenerationResult
import com.lianwenqi.app.ai.ChapterGenerationService
import com.lianwenqi.app.data.outlineFieldsForDisplay
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.data.entity.VolumeSummary
import com.lianwenqi.app.data.entity.outlineCategoryLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Agent 生成工具：梗概保留为草稿，正文成功后保留可编辑预览并应用用户的写入设置。
 * 真实请求在发送前记录到执行详情，完整产出持久化，模型上下文单独限长。
 */
class AgentGenerationTools(
    private val bookOf: suspend (Long) -> Book?,
    private val chapterOf: suspend (Long) -> Chapter?,
    private val chaptersOf: suspend (Long) -> List<Chapter>,
    private val outlineOf: suspend (Long) -> List<OutlineItem>,
    private val volumesOf: suspend (Long) -> List<Volume>,
    private val volumeSummariesOf: suspend (Long) -> List<VolumeSummary>,
    private val styleBlockOf: suspend (Long?) -> String,
    private val memoryRetrieve: suspend (Long, String, Int) -> List<String>,
    private val modelIdOfTask: suspend (Long) -> Long?,
    /** 正文生成专用模型；返回 null 时回退到任务模型 */
    private val modelIdOfContent: (suspend (Long) -> Long?)? = null,
    private val summaryWordRange: suspend () -> IntRange,
    private val contentWordRange: suspend () -> IntRange,
    private val generationService: ChapterGenerationService,
    private val preferenceRulesProvider: suspend () -> List<AgentPreferenceRule> = { emptyList() },
    /** 可选：把请求快照实时合并到当前工具执行记录；不改变 schema。 */
    toolExecutions: AgentToolExecutionRepository? = null,
    /** 由应用决定写入方式，模型不能传入或更改写入设置。 */
    private val saveGeneratedContentPreview: (suspend (
        context: AgentExecutionContext,
        chapter: Chapter,
        generatedText: String
    ) -> SavedAgentContent)? = null,
    /** 保存执行详情中的请求 / 产出，不改变工具状态；默认复用现有仓库。 */
    private val updateToolExecutionResult: suspend (Long, String) -> Unit = { executionId, resultJson ->
        toolExecutions?.updateResult(executionId, resultJson)
    }
) {

    /**
     * 仅用于开启流式请求：Agent 工具不展示增量文本，
     * 但长生成时保持连接持续有数据，避免被网关判为空闲超时（524）。
     */
    private val streamingKeepAlive: (String, String) -> Unit = { _, _ -> }

    fun create(): List<AgentTool> = listOf(
        generateChapterSynopsis(),
        generateChapterContent()
    )

    private fun generateChapterSynopsis(): AgentTool = AgentTool(
        toolKey = "generate_chapter_synopsis",
        name = "generate_chapter_synopsis",
        description = "生成指定章节的梗概草稿；只返回文本，不写入章节。" +
            "成功后调用 preview_synopsis 保存完整梗概草稿供用户查看和编辑。",
        capabilityKey = "GENERATE_SYNOPSIS",
        permissionLevel = AgentToolPermission.GENERATE,
        maxArgumentsChars = 8 * 1024,
        parameters = listOf(
            chapterIdParam(),
            instructionParam()
        )
    ) { args, context ->
        val bookId = context.bookId ?: return@AgentTool AgentToolResult.fail(NO_BOOK)
        val book = bookOf(bookId) ?: return@AgentTool AgentToolResult.fail("当前书籍不存在")
        val chapterId = args.long("chapterId")
        val chapter = chapterOf(chapterId)
            ?: return@AgentTool AgentToolResult.fail("章节不存在：$chapterId")
        if (chapter.bookId != bookId) {
            return@AgentTool AgentToolResult.fail("无权生成其他书籍的章节：$chapterId")
        }
        val modelId = modelIdOfTask(context.taskId)
            ?: return@AgentTool AgentToolResult.fail("当前任务未关联可用模型")
        val systemPrefix = try {
            generationSystemPrefix(bookId)
        } catch (e: AgentPreferenceRuleLoadException) {
            return@AgentTool AgentToolResult.fail(e.message.orEmpty())
        }
        var generationRequestJson = "{}"
        val result = generationService.generateSynopsis(
            modelId = modelId,
            chapterTitle = chapter.title,
            instruction = args.string("instruction").trim().take(MAX_INSTRUCTION_CHARS),
            range = summaryWordRange(),
            styleBlock = systemPrefix,
            referenceBlock = buildSynopsisReference(book, chapter),
            onDelta = streamingKeepAlive,
            onRequestPrepared = { snapshot ->
                generationRequestJson = requestSnapshotJson(snapshot)
                persistGenerationRequest(context, generationRequestJson)
            }
        )
        if (!result.success) {
            return@AgentTool interruptedGenerationResult(
                context = context,
                generationType = "SYNOPSIS",
                chapter = chapter,
                result = result,
                message = result.errorMessage.ifBlank { "梗概生成失败" },
                generationRequestJson = generationRequestJson
            )
        }
        generationOk(
            generationType = "SYNOPSIS",
            chapter = chapter,
            result = result,
            generationRequestJson = generationRequestJson
        ).also { persistGenerationOutput(context, it.contentJson) }
    }

    private fun generateChapterContent(): AgentTool = AgentTool(
        toolKey = "generate_chapter_content",
        name = "generate_chapter_content",
        description = "生成指定章节的正文草稿，成功后应用按用户设置处理写入，以返回的 written 为准。" +
            "不要另行调用 update_chapter_content 或重复创建正文预览。" +
            "如果本章还没有已保存的梗概，请在 summary 参数中提供梗概。",
        capabilityKey = "GENERATE_CONTENT",
        permissionLevel = AgentToolPermission.GENERATE,
        maxArgumentsChars = 24 * 1024,
        parameters = listOf(
            chapterIdParam(),
            AgentToolParam(
                name = "summary",
                type = AgentToolParamType.STRING,
                description = "可选：本次撰写依据的梗概；不传时使用本章已保存的梗概",
                required = false,
                maxLength = MAX_SUMMARY_CHARS
            ),
            instructionParam()
        )
    ) { args, context ->
        val bookId = context.bookId ?: return@AgentTool AgentToolResult.fail(NO_BOOK)
        val book = bookOf(bookId) ?: return@AgentTool AgentToolResult.fail("当前书籍不存在")
        val chapterId = args.long("chapterId")
        val chapter = chapterOf(chapterId)
            ?: return@AgentTool AgentToolResult.fail("章节不存在：$chapterId")
        if (chapter.bookId != bookId) {
            return@AgentTool AgentToolResult.fail("无权生成其他书籍的章节：$chapterId")
        }
        val summary = args.string("summary").trim()
            .takeIf { it.isNotEmpty() }
            ?: chapter.summary.trim()
        if (summary.isBlank()) {
            return@AgentTool AgentToolResult.fail(
                "本章没有可用梗概：请先调用 generate_chapter_synopsis，" +
                    "或在 summary 参数中提供梗概"
            )
        }
        val modelId = modelIdOfContent?.invoke(context.taskId)
            ?: modelIdOfTask(context.taskId)
            ?: return@AgentTool AgentToolResult.fail("当前任务未关联可用模型")
        val systemPrefix = try {
            generationSystemPrefix(bookId)
        } catch (e: AgentPreferenceRuleLoadException) {
            return@AgentTool AgentToolResult.fail(e.message.orEmpty())
        }
        var generationRequestJson = "{}"
        val result = generationService.generateContent(
            modelId = modelId,
            chapterTitle = chapter.title,
            instruction = args.string("instruction").trim().take(MAX_INSTRUCTION_CHARS),
            summary = summary,
            outlineBlock = buildContentReference(book, chapter),
            memoryBlock = buildMemoryBlock(bookId, summary),
            range = contentWordRange(),
            styleBlock = systemPrefix,
            onDelta = streamingKeepAlive,
            onRequestPrepared = { snapshot ->
                generationRequestJson = requestSnapshotJson(snapshot)
                persistGenerationRequest(context, generationRequestJson)
            }
        )
        if (!result.success) {
            return@AgentTool interruptedGenerationResult(
                context = context,
                generationType = "CONTENT",
                chapter = chapter,
                result = result,
                message = result.errorMessage.ifBlank { "正文生成失败" },
                generationRequestJson = generationRequestJson
            )
        }

        fun unsavedResult(message: String): AgentToolResult = generationOk(
            generationType = "CONTENT", chapter = chapter, result = result,
            generationRequestJson = generationRequestJson
        ).copy(success = false, errorMessage = message, summary = message)
        // 先留存完整产出，再响应暂停；取消工具状态时不会清除 resultJson。
        // 不改变章节，也不把尚未保存的预览标成成功。
        persistGenerationOutput(context, generationOk(
            generationType = "CONTENT", chapter = chapter, result = result,
            generationRequestJson = generationRequestJson
        ).contentJson)
        val saved = if (saveGeneratedContentPreview != null) {
            currentCoroutineContext().ensureActive()
            try {
                saveGeneratedContentPreview.invoke(context, chapter, result.text).also {
                    require(it.messageId > 0) { "正文草稿保存失败：无有效预览消息" }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@AgentTool unsavedResult(e.message ?: "正文草稿保存失败")
            }
        } else null
        generationOk(
            generationType = "CONTENT",
            chapter = chapter,
            result = result,
            generationRequestJson = generationRequestJson,
            saved = saved
        )
    }

    /** 共享生成服务把 styleBlock 放在首条 SYSTEM；规则置于文风与所有普通资料之前。 */
    private suspend fun generationSystemPrefix(bookId: Long): String {
        val rules = AgentPreferenceRulePrompt.load(preferenceRulesProvider)
        return AgentPreferenceRulePrompt.prepend(styleBlockOf(bookId), rules)
    }

    private fun generationOk(
        generationType: String,
        chapter: Chapter,
        result: ChapterGenerationResult,
        generationRequestJson: String = "{}",
        saved: SavedAgentContent? = null
    ): AgentToolResult {
        val label = if (generationType == "SYNOPSIS") "梗概" else "正文"
        val written = saved?.action == AgentGenerationAction.WRITTEN
        val note = when {
            generationType == "SYNOPSIS" -> "仅生成梗概草稿，尚未写入章节"
            written -> "已按用户设置写入本章正文，并保留可编辑草稿。不要重复写入。"
            saved?.action == AgentGenerationAction.CONFIRM_OVERWRITE ->
                "已保存可编辑草稿，本章已有正文，等待用户确认是否覆盖。不要调用写入工具重复保存。"
            saved != null -> "正文草稿已保存到可编辑弹窗，等待用户点击写入本章；不要调用写入工具重复保存"
            else -> "仅生成正文草稿，尚未保存预览或写入章节"
        }
        return AgentToolResult.ok(
            contentJson = jsonPayload {
                put("generationType", generationType)
                put("chapterId", chapter.id)
                put("chapterTitle", chapter.title)
                put("wordCount", result.text.length)
                put("text", result.text)
                put("reasoning", result.reasoning)
                put("wordRangeExceeded", result.over)
                put("wordRangeUnder", result.under)
                put("generationUsage", AgentGenerationUsage.toJson(result))
                put("truncated", false)
                put("written", written)
                put("previewSaved", saved != null)
                saved?.let { put("previewMessageId", it.messageId) }
                put("generationRequest", Json.parseToJsonElement(generationRequestJson))
                put("note", note)
            },
            summary = "已生成《${chapter.title}》$label ${result.text.length} 字" +
                if (written) "（已写入章节）" else "（草稿，未写入章节）",
            truncated = false
        )
    }

    /** 中断片段只进工具详情；不进入成功预览或章节写回流程。 */
    private suspend fun interruptedGenerationResult(
        context: AgentExecutionContext,
        generationType: String,
        chapter: Chapter,
        result: ChapterGenerationResult,
        message: String,
        generationRequestJson: String
    ): AgentToolResult {
        val hasUsage = result.promptTokens >= 0 || result.completionTokens > 0 || result.cachedTokens != null
        val hasOutput = result.text.isNotBlank() || result.reasoning.isNotBlank()
        if (!hasOutput && !hasUsage) return AgentToolResult.fail(message)
        val label = if (generationType == "SYNOPSIS") "梗概" else "正文"
        val failure = AgentToolResult(
            success = false,
            contentJson = jsonPayload {
                put("generationType", generationType)
                put("chapterId", chapter.id)
                put("chapterTitle", chapter.title)
                put("wordCount", result.text.length)
                put("text", result.text)
                put("reasoning", result.reasoning)
                put("generationUsage", AgentGenerationUsage.toJson(result))
                put("interrupted", true)
                put("truncated", true)
                put("written", false)
                put("previewSaved", false)
                put("errorMessage", message)
                put("generationRequest", Json.parseToJsonElement(generationRequestJson))
                put("note", if (hasOutput) "生成中断，仅保留已收到的部分产出，尚未保存预览或写入章节"
                    else "未收到可用产出，仅保留本次用量，尚未保存预览或写入章节")
            },
            summary = if (hasOutput) "$message；已保留《${chapter.title}》${label}的部分产出（未写入章节）"
                else "$message；已保留本次用量（未写入章节）",
            errorMessage = message
        )
        persistGenerationOutput(context, failure.contentJson)
        return failure
    }

    /** 先保存产出再响应取消；更新详情不会把失败 / 中断的工具标为成功。 */
    private suspend fun persistGenerationOutput(context: AgentExecutionContext, resultJson: String) {
        val executionId = context.toolExecutionId ?: return
        withContext(NonCancellable) {
            try {
                updateToolExecutionResult(executionId, resultJson)
            } catch (_: Exception) {
                // 最终工具结果仍携带产出；临时详情更新失败不重发模型请求。
            }
        }
    }

    /** 请求开始后立即更新 PENDING/RUNNING 工具记录；最终结果仍会再次携带同一快照。 */
    private suspend fun persistGenerationRequest(context: AgentExecutionContext, requestJson: String) {
        val executionId = context.toolExecutionId ?: return
        try {
            updateToolExecutionResult(
                executionId,
                jsonPayload {
                    put("generationRequest", Json.parseToJsonElement(requestJson))
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 最终结果仍会持久化同一份快照；临时详情更新失败不触发二次模型请求。
        }
    }

    /** 记录生文提示和人格元数据；人格正文脱敏，图片只记录数量/字符数，不落密钥或 data URL。 */
    private fun requestSnapshotJson(snapshot: ChapterGenerationRequestSnapshot): String {
        val request = snapshot.request
        return buildJsonObject {
            put("modelId", snapshot.modelId)
            put("model", request.model)
            put("temperature", request.temperature)
            put("maxTokens", request.maxTokens)
            put("systemPrompt", com.lianwenqi.app.ai.PersonaRoutePrompt.redactForLog(request.systemPrompt, request.personaRoute))
            put("personaPurpose", request.personaPurpose.name)
            put("personaStatus", request.personaRoute.status.name)
            put("personaRevision", request.personaRoute.revision)
            put("personaCharCount", request.personaRoute.charCount)
            put("webSearch", request.webSearch)
            put("nonStreaming", request.nonStreaming)
            put("antiTruncation", request.antiTruncation)
            putJsonArray("turns") {
                request.turns.forEach { turn ->
                    add(buildJsonObject {
                        put("role", turn.role.name)
                        put("content", turn.content)
                        put("cacheBreakpoint", turn.cacheBreakpoint)
                        put("imageCount", turn.images.size)
                        put("imageChars", turn.images.sumOf { it.length })
                    })
                }
            }
            putJsonArray("tools") {
                request.tools.forEach { tool ->
                    add(buildJsonObject {
                        put("name", tool.name)
                        put("description", tool.description)
                        put("parametersJson", tool.parametersJson)
                    })
                }
            }
        }.toString()
    }
    private suspend fun buildSynopsisReference(book: Book, chapter: Chapter): String = buildString {
        append("【书籍】《").append(book.title).append('》')
        if (book.intro.isNotBlank()) {
            append("（简介：").append(book.intro.take(MAX_BOOK_INTRO_CHARS)).append("）")
        }
        append('\n')
        val outline = buildOutlineBlock(book.id)
        if (outline.isNotBlank()) append('\n').append(outline)
        val volumes = buildVolumeSummaryBlock(book.id)
        if (volumes.isNotBlank()) append('\n').append(volumes)
        val prior = buildPriorChapterBlock(book.id, chapter, includeContent = false)
        if (prior.isNotBlank()) append('\n').append(prior)
    }.trimEnd()

    private suspend fun buildContentReference(book: Book, chapter: Chapter): String = buildString {
        append("【书籍】《").append(book.title).append('》')
        if (book.intro.isNotBlank()) {
            append("（简介：").append(book.intro.take(MAX_BOOK_INTRO_CHARS)).append("）")
        }
        append('\n')
        val outline = buildOutlineBlock(book.id)
        if (outline.isNotBlank()) append('\n').append(outline)
        val volumes = buildVolumeSummaryBlock(book.id)
        if (volumes.isNotBlank()) append('\n').append(volumes)
        val prior = buildPriorChapterBlock(book.id, chapter, includeContent = true)
        if (prior.isNotBlank()) append('\n').append(prior)
    }.trimEnd()

    private suspend fun buildOutlineBlock(bookId: Long): String {
        val items = outlineOf(bookId)
        if (items.isEmpty()) return ""
        val sb = StringBuilder("【作品大纲】\n")
        items.take(MAX_OUTLINE_ITEMS).forEach { item ->
            if (sb.length >= MAX_OUTLINE_CHARS) return@forEach
            val fields = outlineFieldsForDisplay(item.title, item.content)
            val head = fields.firstOrNull()?.second?.ifBlank { item.title } ?: item.title
            sb.append("【").append(outlineCategoryLabel(item.category)).append("】")
                .append("｛").append(head.take(MAX_OUTLINE_HEAD_CHARS)).append("｝\n")
            fields.drop(1).take(MAX_OUTLINE_FIELDS).forEach { field ->
                if (sb.length >= MAX_OUTLINE_CHARS) return@forEach
                sb.append(field.first).append("：")
                    .append(field.second.take(MAX_OUTLINE_FIELD_CHARS)).append('\n')
            }
        }
        return sb.toString().trimEnd().take(MAX_OUTLINE_CHARS)
    }

    private suspend fun buildVolumeSummaryBlock(bookId: Long): String {
        val summaries = volumeSummariesOf(bookId).filter { it.isActive }
        if (summaries.isEmpty()) return ""
        val volumeTitles = volumesOf(bookId).associate { it.id to it.title }
        val sb = StringBuilder("【整卷梗概】\n")
        summaries.take(MAX_VOLUME_SUMMARIES).forEach { summary ->
            if (sb.length >= MAX_VOLUME_CHARS) return@forEach
            sb.append("《").append(volumeTitles[summary.volumeId] ?: "分卷").append("》\n")
                .append(summary.effectiveContent.trim().take(MAX_VOLUME_SUMMARY_CHARS)).append('\n')
        }
        return sb.toString().trimEnd().take(MAX_VOLUME_CHARS)
    }

    private suspend fun buildPriorChapterBlock(
        bookId: Long,
        chapter: Chapter,
        includeContent: Boolean
    ): String {
        val prior = chaptersOf(bookId).filter {
            it.id != chapter.id && it.sortOrder < chapter.sortOrder
        }
        if (prior.isEmpty()) return ""
        val sb = StringBuilder("【前情章节】\n")
        prior.takeLast(MAX_PRIOR_CHAPTERS).forEach { previous ->
            sb.append("《").append(previous.title).append("》")
            if (previous.summary.isNotBlank()) {
                sb.append(" 梗概：").append(previous.summary.take(MAX_PRIOR_SUMMARY_CHARS))
            }
            sb.append('\n')
        }
        if (includeContent) {
            val content = prior.lastOrNull()?.content.orEmpty()
            if (content.isNotBlank()) {
                sb.append("【上一章正文结尾】\n")
                    .append(content.takeLast(MAX_PRIOR_CONTENT_CHARS)).append('\n')
            }
        }
        return sb.toString().trimEnd()
    }

    private suspend fun buildMemoryBlock(bookId: Long, summary: String): String {
        val hits = try {
            memoryRetrieve(bookId, summary.take(MAX_MEMORY_QUERY_CHARS), MAX_MEMORY_HITS)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            emptyList()
        }
        if (hits.isEmpty()) return ""
        val sb = StringBuilder("【记忆检索参考资料】\n")
        hits.forEach { hit ->
            if (sb.length >= MAX_MEMORY_CHARS) return@forEach
            sb.append(hit.take(MAX_MEMORY_HIT_CHARS)).append('\n')
        }
        return sb.toString().trimEnd().take(MAX_MEMORY_CHARS)
    }

    private fun chapterIdParam() = AgentToolParam(
        name = "chapterId",
        type = AgentToolParamType.LONG,
        description = "章节 id",
        required = true,
        minValue = 1
    )

    private fun instructionParam() = AgentToolParam(
        name = "instruction",
        type = AgentToolParamType.STRING,
        description = "可选写作要求；为空时使用默认生成指令",
        required = false,
        maxLength = MAX_INSTRUCTION_CHARS
    )

    companion object {
        private const val NO_BOOK = "当前 Agent 会话未绑定书籍，无法生成章节内容"

        private const val MAX_INSTRUCTION_CHARS = 2_000
        private const val MAX_SUMMARY_CHARS = 20_000

        private const val MAX_BOOK_INTRO_CHARS = 300
        private const val MAX_OUTLINE_ITEMS = 40
        private const val MAX_OUTLINE_HEAD_CHARS = 100
        private const val MAX_OUTLINE_FIELDS = 6
        private const val MAX_OUTLINE_FIELD_CHARS = 300
        private const val MAX_OUTLINE_CHARS = 10_000

        private const val MAX_VOLUME_SUMMARIES = 5
        private const val MAX_VOLUME_SUMMARY_CHARS = 2_000
        private const val MAX_VOLUME_CHARS = 6_000

        private const val MAX_PRIOR_CHAPTERS = 3
        private const val MAX_PRIOR_SUMMARY_CHARS = 1_200
        private const val MAX_PRIOR_CONTENT_CHARS = 2_000

        private const val MAX_MEMORY_QUERY_CHARS = 500
        private const val MAX_MEMORY_HITS = 5
        private const val MAX_MEMORY_HIT_CHARS = 1_000
        private const val MAX_MEMORY_CHARS = 4_000
    }
}
