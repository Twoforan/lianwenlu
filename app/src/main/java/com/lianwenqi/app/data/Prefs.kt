package com.lianwenqi.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lianwenqi.app.ai.PersonaPurpose
import com.lianwenqi.app.data.entity.ContextSnapshot
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.decodeContextSnapshot
import com.lianwenqi.app.data.entity.defaultOutlineKeys
import com.lianwenqi.app.util.FormatSettings
import com.lianwenqi.app.util.IMPORTED_FONT_PREFIX
import com.lianwenqi.app.util.IMPORTED_IMAGE_PREFIX
import com.lianwenqi.app.util.ReaderBackgroundType
import com.lianwenqi.app.util.PageTurnSpeed
import com.lianwenqi.app.util.ReaderTapGrid
import com.lianwenqi.app.util.CurlStyle
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.ReadingBackground
import com.lianwenqi.app.util.StyleSettings
import com.lianwenqi.app.util.TextTool
import com.lianwenqi.app.util.importedName
import com.lianwenqi.app.util.importedPath
import com.lianwenqi.app.util.importedSpec
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** 向量化工具的取值：关闭 / 厂商 Embedding API / 本地 GGUF 工具，三者互斥只能选一个 */
object MemoryToolMode {
    const val OFF = "off"
    const val API = "api"
    const val LOCAL = "local"
}

/** 记忆检索的范围偏好：给不同位置的章节加权，决定「优先从哪一段书里找参考资料」 */
object MemorySearchScope {
    /** 随机匹配：不看章节位置，纯按相关度匹配（默认） */
    const val RANDOM = "random"

    /** 最新章节优先：越靠后的章节越容易被选中 */
    const val NEWEST = "newest"

    /** 最早章节优先：越靠前的章节越容易被选中 */
    const val OLDEST = "oldest"
}

/** 记忆检索区块数（注入参考资料的段数）的取值下限与上限 */
const val MEMORY_BLOCK_QUOTA_MIN = 5
const val MEMORY_BLOCK_QUOTA_MAX = 20

/** 生成梗概 / 生成正文 字数区间的默认上限（用户可直接输入更大的值） */
const val GEN_SUMMARY_WORDS_MAX = 500
const val GEN_CONTENT_WORDS_MAX = 6000

/** 正文尾部衔接：按自然段读取上一章末尾，仅用于当轮请求。 */
const val GEN_CONTENT_TAIL_PARAGRAPHS_DEFAULT = 2
const val GEN_CONTENT_TAIL_PARAGRAPHS_MIN = 1
const val GEN_CONTENT_TAIL_PARAGRAPHS_MAX = 20

/** 用户自定义字数的硬上限：只用于防止误输入天文数字，不限制正常写作长度 */
const val GEN_WORDS_HARD_MAX = 99_999

/** 全局偏好设置：夜间模式、排序、排版、样式等 */
/** 阅读器上次停下的位置；[fraction] 为章内比例 0..1 */
data class ReaderProgress(val chapterId: Long, val fraction: Float)

enum class LayoutMode(val label: String) {
    AUTO("自动适配"), PHONE("强制手机布局"), TABLET("强制平板布局")
}

class Prefs(private val context: Context) {
    private val groupFilters = mutableMapOf<GroupFilterPage, GroupFilterPreference>()

    /** 应用内按页面共享最近选择及待写入状态，scope 必须为应用级，不能随页面销毁。 */
    @Synchronized
    internal fun groupFilter(page: GroupFilterPage, scope: CoroutineScope): GroupFilterPreference =
        groupFilters.getOrPut(page) { GroupFilterPreference(context.dataStore, page.key, scope) }

    private object K {
        val layoutMode = stringPreferencesKey("window_layout_mode")
        val nightMode = booleanPreferencesKey("night_mode")
        val shelfTransparency = intPreferencesKey("shelf_glass_transparency")
        val navigationTransparency = intPreferencesKey("navigation_glass_transparency")
        val settingsBgImage = stringPreferencesKey("settings_bg_image")
        val shelfBorder = booleanPreferencesKey("shelf_border")
        val uiBorder = booleanPreferencesKey("ui_border")
        val frostedGlass = booleanPreferencesKey("frosted_glass")
        val themeAccentId = stringPreferencesKey("theme_accent_id")
        // 内置说明书的导入状态：上次导入时的 App 版本号 + 说明书书籍 id + 说明书内容签名
        val manualVersion = intPreferencesKey("manual_version")
        val manualBookId = longPreferencesKey("manual_book_id")
        val manualSignature = stringPreferencesKey("manual_signature")
        val sortMode = stringPreferencesKey("sort_mode")
        val sortAsc = booleanPreferencesKey("sort_asc")
        val listMode = booleanPreferencesKey("list_mode")
        val shelfPreviewMode = booleanPreferencesKey("shelf_preview_mode")
        val keepScreenOn = booleanPreferencesKey("keep_screen_on")
        // 后台运行：开启后由前台服务提升进程优先级，避免切出应用时生成请求被系统回收
        val backgroundRunning = booleanPreferencesKey("background_running")

        // 书架背景图：空表示使用默认背景；非空为应用私有目录中的图片绝对路径
        val shelfBgImage = stringPreferencesKey("shelf_bg_image")
        // AI 聊天背景图：独立于书架背景，仅用于 AI 聊天界面
        val aiChatBgImage = stringPreferencesKey("ai_chat_bg_image")
        // Agent 会话背景图：仅用于 Agent / 自动化模式的会话区域
        val agentBgImage = stringPreferencesKey("agent_bg_image")

        val lineSpacing = floatPreferencesKey("fmt_line_spacing")
        val indent = intPreferencesKey("fmt_indent")
        val blankLines = intPreferencesKey("fmt_blank_lines")
        val quickLocate = booleanPreferencesKey("fmt_quick_locate")
        val autoPair = booleanPreferencesKey("fmt_auto_pair")
        val colonQuote = booleanPreferencesKey("fmt_colon_quote")
        val textBaseline = booleanPreferencesKey("fmt_text_baseline")
        val padH = intPreferencesKey("fmt_pad_h")
        val padBottom = intPreferencesKey("fmt_pad_bottom")

        val fontSize = floatPreferencesKey("style_font_size")
        val fontLabel = stringPreferencesKey("style_font_label")
        val bold = booleanPreferencesKey("style_bold")
        val italic = booleanPreferencesKey("style_italic")
        val center = booleanPreferencesKey("style_center")
        val textColor = intPreferencesKey("style_text_color")
        val bgColor = intPreferencesKey("style_bg_color")
        val bgType = stringPreferencesKey("style_bg_type")
        val bgImage = stringPreferencesKey("style_bg_image")

        val activeModelId = longPreferencesKey("active_model_id")
        val pinnedQuickPromptId = longPreferencesKey("pinned_quick_prompt_id")
        val lastBookId = longPreferencesKey("last_book_id")
        val lastChapterId = longPreferencesKey("last_chapter_id")

        // 书籍详情页「上次打开章节」：只由章节编辑页写入，与阅读进度相互独立
        val detailLastBookId = longPreferencesKey("detail_last_book_id")
        val detailLastChapterId = longPreferencesKey("detail_last_chapter_id")

        // 文风档案详情：分析结果是否收起（跨会话保持）
        val styleAnalysisCollapsed = booleanPreferencesKey("style_analysis_collapsed")

        val readerPageMode = intPreferencesKey("reader_page_mode")
        val readerImmersive = booleanPreferencesKey("reader_immersive")
        val readerHideMenuBar = booleanPreferencesKey("reader_hide_menu_bar")
        val readerNoteStyle = stringPreferencesKey("reader_note_style")
        val readerNoteColor = intPreferencesKey("reader_note_color")

        // 首轮全选设置：章节梗概 / 章节正文 / 大纲，仅把对应内容写进首轮前缀，后续轮次复用不再改写
        val aiOutlineFirstRound = booleanPreferencesKey("ai_outline_first_round")
        val aiChapterSummaryFirstRound = booleanPreferencesKey("ai_chapter_summary_first_round")
        val aiChapterContentFirstRound = booleanPreferencesKey("ai_chapter_content_first_round")

        // AI 工具页：写入大纲工具是否启用（默认启用）
        val aiToolOutlineEnabled = booleanPreferencesKey("ai_tool_outline_enabled")

        // AI 工具页：章节梗概导入工具是否启用（默认启用）
        val aiToolChapterEnabled = booleanPreferencesKey("ai_tool_chapter_enabled")

        // AI 聊天页勾选的 AI 工具 id 集合（可多选，跨会话保持）
        val aiChatTools = stringSetPreferencesKey("ai_chat_tools")

        // AI 聊天页运行模式：NORMAL（普通聊天）/ AGENT（AI 全权接管）；只影响页面展示，不改会话数据
        val aiChatMode = stringPreferencesKey("ai_chat_mode")

        // F6：Agent 写入权限策略；默认每次操作都询问
        val agentWritePolicy = stringPreferencesKey("agent_write_policy")

        // Agent 模式上次打开的会话 id（0 表示无）；退出重进后恢复该会话
        val agentLastSessionId = longPreferencesKey("agent_last_session_id")
        // Agent 联网搜索开关：后台任务恢复后继续读取最新偏好
        val agentWebSearchEnabled = booleanPreferencesKey("agent_web_search_enabled")

        // Agent 任务模型（规划 / 执行使用）；0 表示跟随会话或全局模型
        val agentTaskModelId = longPreferencesKey("agent_task_model_id")

        // Agent 正文生成模型；0 表示跟随任务模型
        val agentContentModelId = longPreferencesKey("agent_content_model_id")

        // 前缀词管理：上下文前缀化 / 大纲前缀化（均默认开启）
        val prefixContextEnabled = booleanPreferencesKey("prefix_context_enabled")
        val prefixOutlineEnabled = booleanPreferencesKey("prefix_outline_enabled")

        // 前缀词管理：自定义前缀（纯文本）
        val prefixCustomText = stringPreferencesKey("prefix_custom_text")

        // 「适配性筛选」：开启后首轮只全选「常驻化」分类下的大纲，非常驻大纲按本章梗概动态匹配注入（默认关闭）
        val prefixAdaptiveFilter = booleanPreferencesKey("prefix_adaptive_filter_enabled")

        // 生成工具：生成梗概 / 生成正文的配置
        val genSummaryMinWords = intPreferencesKey("gen_summary_min_words")
        val genSummaryMaxWords = intPreferencesKey("gen_summary_max_words")
        val genSummaryLimitScope = booleanPreferencesKey("gen_summary_limit_scope")
        val genContentMinWords = intPreferencesKey("gen_content_min_words")
        val genContentMaxWords = intPreferencesKey("gen_content_max_words")
        val genContentWithSummary = booleanPreferencesKey("gen_content_with_summary")
        val genContentTailEnabled = booleanPreferencesKey("gen_content_tail_enabled")
        val genContentTailParagraphs = intPreferencesKey("gen_content_tail_paragraphs")

        // 「文风样式」勾选框（默认关闭）：勾选后生成梗概自动给句子打标，生成正文时抽样注入
        val genStyleEnabled = booleanPreferencesKey("gen_style_enabled")
        // 梗概标签标注模型：0 跟随当前写作模型，只影响正文前的独立打标请求。
        val summaryTaggingModelId = longPreferencesKey("summary_tagging_model_id")

        // 「思考过程强制使用英文」：开启后模型思考/reasoning 使用英文，正文输出仍为中文（默认关闭）
        val genForceEnglishThinking = booleanPreferencesKey("gen_force_english_thinking")
        val filterAiMarkdown = booleanPreferencesKey("filter_ai_markdown")
        val autoWriteGeneratedContent = booleanPreferencesKey("auto_write_generated_content")
        val autoOverwriteChapterContent = booleanPreferencesKey("auto_overwrite_chapter_content")

        // 生成请求方式：默认流式；猫爪菜单可切换为一次性非流式接收
        val generationNonStreaming = booleanPreferencesKey("generation_non_streaming")
        // 抗截断：检测到输出达到上限时自动以有限次数续写
        val generationAntiTruncation = booleanPreferencesKey("generation_anti_truncation")

        // 「历史对话前缀」：历史梗概 / 历史正文 / 每轮消息（AI 回复、用户回复），均默认关闭
        val prefixHistorySummary = booleanPreferencesKey("prefix_history_summary")
        val prefixHistoryContent = booleanPreferencesKey("prefix_history_content")
        val prefixHistoryMessage = booleanPreferencesKey("prefix_history_message")
        val prefixHistoryAi = booleanPreferencesKey("prefix_history_ai")
        val prefixHistoryUser = booleanPreferencesKey("prefix_history_user")

        // 编辑器「本章标签」区的展开状态（默认收起，记住上次选择）
        val summaryTagsExpanded = booleanPreferencesKey("summary_tags_expanded")

        // AI 对话分组中「用户手动展开」的分组 key 集合（默认全部收起，下次进入沿用上次的展开状态）
        val chatExpandedGroups = stringSetPreferencesKey("chat_expanded_groups")
        // 模型与供应商页中「用户手动展开」的供应商 id 集合（默认全部收起），用逗号拼接存字符串
        val providerExpandedIds = stringPreferencesKey("provider_expanded_ids_csv")
        // 长期记忆（书本向量化）：向量化工具（互斥）、默认开启、自动续跑、默认勾选检索
        val memoryToolMode = stringPreferencesKey("memory_tool_mode")
        val memoryEmbeddingBaseUrl = stringPreferencesKey("memory_embedding_base_url")
        val memoryEmbeddingApiKey = stringPreferencesKey("memory_embedding_api_key")
        val memoryEmbeddingModel = stringPreferencesKey("memory_embedding_model")
        val memoryAutoVectorize = booleanPreferencesKey("memory_auto_vectorize")
        val memoryRetrievalEnabled = booleanPreferencesKey("memory_retrieval_enabled")
        val memoryScopeLimitEnabled = booleanPreferencesKey("memory_scope_limit_enabled")
        val memoryScopeAskOncePerSession =
            booleanPreferencesKey("memory_scope_ask_once_per_session")
        val memoryBlockQuota = intPreferencesKey("memory_block_quota")
        val memorySearchScope = stringPreferencesKey("memory_search_scope")

        // 阅读器独立的样式与排版：与编辑页各存一套，互不影响
        val rFontSize = floatPreferencesKey("reader_style_font_size")
        val rFontLabel = stringPreferencesKey("reader_style_font_label")
        val rBold = booleanPreferencesKey("reader_style_bold")
        val rItalic = booleanPreferencesKey("reader_style_italic")
        val rCenter = booleanPreferencesKey("reader_style_center")
        val rThin = booleanPreferencesKey("reader_style_thin")
        val rTextColor = intPreferencesKey("reader_style_text_color")
        val rBgColor = intPreferencesKey("reader_style_bg_color")

        val rLineSpacing = floatPreferencesKey("reader_fmt_line_spacing")
        val rPadH = intPreferencesKey("reader_fmt_pad_h")
        val rPadBottom = intPreferencesKey("reader_fmt_pad_bottom")
        val rPadV = intPreferencesKey("reader_fmt_pad_v")
        // 阅读页四边边距（左右 / 上下可分别设置），旧值 rPadH / rPadV 仅用于迁移
        val rPadStart = intPreferencesKey("reader_fmt_pad_start")
        val rPadEnd = intPreferencesKey("reader_fmt_pad_end")
        val rPadTop = intPreferencesKey("reader_fmt_pad_top")
        val rPadBottomEdge = intPreferencesKey("reader_fmt_pad_bottom_edge")
        val rIndent = intPreferencesKey("reader_fmt_indent")
        val rBlankLines = intPreferencesKey("reader_fmt_blank_lines")

        // 阅读行为：翻页动画（旧版 reader_page_mode 仅用于迁移）、音量键、背景类型与图片
        val rTurnSpeed = stringPreferencesKey("reader_page_turn_speed")
        val rTapGrid = stringPreferencesKey("reader_tap_grid")
        val rCurlStyle = stringPreferencesKey("reader_curl_style")
        val rPaperInk = intPreferencesKey("reader_paper_ink_percent")
        val rSpreads = booleanPreferencesKey("reader_two_page_spreads")
        val rPageStyle = stringPreferencesKey("reader_page_style")
        val rVolumeKeys = booleanPreferencesKey("reader_volume_keys")
        val rBgType = stringPreferencesKey("reader_bg_type")
        val rBgImage = stringPreferencesKey("reader_bg_image")

        // 分卷压缩全局默认配置（JSON；损坏时由 VolumeCompressionConfig 回落到默认值）
        val compressionConfig = stringPreferencesKey("compression_config")

        // 用户导入的字体 / 背景图，元素格式 "显示名|绝对路径"
        val rImportedFonts = stringSetPreferencesKey("reader_imported_fonts")
        val rImportedImages = stringSetPreferencesKey("reader_imported_images")
    }

    /** 单次请求读取一个完整快照，避免总开关与范围来自不同次 DataStore 发射。 */
    val personaPreferences: Flow<PersonaPreferences> = context.dataStore.data.map(PersonaPreferenceStorage::read)

    /** 幂等初始化；只记录旧用户复核，不发请求、不重编译、不改变模型绑定。 */
    suspend fun initializePersonaPreferences(existingUser: Boolean) = writePrefs {
        PersonaPreferenceStorage.initialize(it, existingUser)
    }

    suspend fun setPersonaAnalysisModels(scene: Long, work: Long) = writePrefs {
        require(scene > 0 && work > 0)
        it[PersonaPreferenceStorage.sceneModelId] = scene
        it[PersonaPreferenceStorage.workModelId] = work
    }

    suspend fun setPersonaEnabled(value: Boolean) = writePrefs {
        it[PersonaPreferenceStorage.enabled] = value
    }

    suspend fun setPersonaScope(purpose: PersonaPurpose, value: Boolean) {
        val key = requireNotNull(PersonaPreferenceStorage.scopeKey(purpose)) { "内部任务不能启用创作人格" }
        writePrefs { it[key] = value }
    }

    suspend fun setPersonaCompileTargetChars(value: Int?) = writePrefs {
        require(value == null || value in 1..PersonaPreferences.MAX_COMPILE_TARGET_CHARS) { "请输入有效的人格目标长度" }
        // 0 是持久化的“无目标”；缺少键仍表示首次安装的默认长度。
        it[PersonaPreferenceStorage.compileTargetChars] = value ?: 0
    }

    suspend fun acknowledgePersonaReview() = writePrefs {
        it[PersonaPreferenceStorage.reviewRequired] = false
    }

    /** 分卷压缩全局默认配置；只在「保存为默认配置」或设置页修改时写入 */
    val compressionConfig: Flow<VolumeCompressionConfig> = context.dataStore.data.map {
        VolumeCompressionConfig.decode(it[K.compressionConfig] ?: "")
    }

    val layoutMode = context.dataStore.data.map { prefs ->
        LayoutMode.entries.firstOrNull { it.name == prefs[K.layoutMode] } ?: LayoutMode.AUTO
    }
    val nightMode: Flow<Boolean> = context.dataStore.data.map { it[K.nightMode] ?: false }
    val shelfTransparency = context.dataStore.data.map { (it[K.shelfTransparency] ?: 50).coerceIn(0, 100) }
    val navigationTransparency = context.dataStore.data.map { (it[K.navigationTransparency] ?: 50).coerceIn(0, 100) }
    val settingsBackgroundImage = context.dataStore.data.map { it[K.settingsBgImage]?.takeIf(String::isNotBlank) }
    val shelfBorder = context.dataStore.data.map { it[K.shelfBorder] ?: true }
    val uiBorder = context.dataStore.data.map { it[K.uiBorder] ?: true }
    val frostedGlass: Flow<Boolean> = context.dataStore.data.map { it[K.frostedGlass] ?: false }
    val themeAccentId: Flow<String?> = context.dataStore.data.map { it[K.themeAccentId] }

    /** 内置说明书上次导入时的 App 版本号（0 表示从未导入） */
    val manualVersion: Flow<Int> = context.dataStore.data.map { it[K.manualVersion] ?: 0 }

    /** 内置说明书在书架上的书籍 id（0 表示尚未记录） */
    val manualBookId: Flow<Long> = context.dataStore.data.map { it[K.manualBookId] ?: 0L }

    /**
     * 内置说明书上次导入时的内容签名（空表示尚未记录）。
     * 版本号不变但说明书内容有更新时（例如同版本内补充说明），靠它触发整章刷新。
     */
    val manualSignature: Flow<String> = context.dataStore.data.map { it[K.manualSignature] ?: "" }
    val sortMode: Flow<String> = context.dataStore.data.map { it[K.sortMode] ?: "TIME" }
    val sortAsc: Flow<Boolean> = context.dataStore.data.map { it[K.sortAsc] ?: false }
    val listMode: Flow<Boolean> = context.dataStore.data.map { it[K.listMode] ?: true }
    /** 书架默认使用编辑模式；切换后记住阅读入口偏好。 */
    val shelfPreviewMode: Flow<Boolean> = context.dataStore.data.map { it[K.shelfPreviewMode] ?: false }
    val keepScreenOn: Flow<Boolean> = context.dataStore.data.map { it[K.keepScreenOn] ?: false }
    /** 用户对常驻后台写作会话的选择；电池、通知授权及通知渠道由控制器实时核验。 */
    val backgroundRunning: Flow<Boolean> = context.dataStore.data.map { it[K.backgroundRunning] ?: false }

    /** 书架背景图路径；null 表示使用默认背景 */
    val shelfBackgroundImage: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[K.shelfBgImage]?.takeIf { it.isNotBlank() }
    }
    /** AI 聊天背景图路径；null 表示使用默认背景 */
    val aiChatBackgroundImage: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[K.aiChatBgImage]?.takeIf { it.isNotBlank() }
    }
    /** Agent 会话背景图路径；null 表示使用默认背景 */
    val agentBackgroundImage: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[K.agentBgImage]?.takeIf { it.isNotBlank() }
    }
    val activeModelId: Flow<Long> = context.dataStore.data.map { it[K.activeModelId] ?: 0L }
    val pinnedQuickPromptId: Flow<Long?> = context.dataStore.data.map { it[K.pinnedQuickPromptId] }
    val lastBookId: Flow<Long> = context.dataStore.data.map { it[K.lastBookId] ?: 0L }
    val lastChapterId: Flow<Long> = context.dataStore.data.map { it[K.lastChapterId] ?: 0L }

    /** 详情页「上次打开章节」；按书籍隔离，老版本单值仅作为迁移回退 */
    fun detailLastChapterId(bookId: Long): Flow<Long?> {
        val bookKey = longPreferencesKey("detail_last_chapter_$bookId")
        return context.dataStore.data.map { prefs ->
            val chapterId = prefs[bookKey]
                ?: if ((prefs[K.detailLastBookId] ?: 0L) == bookId) prefs[K.detailLastChapterId] else null
            chapterId?.takeIf { it > 0L }
        }
    }

    /** Agent 会话中整段消息折叠覆盖状态；按会话隔离 */
    fun agentAllMessagesCollapsed(sessionId: Long): Flow<Boolean> {
        val key = booleanPreferencesKey("agent_all_messages_collapsed_$sessionId")
        return context.dataStore.data.map { it[key] ?: false }
    }

    /** 全部收起状态下临时展开的消息；不改写各消息自己的折叠偏好。 */
    fun agentMessagesExpandedDuringAllCollapse(sessionId: Long): Flow<Set<Long>> {
        val key = stringSetPreferencesKey("agent_all_collapse_expanded_messages_$sessionId")
        return context.dataStore.data.map { prefs ->
            prefs[key].orEmpty().mapNotNullTo(mutableSetOf()) { it.toLongOrNull()?.takeIf { id -> id > 0L } }
        }
    }

    suspend fun setAgentAllMessagesCollapsed(sessionId: Long, collapsed: Boolean) {
        if (sessionId <= 0L) return
        val allCollapsedKey = booleanPreferencesKey("agent_all_messages_collapsed_$sessionId")
        val expandedKey = stringSetPreferencesKey("agent_all_collapse_expanded_messages_$sessionId")
        writePrefs {
            it[allCollapsedKey] = collapsed
            it.remove(expandedKey)
        }
    }

    suspend fun toggleAgentMessageExpandedDuringAllCollapse(sessionId: Long, messageId: Long) {
        if (sessionId <= 0L || messageId <= 0L) return
        val key = stringSetPreferencesKey("agent_all_collapse_expanded_messages_$sessionId")
        val id = messageId.toString()
        writePrefs { prefs ->
            val current = prefs[key].orEmpty()
            val next = if (id in current) current - id else current + id
            if (next.isEmpty()) prefs.remove(key) else prefs[key] = next
        }
    }

    /** Agent 会话中已收起的消息，按会话 id 隔离并持久化 */
    fun agentCollapsedMessageIds(sessionId: Long): Flow<Set<Long>> {
        val key = stringSetPreferencesKey("agent_collapsed_messages_$sessionId")
        return context.dataStore.data.map { prefs ->
            prefs[key].orEmpty().mapNotNullTo(mutableSetOf()) { it.toLongOrNull()?.takeIf { id -> id > 0L } }
        }
    }

    suspend fun setAgentMessagesCollapsed(sessionId: Long, messageIds: Collection<Long>, collapsed: Boolean) {
        if (sessionId <= 0L || messageIds.isEmpty()) return
        val key = stringSetPreferencesKey("agent_collapsed_messages_$sessionId")
        val ids = messageIds.mapNotNull { it.takeIf { id -> id > 0L }?.toString() }.toSet()
        if (ids.isEmpty()) return
        writePrefs { prefs ->
            val current = prefs[key].orEmpty()
            val next = if (collapsed) current + ids else current - ids
            if (next.isEmpty()) prefs.remove(key) else prefs[key] = next
        }
    }

    suspend fun toggleAgentMessageCollapsed(sessionId: Long, messageId: Long) {
        if (sessionId <= 0L || messageId <= 0L) return
        val key = stringSetPreferencesKey("agent_collapsed_messages_$sessionId")
        val id = messageId.toString()
        writePrefs { prefs ->
            val current = prefs[key].orEmpty()
            val next = if (id in current) current - id else current + id
            if (next.isEmpty()) prefs.remove(key) else prefs[key] = next
        }
    }

    /** 记录详情页默认展开用的「上次打开章节」；仅章节编辑页调用 */
    suspend fun markDetailOpened(bookId: Long, chapterId: Long) = writePrefs {
        it[longPreferencesKey("detail_last_chapter_$bookId")] = chapterId
        // 保留旧字段，兼容此前版本及仍在使用旧单值的其它页面。
        it[K.detailLastBookId] = bookId
        it[K.detailLastChapterId] = chapterId
    }

    /** 文风档案详情：分析结果是否收起（默认展开） */
    val styleAnalysisCollapsed: Flow<Boolean> =
        context.dataStore.data.map { it[K.styleAnalysisCollapsed] ?: false }

    /** 全屏阅读时隐藏导航栏，状态栏随阅读菜单显示。 */
    val readerImmersive: Flow<Boolean> = context.dataStore.data.map { it[K.readerImmersive] ?: true }

    /** 进入阅读时默认隐藏菜单栏；与全屏阅读互相独立 */
    val readerHideMenuBar: Flow<Boolean> = context.dataStore.data.map { it[K.readerHideMenuBar] ?: false }

    internal val readerNoteStyle = context.dataStore.data.map {
        (it[K.readerNoteStyle] ?: "background") to (it[K.readerNoteColor] ?: 0xFF63C37D.toInt())
    }

    internal suspend fun setReaderNoteStyle(style: String, color: Int) = writePrefs {
        it[K.readerNoteStyle] = style
        it[K.readerNoteColor] = color
    }

    /** 首轮全选大纲：仅首轮把大纲写进前缀（默认关闭） */
    val aiOutlineFirstRound: Flow<Boolean> = context.dataStore.data.map { it[K.aiOutlineFirstRound] ?: false }

    /** 首轮全选章节梗概：新建会话时默认勾选除所在章外全部章节的梗概（默认开启） */
    val aiChapterSummaryFirstRound: Flow<Boolean> =
        context.dataStore.data.map { it[K.aiChapterSummaryFirstRound] ?: true }

    /** 首轮全选章节正文：新建会话时默认勾选除所在章外全部章节的正文（默认关闭） */
    val aiChapterContentFirstRound: Flow<Boolean> =
        context.dataStore.data.map { it[K.aiChapterContentFirstRound] ?: false }

    /** 「写入大纲工具」是否启用（默认启用；关闭后不出现在聊天页工具多选里） */
    val aiToolOutlineEnabled: Flow<Boolean> = context.dataStore.data.map { it[K.aiToolOutlineEnabled] ?: true }

    /** 「章节梗概导入工具」是否启用（默认启用；关闭后不出现在聊天页工具多选里） */
    val aiToolChapterEnabled: Flow<Boolean> = context.dataStore.data.map { it[K.aiToolChapterEnabled] ?: true }

    /** AI 聊天页勾选的 AI 工具 id 集合 */
    val aiChatTools: Flow<Set<String>> = context.dataStore.data.map { it[K.aiChatTools] ?: emptySet() }

    /** AI 聊天页运行模式：NORMAL / AGENT；只影响展示，不修改任何会话数据 */
    val aiChatMode: Flow<String> = context.dataStore.data.map { it[K.aiChatMode] ?: "NORMAL" }

    /** F6：Agent 写入权限策略；默认 ASK_EVERY_TIME */
    val agentWritePolicy: Flow<String> = context.dataStore.data.map {
        it[K.agentWritePolicy] ?: "ASK_EVERY_TIME"
    }

    /** Agent 模式上次打开的会话 id（0 表示无） */
    val agentLastSessionId: Flow<Long> = context.dataStore.data.map { it[K.agentLastSessionId] ?: 0L }

    /** Agent 模式联网搜索开关，默认关闭 */
    val agentWebSearchEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[K.agentWebSearchEnabled] ?: false
    }

    /** Agent 任务模型；0 表示跟随会话或全局模型 */
    val agentTaskModelId: Flow<Long> = context.dataStore.data.map {
        it[K.agentTaskModelId] ?: 0L
    }

    /** Agent 正文生成模型；0 表示跟随任务模型 */
    val agentContentModelId: Flow<Long> = context.dataStore.data.map {
        it[K.agentContentModelId] ?: 0L
    }

    /** 「上下文前缀化」：勾选的书籍 / 章节写进会话前缀后只增不减（默认开启） */
    val prefixContextEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[K.prefixContextEnabled] ?: true }

    /** 「大纲前缀化」：勾选的大纲写进会话前缀后只增不减（默认开启） */
    val prefixOutlineEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[K.prefixOutlineEnabled] ?: true }

    /** 「自定义前缀」：纯文本，新建会话前缀时取一次并冻结在该会话中 */
    val prefixCustomText: Flow<String> = context.dataStore.data.map { it[K.prefixCustomText] ?: "" }

    /** 「适配性筛选」：开启后首轮只全选「常驻化」分类下的大纲，非常驻大纲按本章梗概动态匹配注入（默认关闭） */
    val prefixAdaptiveFilterEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[K.prefixAdaptiveFilter] ?: false }

    /** 「生成梗概」的字数区间（默认 0..500，可自定义；下限 0 表示不约束） */
    val genSummaryWordRange: Flow<IntRange> = context.dataStore.data.map {
        wordsRange(it[K.genSummaryMinWords] ?: 0, it[K.genSummaryMaxWords] ?: GEN_SUMMARY_WORDS_MAX, GEN_WORDS_HARD_MAX)
    }

    /** 「生成梗概」是否限定梗概范围（开启后点击需先选择大纲标签，默认关闭） */
    val genSummaryLimitScope: Flow<Boolean> =
        context.dataStore.data.map { it[K.genSummaryLimitScope] ?: false }

    /** 「生成正文」的字数区间（默认 0..6000，可自定义；下限 0 表示不约束） */
    val genContentWordRange: Flow<IntRange> = context.dataStore.data.map {
        wordsRange(it[K.genContentMinWords] ?: 0, it[K.genContentMaxWords] ?: GEN_CONTENT_WORDS_MAX, GEN_WORDS_HARD_MAX)
    }

    /** 「生成正文」是否同时生成梗概（生成后静默写入本章梗概，默认关闭） */
    val genContentWithSummary: Flow<Boolean> =
        context.dataStore.data.map { it[K.genContentWithSummary] ?: false }

    /** 正文生成时是否读取上一章末尾作当轮衔接参考（默认关闭）。 */
    val genContentTailEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[K.genContentTailEnabled] ?: false }

    /** 上一章末尾自然段数（默认 2，1～20 段）；旧备份中的越界值读取时规整。 */
    val genContentTailParagraphs: Flow<Int> = context.dataStore.data.map {
        (it[K.genContentTailParagraphs] ?: GEN_CONTENT_TAIL_PARAGRAPHS_DEFAULT)
            .coerceIn(GEN_CONTENT_TAIL_PARAGRAPHS_MIN, GEN_CONTENT_TAIL_PARAGRAPHS_MAX)
    }

    /**
     * 「文风样式」勾选框（默认关闭）：勾选后才对梗概句子自动打标、生成正文时抽样注入参考。
     * 未勾选时只生成梗概 / 正文，不调用标签分析模型。
     */
    val genStyleEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[K.genStyleEnabled] ?: false }

    /** 梗概标签标注模型；0 表示跟随发起本次生成的写作模型，单独选择不修改当前模型。 */
    val summaryTaggingModelId: Flow<Long> =
        context.dataStore.data.map { (it[K.summaryTaggingModelId] ?: 0L).coerceAtLeast(0L) }

    /**
     * 「思考过程强制使用英文」（默认关闭）：
     * 开启后所有请求都会追加一条系统要求 —— 模型思考过程使用英文，最终输出正文仍使用中文。
     */
    val genForceEnglishThinking: Flow<Boolean> =
        context.dataStore.data.map { it[K.genForceEnglishThinking] ?: false }
    val filterAiMarkdown: Flow<Boolean> =
        context.dataStore.data.map { it[K.filterAiMarkdown] ?: true }
    val autoWriteGeneratedContent: Flow<Boolean> =
        context.dataStore.data.map { it[K.autoWriteGeneratedContent] ?: false }
    val autoOverwriteChapterContent: Flow<Boolean> =
        context.dataStore.data.map { it[K.autoOverwriteChapterContent] ?: false }

    /** 写入时按同一份偏好快照判定。关闭自动写入后保留覆盖选项，但不执行覆盖。 */
    val generatedContentWriteMode: Flow<GeneratedContentWriteMode> = context.dataStore.data.map {
        GeneratedContentWriteMode.from(
            it[K.autoWriteGeneratedContent] ?: false,
            it[K.autoOverwriteChapterContent] ?: false
        )
    }

    /** 生成请求是否关闭 SSE，开启后等待完整响应再展示。 */
    val generationNonStreaming: Flow<Boolean> =
        context.dataStore.data.map { it[K.generationNonStreaming] ?: false }

    /** 输出达到模型上限时是否自动有限续写，避免长回复被截断。 */
    val generationAntiTruncation: Flow<Boolean> =
        context.dataStore.data.map { it[K.generationAntiTruncation] ?: false }

    /** 「历史对话前缀」：历史梗概（本会话消息涉及章节，排除当前章）是否冻结进前缀（默认关闭） */
    val prefixHistorySummary: Flow<Boolean> =
        context.dataStore.data.map { it[K.prefixHistorySummary] ?: false }

    /** 「历史对话前缀」：历史正文（本会话消息涉及章节，排除当前章）是否冻结进前缀（默认关闭） */
    val prefixHistoryContent: Flow<Boolean> =
        context.dataStore.data.map { it[K.prefixHistoryContent] ?: false }

    /** 「历史对话前缀」：每轮消息总开关（默认关闭） */
    val prefixHistoryMessage: Flow<Boolean> =
        context.dataStore.data.map { it[K.prefixHistoryMessage] ?: false }

    /** 「历史对话前缀」：每轮消息里是否注入 AI 回复（默认关闭） */
    val prefixHistoryAi: Flow<Boolean> =
        context.dataStore.data.map { it[K.prefixHistoryAi] ?: false }

    /** 「历史对话前缀」：每轮消息里是否注入用户回复（默认关闭） */
    val prefixHistoryUser: Flow<Boolean> =
        context.dataStore.data.map { it[K.prefixHistoryUser] ?: false }

    /** 编辑器「本章标签」区的展开状态（默认收起）：可只看梗概不看标签，并记住上次选择。 */
    val summaryTagsExpanded: Flow<Boolean> =
        context.dataStore.data.map { it[K.summaryTagsExpanded] ?: false }

    /**
     * AI 对话分组的展开状态：只记录用户手动展开过的分组 key。
     * 不在集合里的分组一律按「收起成块」显示，下次进入沿用上次点击的结果。
     */
    val chatExpandedGroups: Flow<Set<String>> =
        context.dataStore.data.map { it[K.chatExpandedGroups] ?: emptySet() }

    /** 供应商卡片的展开状态（默认全部收起） */
    val expandedProviderIds: Flow<Set<Long>> = context.dataStore.data.map { prefs ->
        prefs[K.providerExpandedIds].orEmpty()
            .split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .toSet()
    }

    /** 向量化工具（互斥）：api = 厂商 Embedding API；local = 本地 GGUF 工具；off = 关闭 */
    val memoryToolMode: Flow<String> =
        context.dataStore.data.map { it[K.memoryToolMode] ?: MemoryToolMode.API }

    /** 厂商 Embedding API 配置 */
    val memoryEmbeddingBaseUrl: Flow<String> =
        context.dataStore.data.map { it[K.memoryEmbeddingBaseUrl] ?: "" }
    val memoryEmbeddingApiKey: Flow<String> =
        context.dataStore.data.map { it[K.memoryEmbeddingApiKey] ?: "" }
    val memoryEmbeddingModel: Flow<String> =
        context.dataStore.data.map { it[K.memoryEmbeddingModel] ?: "" }

    /** 记忆检索是否限定范围：开启后每次勾选记忆检索都先选择章节范围（默认关闭） */
    val memoryScopeLimitEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[K.memoryScopeLimitEnabled] ?: false }

    /** 限定范围时是否只在本会话第一次勾选记忆检索时询问范围（默认关闭＝每次询问） */
    val memoryScopeAskOncePerSession: Flow<Boolean> =
        context.dataStore.data.map { it[K.memoryScopeAskOncePerSession] ?: false }

    /** 勾选记忆检索时自动续跑向量化（关闭则正文有更新时每次弹窗询问） */
    val memoryAutoVectorize: Flow<Boolean> =
        context.dataStore.data.map { it[K.memoryAutoVectorize] ?: false }

    /** 记忆检索勾选框的持久状态（会话间保持） */
    val memoryRetrievalEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[K.memoryRetrievalEnabled] ?: false }

    /** 记忆检索注入参考资料的区块数（5-20，默认 5） */
    val memoryBlockQuota: Flow<Int> = context.dataStore.data.map {
        val v = it[K.memoryBlockQuota] ?: MEMORY_BLOCK_QUOTA_MIN
        v.coerceIn(MEMORY_BLOCK_QUOTA_MIN, MEMORY_BLOCK_QUOTA_MAX)
    }

    /** 记忆检索的范围偏好（随机匹配 / 最新章节优先 / 最早章节优先） */
    val memorySearchScope: Flow<String> =
        context.dataStore.data.map { it[K.memorySearchScope] ?: MemorySearchScope.RANDOM }

    /**
     * 向量化工具是否已配置可用：
     * - 厂商 Embedding API：baseUrl / apiKey / 向量模型名三者都填齐；
     * - 本地工具：已勾选（能勾选即表示两个本地模型都已下载就绪）；
     * - 关闭：不可用。
     * 只有配置可用时，记忆检索才允许勾选（否则检索必然失败）。
     */
    val memoryVectorizationReady: Flow<Boolean> = context.dataStore.data.map { p ->
        when (p[K.memoryToolMode] ?: MemoryToolMode.API) {
            MemoryToolMode.API -> !p[K.memoryEmbeddingBaseUrl].isNullOrBlank() &&
                !p[K.memoryEmbeddingApiKey].isNullOrBlank() &&
                !p[K.memoryEmbeddingModel].isNullOrBlank()
            MemoryToolMode.LOCAL -> true
            else -> false
        }
    }

    /** 阅读器排版：与编辑页排版互相独立 */
    val readerFormat: Flow<FormatSettings> = context.dataStore.data.map {
        FormatSettings(
            lineSpacing = it[K.rLineSpacing] ?: 1.5f,
            paddingHorizontal = it[K.rPadH] ?: 16,
            paddingBottom = it[K.rPadBottom] ?: 24,
            paddingVertical = it[K.rPadV] ?: 12,
            // 四边边距：首次升级时沿用手上原有的左右 / 上下边距
            readerPadStart = it[K.rPadStart] ?: it[K.rPadH] ?: 16,
            readerPadEnd = it[K.rPadEnd] ?: it[K.rPadH] ?: 16,
            readerPadTop = it[K.rPadTop] ?: it[K.rPadV] ?: 12,
            readerPadBottom = it[K.rPadBottomEdge] ?: it[K.rPadV] ?: 12,
            indent = it[K.rIndent] ?: 2,
            blankLines = it[K.rBlankLines] ?: 0
        )
    }

    /** 阅读器样式：与编辑页样式互相独立 */
    val readerStyle: Flow<StyleSettings> = context.dataStore.data.map {
        val label = it[K.rFontLabel] ?: "默认"
        StyleSettings(
            fontSizeSp = it[K.rFontSize] ?: 17f,
            fontFamily = TextTool.fontFamilyOf(label),
            fontLabel = label,
            bold = it[K.rBold] ?: false,
            italic = it[K.rItalic] ?: false,
            center = it[K.rCenter] ?: false,
            thin = it[K.rThin] ?: false,
            textColor = it[K.rTextColor] ?: 0xFF1A1A1A.toInt(),
            backgroundColor = it[K.rBgColor] ?: 0xFFFFFFFF.toInt()
        )
    }

    /** 阅读器行为设置：翻页动画（含旧版两档设置的迁移）、音量键翻页、背景与导入资源 */
    val readerSettings: Flow<ReaderSettings> = context.dataStore.data.map(::readerSettingsOf)

    private fun readerSettingsOf(it: Preferences): ReaderSettings {
        val legacyPageMode = it[K.readerPageMode] ?: 0
        val pageStyle = it[K.rPageStyle]
            ?: if (legacyPageMode == 1) ReaderPageStyle.SLIDE else ReaderPageStyle.SCROLL
        return ReaderSettings(
            pageStyle = pageStyle,
            twoPageSpreads = it[K.rSpreads] ?: true,
            pageTurnSpeed = PageTurnSpeed.restore(it[K.rTurnSpeed]),
            tapGrid = ReaderTapGrid.restore(it[K.rTapGrid]),
            curlStyle = CurlStyle.restore(it[K.rCurlStyle]),
            paperInkPercent = (it[K.rPaperInk] ?: 20).coerceIn(0, 100),
            volumeKeys = it[K.rVolumeKeys] ?: false,
            backgroundType = it[K.rBgType] ?: ReaderBackgroundType.COLOR,
            backgroundImage = it[K.rBgImage] ?: "",
            importedFonts = it[K.rImportedFonts] ?: emptySet(),
            importedImages = it[K.rImportedImages] ?: emptySet()
        )
    }

    val format: Flow<com.lianwenqi.app.util.FormatSettings> = context.dataStore.data.map(::editorFormatOf)

    private fun editorFormatOf(prefs: Preferences) = FormatSettings(
        lineSpacing = prefs[K.lineSpacing] ?: 1.5f,
        paddingHorizontal = prefs[K.padH] ?: 16,
        paddingBottom = prefs[K.padBottom] ?: 24,
        indent = prefs[K.indent] ?: 2,
        blankLines = prefs[K.blankLines] ?: 0,
        quickLocate = prefs[K.quickLocate] ?: true,
        autoPair = prefs[K.autoPair] ?: true,
        colonFollowQuote = prefs[K.colonQuote] ?: true,
        textBaseline = prefs[K.textBaseline] ?: false
    )

    val editorBackground: Flow<ReadingBackground> = context.dataStore.data.map {
        ReadingBackground(
            type = it[K.bgType] ?: ReaderBackgroundType.COLOR,
            image = it[K.bgImage].orEmpty(),
            importedImages = it[K.rImportedImages].orEmpty()
        )
    }

    suspend fun setEditorBackground(background: ReadingBackground) = writePrefs {
        it[K.bgType] = background.type
        it[K.bgImage] = background.image
    }

    val style: Flow<com.lianwenqi.app.util.StyleSettings> = context.dataStore.data.map {
        val label = it[K.fontLabel] ?: "默认"
        com.lianwenqi.app.util.StyleSettings(
            fontSizeSp = it[K.fontSize] ?: 17f,
            fontFamily = com.lianwenqi.app.util.TextTool.fontFamilyOf(label),
            fontLabel = label,
            bold = it[K.bold] ?: false,
            italic = it[K.italic] ?: false,
            center = it[K.center] ?: false,
            textColor = it[K.textColor] ?: 0xFF1A1A1A.toInt(),
            backgroundColor = it[K.bgColor] ?: 0xFFFFFFFF.toInt()
        )
    }

    suspend fun setCompressionConfig(config: VolumeCompressionConfig) = writePrefs {
        it[K.compressionConfig] = VolumeCompressionConfig.encode(config)
    }

    suspend fun setLayoutMode(mode: LayoutMode) = writePrefs { it[K.layoutMode] = mode.name }
    suspend fun setNightMode(v: Boolean) = writePrefs { it[K.nightMode] = v }
    suspend fun setGlassTransparency(shelf: Boolean, percent: Int) = writePrefs {
        it[if (shelf) K.shelfTransparency else K.navigationTransparency] = percent.coerceIn(0, 100)
    }

    suspend fun setSettingsBackgroundImage(path: String?) = writePrefs {
        if (path.isNullOrBlank()) it.remove(K.settingsBgImage) else it[K.settingsBgImage] = path
    }

    suspend fun setShelfBorder(enabled: Boolean) = writePrefs { it[K.shelfBorder] = enabled }
    suspend fun setUiBorder(enabled: Boolean) = writePrefs { it[K.uiBorder] = enabled }
    suspend fun setFrostedGlass(enabled: Boolean) = writePrefs { it[K.frostedGlass] = enabled }
    suspend fun setThemeAccentId(id: String) = writePrefs { it[K.themeAccentId] = id }
    /** 记录说明书导入/更新结果：书籍 id + 本次导入时的 App 版本号 + 说明书内容签名 */
    suspend fun setManualMeta(bookId: Long, version: Int, signature: String) = writePrefs {
        it[K.manualBookId] = bookId
        it[K.manualVersion] = version
        it[K.manualSignature] = signature
    }
    suspend fun setSortMode(v: String) = writePrefs { it[K.sortMode] = v }
    suspend fun setSortAsc(v: Boolean) = writePrefs { it[K.sortAsc] = v }
    suspend fun setListMode(v: Boolean) = writePrefs { it[K.listMode] = v }
    suspend fun setShelfPreviewMode(v: Boolean) = writePrefs { it[K.shelfPreviewMode] = v }
    suspend fun setKeepScreenOn(v: Boolean) = writePrefs { it[K.keepScreenOn] = v }
    suspend fun setBackgroundRunning(v: Boolean) = writePrefs { it[K.backgroundRunning] = v }

    /** 设置书架背景图路径；传 null 表示恢复默认背景 */
    suspend fun setShelfBackgroundImage(path: String?) = writePrefs { prefs ->
        if (path.isNullOrBlank()) prefs.remove(K.shelfBgImage) else prefs[K.shelfBgImage] = path
    }
    /** 设置 AI 聊天背景图路径；传 null 表示恢复默认背景 */
    suspend fun setAiChatBackgroundImage(path: String?) = writePrefs { prefs ->
        if (path.isNullOrBlank()) prefs.remove(K.aiChatBgImage) else prefs[K.aiChatBgImage] = path
    }
    /** 设置 Agent 会话背景图路径；传 null 表示恢复默认背景 */
    suspend fun setAgentBackgroundImage(path: String?) = writePrefs { prefs ->
        if (path.isNullOrBlank()) prefs.remove(K.agentBgImage) else prefs[K.agentBgImage] = path
    }
    suspend fun setActiveModelId(v: Long) = writePrefs { it[K.activeModelId] = v }

    suspend fun togglePinnedQuickPrompt(id: Long) = writePrefs {
        if (it[K.pinnedQuickPromptId] == id) it.remove(K.pinnedQuickPromptId)
        else it[K.pinnedQuickPromptId] = id
    }

    suspend fun clearPinnedQuickPromptIfMatching(id: Long) = writePrefs {
        if (it[K.pinnedQuickPromptId] == id) it.remove(K.pinnedQuickPromptId)
    }
    suspend fun setReaderImmersive(v: Boolean) = writePrefs { it[K.readerImmersive] = v }
    suspend fun setReaderHideMenuBar(v: Boolean) = writePrefs { it[K.readerHideMenuBar] = v }
    suspend fun setAiOutlineFirstRound(v: Boolean) = writePrefs { it[K.aiOutlineFirstRound] = v }
    suspend fun setAiChapterSummaryFirstRound(v: Boolean) =
        writePrefs { it[K.aiChapterSummaryFirstRound] = v }
    suspend fun setAiChapterContentFirstRound(v: Boolean) =
        writePrefs { it[K.aiChapterContentFirstRound] = v }
    suspend fun setAiToolOutlineEnabled(v: Boolean) = writePrefs { it[K.aiToolOutlineEnabled] = v }
    suspend fun setAiToolChapterEnabled(v: Boolean) = writePrefs { it[K.aiToolChapterEnabled] = v }
    suspend fun setAiChatTools(v: Set<String>) = writePrefs { it[K.aiChatTools] = v }
    suspend fun setAiChatMode(v: String) = writePrefs { it[K.aiChatMode] = v }

    /** F6：修改 Agent 写入权限策略；只影响后续写入提议，不回溯已确认操作 */
    suspend fun setAgentWritePolicy(v: String) = writePrefs { it[K.agentWritePolicy] = v }
    suspend fun setAgentLastSessionId(v: Long) = writePrefs { it[K.agentLastSessionId] = v }
    suspend fun setAgentWebSearchEnabled(v: Boolean) =
        writePrefs { it[K.agentWebSearchEnabled] = v }

    /** 设置 Agent 任务模型；0 表示跟随会话或全局模型 */
    suspend fun setAgentTaskModelId(v: Long) = writePrefs { it[K.agentTaskModelId] = v }

    /** 设置 Agent 正文生成模型；0 表示跟随任务模型 */
    suspend fun setAgentContentModelId(v: Long) = writePrefs { it[K.agentContentModelId] = v }

    suspend fun setPrefixContextEnabled(v: Boolean) = writePrefs { it[K.prefixContextEnabled] = v }
    suspend fun setPrefixOutlineEnabled(v: Boolean) = writePrefs { it[K.prefixOutlineEnabled] = v }
    suspend fun setPrefixCustomText(v: String) = writePrefs { it[K.prefixCustomText] = v }
    suspend fun setPrefixAdaptiveFilterEnabled(v: Boolean) = writePrefs { it[K.prefixAdaptiveFilter] = v }
    suspend fun setGenSummaryWordRange(min: Int, max: Int) = writePrefs {
        val r = wordsRange(min, max, GEN_WORDS_HARD_MAX)
        it[K.genSummaryMinWords] = r.first
        it[K.genSummaryMaxWords] = r.last
    }
    suspend fun setGenSummaryLimitScope(v: Boolean) = writePrefs { it[K.genSummaryLimitScope] = v }
    suspend fun setGenContentWordRange(min: Int, max: Int) = writePrefs {
        val r = wordsRange(min, max, GEN_WORDS_HARD_MAX)
        it[K.genContentMinWords] = r.first
        it[K.genContentMaxWords] = r.last
    }
    suspend fun setGenContentWithSummary(v: Boolean) = writePrefs { it[K.genContentWithSummary] = v }
    suspend fun setGenContentTailEnabled(v: Boolean) = writePrefs { it[K.genContentTailEnabled] = v }
    suspend fun setGenContentTailParagraphs(v: Int) = writePrefs {
        it[K.genContentTailParagraphs] = v.coerceIn(
            GEN_CONTENT_TAIL_PARAGRAPHS_MIN, GEN_CONTENT_TAIL_PARAGRAPHS_MAX
        )
    }

    /** 在同一次写入里调整段数，连续点击不会被尚未刷新的 UI 状态覆盖。 */
    suspend fun adjustGenContentTailParagraphs(delta: Int) = writePrefs {
        val current = (it[K.genContentTailParagraphs] ?: GEN_CONTENT_TAIL_PARAGRAPHS_DEFAULT)
            .coerceIn(GEN_CONTENT_TAIL_PARAGRAPHS_MIN, GEN_CONTENT_TAIL_PARAGRAPHS_MAX)
        it[K.genContentTailParagraphs] = (current.toLong() + delta.toLong())
            .coerceIn(GEN_CONTENT_TAIL_PARAGRAPHS_MIN.toLong(), GEN_CONTENT_TAIL_PARAGRAPHS_MAX.toLong())
            .toInt()
    }
    suspend fun setGenStyleEnabled(v: Boolean) = writePrefs { it[K.genStyleEnabled] = v }
    suspend fun setSummaryTaggingModelId(id: Long) =
        writePrefs { it[K.summaryTaggingModelId] = id.coerceAtLeast(0L) }
    suspend fun setGenForceEnglishThinking(v: Boolean) =
        writePrefs { it[K.genForceEnglishThinking] = v }
    suspend fun setFilterAiMarkdown(v: Boolean) =
        writePrefs { it[K.filterAiMarkdown] = v }
    suspend fun setAutoWriteGeneratedContent(v: Boolean) =
        writePrefs { it[K.autoWriteGeneratedContent] = v }
    suspend fun setAutoOverwriteChapterContent(v: Boolean) =
        writePrefs { it[K.autoOverwriteChapterContent] = v }
    suspend fun setGenerationNonStreaming(v: Boolean) =
        writePrefs { it[K.generationNonStreaming] = v }
    suspend fun setGenerationAntiTruncation(v: Boolean) =
        writePrefs { it[K.generationAntiTruncation] = v }
    suspend fun setPrefixHistorySummary(v: Boolean) = writePrefs { it[K.prefixHistorySummary] = v }
    suspend fun setPrefixHistoryContent(v: Boolean) = writePrefs { it[K.prefixHistoryContent] = v }
    suspend fun setPrefixHistoryMessage(v: Boolean) = writePrefs { it[K.prefixHistoryMessage] = v }
    suspend fun setPrefixHistoryAi(v: Boolean) = writePrefs { it[K.prefixHistoryAi] = v }
    suspend fun setPrefixHistoryUser(v: Boolean) = writePrefs { it[K.prefixHistoryUser] = v }
    suspend fun setSummaryTagsExpanded(v: Boolean) = writePrefs { it[K.summaryTagsExpanded] = v }

    /** 记录某个对话分组被用户展开 / 收起 */
    suspend fun setChatGroupExpanded(key: String, expanded: Boolean) = writePrefs {
        val cur = it[K.chatExpandedGroups] ?: emptySet()
        it[K.chatExpandedGroups] = if (expanded) cur + key else cur - key
    }

    suspend fun setProviderExpanded(id: Long, expanded: Boolean) = writePrefs {
        val cur = it[K.providerExpandedIds].orEmpty()
            .split(',')
            .mapNotNull { s -> s.trim().toLongOrNull() }
            .toMutableSet()
        if (expanded) cur.add(id) else cur.remove(id)
        it[K.providerExpandedIds] = cur.joinToString(",")
    }
    suspend fun setMemoryToolMode(v: String) = writePrefs { it[K.memoryToolMode] = v }
    suspend fun setMemoryEmbeddingBaseUrl(v: String) = writePrefs { it[K.memoryEmbeddingBaseUrl] = v }
    suspend fun setMemoryEmbeddingApiKey(v: String) = writePrefs { it[K.memoryEmbeddingApiKey] = v }
    suspend fun setMemoryEmbeddingModel(v: String) = writePrefs { it[K.memoryEmbeddingModel] = v }

    suspend fun setMemoryScopeLimitEnabled(v: Boolean) = writePrefs {
        it[K.memoryScopeLimitEnabled] = v
        // 关闭限定范围时取消勾选，避免仍按上一次选中的章节范围悄悄检索
        if (!v) it[K.memoryRetrievalEnabled] = false
    }

    suspend fun setMemoryScopeAskOncePerSession(v: Boolean) = writePrefs {
        it[K.memoryScopeAskOncePerSession] = v
    }

    suspend fun setMemoryAutoVectorize(v: Boolean) = writePrefs {
        it[K.memoryAutoVectorize] = v
    }
    suspend fun setMemoryRetrievalEnabled(v: Boolean) = writePrefs { it[K.memoryRetrievalEnabled] = v }
    suspend fun setMemoryBlockQuota(v: Int) = writePrefs {
        it[K.memoryBlockQuota] = v.coerceIn(MEMORY_BLOCK_QUOTA_MIN, MEMORY_BLOCK_QUOTA_MAX)
    }
    suspend fun setMemorySearchScope(v: String) = writePrefs { it[K.memorySearchScope] = v }
    suspend fun setLastOpened(bookId: Long, chapterId: Long) = writePrefs {
        it[K.lastBookId] = bookId
        it[K.lastChapterId] = chapterId
    }

    /** 阅读器上次停下的章节与章内比例（按书保存，供全书预览恢复） */
    fun readerProgress(bookId: Long): Flow<ReaderProgress?> {
        val key = stringPreferencesKey("reader_progress_$bookId")
        return context.dataStore.data.map { p ->
            val raw = p[key] ?: return@map null
            val parts = raw.split('|', limit = 2)
            val chapterId = parts.getOrNull(0)?.toLongOrNull() ?: return@map null
            if (chapterId <= 0L) return@map null
            ReaderProgress(
                chapterId = chapterId,
                fraction = parts.getOrNull(1)?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0f
            )
        }
    }

    suspend fun setReaderProgress(bookId: Long, chapterId: Long, fraction: Float) = writePrefs {
        it[stringPreferencesKey("reader_progress_$bookId")] =
            "$chapterId|${fraction.coerceIn(0f, 1f)}"
    }

    suspend fun updateFormat(block: (com.lianwenqi.app.util.FormatSettings) -> com.lianwenqi.app.util.FormatSettings) {
        writePrefs {
            // 在同一次事务内读取和更新，避免滑杆与辅助按钮的连续操作互相覆盖。
            val next = block(editorFormatOf(it))
            it[K.lineSpacing] = next.lineSpacing
            it[K.padH] = next.paddingHorizontal
            it[K.padBottom] = next.paddingBottom
            it[K.indent] = next.indent
            it[K.blankLines] = next.blankLines
            it[K.quickLocate] = next.quickLocate
            it[K.autoPair] = next.autoPair
            it[K.colonQuote] = next.colonFollowQuote
            it[K.textBaseline] = next.textBaseline
        }
    }

    suspend fun updateStyle(block: (com.lianwenqi.app.util.StyleSettings) -> com.lianwenqi.app.util.StyleSettings) {
        val next = block(style.firstValue())
        writePrefs {
            it[K.fontSize] = next.fontSizeSp
            it[K.fontLabel] = next.fontLabel
            it[K.bold] = next.bold
            it[K.italic] = next.italic
            it[K.center] = next.center
            it[K.textColor] = next.textColor
            it[K.bgColor] = next.backgroundColor
        }
    }

    suspend fun updateReaderFormat(block: (FormatSettings) -> FormatSettings) {
        val next = block(readerFormat.firstValue())
        writePrefs {
            it[K.rLineSpacing] = next.lineSpacing
            it[K.rPadH] = next.paddingHorizontal
            it[K.rPadBottom] = next.paddingBottom
            it[K.rPadV] = next.paddingVertical
            it[K.rPadStart] = next.readerPadStart
            it[K.rPadEnd] = next.readerPadEnd
            it[K.rPadTop] = next.readerPadTop
            it[K.rPadBottomEdge] = next.readerPadBottom
            it[K.rIndent] = next.indent
            it[K.rBlankLines] = next.blankLines
        }
    }

    suspend fun updateReaderStyle(block: (StyleSettings) -> StyleSettings) {
        val next = block(readerStyle.firstValue())
        writePrefs {
            it[K.rFontSize] = next.fontSizeSp
            it[K.rFontLabel] = next.fontLabel
            it[K.rBold] = next.bold
            it[K.rItalic] = next.italic
            it[K.rCenter] = next.center
            it[K.rThin] = next.thin
            it[K.rTextColor] = next.textColor
            it[K.rBgColor] = next.backgroundColor
        }
    }

    suspend fun updateReaderSettings(block: (ReaderSettings) -> ReaderSettings) {
        writePrefs {
            val next = block(readerSettingsOf(it))
            it[K.rPageStyle] = next.pageStyle
            it[K.rSpreads] = next.twoPageSpreads
            it[K.rTurnSpeed] = next.pageTurnSpeed.name
            it[K.rTapGrid] = next.tapGrid.encoded
            it[K.rCurlStyle] = next.curlStyle.name
            it[K.rPaperInk] = next.paperInkPercent.coerceIn(0, 100)
            it[K.rVolumeKeys] = next.volumeKeys
            it[K.rBgType] = next.backgroundType
            it[K.rBgImage] = next.backgroundImage
        }
    }

    /** 记录导入字体；同名的旧记录会被新路径覆盖，避免列表膨胀 */
    suspend fun addImportedFont(spec: String) = writePrefs {
        val cur = it[K.rImportedFonts] ?: emptySet()
        val name = importedName(spec)
        it[K.rImportedFonts] = cur.filterNot { old -> importedName(old) == name }.toSet() + spec
    }

    /** 删除导入字体记录；若当前样式正在使用该字体则回退到默认字体 */
    suspend fun removeImportedFont(spec: String) = writePrefs {
        val cur = it[K.rImportedFonts] ?: emptySet()
        val name = importedName(spec)
        it[K.rImportedFonts] = cur.filterNot { old -> importedName(old) == name }.toSet()
        val label = IMPORTED_FONT_PREFIX + name
        if (it[K.fontLabel] == label) it[K.fontLabel] = "默认"
        if (it[K.rFontLabel] == label) it[K.rFontLabel] = "默认"
    }

    /** 图片按显示名引用。重名时保留旧图，避免替换另一页正在使用的背景。 */
    suspend fun addImportedImage(spec: String, forEditor: Boolean) = writePrefs {
        val images = it[K.rImportedImages].orEmpty()
        val names = images.mapTo(mutableSetOf(), ::importedName)
        val base = importedName(spec)
        var name = base
        var suffix = 2
        while (name in names) name = "$base (${suffix++})"
        it[K.rImportedImages] = images + importedSpec(name, importedPath(spec))
        it[if (forEditor) K.bgType else K.rBgType] = ReaderBackgroundType.IMAGE
        it[if (forEditor) K.bgImage else K.rBgImage] = IMPORTED_IMAGE_PREFIX + name
    }

    /** 只重置引用该图的页面，保留各自的纸面颜色。 */
    suspend fun removeImportedImage(spec: String) {
        val path = importedPath(spec)
        var deleteFile = false
        writePrefs {
            val images = it[K.rImportedImages].orEmpty()
            if (spec !in images) return@writePrefs
            val remaining = images - spec
            it[K.rImportedImages] = remaining
            val key = IMPORTED_IMAGE_PREFIX + importedName(spec)
            if (it[K.rBgImage] == key) {
                it.remove(K.rBgImage)
                it.remove(K.rBgType)
            }
            if (it[K.bgImage] == key) {
                it.remove(K.bgImage)
                it.remove(K.bgType)
            }
            deleteFile = remaining.none { entry -> importedPath(entry) == path }
        }
        if (deleteFile && path.isNotBlank()) withContext(Dispatchers.IO) {
            // 从备份恢复的路径可能已失效，只清理应用导入目录内的副本。
            runCatching {
                val file = File(path).canonicalFile
                if (file.parentFile == File(context.filesDir, "reader_bg").canonicalFile && file.isFile) file.delete()
            }
        }
    }

    private suspend fun writePrefs(
        block: suspend (androidx.datastore.preferences.core.MutablePreferences) -> Unit
    ) {
        context.dataStore.edit(block)
    }

    /** 记住文风档案详情分析结果的收起 / 展开状态 */
    suspend fun setStyleAnalysisCollapsed(collapsed: Boolean) {
        writePrefs { it[K.styleAnalysisCollapsed] = collapsed }
    }

    // ---------------- AI 上下文选择记忆 ----------------

    /** 某本书上次在 AI 侧栏选中的章节 / 大纲与「仅梗概 / 仅正文」开关 */
    suspend fun aiContextMemory(bookId: Long): ContextSnapshot? {
        val raw = context.dataStore.data.first()[aiContextKey(bookId)] ?: return null
        return decodeContextSnapshot(raw)
    }

    suspend fun setAiContextMemory(bookId: Long, snapshot: ContextSnapshot) {
        writePrefs { it[aiContextKey(bookId)] = snapshot.encode() }
    }

    private fun aiContextKey(bookId: Long) = stringPreferencesKey("ai_ctx_$bookId")

    // ---------------- 卷梗概前序卷推荐记忆 ----------------

    /** 某本书按「目标卷」记录的用户手动排除卷（JSON，见 VolumeSummarySelection） */
    suspend fun aiVolumeSummaryReco(bookId: Long): Map<Long, Set<Long>> {
        val raw = context.dataStore.data.first()[aiVolumeSummaryRecoKey(bookId)] ?: return emptyMap()
        return com.lianwenqi.app.data.volume.VolumeSummarySelection.decodeRecommendations(raw)
    }

    suspend fun setAiVolumeSummaryReco(bookId: Long, store: Map<Long, Set<Long>>) {
        writePrefs {
            it[aiVolumeSummaryRecoKey(bookId)] =
                com.lianwenqi.app.data.volume.VolumeSummarySelection.encodeRecommendations(store)
        }
    }

    private fun aiVolumeSummaryRecoKey(bookId: Long) =
        stringPreferencesKey("ai_vol_summary_reco_$bookId")

    // ---------------- 大纲字段表 ----------------

    /** 版本留档只读一次 DataStore，分类、模板与常驻集合始终来自同一份偏好。 */
    internal suspend fun readOutlineSnapshot(bookId: Long, items: List<OutlineItem>): OutlineSnapshot {
        val all = context.dataStore.data.first()
        fun names(key: Preferences.Key<String>): List<String>? = all[key]?.let { raw ->
            runCatching { Json.decodeFromString(ListSerializer(String.serializer()), raw) }.getOrNull()
        }
        val keys = names(outlineCategoriesKey(bookId)) ?: defaultOutlineKeys
        val categories = (keys + items.map { it.category }).distinct()
        return OutlineSnapshot(
            items = items,
            categories = categories,
            pinned = names(pinnedOutlineCategoriesKey(bookId)).orEmpty().intersect(categories.toSet()),
            fields = categories.mapNotNull { key -> names(outlineFieldsKey(bookId, key))?.let { key to it } }.toMap()
        )
    }

    /** 大纲「表」：新增条目时预填的字段名列表，按 书籍 + 分类 分别保存 */
    suspend fun outlineFields(bookId: Long, category: String): List<String>? {
        val raw = context.dataStore.data.first()[outlineFieldsKey(bookId, category)] ?: return null
        return runCatching {
            Json.decodeFromString(ListSerializer(String.serializer()), raw)
        }.getOrNull()
    }

    suspend fun setOutlineFields(bookId: Long, category: String, names: List<String>) {
        val json = Json.encodeToString(ListSerializer(String.serializer()), names)
        writePrefs { it[outlineFieldsKey(bookId, category)] = json }
    }

    private fun outlineFieldsKey(bookId: Long, category: String) =
        stringPreferencesKey("outline_fields_${bookId}_$category")

    // ---------------- 大纲分类标签 ----------------

    /** 某本书的大纲分类标签（存储值有序列表）；未自定义过时返回 null */
    suspend fun outlineCategories(bookId: Long): List<String>? {
        val raw = context.dataStore.data.first()[outlineCategoriesKey(bookId)] ?: return null
        return runCatching {
            Json.decodeFromString(ListSerializer(String.serializer()), raw)
        }.getOrNull()
    }

    suspend fun setOutlineCategories(bookId: Long, keys: List<String>) {
        val json = Json.encodeToString(ListSerializer(String.serializer()), keys)
        writePrefs { it[outlineCategoriesKey(bookId)] = json }
    }

    private fun outlineCategoriesKey(bookId: Long) =
        stringPreferencesKey("outline_categories_$bookId")

    // ---------------- 大纲分类「常驻化」 ----------------

    /** 某本书被「常驻化」的大纲分类标签（存储值集合）；未设置过时返回空集 */
    suspend fun pinnedOutlineCategories(bookId: Long): Set<String> {
        val raw = context.dataStore.data.first()[pinnedOutlineCategoriesKey(bookId)] ?: return emptySet()
        return runCatching {
            Json.decodeFromString(ListSerializer(String.serializer()), raw)
        }.getOrNull()?.toSet() ?: emptySet()
    }

    suspend fun setPinnedOutlineCategories(bookId: Long, keys: Set<String>) {
        val json = Json.encodeToString(ListSerializer(String.serializer()), keys.toList())
        writePrefs { it[pinnedOutlineCategoriesKey(bookId)] = json }
    }

    private fun pinnedOutlineCategoriesKey(bookId: Long) =
        stringPreferencesKey("outline_pinned_cats_$bookId")

    /** 按所选版本一次替换分类、常驻分类与模板，避免留下后续剧情新增的模板。 */
    suspend fun replaceOutlinePrefs(bookId: Long, snapshot: OutlineSnapshot) {
        val strings = ListSerializer(String.serializer())
        val prefix = "outline_fields_${bookId}_"
        writePrefs { prefs ->
            prefs.asMap().keys.map { it.name }.filter { it.startsWith(prefix) }.forEach {
                prefs.remove(stringPreferencesKey(it))
            }
            prefs[outlineCategoriesKey(bookId)] = Json.encodeToString(strings, snapshot.categories)
            prefs[pinnedOutlineCategoriesKey(bookId)] = Json.encodeToString(strings, snapshot.pinned.toList())
            snapshot.fields.forEach { (category, names) ->
                prefs[outlineFieldsKey(bookId, category)] = Json.encodeToString(strings, names)
            }
            prefs.remove(outlineExpandedItemsKey(bookId))
        }
    }

    // ---------------- 大纲条目展开状态 ----------------

    /** 某本书当前展开的大纲条目 id；未设置时返回空集。 */
    fun outlineExpandedItems(bookId: Long): Flow<Set<Long>> = context.dataStore.data.map { prefs ->
        decodeOutlineExpandedItems(prefs[outlineExpandedItemsKey(bookId)])
    }

    /** 记录某本书的大纲条目是否展开，供 LazyColumn 回收后恢复。 */
    suspend fun setOutlineItemExpanded(bookId: Long, itemId: Long, expanded: Boolean) =
        updateOutlineExpandedItems(bookId) { current ->
            if (expanded) current + itemId else current - itemId
        }

    /** 删除大纲条目后清理对应展开记录。 */
    suspend fun removeOutlineItemsExpanded(bookId: Long, itemIds: Set<Long>) {
        if (itemIds.isEmpty()) return
        updateOutlineExpandedItems(bookId) { current -> current - itemIds }
    }

    private suspend fun updateOutlineExpandedItems(
        bookId: Long,
        update: (Set<Long>) -> Set<Long>
    ) {
        val key = outlineExpandedItemsKey(bookId)
        writePrefs { prefs ->
            // 在同一次 DataStore.edit 中读取并改写，避免并发切换不同条目时互相覆盖。
            val next = update(decodeOutlineExpandedItems(prefs[key]))
            if (next.isEmpty()) {
                prefs.remove(key)
            } else {
                prefs[key] = Json.encodeToString(
                    ListSerializer(String.serializer()), next.map(Long::toString)
                )
            }
        }
    }

    private fun decodeOutlineExpandedItems(raw: String?): Set<Long> =
        raw?.let {
            runCatching {
                Json.decodeFromString(ListSerializer(String.serializer()), it)
                    .mapNotNull { id -> id.toLongOrNull() }
                    .toSet()
            }.getOrDefault(emptySet())
        } ?: emptySet()

    private fun outlineExpandedItemsKey(bookId: Long) =
        stringPreferencesKey("outline_expanded_$bookId")

    // ---------------- 复制书籍：迁移大纲相关偏好 ----------------

    /**
     * 「复制本书」时把原书的大纲相关偏好一并迁移到新书：分类标签列表、每个分类的字段模板，
     * 以及「常驻化」的分类集合。展开状态按条目 id 关联，副本会生成新 id，因此不迁移。
     *
     * 这些数据按书籍 id 存在 DataStore 里，不随数据库的 outline_item 行一起复制；若不迁移，
     * 新书会丢失「已常驻化的分类」（本应常驻的大纲在首轮上下文里消失），自定义分类与字段表也会丢失。
     */
    suspend fun copyOutlinePrefs(fromBookId: Long, toBookId: Long) {
        val all = context.dataStore.data.first()
        val categories = all[outlineCategoriesKey(fromBookId)]
        val pinned = all[pinnedOutlineCategoriesKey(fromBookId)]
        val fieldsPrefix = "outline_fields_${fromBookId}_"
        val fields = all.asMap().entries
            .filter { it.key.name.startsWith(fieldsPrefix) }
            .associate { it.key.name.removePrefix(fieldsPrefix) to it.value }
        writePrefs { prefs ->
            categories?.let { prefs[outlineCategoriesKey(toBookId)] = it }
            pinned?.let { prefs[pinnedOutlineCategoriesKey(toBookId)] = it }
            fields.forEach { (category, value) ->
                (value as? String)?.let { prefs[outlineFieldsKey(toBookId, category)] = it }
            }
        }
    }

    /** 字数区间规整：夹取到 [0, cap] 并保证下限不大于上限 */
    private fun wordsRange(min: Int, max: Int, cap: Int): IntRange {
        val a = min.coerceIn(0, cap)
        val b = max.coerceIn(0, cap)
        return if (a <= b) a..b else b..a
    }

    // ---------------- 数据备份：系统设置快照 / 恢复 ----------------

    /**
     * 导出「系统设置」分区：读取 DataStore 里的全部偏好并按类型编码。
     * 排除按书籍 / 会话 / 模型 id 绑定的键（恢复到另一台设备后这些 id 无意义），
     * 也排除说明书导入状态等内部标记。
     */
    suspend fun exportSettings(): List<BackupPreference> =
        context.dataStore.data.first().asMap().mapNotNull { (key, value) ->
            if (isUnbackedSettingKey(key.name)) return@mapNotNull null
            when (value) {
                is Boolean -> BackupPreference(key.name, "bool", value.toString())
                is Int -> BackupPreference(key.name, "int", value.toString())
                is Long -> BackupPreference(key.name, "long", value.toString())
                is Float -> BackupPreference(key.name, "float", value.toString())
                is String -> BackupPreference(key.name, "string", value)
                is Set<*> -> BackupPreference(
                    key.name,
                    "string_set",
                    Json.encodeToString(
                        ListSerializer(String.serializer()),
                        value.filterIsInstance<String>()
                    )
                )
                else -> null
            }
        }.sortedBy { it.key }

    /** 恢复「系统设置」分区：按 [BackupPreference.type] 重建对应的偏好键并写回；未知类型跳过 */
    suspend fun importSettings(entries: List<BackupPreference>) {
        if (entries.isEmpty()) return
        writePrefs { prefs ->
            entries.forEach { entry ->
                // 模型和提示词的本机 ID 在另一台设备上可能指向完全不同的记录。
                if (entry.key == K.summaryTaggingModelId.name || entry.key == K.pinnedQuickPromptId.name) return@forEach
                when (entry.type) {
                    "bool" -> entry.value.toBooleanStrictOrNull()
                        ?.let { prefs[booleanPreferencesKey(entry.key)] = it }
                    "int" -> entry.value.toIntOrNull()
                        ?.let { prefs[intPreferencesKey(entry.key)] = it }
                    "long" -> entry.value.toLongOrNull()
                        ?.let { prefs[longPreferencesKey(entry.key)] = it }
                    "float" -> entry.value.toFloatOrNull()
                        ?.let { prefs[floatPreferencesKey(entry.key)] = it }
                    "string" -> prefs[stringPreferencesKey(entry.key)] = entry.value
                    "string_set" -> runCatching {
                        Json.decodeFromString(ListSerializer(String.serializer()), entry.value)
                    }.getOrNull()?.let { prefs[stringSetPreferencesKey(entry.key)] = it.toSet() }
                }
            }
        }
    }

    /** 这些键引用本机书籍 / 会话 / 模型 id 或属于内部标记，不进入「系统设置」备份 */
    private fun isUnbackedSettingKey(name: String): Boolean =
        name.startsWith("ai_ctx_") ||
            name.startsWith("ai_vol_summary_reco_") ||
            name.startsWith("outline_fields_") ||
            name.startsWith("outline_categories_") ||
            name.startsWith("outline_pinned_cats_") ||
            name.startsWith("outline_expanded_") ||
            name.startsWith("manual_") ||
            name.startsWith("chat_expanded_") ||
            GroupFilterPage.entries.any { name == it.key.name } ||
            name in setOf("active_model_id", "summary_tagging_model_id", K.pinnedQuickPromptId.name, "last_book_id", "last_chapter_id")

    private suspend fun <T> Flow<T>.firstValue(): T = first()
}
