package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.ReaderNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderNoteDrawingUiTest {
    @get:Rule val compose = createComposeRule()

    private val note = ReaderNote(
        bookId = 1L, chapterId = 2L, characterOffset = 0, color = Color.Red.toArgb(),
        content = "小舟沿河而行，穿过一座又一座石桥。".repeat(4)
    )

    @Test
    fun colorsClampToLocalOffsetsAndPreserveOriginalFormatting() {
        val raw = buildAnnotatedString {
            append("江南\n桥下流水")
            addStyle(ParagraphStyle(textAlign = TextAlign.Center), 0, 3)
            addStyle(SpanStyle(fontWeight = FontWeight.Bold), 0, 2)
            addStringAnnotation("chapter", "2", 0, 2)
        }
        val ignored = listOf(
            ReaderNoteRange(note.copy(enabled = false), 0, 2),
            ReaderNoteRange(note.copy(style = "solid"), 0, 2),
            ReaderNoteRange(note, 9, 28), ReaderNoteRange(note, 3, 1), ReaderNoteRange(note, 0, 0)
        )
        assertSame(raw, raw.withNoteColors(ignored))
        val styled = raw.withNoteColors(ignored + listOf(
            ReaderNoteRange(note.copy(style = "foreground"), -1, 2),
            ReaderNoteRange(note, 4, Int.MAX_VALUE)
        ))
        assertEquals(raw.text, styled.text)
        assertEquals(raw.paragraphStyles, styled.paragraphStyles)
        assertEquals(raw.getStringAnnotations(0, 2), styled.getStringAnnotations(0, 2))
        assertEquals(raw.spanStyles + listOf(
            AnnotatedString.Range(SpanStyle(color = Color.Red), 0, 2),
            AnnotatedString.Range(SpanStyle(background = Color.Red.copy(alpha = .2f)), 4, raw.length)
        ), styled.spanStyles)
    }

    @Test
    fun previewShowsEveryStyleAcrossWrappedLinesAndClearsDisabledMarks() {
        var current by mutableStateOf(note)
        compose.setContent {
            ReaderNotePreview(current, Modifier.width(130.dp).background(Color.White).testTag("preview"))
        }
        for (style in listOf("solid", "wavy", "dashed", "strike", "marker", "background", "foreground")) {
            compose.runOnIdle { current = note.copy(style = style) }
            val pixels = compose.onNodeWithTag("preview").captureToImage().toPixelMap()
            val mid = pixels.height / 2
            assertTrue("$style 第一行", pixels.hasRed(0, mid))
            assertTrue("$style 第二行", pixels.hasRed(mid, pixels.height))
        }
        compose.runOnIdle { current = note.copy(style = "solid", enabled = false) }
        assertFalse(compose.onNodeWithTag("preview").captureToImage().toPixelMap().hasRed())
    }

    @Test
    fun mixedDirectionSelectionLeavesUnselectedGlyphsAndEllipsizedTextUnmarked() {
        val raw = "ABC אבגד XYZ\n\n" + note.content
        val marker = note.copy(style = "marker")
        val ranges = listOf(
            ReaderNoteRange(marker, 1, 6), // B、C、空格和从右起读的前两个希伯来字母
            ReaderNoteRange(marker, raw.length - 2, Int.MAX_VALUE),
            ReaderNoteRange(marker, 3, 2)
        )
        lateinit var result: TextLayoutResult
        compose.setContent {
            var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
            Text(
                raw, color = Color.Black, fontSize = 15.sp, lineHeight = 24.sp,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(210.dp).background(Color.White).testTag("bidi")
                    .drawReaderNotes(ranges) { layout },
                onTextLayout = { layout = it; result = it }
            )
        }
        val pixels = compose.onNodeWithTag("bidi").captureToImage().toPixelMap()
        compose.runOnIdle {
            assertTrue(result.isLineEllipsized(2))
            for (i in listOf(0, 1, 2, 4, 5, 6, 7, 9)) {
                assertEquals("字符 " + raw[i], i in 1..5, pixels.hasRedIn(result.getBoundingBox(i)))
            }
            assertFalse(pixels.hasRed(result.getLineTop(1).toInt() + 1, pixels.height))
        }
    }

    private fun PixelMap.hasRedIn(box: Rect): Boolean {
        val x = box.center.x.toInt().coerceIn(0, width - 1)
        return hasRed(box.top.toInt(), box.bottom.toInt(), x..x)
    }

    private fun PixelMap.hasRed(from: Int = 0, to: Int = height, columns: IntRange = 0 until width): Boolean {
        for (y in from.coerceAtLeast(0) until to.coerceAtMost(height)) for (x in columns) {
            val c = this[x, y]
            if (c.red - maxOf(c.green, c.blue) > .12f) return true
        }
        return false
    }
}
