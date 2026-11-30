package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.data.CompressionOutlineScopeMode
import com.lianwenqi.app.data.CompressionOutlineUpdateMode
import com.lianwenqi.app.data.CompressionSourceMode
import com.lianwenqi.app.data.VolumeCompressionConfig
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.ui.appViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class VolumeCompressionSettingsViewModel(container: AppContainer) : ViewModel() {
    private val prefs = container.prefs
    private val configRepository = container.configRepository

    val config: StateFlow<VolumeCompressionConfig> = prefs.compressionConfig.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        VolumeCompressionConfig.DEFAULT
    )

    val models: StateFlow<List<AiModel>> = configRepository.observeModels().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val nightMode: StateFlow<Boolean> = prefs.nightMode.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        false
    )

    fun update(block: (VolumeCompressionConfig) -> VolumeCompressionConfig) {
        viewModelScope.launch {
            prefs.setCompressionConfig(block(config.value).normalized())
        }
    }
}

private data class CompressionSettingsPalette(
    val page: Color,
    val card: Color,
    val title: Color,
    val body: Color,
    val accent: Color,
    val accentSoft: Color,
    val border: Color,
    val field: Color,
    val switchTrack: Color
)

private fun compressionSettingsPalette(nightMode: Boolean) = CompressionSettingsPalette(
    page = settingsPageBackground(nightMode),
    card = if (nightMode) Color(0xFF201F28) else Color.White,
    title = if (nightMode) Color(0xFFF2EFF7) else Color(0xFF202133),
    body = if (nightMode) Color(0xFFA6A1B3) else Color(0xFF70798C),
    accent = if (nightMode) Color(0xFF9F94FF) else Color(0xFF6658E8),
    accentSoft = if (nightMode) Color(0xFF302A4D) else Color(0xFFF0EFFF),
    border = if (nightMode) Color(0xFF34313F) else Color(0xFFE8EAF0),
    field = if (nightMode) Color(0xFF191820) else Color(0xFFFAFAFC),
    switchTrack = if (nightMode) Color(0xFF4A4657) else Color(0xFFD9DCE5)
)

/**
 * 分卷压缩的全局默认设置。
 *
 * 这里保存的是「以后每次压缩默认使用」的值；各压缩入口按对应流程读取配置，
 * 不会因为单次操作临时改写这里的全局默认值。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VolumeCompressionSettingsScreen(onBack: () -> Unit) {
    val vm = appViewModel { VolumeCompressionSettingsViewModel(it) }
    val config by vm.config.collectAsState()
    val models by vm.models.collectAsState()
    val nightMode by vm.nightMode.collectAsState()
    val palette = compressionSettingsPalette(nightMode)

    var modelMenu by remember { mutableStateOf(false) }
    var maxCharsText by remember(config.maxCharsPerRequest) {
        mutableStateOf(config.maxCharsPerRequest.toString())
    }
    val maxCharsValue = maxCharsText.toIntOrNull()
    val maxCharsInvalid = maxCharsValue == null || maxCharsValue !in
        VolumeCompressionConfig.MIN_MAX_CHARS_PER_REQUEST..
        VolumeCompressionConfig.MAX_MAX_CHARS_PER_REQUEST
    var outputChars by remember(config.outputChars) {
        mutableFloatStateOf(config.outputChars.toFloat())
    }
    var maxOutputTokensValue by remember(config.maxOutputTokens) {
        mutableFloatStateOf(
            config.maxOutputTokens.takeIf { it > 0 }?.toFloat()
                ?: VolumeCompressionConfig.DEFAULT_MAX_OUTPUT_TOKENS.toFloat()
        )
    }
    val selectedModel = models.firstOrNull { it.id == config.compressionModelId }
        ?: models.firstOrNull()

    Scaffold(
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "分卷压缩",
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
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CompressionIntroCard(palette)

            CompressionSectionHeader(
                title = "自动压缩流程",
                description = "此偏好值当前暂不生效；勾选未生成的卷梗概仍需手动压缩。",
                palette = palette
            )
            CompressionCard(palette) {
                CompressionSwitchRow(
                    title = "勾选卷梗概时自动压缩",
                    subtitle = "设置值会保存，但当前版本尚未接入自动触发。",
                    checked = config.autoCompressWholeVolumeSummary,
                    palette = palette,
                    onCheckedChange = {
                        vm.update { current -> current.copy(autoCompressWholeVolumeSummary = it) }
                    }
                )
            }

            CompressionSectionHeader(
                title = "默认压缩来源",
                description = "章节梗概更省 Token，章节正文更完整；选择「每次询问」时会在压缩前确认。",
                palette = palette
            )
            CompressionCard(palette) {
                CompressionSourceMode.all.forEachIndexed { index, mode ->
                    CompressionChoiceRow(
                        label = CompressionSourceMode.label(mode),
                        description = when (mode) {
                            CompressionSourceMode.SYNOPSIS -> "优先使用已有章节梗概，速度更快、输入更短。"
                            CompressionSourceMode.CONTENT -> "直接读取章节正文，适合梗概缺失或需要更多细节的情况。"
                            else -> "每次开始压缩前选择章节梗概或章节正文。"
                        },
                        selected = config.source == mode,
                        palette = palette,
                        onSelect = { vm.update { current -> current.copy(source = mode) } }
                    )
                    if (index < CompressionSourceMode.all.lastIndex) {
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            CompressionSectionHeader(
                title = "模型与请求",
                description = "设置分卷压缩使用的模型，以及单次请求的输入输出上限。",
                palette = palette
            )
            CompressionCard(palette) {
                CompressionFieldLabel("分卷压缩模型", "默认调用这个模型；列表显示模型备注名。", palette)
                Spacer(Modifier.height(9.dp))
                Box(Modifier.fillMaxWidth()) {
                    CompressionSelectField(
                        value = selectedModel?.displayName ?: "尚未配置模型",
                        enabled = models.isNotEmpty(),
                        expanded = modelMenu,
                        palette = palette,
                        onClick = { modelMenu = true }
                    )
                    DropdownMenu(
                        expanded = modelMenu,
                        onDismissRequest = { modelMenu = false },
                        modifier = Modifier.background(palette.card)
                    ) {
                        models.forEach { model ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        model.displayName,
                                        color = palette.title,
                                        fontSize = 13.sp
                                    )
                                },
                                onClick = {
                                    vm.update { current -> current.copy(compressionModelId = model.id) }
                                    modelMenu = false
                                }
                            )
                        }
                    }
                }
                if (models.isEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "还没有可用模型，请先到设置中添加模型。",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                } else if (config.compressionModelId == 0L) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "未指定时按压缩入口回退到可用模型。",
                        color = palette.body,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                }

                CompressionCardDivider(palette)
                CompressionSwitchRow(
                    title = "跟随模型的最大输出 Token",
                    subtitle = if (config.maxOutputTokens <= 0) {
                        val modelLimit = selectedModel?.maxTokens?.takeIf { it > 0 }
                        "当前：${modelLimit?.toString() ?: "不限"}"
                    } else {
                        "关闭后可单独指定压缩结果的最大输出长度。"
                    },
                    checked = config.maxOutputTokens <= 0,
                    palette = palette,
                    onCheckedChange = { followModel ->
                        vm.update { current ->
                            current.copy(
                                maxOutputTokens = if (followModel) {
                                    0
                                } else {
                                    maxOutputTokensValue.roundToInt()
                                }
                            )
                        }
                    }
                )
                if (config.maxOutputTokens > 0) {
                    Spacer(Modifier.height(8.dp))
                    CompressionSliderRow(
                        label = "最大输出 Token 数",
                        value = maxOutputTokensValue,
                        valueText = "${maxOutputTokensValue.roundToInt()} tokens",
                        valueRange = VolumeCompressionConfig.MIN_MAX_OUTPUT_TOKENS.toFloat()..
                            VolumeCompressionConfig.MAX_MAX_OUTPUT_TOKENS.toFloat(),
                        steps = (VolumeCompressionConfig.MAX_MAX_OUTPUT_TOKENS -
                            VolumeCompressionConfig.MIN_MAX_OUTPUT_TOKENS) / 256 - 1,
                        palette = palette,
                        onValueChange = { maxOutputTokensValue = it },
                        onValueChangeFinished = {
                            val value = maxOutputTokensValue.roundToInt().coerceIn(
                                VolumeCompressionConfig.MIN_MAX_OUTPUT_TOKENS,
                                VolumeCompressionConfig.MAX_MAX_OUTPUT_TOKENS
                            )
                            maxOutputTokensValue = value.toFloat()
                            vm.update { current -> current.copy(maxOutputTokens = value) }
                        }
                    )
                }

                CompressionCardDivider(palette)
                CompressionFieldLabel(
                    "每次最大提交字符数",
                    "单次请求最多提交的字符数；超出的章节会自动分批或无损切片。",
                    palette
                )
                Spacer(Modifier.height(9.dp))
                OutlinedTextField(
                    value = maxCharsText,
                    onValueChange = { input ->
                        val digits = input.filter { it.isDigit() }.take(6)
                        maxCharsText = digits
                        digits.toIntOrNull()?.let { value ->
                            if (
                                value >= VolumeCompressionConfig.MIN_MAX_CHARS_PER_REQUEST &&
                                value <= VolumeCompressionConfig.MAX_MAX_CHARS_PER_REQUEST
                            ) {
                                vm.update { current -> current.copy(maxCharsPerRequest = value) }
                            }
                        }
                    },
                    label = { Text("字符数", fontSize = 12.sp) },
                    placeholder = { Text("默认 ${VolumeCompressionConfig.DEFAULT_MAX_CHARS_PER_REQUEST}") },
                    isError = maxCharsInvalid,
                    supportingText = {
                        Text(
                            if (maxCharsInvalid) {
                                "请输入 ${VolumeCompressionConfig.MIN_MAX_CHARS_PER_REQUEST}–${VolumeCompressionConfig.MAX_MAX_CHARS_PER_REQUEST} 之间的字符数；当前值未保存。"
                            } else {
                                "有效范围：${VolumeCompressionConfig.MIN_MAX_CHARS_PER_REQUEST}–${VolumeCompressionConfig.MAX_MAX_CHARS_PER_REQUEST} 字符。"
                            },
                            fontSize = 10.sp,
                            lineHeight = 14.sp
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = palette.title,
                        unfocusedTextColor = palette.title,
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.border,
                        focusedLabelColor = palette.accent,
                        unfocusedLabelColor = palette.body,
                        cursorColor = palette.accent,
                        focusedContainerColor = palette.field,
                        unfocusedContainerColor = palette.field
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            CompressionSectionHeader(
                title = "输出篇幅",
                description = "最终卷梗概的目标字数（500–10000 字）；实际输出仍受模型 Token 限制。",
                palette = palette
            )
            CompressionCard(palette) {
                CompressionSliderRow(
                    label = "目标输出字数",
                    value = outputChars,
                    valueText = "${outputChars.roundToInt()} 字",
                    valueRange = VolumeCompressionConfig.MIN_OUTPUT_CHARS.toFloat()..
                        VolumeCompressionConfig.MAX_OUTPUT_CHARS.toFloat(),
                    steps = (VolumeCompressionConfig.MAX_OUTPUT_CHARS -
                        VolumeCompressionConfig.MIN_OUTPUT_CHARS) / 100 - 1,
                    palette = palette,
                    onValueChange = { outputChars = it },
                    onValueChangeFinished = {
                        val value = ((outputChars / 100f).roundToInt() * 100).coerceIn(
                            VolumeCompressionConfig.MIN_OUTPUT_CHARS,
                            VolumeCompressionConfig.MAX_OUTPUT_CHARS
                        )
                        outputChars = value.toFloat()
                        vm.update { current -> current.copy(outputChars = value) }
                    }
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "字数越大，整合结果越完整，但消耗的 Token 也会增加。",
                    color = palette.body,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
            }

            CompressionSectionHeader(
                title = "大纲联动",
                description = "压缩完成后可让模型根据卷梗概更新书籍大纲。关闭只影响大纲，不影响压缩本身。",
                palette = palette
            )
            CompressionCard(palette) {
                listOf(
                    CompressionOutlineUpdateMode.ON,
                    CompressionOutlineUpdateMode.ASK,
                    CompressionOutlineUpdateMode.OFF
                ).forEachIndexed { index, mode ->
                    CompressionChoiceRow(
                        label = CompressionOutlineUpdateMode.label(mode),
                        description = when (mode) {
                            CompressionOutlineUpdateMode.ON ->
                                "确认卷梗概后分析并自动应用可安全更新的内容，其余差异仍需确认。"
                            CompressionOutlineUpdateMode.ASK ->
                                "确认卷梗概后分析并展示差异，由你确认后更新。"
                            else -> "只生成卷梗概，不发起任何大纲更新请求。"
                        },
                        selected = config.outlineUpdateMode == mode,
                        palette = palette,
                        onSelect = { vm.update { current -> current.copy(outlineUpdateMode = mode) } }
                    )
                    if (index < 2) {
                        Spacer(Modifier.height(8.dp))
                    }
                }

                CompressionCardDivider(palette)
                CompressionFieldLabel(
                    "大纲更新范围",
                    "选择更新整本书，或只更新在大纲中标记为「可更新」的条目。",
                    palette
                )
                Spacer(Modifier.height(9.dp))
                CompressionOutlineScopeMode.all.forEachIndexed { index, mode ->
                    CompressionChoiceRow(
                        label = CompressionOutlineScopeMode.label(mode),
                        description = if (mode == CompressionOutlineScopeMode.WHOLE_BOOK) {
                            "将本次卷梗概带来的变化应用到全部大纲。"
                        } else {
                            "仅应用到长按标记为「可更新」的条目。"
                        },
                        selected = config.outlineScopeMode == mode,
                        enabled = config.outlineUpdateEnabled,
                        palette = palette,
                        onSelect = { vm.update { current -> current.copy(outlineScopeMode = mode) } }
                    )
                    if (index < CompressionOutlineScopeMode.all.lastIndex) {
                        Spacer(Modifier.height(8.dp))
                    }
                }
                if (!config.outlineUpdateEnabled) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "大纲更新已关闭：范围选择仍会保存，但本次不会改动大纲。",
                        color = palette.body,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun CompressionIntroCard(palette: CompressionSettingsPalette) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(2.dp, shape)
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .padding(horizontal = 15.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(palette.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.AutoAwesome,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(23.dp)
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("整卷梗概压缩", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "设置后续分卷压缩使用的默认参数，实际任务会按当前配置执行。",
                color = palette.body,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.accentSoft)
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Text("全局默认", color = palette.accent, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun CompressionSectionHeader(
    title: String,
    description: String,
    palette: CompressionSettingsPalette
) {
    Column(
        modifier = Modifier.padding(start = 4.dp, end = 4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(title, color = palette.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(description, color = palette.body, fontSize = 11.sp, lineHeight = 15.sp)
    }
}

@Composable
private fun CompressionCard(
    palette: CompressionSettingsPalette,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(2.dp, shape)
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .padding(horizontal = 15.dp, vertical = 14.dp),
        content = content
    )
}

@Composable
private fun CompressionFieldLabel(
    title: String,
    subtitle: String,
    palette: CompressionSettingsPalette
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(subtitle, color = palette.body, fontSize = 10.sp, lineHeight = 14.sp)
    }
}

@Composable
private fun CompressionCardDivider(palette: CompressionSettingsPalette) {
    Spacer(Modifier.height(14.dp))
    HorizontalDivider(color = palette.border)
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun CompressionSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    palette: CompressionSettingsPalette,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(title, color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = palette.body, fontSize = 10.sp, lineHeight = 14.sp)
        }
        Spacer(Modifier.width(10.dp))
        SettingsSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            label = title,
            checkedTrackColor = palette.accent
        )
    }
}

@Composable
private fun CompressionChoiceRow(
    label: String,
    description: String,
    selected: Boolean,
    palette: CompressionSettingsPalette,
    onSelect: () -> Unit,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(11.dp)
    val background = when {
        !enabled -> Color.Transparent
        selected -> palette.accentSoft
        else -> Color.Transparent
    }
    val borderColor = when {
        !enabled -> palette.border.copy(alpha = 0.55f)
        selected -> palette.accent.copy(alpha = 0.6f)
        else -> palette.border
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .border(1.dp, borderColor, shape)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onSelect
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            colors = RadioButtonDefaults.colors(
                selectedColor = palette.accent,
                unselectedColor = palette.body,
                disabledSelectedColor = palette.body.copy(alpha = 0.6f),
                disabledUnselectedColor = palette.body.copy(alpha = 0.45f)
            )
        )
        Spacer(Modifier.width(5.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                label,
                color = if (enabled) palette.title else palette.body,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
            Text(
                description,
                color = palette.body,
                fontSize = 10.sp,
                lineHeight = 14.sp
            )
        }
    }
}

@Composable
private fun CompressionSelectField(
    value: String,
    enabled: Boolean,
    expanded: Boolean,
    palette: CompressionSettingsPalette,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(11.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (enabled) palette.field else palette.border.copy(alpha = 0.35f))
            .border(1.dp, palette.border, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            value,
            modifier = Modifier.weight(1f),
            color = if (enabled) palette.title else palette.body,
            fontSize = 13.sp,
            maxLines = 1
        )
        Icon(
            imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = if (expanded) "收起模型列表" else "展开模型列表",
            tint = palette.body,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun CompressionSliderRow(
    label: String,
    value: Float,
    valueText: String,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    palette: CompressionSettingsPalette,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                modifier = Modifier.weight(1f),
                color = palette.body,
                fontSize = 11.sp
            )
            Text(
                valueText,
                color = palette.accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished,
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.border
            ),
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = label
                    stateDescription = valueText
                }
        )
    }
}
