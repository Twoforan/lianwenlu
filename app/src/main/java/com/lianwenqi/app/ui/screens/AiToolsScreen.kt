package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.frostedBackdrop
import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.window.Dialog
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.theme.appPalette
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.CenteredDialogLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.ai.AiRequest
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.data.AiChapterImporter
import com.lianwenqi.app.data.AiOutlineImporter
import com.lianwenqi.app.data.GEN_CONTENT_TAIL_PARAGRAPHS_DEFAULT
import com.lianwenqi.app.data.GEN_CONTENT_TAIL_PARAGRAPHS_MIN
import com.lianwenqi.app.data.GEN_CONTENT_TAIL_PARAGRAPHS_MAX
import com.lianwenqi.app.data.GEN_CONTENT_WORDS_MAX
import com.lianwenqi.app.data.GEN_SUMMARY_WORDS_MAX
import com.lianwenqi.app.data.GEN_WORDS_HARD_MAX
import com.lianwenqi.app.data.SortMode
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.style.StyleLibraryState
import com.lianwenqi.app.data.style.StyleProfileRow
import com.lianwenqi.app.data.style.StyleProfileSummaryReader
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.components.BookFormResult
import com.lianwenqi.app.util.AI_CHAPTER_TOOL_DEFINITION_TEXT
import com.lianwenqi.app.util.AI_CHAPTER_TOOL_PROMPT
import com.lianwenqi.app.util.AI_OUTLINE_TOOL_DEFINITION_TEXT
import com.lianwenqi.app.util.AI_OUTLINE_TOOL_PROMPT
import com.lianwenqi.app.util.AI_TOOLS
import com.lianwenqi.app.util.AI_TOOL_IMPORT_CHAPTER
import com.lianwenqi.app.util.AI_TOOL_WRITE_OUTLINE
import com.lianwenqi.app.util.FileUtil
import com.lianwenqi.app.util.parseAiChapterBlocks
import com.lianwenqi.app.util.parseAiOutlineBlocks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AiToolsViewModel(private val container: AppContainer) : ViewModel() {
    private val prefs = container.prefs
    private val bookRepository = container.bookRepository
    private val importer = AiOutlineImporter(container.prefs, container.outlineRepository)
    private val chapterImporter = AiChapterImporter(container.bookRepository)

    val books: StateFlow<List<Book>> =
        bookRepository.observeBooks(SortMode.TIME, false)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 书籍分组（选书弹窗的分组筛选用） */
    val groups: StateFlow<List<BookGroup>> =
        bookRepository.observeGroups().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // 新建书籍弹窗里的文风档案：与书架新建弹窗共用同一套读取 / 重试逻辑
    private val styleRepository = container.styleRepository
    private val styleRetry = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val styleLibrary: StateFlow<StyleLibraryState> = styleRetry
        .flatMapLatest {
            styleRepository.observeProfiles()
                .map { profiles ->
                    StyleLibraryState(
                        loading = false,
                        rows = profiles.map { profile ->
                            StyleProfileRow(profile, StyleProfileSummaryReader.read(profile))
                        }
                    )
                }
                .catch { error ->
                    emit(
                        StyleLibraryState(
                            loading = false,
                            error = "读取文风档案失败：${error.message ?: "未知错误"}"
                        )
                    )
                }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StyleLibraryState())

    fun retryStyleProfiles() {
        styleRetry.value++
    }

    val outlineToolEnabled: StateFlow<Boolean> =
        prefs.aiToolOutlineEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val chapterToolEnabled: StateFlow<Boolean> =
        prefs.aiToolChapterEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val nightMode: StateFlow<Boolean> =
        prefs.nightMode.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setOutlineToolEnabled(v: Boolean) = viewModelScope.launch { prefs.setAiToolOutlineEnabled(v) }

    fun setChapterToolEnabled(v: Boolean) = viewModelScope.launch { prefs.setAiToolChapterEnabled(v) }

    // AI 工具页与章节侧栏的生成偏好共用同一份配置。
    val genSummaryWordRange: StateFlow<IntRange> =
        prefs.genSummaryWordRange.stateIn(viewModelScope, SharingStarted.Eagerly, 0..GEN_SUMMARY_WORDS_MAX)

    val genSummaryLimitScope: StateFlow<Boolean> =
        prefs.genSummaryLimitScope.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val genContentWordRange: StateFlow<IntRange> =
        prefs.genContentWordRange.stateIn(viewModelScope, SharingStarted.Eagerly, 0..GEN_CONTENT_WORDS_MAX)

    val genContentWithSummary: StateFlow<Boolean> =
        prefs.genContentWithSummary.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** 段数可预先调整；开关统一由聊天页和侧边 AI 的快捷生成菜单控制。 */
    val genContentTailParagraphs: StateFlow<Int> =
        prefs.genContentTailParagraphs.stateIn(
            viewModelScope, SharingStarted.Eagerly, GEN_CONTENT_TAIL_PARAGRAPHS_DEFAULT
        )

    /** 「思考过程强制使用英文」：开启后模型思考用英文，正文输出仍为中文（默认关闭） */
    val genForceEnglishThinking: StateFlow<Boolean> =
        prefs.genForceEnglishThinking.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val filterAiMarkdown: StateFlow<Boolean> =
        prefs.filterAiMarkdown.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val autoWriteGeneratedContent: StateFlow<Boolean> =
        prefs.autoWriteGeneratedContent.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val autoOverwriteChapterContent: StateFlow<Boolean> =
        prefs.autoOverwriteChapterContent.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setGenSummaryWordRange(min: Int, max: Int) =
        viewModelScope.launch { prefs.setGenSummaryWordRange(min, max) }

    fun setGenSummaryLimitScope(v: Boolean) = viewModelScope.launch { prefs.setGenSummaryLimitScope(v) }

    fun setGenContentWordRange(min: Int, max: Int) =
        viewModelScope.launch { prefs.setGenContentWordRange(min, max) }

    fun setGenContentWithSummary(v: Boolean) = viewModelScope.launch { prefs.setGenContentWithSummary(v) }
    fun adjustGenContentTailParagraphs(delta: Int) =
        viewModelScope.launch { prefs.adjustGenContentTailParagraphs(delta) }

    fun setGenForceEnglishThinking(v: Boolean) =
        viewModelScope.launch { prefs.setGenForceEnglishThinking(v) }
    fun setFilterAiMarkdown(v: Boolean) =
        viewModelScope.launch { prefs.setFilterAiMarkdown(v) }
    fun setAutoWriteGeneratedContent(v: Boolean) =
        viewModelScope.launch { prefs.setAutoWriteGeneratedContent(v) }
    fun setAutoOverwriteChapterContent(v: Boolean) =
        viewModelScope.launch { prefs.setAutoOverwriteChapterContent(v) }

    /** 完整表单新建书籍，返回新书 id；失败返回 0 */
    suspend fun createBookFull(r: BookFormResult): Long = try {
        if (r.styleId != 0L && styleRepository.getProfile(r.styleId) == null) {
            retryStyleProfiles()
            0L
        } else {
            bookRepository.createBook(
                title = r.title.trim(),
                intro = r.intro.trim(),
                coverPath = r.coverPath,
                coverColor = r.coverColor,
                volumePrefix = r.volumePrefix,
                chapterPrefix = r.chapterPrefix,
                groupId = r.groupId,
                styleId = r.styleId
            )
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: IllegalArgumentException) {
        retryStyleProfiles()
        0L
    } catch (e: Exception) {
        0L
    }

    /** 复制封面图到应用私有目录，返回本地路径 */
    suspend fun pickCover(uri: android.net.Uri): String? =
        withContext(Dispatchers.IO) { FileUtil.copyToInternal(container.context, uri) }

    /** 新建分组并返回新分组 id（书籍表单内现场建组用） */
    suspend fun createGroupAndGet(name: String): Long = bookRepository.createGroup(name)

    /** 把文本中的大纲区块导入指定书籍；没有标记时调用当前模型自动提取。返回 null 表示没有可导入内容 */
    suspend fun importOutline(bookId: Long, text: String): String? {
        var blocks = parseAiOutlineBlocks(text)
        if (blocks.isEmpty() && text.isNotBlank()) {
            blocks = parseAiOutlineBlocks(extractMarkedText(AI_OUTLINE_TOOL_PROMPT, text).orEmpty())
        }
        if (blocks.isEmpty()) return null
        val result = importer.import(bookId, blocks)
        return buildString {
            append("已写入 ${result.items} 条大纲")
            if (result.newCategories.isNotEmpty()) {
                append("，新建标签：${result.newCategories.joinToString("、")}")
            }
        }
    }

    /** 把文本中的章节梗概区块导入指定书籍；没有标记时调用当前模型自动提取。返回 null 表示没有可导入内容 */
    suspend fun importChapters(bookId: Long, text: String): String? {
        var blocks = parseAiChapterBlocks(text)
        if (blocks.isEmpty() && text.isNotBlank()) {
            blocks = parseAiChapterBlocks(extractMarkedText(AI_CHAPTER_TOOL_PROMPT, text).orEmpty())
        }
        if (blocks.isEmpty()) return null
        val result = chapterImporter.import(bookId, blocks)
        return buildString {
            append("已导入章节梗概：新建 ${result.created} 章")
            if (result.updated > 0) append("，更新 ${result.updated} 章")
            if (result.newVolumes.isNotEmpty()) {
                append("，新建分卷：${result.newVolumes.joinToString("、")}")
            }
        }
    }

    /** 自由文本 → 标记格式：用旧标记提示词向当前模型做一次性转换（不进任何会话历史） */
    private suspend fun extractMarkedText(prompt: String, text: String): String? {
        val modelId = prefs.activeModelId.first()
        if (modelId <= 0L) return null
        val result = container.configRepository.sendToModel(
            modelId,
            AiRequest(
                turns = listOf(
                    ChatTurn(ChatRole.USER, "请把下面的内容转换成规定格式，只输出标记块：\n\n$text")
                ),
                model = "",
                temperature = 0f,
                maxTokens = 0,
                systemPrompt = prompt,
                systemPromptResolved = true
            )
        )
        return if (result.success) result.content else null
    }
}

private data class AiToolsPalette(
    val page: Color,
    val card: Color,
    val title: Color,
    val body: Color,
    val accent: Color,
    val accentSoft: Color,
    val border: Color,
    val switchTrack: Color
)

@Composable
private fun aiToolsPalette(nightMode: Boolean) = AiToolsPalette(
    page = settingsPageBackground(nightMode),
    card = appPalette(nightMode).surface,
    title = appPalette(nightMode).text,
    body = appPalette(nightMode).muted,
    accent = appPalette(nightMode).accent,
    accentSoft = appPalette(nightMode).accentSoft,
    border = appPalette(nightMode).divider,
    switchTrack = appPalette(nightMode).divider
)

@Composable
private fun AiToolsSectionTitle(title: String, description: String, palette: AiToolsPalette) {
    Column(
        modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(title, color = palette.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(description, color = palette.body, fontSize = 11.sp, lineHeight = 15.sp)
    }
}

@Composable
private fun AiToolCard(
    title: String,
    description: String,
    icon: ImageVector,
    enabled: Boolean,
    expanded: Boolean,
    palette: AiToolsPalette,
    onToggleEnabled: ((Boolean) -> Unit)? = null,
    onToggleExpanded: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(surfaceElevation(2.dp), shape)
            .clip(shape)
            .frostedBackdrop()
            .background(palette.card)
            .uiBorder(1.dp, palette.border, shape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleExpanded)
                    .padding(end = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.accentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(21.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, color = palette.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(description, color = palette.body, fontSize = 11.sp, lineHeight = 15.sp)
                    if (onToggleEnabled != null) Text(
                        text = if (enabled) "已启用 · 可在对话中勾选" else "已停用",
                        color = if (enabled) palette.accent else palette.body,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起工具操作" else "展开工具操作",
                    tint = palette.body,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (onToggleEnabled != null) SettingsSwitch(checked = enabled, onCheckedChange = onToggleEnabled, label = title, checkedTrackColor = palette.accent)
        }
        if (expanded) {
            HorizontalDivider(color = palette.border)
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                content = content
            )
        }
    }
}

@Composable
private fun AiWriteSetting(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    palette: AiToolsPalette,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = palette.title, fontSize = 14.sp)
            Text(description, color = palette.body, fontSize = 12.sp, lineHeight = 17.sp)
        }
        SettingsSwitch(checked = checked, onCheckedChange = onCheckedChange, label = title, checkedTrackColor = palette.accent)
    }
}

@Composable
private fun AiToolAction(
    title: String,
    description: String,
    palette: AiToolsPalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(description, color = palette.body, fontSize = 10.sp, lineHeight = 14.sp)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun AiToolActionCard(
    title: String,
    description: String,
    icon: ImageVector,
    palette: AiToolsPalette,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(surfaceElevation(2.dp), shape)
            .clip(shape)
            .frostedBackdrop()
            .background(palette.card)
            .uiBorder(1.dp, palette.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = palette.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = palette.body, fontSize = 11.sp, lineHeight = 15.sp)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = palette.body,
            modifier = Modifier.size(20.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiToolsScreen(onBack: () -> Unit) {
    val vm = appViewModel { AiToolsViewModel(it) }
    val outlineEnabled by vm.outlineToolEnabled.collectAsState()
    val chapterEnabled by vm.chapterToolEnabled.collectAsState()
    val nightMode by vm.nightMode.collectAsState()
    val palette = aiToolsPalette(nightMode)
    var expandedIds by remember { mutableStateOf(emptySet<String>()) }
    var showImport by remember { mutableStateOf(false) }
    var showChapterImport by remember { mutableStateOf(false) }
    var showWriteSettings by remember { mutableStateOf(false) }
    var showGenSettings by remember { mutableStateOf(false) }

    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    BackHandler(enabled = showGenSettings) { showGenSettings = false }
    if (showGenSettings) {
        AiGenerateSettingsScreen(vm, onBack = { showGenSettings = false })
        return
    }

    Scaffold(
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "AI 工具",
                        color = palette.title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = palette.title)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.page,
                    titleContentColor = palette.title
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.page)
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                AiToolsSectionTitle("工具库", "开启后，可在 AI 对话中选择并调用对应能力。", palette)
                AiToolCard(
                    title = "写入大纲",
                    description = "将人物设定、世界观等结构化资料直接写入作品大纲。",
                    icon = Icons.AutoMirrored.Filled.Article,
                    enabled = outlineEnabled,
                    expanded = AI_TOOL_WRITE_OUTLINE in expandedIds,
                    palette = palette,
                    onToggleEnabled = vm::setOutlineToolEnabled,
                    onToggleExpanded = {
                        expandedIds = if (AI_TOOL_WRITE_OUTLINE in expandedIds) {
                            expandedIds - AI_TOOL_WRITE_OUTLINE
                        } else {
                            expandedIds + AI_TOOL_WRITE_OUTLINE
                        }
                    }
                ) {
                    AiToolAction(
                        title = "复制工具定义",
                        description = "复制给模型或外部工具使用的调用协议",
                        palette = palette,
                        onClick = {
                            clipboard.setText(AnnotatedString(AI_OUTLINE_TOOL_DEFINITION_TEXT))
                            Toast.makeText(context, "工具定义已复制", Toast.LENGTH_SHORT).show()
                        }
                    )
                    AiToolAction(
                        title = "粘贴导入大纲",
                        description = "导入标记格式或自由文本，写入所选作品",
                        palette = palette,
                        onClick = { showImport = true }
                    )
                }

                AiToolCard(
                    title = "批量写入章节梗概",
                    description = "把生成的章节标题和梗概整理进书籍分卷与章节。",
                    icon = Icons.AutoMirrored.Filled.Article,
                    enabled = chapterEnabled,
                    expanded = AI_TOOL_IMPORT_CHAPTER in expandedIds,
                    palette = palette,
                    onToggleEnabled = vm::setChapterToolEnabled,
                    onToggleExpanded = {
                        expandedIds = if (AI_TOOL_IMPORT_CHAPTER in expandedIds) {
                            expandedIds - AI_TOOL_IMPORT_CHAPTER
                        } else {
                            expandedIds + AI_TOOL_IMPORT_CHAPTER
                        }
                    }
                ) {
                    AiToolAction(
                        title = "复制工具定义",
                        description = "复制给模型或外部工具使用的调用协议",
                        palette = palette,
                        onClick = {
                            clipboard.setText(AnnotatedString(AI_CHAPTER_TOOL_DEFINITION_TEXT))
                            Toast.makeText(context, "工具定义已复制", Toast.LENGTH_SHORT).show()
                        }
                    )
                    AiToolAction(
                        title = "粘贴导入章节梗概",
                        description = "识别章节标记或自由文本，并写入所选作品",
                        palette = palette,
                        onClick = { showChapterImport = true }
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                AiToolsSectionTitle("生成偏好", "设置生成梗概与正文时使用的默认规则。", palette)
                AiToolActionCard(
                    title = "生成设置",
                    description = "字数范围、梗概限定、正文联动与思考语言",
                    icon = Icons.Filled.AutoAwesome,
                    palette = palette,
                    onClick = { showGenSettings = true }
                )
                AiWriteSettings(vm, palette, expanded = showWriteSettings) {
                    showWriteSettings = !showWriteSettings
                }
            }

            Text(
                text = "工具启用后，还需在 AI 对话页勾选，AI 才能在回答过程中调用。",
                color = palette.body,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }

    if (showImport) {
        AiOutlineImportDialog(vm = vm, onDismiss = { showImport = false })
    }
    if (showChapterImport) {
        AiChapterImportDialog(vm = vm, onDismiss = { showChapterImport = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiToolsScreenLegacy(onBack: () -> Unit) {
    val vm = appViewModel { AiToolsViewModel(it) }
    val outlineEnabled by vm.outlineToolEnabled.collectAsState()
    val chapterEnabled by vm.chapterToolEnabled.collectAsState()
    // 当前展开的工具 id 集合（默认全部收起，点标题才展开）
    var expandedIds by remember { mutableStateOf(emptySet<String>()) }
    var showImport by remember { mutableStateOf(false) }
    var showChapterImport by remember { mutableStateOf(false) }
    var showGenSettings by remember { mutableStateOf(false) }

    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    // 系统返回键：停在「生成设置」子页面时，先回到 AI 工具页，而不是直接退出到设置页
    BackHandler(enabled = showGenSettings) { showGenSettings = false }

    // 「生成设置」子页面：就地替换本页内容，返回时回到本页
    if (showGenSettings) {
        AiGenerateSettingsScreen(vm, onBack = { showGenSettings = false })
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AI 工具") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            // 写入大纲工具（以后新增工具按同样结构追加）
            Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Column {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                expandedIds = if (AI_TOOL_WRITE_OUTLINE in expandedIds)
                                    expandedIds - AI_TOOL_WRITE_OUTLINE else expandedIds + AI_TOOL_WRITE_OUTLINE
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("写入大纲工具", fontWeight = FontWeight.SemiBold)
                            Text(
                                "启用后导航栏 AI 可在回答时调用工具，把人设 / 世界观等结构化写入作品大纲",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            if (AI_TOOL_WRITE_OUTLINE in expandedIds) Icons.Filled.KeyboardArrowUp
                            else Icons.Filled.KeyboardArrowDown,
                            contentDescription = null
                        )
                    }
                    if (AI_TOOL_WRITE_OUTLINE in expandedIds) {
                        HorizontalDivider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("启用该工具")
                                Text(
                                    "启用后可在 AI 聊天页勾选，AI 回答时可直接调用工具写入大纲",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            SettingsSwitch(checked = outlineEnabled, onCheckedChange = { vm.setOutlineToolEnabled(it) }, label = "大纲工具")
                        }
                        HorizontalDivider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    clipboard.setText(AnnotatedString(AI_OUTLINE_TOOL_DEFINITION_TEXT))
                                    Toast.makeText(context, "工具定义已复制", Toast.LENGTH_SHORT).show()
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("复制工具定义", Modifier.weight(1f))
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        HorizontalDivider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { showImport = true }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("粘贴导入大纲")
                                Text(
                                    "粘贴含 <<<AI_OUTLINE_JSON_V1>>> 标记的文本，或直接粘贴自由文本由 AI 自动提取后写入作品大纲",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 章节梗概导入工具
            Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Column {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                expandedIds = if (AI_TOOL_IMPORT_CHAPTER in expandedIds)
                                    expandedIds - AI_TOOL_IMPORT_CHAPTER else expandedIds + AI_TOOL_IMPORT_CHAPTER
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("批量写入章节梗概", fontWeight = FontWeight.SemiBold)
                            Text(
                                "把 AI 生成的章节名与梗概批量写入书籍分卷与章节",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            if (AI_TOOL_IMPORT_CHAPTER in expandedIds) Icons.Filled.KeyboardArrowUp
                            else Icons.Filled.KeyboardArrowDown,
                            contentDescription = null
                        )
                    }
                    if (AI_TOOL_IMPORT_CHAPTER in expandedIds) {
                        HorizontalDivider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("启用该工具")
                                Text(
                                    "启用后可在 AI 聊天页勾选，AI 回答时可直接调用工具批量写入章节梗概",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            SettingsSwitch(checked = chapterEnabled, onCheckedChange = { vm.setChapterToolEnabled(it) }, label = "章节工具")
                        }
                        HorizontalDivider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    clipboard.setText(AnnotatedString(AI_CHAPTER_TOOL_DEFINITION_TEXT))
                                    Toast.makeText(context, "工具定义已复制", Toast.LENGTH_SHORT).show()
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("复制工具定义", Modifier.weight(1f))
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        HorizontalDivider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { showChapterImport = true }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("粘贴导入章节梗概")
                                Text(
                                    "粘贴含 <<<AI_CHAPTER_JSON_V1>>> 标记的文本，或直接粘贴自由文本由 AI 自动提取后写入分卷与章节",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 生成设置：生成梗概 / 生成正文的字数、限定范围与同时生成梗概
            Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { showGenSettings = true }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("生成设置", fontWeight = FontWeight.SemiBold)
                        Text(
                            "生成梗概 / 生成正文的字数范围、限定范围、同时生成梗概与思考语言",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showImport) {
        AiOutlineImportDialog(
            vm = vm,
            onDismiss = { showImport = false }
        )
    }

    if (showChapterImport) {
        AiChapterImportDialog(
            vm = vm,
            onDismiss = { showChapterImport = false }
        )
    }
}

@Composable
internal fun GenerationPreferencesDialog(onDismiss: () -> Unit) {
    val vm = appViewModel { AiToolsViewModel(it) }
    val nightMode by vm.nightMode.collectAsState()
    val palette = aiToolsPalette(nightMode)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabState = rememberSaveableStateHolder()

    CenteredDialog(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 12.dp)) {
        val focusManager = LocalFocusManager.current
        Surface(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
                .heightIn(max = minOf(maxHeight * 0.8f, 680.dp)).dialogContentTouchShield(),
            shape = RoundedCornerShape(18.dp),
            color = overlayColor(palette.page),
            border = uiBorderStroke(1.dp, palette.border),
            shadowElevation = surfaceElevation(18.dp)
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().background(palette.card)
                        .padding(start = 16.dp, end = 4.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("生成偏好", Modifier.weight(1f), color = palette.title,
                        fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, "关闭生成偏好", tint = palette.body)
                    }
                }
                TabRow(selectedTabIndex = tab, containerColor = palette.card, contentColor = palette.accent) {
                    listOf("生成设置", "写入设置").forEachIndexed { index, title ->
                        Tab(
                            selected = tab == index,
                            onClick = {
                                focusManager.clearFocus()
                                tab = index
                            },
                            selectedContentColor = palette.accent,
                            unselectedContentColor = palette.body,
                            text = { Text(title, fontSize = 14.sp) }
                        )
                    }
                }
                // 分别保留滚动位置和未提交的字数输入，切换页签不会触发保存。
                tabState.SaveableStateProvider(tab) {
                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (tab == 0) GenerationSettingsContent(vm, palette, nightMode)
                        else AiWriteSettings(vm, palette)
                    }
                }
            }
        }
    }
}

@Composable
private fun AiWriteSettings(
    vm: AiToolsViewModel,
    palette: AiToolsPalette,
    expanded: Boolean = true,
    onToggleExpanded: (() -> Unit)? = null
) {
    val filterMarkdown by vm.filterAiMarkdown.collectAsState()
    val autoWrite by vm.autoWriteGeneratedContent.collectAsState()
    val autoOverwrite by vm.autoOverwriteChapterContent.collectAsState()
    val options: @Composable ColumnScope.() -> Unit = {
        AiWriteSetting(
            title = "过滤 Markdown 格式字符",
            description = "仅在写入章节正文时去除加粗、标题等标记，保留原始回答和预览。",
            checked = filterMarkdown,
            onCheckedChange = vm::setFilterAiMarkdown,
            palette = palette
        )
        HorizontalDivider(color = palette.border)
        AiWriteSetting(
            title = "生成正文后自动写入",
            description = "侧边 AI 或 Agent 成功生成正文后，自动写入对应章节。",
            checked = autoWrite,
            onCheckedChange = vm::setAutoWriteGeneratedContent,
            palette = palette
        )
        if (autoWrite) {
            AiWriteSetting(
                title = "自动覆盖已有正文",
                description = "关闭时，覆盖已有正文前会先询问。开启后不再询问，直接替换整章正文，包括手动修改的内容。",
                checked = autoOverwrite,
                onCheckedChange = vm::setAutoOverwriteChapterContent,
                palette = palette,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
    }
    if (onToggleExpanded == null) {
        GenCard(palette, content = options)
    } else {
        AiToolCard(
            title = "写入设置",
            enabled = filterMarkdown || autoWrite,
            expanded = expanded,
            description = when {
                !autoWrite -> "手动写入正文"
                autoOverwrite -> "自动写入并覆盖整章"
                else -> "自动写入，覆盖前询问"
            } + if (filterMarkdown) " · 过滤 Markdown" else " · 保留 Markdown",
            icon = Icons.AutoMirrored.Filled.Article,
            palette = palette,
            onToggleExpanded = onToggleExpanded,
            content = options
        )
    }
}

// 生成设置沿用 AI 工具页的画布、卡片与紫色强调色，保证两个页面视觉连贯。

/**
 * 生成设置：生成梗概 / 生成正文的字数范围、限定范围与同时生成梗概。
 * 记忆检索开关跟随 AI 面板的勾选，本页只负责展示说明。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiGenerateSettingsScreen(vm: AiToolsViewModel, onBack: () -> Unit) {
    val nightMode by vm.nightMode.collectAsState()
    val palette = aiToolsPalette(nightMode)

    Scaffold(
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "生成设置",
                        color = palette.title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = palette.title
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.page,
                    titleContentColor = palette.title
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.page)
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            GenerationSettingsContent(vm, palette, nightMode)
        }
    }
}

@Composable
private fun ColumnScope.GenerationSettingsContent(vm: AiToolsViewModel, palette: AiToolsPalette, nightMode: Boolean) {
    val summaryRange by vm.genSummaryWordRange.collectAsState()
    val limitScope by vm.genSummaryLimitScope.collectAsState()
    val contentRange by vm.genContentWordRange.collectAsState()
    val withSummary by vm.genContentWithSummary.collectAsState()
    val tailParagraphs by vm.genContentTailParagraphs.collectAsState()
    val forceEnglishThinking by vm.genForceEnglishThinking.collectAsState()

    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        GenSectionTitle("生成内容", "分别设置梗概和正文的默认输出范围。", palette)
        GenCard(palette) {
            GenSectionHead(SummarizeIcon, "生成梗概", palette)
            GenDesc("保存后生效。下限填 0 表示不限制最少字数，最大值受系统上限约束。", palette)
            WordRangeFields(summaryRange, palette) { min, max ->
                vm.setGenSummaryWordRange(min, max)
            }
            GenDivider(palette)
            GenSubSetting(
                icon = Icons.AutoMirrored.Filled.Article,
                title = "限定梗概范围",
                desc = "生成梗概前先选择需要参考的大纲条目；已在会话上下文中的标签只写“参见大纲”，避免重复提交。",
                checked = limitScope,
                onCheckedChange = vm::setGenSummaryLimitScope,
                palette = palette
            )
        }

        GenCard(palette) {
            GenSectionHead(Icons.AutoMirrored.Filled.Article, "生成正文", palette)
            GenDesc("保存后生效。正文生成时会将当前范围作为提示词中的硬约束。", palette)
            WordRangeFields(contentRange, palette) { min, max ->
                vm.setGenContentWordRange(min, max)
            }
            GenDivider(palette)
            GenerationTailSettings(
                paragraphCount = tailParagraphs,
                nightMode = nightMode,
                onParagraphAdjust = vm::adjustGenContentTailParagraphs
            )
            Spacer(Modifier.height(12.dp))
            GenInfoRow(
                title = "记忆检索",
                text = "跟随 AI 面板里的“记忆检索”勾选状态。开启时，会按本章梗概检索已写正文并作为参考资料。",
                palette = palette
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        GenSectionTitle("生成行为", "控制生成正文时的联动方式与模型思考语言。", palette)
        GenToggleCard(
            icon = Icons.AutoMirrored.Filled.Article,
            title = "生成正文的同时生成梗概",
            desc = "生成正文前先按梗概配置生成并静默写入本章梗概，再据此生成正文；关闭时若没有梗概会提示先填写。",
            checked = withSummary,
            onCheckedChange = vm::setGenContentWithSummary,
            palette = palette
        )
        GenToggleCard(
            icon = Icons.Filled.AutoAwesome,
            title = "思考过程强制使用英文",
            desc = "要求模型用英文进行思考，最终输出的梗概和正文仍保持中文；关闭时不作语言要求。",
            checked = forceEnglishThinking,
            onCheckedChange = vm::setGenForceEnglishThinking,
            palette = palette
        )
    }

    Text(
        text = "这些设置会写入提示词，并在下一次生成请求中生效。",
        color = palette.body,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

/** 这里只调整段数；启用状态由普通聊天与侧边 AI 的快捷生成菜单统一控制。 */
@Composable
internal fun GenerationTailSettings(
    paragraphCount: Int,
    nightMode: Boolean,
    onParagraphAdjust: (Int) -> Unit
) {
    val palette = aiToolsPalette(nightMode)
    val count = paragraphCount.coerceIn(GEN_CONTENT_TAIL_PARAGRAPHS_MIN, GEN_CONTENT_TAIL_PARAGRAPHS_MAX)
    Column(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.accentSoft.copy(alpha = 0.62f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(palette.accentSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Link, contentDescription = null, tint = palette.accent, modifier = Modifier.size(17.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("尾部衔接", color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    "开关在聊天页或侧边 AI 的生成设置中控制，这里仅调整段数。",
                    color = palette.body, fontSize = 10.sp, lineHeight = 14.sp
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("衔接段数", color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text("上一章末尾的自然段", color = palette.body, fontSize = 10.sp, lineHeight = 14.sp)
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.page)
                    .uiBorder(1.dp, palette.border, RoundedCornerShape(10.dp)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onParagraphAdjust(-1) },
                    enabled = count > GEN_CONTENT_TAIL_PARAGRAPHS_MIN,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "减少衔接段数",
                        tint = if (count > GEN_CONTENT_TAIL_PARAGRAPHS_MIN) palette.accent else palette.body.copy(alpha = 0.35f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box(Modifier.widthIn(min = 40.dp), contentAlignment = Alignment.Center) {
                    Text("$count 段", color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                IconButton(
                    onClick = { onParagraphAdjust(1) },
                    enabled = count < GEN_CONTENT_TAIL_PARAGRAPHS_MAX,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "增加衔接段数",
                        tint = if (count < GEN_CONTENT_TAIL_PARAGRAPHS_MAX) palette.accent else palette.body.copy(alpha = 0.35f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        Text(
            "可选 $GEN_CONTENT_TAIL_PARAGRAPHS_MIN～$GEN_CONTENT_TAIL_PARAGRAPHS_MAX 段；不足时使用已有段落。首章或上一章为空时自动跳过。",
            color = palette.body,
            fontSize = 10.sp,
            lineHeight = 14.sp
        )
    }
}

/** 生成设置页的大卡片容器。 */
@Composable
private fun GenCard(
    palette: AiToolsPalette,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(surfaceElevation(2.dp), shape)
            .clip(shape)
            .frostedBackdrop()
            .background(palette.card)
            .uiBorder(1.dp, palette.border, shape)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        content = content
    )
}

@Composable
private fun GenSectionTitle(title: String, description: String, palette: AiToolsPalette) {
    Column(
        modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(title, color = palette.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(description, color = palette.body, fontSize = 11.sp, lineHeight = 15.sp)
    }
}

/** 小节图标和标题。 */
@Composable
private fun GenSectionHead(icon: ImageVector, title: String, palette: AiToolsPalette) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(title, color = palette.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** 小节说明文字。 */
@Composable
private fun GenDesc(text: String, palette: AiToolsPalette) {
    Text(
        text = text,
        color = palette.body,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        modifier = Modifier.padding(top = 10.dp, bottom = 14.dp)
    )
}

@Composable
private fun GenDivider(palette: AiToolsPalette) {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 14.dp),
        color = palette.border
    )
}

/** 淡紫底的子设置块：图标 + 标题/说明 + 开关。 */
@Composable
private fun GenSubSetting(
    icon: ImageVector,
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    palette: AiToolsPalette
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.accentSoft.copy(alpha = 0.62f))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(desc, color = palette.body, fontSize = 10.sp, lineHeight = 14.sp)
        }
        Spacer(Modifier.width(8.dp))
        SettingsSwitch(checked = checked, onCheckedChange = onCheckedChange, label = title, checkedTrackColor = palette.accent)
    }
}

@Composable
private fun GenInfoRow(title: String, text: String, palette: AiToolsPalette) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.accentSoft.copy(alpha = 0.52f))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text("i", color = palette.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(text, color = palette.body, fontSize = 10.sp, lineHeight = 14.sp)
        }
    }
}

/** 整块可切换的开关卡。 */
@Composable
private fun GenToggleCard(
    icon: ImageVector,
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    palette: AiToolsPalette
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(surfaceElevation(2.dp), shape)
            .clip(shape)
            .frostedBackdrop()
            .background(palette.card)
            .uiBorder(1.dp, palette.border, shape)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 15.dp, vertical = 15.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = palette.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(desc, color = palette.body, fontSize = 11.sp, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(8.dp))
        SettingsSwitch(checked = checked, onCheckedChange = onCheckedChange, label = title, checkedTrackColor = palette.accent)
    }
}

/** 字数区间：两个数字输入框 + 保存按钮。 */
@Composable
private fun WordRangeFields(
    range: IntRange,
    palette: AiToolsPalette,
    onSave: (Int, Int) -> Unit
) {
    var minText by rememberSaveable(range) { mutableStateOf(range.first.toString()) }
    var maxText by rememberSaveable(range) { mutableStateOf(range.last.toString()) }
    fun save() {
        val min = minText.toIntOrNull()?.coerceIn(0, GEN_WORDS_HARD_MAX) ?: range.first
        val max = maxText.toIntOrNull()?.coerceIn(0, GEN_WORDS_HARD_MAX) ?: range.last
        onSave(min, max)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WordNumberField(
                value = minText,
                label = "下限（0 = 不限）",
                onValueChange = { minText = it },
                palette = palette,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(10.dp))
            WordNumberField(
                value = maxText,
                label = "上限",
                onValueChange = { maxText = it },
                palette = palette,
                modifier = Modifier.weight(1f)
            )
        }
        Text(
            text = "当前保存范围：${range.first} ～ ${range.last} 字",
            color = palette.body,
            fontSize = 10.sp,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        Button(
            onClick = { save() },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = appColors.onAccent
            )
        ) {
            Text("保存字数范围", fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** 字数输入框：只收数字（最多 5 位），由下方按钮统一提交。 */
@Composable
private fun WordNumberField(
    value: String,
    label: String,
    onValueChange: (String) -> Unit,
    palette: AiToolsPalette,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input -> onValueChange(input.filter { it.isDigit() }.take(5)) },
        label = { Text(label, fontSize = 11.sp) },
        singleLine = true,
        textStyle = LocalTextStyle.current.copy(
            fontSize = 14.sp,
            color = palette.title
        ),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done
        ),
        modifier = modifier.revealOnIme(),
        shape = RoundedCornerShape(10.dp),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.border,
            focusedLabelColor = palette.accent,
            unfocusedLabelColor = palette.body,
            focusedTextColor = palette.title,
            unfocusedTextColor = palette.title,
            cursorColor = palette.accent,
            focusedContainerColor = palette.page,
            unfocusedContainerColor = palette.page
        )
    )
}

/** 导入大纲弹窗：选书（可现场新建）+ 粘贴文本 + 解析导入 */
@Composable
private fun AiOutlineImportDialog(vm: AiToolsViewModel, onDismiss: () -> Unit) {
    AiTextImportDialog(vm = vm, isChapter = false, onDismiss = onDismiss)
}

/** 导入章节梗概弹窗：选书（可现场新建）+ 粘贴文本 + 解析导入 */
@Composable
private fun AiChapterImportDialog(vm: AiToolsViewModel, onDismiss: () -> Unit) {
    AiTextImportDialog(vm = vm, isChapter = true, onDismiss = onDismiss)
}

/** 两类导入共用一套弹窗视觉；解析、选书和写入仍走原有 ViewModel 流程。 */
@Composable
private fun AiTextImportDialog(vm: AiToolsViewModel, isChapter: Boolean, onDismiss: () -> Unit) {
    val books by vm.books.collectAsState()
    val groups by vm.groups.collectAsState()
    val styleLibrary by vm.styleLibrary.collectAsState()
    val nightMode by vm.nightMode.collectAsState()
    val palette = aiToolsPalette(nightMode)
    var text by remember { mutableStateOf("") }
    var targetBookId by remember { mutableStateOf<Long?>(null) }
    var showBookPicker by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val blockCount = remember(text, isChapter) {
        if (isChapter) parseAiChapterBlocks(text).size else parseAiOutlineBlocks(text).size
    }
    val targetBook = books.firstOrNull { it.id == targetBookId }
    val title = if (isChapter) "粘贴导入章节梗概" else "粘贴导入大纲"
    val contentLabel = if (isChapter) "章节梗概内容" else "大纲内容"
    val blockLabel = if (isChapter) "章节区块" else "大纲区块"
    val statusTitle = when {
        blockCount > 0 -> "已识别 $blockCount 个$blockLabel"
        text.isNotBlank() -> "未检测到标记格式"
        else -> "等待粘贴内容"
    }
    val statusDetail = when {
        blockCount > 0 -> "导入时将按识别结果写入所选作品。"
        text.isNotBlank() -> "确认后将调用 AI 自动提取并整理内容。"
        else -> "支持粘贴标记格式，也可以直接粘贴自由文本。"
    }
    val canImport = !importing && targetBookId != null && text.isNotBlank()

    Dialog(
        onDismissRequest = { if (!importing) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(
            onDismissRequest = { if (!importing) onDismiss() },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()
                    .heightIn(max = minOf(maxHeight, 700.dp)).dialogContentTouchShield(),
                shape = RoundedCornerShape(18.dp),
                color = overlayColor(palette.card),
                contentColor = palette.title,
                border = uiBorderStroke(1.dp, palette.border),
                shadowElevation = surfaceElevation(18.dp)
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 15.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(palette.accentSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Article, null, Modifier.size(22.dp), tint = palette.accent)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(title, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "选择作品并粘贴内容，识别后即可导入",
                                color = palette.body, fontSize = 10.sp, lineHeight = 15.sp,
                                maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onDismiss, enabled = !importing) {
                            Icon(Icons.Filled.Close, "关闭导入弹窗", Modifier.size(18.dp), tint = palette.body)
                        }
                    }
                    HorizontalDivider(color = palette.border)

                    Column(
                        Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("写入作品", color = palette.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(palette.page).uiBorder(1.dp, palette.border, RoundedCornerShape(12.dp))
                                .clickable(enabled = !importing) { showBookPicker = true }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Article, null, Modifier.size(20.dp), tint = palette.accent)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    targetBook?.title ?: "选择要写入的作品",
                                    color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    if (targetBook == null) "点此选择，支持现场新建作品" else "内容将写入这本作品",
                                    color = palette.body, fontSize = 10.sp, lineHeight = 14.sp
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                                Modifier.size(19.dp), tint = palette.body
                            )
                        }

                        Text(contentLabel, color = palette.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it; errorMessage = null },
                            modifier = Modifier.revealOnIme().fillMaxWidth().height(184.dp),
                            placeholder = {
                                Text(
                                    if (isChapter) "粘贴章节标题与梗概，或直接粘贴自由文本…"
                                    else "粘贴大纲标记内容，或直接粘贴自由文本…",
                                    color = palette.body.copy(alpha = 0.75f), fontSize = 12.sp, lineHeight = 18.sp
                                )
                            },
                            textStyle = LocalTextStyle.current.copy(
                                color = palette.title, fontSize = 12.sp, lineHeight = 18.sp
                            ),
                            minLines = 5,
                            maxLines = 9,
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = palette.accent,
                                unfocusedBorderColor = palette.border,
                                focusedTextColor = palette.title,
                                unfocusedTextColor = palette.title,
                                cursorColor = palette.accent,
                                focusedContainerColor = palette.page,
                                unfocusedContainerColor = palette.page,
                                focusedPlaceholderColor = palette.body,
                                unfocusedPlaceholderColor = palette.body
                            )
                        )

                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp))
                                .background(if (blockCount > 0) palette.accentSoft else palette.page)
                                .padding(horizontal = 11.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Icon(Icons.Filled.AutoAwesome, null, Modifier.padding(top = 1.dp).size(16.dp), tint = palette.accent)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(statusTitle, color = palette.title, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                Text(statusDetail, color = palette.body, fontSize = 10.sp, lineHeight = 15.sp)
                            }
                        }
                        errorMessage?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp, lineHeight = 16.sp)
                        }
                    }

                    HorizontalDivider(color = palette.border)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            enabled = !importing,
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = uiBorderStroke(1.dp, palette.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.body),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 11.dp)
                        ) { Text("取消", fontSize = 12.sp) }
                        Button(
                            onClick = {
                                val bookId = targetBookId ?: return@Button
                                importing = true
                                scope.launch {
                                    try {
                                        val result = if (isChapter) vm.importChapters(bookId, text)
                                        else vm.importOutline(bookId, text)
                                        if (result == null) {
                                            errorMessage = if (isChapter) "没有解析到可导入的章节梗概内容"
                                            else "没有解析到可导入的大纲内容"
                                        } else {
                                            Toast.makeText(context, result, Toast.LENGTH_LONG).show()
                                            onDismiss()
                                        }
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (exception: Exception) {
                                        errorMessage = exception.message ?: "导入失败，请稍后重试"
                                    } finally {
                                        importing = false
                                    }
                                }
                            },
                            enabled = canImport,
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = appColors.onAccent,
                                disabledContainerColor = palette.accent.copy(alpha = 0.4f),
                                disabledContentColor = appColors.onAccent.copy(alpha = 0.8f)
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 11.dp)
                        ) {
                            Text(if (importing) "正在导入…" else "开始导入", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }

    if (showBookPicker) {
        BookPickerDialog(
            books = books,
            groups = groups,
            selectedId = targetBookId,
            onSelect = { targetBookId = it },
            onCreateBook = { vm.createBookFull(it) },
            onPickCover = { uri, cb -> scope.launch { cb(vm.pickCover(uri)) } },
            onCreateGroup = { vm.createGroupAndGet(it) },
            styleLibrary = styleLibrary,
            onRetryStyleProfiles = vm::retryStyleProfiles,
            onDismiss = { showBookPicker = false }
        )
    }
}
