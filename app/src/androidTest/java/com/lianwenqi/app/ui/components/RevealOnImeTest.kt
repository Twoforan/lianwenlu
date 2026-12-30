package com.lianwenqi.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RevealOnImeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun switchingFocusRevealsLowerFieldWithoutMovingVisibleSearch() {
        var inset = 0
        compose.setContent {
            inset = WindowInsets.ime.getBottom(LocalDensity.current)
            Column(Modifier.fillMaxSize().imePadding().testTag("viewport").verticalScroll(rememberScrollState())) {
                for (index in 0..18) {
                    BasicTextField("Field $index", {}, Modifier.revealOnIme().fillMaxWidth()
                        .height(64.dp).testTag("field$index"))
                }
            }
        }
        val top = compose.onNodeWithTag("field0")
        val y = top.fetchSemanticsNode().positionInRoot.y
        top.performClick()
        compose.waitUntil(10000) { inset > 0 }
        compose.waitForIdle()
        assertEquals(y, top.fetchSemanticsNode().positionInRoot.y, 1f)
        val lower = compose.onNodeWithTag("field17")
        lower.performSemanticsAction(SemanticsActions.RequestFocus)
        lower.assertIsFocused()
        compose.waitUntil(5000) {
            val node = lower.fetchSemanticsNode()
            val viewport = compose.onNodeWithTag("viewport").fetchSemanticsNode()
            node.positionInRoot.y >= viewport.positionInRoot.y &&
                node.positionInRoot.y + node.size.height <= viewport.positionInRoot.y + viewport.size.height + 1
        }
    }

    @Test
    fun tallFieldKeepsSelectionVisibleWhenKeyboardOpens() {
        val text = (1..120).joinToString("\n") { "Line $it" }
        val offset = text.indexOf("Line 80")
        var inset = 0
        lateinit var layout: TextLayoutResult
        compose.setContent {
            inset = WindowInsets.ime.getBottom(LocalDensity.current)
            Column(Modifier.fillMaxSize().imePadding().testTag("viewport").verticalScroll(rememberScrollState())) {
                BasicTextField(TextFieldValue(text, TextRange(offset)), {},
                    Modifier.revealOnIme().fillMaxWidth().testTag("body"), onTextLayout = { layout = it })
            }
        }
        compose.onNodeWithTag("body").performSemanticsAction(SemanticsActions.RequestFocus)
        compose.waitUntil(10000) { inset > 0 }
        compose.waitForIdle()
        val viewport = compose.onNodeWithTag("viewport").fetchSemanticsNode()
        val cursor = layout.getCursorRect(offset).translate(compose.onNodeWithTag("body").fetchSemanticsNode().positionInRoot)
        assertTrue("cursor $cursor viewport ${viewport.size}", cursor.top >= viewport.positionInRoot.y &&
            cursor.bottom <= viewport.positionInRoot.y + viewport.size.height + 1)
    }
}
