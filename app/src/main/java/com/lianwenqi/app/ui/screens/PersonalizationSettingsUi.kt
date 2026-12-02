package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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

/** Matches the neutral canvas, compact cards and violet accents of the settings pages. */
private data class PersonalizationPalette(val dark: Boolean) {
    val page = settingsPageBackground(dark)
    val card = if (dark) Color(0xFF201F28) else Color.White
    val title = if (dark) Color(0xFFF2EFF7) else Color(0xFF202133)
    val muted = if (dark) Color(0xFFA6A1B3) else Color(0xFF70798C)
    val accent = if (dark) Color(0xFF9F94FF) else Color(0xFF6658E8)
    val tile = if (dark) Color(0xFF302A4D) else Color(0xFFF0EFFF)
    val border = if (dark) Color(0xFF34313F) else Color(0xFFE8EAF0)
    val onAccent = if (dark) Color(0xFF21194B) else Color.White
}

@Composable
private fun personalizationPalette() = PersonalizationPalette(
    dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PersonalizationSettingsPage(
    shelfBackgroundPath: String?,
    aiChatBackgroundPath: String?,
    busy: Boolean,
    onBack: () -> Unit,
    onPickShelfImage: () -> Unit,
    onPickAiChatImage: () -> Unit,
    onRestoreShelf: () -> Unit,
    onRestoreAiChat: () -> Unit,
    agentBackgroundPath: String? = null,
    onPickAgentImage: () -> Unit = {},
    onRestoreAgent: () -> Unit = {}
) {
    val palette = personalizationPalette()
    Scaffold(
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = {
                    Text("个性化设置", color = palette.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = palette.title)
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PersonalizationIcon(Icons.Outlined.Palette, palette)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("装点你的创作空间", color = palette.title, fontSize = 15.sp,
                        lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
                    Text("为书架、AI 聊天和 Agent 会话搭配喜欢的背景", color = palette.muted,
                        fontSize = 11.sp, lineHeight = 17.sp)
                }
            }
            if (busy) {
                Column(Modifier.fillMaxWidth().testTag("personalization_busy"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.accent, trackColor = palette.tile)
                    Text("正在处理图片…", color = palette.muted, fontSize = 11.sp)
                }
            }
            BackgroundSettingCard(
                title = "书架背景", description = "应用于书架页面，陪伴每一次创作。",
                path = shelfBackgroundPath, chat = false, busy = busy, palette = palette,
                onPickImage = onPickShelfImage, onRestore = onRestoreShelf
            )
            BackgroundSettingCard(
                title = "AI 聊天背景", description = "仅应用于普通 AI 聊天消息区域，与书架背景独立设置。",
                path = aiChatBackgroundPath, chat = true, busy = busy, palette = palette,
                onPickImage = onPickAiChatImage, onRestore = onRestoreAiChat
            )
            BackgroundSettingCard(
                title = "Agent 背景", description = "仅应用于 Agent / 自动化模式的会话区域，与普通 AI 聊天背景独立设置。",
                path = agentBackgroundPath, chat = true, agent = true, busy = busy, palette = palette,
                onPickImage = onPickAgentImage, onRestore = onRestoreAgent
            )
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.Info, null, tint = palette.muted, modifier = Modifier.padding(top = 2.dp).size(14.dp))
                Text("图片会保存在应用内，删除相册原图不影响使用。预览仅作效果示意，实际显示随屏幕尺寸调整。",
                    color = palette.muted, fontSize = 11.sp, lineHeight = 17.sp)
            }
        }
    }
}

@Composable
private fun BackgroundSettingCard(
    title: String,
    description: String,
    path: String?,
    chat: Boolean,
    agent: Boolean = false,
    busy: Boolean,
    palette: PersonalizationPalette,
    onPickImage: () -> Unit,
    onRestore: () -> Unit
) {
    val key = when {
        agent -> "agent"
        chat -> "chat"
        else -> "shelf"
    }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("${key}_background_card"),
        shape = RoundedCornerShape(12.dp), color = palette.card,
        border = BorderStroke(1.dp, palette.border), shadowElevation = 2.dp
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PersonalizationIcon(
                    when {
                        agent -> Icons.Filled.SmartToy
                        chat -> Icons.AutoMirrored.Outlined.Chat
                        else -> Icons.AutoMirrored.Outlined.MenuBook
                    },
                    palette
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, color = palette.title, fontSize = 14.sp, lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                    Text(if (path == null) "默认背景" else "已使用自定义背景",
                        color = if (path == null) palette.muted else palette.accent,
                        fontSize = 11.sp, lineHeight = 16.sp)
                }
                if (path != null) Icon(Icons.Outlined.CheckCircle, null, tint = palette.accent, modifier = Modifier.size(19.dp))
            }
            BackgroundScenePreview(path, title, chat || agent, palette)
            Text(description, color = palette.muted, fontSize = 11.sp, lineHeight = 17.sp)
            BackgroundActions(key, path != null, busy, palette, onPickImage, onRestore)
        }
    }
}

@Composable
private fun PersonalizationIcon(icon: ImageVector, palette: PersonalizationPalette) {
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(palette.tile), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = palette.accent, modifier = Modifier.size(20.dp))
    }
}

/** The preview is one accessible image; its illustrative content is not interactive. */
@Composable
private fun BackgroundScenePreview(path: String?, title: String, chat: Boolean, palette: PersonalizationPalette) {
    var loadFailed by remember(path) { mutableStateOf(false) }
    val shape = RoundedCornerShape(9.dp)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 132.dp).clip(shape)
                .background(palette.page).border(1.dp, palette.border, shape)
                .testTag(if (chat) "chat_background_preview" else "shelf_background_preview")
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
                Text("效果示意", color = palette.title,
                    fontSize = 10.sp, lineHeight = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(palette.card.copy(alpha = 0.94f))
                        .padding(horizontal = 6.dp, vertical = 3.dp))
                if (chat) {
                    PreviewChatBubble("让灵感，从这里开始。", false, palette)
                    PreviewChatBubble("一起写下新的故事", true, palette)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("我的作品", "灵感手记", "新的篇章").forEach { label ->
                            Surface(modifier = Modifier.weight(1f), color = palette.card.copy(alpha = 0.96f),
                                shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, palette.border)) {
                                Column(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.AutoMirrored.Outlined.MenuBook, null, tint = palette.accent, modifier = Modifier.size(19.dp))
                                    Text(label, color = palette.title, fontSize = 10.sp, lineHeight = 15.sp)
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
private fun PreviewChatBubble(text: String, outgoing: Boolean, palette: PersonalizationPalette) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start) {
        Surface(color = if (outgoing) palette.tile.copy(alpha = 0.97f) else palette.card.copy(alpha = 0.97f),
            shape = RoundedCornerShape(7.dp)) {
            Text(text, color = if (outgoing) palette.accent else palette.title, fontSize = 10.sp, lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun BackgroundActions(
    key: String,
    customized: Boolean,
    busy: Boolean,
    palette: PersonalizationPalette,
    onPickImage: () -> Unit,
    onRestore: () -> Unit
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints {
        val stacked = maxWidth < 280.dp && fontScale > 1.15f
        val pick: @Composable (Modifier) -> Unit = { modifier ->
            Button(
                onClick = onPickImage, enabled = !busy,
                modifier = modifier.heightIn(min = 48.dp).testTag("${key}_pick_image"),
                shape = RoundedCornerShape(8.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent,
                    disabledContainerColor = palette.tile, disabledContentColor = palette.muted)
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
                border = BorderStroke(1.dp, palette.border),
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
    agent: Boolean = false
) {
    val palette = personalizationPalette()
    val title = when {
        agent -> "恢复 Agent 默认背景？"
        chat -> "恢复 AI 聊天默认背景？"
        else -> "恢复书架默认背景？"
    }
    val message = when {
        agent -> "将移除已导入的 Agent 背景图，普通 AI 聊天与书架背景保持不变。"
        chat -> "将移除已导入的 AI 聊天背景图，书架背景保持不变。"
        else -> "将移除已导入的书架背景图，AI 聊天背景保持不变。"
    }
    AlertDialog(
        onDismissRequest = onDismiss, shape = RoundedCornerShape(16.dp), containerColor = palette.card,
        icon = { Icon(Icons.Outlined.Palette, null, tint = palette.accent) },
        title = { Text(title, color = palette.title, fontSize = 17.sp) },
        text = { Text(message, color = palette.muted, fontSize = 13.sp, lineHeight = 21.sp) },
        confirmButton = {
            TextButton(onClick = onConfirm, colors = ButtonDefaults.textButtonColors(contentColor = palette.accent)) { Text("恢复默认") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = palette.muted)) { Text("取消") }
        }
    )
}
