package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.R
import com.lianwenqi.app.about.AboutItem
import com.lianwenqi.app.about.AboutPlatform
import com.lianwenqi.app.ui.theme.appColors

@Composable
internal fun AboutScreen(version: String, onBack: () -> Unit, onOpen: (AboutItem) -> Unit) {
    val palette = memorySettingsPalette(appColors.night)
    MemorySettingsPage("关于软件", palette, onBack) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painterResource(R.drawable.ic_launcher_foreground), contentDescription = null,
                modifier = Modifier.size(60.dp).background(palette.accent, RoundedCornerShape(16.dp))
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.app_name), color = palette.title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Android $version", color = palette.muted, fontSize = 13.sp)
            }
        }
        MemorySettingsCard(palette) {
            AboutItem.entries.forEachIndexed { index, item ->
                if (index > 0) MemoryDivider(palette)
                val (icon, description) = when (item) {
                    AboutItem.MANUAL -> Icons.AutoMirrored.Outlined.MenuBook to "阅读内置说明书，了解如何向 AI 提问"
                    AboutItem.UPDATE -> Icons.Outlined.SystemUpdate to "从 GitHub 查询 Android 新版本"
                    AboutItem.PRIVACY -> Icons.Outlined.PrivacyTip to "了解数据存储、共享与使用约定"
                    AboutItem.LICENSES -> Icons.Outlined.Code to "查看项目与第三方组件的许可"
                    AboutItem.DISCLAIMER -> Icons.Outlined.WarningAmber to "了解 AI 生成内容与数据备份的注意事项"
                }
                MemoryNavigationRow(item.title, description, icon, palette) { onOpen(item) }
            }
        }
    }
}

@Composable
internal fun AboutDocumentScreen(item: AboutItem, onBack: () -> Unit) {
    val palette = memorySettingsPalette(appColors.night)
    val sections = remember(item) { item.sections(AboutPlatform.ANDROID) }
    MemorySettingsPage(item.title, palette, onBack) {
        sections.forEach { section ->
            MemorySettingsCard(palette) {
                Text(
                    section.heading, color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() }
                )
                SelectionContainer {
                    Text(section.body, color = palette.title, fontSize = 14.sp, lineHeight = 23.sp)
                }
            }
        }
    }
}
