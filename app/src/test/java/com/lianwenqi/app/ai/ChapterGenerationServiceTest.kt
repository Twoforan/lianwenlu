package com.lianwenqi.app.ai

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterGenerationServiceTest {

    private val capturedTurns = mutableListOf<List<ChatTurn>>()

    private fun service(reply: String) = ChapterGenerationService { _, request, _ ->
        capturedTurns += request.turns
        AiResult.ok(reply)
    }

    @Test
    fun 生成结果在成功失败与异常时都保留发送时的人格快照() = runBlocking {
        val snapshot = "预设\n\n【你将扮演的人格档案】\n修订后人格"
        for (outcome in listOf("success", "failure", "exception", "empty")) {
            var configuration = snapshot
            val service = ChapterGenerationService(
                prepareRequest = { _, request ->
                    request.copy(systemPrompt = configuration, systemPromptResolved = true)
                },
                sendToModel = { _, request, _ ->
                    assertEquals(snapshot, request.systemPrompt)
                    assertTrue(request.systemPromptResolved)
                    configuration = "请求期间已切换另一人格"
                    when (outcome) {
                        "exception" -> throw IOException("connection interrupted")
                        "failure" -> AiResult.fail("生成失败")
                        "empty" -> AiResult.ok("   ")
                        else -> AiResult.ok("生成的正文")
                    }
                }
            )
            val result = service.complete(1, emptyList())
            assertEquals(snapshot, result.systemPrompt)
        }
    }

    @Test
    fun 梗概生成复用提示词并执行字数兜底() = runBlocking {
        val result = service("第一句。".repeat(20)).generateSynopsis(
            modelId = 1L,
            chapterTitle = "第一章",
            instruction = "",
            range = 10..20,
            styleBlock = "【文风约束】简洁",
            referenceBlock = "【大纲】主角设定"
        )

        assertTrue(result.success)
        assertTrue("超出上限应被截断", result.over)
        assertTrue(com.lianwenqi.app.util.TextTool.countWords(result.text) <= 20)

        val content = capturedTurns.single().joinToString("\n") { it.content }
        assertTrue(content.contains("【文风约束】简洁"))
        assertTrue(content.contains("主角设定"))
        assertTrue(content.contains("第一章"))
        assertTrue(content.contains(SUMMARY_FALLBACK_INPUT))
    }

    @Test
    fun 正文生成携带梗概大纲记忆与用户要求() = runBlocking {
        val result = service("正文内容").generateContent(
            modelId = 1L,
            chapterTitle = "第一章",
            instruction = "写得更紧张",
            summary = "主角入门",
            outlineBlock = "【大纲】主线",
            memoryBlock = "【记忆】前情",
            range = null,
            styleBlock = "【文风约束】克制"
        )

        assertTrue(result.success)
        val content = capturedTurns.single().joinToString("\n") { it.content }
        assertTrue(content.contains("【文风约束】克制"))
        assertTrue(content.contains("【本章梗概】"))
        assertTrue(content.contains("主角入门"))
        assertTrue(content.contains("【大纲 / 人物设定】"))
        assertTrue(content.contains("主线"))
        assertTrue(content.contains("【记忆检索参考资料】"))
        assertTrue(content.contains("前情"))
        assertTrue(content.contains("写得更紧张"))
    }

    @Test
    fun 模型返回成功但正文被截断时保留片段且不进入成功写入流程() = runBlocking {
        val service = ChapterGenerationService { _, _, _ -> AiResult.ok("半篇正文", truncated = true) }
        val result = service.generateContent(1L, "第一章", "", "", "", "", null)
        assertFalse(result.success)
        assertEquals("半篇正文", result.text)
        assertTrue(result.errorMessage.contains("中断"))
    }

    @Test
    fun 正文超出字数上限时保留完整输出并标记超限() = runBlocking {
        val fullText = "第一句不能丢。第二句也要完整保留。".repeat(20)
        val result = service(fullText).generateContent(
            modelId = 1L,
            chapterTitle = "第一章",
            instruction = "",
            summary = "本章梗概",
            outlineBlock = "",
            memoryBlock = "",
            range = 10..20
        )

        assertTrue(result.success)
        assertTrue(result.over)
        assertFalse(result.under)
        assertEquals(fullText, result.text)
        assertEquals(1, capturedTurns.size)
    }

    @Test
    fun 模型返回空内容时失败() = runBlocking {
        val result = service("   ").generateSynopsis(
            modelId = 1L,
            chapterTitle = "第一章",
            instruction = "",
            range = null
        )
        assertFalse(result.success)
        assertEquals("模型返回空内容", result.errorMessage)
    }

    @Test
    fun 未配置模型时不发起请求() = runBlocking {
        val result = service("不应调用").generateSynopsis(
            modelId = 0L,
            chapterTitle = "第一章",
            instruction = "",
            range = null
        )
        assertFalse(result.success)
        assertEquals("请先在设置中配置并选择一个模型", result.errorMessage)
        assertTrue(capturedTurns.isEmpty())
    }

    @Test
    fun 传入流式回调时逐片透传且成功正文不重复拼接() = runBlocking {
        val deltas = mutableListOf<Pair<String, String>>()
        val streaming = ChapterGenerationService { _, _, onDelta ->
            onDelta?.invoke("", "思考")
            onDelta?.invoke("增量", "")
            onDelta?.invoke("", "过程")
            onDelta?.invoke("文本", "")
            AiResult.ok("  增量文本\n", reasoning = "思考过程")
        }
        val result = streaming.generateContent(
            modelId = 1L,
            chapterTitle = "第一章",
            instruction = "",
            summary = "主角入门",
            outlineBlock = "",
            memoryBlock = "",
            range = null,
            onDelta = { text, reasoning -> deltas += text to reasoning }
        )

        assertTrue(result.success)
        assertEquals("增量文本", result.text)
        assertEquals("思考过程", result.reasoning)
        assertEquals(
            listOf("" to "思考", "增量" to "", "" to "过程", "文本" to ""),
            deltas
        )
    }

    @Test
    fun 未传流式回调时仍使用非流式请求() = runBlocking {
        var callbackWasNull = false
        val nonStreaming = ChapterGenerationService { _, _, onDelta ->
            callbackWasNull = onDelta == null
            AiResult.ok(" 正文 ", reasoning = "思考")
        }

        val result = nonStreaming.complete(modelId = 1L, turns = emptyList())

        assertTrue(callbackWasNull)
        assertTrue(result.success)
        assertEquals("正文", result.text)
        assertEquals("思考", result.reasoning)
    }

    @Test
    fun 失败结果携带的部分正文和思考原样保留() = runBlocking {
        val partialText = "  未完成正文\n"
        val partialReasoning = "  尚未完成的思考\n"
        val failing = ChapterGenerationService { _, _, _ ->
            AiResult.failPartial(
                AiError.Network(IOException("连接关闭")),
                partialContent = partialText,
                reasoning = partialReasoning,
                truncated = true
            )
        }

        val result = failing.complete(modelId = 1L, turns = emptyList())

        assertFalse(result.success)
        assertEquals(partialText, result.text)
        assertEquals(partialReasoning, result.reasoning)
        assertEquals("网络连接失败", result.errorMessage)
    }

    @Test
    fun 输出后抛异常仍保留累积正文思考并透传所有片段() = runBlocking {
        val deltas = mutableListOf<Pair<String, String>>()
        val failing = ChapterGenerationService { _, _, onDelta ->
            onDelta?.invoke(" 第一段", "先想")
            onDelta?.invoke("\n第二段", "后想")
            throw IOException("连接中断")
        }

        val result = failing.complete(
            modelId = 1L,
            turns = emptyList(),
            onDelta = { text, reasoning -> deltas += text to reasoning }
        )

        assertFalse(result.success)
        assertEquals(" 第一段\n第二段", result.text)
        assertEquals("先想后想", result.reasoning)
        assertEquals("连接中断", result.errorMessage)
        assertEquals(listOf(" 第一段" to "先想", "\n第二段" to "后想"), deltas)
    }

    @Test
    fun 失败结果未携带片段时使用服务累积的正文和思考() = runBlocking {
        val failing = ChapterGenerationService { _, _, onDelta ->
            onDelta?.invoke("已收到的正文", "已收到的思考")
            AiResult.fail(AiError.Network(IOException("网络断开")))
        }

        val result = failing.complete(modelId = 1L, turns = emptyList(), onDelta = { _, _ -> })

        assertFalse(result.success)
        assertEquals("已收到的正文", result.text)
        assertEquals("已收到的思考", result.reasoning)
        assertEquals("网络连接失败", result.errorMessage)
    }

    @Test
    fun 失败时优先使用模型最终部分结果且不与流式缓存重复拼接() = runBlocking {
        val failing = ChapterGenerationService { _, _, onDelta ->
            onDelta?.invoke("原正文", "原思考")
            AiResult.failPartial(
                AiError.Network(IOException("续写失败")),
                reasoning = "原思考与续写思考",
                truncated = true
            ).copy(content = "原正文与续写片段")
        }

        val result = failing.complete(modelId = 1L, turns = emptyList(), onDelta = { _, _ -> })

        assertFalse(result.success)
        assertEquals("原正文与续写片段", result.text)
        assertEquals("原思考与续写思考", result.reasoning)
        assertEquals("网络连接失败", result.errorMessage)
    }

    @Test
    fun 仅有思考时异常也保留且空异常信息不被误判为成功() = runBlocking {
        val failing = ChapterGenerationService { _, _, onDelta ->
            onDelta?.invoke("", "只收到思考")
            throw IOException("")
        }

        val result = failing.complete(modelId = 1L, turns = emptyList(), onDelta = { _, _ -> })

        assertFalse(result.success)
        assertEquals("", result.text)
        assertEquals("只收到思考", result.reasoning)
        assertEquals("生成失败", result.errorMessage)
    }

    @Test
    fun 协程取消继续向调用方抛出() = runBlocking {
        val cancelling = ChapterGenerationService { _, _, onDelta ->
            onDelta?.invoke("部分正文", "部分思考")
            throw CancellationException("主动停止")
        }

        try {
            cancelling.complete(modelId = 1L, turns = emptyList(), onDelta = { _, _ -> })
            org.junit.Assert.fail("取消不能转换为普通失败结果")
        } catch (cancelled: CancellationException) {
            assertEquals("主动停止", cancelled.message)
        }
    }

    @Test
    fun 梗概失败时保留部分结果且不执行字数截断() = runBlocking {
        val partialText = "第一句。第二句。第三句。"
        val failing = ChapterGenerationService { _, _, _ ->
            AiResult.failPartial(
                AiError.Network(IOException("连接关闭")),
                partialContent = partialText,
                reasoning = "梗概思考",
                truncated = true
            )
        }

        val result = failing.generateSynopsis(
            modelId = 1L,
            chapterTitle = "第一章",
            instruction = "",
            range = 1..2
        )

        assertFalse(result.success)
        assertEquals(partialText, result.text)
        assertEquals("梗概思考", result.reasoning)
        assertEquals("网络连接失败", result.errorMessage)
        assertFalse(result.over)
        assertFalse(result.under)
    }

    @Test
    fun 正文生成异常时向调用方传递部分结果() = runBlocking {
        val failing = ChapterGenerationService { _, _, onDelta ->
            onDelta?.invoke("未完成的正文", "正文思考")
            throw IOException("请求中断")
        }

        val result = failing.generateContent(
            modelId = 1L,
            chapterTitle = "第一章",
            instruction = "",
            summary = "本章梗概",
            outlineBlock = "",
            memoryBlock = "",
            range = 1..2,
            onDelta = { _, _ -> }
        )

        assertFalse(result.success)
        assertEquals("未完成的正文", result.text)
        assertEquals("正文思考", result.reasoning)
        assertEquals("请求中断", result.errorMessage)
        assertFalse(result.over)
        assertFalse(result.under)
    }
}
