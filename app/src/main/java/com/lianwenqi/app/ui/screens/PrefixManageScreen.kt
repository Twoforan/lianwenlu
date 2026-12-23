package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.frostedBackdrop
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.ui.theme.appPalette
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.ui.appViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PrefixManageViewModel(private val container: AppContainer) : ViewModel() {
    private val prefs = container.prefs

    /** 上下文前缀化（默认开启） */
    val contextEnabled: StateFlow<Boolean> =
        prefs.prefixContextEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** 大纲前缀化（默认开启） */
    val outlineEnabled: StateFlow<Boolean> =
        prefs.prefixOutlineEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** 自定义前缀（纯文本） */
    val customText: StateFlow<String> =
        prefs.prefixCustomText.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    /** 适配性筛选（默认关闭） */
    val adaptiveFilter: StateFlow<Boolean> =
        prefs.prefixAdaptiveFilterEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** 首轮全选大纲（默认关闭） */
    val outlineFirstRound: StateFlow<Boolean> =
        prefs.aiOutlineFirstRound.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** 首轮全选章节梗概（默认开启） */
    val chapterSummaryFirstRound: StateFlow<Boolean> =
        prefs.aiChapterSummaryFirstRound.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** 首轮全选章节正文（默认关闭） */
    val chapterContentFirstRound: StateFlow<Boolean> =
        prefs.aiChapterContentFirstRound.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** 历史对话前缀：历史梗概 / 历史正文（默认关闭，新建会话生效） */
    val historySummaryOn: StateFlow<Boolean> =
        prefs.prefixHistorySummary.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val historyContentOn: StateFlow<Boolean> =
        prefs.prefixHistoryContent.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** 历史对话前缀：每轮消息父开关与角色子开关（默认关闭，新建会话生效） */
    val historyMessageOn: StateFlow<Boolean> =
        prefs.prefixHistoryMessage.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val historyAiOn: StateFlow<Boolean> =
        prefs.prefixHistoryAi.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val historyUserOn: StateFlow<Boolean> =
        prefs.prefixHistoryUser.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val nightMode: StateFlow<Boolean> =
        prefs.nightMode.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setContextEnabled(v: Boolean) = viewModelScope.launch { prefs.setPrefixContextEnabled(v) }
    fun setOutlineEnabled(v: Boolean) = viewModelScope.launch { prefs.setPrefixOutlineEnabled(v) }
    fun setCustomText(v: String) = viewModelScope.launch { prefs.setPrefixCustomText(v) }
    fun setAdaptiveFilter(v: Boolean) = viewModelScope.launch { prefs.setPrefixAdaptiveFilterEnabled(v) }
    fun setOutlineFirstRound(v: Boolean) = viewModelScope.launch { prefs.setAiOutlineFirstRound(v) }
    fun setChapterSummaryFirstRound(v: Boolean) =
        viewModelScope.launch { prefs.setAiChapterSummaryFirstRound(v) }
    fun setChapterContentFirstRound(v: Boolean) =
        viewModelScope.launch { prefs.setAiChapterContentFirstRound(v) }
    fun setHistorySummaryOn(v: Boolean) = viewModelScope.launch { prefs.setPrefixHistorySummary(v) }
    fun setHistoryContentOn(v: Boolean) = viewModelScope.launch { prefs.setPrefixHistoryContent(v) }
    fun setHistoryMessageOn(v: Boolean) = viewModelScope.launch { prefs.setPrefixHistoryMessage(v) }
    fun setHistoryAiOn(v: Boolean) = viewModelScope.launch { prefs.setPrefixHistoryAi(v) }
    fun setHistoryUserOn(v: Boolean) = viewModelScope.launch { prefs.setPrefixHistoryUser(v) }
}

private data class PrefixManagePalette(
    val page: Color,
    val card: Color,
    val title: Color,
    val body: Color,
    val accent: Color,
    val accentSoft: Color,
    val border: Color,
    val field: Color,
    val disabled: Color
)

@Composable
private fun prefixManagePalette(nightMode: Boolean) = PrefixManagePalette(
    page = settingsPageBackground(nightMode),
    card = appPalette(nightMode).surface,
    title = appPalette(nightMode).text,
    body = appPalette(nightMode).muted,
    accent = appPalette(nightMode).accent,
    accentSoft = appPalette(nightMode).accentSoft,
    border = appPalette(nightMode).divider,
    field = appPalette(nightMode).page,
    disabled = appPalette(nightMode).muted
)

/**
 * 前缀词管理：上下文前缀化、大纲前缀化与自定义前缀。
 * 前缀按会话生效；新会话会创建独立前缀，删除会话时一并删除。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrefixManageScreen(onBack: () -> Unit) {
    val vm = appViewModel { PrefixManageViewModel(it) }
    val contextEnabled by vm.contextEnabled.collectAsState()
    val outlineEnabled by vm.outlineEnabled.collectAsState()
    val adaptiveFilter by vm.adaptiveFilter.collectAsState()
    val outlineFirstRound by vm.outlineFirstRound.collectAsState()
    val chapterSummaryFirstRound by vm.chapterSummaryFirstRound.collectAsState()
    val chapterContentFirstRound by vm.chapterContentFirstRound.collectAsState()
    val savedText by vm.customText.collectAsState()
    val historySummaryOn by vm.historySummaryOn.collectAsState()
    val historyContentOn by vm.historyContentOn.collectAsState()
    val historyMessageOn by vm.historyMessageOn.collectAsState()
    val historyAiOn by vm.historyAiOn.collectAsState()
    val historyUserOn by vm.historyUserOn.collectAsState()
    val nightMode by vm.nightMode.collectAsState()
    val palette = prefixManagePalette(nightMode)

    // Keep a local editing value so DataStore updates do not move the text cursor.
    var editing by remember { mutableStateOf<String?>(null) }
    var firstRoundExpanded by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "前缀词管理",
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
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrefixSectionTitle("前缀内容", "选择哪些资料写入会话上下文", palette)
                PrefixCard(palette) {
                    PrefixToggleRow(
                        title = "上下文前缀化",
                        description = "勾选的书籍与章节会在首次发送时写入会话，并按追加顺序保留。",
                        checked = contextEnabled,
                        onCheckedChange = vm::setContextEnabled,
                        palette = palette
                    )
                    PrefixDivider(palette)
                    PrefixToggleRow(
                        title = "大纲前缀化",
                        description = "首轮选中的大纲写入会话；关闭后，大纲随每轮勾选实时发送。",
                        checked = outlineEnabled,
                        onCheckedChange = vm::setOutlineEnabled,
                        palette = palette
                    )
                    PrefixDivider(palette)
                    PrefixToggleRow(
                        title = "适配性筛选",
                        description = "优先选择常驻大纲，并按本章梗概补充命中的非常驻资料。",
                        checked = adaptiveFilter,
                        onCheckedChange = vm::setAdaptiveFilter,
                        palette = palette
                    )
                }
                Text(
                    text = "前缀只增不减。取消勾选不会移除已写入内容；重新勾选时才会比较并更新。",
                    color = palette.body,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            PrefixCard(palette) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { firstRoundExpanded = !firstRoundExpanded }
                        .padding(horizontal = 16.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "首轮全选设置",
                            color = palette.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "新建跟书会话时的默认勾选内容",
                            color = palette.body,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    Icon(
                        imageVector = if (firstRoundExpanded) {
                            Icons.Filled.KeyboardArrowUp
                        } else {
                            Icons.Filled.KeyboardArrowDown
                        },
                        contentDescription = if (firstRoundExpanded) "收起" else "展开",
                        tint = palette.body
                    )
                }
                if (firstRoundExpanded) {
                    PrefixDivider(palette)
                    PrefixToggleRow(
                        title = "章节梗概",
                        description = "默认勾选除当前所在章外的章节梗概。",
                        checked = chapterSummaryFirstRound,
                        onCheckedChange = vm::setChapterSummaryFirstRound,
                        palette = palette,
                        nested = true
                    )
                    PrefixDivider(palette, inset = 28.dp)
                    PrefixToggleRow(
                        title = "章节正文",
                        description = "默认勾选其他章节的完整正文，资料体积较大。",
                        checked = chapterContentFirstRound,
                        onCheckedChange = vm::setChapterContentFirstRound,
                        palette = palette,
                        nested = true
                    )
                    PrefixDivider(palette, inset = 28.dp)
                    PrefixToggleRow(
                        title = "大纲",
                        description = if (adaptiveFilter) {
                            "开启适配性筛选时，只默认勾选常驻化大纲。"
                        } else {
                            "默认勾选全部大纲。"
                        },
                        checked = outlineFirstRound,
                        onCheckedChange = vm::setOutlineFirstRound,
                        palette = palette,
                        nested = true
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrefixSectionTitle("历史对话", "将已绑定章节与历史轮次作为后续请求的前缀", palette)
                PrefixCard(palette) {
                    PrefixToggleRow(
                        title = "历史梗概",
                        description = "加入本会话已绑定章节的梗概，跳过当前请求章节和空梗概。",
                        checked = historySummaryOn,
                        onCheckedChange = vm::setHistorySummaryOn,
                        palette = palette
                    )
                    PrefixDivider(palette)
                    PrefixToggleRow(
                        title = "历史正文",
                        description = "加入已绑定章节的完整正文，跳过当前请求章节和空正文。",
                        checked = historyContentOn,
                        onCheckedChange = vm::setHistoryContentOn,
                        palette = palette
                    )
                    PrefixDivider(palette)
                    PrefixToggleRow(
                        title = "每轮消息",
                        description = "按真实对话角色重建历史消息块；关闭后不注入历史消息。",
                        checked = historyMessageOn,
                        onCheckedChange = vm::setHistoryMessageOn,
                        palette = palette
                    )
                    Column(
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                    ) {
                        PrefixDivider(palette, inset = 20.dp)
                        PrefixToggleRow(
                            title = "AI 回复",
                            description = "只加入历史中当前生效的 AI 回答。",
                            checked = historyAiOn,
                            onCheckedChange = vm::setHistoryAiOn,
                            palette = palette,
                            nested = true,
                            enabled = historyMessageOn
                        )
                        PrefixDivider(palette, inset = 20.dp)
                        PrefixToggleRow(
                            title = "用户回复",
                            description = "加入历史中的用户消息，不含本轮输入。",
                            checked = historyUserOn,
                            onCheckedChange = vm::setHistoryUserOn,
                            palette = palette,
                            nested = true,
                            enabled = historyMessageOn
                        )
                    }
                }
                Text(
                    text = "开关修改后下一次请求立即生效。梗概和正文按章节顺序整理，历史消息按实际角色逐轮追加。",
                    color = palette.body,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrefixSectionTitle("自定义前缀", "纯文本指令，仅用于之后新建的对话", palette)
                PrefixCard(palette) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "建立新会话前缀时会读取一次并固定保存。修改这里不会影响已有对话。",
                            color = palette.body,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                        OutlinedTextField(
                            value = editing ?: savedText,
                            onValueChange = {
                                editing = it
                                vm.setCustomText(it)
                            },
                            placeholder = {
                                Text(
                                    "例如：你是一位资深网文作者，请按以下风格续写……",
                                    color = palette.body
                                )
                            },
                            minLines = 5,
                            modifier = Modifier.revealOnIme().fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = palette.accent,
                                unfocusedBorderColor = palette.border,
                                focusedTextColor = palette.title,
                                unfocusedTextColor = palette.title,
                                cursorColor = palette.accent,
                                focusedContainerColor = palette.field,
                                unfocusedContainerColor = palette.field
                            )
                        )
                    }
                }
            }

            PrefixNoteCard(palette)
        }
    }
}

@Composable
private fun PrefixSectionTitle(title: String, subtitle: String, palette: PrefixManagePalette) {
    Column(
        modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = title,
            color = palette.title,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = subtitle,
            color = palette.body,
            fontSize = 11.sp,
            lineHeight = 15.sp
        )
    }
}

@Composable
private fun PrefixCard(
    palette: PrefixManagePalette,
    content: @Composable () -> Unit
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
        content()
    }
}

@Composable
private fun PrefixDivider(palette: PrefixManagePalette, inset: androidx.compose.ui.unit.Dp = 16.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = inset),
        color = palette.border.copy(alpha = 0.82f),
        thickness = 1.dp
    )
}

@Composable
private fun PrefixToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    palette: PrefixManagePalette,
    nested: Boolean = false,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(
                start = if (nested) 20.dp else 16.dp,
                end = 14.dp,
                top = 12.dp,
                bottom = 12.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                color = if (enabled) palette.title else palette.disabled,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = description,
                color = if (enabled) palette.body else palette.disabled,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
        SettingsSwitch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.padding(start = 8.dp),
            label = title,
            checkedTrackColor = palette.accent
        )
    }
}

@Composable
private fun PrefixNoteCard(palette: PrefixManagePalette) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.accentSoft.copy(alpha = 0.72f))
            .border(1.dp, palette.accent.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
            .padding(horizontal = 15.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "关于会话前缀",
                color = palette.accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "新建对话会从空前缀开始；删除会话时，该会话的前缀也会一并删除。",
                color = palette.body,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }
    }
}
