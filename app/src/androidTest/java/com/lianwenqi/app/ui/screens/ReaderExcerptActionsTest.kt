package com.lianwenqi.app.ui.screens

import android.app.SearchManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 在 Context 边界截获请求，避免启动分享面板、浏览器和字典或写入真实剪贴板。 */
@RunWith(AndroidJUnit4::class)
class ReaderExcerptActionsTest {
    private val requests = mutableListOf<Intent>()
    private val actions = ReaderExcerptActions(object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
        override fun startActivity(intent: Intent) { requests.add(intent) }
        override fun startActivity(intent: Intent, options: Bundle?) { requests.add(intent) }
    })

    @Test
    fun sharingWrapsOnlyTheUnmodifiedExcerptInAPlainTextChooser() {
        assertTrue(actions.share(excerpt))
        val chooser = requests.single()
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val send = requireNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/plain", send.type)
        assertOnlyExcerpt(send, Intent.EXTRA_TEXT)
    }

    @Test
    fun webSearchUsesTheExcerptAsItsOnlyQuery() {
        assertTrue(actions.search(excerpt))
        val intent = requests.single()
        assertEquals(Intent.ACTION_WEB_SEARCH, intent.action)
        assertOnlyExcerpt(intent, SearchManager.QUERY)
    }

    @Test
    fun dictionaryReceivesOnlyTheSelectedText() {
        assertTrue(actions.define(excerpt))
        val intent = requests.single()
        assertEquals("android.intent.action.DEFINE", intent.action)
        assertOnlyExcerpt(intent, Intent.EXTRA_TEXT)
    }

    private fun assertOnlyExcerpt(intent: Intent, key: String) {
        assertEquals(setOf(key), intent.extras?.keySet())
        assertEquals(excerpt, intent.getStringExtra(key))
        assertNull(intent.data)
    }

    private val excerpt = "  山雨 & 舟？\r\n第二行🌧️  "
}
