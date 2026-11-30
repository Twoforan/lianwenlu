package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.core.view.WindowCompat
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.ui.components.BookCover
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 浅色取自目录设计稿，深色沿用书架的夜间配色。 */
internal data class BookDetailColors(
    val page: Color,
    val statusBar: Color,
    val text: Color,
    val secondary: Color,
    val divider: Color,
    val accent: Color
)

@Composable
internal fun bookDetailColors(): BookDetailColors =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        BookDetailColors(
            Color(0xFF201F28), Color(0xFF17161C), Color(0xFFF2EFF7),
            Color(0xFF9C97A8), Color(0xFF34313F), Color(0xFF9F94FF)
        )
    } else {
        BookDetailColors(
            Color.White, Color(0xFFF5F6FA), Color.Black,
            Color(0xFF939BAD), Color(0xFFEAECF2), Color(0xFF6658E8)
        )
    }

@Composable
internal fun BookDetailHeader(
    onBack: () -> Unit,
    descending: Boolean,
    onSort: () -> Unit,
    onToggleOrder: () -> Unit
) {
    val colors = bookDetailColors()
    BookDetailSystemBars(colors)
    Column(Modifier.background(colors.statusBar).windowInsetsPadding(WindowInsets.statusBars)) {
        Box(Modifier.fillMaxWidth().height(63.dp).background(colors.page)) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp)) {
                Icon(DetailBackIcon, "返回", Modifier.size(18.dp), tint = colors.text)
            }
            Text(
                "详情", Modifier.align(Alignment.Center), color = colors.text,
                fontSize = 20.sp, fontWeight = FontWeight.Bold
            )
            Row(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) {
                IconButton(onClick = onSort) {
                    Icon(Icons.AutoMirrored.Filled.Sort, "排序分卷", Modifier.size(20.dp), tint = colors.text)
                }
                IconButton(onClick = onToggleOrder) {
                    Icon(
                        Icons.Outlined.SwapVert,
                        if (descending) "当前倒序，切换正序" else "当前正序，切换倒序",
                        Modifier.size(20.dp), tint = colors.text
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = colors.divider)
    }
}

private tailrec fun Context.detailActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.detailActivity()
    else -> null
}

@Suppress("DEPRECATION")
@Composable
internal fun BookDetailSystemBars(colors: BookDetailColors) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = view.context.detailActivity()?.window ?: return
    val controller = WindowCompat.getInsetsController(window, view)
    DisposableEffect(window, view) {
        val previousColor = window.statusBarColor
        val previousLightIcons = controller.isAppearanceLightStatusBars
        onDispose {
            window.statusBarColor = previousColor
            controller.isAppearanceLightStatusBars = previousLightIcons
        }
    }
    SideEffect {
        window.statusBarColor = colors.statusBar.toArgb()
        controller.isAppearanceLightStatusBars = colors.statusBar.luminance() > 0.5f
    }
}

// 窄形返回箭头与稿件一致，48dp 的点击范围由 IconButton 提供。
private val DetailBackIcon: ImageVector by lazy {
    ImageVector.Builder("DetailBack", 18.dp, 18.dp, 18f, 18f).apply {
        addPath(
            pathData = androidx.compose.ui.graphics.vector.PathParser().parsePathString("M11.5,2 L4.5,9 L11.5,16").toNodes(),
            stroke = androidx.compose.ui.graphics.SolidColor(Color.Black),
            strokeLineWidth = 1.6f,
            strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round,
            strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round
        )
    }.build()
}

@Composable
internal fun BookDetailSummary(
    book: Book,
    chapterCount: Int,
    wordCount: Int,
    canContinue: Boolean,
    onEdit: () -> Unit,
    onNewChapter: () -> Unit,
    onNewVolume: () -> Unit,
    onContinue: () -> Unit
) {
    val colors = bookDetailColors()
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = (maxWidth.value / 440f).coerceIn(0.78f, 1.25f)
        // 标准宽度按稿件将操作放在封面右侧；窄屏或大字体让出完整一行，避免裁字。
        val separateActions = maxWidth < 360.dp || fontScale > 1.1f
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 13.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy((18 * scale).dp)) {
                BookCover(
                    book = book,
                    modifier = Modifier.size((99 * scale).dp, (135 * scale).dp),
                    cornerRadius = 10.dp,
                    titleSize = 10
                )
                Column(
                    Modifier.weight(1f).heightIn(min = (135 * scale).dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                book.title, Modifier.weight(1f), color = colors.text,
                                fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            IconButton(onClick = onEdit, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Outlined.Edit, "编辑书籍信息", Modifier.size(16.dp), tint = colors.text)
                            }
                        }
                        Text("${chapterCount}章·${wordCount}字", color = colors.secondary, fontSize = 12.sp, lineHeight = 18.sp)
                    }
                    if (!separateActions) {
                        BookDetailActions(canContinue, colors, scale, onNewChapter, onNewVolume, onContinue)
                    }
                }
            }
            if (separateActions) {
                BookDetailActions(canContinue, colors, scale, onNewChapter, onNewVolume, onContinue)
            }
        }
    }
}

@Composable
private fun BookDetailActions(
    canContinue: Boolean,
    colors: BookDetailColors,
    scale: Float,
    onNewChapter: () -> Unit,
    onNewVolume: () -> Unit,
    onContinue: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy((18 * scale).dp)
    ) {
        val shape = RoundedCornerShape(20.dp)
        val buttonModifier = Modifier.width((80 * scale).dp).height(30.dp)
        val buttonColors = ButtonDefaults.outlinedButtonColors(contentColor = colors.text)
        OutlinedButton(
            onClick = onNewChapter, modifier = buttonModifier, shape = shape,
            border = BorderStroke(1.dp, colors.divider), colors = buttonColors,
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 5.dp)
        ) { Text("新建", fontSize = 12.sp, maxLines = 1) }
        OutlinedButton(
            onClick = onNewVolume, modifier = buttonModifier, shape = shape,
            border = BorderStroke(1.dp, colors.divider), colors = buttonColors,
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 5.dp)
        ) { Text("新建分卷", fontSize = 12.sp, maxLines = 1) }
        Button(
            onClick = onContinue, enabled = canContinue,
            modifier = buttonModifier.then(
                if (canContinue) Modifier.shadow(8.dp, shape, ambientColor = colors.accent, spotColor = colors.accent)
                else Modifier
            ),
            shape = shape,
            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = Color.White),
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 5.dp)
        ) { Text("继续上次", fontSize = 12.sp, maxLines = 1) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CatalogVolumeRow(
    title: String,
    chapterCount: Int,
    wordCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onMenu: () -> Unit
) {
    val colors = bookDetailColors()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 57.dp)
            .combinedClickable(onClick = onToggle, onLongClick = onMenu),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Filled.KeyboardArrowDown, if (expanded) "收起$title" else "展开$title",
                Modifier.size(18.dp).rotate(if (expanded) 0f else -90f), tint = colors.text
            )
        }
        Text(
            title, Modifier.weight(1f).padding(vertical = 12.dp), fontSize = 15.sp,
            fontWeight = FontWeight.Medium, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Text(
            "${chapterCount}章·${wordCount}字", Modifier.padding(start = 8.dp),
            fontSize = 10.sp, color = colors.secondary, maxLines = 1
        )
        IconButton(onClick = onMenu, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Outlined.Edit, "分卷操作", Modifier.size(16.dp), tint = colors.text)
        }
    }
}

private val chapterUpdatedFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CatalogChapterRow(chapter: Chapter, wordCount: Int, onClick: () -> Unit, onLongClick: () -> Unit) {
    val colors = bookDetailColors()
    val updated = remember(chapter.updatedAt) {
        chapterUpdatedFormatter.format(Instant.ofEpochMilli(chapter.updatedAt).atZone(ZoneId.systemDefault()))
    }
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 57.dp)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(start = 36.dp, end = 28.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    chapter.title, fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium,
                    color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(updated, Modifier.padding(top = 3.dp), fontSize = 9.sp, lineHeight = 14.sp, color = colors.secondary)
            }
            Text("${wordCount}字", fontSize = 12.sp, color = colors.secondary, maxLines = 1)
        }
        HorizontalDivider(thickness = 1.dp, color = colors.divider)
    }
}
