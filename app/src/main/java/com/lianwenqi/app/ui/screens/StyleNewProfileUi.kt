package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.data.style.StyleAnalysisDraft
import com.lianwenqi.app.data.style.StyleSample
import com.lianwenqi.app.data.style.StyleSampleSampler
import com.lianwenqi.app.data.style.StyleSampleStatus

/** 仅承载展示和交互回调；导入、模型调用与保存继续由原 ViewModel 负责。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StyleNewProfilePage(
    samples: List<StyleSample>,
    processing: Boolean,
    currentName: String?,
    models: List<AiModel>,
    providers: List<Provider>,
    selectedModelId: Long,
    phase: StyleAnalysisPhase,
    draft: StyleAnalysisDraft?,
    profileName: String,
    onBack: () -> Unit,
    onImport: () -> Unit,
    onPreview: (String) -> Unit,
    onRemove: (String) -> Unit,
    onSelectModel: (Long) -> Unit,
    onStartAnalysis: () -> Unit,
    onCancelAnalysis: () -> Unit,
    onResetAnalysis: () -> Unit,
    onProfileNameChange: (String) -> Unit,
    onSaveProfile: () -> Unit,
    onShowDetail: () -> Unit,
    onBackToList: () -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    val usable = samples.filter { it.isUsable }
    val usableChars = usable.sumOf { it.charCount }
    val analyzing = phase == StyleAnalysisPhase.Analyzing
    val saving = phase == StyleAnalysisPhase.Saving
    val locked = analyzing || saving
    val hasModel = models.any { it.id == selectedModelId }
    val canAnalyze = usable.isNotEmpty() && hasModel && !processing
    val hasResult = draft != null && (phase == StyleAnalysisPhase.ReadyToSave || saving ||
        phase is StyleAnalysisPhase.SaveFailed)

    Scaffold(
        modifier = Modifier.imePadding().testTag("style-new-profile-page"),
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = {
                    Text("新建文风档案", color = palette.title, fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = palette.title)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.page, scrolledContainerColor = palette.page
                )
            )
        },
        bottomBar = {
            NewStyleActionBar(
                phase = phase, palette = palette, canAnalyze = canAnalyze,
                canSave = hasResult && profileName.trim().isNotEmpty() &&
                    profileName.trim().length <= StyleProfile.MAX_NAME_LENGTH,
                hint = when {
                    phase is StyleAnalysisPhase.Saved -> "可在文风管理中查看、编辑和使用此档案"
                    saving -> "正在保存分析结果，请稍候"
                    hasResult -> "确认保存后，档案才会写入文风管理"
                    analyzing -> "正在提炼文风特征，可随时取消本次分析"
                    processing -> "样本正在解析，完成后即可开始分析"
                    usable.isEmpty() -> "请先导入至少一个不少于 ${StyleSample.MIN_ANALYSIS_CHARS} 字符的样本"
                    !hasModel -> "请选择已配置的文本生成模型"
                    else -> "已就绪 · ${usable.size} 个可用样本，共 $usableChars 字符"
                },
                onStart = onStartAnalysis, onCancel = onCancelAnalysis,
                onReset = onResetAnalysis, onSave = onSaveProfile, onDone = onBackToList
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(palette.tile),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.AutoAwesome, null, tint = palette.accent, modifier = Modifier.size(22.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("从文字中，提炼专属文风", color = palette.title, fontSize = 16.sp,
                        lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
                    Text("导入样本 · 模型分析 · 命名保存", color = palette.secondary,
                        fontSize = 11.sp, lineHeight = 17.sp)
                }
            }

            NewStyleCard(palette) {
                NewStyleSectionHeader("01", "文本样本", "选择能代表目标文风的文本", palette)
                if (samples.isEmpty()) {
                    NewStyleImportArea(palette, enabled = !locked && !processing, onImport = onImport)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("已导入 ${samples.size} 个文件", color = palette.secondary,
                            fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
                        Surface(shape = RoundedCornerShape(6.dp), color = palette.tile) {
                            Text("${usable.size} 个可用", color = palette.accent, fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                    }
                    samples.forEach { sample ->
                        key(sample.key) {
                            NewStyleSampleRow(sample, palette, enabled = !locked,
                                onPreview = { onPreview(sample.key) }, onRemove = { onRemove(sample.key) })
                        }
                    }
                    if (processing) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(),
                            color = palette.accent, trackColor = palette.tile)
                        Text("正在解析：${currentName ?: "准备中…"}", color = palette.secondary,
                            fontSize = 11.sp, lineHeight = 17.sp)
                    }
                    OutlinedButton(
                        onClick = onImport, enabled = !processing && !locked,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(1.dp, palette.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent)
                    ) {
                        Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (processing) "正在解析，请稍候" else "继续添加样本", fontSize = 12.sp)
                    }
                }
                Text("支持 TXT、EPUB、DOCX，可一次选择多个文件。每个样本至少 ${StyleSample.MIN_ANALYSIS_CHARS} 字符。",
                    color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
            }

            NewStyleCard(palette) {
                NewStyleSectionHeader("02", "分析模型", "使用文本生成模型提炼写作特征", palette)
                AssistantModelSelector(
                    models = models, providers = providers, activeId = selectedModelId,
                    onSelect = onSelectModel, enabled = !locked
                )
                if (models.isEmpty()) {
                    Text("尚未配置模型，请先在「设置 → 模型」中添加文本生成模型并填写 API Key。",
                        color = MaterialTheme.colorScheme.error, fontSize = 11.sp, lineHeight = 18.sp)
                }
                HorizontalDivider(color = palette.border)
                Text("单次最多分析 ${StyleSampleSampler.DEFAULT_BUDGET_CHARS} 字符；超出时，将均匀节选各样本的开头、中段与结尾。",
                    color = palette.secondary, fontSize = 11.sp, lineHeight = 18.sp)
            }

            when {
                hasResult -> NewStyleResultCard(
                    draft = requireNotNull(draft), profileName = profileName, saving = saving,
                    error = (phase as? StyleAnalysisPhase.SaveFailed)?.message,
                    palette = palette, onNameChange = onProfileNameChange, onShowDetail = onShowDetail
                )
                phase is StyleAnalysisPhase.Saved -> NewStyleCard(palette) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.Check, null, tint = palette.accent, modifier = Modifier.size(24.dp))
                        Text("文风档案已保存", color = palette.title, fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold)
                    }
                    Text("「${phase.name}」已加入文风管理，可为书籍绑定并在创作时复用。",
                        color = palette.secondary, fontSize = 12.sp, lineHeight = 19.sp)
                }
                analyzing -> NewStyleCard(palette) {
                    NewStyleSectionHeader("03", "正在分析文风", "分析完成后，可预览结果并命名保存", palette)
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(),
                        color = palette.accent, trackColor = palette.tile)
                    Text("正在分析 ${usable.size} 个样本，请稍候…", color = palette.secondary,
                        fontSize = 11.sp, lineHeight = 17.sp)
                }
                phase is StyleAnalysisPhase.Failed || phase is StyleAnalysisPhase.InvalidFormat -> {
                    val message = when (phase) {
                        is StyleAnalysisPhase.Failed -> phase.message
                        is StyleAnalysisPhase.InvalidFormat -> "分析结果格式不合法：${phase.message}"
                        else -> ""
                    }
                    Surface(shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("本次分析未完成", color = MaterialTheme.colorScheme.error,
                                fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(message, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, lineHeight = 19.sp)
                            Text("已保留导入的样本，可调整模型后重新分析。", color = palette.secondary,
                                fontSize = 11.sp, lineHeight = 17.sp)
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Info, null, tint = palette.secondary,
                    modifier = Modifier.padding(top = 1.dp).size(15.dp))
                Text("导入与预览在本地完成；开始分析后，可用样本将发送至所选模型。文风档案仅保存分析结果，不保存样本原文。",
                    color = palette.secondary, fontSize = 11.sp, lineHeight = 18.sp)
            }
        }
    }
}

@Composable
private fun NewStyleCard(palette: StyleSettingsPalette, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        color = palette.card, border = BorderStroke(1.dp, palette.border), shadowElevation = 2.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun NewStyleSectionHeader(number: String, title: String, description: String, palette: StyleSettingsPalette) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(palette.tile),
            contentAlignment = Alignment.Center) {
            Text(number, color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = palette.title, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun NewStyleImportArea(palette: StyleSettingsPalette, enabled: Boolean, onImport: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(palette.tile)
            .border(1.dp, palette.accent.copy(alpha = 0.18f), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onImport)
            .testTag("style-import-samples").padding(horizontal = 14.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Icon(Icons.Outlined.FileUpload, null, tint = palette.accent, modifier = Modifier.size(28.dp))
        Text("点击导入文本样本", color = palette.accent, fontSize = 13.sp,
            lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        Text("选取你想学习的写作片段", color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun NewStyleSampleRow(
    sample: StyleSample, palette: StyleSettingsPalette, enabled: Boolean,
    onPreview: () -> Unit, onRemove: () -> Unit
) {
    val failed = sample.status == StyleSampleStatus.FAILED || sample.isTooShort
    val statusColor = if (failed) MaterialTheme.colorScheme.error else if (sample.isUsable) palette.accent else palette.secondary
    Surface(shape = RoundedCornerShape(9.dp), color = palette.page, border = BorderStroke(1.dp, palette.border)) {
        Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Description, null, tint = palette.accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("${sample.order}. ${sample.fileName}", color = palette.title, fontSize = 12.sp,
                        lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${sample.format.label} · ${when (sample.status) {
                        StyleSampleStatus.PENDING -> "等待处理"
                        StyleSampleStatus.PARSING -> "正在解析…"
                        StyleSampleStatus.SUCCESS -> "已提取 ${sample.charCount} 字符"
                        StyleSampleStatus.FAILED -> "解析失败"
                    }}", color = statusColor, fontSize = 10.sp, lineHeight = 16.sp)
                }
                IconButton(onClick = onRemove, enabled = enabled,
                    modifier = Modifier.testTag("style-remove-${sample.key}")) {
                    Icon(Icons.Filled.Close, "移除样本 ${sample.fileName}", tint = palette.secondary,
                        modifier = Modifier.size(17.dp))
                }
            }
            if (failed) {
                Text(if (sample.isTooShort) "内容少于 ${StyleSample.MIN_ANALYSIS_CHARS} 字符，无法用于分析"
                    else sample.error ?: "解析失败，请移除后重新导入",
                    color = MaterialTheme.colorScheme.error, fontSize = 11.sp, lineHeight = 17.sp,
                    modifier = Modifier.padding(start = 29.dp, end = 10.dp, bottom = 4.dp))
            }
            if (sample.status == StyleSampleStatus.SUCCESS && sample.text.isNotBlank()) {
                TextButton(onClick = onPreview, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.accent),
                    modifier = Modifier.padding(start = 21.dp).heightIn(min = 40.dp)) {
                    Text("预览正文", fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun NewStyleResultCard(
    draft: StyleAnalysisDraft, profileName: String, saving: Boolean, error: String?,
    palette: StyleSettingsPalette, onNameChange: (String) -> Unit, onShowDetail: () -> Unit
) {
    val nameTooLong = profileName.trim().length > StyleProfile.MAX_NAME_LENGTH
    NewStyleCard(palette) {
        NewStyleSectionHeader("03", "确认文风档案", "分析已完成，预览结果后为档案命名", palette)
        Surface(shape = RoundedCornerShape(9.dp), color = palette.tile) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("整体风格", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text(draft.analysis.overview, color = palette.title, fontSize = 12.sp, lineHeight = 20.sp,
                    maxLines = 6, overflow = TextOverflow.Ellipsis)
                Text("${draft.modelName} · ${draft.sampling.analyzedSampleCount} 个样本 · ${draft.sampling.includedChars} 字符",
                    color = palette.secondary, fontSize = 10.sp, lineHeight = 16.sp)
                Text("取样方式：${draft.sampling.strategy.label}", color = palette.secondary, fontSize = 10.sp, lineHeight = 16.sp)
                TextButton(onClick = onShowDetail, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.accent)) {
                    Text("查看完整分析", fontSize = 12.sp)
                }
            }
        }
        HorizontalDivider(color = palette.border)
        OutlinedTextField(
            value = profileName, onValueChange = onNameChange, enabled = !saving, singleLine = true,
            label = { Text("档案名称", fontSize = 12.sp) },
            placeholder = { Text("例如：冷峻叙事、温柔日常", fontSize = 12.sp) },
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, color = palette.title),
            supportingText = {
                Text(if (nameTooLong) "档案名称不能超过 ${StyleProfile.MAX_NAME_LENGTH} 字"
                    else "${profileName.trim().length} / ${StyleProfile.MAX_NAME_LENGTH} 字", fontSize = 10.sp)
            },
            isError = nameTooLong, shape = RoundedCornerShape(9.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = palette.accent, unfocusedBorderColor = palette.border,
                focusedLabelColor = palette.accent, unfocusedLabelColor = palette.secondary,
                focusedContainerColor = palette.page, unfocusedContainerColor = palette.page,
                cursorColor = palette.accent
            ),
            modifier = Modifier.fillMaxWidth().testTag("style-profile-name")
        )
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun NewStyleActionBar(
    phase: StyleAnalysisPhase, palette: StyleSettingsPalette, canAnalyze: Boolean, canSave: Boolean,
    hint: String, onStart: () -> Unit, onCancel: () -> Unit, onReset: () -> Unit,
    onSave: () -> Unit, onDone: () -> Unit
) {
    val analyzing = phase == StyleAnalysisPhase.Analyzing
    val saving = phase == StyleAnalysisPhase.Saving
    val result = phase == StyleAnalysisPhase.ReadyToSave || saving || phase is StyleAnalysisPhase.SaveFailed
    val saved = phase is StyleAnalysisPhase.Saved
    Surface(color = palette.card, shadowElevation = 6.dp) {
        Column {
            HorizontalDivider(color = palette.border)
            Column(Modifier.navigationBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(hint, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (analyzing || result || saved) {
                        TextButton(
                            onClick = if (analyzing) onCancel else onReset, enabled = !saving,
                            colors = ButtonDefaults.textButtonColors(contentColor = palette.accent),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.heightIn(min = 46.dp)
                        ) {
                            Text(if (analyzing) "取消分析" else if (saved) "继续分析" else "重新分析", fontSize = 12.sp)
                        }
                    }
                    Button(
                        onClick = when { saved -> onDone; result -> onSave; else -> onStart },
                        enabled = when { saved -> true; result -> canSave && !saving; analyzing -> false; else -> canAnalyze },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent,
                            contentColor = androidx.compose.ui.graphics.Color.White,
                            disabledContainerColor = palette.tile, disabledContentColor = palette.secondary),
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("style-primary-action")
                    ) {
                        if (analyzing || saving) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = palette.accent)
                            Spacer(Modifier.width(8.dp))
                        } else if (!result && !saved) {
                            Icon(Icons.Filled.AutoAwesome, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(7.dp))
                        }
                        Text(when {
                            saved -> "返回档案列表"
                            saving -> "正在保存…"
                            phase is StyleAnalysisPhase.SaveFailed -> "重试保存"
                            result -> "保存档案"
                            analyzing -> "正在分析…"
                            phase is StyleAnalysisPhase.Failed || phase is StyleAnalysisPhase.InvalidFormat -> "重新分析"
                            else -> "开始分析"
                        }, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
