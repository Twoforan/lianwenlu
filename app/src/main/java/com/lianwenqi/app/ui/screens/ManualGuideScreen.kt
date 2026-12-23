package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.frostedBackdrop
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.uiBorder
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.theme.appPalette

/**
 * 设置中的使用说明：以设置页现有的浅灰画布、圆角白卡与紫色强调色，
 * 清晰说明内置手册的阅读、AI 答疑和外部导出方式。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualGuideScreen(onBack: () -> Unit) {
    val nightMode = MaterialTheme.colorScheme.background.luminance() < 0.45f
    val page = settingsPageBackground(nightMode)
    val card = appPalette(nightMode).surface
    val title = appPalette(nightMode).text
    val body = appPalette(nightMode).muted
    val accent = appPalette(nightMode).accent
    val accentSoft = appPalette(nightMode).accentSoft
    val stroke = appPalette(nightMode).divider
    val shape = RoundedCornerShape(16.dp)

    Scaffold(
        containerColor = page,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "使用说明",
                        color = title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = title
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = page,
                    titleContentColor = title,
                    navigationIconContentColor = title
                )
            )
        }
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(page)
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ManualSectionHeading(
                    title = "在应用里阅读",
                    subtitle = "完整功能指南已随应用内置，一打开书架就能找到。",
                    titleColor = title,
                    subtitleColor = body
                )
                ManualInfoCard(
                    icon = Icons.AutoMirrored.Outlined.MenuBook,
                    iconLabel = "打开说明书",
                    heading = "从书架打开使用说明书",
                    description = "找到《炼文炉 · 使用说明书》即可阅读全部章节；也可以从书籍菜单导出为 TXT 或 Word。",
                    card = card,
                    tile = accentSoft,
                    title = title,
                    body = body,
                    accent = accent,
                    stroke = stroke,
                    shape = shape
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ManualSectionHeading(
                    title = "让 AI 帮你答疑",
                    subtitle = "在应用内完成配置后，让 AI 结合说明书回答操作问题。",
                    titleColor = title,
                    subtitleColor = body
                )
                ManualStepsCard(
                    card = card,
                    title = title,
                    body = body,
                    accent = accent,
                    accentSoft = accentSoft,
                    stroke = stroke,
                    shape = shape
                )
            }

            ManualInfoCard(
                icon = Icons.Outlined.CloudUpload,
                iconLabel = "导出后提问",
                heading = "也可以使用网页版 AI",
                description = "把说明书导出为 TXT，再上传到常用的网页版 AI 提问；这种方式无需在炼文炉里配置模型。",
                card = card,
                tile = accentSoft,
                title = title,
                body = body,
                accent = accent,
                stroke = stroke,
                shape = shape
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (nightMode) appColors.page else appColors.accentSoft)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.padding(top = 1.dp).size(17.dp)
                )
                Text(
                    text = "说明书会随应用版本更新。遇到不确定的功能，搜索对应章节，或直接把问题交给 AI。",
                    color = body,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
private fun ManualSectionHeading(
    title: String,
    subtitle: String,
    titleColor: Color,
    subtitleColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            color = titleColor,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = subtitle,
            color = subtitleColor,
            fontSize = 11.sp,
            lineHeight = 17.sp
        )
    }
}

@Composable
private fun ManualInfoCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconLabel: String,
    heading: String,
    description: String,
    card: Color,
    tile: Color,
    title: Color,
    body: Color,
    accent: Color,
    stroke: Color,
    shape: RoundedCornerShape
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(surfaceElevation(3.dp), shape)
            .clip(shape)
            .frostedBackdrop()
            .background(card)
            .uiBorder(1.dp, stroke, shape)
            .padding(15.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tile),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = iconLabel,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = heading,
                color = title,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = description,
                color = body,
                fontSize = 11.sp,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun ManualStepsCard(
    card: Color,
    title: Color,
    body: Color,
    accent: Color,
    accentSoft: Color,
    stroke: Color,
    shape: RoundedCornerShape
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(surfaceElevation(3.dp), shape)
            .clip(shape)
            .frostedBackdrop()
            .background(card)
            .uiBorder(1.dp, stroke, shape)
            .padding(horizontal = 15.dp, vertical = 6.dp)
    ) {
        ManualGuideStep(
            number = "01",
            heading = "先配置模型",
            description = "前往 设置 → 通用设置 → 供应商管理，填写接口地址与 API Key，再添加或选择模型。",
            title = title,
            body = body,
            accent = accent,
            accentSoft = accentSoft
        )
        ManualStepDivider(stroke)
        ManualGuideStep(
            number = "02",
            heading = "把说明书加入上下文",
            description = "打开底部导航栏的「AI 对话」，在上下文中选择《炼文炉 · 使用说明书》，再将章节「全选」。",
            title = title,
            body = body,
            accent = accent,
            accentSoft = accentSoft
        )
        ManualStepDivider(stroke)
        ManualGuideStep(
            number = "03",
            heading = "说出你想了解的功能",
            description = "例如「怎么开启本地向量化？」或「大纲如何批量导入？」AI 会根据说明书内容作答。",
            title = title,
            body = body,
            accent = accent,
            accentSoft = accentSoft
        )
    }
}

@Composable
private fun ManualGuideStep(
    number: String,
    heading: String,
    description: String,
    title: Color,
    body: Color,
    accent: Color,
    accentSoft: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = heading,
                color = title,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = description,
                color = body,
                fontSize = 11.sp,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun ManualStepDivider(color: Color) {
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 46.dp)
            .height(1.dp)
            .background(color)
    )
}
