package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.LocalWindowLayout

import com.lianwenqi.app.ui.theme.frostedBackdrop
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.uiBorder
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appPalette
import com.lianwenqi.app.R

/**
 * 通用设置页的设计稿还原：浅灰画布、白色浮卡、紫色图标底座和紧凑的两行说明。
 * 卡片顺序与设计稿保持一致，所有入口仍复用原有页面导航与备份逻辑。
 */
@Composable
internal fun GeneralSettingsTab(
    nightMode: Boolean,
    onOpenManual: () -> Unit,
    onOpenPrefix: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenRestore: () -> Unit,
    onOpenAiTools: () -> Unit,
    onOpenCompression: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenStyle: () -> Unit,
    onOpenBackgroundRunning: () -> Unit,
    onOpenCreativePersona: () -> Unit = {},
    onOpenStorage: () -> Unit = {},
    onOpenLayout: () -> Unit = {},
    onOpenLanSync: () -> Unit = {}
) {
    val card = appPalette(nightMode).surface
    val tile = appPalette(nightMode).accentSoft
    val title = appPalette(nightMode).text
    val secondary = appPalette(nightMode).muted
    val accent = appPalette(nightMode).accent
    val border = appPalette(nightMode).rim
    val shape = RoundedCornerShape(10.dp)
    val scroll = rememberScrollState()

    val items = listOf(
        GeneralSettingItem("使用说明", "查看内置使用说明书，并可把它交给 AI，提问本应用的用法", R.drawable.ic_general_manual, onOpenManual),
        GeneralSettingItem("界面布局", "${LocalWindowLayout.current.mode.label} · 根据窗口宽度切换单栏和多栏", R.drawable.ic_settings_personalization, onOpenLayout),
        GeneralSettingItem("前缀词管理", "上下文前缀化、大纲前缀化与自定义前缀", R.drawable.ic_general_prefix, onOpenPrefix),
        GeneralSettingItem("数据备份", "多选书籍与已分析文风方案，按需备份提示词、设置、大纲、梗概与正文", R.drawable.ic_general_backup, onOpenBackup),
        GeneralSettingItem("数据恢复", "导入备份 ZIP，预览并勾选要恢复的书籍、文风方案与其他分区", R.drawable.ic_general_restore, onOpenRestore),
        GeneralSettingItem("局域网同步", "发现局域网设备，同步书籍与分组、AI 对话和文风、厂商配置", R.drawable.ic_general_lan, onOpenLanSync),
        GeneralSettingItem("AI工具", "写入大纲等 AI 辅助工具", R.drawable.ic_general_ai, onOpenAiTools),
        GeneralSettingItem("分卷压缩", "整卷梗概的默认来源、完成后是否更新大纲，以及大纲更新范围", R.drawable.ic_general_compression, onOpenCompression),
        GeneralSettingItem("长期记忆（书本向量化）", "书籍正文向量化后，发送时按本章梗概与提示词语义检索相关片段，作为参考资料写入本轮对话", R.drawable.ic_general_memory, onOpenMemory),
        GeneralSettingItem("文风管理", "管理文风档案、样本与标签", R.drawable.ic_general_style, onOpenStyle),
        GeneralSettingItem("创作人格分析", "从作品中提炼可直接交给模型创作小说的人格设定", R.drawable.ic_general_ai, onOpenCreativePersona),
        GeneralSettingItem("存储管理", "查看本机占用，按需清理临时文件、无引用附件、本地模型与检索索引", R.drawable.ic_general_storage, onOpenStorage),
        GeneralSettingItem("后台运行", "查看电池、通知授权与常驻通知渠道状态；完成授权后可持续保持后台服务", R.drawable.ic_general_background, onOpenBackgroundRunning)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(start = 21.dp, end = 21.dp, top = 6.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items.forEach { item ->
            GeneralSettingCard(
                item = item,
                card = card,
                tile = tile,
                title = title,
                secondary = secondary,
                accent = accent,
                border = border,
                shape = shape
            )
        }
    }
}

private data class GeneralSettingItem(
    val title: String,
    val description: String,
    val iconRes: Int,
    val onClick: () -> Unit
)

@Composable
private fun GeneralSettingCard(
    item: GeneralSettingItem,
    card: Color,
    tile: Color,
    title: Color,
    secondary: Color,
    accent: Color,
    border: Color,
    shape: RoundedCornerShape
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(79.dp)
            .shadow(surfaceElevation(4.dp), shape, clip = false)
            .clip(shape)
            .frostedBackdrop()
            .background(card)
            .uiBorder(1.dp, border, shape)
            .clickable(role = Role.Button, onClick = item.onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .size(42.dp)
                .clip(shape)
                .background(tile),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                painter = painterResource(item.iconRes),
                contentDescription = item.title,
                tint = accent,
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = item.title,
                color = title,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.description,
                color = secondary,
                fontSize = 10.sp,
                lineHeight = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
