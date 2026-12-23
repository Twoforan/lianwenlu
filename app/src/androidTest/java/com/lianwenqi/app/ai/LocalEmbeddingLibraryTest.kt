package com.lianwenqi.app.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 实际加载 JNI 及其依赖，模型缺失时仍可安全关闭并返回可读错误。 */
@RunWith(AndroidJUnit4::class)
class LocalEmbeddingLibraryTest {
    @Test
    fun nativeLibraryLoadsAndMissingModelDoesNotCrash() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val missing = File(context.cacheDir, "missing-model-" + UUID.randomUUID() + ".gguf")
        assertFalse(missing.exists())
        val engine = LocalEmbeddingEngine(missing, missing)
        engine.use {
            assertFalse(it.isReady)
            assertFalse(it.hasRerank)
            assertEquals(0, it.embeddingDim)
            assertTrue(it.embed(emptyList()).isEmpty())
            assertTrue(it.rerank("查询", emptyList()).isEmpty())
            assertTrue(runCatching { it.embed(listOf("正文")) }.exceptionOrNull() is AiException)
            assertTrue(runCatching { it.rerank("查询", listOf("正文")) }.exceptionOrNull() is AiException)
        }
        engine.close()
        assertFalse(engine.isReady)
        assertEquals(0, engine.embeddingDim)
    }
}
