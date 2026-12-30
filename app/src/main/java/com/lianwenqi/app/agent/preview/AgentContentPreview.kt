package com.lianwenqi.app.agent.preview

import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.isStructuredOutlineContent
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 只记录生成完成时应用采取的动作。历史消息、预览工具与手动打开草稿不触发自动写入。 */
@Serializable
enum class AgentGenerationAction { PREVIEW, CONFIRM_OVERWRITE, WRITTEN }

/** 本次任务生成的独立草稿；chapterId 只是来源提示，不授予书籍写入权限。 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class AgentContentPreview(
    val type: String,
    val title: String,
    val text: String = "",
    val chapterId: Long? = null,
    val outlineItems: List<AgentPreviewOutlineItem> = emptyList(),
    /** 显式写入时用来检测正文变化的基线。 */
    val sourceContentHash: String? = null,
    // 手动预览沿用原 JSON，保留同任务重试去重行为。
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val generationAction: AgentGenerationAction = AgentGenerationAction.PREVIEW
) {
    companion object {
        const val CONTENT = AgentContentPreviewType.CONTENT
        const val OUTLINE = AgentContentPreviewType.OUTLINE
        const val SYNOPSIS = AgentContentPreviewType.SYNOPSIS
    }
}

/** content 与现有 OutlineItem 一致：支持普通文本或 encodeOutlineFields 的 n/v 字段数组。 */
@Serializable
data class AgentPreviewOutlineItem(
    val category: String,
    val title: String,
    val content: String,
    val pinned: Boolean = false,
    val updatable: Boolean = false
)

object AgentContentPreviewType {
    const val CONTENT = "CONTENT"
    const val OUTLINE = "OUTLINE"
    const val SYNOPSIS = "SYNOPSIS"
}

/**
 * 消息落库与编辑共用的边界校验。不截断正文，也不在 encode/decode 时改写用户草稿。
 * 解码失败 / 未知类型 / 空白或超限内容返回 null，UI 不应回退展示原始 JSON。
 */
object AgentContentPreviewCodec {
    const val MAX_TITLE_CHARS = 200
    const val MAX_TEXT_CHARS = 200_000
    const val MAX_OUTLINE_ITEMS = 200
    const val MAX_CATEGORY_CHARS = 100
    const val MAX_OUTLINE_ITEM_CONTENT_CHARS = 32_000
    const val MAX_TOTAL_CONTENT_CHARS = 200_000
    const val MAX_OUTLINE_FIELDS = 100
    /** 低于 Android 默认 CursorWindow 的单行容量，为其他消息字段留出余量。 */
    const val MAX_JSON_BYTES = 1024 * 1024
    const val MAX_JSON_CHARS = MAX_JSON_BYTES

    private val json = Json { encodeDefaults = true }

    /** 非法数据抛出 IllegalArgumentException，调用者可直接向用户展示错误信息。 */
    fun encode(preview: AgentContentPreview): String {
        validate(preview)
        val encoded = json.encodeToString(AgentContentPreview.serializer(), preview)
        requireJsonSize(encoded)
        return encoded
    }

    fun decode(raw: String): AgentContentPreview? {
        if (raw.isBlank() || raw.length > MAX_JSON_CHARS) return null
        return try {
            requireJsonSize(raw)
            json.decodeFromString(AgentContentPreview.serializer(), raw).also(::validate)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun validate(preview: AgentContentPreview) = validate(preview, requireOutlineHead = true)

    /** 工具原始入参先严格校验字段，再补齐 / 移动显示标签；不能静默忽略未知数据。 */
    internal fun validateToolInput(preview: AgentContentPreview) {
        validate(preview, requireOutlineHead = false)
        if (preview.type == AgentContentPreviewType.OUTLINE) {
            require(preview.outlineItems.isNotEmpty()) { "大纲预览至少需要一个条目" }
        }
    }

    private fun validate(preview: AgentContentPreview, requireOutlineHead: Boolean) {
        require(preview.type in setOf(
            AgentContentPreviewType.CONTENT,
            AgentContentPreviewType.OUTLINE,
            AgentContentPreviewType.SYNOPSIS
        )) { "不支持的预览类型：${preview.type.take(40)}" }
        require(preview.title.isNotBlank()) { "预览标题不能为空" }
        require(preview.title.length <= MAX_TITLE_CHARS) { "预览标题不能超过 $MAX_TITLE_CHARS 字" }
        require(preview.chapterId == null || preview.chapterId > 0) { "chapterId 必须是正整数" }
        require(preview.generationAction == AgentGenerationAction.PREVIEW ||
            (preview.type == AgentContentPreviewType.CONTENT && preview.chapterId != null && preview.sourceContentHash != null)) {
            "只有绑定章节的正文草稿可以记录生成写入结果"
        }
        require(preview.sourceContentHash == null ||
            (preview.type == AgentContentPreviewType.CONTENT && preview.chapterId != null &&
                preview.sourceContentHash.matches(Regex("[0-9a-f]{64}")))) {
            "正文快照必须是已绑定章节的 SHA-256 值"
        }
        require(preview.text.length <= MAX_TEXT_CHARS) { "预览文本不能超过 $MAX_TEXT_CHARS 字" }
        require(preview.outlineItems.size <= MAX_OUTLINE_ITEMS) { "大纲预览最多 $MAX_OUTLINE_ITEMS 项" }
        require('\u0000' !in preview.title && '\u0000' !in preview.text) { "预览不能包含空字符" }

        if (preview.type != AgentContentPreviewType.OUTLINE) {
            require(preview.text.isNotBlank()) { "正文 / 梗概预览文本不能为空" }
            require(preview.outlineItems.isEmpty()) { "正文 / 梗概预览不能包含大纲条目" }
            return
        }
        require(preview.text.isEmpty()) { "大纲预览请使用 outlineItems，不使用 text" }
        require(preview.chapterId == null) { "大纲预览不能绑定单个章节" }
        // 用户可删除草稿的最后一项并保存；生成入口仍要求至少一个条目。
        var totalChars = 0L

        preview.outlineItems.forEach { item ->
            require(item.category.isNotBlank()) { "大纲分类不能为空" }
            require(item.category.length <= MAX_CATEGORY_CHARS) { "大纲分类不能超过 $MAX_CATEGORY_CHARS 字" }
            require(item.title.isNotBlank()) { "大纲条目标题不能为空" }
            require(item.title.length <= MAX_TITLE_CHARS) { "大纲条目标题不能超过 $MAX_TITLE_CHARS 字" }
            require(item.content.isNotBlank()) { "大纲条目内容不能为空" }
            require(item.content.length <= MAX_OUTLINE_ITEM_CONTENT_CHARS) {
                "单条大纲内容不能超过 $MAX_OUTLINE_ITEM_CONTENT_CHARS 字"
            }
            require('\u0000' !in item.category && '\u0000' !in item.title && '\u0000' !in item.content) {
                "大纲条目不能包含空字符"
            }
            validateOutlineFields(item.content, requireOutlineHead)
            totalChars += item.category.length + item.title.length + item.content.length
        }
        require(totalChars <= MAX_TOTAL_CONTENT_CHARS) { "大纲预览总内容不能超过 $MAX_TOTAL_CONTENT_CHARS 字" }
    }

    private fun requireJsonSize(raw: String) {
        require(raw.length <= MAX_JSON_CHARS && raw.toByteArray(Charsets.UTF_8).size <= MAX_JSON_BYTES) {
            "预览 JSON 不能超过 $MAX_JSON_BYTES 字节"
        }
    }

    /** 结构化存储首项固定为非空显示标签，UI 可安全将 drop(1) 作为正文。 */
    private fun validateOutlineFields(content: String, requireOutlineHead: Boolean) {
        if (!isStructuredOutlineContent(content)) return
        val fields = parseOutlineFields(content)
        val heads = fields.filter { it.first == OUTLINE_HEAD_LABEL }
        require(heads.size <= 1) { "大纲结构化内容只能有一个显示标签" }
        heads.forEach { require(it.second.length <= MAX_TITLE_CHARS) { "大纲显示标签不能超过 $MAX_TITLE_CHARS 字" } }
        if (requireOutlineHead) {
            require(fields.first().first == OUTLINE_HEAD_LABEL && fields.first().second.isNotBlank()) {
                "大纲结构化内容首项必须是非空显示标签"
            }
        }
        require(fields.any { it.first != OUTLINE_HEAD_LABEL && it.second.isNotBlank() }) {
            "大纲条目需要实际内容字段"
        }
    }

    /** 严格读取 n/v；不使用现有兼容解码器的静默回落，未知字段也必须报错。 */
    internal fun parseOutlineFields(content: String): List<Pair<String, String>> {
        val fields = json.parseToJsonElement(content) as? JsonArray
            ?: throw IllegalArgumentException("大纲结构化内容必须是 n/v 字段数组")
        require(fields.isNotEmpty() && fields.size <= MAX_OUTLINE_FIELDS) {
            "大纲结构化内容需要 1-$MAX_OUTLINE_FIELDS 个字段"
        }
        return fields.map { field ->
            val obj = field as? JsonObject
                ?: throw IllegalArgumentException("大纲字段必须是 n/v 对象")
            require(obj.keys == setOf("n", "v")) { "大纲字段必须且只能包含 n/v" }
            val name = obj["n"] as? JsonPrimitive
            val value = obj["v"] as? JsonPrimitive
            require(name?.isString == true && name.content.isNotBlank() && name.content.length <= MAX_TITLE_CHARS) {
                "大纲字段 n 必须是非空字段名"
            }
            require(value?.isString == true) { "大纲字段 v 必须是字符串" }
            val fieldName = requireNotNull(name).content
            val fieldValue = requireNotNull(value).content
            require('\u0000' !in fieldName && '\u0000' !in fieldValue) { "大纲字段不能包含空字符" }
            fieldName to fieldValue
        }
    }
}
