package com.lianwenqi.app.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.lianwenqi.app.util.shortHash
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 书籍分组 */
@Entity(tableName = "book_group")
data class BookGroup(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

/** 书籍 */
@Entity(tableName = "book")
data class Book(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val intro: String = "",
    /** 封面本地路径，为空时用纯色封面 */
    val coverPath: String? = null,
    /** 纯色封面底色（ARGB） */
    val coverColor: Int = 0xFF3F51B5.toInt(),
    /** 分卷标题前缀，%n 阿拉伯数字，%N 中文数字 */
    val volumePrefix: String = "第%n卷",
    /** 章节标题前缀 */
    val chapterPrefix: String = "第%n章",
    val pinned: Boolean = false,
    val groupId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** 上次编辑的章节，用于书架展示 */
    val lastChapterId: Long? = null,
    val lastChapterTitle: String? = null,
    /** 绑定的文风档案 id；0 表示未绑定（不建外键，引用一致性由 StyleRepository 保证） */
    @ColumnInfo(defaultValue = "0")
    val styleId: Long = 0,
    /** 封面装饰符号；null 表示按 id / 标题自动轮换 */
    val coverGlyph: String? = null,
    /** 封面底部英文；空串表示不显示 */
    @ColumnInfo(defaultValue = "LIANWENLU")
    val coverEnglish: String = "LIANWENLU",
    /** 封面书名显示方式：0 完整书名，1 仅前 4 个字 */
    @ColumnInfo(defaultValue = "0")
    val coverTitleMode: Int = 0,
    /** 本书默认使用的 AI 模型；0 表示不绑定，沿用当前选择 */
    @ColumnInfo(defaultValue = "0")
    val aiModelId: Long = 0
)

/** 文风样本来源类型 */
enum class StyleSourceType(val label: String) {
    /** 由整本书文件抽取样本 */
    WHOLE_BOOK("整本书文件"),
    /** 由多个章节抽取样本 */
    CHAPTERS("多个章节"),
    /** 手动创建（没有样本文本） */
    MANUAL("手动创建");

    companion object {
        /** 解析存储值；未知值回落到 [MANUAL]，保证旧数据与未来新增类型都能读 */
        fun fromKey(key: String): StyleSourceType =
            entries.firstOrNull { it.name == key } ?: MANUAL
    }
}

/**
 * 文风档案：从样本文本分析得到、可复用的结构化文风结果。
 * 只保存分析结果与来源元数据，不保存整本书 / 章节的原始正文。
 */
@Entity(tableName = "style_profile")
data class StyleProfile(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** 来源类型存储值，见 [StyleSourceType] */
    val sourceType: String = StyleSourceType.MANUAL.name,
    /** 来源元数据（JSON 对象）：文件名 / 章节数 / 样本字数 / 抽样范围等，不含正文 */
    val sourceMeta: String = "{}",
    /** 结构化分析结果（JSON 对象），大小上限见 [MAX_ANALYSIS_JSON_BYTES] */
    val analysisJson: String = "{}",
    /** 分析模板版本号，用于区分不同版本的分析格式 */
    val analysisVersion: Int = 1,
    /** 生成该档案时使用的模型标识 / 名称（仅作历史记录，不存任何密钥） */
    val modelName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val sourceTypeEnum: StyleSourceType get() = StyleSourceType.fromKey(sourceType)

    companion object {
        /** analysisJson 字节上限（约 32KB）；超限由 StyleRepository 明确报错，不静默截断 */
        const val MAX_ANALYSIS_JSON_BYTES = com.lianwenqi.app.data.style.STYLE_ANALYSIS_MAX_BYTES
        /** sourceMeta 字节上限 */
        const val MAX_SOURCE_META_BYTES = 8 * 1024
        /** 档案名称长度上限 */
        const val MAX_NAME_LENGTH = 100
    }
}

/** 分卷 */
@Entity(tableName = "volume", indices = [Index("bookId")])
data class Volume(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val title: String,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

/** 章节：标题 + 正文 + 梗概 */
@Entity(tableName = "chapter", indices = [Index("bookId"), Index("volumeId")])
data class Chapter(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val volumeId: Long? = null,
    val title: String,
    /** 章节梗概 */
    val summary: String = "",
    /** 正文 */
    val content: String = "",
    /** 上一次退出时光标位置（快速定位） */
    val lastCursor: Int = 0,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/** 内置的大纲分类（标签）。key 即存储值，label 为展示名 */
enum class OutlineCategory(val label: String) {
    STORY("故事大纲"),
    CHARACTER("人设"),
    WORLD("世界观"),
    INSPIRATION("灵感库")
}

/** 书籍默认的大纲分类标签（存储值） */
val defaultOutlineKeys: List<String> = OutlineCategory.entries.map { it.name }

/** 存储值 → 展示名；自定义标签的存储值即展示名 */
fun outlineCategoryLabel(key: String): String =
    OutlineCategory.entries.firstOrNull { it.name == key }?.label ?: key

/**
 * 把大纲分类的展示名 / 别名归一化为内置分类存储值；未知分类（自定义标签）原样返回。
 *
 * 早期 Agent 写入时直接把「人设」等展示名落库，导致按 CHARACTER 读取时查不到，这里统一兜底。
 */
fun normalizeOutlineCategory(raw: String): String {
    val key = raw.trim()
    if (key.isEmpty()) return key
    OutlineCategory.entries.firstOrNull { it.name.equals(key, ignoreCase = true) }
        ?.let { return it.name }
    return when (key) {
        "人设", "人物", "角色" -> OutlineCategory.CHARACTER.name
        "世界观", "设定" -> OutlineCategory.WORLD.name
        "故事大纲", "故事", "剧情", "大纲" -> OutlineCategory.STORY.name
        "灵感库", "灵感" -> OutlineCategory.INSPIRATION.name
        else -> key
    }
}

/** 作品大纲条目 */
@Serializable
@Entity(tableName = "outline_item", indices = [Index("bookId")])
data class OutlineItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    /** 所属分类标签的存储值（内置分类用 OutlineCategory.name，自定义标签用标签名本身） */
    val category: String = OutlineCategory.STORY.name,
    /** 明线 / 暗线等标签 */
    val tag: String = "",
    val title: String,
    val content: String = "",
    val sortOrder: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
    /**
     * 是否参与「卷梗概」压缩完成后的大纲更新（界面上显示闪电标记）。
     * 与 [pinned] 是两条独立属性，可同时存在。
     */
    @ColumnInfo(defaultValue = "0") val updatable: Boolean = false,
    /** 是否「常驻化」（界面上显示图钉标记），按条目独立设置 */
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false,
    /** null：有效，0：回收站，正数：合并主项的本书 ID。保留原行及同步身份。 */
    val archivedTo: Long? = null
)

/**
 * 长期记忆：书籍正文切块后的向量化片段。
 * 只存正文（不含梗概 / 大纲），发送时用「本章梗概 + 当前提示词」做语义检索，
 * 命中片段作为临时参考资料随请求发送（不改会话前缀、不落库）。
 */
@Entity(
    tableName = "memory_chunk",
    indices = [
        Index("bookId"),
        Index("chapterId"),
        Index(value = ["chapterId", "chunkIndex"], unique = true)
    ]
)
data class MemoryChunk(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val volumeId: Long? = null,
    val chapterId: Long,
    /** 章节内的块序号，从 0 开始 */
    val chunkIndex: Int,
    /** 块正文，用于检索命中后拼参考资料 */
    val text: String,
    /** 块文本的稳定短哈希，用于增量判定（命中即跳过） */
    val hash: String,
    /** 向量化时该章节的 updatedAt，正文再次变更即失效重算 */
    val chapterUpdatedAt: Long,
    /** 向量维度，校验一致性；换模型导致维度变化时需重跑 */
    val dim: Int,
    /** 向量数据（FloatArray 小端编码） */
    val vector: ByteArray,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * 提示词类型：
 * - [MODEL]：模型提示词，只作为模板复制到模型的 systemPrompt，不参与对话注入；
 * - [QUICK]：在 AI 对话 / Agent 面板选取后追加到输入框；普通对话与侧栏可直接发送固定项。
 */
enum class PromptType(val label: String) {
    MODEL("模型提示词"),
    QUICK("快捷提示词")
}

/** 提示词库：两种类型共用一张表，靠 [Prompt.type] 区分 */
@Entity(tableName = "prompt")
data class Prompt(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    /** 旧版本数据迁移后一律为 [PromptType.QUICK] */
    @ColumnInfo(defaultValue = "QUICK") val type: PromptType = PromptType.QUICK,
    val createdAt: Long = System.currentTimeMillis()
)

enum class ApiType(val label: String) {
    /** 中转站 / 绝大多数兼容接口只实现这一种，选错会直接 404 */
    CHAT_COMPLETIONS("OpenAI Chat Completions（中转站通用）"),
    RESPONSES("OpenAI Responses（仅部分官方接口）"),
    ANTHROPIC_MESSAGES("Anthropic Messages（Claude 原生）")
}

/** AI 供应商 */
@Entity(tableName = "provider")
data class Provider(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val baseUrl: String,
    val apiType: ApiType = ApiType.CHAT_COMPLETIONS,
    val apiKey: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * 供应商下的 API 密钥。
 *
 * 一个供应商可以配置多个密钥（主账号 / 备用账号 / 中转站…），
 * 模型必须归属于具体密钥，请求时也只使用所属密钥的 apiKey。
 */
@Entity(tableName = "provider_key", indices = [Index("providerId")])
data class ProviderKey(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val providerId: Long,
    /** 密钥备注，便于区分账号 / 用途 / 中转站 */
    val name: String = "默认密钥",
    val apiKey: String = "",
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** 当前密钥使用的接口协议；新密钥默认使用 OpenAI Chat Completions。 */
    @ColumnInfo(defaultValue = "'CHAT_COMPLETIONS'")
    val apiType: ApiType = ApiType.CHAT_COMPLETIONS
) {
    /** 脱敏展示：保留前后少量字符，永远不展示完整密钥 */
    val maskedKey: String
        get() = when {
            apiKey.isBlank() -> "未填写"
            apiKey.length <= 8 -> "sk-****"
            else -> apiKey.take(4) + "****" + apiKey.takeLast(4)
        }
}

/** 供应商下的模型（[providerKeyId] 决定实际使用哪个密钥） */
@Entity(tableName = "ai_model", indices = [Index("providerId"), Index("providerKeyId")])
data class AiModel(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val providerId: Long,
    /** 所属 API 密钥；0 表示历史数据尚未归属（启动迁移会回填） */
    @ColumnInfo(defaultValue = "0")
    val providerKeyId: Long = 0,
    /** 模型标识（请求时提交的 model 名） */
    val name: String,
    /** 用户自定义的显示名，用于区分同类模型；为空时回退显示 [name] */
    val alias: String = "",
    val temperature: Float = 0.8f,
    /** 最大输出 token；<= 0 表示不限（不向接口发送 max_tokens） */
    val maxTokens: Int = 8192,
    /** 最多携带的历史消息条数（上下文窗口）；0 表示不限（携带全部历史），否则取最近 N 条 */
    val maxContext: Int = 20,
    /**
     * 模型真实的 Token 上下文窗口；0 表示未知（禁止拿 [maxContext] 当 Token 数使用）。
     * 整卷压缩等需要按 Token 分批的功能据此判定，缺省为 0。
     */
    @ColumnInfo(defaultValue = "0")
    val contextWindow: Int = 0,
    val isDefault: Boolean = false,
    /** 预设提示词 */
    val systemPrompt: String = "",
    /** 是否开启思考/推理模式；默认开启 */
    val reasoningEnabled: Boolean = true,
    /** 思考强度档位存储值：low / medium / high / max（低/中/高/极）；默认最高强度 */
    val reasoningLevel: String = "max",
    /** true：用户手动创建的模型，模型标识可修改；false：来自厂商列表，模型标识只读 */
    val custom: Boolean = false,
    /**
     * 该模型是否支持内置联网搜索（由用户在模型配置里标记）。
     * 仅此标记为 true 时，聊天工具条才显示联网搜索按钮，并在请求中携带搜索参数。
     */
    @ColumnInfo(defaultValue = "0")
    val webSearchEnabled: Boolean = false,
    /** 绑定的创作人格档案；null 表示不注入人格，删除或失效时按未绑定处理。 */
    @ColumnInfo(defaultValue = "NULL")
    val creativePersonaProfileId: Long? = null
) {
    /** 界面展示用名称 */
    val displayName: String get() = alias.ifBlank { name }
}

enum class ChatRole { SYSTEM, USER, ASSISTANT }

@Entity(tableName = "chat_session")
data class ChatSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String = "新对话",
    val bookId: Long? = null,
    /** 从章节内发起的会话所绑定的章节；为空表示从导航栏发起（不记忆） */
    val chapterId: Long? = null,
    val modelId: Long? = null,
    /**
     * 会话级「前缀」：已冻结的参考资料条目与自定义前缀（JSON，见 [SessionPrefix]）。
     * 只属于当前会话，新建对话即全新的空前缀，删除会话随之删除。
     */
    val prefix: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_message", indices = [Index("sessionId")])
data class ChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val role: ChatRole,
    val content: String,
    /** 助手回答所回应的用户消息 id；0 表示独立消息（不参与重新生成的版本切换） */
    val replyToId: Long = 0,
    /** 同一用户消息下的回答版本序号，从 0 开始 */
    val variantIndex: Int = 0,
    /** 多版本回答中当前展示的版本 */
    val active: Boolean = true,
    /** 模型的深度思考内容，为空表示没有思考过程 */
    val reasoning: String = "",
    /** 发送这条消息时选中的上下文快照（书籍/章节/大纲），用于在消息上回显「文件清单」 */
    val contextSnapshot: String = "",
    /**
     * 随消息一起发给模型、但不显示在对话气泡里的附加提示词（如「＋本章梗概」的章节名与梗概）。
     * 它与 content 一起落库，重建历史时原样拼回，保证跨轮请求前缀逐字节一致。
     */
    val promptExtra: String = "",
    /**
     * 本次回答消耗的输入 token（usage.prompt_tokens）。
     * [PROMPT_TOKENS_UNKNOWN]（-1）表示服务商没有提供分母，不能按 0 计算命中率。
     */
    val promptTokens: Int = 0,
    /* 本次回答消耗的输出 token（usage.completion_tokens），0 表示未记录 */
    val completionTokens: Int = 0,
    /**
     * 本次输入中命中缓存的 token 数，用于计算缓存命中率。
     * 0 表示服务端明确报告未命中；[CACHE_TOKENS_UNKNOWN]（-1）表示服务端未提供缓存统计。
     * 旧版本写入的 0 无法区分「明确未命中」与「当时未解析到字段」，保留原值不做改写。
     */
    val cachedTokens: Int = 0,
    /** 回答正文是否被用户收起；收起后再次打开会话仍保持收起 */
    val contentCollapsed: Boolean = false,
    /**
     * 本对话发生时所在章节 id（0 表示未绑定章节）。
     * 用于把历史对话按章节分组后整组收起，新一轮对话记录的是发送当时所处的章节。
     */
    val chapterId: Long = 0,
    /**
     * 本轮发送时的提示词日志快照（JSON，见 [com.lianwenqi.app.data.PromptLog]）。
     * 供「查看日志 / 查看本轮提示词」弹窗回显当时的预设、上下文与本轮提示词。
     */
    val promptLog: String = "",
    /**
     * 未绑定章节的「本轮对话」自定义名称（存于该轮的用户消息上）。
     * 为空时界面按「第X轮对话」显示；编辑只改这里，不会同步到书籍章节。
     */
    val roundName: String = "",
    /**
     * 本轮随消息发送的附件清单（JSON 数组）：图片 / 文件 / 链接。
     * 图片与文件只记录本地缓存路径，发送时按需读取，避免把 base64 与大段文本写进数据库。
     */
    @ColumnInfo(defaultValue = "''")
    val attachments: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        /** [cachedTokens] 的未知哨兵：服务端没有提供可识别的缓存统计（不是命中 0） */
        const val CACHE_TOKENS_UNKNOWN = -1

        /** [promptTokens] 的未知哨兵：服务端没有提供输入 Token（不是输入 0） */
        const val PROMPT_TOKENS_UNKNOWN = -1
    }
}

/**
 * 一条消息发送时的上下文选择快照。
 * 编码为「书籍id|章节id|大纲id|梗概章节id|正文章节id|章节全选|梗概全选|正文全选|卷梗概id|v3」的紧凑字符串，
 * 存入 [ChatMessage.contextSnapshot]（v2 为「…|v2」，没有卷梗概字段；v1 为
 * 「书籍id|章节id|大纲id|含梗概|含正文|章节全选」，解析时按旧语义把全局开关展开到当时的章节列表）。
 *
 * [volumeSummaryIds] 存的是 [com.lianwenqi.app.data.entity.VolumeSummary.id]（不是 volumeId）：
 * 卷梗概有版本概念，记录具体生效版本才能精确回显「当时用的是哪一版」，
 * 恢复选择时再按「仍存在、仍生效、属于当前书」过滤。
 */
data class ContextSnapshot(
    val bookIds: List<Long> = emptyList(),
    val chapterIds: List<Long> = emptyList(),
    val outlineIds: List<Long> = emptyList(),
    /** 纳入「梗概」的章节 id（与 [chapterIds] 取交集后生效） */
    val summaryChapterIds: List<Long> = emptyList(),
    /** 纳入「正文」的章节 id（与 [chapterIds] 取交集后生效） */
    val contentChapterIds: List<Long> = emptyList(),
    /** 章节是否处于「全选」状态：为真时忽略 [chapterIds]，按当前书本的全部章节重新展开 */
    val chapterAll: Boolean = false,
    /** 梗概是否全选：为真时忽略 [summaryChapterIds]，按当前书本的全部章节重新展开 */
    val summaryAll: Boolean = true,
    /** 正文是否全选：为真时忽略 [contentChapterIds]，按当前书本的全部章节重新展开 */
    val contentAll: Boolean = true,
    /** 显式选中的整卷梗概版本 id（VolumeSummary.id），与章节材料彼此独立 */
    val volumeSummaryIds: List<Long> = emptyList()
) {
    val isEmpty: Boolean
        get() = bookIds.isEmpty() && chapterIds.isEmpty() && outlineIds.isEmpty() &&
            volumeSummaryIds.isEmpty()

    fun encode(): String = listOf(
        bookIds.joinToString(","),
        chapterIds.joinToString(","),
        outlineIds.joinToString(","),
        summaryChapterIds.joinToString(","),
        contentChapterIds.joinToString(","),
        if (chapterAll) "1" else "0",
        if (summaryAll) "1" else "0",
        if (contentAll) "1" else "0",
        volumeSummaryIds.joinToString(","),
        "v3"
    ).joinToString("|")
}

/** 解析 [ChatMessage.contextSnapshot]；旧消息没有快照时返回空快照 */
fun decodeContextSnapshot(raw: String): ContextSnapshot {
    if (raw.isBlank()) return ContextSnapshot()
    val parts = raw.split("|")
    fun ids(part: String?): List<Long> =
        part?.split(",")?.mapNotNull { it.trim().toLongOrNull() } ?: emptyList()
    if (parts.getOrNull(9) == "v3") {
        return ContextSnapshot(
            bookIds = ids(parts[0]),
            chapterIds = ids(parts[1]),
            outlineIds = ids(parts[2]),
            summaryChapterIds = ids(parts[3]),
            contentChapterIds = ids(parts[4]),
            chapterAll = parts.getOrNull(5) == "1",
            summaryAll = parts.getOrNull(6) == "1",
            contentAll = parts.getOrNull(7) == "1",
            volumeSummaryIds = ids(parts[8])
        )
    }
    if (parts.getOrNull(8) == "v2") {
        return ContextSnapshot(
            bookIds = ids(parts[0]),
            chapterIds = ids(parts[1]),
            outlineIds = ids(parts[2]),
            summaryChapterIds = ids(parts[3]),
            contentChapterIds = ids(parts[4]),
            chapterAll = parts.getOrNull(5) == "1",
            summaryAll = parts.getOrNull(6) == "1",
            contentAll = parts.getOrNull(7) == "1"
        )
    }
    // 旧格式：字段 3/4 为全局「含梗概 / 含正文」布尔，按当时的章节列表展开成集合
    val chapters = ids(parts.getOrNull(1))
    val summaryOn = parts.getOrNull(3) != "0"
    val contentOn = parts.getOrNull(4) != "0"
    return ContextSnapshot(
        bookIds = ids(parts.getOrNull(0)),
        chapterIds = chapters,
        outlineIds = ids(parts.getOrNull(2)),
        summaryChapterIds = if (summaryOn) chapters else emptyList(),
        contentChapterIds = if (contentOn) chapters else emptyList(),
        chapterAll = parts.getOrNull(5) == "1",
        summaryAll = summaryOn,
        contentAll = contentOn
    )
}

/**
 * 会话前缀里的一个冻结条目：记录的 id 与「冻结当时渲染出来的字面文本」。
 * 存字面文本而不是每轮按 id 重算，才能保证前缀逐字节稳定、不被后续改动打破。
 */
@Serializable
data class PrefixEntry(
    val id: Long,
    /** 冻结当时渲染的文本（书籍含简介，大纲含字段行，章节含梗概/正文） */
    val text: String,
    /** 大纲条目的分类存储值（拼接时据相邻关系输出分类标题）；书籍 / 章节条目为空 */
    val category: String = ""
)

@Serializable
data class SessionPrefix(
    /** 自定义前缀（纯文本）：建立前缀时从设置取一次后冻结在本会话，之后不随设置变化 */
    val custom: String = "",
    /**
     * 文风约束块（纯文本）：会话前缀的**首块**，优先级高于自定义前缀与参考资料。
     * 首次能读到可用文风时冻结在这里，之后不随档案编辑 / 换绑变化；
     * 为空表示尚未冻结（未绑定或当时读取失败），下次发送会再尝试读取。
     */
    val style: String = "",
    /** 是否已建立：为 false 时下次发送才会取一次设置里的自定义前缀 */
    val initialized: Boolean = false,
    /**
     * 「一开始的上下文预设」：仅在首轮发送时把当时勾选的书籍 / 大纲 / 章节冻结进这里，
     * 作为最前面的参考资料块，之后不再增长，从而不破坏「预设 + 历史对话」的前缀字节结构。
     */
    val books: List<PrefixEntry> = emptyList(),
    val outlines: List<PrefixEntry> = emptyList(),
    /** 已冻结进前缀的整卷梗概条目（F7）：排在章节材料之前、大纲之后 */
    val volumeSummaries: List<PrefixEntry> = emptyList(),
    val chapters: List<PrefixEntry> = emptyList(),
    /**
     * 上一次发送时勾选的 id 集合（用于判断「本次是否为重新勾选」）：
     * 只有从「上次没勾选」变成「本次勾选」的条目才需要处理，持续勾选的条目一律不再刷新。
     */
    val checkedBooks: List<Long> = emptyList(),
    val checkedOutlines: List<Long> = emptyList(),
    val checkedChapters: List<Long> = emptyList(),
    /** 上一次发送时勾选的整卷梗概版本 id（F7） */
    val checkedVolumeSummaries: List<Long> = emptyList(),
    /**
     * 已提交过「梗概 / 正文」的章节 id（只增不减）：
     * 前缀冻结、历史尾部追加都算已提交。用于判断本次新勾选的梗概 / 正文是否还需要注入，
     * 避免「章节已在前缀里、只是后补勾了梗概」时被当成重复项跳过。
     * 旧会话没有这两个字段时为空，由已冻结的前缀条目文本推断一次。
     */
    val summaryChapters: List<Long> = emptyList(),
    val contentChapters: List<Long> = emptyList(),
    /**
     * 已经「追加到历史对话尾端」的条目 id（只增不减）：
     * 首轮之后新勾选的内容不再回填前置预设，而是渲染成文本挂到当轮用户消息尾端成为历史的一部分；
     * 记录这些 id 后，后续「取消勾选再重新勾选」不会重复追加。
     */
    val tailBooks: List<Long> = emptyList(),
    val tailOutlines: List<Long> = emptyList(),
    val tailChapters: List<Long> = emptyList(),
    /** 已追加到历史尾端的整卷梗概版本 id（F7） */
    val tailVolumeSummaries: List<Long> = emptyList(),
    /**
     * 「适配性筛选」动态命中的大纲条目 id（只增不减）：
     * 开启适配性筛选后，非常驻化分类下「显示标签」被本章梗概命中的条目，
     * 其完整字段（表）作为「新增大纲资料」随当轮用户消息落库；记录 id 后，
     * 后续重复命中的条目不再重复提交，只有新命中的才追加。
     */
    val autoOutlineIds: List<Long> = emptyList(),
    /**
     * 已提交过的长期记忆检索片段（只增不减，存片段文本的稳定短哈希）：
     * 命中的片段随当轮用户消息落库后记入这里，后续轮次即使再次召回同一片段也不再重复提交，
     * 避免同一批参考资料在多轮里反复占 token（内容仍在历史对话里，不会丢）。
     */
    val autoMemoryKeys: List<String> = emptyList(),
    /**
     * 「历史对话前缀」开关：在新建会话时从「前缀词管理」冻结，之后修改设置不影响本会话。
     * 历史梗概 / 历史正文按本会话消息涉及章节每次发送重算；
     * [historyMessageOn] 为总开关，[historyAiOn] / [historyUserOn] 控制注入哪些角色的消息。
     */
    val historySummaryOn: Boolean = false,
    val historyContentOn: Boolean = false,
    val historyMessageOn: Boolean = false,
    val historyAiOn: Boolean = false,
    val historyUserOn: Boolean = false
) {
    fun encode(): String = prefixJson.encodeToString(serializer(), this)

    /** 长期记忆去重：剔除本会话已提交过的检索片段，只返回尚未提交过的新片段 */
    fun freshMemoryHits(hits: List<String>): List<String> =
        hits.filterNot { shortHash(it) in autoMemoryKeys }

    /**
     * 该大纲条目的内容是否已在本会话上下文中可用：
     * 已在前置预设（[outlines] 且大纲前缀化开启）、已追加到历史尾部（[tailOutlines]）、
     * 或已被「适配性筛选」注入过（[autoOutlineIds]）都算「已有」，无需重复提交完整内容。
     */
    fun outlineInjected(id: Long, outlinePrefixOn: Boolean): Boolean =
        id in autoOutlineIds || id in tailOutlines || (outlinePrefixOn && outlines.any { it.id == id })

    /** 把本轮新注入的大纲条目 id 记回集合（只增不减，重复 / 重复项均幂等） */
    fun markOutlinesInjected(ids: List<Long>): SessionPrefix =
        copy(autoOutlineIds = autoOutlineIds + ids.filterNot { it in autoOutlineIds }.distinct())

    /** 拼接前置「参考资料」文本；[includeChapters] / [includeOutlines] 对应该前缀化开关 */
    fun renderReference(includeChapters: Boolean, includeOutlines: Boolean): String =
        renderEntries(
            books = if (includeChapters) books else emptyList(),
            outlines = if (includeOutlines) outlines else emptyList(),
            chapters = if (includeChapters) chapters else emptyList(),
            volumeSummaries = if (includeChapters) volumeSummaries else emptyList()
        )

    /**
     * 按条拆分已冻结的大纲：分类标题规则与 [renderEntries] 一致。
     * 供请求逐条注入（排在历史正文之后），新追加大纲时只影响其后内容，
     * 不会像整块参考资料那样把历史正文的缓存一并打断。
     */
    fun renderOutlineBlocks(entries: List<PrefixEntry>): List<String> {
        val blocks = mutableListOf<String>()
        var prevCategory: String? = null
        entries.forEach { entry ->
            val sb = StringBuilder()
            if (entry.category != prevCategory) {
                sb.append("【").append(outlineCategoryLabel(entry.category)).append("】\n")
                prevCategory = entry.category
            }
            sb.append(entry.text)
            blocks += sb.toString().trimEnd('\n')
        }
        return blocks
    }

    /**
     * 按「书籍 → 大纲 → 整卷梗概 → 章节」顺序拼接条目文本（大纲按相邻分类去重输出分类标题）。
     * 既用于前置的参考资料预设，也用于「本轮新勾选内容」追加到历史对话尾端。
     */
    fun renderEntries(
        books: List<PrefixEntry>,
        outlines: List<PrefixEntry>,
        chapters: List<PrefixEntry>,
        volumeSummaries: List<PrefixEntry> = emptyList()
    ): String {
        val sb = StringBuilder()
        books.forEach { sb.append(it.text) }
        var prevCategory: String? = null
        outlines.forEach { entry ->
            if (entry.category != prevCategory) {
                sb.append("【").append(outlineCategoryLabel(entry.category)).append("】\n")
            }
            sb.append(entry.text)
            prevCategory = entry.category
        }
        volumeSummaries.forEach { sb.append(it.text) }
        chapters.forEach { sb.append(it.text) }
        return sb.toString().trimEnd('\n')
    }

    companion object {
        /** 解析 [ChatSession.prefix]；空值或损坏时回落到空前缀 */
        fun decode(raw: String): SessionPrefix {
            if (raw.isBlank()) return SessionPrefix()
            return runCatching { prefixJson.decodeFromString(serializer(), raw) }
                .getOrDefault(SessionPrefix())
        }
    }
}

private val prefixJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}
