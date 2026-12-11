package com.lianwenqi.app.ui.screens

import android.app.Activity
import android.content.ContextWrapper
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.lianwenqi.app.R

internal val ReaderHeaderHeight = 73.dp
internal val ReaderBottomBarHeight = 94.dp

/** 预览页总览稿的导航配色；正文仍使用独立的阅读样式。 */
internal data class ReaderChromeColors(
    val surface: Color,
    val statusBar: Color,
    val text: Color,
    val secondary: Color,
    val divider: Color,
    val accent: Color
)

@Composable
internal fun readerChromeColors(): ReaderChromeColors =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        ReaderChromeColors(
            Color(0xFF201F28), Color(0xFF17161C), Color(0xFFF2EFF7),
            Color(0xFF9C97A8), Color(0xFF34313F), Color(0xFF9F94FF)
        )
    } else {
        ReaderChromeColors(
            Color.White, Color(0xFFF5F6FA), Color.Black,
            Color(0xFF9299AB), Color(0xFFEEEFF4), Color(0xFF6658E8)
        )
    }

/** 系统栏随阅读菜单切换配色，离开预览后恢复进入前的状态。 */
@Suppress("DEPRECATION")
@Composable
internal fun ReaderSystemBars(menuVisible: Boolean, readingBackground: Color) {
    val colors = readerChromeColors()
    val view = LocalView.current
    if (view.isInEditMode) return
    val activity = generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }
        .filterIsInstance<Activity>().firstOrNull() ?: return
    val window = activity.window
    val controller = WindowCompat.getInsetsController(window, view)
    DisposableEffect(window, view) {
        val statusColor = window.statusBarColor
        val navigationColor = window.navigationBarColor
        val lightStatus = controller.isAppearanceLightStatusBars
        val lightNavigation = controller.isAppearanceLightNavigationBars
        onDispose {
            window.statusBarColor = statusColor
            window.navigationBarColor = navigationColor
            controller.isAppearanceLightStatusBars = lightStatus
            controller.isAppearanceLightNavigationBars = lightNavigation
        }
    }
    SideEffect {
        val status = if (menuVisible) colors.statusBar else readingBackground
        val navigation = if (menuVisible) colors.surface else readingBackground
        window.statusBarColor = status.toArgb()
        window.navigationBarColor = navigation.toArgb()
        controller.isAppearanceLightStatusBars = status.luminance() > 0.5f
        controller.isAppearanceLightNavigationBars = navigation.luminance() > 0.5f
    }
}

@Composable
internal fun ReaderTopBar(
    bookTitle: String,
    chapterTitle: String,
    onBack: () -> Unit,
    onCatalog: () -> Unit,
    bookmarked: Boolean = false,
    bookmarkEnabled: Boolean = true,
    onBookmark: () -> Unit = {}
) {
    val colors = readerChromeColors()
    Column(
        Modifier.fillMaxWidth().background(colors.statusBar)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Surface(
            color = colors.surface,
            contentColor = colors.text
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = ReaderHeaderHeight - 1.dp)
                        .padding(start = 15.dp, end = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Box(
                            Modifier.size(40.dp).border(1.dp, colors.divider, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_reader_previous), "返回",
                                Modifier.size(9.dp, 16.dp), tint = colors.text
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                        Text(
                            bookTitle.ifBlank { "未命名书籍" }, color = colors.text,
                            fontSize = 18.sp, lineHeight = 27.sp, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            chapterTitle.ifBlank { "阅读预览" }, color = colors.secondary,
                            fontSize = 10.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick = onBookmark,
                        enabled = bookmarkEnabled,
                        modifier = Modifier.size(48.dp).testTag("reader-bookmark-button").semantics {
                            selected = bookmarked
                            stateDescription = if (bookmarked) "当前页已添加书签" else "当前页未添加书签"
                        }
                    ) {
                        Icon(
                            Icons.Outlined.BookmarkBorder,
                            if (bookmarked) "编辑当前页书签" else "添加书签",
                            Modifier.size(21.dp),
                            tint = when {
                                !bookmarkEnabled -> colors.secondary.copy(alpha = 0.35f)
                                bookmarked -> colors.accent
                                else -> colors.text
                            }
                        )
                    }
                    IconButton(onClick = onCatalog, modifier = Modifier.size(48.dp)) {
                        Icon(
                            painterResource(R.drawable.ic_reader_catalog), "目录",
                            Modifier.size(18.dp, 16.dp), tint = colors.text
                        )
                    }
                }
                HorizontalDivider(color = colors.divider, thickness = 1.dp)
            }
        }
    }
}

/** 五个等宽入口沿用原有切章与面板回调，图标来自预览页总览设计稿。 */
@Composable
fun ReaderBottomBar(
    panel: String?,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onEntry: (String) -> Unit
) {
    val colors = readerChromeColors()
    Surface(color = colors.surface, contentColor = colors.secondary) {
        Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)) {
            HorizontalDivider(color = colors.divider, thickness = 1.dp)
            Row(
                Modifier.fillMaxWidth().heightIn(min = ReaderBottomBarHeight - 1.dp).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ReaderBottomEntry(
                    modifier = Modifier.weight(1f), label = "上一章",
                    icon = R.drawable.ic_reader_previous, iconWidth = 9.dp, iconHeight = 16.dp,
                    enabled = hasPrev, onClick = onPrevChapter
                )
                ReaderBottomEntry(
                    modifier = Modifier.weight(1f), label = "进度",
                    icon = R.drawable.ic_reader_progress, iconWidth = 19.dp, iconHeight = 19.dp,
                    selected = panel == READER_PANEL_PROGRESS,
                    onClick = { onEntry(READER_PANEL_PROGRESS) }
                )
                ReaderBottomEntry(
                    modifier = Modifier.weight(1f), label = "设置",
                    icon = R.drawable.ic_reader_settings, iconWidth = 18.dp, iconHeight = 17.dp,
                    selected = panel == READER_PANEL_SETTINGS,
                    onClick = { onEntry(READER_PANEL_SETTINGS) }
                )
                ReaderBottomEntry(
                    modifier = Modifier.weight(1f), label = "样式",
                    icon = R.drawable.ic_reader_style, iconWidth = 21.dp, iconHeight = 18.dp,
                    selected = panel == READER_PANEL_STYLE,
                    onClick = { onEntry(READER_PANEL_STYLE) }
                )
                ReaderBottomEntry(
                    modifier = Modifier.weight(1f), label = "下一章",
                    icon = R.drawable.ic_reader_next, iconWidth = 9.dp, iconHeight = 16.dp,
                    enabled = hasNext, onClick = onNextChapter
                )
            }
        }
    }
}

@Composable
private fun ReaderBottomEntry(
    modifier: Modifier,
    label: String,
    @DrawableRes icon: Int,
    iconWidth: Dp,
    iconHeight: Dp,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val colors = readerChromeColors()
    val tint = when {
        !enabled -> colors.secondary.copy(alpha = 0.35f)
        selected -> colors.accent
        else -> colors.secondary
    }
    Column(
        modifier.padding(horizontal = 3.dp).clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.accent.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .heightIn(min = 58.dp).padding(vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(iconWidth, iconHeight), tint = tint)
        }
        Text(
            label, color = tint, fontSize = 10.sp, lineHeight = 15.sp,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}
