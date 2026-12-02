package com.lianwenqi.app.agent.tool

import com.lianwenqi.app.agent.data.jsonPayload
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentContentPreviewCodec
import com.lianwenqi.app.agent.preview.AgentContentPreviewType
import com.lianwenqi.app.agent.preview.AgentPreviewOutlineItem
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.buildOutlineContentForAgent
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.entity.normalizeOutlineCategory
import com.lianwenqi.app.data.isStructuredOutlineContent
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.put

/** 保存本次生成结果的可编辑草稿；callback 只能持久化预览，不调用正式写入服务。 */
class AgentPreviewTools(
    private val createPreview: suspend (AgentExecutionContext, AgentContentPreview) -> Long
) {
    private val json = Json { encodeDefaults = true }

    fun create(): List<AgentTool> = listOf(
        textPreview("preview_chapter_content", "PREVIEW_CONTENT", AgentContentPreviewType.CONTENT, "正文"),
        outlinePreview(),
        textPreview("preview_synopsis", "PREVIEW_SYNOPSIS", AgentContentPreviewType.SYNOPSIS, "梗概")
    )

    private fun textPreview(name: String, capability: String, type: String, label: String) = AgentTool(
        toolKey = name,
        name = name,
        description = "保存本次生成的${label}为独立草稿预览，调用成功后会在 AI 回复后显示${label}预览按钮。" +
            "只保存本次草稿，不写入书籍，不触发正式写入确认；成功后简短回复，不要在聊天中重复长文。",
        capabilityKey = capability,
        permissionLevel = AgentToolPermission.GENERATE,
        maxArgumentsChars = MAX_ARGUMENTS_CHARS,
        parameters = listOf(
            titleParam(),
            AgentToolParam(
                name = "text",
                type = AgentToolParamType.STRING,
                description = "本次生成的完整${label}文本；不得只传摘要或截断内容",
                required = true,
                minLength = 1,
                maxLength = AgentContentPreviewCodec.MAX_TEXT_CHARS
            ),
            AgentToolParam(
                name = "chapterId",
                type = AgentToolParamType.LONG,
                description = "可选：对应章节 ID，仅作来源提示；未绑定已有章节时省略",
                minValue = 1
            )
        )
    ) { args, context ->
        save(context) {
            AgentContentPreview(
                type = type,
                title = args.string("title").trim(),
                text = args.string("text"),
                chapterId = if ("chapterId" in args.raw) args.long("chapterId") else null
            )
        }
    }

    private fun outlinePreview() = AgentTool(
        toolKey = "preview_outline",
        name = "preview_outline",
        description = "保存本次生成的大纲为独立、可编辑的草稿预览，调用成功后会在 AI 回复后显示大纲预览按钮。" +
            "itemsJson 必须是 JSON 数组字符串，每项包含 category、title、content。" +
            "分类可使用 STORY/CHARACTER/WORLD/INSPIRATION、中文分类名或自定义分类；保留自定义分类。" +
            "content 可用现有 n/v 字段数组的 JSON 字符串（首项为显示标签），或字段名：内容的文本。" +
            "只保存本次草稿，不写入书籍，不触发正式写入确认；成功后简短回复，不要在聊天中重复整份大纲。",
        capabilityKey = "PREVIEW_OUTLINE",
        permissionLevel = AgentToolPermission.GENERATE,
        maxArgumentsChars = MAX_ARGUMENTS_CHARS,
        parameters = listOf(
            titleParam(),
            AgentToolParam(
                name = "itemsJson",
                type = AgentToolParamType.STRING,
                description = "JSON 数组字符串，格式：[{\"category\":\"人设\",\"title\":\"主角\",\"content\":\"姓名：林舟\\n性格：谨慎\"}]",
                required = true,
                minLength = 2,
                maxLength = AgentContentPreviewCodec.MAX_JSON_CHARS
            )
        )
    ) { args, context ->
        save(context) {
            val raw = args.string("itemsJson")
            require(raw.length <= AgentContentPreviewCodec.MAX_JSON_CHARS) { "itemsJson 过大" }
            val items = json.decodeFromString(ListSerializer(AgentPreviewOutlineItem.serializer()), raw)
            val preview = AgentContentPreview(
                type = AgentContentPreviewType.OUTLINE,
                title = args.string("title").trim(),
                outlineItems = items
            )
            // 先校验原始数据，再复用书籍大纲的分类和字段格式，避免规范化掩盖非法输入。
            AgentContentPreviewCodec.validateToolInput(preview)
            preview.copy(outlineItems = items.map { item ->
                val title = item.title.trim()
                item.copy(
                    category = normalizeOutlineCategory(item.category),
                    title = title,
                    content = normalizeOutlineContent(title, item.content)
                )
            })
        }
    }

    /** 原始字段已严格校验；只补 / 移动头字段，所有实际字段保留原值与相对顺序。 */
    private fun normalizeOutlineContent(title: String, content: String): String {
        if (!isStructuredOutlineContent(content)) return buildOutlineContentForAgent(title = title, content = content)
        val fields = AgentContentPreviewCodec.parseOutlineFields(content)
        if (fields.first().first == OUTLINE_HEAD_LABEL && fields.first().second.isNotBlank()) return content
        val head = fields.singleOrNull { it.first == OUTLINE_HEAD_LABEL }?.second?.takeIf { it.isNotBlank() } ?: title
        return encodeOutlineFields(
            listOf(OUTLINE_HEAD_LABEL to head) + fields.filter { it.first != OUTLINE_HEAD_LABEL }
        )
    }

    private suspend fun save(
        context: AgentExecutionContext,
        build: () -> AgentContentPreview
    ): AgentToolResult = try {
        val preview = build()
        AgentContentPreviewCodec.encode(preview)
        val messageId = createPreview(context, preview)
        require(messageId > 0) { "预览保存没有返回有效消息 ID" }
        AgentToolResult.ok(
            contentJson = jsonPayload {
                put("messageId", messageId)
                put("previewType", preview.type)
                put("title", preview.title)
                put("written", false)
                put("note", "本次草稿已保存，AI 回复后会显示预览按钮；未写入书籍。请简短回复，不要重复长文。")
            },
            summary = "已保存《${preview.title}》草稿预览（未写入书籍）"
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: IllegalArgumentException) {
        AgentToolResult.fail(e.message ?: "预览参数不合法")
    }

    private fun titleParam() = AgentToolParam(
        name = "title",
        type = AgentToolParamType.STRING,
        description = "预览标题，例如章节标题或本次大纲名称",
        required = true,
        minLength = 1,
        maxLength = AgentContentPreviewCodec.MAX_TITLE_CHARS
    )

    companion object {
        // 覆盖完整正文及 JSON 转义；校验器与 Codec 再限制真实内容和最终存储字节数。
        const val MAX_ARGUMENTS_CHARS = 2 * AgentContentPreviewCodec.MAX_JSON_CHARS
    }
}
