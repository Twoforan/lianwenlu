package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.frostedBackdrop
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.background
import androidx.compose.material.icons.outlined.Settings
import com.lianwenqi.app.ui.theme.LocalShelfTransparency
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.io.File
import com.lianwenqi.app.ui.theme.AppPalette
import com.lianwenqi.app.ui.theme.ThemeAccent
import com.lianwenqi.app.ui.theme.appColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PersonalizationSettingsPage(
    shelfBackgroundPath: String?,
    aiChatBackgroundPath: String?,
    busy: Boolean,
    onBack: () -> Unit,
    onSelectTheme: (ThemeAccent) -> Unit,
    onSelectNight: (Boolean) -> Unit,
    onPickShelfImage: () -> Unit,
    onPickAiChatImage: () -> Unit,
    onRestoreShelf: () -> Unit,
    onRestoreAiChat: () -> Unit,
    agentBackgroundPath: String? = null,
    onPickAgentImage: () -> Unit = {},
    onRestoreAgent: () -> Unit = {},
    onShelfBorder: (Boolean) -> Unit = {},
    onUiBorder: (Boolean) -> Unit = {},
    onSelectFrostedGlass: (Boolean) -> Unit = {},
    onTransparency: (Boolean, Int) -> Unit = { _, _ -> },
    settingsBackgroundPath: String? = null,
    onPickSettingsImage: () -> Unit = {},
    onRestoreSettings: () -> Unit = {}
) {
    val palette = appColors
    Scaffold(
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = {
                    Text("个性化设置", color = palette.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = palette.text)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.page,
                    scrolledContainerColor = palette.page
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ThemeChooser(onSelectTheme, onSelectNight)
            FrostedGlassSetting(onSelectFrostedGlass, onTransparency, onShelfBorder, onUiBorder)
            Text("背景图", color = palette.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() })
            if (busy) {
                Column(Modifier.fillMaxWidth().testTag("personalization_busy"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.accent, trackColor = palette.accentSoft)
                    Text("正在处理图片…", color = palette.muted, fontSize = 11.sp)
                }
            }
            BackgroundSettings(
                listOf(
                    BackgroundTarget("shelf", "书架", Icons.AutoMirrored.Outlined.MenuBook,
                        shelfBackgroundPath, onPickShelfImage, onRestoreShelf),
                    BackgroundTarget("chat", "AI 聊天", Icons.AutoMirrored.Outlined.Chat,
                        aiChatBackgroundPath, onPickAiChatImage, onRestoreAiChat),
                    BackgroundTarget("agent", "Agent", Icons.Filled.SmartToy,
                        agentBackgroundPath, onPickAgentImage, onRestoreAgent),
                    BackgroundTarget("settings", "设置", Icons.Outlined.Settings,
                        settingsBackgroundPath, onPickSettingsImage, onRestoreSettings)
                ),
                busy, palette
            )
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.Info, null, tint = palette.muted, modifier = Modifier.padding(top = 2.dp).size(14.dp))
                Text("四处背景可单独设置。图片保存在应用内，删除相册原图不影响使用。",
                    color = palette.muted, fontSize = 11.sp, lineHeight = 17.sp)
            }
        }
    }
}

private data class BackgroundTarget(
    val key: String,
    val title: String,
    val icon: ImageVector,
    val path: String?,
    val pick: () -> Unit,
    val restore: () -> Unit
)

@Composable
private fun BackgroundSettings(targets: List<BackgroundTarget>, busy: Boolean, palette: AppPalette) {
    var activeKey by rememberSaveable { mutableStateOf("shelf") }
    val active = targets.first { it.key == activeKey }
    Surface(
        modifier = Modifier.fillMaxWidth().frostedBackdrop(16.dp).testTag("${active.key}_background_card"),
        shape = RoundedCornerShape(16.dp), color = palette.surface,
        border = uiBorderStroke(1.dp, palette.divider)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val showIcon = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 440 && LocalDensity.current.fontScale <= 1.05f
                targets.forEach { target ->
                    val selected = active == target
                    val tint = if (selected) palette.accent else palette.muted
                    Row(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (selected) palette.accentSoft else palette.surface)
                            .selectable(selected, role = Role.Tab) { activeKey = target.key }
                            .testTag("${target.key}_background_tab").padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showIcon) Icon(target.icon, null, tint = tint, modifier = Modifier.size(16.dp))
                        Text(target.title, color = tint, fontSize = 13.sp, lineHeight = 19.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
            BackgroundScenePreview(active.path, active.title + "背景", active.key, palette)
            BackgroundActions(active.key, active.path != null, busy, palette, active.pick, active.restore)
        }
    }
}

/** The preview is one accessible image; its illustrative content is not interactive. */
@Composable
private fun BackgroundScenePreview(path: String?, title: String, target: String, palette: AppPalette) {
    val chat = target == "chat" || target == "agent"
    var loadFailed by remember(title, path) { mutableStateOf(false) }
    val shape = RoundedCornerShape(9.dp)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 132.dp).clip(shape)
                .background(palette.page).uiBorder(1.dp, palette.divider, shape)
                .testTag(if (chat) "chat_background_preview" else "${target}_background_preview")
                .clearAndSetSemantics { contentDescription = "${title}效果示意，${if (path == null || loadFailed) "默认背景" else "自定义背景"}" }
        ) {
            if (path != null && !loadFailed) {
                AsyncImage(
                    model = File(path), contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(),
                    onError = { loadFailed = true }
                )
            }
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (path == null || loadFailed) "默认背景" else "已使用自定义背景", color = palette.text,
                    fontSize = 10.sp, lineHeight = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(palette.surface.copy(alpha = 0.94f))
                        .padding(horizontal = 6.dp, vertical = 3.dp))
                if (target == "settings") {
                    listOf("通用", "主题").forEach { label ->
                        Text(label, Modifier.fillMaxWidth().background(palette.surface, RoundedCornerShape(6.dp))
                            .padding(8.dp), color = palette.text, fontSize = 11.sp)
                    }
                } else if (chat) {
                    PreviewChatBubble("让灵感，从这里开始。", false, palette)
                    PreviewChatBubble("一起写下新的故事", true, palette)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("我的作品", "灵感手记", "新的篇章").forEach { label ->
                            Surface(modifier = Modifier.weight(1f), color = if (palette.frosted) palette.surfaceAt(LocalShelfTransparency.current) else palette.surface.copy(alpha = 0.96f),
                                shape = RoundedCornerShape(6.dp), border = uiBorderStroke(1.dp, palette.divider)) {
                                Column(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.AutoMirrored.Outlined.MenuBook, null, tint = palette.accent, modifier = Modifier.size(19.dp))
                                    Text(label, color = palette.text, fontSize = 10.sp, lineHeight = 15.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (loadFailed) {
            Text("图片暂时无法预览，可尝试更换图片或恢复默认。", color = palette.muted, fontSize = 11.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun PreviewChatBubble(text: String, outgoing: Boolean, palette: AppPalette) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start) {
        val tint = if (outgoing) palette.reply else palette.surface
        Surface(color = if (palette.frosted) tint else tint.copy(alpha = 0.97f),
            shape = RoundedCornerShape(7.dp)) {
            Text(text, color = if (outgoing) palette.accent else palette.text, fontSize = 10.sp, lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun BackgroundActions(
    key: String,
    customized: Boolean,
    busy: Boolean,
    palette: AppPalette,
    onPickImage: () -> Unit,
    onRestore: () -> Unit
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints {
        val stacked = maxWidth < 230.dp * fontScale
        val pick: @Composable (Modifier) -> Unit = { modifier ->
            Button(
                onClick = onPickImage, enabled = !busy,
                modifier = modifier.heightIn(min = 48.dp).testTag("${key}_pick_image"),
                shape = RoundedCornerShape(8.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent,
                    disabledContainerColor = palette.accentSoft, disabledContentColor = palette.muted)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.AddPhotoAlternate, null, modifier = Modifier.size(17.dp))
                    Text(if (customized) "更换图片" else "选择图片", fontSize = 12.sp, lineHeight = 18.sp)
                }
            }
        }
        val restore: @Composable (Modifier) -> Unit = { modifier ->
            OutlinedButton(
                onClick = onRestore, enabled = customized && !busy,
                modifier = modifier.heightIn(min = 48.dp).testTag("${key}_restore_default"),
                shape = RoundedCornerShape(8.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                border = uiBorderStroke(1.dp, palette.divider),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.muted,
                    disabledContentColor = palette.muted.copy(alpha = 0.5f))
            ) { Text("恢复默认", fontSize = 12.sp, lineHeight = 18.sp) }
        }
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pick(Modifier.fillMaxWidth())
                restore(Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pick(Modifier.weight(1f))
                restore(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun PersonalizationRestoreDialog(
    chat: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    agent: Boolean = false,
    settings: Boolean = false
) {
    val palette = appColors
    val title = when {
        settings -> "恢复设置页默认背景？"
        agent -> "恢复 Agent 默认背景？"
        chat -> "恢复 AI 聊天默认背景？"
        else -> "恢复书架默认背景？"
    }
    val message = when {
        settings -> "将移除设置页背景图，其他页面的背景保持不变。"
        agent -> "将移除已导入的 Agent 背景图，普通 AI 聊天与书架背景保持不变。"
        chat -> "将移除已导入的 AI 聊天背景图，书架背景保持不变。"
        else -> "将移除已导入的书架背景图，AI 聊天背景保持不变。"
    }
    AlertDialog(
        onDismissRequest = onDismiss, shape = RoundedCornerShape(16.dp), containerColor = palette.overlay,
        icon = { Icon(Icons.Outlined.Palette, null, tint = palette.accent) },
        title = { Text(title, color = palette.text, fontSize = 17.sp) },
        text = { Text(message, color = palette.muted, fontSize = 13.sp, lineHeight = 21.sp) },
        confirmButton = {
            TextButton(onClick = onConfirm, colors = ButtonDefaults.textButtonColors(contentColor = palette.accent)) { Text("恢复默认") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = palette.muted)) { Text("取消") }
        }
    )
}
