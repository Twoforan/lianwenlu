package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.surfaceElevation
import androidx.compose.foundation.BorderStroke
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.R
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider

/** 两处入口共用厂商 → 模型菜单；浮层不随模型数量或名称长度扩展到屏幕之外。 */
@Composable
internal fun ModelSelectorChip(
    models: List<AiModel>,
    providers: List<Provider>,
    activeId: Long,
    maxLabelWidth: Dp = 120.dp,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier
) = ChatModelSelector(models, providers, activeId, onSelect, modifier = modifier, maxLabelWidth = maxLabelWidth)

@Composable
internal fun AssistantModelSelector(
    models: List<AiModel>,
    providers: List<Provider>,
    activeId: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) = ChatModelSelector(models, providers, activeId, onSelect, modifier, fullWidth = true, enabled = enabled)

@Composable
private fun ChatModelSelector(
    models: List<AiModel>,
    providers: List<Provider>,
    activeId: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
    fullWidth: Boolean = false,
    maxLabelWidth: Dp = 120.dp,
    enabled: Boolean = true
) {
    val colors = bookDetailColors()
    var expanded by remember { mutableStateOf(false) }
    val activeModel = models.firstOrNull { it.id == activeId }
    val providerName = providers.firstOrNull { it.id == activeModel?.providerId }?.name
    val shape = RoundedCornerShape(if (fullWidth) 11.dp else 10.dp)
    Box(modifier) {
        Surface(
            modifier = (if (fullWidth) Modifier.fillMaxWidth() else Modifier)
                .clip(shape)
                .clickable(enabled = enabled, role = Role.Button, onClickLabel = "选择 AI 模型") { expanded = true }
                .testTag("chat-model-selector"),
            shape = shape,
            color = colors.page,
            border = BorderStroke(1.dp, if (expanded) colors.accent.copy(alpha = 0.45f) else colors.divider.decorativeBorder())
        ) {
            Row(
                Modifier.heightIn(min = if (fullWidth) 48.dp else 36.dp)
                    .padding(horizontal = if (fullWidth) 11.dp else 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (fullWidth) 9.dp else 3.dp)
            ) {
                if (fullWidth) {
                    ModelMenuGlyph()
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(providerName ?: "当前模型", color = colors.secondary, fontSize = 10.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(activeModel?.displayName ?: "选择模型", color = colors.text,
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Text(activeModel?.displayName ?: "选择模型", color = colors.text,
                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = maxLabelWidth))
                }
                if (fullWidth) {
                    Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        null, Modifier.size(18.dp), tint = colors.secondary)
                } else {
                    Icon(painterResource(R.drawable.ic_chat_dropdown), null,
                        Modifier.size(width = 5.dp, height = 4.dp).rotate(if (expanded) 180f else 0f),
                        tint = colors.secondary)
                }
            }
        }
        if (expanded) {
            ChatModelMenu(models, providers, activeId, onDismiss = { expanded = false }) {
                expanded = false
                onSelect(it)
            }
        }
    }
}

/** 保持厂商设置顺序，以 id 分组；同名厂商、同名模型也不会混为一项。 */
internal data class ChatModelGroup(val providerId: Long, val name: String, val models: List<AiModel>)

internal fun chatModelGroups(models: List<AiModel>, providers: List<Provider>): List<ChatModelGroup> {
    val byProvider = models.groupBy { it.providerId }
    val knownIds = providers.map { it.id }.toSet()
    return providers.mapNotNull { provider ->
        byProvider[provider.id]?.let { ChatModelGroup(provider.id, provider.name, it) }
    } + byProvider.filterKeys { it !in knownIds }.map { (id, items) ->
        ChatModelGroup(id, "其他厂商", items)
    }
}

@Composable
private fun ChatModelMenu(
    models: List<AiModel>,
    providers: List<Provider>,
    activeId: Long,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit
) {
    val colors = bookDetailColors()
    val groups = remember(models, providers) { chatModelGroups(models, providers) }
    val activeModel = models.firstOrNull { it.id == activeId }
    var expandedProviderIds by remember(groups, activeId) {
        mutableStateOf(groups.filter { group -> group.models.any { it.id == activeId } }
            .map { it.providerId }.toSet())
    }
    val duplicateNames = remember(groups) {
        groups.associate { group ->
            group.providerId to group.models.groupingBy { it.displayName }.eachCount()
        }
    }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val safeInsets = WindowInsets.safeDrawing
    val topInset = safeInsets.getTop(density)
    val bottomInset = safeInsets.getBottom(density)
    val gap = with(density) { 8.dp.roundToPx() }
    val position = remember(gap, topInset, bottomInset) {
        ChatModelMenuPositionProvider(gap, topInset, bottomInset)
    }
    Popup(
        popupPositionProvider = position,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        // Keep the flattened directory lazy and bounded for narrow screens and very large model catalogs.
        BoxWithConstraints {
            val menuWidth = (maxWidth - 24.dp).coerceIn(1.dp, 280.dp)
            val menuHeight = (maxHeight - with(density) { (topInset + bottomInset).toDp() } - 24.dp)
                .coerceIn(1.dp, 360.dp)
            Surface(
                Modifier.width(menuWidth).heightIn(max = menuHeight).testTag("chat-model-menu"),
                shape = RoundedCornerShape(14.dp), color = appColors.overlay,
                border = uiBorderStroke(1.dp, colors.divider), shadowElevation = surfaceElevation(12.dp)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.testTag("chat-model-directory"),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    if (groups.isEmpty()) {
                        item(key = "empty") {
                            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(if (models.isEmpty()) "暂无可用模型" else "没有可用的厂商分组",
                                    color = colors.text, fontSize = 13.sp)
                                Text(if (models.isEmpty()) "请先在设置中添加厂商和模型" else "检查模型对应的厂商配置",
                                    color = colors.secondary, fontSize = 11.sp)
                            }
                        }
                    }
                    groups.forEach { group ->
                        val currentProvider = activeModel?.providerId == group.providerId
                        val isExpanded = group.providerId in expandedProviderIds
                        item(key = "provider-${group.providerId}") {
                            ModelMenuRow(
                                title = group.name,
                                subtitle = "${group.models.size} 个模型" + if (currentProvider) " · 当前使用" else "",
                                selected = currentProvider,
                                tag = "chat-model-provider-${group.providerId}",
                                onClick = {
                                    expandedProviderIds = if (isExpanded) {
                                        expandedProviderIds - group.providerId
                                    } else {
                                        expandedProviderIds + group.providerId
                                    }
                                }
                            ) {
                                Icon(
                                    if (isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                    if (isExpanded) "收起模型" else "展开模型",
                                    Modifier.size(18.dp), tint = colors.secondary
                                )
                            }
                        }
                        if (isExpanded) {
                            itemsIndexed(
                                items = group.models,
                                key = { index, model -> "model-${group.providerId}-${model.id}-$index" }
                            ) { index, model ->
                                val isCurrentModel = model.id == activeId &&
                                    group.providerId == activeModel?.providerId &&
                                    group.models.indexOfFirst { it.id == activeId } == index
                                val duplicate = (duplicateNames[group.providerId]?.get(model.displayName) ?: 0) > 1
                                ModelMenuRow(
                                    title = model.displayName,
                                    subtitle = model.name + if (duplicate) " · 配置 #${model.id}" else "",
                                    selected = isCurrentModel,
                                    tag = "chat-model-option-${group.providerId}-${model.id}-$index",
                                    indent = 20.dp,
                                    onClick = {
                                        onDismiss()
                                        onSelect(model.id)
                                    }
                                ) {
                                    if (isCurrentModel) {
                                        Icon(Icons.Filled.Check, "当前模型", Modifier.size(18.dp), tint = colors.accent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelMenuGlyph() {
    val colors = bookDetailColors()
    Box(Modifier.size(32.dp).background(appColors.accentSoft, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.AutoAwesome, null, Modifier.size(17.dp), tint = colors.accent)
    }
}

@Composable
private fun ModelMenuRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    tag: String,
    indent: Dp = 0.dp,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit
) {
    val colors = bookDetailColors()
    Row(
        Modifier.fillMaxWidth().padding(start = if (indent > 0.dp) indent else 8.dp, end = 8.dp, top = 2.dp, bottom = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) appColors.accentSoft else colors.page)
            .semantics { this.selected = selected }
            .clickable(role = Role.Button, onClick = onClick).testTag(tag)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = if (selected) colors.accent else colors.text, fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = colors.secondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/** 优先向下，空间不足向上；屏幕两端始终留边，不依赖模型数量和入口位置。 */
internal class ChatModelMenuPositionProvider(
    private val margin: Int,
    private val topInset: Int = 0,
    private val bottomInset: Int = 0
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)
        val minY = topInset + margin
        val maxY = (windowSize.height - bottomInset - popupContentSize.height - margin).coerceAtLeast(minY)
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val below = anchorBounds.bottom + margin
        val above = anchorBounds.top - popupContentSize.height - margin
        val y = when {
            below <= maxY -> below
            above >= minY -> above
            else -> below.coerceIn(minY, maxY)
        }
        return IntOffset(x.coerceIn(margin, maxX), y.coerceIn(minY, maxY))
    }
}
