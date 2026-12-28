package com.lianwenqi.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneratedContentWriteModeTest {
    @Test fun disabledParentAlwaysKeepsManualWriting() {
        assertEquals(GeneratedContentWriteMode.MANUAL, GeneratedContentWriteMode.from(false, false))
        assertEquals(GeneratedContentWriteMode.MANUAL, GeneratedContentWriteMode.from(false, true))
    }

    @Test fun automaticWritingAsksOnlyForExistingBody() {
        val mode = GeneratedContentWriteMode.from(true, false)
        assertEquals(GeneratedContentWriteMode.ASK_IF_NOT_EMPTY, mode)
        assertFalse(mode.shouldConfirm(""))
        assertFalse(mode.shouldConfirm("　　\n "))
        assertTrue(mode.shouldConfirm("我手动改过的正文"))
    }

    @Test fun automaticOverwriteDoesNotDependOnWhoWroteThePreviousText() {
        val mode = GeneratedContentWriteMode.from(true, true)
        assertEquals(GeneratedContentWriteMode.OVERWRITE, mode)
        assertFalse(mode.shouldConfirm("原始 AI 回答"))
        assertFalse(mode.shouldConfirm("手动改过的正文"))
    }
}
