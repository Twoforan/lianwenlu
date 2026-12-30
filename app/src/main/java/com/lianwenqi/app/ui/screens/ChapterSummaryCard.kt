package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.R

/** 收起时保留 63dp 回显；展开时梗概与标签在同一张卡片内独立操作。 */
@Composable
internal fun ChapterSummaryCard(
    summary: TextFieldValue,
    expanded: Boolean,
    onSummaryChange: (TextFieldValue) -> Unit,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onSummaryFocusChanged: (Boolean) -> Unit = {},
    onSummaryTextLayout: (TextLayoutResult) -> Unit = {},
    onSummaryPositioned: (LayoutCoordinates) -> Unit = {},
    tagsContent: @Composable () -> Unit = {}
) {
    val colors = bookDetailColors()
    val dark = colors.page.luminance() < 0.5f
    val divider = if (dark) colors.divider else appColors.divider
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val arrowRotation by animateFloatAsState(if (expanded) 180f else 0f, label = "summary-arrow")
    val summaryTextColor = appColors.muted
    val summaryTextStyle = TextStyle(
        color = summaryTextColor,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None
        ),
        platformStyle = PlatformTextStyle(includeFontPadding = false)
    )
    val toggle = {
        if (expanded) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
        onExpandedChange(!expanded)
    }

    Surface(
        modifier = modifier.fillMaxWidth().testTag("chapter-summary-card"),
        shape = RoundedCornerShape(10.dp),
        color = if (dark) colors.page else appColors.page,
        border = uiBorderStroke(1.dp, divider)
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth()
                    .testTag("chapter-summary-toggle")
                    .semantics { stateDescription = if (expanded) "已展开" else "已收起" }
                    .clickable(
                        role = Role.Button,
                        onClickLabel = if (expanded) "收起章节梗概" else "展开章节梗概",
                        onClick = toggle
                    )
                    .heightIn(min = if (expanded) 40.dp else 63.dp)
                    .padding(
                        start = if (expanded) 13.dp else 24.dp,
                        end = 12.dp,
                        top = if (expanded) 0.dp else 12.dp,
                        bottom = if (expanded) 0.dp else 12.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painterResource(R.drawable.ic_chapter_summary), null,
                    Modifier.width(11.dp).height(14.dp),
                    tint = colors.secondary
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("章节梗概", color = colors.text, fontSize = 12.sp, lineHeight = 18.sp)
                    if (!expanded) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            summary.text.trim().ifBlank { "尚未添加章节梗概" },
                            modifier = Modifier.testTag("chapter-summary-preview"),
                            color = if (summary.text.isBlank()) colors.secondary else summaryTextColor,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Row(
                    Modifier.testTag(if (expanded) "chapter-summary-collapse" else "chapter-summary-expand")
                        .clickable(
                            role = Role.Button,
                            onClickLabel = if (expanded) "收起章节梗概" else "展开章节梗概",
                            onClick = toggle
                        )
                        .heightIn(min = if (expanded) 40.dp else 36.dp).widthIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End
                ) {
                    Text(
                        if (expanded) "收起" else "展开",
                        color = colors.secondary,
                        fontSize = 10.sp,
                        lineHeight = 16.sp,
                        maxLines = 1
                    )
                    Icon(
                        Icons.Filled.KeyboardArrowDown, null,
                        Modifier.padding(start = 4.dp).size(12.dp).rotate(arrowRotation),
                        tint = colors.secondary
                    )
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
            ) {
                Column {
                    HorizontalDivider(Modifier.padding(horizontal = 13.dp), color = divider)
                    // 展开先回显，点击文字再编辑，避免键盘遮住下方的本章标签。
                    BasicTextField(
                        value = summary,
                        onValueChange = onSummaryChange,
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = 13.dp, vertical = 8.dp)
                            .heightIn(min = 90.dp)
                            .onGloballyPositioned(onSummaryPositioned)
                            .onFocusChanged { onSummaryFocusChanged(it.isFocused) }
                            .testTag("chapter-summary-input")
                            .semantics { contentDescription = "章节梗概内容" },
                        textStyle = summaryTextStyle,
                        cursorBrush = SolidColor(colors.accent),
                        onTextLayout = onSummaryTextLayout,
                        decorationBox = { inner ->
                            // 空输入与中文提示可能使用不同的回退字体，按实际首行基线对齐。
                            Layout(
                                content = {
                                    if (summary.text.isEmpty()) {
                                        Text(
                                            "记录本章的主要情节、人物与伏笔…",
                                            style = summaryTextStyle.copy(color = colors.secondary)
                                        )
                                    }
                                    Box { inner() }
                                }
                            ) { measurables, constraints ->
                                val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
                                val input = measurables.last().measure(childConstraints)
                                val hint = if (summary.text.isEmpty()) measurables.first().measure(childConstraints) else null
                                val hintY = hint?.let { input[FirstBaseline] - it[FirstBaseline] } ?: 0
                                val height = maxOf(input.height, hint?.let { it.height + hintY } ?: 0)
                                    .coerceIn(constraints.minHeight, constraints.maxHeight)
                                layout(constraints.maxWidth, height) {
                                    hint?.placeRelative(0, hintY)
                                    input.placeRelative(0, 0)
                                }
                            }
                        }
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 13.dp), color = divider)
                    Column(Modifier.padding(bottom = 12.dp)) {
                        tagsContent()
                    }
                }
            }
        }
    }
}
