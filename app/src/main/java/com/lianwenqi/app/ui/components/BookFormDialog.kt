package com.lianwenqi.app.ui.components

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.R
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.ProviderKey
import com.lianwenqi.app.data.style.StyleLibraryState
import com.lianwenqi.app.ui.screens.ShelfCreateGroupDialog

/** 「新建 / 编辑书籍」表单提交的结果 */
data class BookFormResult(
    val title: String,
    val intro: String,
    val coverPath: String?,
    val coverColor: Int,
    val volumePrefix: String,
    val chapterPrefix: String,
    /** 所属分组 id，null 表示不分组 */
    val groupId: Long?,
    /** 绑定的文风档案 id；0 表示不使用文风 */
    val styleId: Long = 0,
    /** 绑定的 AI 模型 id；0 表示不绑定 */
    val aiModelId: Long = 0,
    /** 封面装饰符号；null 表示按书籍自动轮换 */
    val coverGlyph: String? = null,
    /** 封面底部英文；空串表示不显示 */
    val coverEnglish: String = "LIANWENLU",
    /** 封面书名显示方式：0 完整书名，1 前 4 个字 */
    val coverTitleMode: Int = 0
)


/** 可选封面图标 */
private val CoverGlyphOptions = listOf("✦", "❖", "✵", "♛", "❀", "◇", "☯", "⌘", "☾")

/**
 * 新建 / 编辑书籍的完整表单弹窗（书名、简介、封面、分组、标题前缀）。
 * [initial] 非空时为编辑模式，各字段预填该书现有值。
 *
 * 视觉按「添加书籍」设计稿还原：381 宽画布等比缩放，顶部栏 + 可滚动表单 + 底部操作栏。
 */
@Composable
fun BookFormDialog(
    dialogTitle: String,
    initial: Book?,
    groups: List<BookGroup>,
    /** 非 null 时展示「文风绑定」选择项；新建与编辑书籍均传入 */
    styleLibrary: StyleLibraryState? = null,
    aiModels: List<AiModel> = emptyList(),
    aiProviders: List<Provider> = emptyList(),
    aiProviderKeys: List<ProviderKey> = emptyList(),
    onRetryStyleProfiles: () -> Unit = {},
    onPickCover: (Uri, (String?) -> Unit) -> Unit,
    /** 现场新建分组，返回新分组 id（创建后自动选中） */
    onCreateGroup: suspend (String) -> Long,
    onConfirm: (BookFormResult) -> Unit,
    onDismiss: () -> Unit,
    /** 仅新建时使用的默认分组；编辑模式始终保留原书分组（含未分组）。 */
    defaultGroupId: Long? = null
) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var intro by remember { mutableStateOf(initial?.intro ?: "") }
    var coverPath by remember { mutableStateOf(initial?.coverPath) }
    var color by remember { mutableStateOf(initial?.coverColor ?: CoverColors[3]) }
    var volumePrefix by remember { mutableStateOf(initial?.volumePrefix ?: "第%n卷") }
    var chapterPrefix by remember { mutableStateOf(initial?.chapterPrefix ?: "第%n章") }
    var groupId by remember {
        mutableStateOf(if (initial != null) initial.groupId else defaultGroupId?.takeIf { id -> groups.any { it.id == id } })
    }
    var styleId by remember { mutableStateOf(initial?.styleId ?: 0L) }
    var aiModelId by remember { mutableStateOf(initial?.aiModelId ?: 0L) }
    var coverGlyph by remember {
        mutableStateOf(initial?.coverGlyph ?: if (initial == null) "☾" else null)
    }
    var coverEnglish by remember { mutableStateOf(initial?.coverEnglish ?: "LIANWENLU") }
    var coverTitleMode by remember { mutableStateOf(initial?.coverTitleMode ?: 0) }
    var designExpanded by remember { mutableStateOf(false) }
    var showStylePicker by remember { mutableStateOf(false) }
    var showAiModelPicker by remember { mutableStateOf(false) }
    var showGroupMenu by remember { mutableStateOf(false) }
    // 现场新建分组：输入框非 null 时展示
    var newGroupName by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> uri?.let { onPickCover(it) { path -> coverPath = path } } }

    val selectedStyle = styleLibrary?.rows?.firstOrNull { it.profile.id == styleId }
    val groupName = groups.firstOrNull { it.id == groupId }?.name ?: "不分组"
    val styleName = when {
        styleId == 0L -> "不绑定"
        selectedStyle != null -> selectedStyle.profile.name
        else -> "已失效，请重新选择"
    }
    val selectedAiModel = aiModels.firstOrNull { it.id == aiModelId }
    val aiModelName = when {
        aiModelId == 0L -> "不绑定"
        selectedAiModel != null -> selectedAiModel.displayName
        else -> "已失效，请重新选择"
    }
    val sortedAiModels = remember(aiModels, aiProviders) {
        aiModels.sortedWith(
            compareBy<AiModel> { model -> aiProviders.firstOrNull { it.id == model.providerId }?.name.orEmpty() }
                .thenBy { it.displayName.lowercase() }
                .thenBy { it.name.lowercase() }
                .thenBy { it.id }
        )
    }

    // 先扣除安全区域、键盘和外边距，再限制卡片高度，避免长表单把底部操作栏挤出屏幕。
    CenteredDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(minOf(720.dp, maxHeight * 0.9f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { },
            shape = RoundedCornerShape(14.dp),
            color = overlayColor(appColors.surface),
            border = uiBorderStroke(1.dp, appColors.divider),
            shadowElevation = surfaceElevation(16.dp)
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val s = (maxWidth.value / 381f).coerceIn(0.9f, 1.5f)
                Column(Modifier.fillMaxSize()) {
                    // ---- 顶部栏 ----
                    Box(Modifier.fillMaxWidth().height((79 * s).dp)) {
                        Image(
                            painter = painterResource(R.drawable.ic_addbook),
                            contentDescription = null,
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(appColors.accent),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .offset(x = (15 * s).dp, y = (19 * s).dp)
                                .size((48 * s).dp).background(appColors.accentSoft, RoundedCornerShape(32))
                        )
                        Column(
                            Modifier
                                .align(Alignment.TopStart)
                                .offset(x = (73 * s).dp, y = (17 * s).dp)
                        ) {
                            Text(
                                dialogTitle,
                                fontSize = (21 * s).sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.text,
                                style = TextStyle(fontFeatureSettings = "locl")
                            )
                            Spacer(Modifier.height((4 * s).dp))
                            Text(
                                if (initial == null) "创作一本新的作品" else "修改这本作品的信息",
                                fontSize = (10 * s).sp,
                                color = appColors.muted
                            )
                        }
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(appColors.divider)
                        )
                    }

                    // ---- 可滚动表单：仅占标题栏和操作栏之间的剩余高度 ----
                    Column(
                        Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = (17 * s).dp)
                    ) {
                        Spacer(Modifier.height((12 * s).dp))
                        SectionHeader("书籍封面", s)
                        Spacer(Modifier.height((12 * s).dp))
                        CoverCard(
                            s = s,
                            preview = Book(
                                title = title.ifBlank { "未命名" },
                                coverPath = coverPath,
                                coverColor = color,
                                coverGlyph = coverGlyph,
                                coverEnglish = coverEnglish,
                                coverTitleMode = coverTitleMode
                            ),
                            onPick = { picker.launch("image/*") },
                            onReset = { coverPath = null }
                        )
                        Spacer(Modifier.height((12 * s).dp))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(appColors.divider))
                        CollapseRow(
                            s = s,
                            expanded = designExpanded,
                            onToggle = { designExpanded = !designExpanded }
                        )
                        Box(Modifier.fillMaxWidth().height(1.dp).background(appColors.divider))
                        if (designExpanded) {
                            Spacer(Modifier.height((15 * s).dp))
                            FieldLabel("封面配色", s)
                            Spacer(Modifier.height((10 * s).dp))
                            Row(horizontalArrangement = Arrangement.spacedBy((7 * s).dp)) {
                                CoverColors.forEach { c ->
                                    CoverSwatch(c, c == color, s) { color = c }
                                }
                            }

                            Spacer(Modifier.height((14 * s).dp))
                            FieldLabel("封面图标", s)
                            Spacer(Modifier.height((10 * s).dp))
                            GlyphGrid(s = s, selected = coverGlyph, onSelect = { coverGlyph = it })

                            Spacer(Modifier.height((15 * s).dp))
                            FieldLabel("封面英文", s)
                            Spacer(Modifier.height((6 * s).dp))
                            FormInput(
                                value = coverEnglish,
                                onValueChange = { coverEnglish = it },
                                placeholder = "Lianwenlu",
                                singleLine = true,
                                s = s
                            )

                            Spacer(Modifier.height((14 * s).dp))
                            FieldLabel("封面显示文字", s)
                            Spacer(Modifier.height((8 * s).dp))
                            Row(horizontalArrangement = Arrangement.spacedBy((12 * s).dp)) {
                                SegmentButton(
                                    text = "完整书名",
                                    selected = coverTitleMode == 0,
                                    modifier = Modifier.weight(1f),
                                    s = s
                                ) { coverTitleMode = 0 }
                                SegmentButton(
                                    text = "书名前几个字",
                                    selected = coverTitleMode == 1,
                                    modifier = Modifier.weight(1f),
                                    s = s
                                ) { coverTitleMode = 1 }
                            }
                        }

                        Spacer(Modifier.height((20 * s).dp))
                        SectionHeader("基本信息", s)
                        Spacer(Modifier.height((8 * s).dp))
                        FieldLabel("书名", s)
                        Spacer(Modifier.height((6 * s).dp))
                        FormInput(
                            value = title,
                            onValueChange = { title = it },
                            placeholder = "请输入书籍名",
                            singleLine = true,
                            s = s
                        )

                        Spacer(Modifier.height((12 * s).dp))
                        FieldLabel("简介", s)
                        Spacer(Modifier.height((6 * s).dp))
                        FormInput(
                            value = intro,
                            onValueChange = { intro = it },
                            placeholder = "请输入本书简介",
                            singleLine = false,
                            heightDp = 76f,
                            s = s
                        )

                        Spacer(Modifier.height((16 * s).dp))
                        Row(horizontalArrangement = Arrangement.spacedBy((13 * s).dp)) {
                            Column(Modifier.weight(1f)) {
                                FieldLabel("所属分组", s)
                                Spacer(Modifier.height((6 * s).dp))
                                BoxWithConstraints(Modifier.fillMaxWidth()) {
                                    SelectBox(
                                        text = groupName,
                                        s = s,
                                        expanded = showGroupMenu,
                                        valueColor = if (groupId == null) appColors.muted else appColors.text
                                    ) { showGroupMenu = true }
                                    // 沿用书架分组筛选的紧凑白底菜单，宽度与当前字段对齐。
                                    DropdownMenu(
                                        expanded = showGroupMenu,
                                        onDismissRequest = { showGroupMenu = false },
                                        modifier = Modifier
                                            .width(maxWidth)
                                            .heightIn(max = (240 * s).dp),
                                        offset = DpOffset(0.dp, (8 * s).dp),
                                        shape = RoundedCornerShape((10 * s).dp),
                                        border = uiBorderStroke(1.dp, appColors.divider),
                                        containerColor = overlayColor(appColors.surface),
                                        tonalElevation = 0.dp,
                                        shadowElevation = surfaceElevation(8.dp)
                                    ) {
                                        GroupMenuItem(
                                            text = "不分组",
                                            selected = groupId == null,
                                            s = s,
                                            onClick = {
                                                groupId = null
                                                showGroupMenu = false
                                            }
                                        )
                                        groups.forEach { g ->
                                            HorizontalDivider(color = appColors.divider)
                                            GroupMenuItem(
                                                text = g.name,
                                                selected = groupId == g.id,
                                                s = s,
                                                onClick = {
                                                    groupId = g.id
                                                    showGroupMenu = false
                                                }
                                            )
                                        }
                                        HorizontalDivider(color = appColors.divider)
                                        GroupMenuItem(
                                            text = "＋ 新建分组",
                                            action = true,
                                            s = s,
                                            onClick = {
                                                showGroupMenu = false
                                                newGroupName = ""
                                            }
                                        )
                                    }
                                }
                            }
                            if (styleLibrary != null) {
                                Column(Modifier.weight(1f)) {
                                    FieldLabel("文风绑定", s)
                                    Spacer(Modifier.height((6 * s).dp))
                                    SelectBox(
                                        text = styleName,
                                        s = s,
                                        expanded = showStylePicker,
                                        valueColor = if (selectedStyle == null) appColors.muted else appColors.text
                                    ) { showStylePicker = true }
                                }
                            }
                        }

                        Spacer(Modifier.height((14 * s).dp))
                        FieldLabel("绑定 AI", s)
                        Spacer(Modifier.height((6 * s).dp))
                        SelectBox(aiModelName, s) { showAiModelPicker = !showAiModelPicker }
                        if (showAiModelPicker) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = (220 * s).dp)
                                    .clip(RoundedCornerShape((10 * s).dp))
                                    .background(appColors.surface)
                                    .uiBorder(1.dp, appColors.divider, RoundedCornerShape((10 * s).dp))
                                    .verticalScroll(rememberScrollState())
                            ) {
                                ModelOptionRow(
                                    title = "不绑定",
                                    subtitle = "沿用当前选择的模型",
                                    selected = aiModelId == 0L,
                                    s = s,
                                    onClick = {
                                        aiModelId = 0L
                                        showAiModelPicker = false
                                    }
                                )
                                if (sortedAiModels.isEmpty()) {
                                    HorizontalDivider(color = appColors.divider)
                                    Text(
                                        "暂无可用模型，请先在设置中添加模型",
                                        modifier = Modifier.padding(horizontal = (12 * s).dp, vertical = (12 * s).dp),
                                        fontSize = (10 * s).sp,
                                        color = appColors.muted
                                    )
                                } else {
                                    sortedAiModels.forEach { model ->
                                        HorizontalDivider(color = appColors.divider)
                                        val providerName = aiProviders.firstOrNull { it.id == model.providerId }?.name
                                            ?: "未知供应商"
                                        val keyName = aiProviderKeys.firstOrNull { it.id == model.providerKeyId }?.name
                                        val subtitle = buildList {
                                            add(providerName)
                                            if (!keyName.isNullOrBlank()) add(keyName)
                                            if (model.displayName != model.name) add(model.name)
                                        }.joinToString(" · ")
                                        ModelOptionRow(
                                            title = model.displayName,
                                            subtitle = subtitle,
                                            selected = model.id == aiModelId,
                                            s = s,
                                            onClick = {
                                                aiModelId = model.id
                                                showAiModelPicker = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height((20 * s).dp))
                        SectionHeader("标题前缀", s)
                        Spacer(Modifier.height((8 * s).dp))
                        FieldLabel("分卷", s)
                        Spacer(Modifier.height((6 * s).dp))
                        FormInput(
                            value = volumePrefix,
                            onValueChange = { volumePrefix = it },
                            placeholder = "第%n卷",
                            singleLine = true,
                            s = s
                        )
                        Spacer(Modifier.height((12 * s).dp))
                        FieldLabel("章节", s)
                        Spacer(Modifier.height((6 * s).dp))
                        FormInput(
                            value = chapterPrefix,
                            onValueChange = { chapterPrefix = it },
                            placeholder = "第%n章",
                            singleLine = true,
                            s = s
                        )
                        Spacer(Modifier.height((10 * s).dp))
                        Text(
                            "新建分卷/章节时自动顺延编号；%n阿拉伯数字，%N中文数字",
                            fontSize = (11 * s).sp,
                            color = appColors.muted,
                            lineHeight = (16 * s).sp
                        )
                        Spacer(Modifier.height((24 * s).dp))
                    }

                    // ---- 底部操作栏 ----
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                start = (10 * s).dp,
                                end = (10 * s).dp,
                                top = (12 * s).dp,
                                bottom = (12 * s).dp
                            ),
                        horizontalArrangement = Arrangement.spacedBy((11 * s).dp)
                    ) {
                        Box(
                            Modifier
                                .weight(1f)
                                .height((43 * s).dp)
                                .clip(RoundedCornerShape((13 * s).dp))
                                .background(appColors.surface)
                                .uiBorder(1.dp, appColors.divider, RoundedCornerShape((13 * s).dp))
                                .clickable { onDismiss() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "取消",
                                fontSize = (12 * s).sp,
                                color = appColors.muted
                            )
                        }
                        val confirmShape = RoundedCornerShape((13 * s).dp)
                        Row(
                            Modifier
                                .weight(1f)
                                .height((44 * s).dp)
                                .shadow(
                                    elevation = (7 * s).dp,
                                    shape = confirmShape,
                                    ambientColor = appColors.accent.copy(alpha = 0.5f),
                                    spotColor = appColors.accent.copy(alpha = 0.5f)
                                )
                                .clip(confirmShape)
                                .background(appColors.accent)
                                .clickable(enabled = title.isNotBlank()) {
                                    if (title.isNotBlank()) {
                                        onConfirm(
                                            BookFormResult(
                                                title = title.trim(),
                                                intro = intro.trim(),
                                                coverPath = coverPath,
                                                coverColor = color,
                                                volumePrefix = volumePrefix.ifBlank { "第%n卷" },
                                                chapterPrefix = chapterPrefix.ifBlank { "第%n章" },
                                                groupId = groupId,
                                                styleId = styleId,
                                                aiModelId = aiModelId,
                                                coverGlyph = coverGlyph,
                                                coverEnglish = coverEnglish,
                                                coverTitleMode = coverTitleMode
                                            )
                                        )
                                    }
                                },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (initial == null) "添加书籍" else "保存",
                                fontSize = (12 * s).sp,
                                color = appColors.onAccent
                            )
                            Spacer(Modifier.width((10 * s).dp))
                            Text(
                                "→",
                                fontSize = (14 * s).sp,
                                color = appColors.onAccent
                            )
                        }
                    }
                }
            }
        }
    }

    // 现场新建分组：使用书架统一弹窗，创建后自动选中新分组
    newGroupName?.let {
        ShelfCreateGroupDialog(
            night = false,
            onDismiss = { newGroupName = null },
            onCreate = onCreateGroup,
            onCreated = { groupId = it; newGroupName = null }
        )
    }

    // 文风档案选择：取消时不改变原有选择
    val library = styleLibrary
    if (showStylePicker && library != null) {
        StyleProfilePickerDialog(
            state = library,
            selectedId = styleId,
            onRetry = onRetryStyleProfiles,
            onConfirm = {
                styleId = it
                showStylePicker = false
            },
            onDismiss = { showStylePicker = false }
        )
    }
}

// ---------------- 设计稿小组件 ----------------

/** 小节标题：左侧紫色竖条 + 12sp 深色标题 */
@Composable
private fun SectionHeader(text: String, s: Float) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(width = (3 * s).dp, height = (12 * s).dp)
                .clip(RoundedCornerShape((2 * s).dp))
                .background(appColors.accent)
        )
        Spacer(Modifier.width((7 * s).dp))
        Text(
            text,
            fontSize = (12 * s).sp,
            fontWeight = FontWeight.Medium,
            color = appColors.text
        )
    }
}

/** 表单字段标签 */
@Composable
private fun FieldLabel(text: String, s: Float) {
    Text(text, fontSize = (11 * s).sp, color = appColors.muted)
}

/** 封面卡片：预览、说明、选择封面、恢复默认 */
@Composable
private fun CoverCard(
    s: Float,
    preview: Book,
    onPick: () -> Unit,
    onReset: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height((165 * s).dp)
            .clip(RoundedCornerShape((15 * s).dp))
            .background(appColors.page)
            .uiBorder(1.dp, appColors.divider, RoundedCornerShape((15 * s).dp))
            .padding(horizontal = (14 * s).dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BookCover(
            book = preview,
            modifier = Modifier
                .width((105 * s).dp)
                .height((136 * s).dp),
            cornerRadius = (10 * s).dp,
            titleSize = (11 * s).toInt().coerceAtLeast(6)
        )
        Spacer(Modifier.width((12 * s).dp))
        Column(Modifier.height((136 * s).dp)) {
            Text(
                "为您的作品选择封面",
                fontSize = (12 * s).sp,
                color = appColors.text
            )
            Spacer(Modifier.height((8 * s).dp))
            Text(
                "上传一张图片作为封面，或者使用下方设计工具，打造专属书籍封面",
                fontSize = (11 * s).sp,
                color = appColors.muted,
                lineHeight = (16 * s).sp
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width((82 * s).dp)
                        .height((33 * s).dp)
                        .clip(RoundedCornerShape((10 * s).dp))
                        .background(appColors.accentSoft)
                        .border(1.dp, appColors.accentSoft, RoundedCornerShape((10 * s).dp))
                        .clickable { onPick() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("+ 选择封面", fontSize = (11 * s).sp, color = appColors.accent)
                }
                Spacer(Modifier.width((18 * s).dp))
                Text(
                    "恢复默认",
                    fontSize = (10 * s).sp,
                    color = appColors.muted,
                    modifier = Modifier.clickable { onReset() }
                )
            }
        }
    }
}

/** 「收起封面设计」可折叠行 */
@Composable
private fun CollapseRow(s: Float, expanded: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height((32 * s).dp)
            .clickable { onToggle() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("✦", fontSize = (10 * s).sp, color = appColors.muted)
        Spacer(Modifier.width((10 * s).dp))
        Text(
            if (expanded) "收起封面设计" else "展开封面设计",
            fontSize = (11 * s).sp,
            color = appColors.muted
        )
    }
}

/** 封面配色圆点 */
@Composable
private fun CoverSwatch(color: Int, selected: Boolean, s: Float, onClick: () -> Unit) {
    val base = Color(color)
    Box(
        Modifier
            .size((33 * s).dp)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(lerp(base, Color.White, 0.24f), lerp(base, Color.Black, 0.28f))
                )
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) appColors.accent else appColors.divider.decorativeBorder(),
                shape = CircleShape
            )
            .clickable { onClick() }
    )
}

/** 封面图标 5 + 4 宫格 */
@Composable
private fun GlyphGrid(s: Float, selected: String?, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy((8 * s).dp)) {
        CoverGlyphOptions.chunked(5).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy((8 * s).dp)) {
                row.forEach { g ->
                    Box(
                        Modifier
                            .size((37 * s).dp)
                            .clip(RoundedCornerShape((10 * s).dp))
                            .background(appColors.surface)
                            .border(
                                width = 1.dp,
                                color = if (g == selected) appColors.accent else appColors.divider.decorativeBorder(),
                                shape = RoundedCornerShape((10 * s).dp)
                            )
                            .clickable { onSelect(g) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(g, fontSize = (20 * s).sp, color = appColors.text)
                    }
                }
            }
        }
    }
}

/** 封面显示文字二选一按钮 */
@Composable
private fun SegmentButton(
    text: String,
    selected: Boolean,
    modifier: Modifier,
    s: Float,
    onClick: () -> Unit
) {
    Box(
        modifier
            .height((33 * s).dp)
            .clip(RoundedCornerShape((10 * s).dp))
            .background(if (selected) appColors.accentSoft else appColors.surface)
            .border(
                width = 1.dp,
                color = if (selected) appColors.accentSoft else appColors.divider.decorativeBorder(),
                shape = RoundedCornerShape((10 * s).dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = (11 * s).sp,
            color = if (selected) appColors.accent else appColors.muted
        )
    }
}

/** 通用输入框（单行 / 多行） */
@Composable
private fun FormInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean,
    s: Float,
    heightDp: Float = 39f
) {
    val shape = RoundedCornerShape((10 * s).dp)
    val inputTextStyle = TextStyle(
        fontSize = (11 * s).sp,
        lineHeight = (16 * s).sp,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None
        ),
        color = appColors.text,
        platformStyle = PlatformTextStyle(includeFontPadding = false)
    )
    val textAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
    Box(
        Modifier
            .fillMaxWidth()
            .height((heightDp * s).dp)
            .clip(shape)
            .background(appColors.surface)
            .uiBorder(1.dp, appColors.divider, shape)
            .padding(horizontal = (14 * s).dp, vertical = (10 * s).dp),
        contentAlignment = textAlignment
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = inputTextStyle,
            cursorBrush = SolidColor(appColors.accent),
            modifier = Modifier.revealOnIme().fillMaxWidth(),
            decorationBox = { inner ->
                // 提示与编辑内容共用行高、字体度量和对齐容器。
                Box(Modifier.fillMaxWidth(), contentAlignment = textAlignment) {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            style = inputTextStyle.copy(color = appColors.muted),
                            maxLines = if (singleLine) 1 else 4
                        )
                    }
                    inner()
                }
            }
        )
    }
}

/** AI 模型选择项：主标题显示模型名，副标题显示供应商 / 密钥以区分同名模型。 */
@Composable
private fun ModelOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    s: Float,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = (12 * s).dp, vertical = (9 * s).dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = (11 * s).sp,
                color = if (selected) appColors.accent else appColors.text,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                fontSize = (9 * s).sp,
                color = appColors.muted,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
        if (selected) {
            Icon(Icons.Filled.Check, "已选择", Modifier.size((14 * s).dp), tint = appColors.accent)
        }
    }
}

/** 与书架分组筛选一致的紧凑菜单行，补充当前选中标记。 */
@Composable
private fun GroupMenuItem(
    text: String,
    s: Float,
    selected: Boolean = false,
    action: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height((34 * s).dp)
            .clickable(onClick = onClick)
            .padding(horizontal = (15 * s).dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            color = if (selected || action) appColors.accent else appColors.text,
            fontSize = (12 * s).sp,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        if (selected) {
            Spacer(Modifier.width((6 * s).dp))
            Icon(Icons.Filled.Check, "已选择", Modifier.size((14 * s).dp), tint = appColors.accent)
        }
    }
}

/** 下拉选择框（分组 / 文风 / AI 模型） */
@Composable
private fun SelectBox(
    text: String,
    s: Float,
    expanded: Boolean = false,
    valueColor: Color = appColors.muted,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape((10 * s).dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height((39 * s).dp)
            .clip(shape)
            .background(appColors.surface)
            .border(1.dp, if (expanded) appColors.accentSoft else appColors.divider.decorativeBorder(), shape)
            .clickable { onClick() }
            .padding(horizontal = (14 * s).dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            fontSize = (11 * s).sp,
            color = valueColor,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Start
        )
        Text(
            if (expanded) "▴" else "▾",
            fontSize = (10 * s).sp,
            color = if (expanded) appColors.accent else appColors.muted
        )
    }
}
