package com.lianwenqi.app.agent.preview

import com.lianwenqi.app.data.encodeOutlineFields
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentContentPreviewCodecTest {
    private fun text(type: String = AgentContentPreviewType.CONTENT) = AgentContentPreview(
        type = type,
        title = "第一章：归途",
        text = "  雨夜。\n\n“回家吧。”\n",
        chapterId = 11L
    )

    private fun outline(items: List<AgentPreviewOutlineItem> = listOf(
        AgentPreviewOutlineItem("自定义支线", "归途", "主角在雨夜返回故乡。")
    )) = AgentContentPreview(AgentContentPreviewType.OUTLINE, "本次大纲", outlineItems = items)

    @Test
    fun 三种预览完整往返且保留正文空白和自定义分类() {
        listOf(text(), text(AgentContentPreviewType.SYNOPSIS), outline()).forEach { preview ->
            val encoded = AgentContentPreviewCodec.encode(preview)
            assertEquals(preview, AgentContentPreviewCodec.decode(encoded))
        }
    }

    @Test
    fun 缺省可选字段兼容契约() {
        val decoded = AgentContentPreviewCodec.decode("""{"type":"SYNOPSIS","title":"梗概","text":"完整草稿"}""")
        assertEquals(AgentContentPreview(AgentContentPreviewType.SYNOPSIS, "梗概", "完整草稿"), decoded)
    }

    @Test
    fun 历史草稿不触发自动写入且新结果只允许绑定正文() {
        val oldJson = AgentContentPreviewCodec.encode(text())
        assertTrue("generationAction" !in oldJson)
        assertEquals(AgentGenerationAction.PREVIEW, AgentContentPreviewCodec.decode(oldJson)?.generationAction)
        listOf(AgentGenerationAction.CONFIRM_OVERWRITE, AgentGenerationAction.WRITTEN).forEach { action ->
            val draft = text().copy(sourceContentHash = "a".repeat(64), generationAction = action)
            assertEquals(draft, AgentContentPreviewCodec.decode(AgentContentPreviewCodec.encode(draft)))
            assertTrue(runCatching { AgentContentPreviewCodec.encode(draft.copy(chapterId = null)) }.isFailure)
            assertTrue(runCatching { AgentContentPreviewCodec.encode(draft.copy(sourceContentHash = null)) }.isFailure)
            assertTrue(runCatching { AgentContentPreviewCodec.encode(outline().copy(generationAction = action)) }.isFailure)
        }
    }

    @Test
    fun 损坏未知类型和不匹配结构返回null() {
        listOf(
            "", "   ", "null", "[]", "{", "普通消息",
            """{"type":"UNKNOWN","title":"未知","text":"正文"}""",
            """{"type":"CONTENT","title":"正文","text":"正文","extra":1}""",
            """{"type":"CONTENT","title":"正文","text":null}""",
            """{"type":"OUTLINE","title":"大纲","outlineItems":[{"category":"故事","title":"条目"}]}"""
        ).forEach { assertNull(it, AgentContentPreviewCodec.decode(it)) }
    }

    @Test
    fun 空白混用字段非法章节ID和空字符均拒绝且不截断() {
        val invalid = listOf(
            text().copy(title = " \n\t"),
            text().copy(text = " \n\t"),
            text().copy(chapterId = 0),
            text().copy(chapterId = -1),
            text().copy(title = "标题\u0000"),
            text().copy(text = "内容\u0000"),
            text().copy(outlineItems = outline().outlineItems),
            outline().copy(text = "藏在大纲中的文本"),
            outline().copy(chapterId = 11),
            outline(listOf(AgentPreviewOutlineItem(" ", "标题", "内容"))),
            outline(listOf(AgentPreviewOutlineItem("故事", " ", "内容"))),
            outline(listOf(AgentPreviewOutlineItem("故事", "标题", " ")))
        )
        invalid.forEach { preview ->
            assertTrue(preview.toString(), runCatching { AgentContentPreviewCodec.encode(preview) }.isFailure)
        }
    }

    @Test
    fun 正文上限完整保留而超限失败() {
        val atLimit = text().copy(text = "文".repeat(AgentContentPreviewCodec.MAX_TEXT_CHARS))
        assertEquals(atLimit, AgentContentPreviewCodec.decode(AgentContentPreviewCodec.encode(atLimit)))
        assertTrue(runCatching { AgentContentPreviewCodec.encode(atLimit.copy(text = atLimit.text + "多")) }.isFailure)
        assertTrue(runCatching {
            AgentContentPreviewCodec.encode(text().copy(title = "题".repeat(AgentContentPreviewCodec.MAX_TITLE_CHARS + 1)))
        }.isFailure)
    }

    @Test
    fun 大纲限制数量单项和总量() {
        val item = AgentPreviewOutlineItem("自定义", "条目", "内容")
        assertTrue(runCatching {
            AgentContentPreviewCodec.encode(outline(List(AgentContentPreviewCodec.MAX_OUTLINE_ITEMS + 1) { item }))
        }.isFailure)
        assertTrue(runCatching {
            AgentContentPreviewCodec.encode(outline(listOf(item.copy(
                content = "文".repeat(AgentContentPreviewCodec.MAX_OUTLINE_ITEM_CONTENT_CHARS + 1)
            ))))
        }.isFailure)
        assertTrue(runCatching {
            AgentContentPreviewCodec.encode(outline(List(7) { item.copy(content = "文".repeat(30_000)) }))
        }.isFailure)
    }

    @Test
    fun 结构化大纲沿用字段格式且拒绝损坏或没有实际内容的数组() {
        val content = encodeOutlineFields(listOf("显示标签" to "主角", "姓名" to "林舟", "经历" to "雨夜\n归家"))
        val preview = outline(listOf(AgentPreviewOutlineItem("CHARACTER", "主角", content)))
        assertEquals(preview, AgentContentPreviewCodec.decode(AgentContentPreviewCodec.encode(preview)))
        listOf("[损坏", "[]", "[1]", """[{"n":"姓名","v":1}]""", """[{"n":"显示标签","v":"主角"}]""").forEach { bad ->
            assertTrue(bad, runCatching {
                AgentContentPreviewCodec.encode(outline(listOf(AgentPreviewOutlineItem("人设", "主角", bad))))
            }.isFailure)
        }
    }

    @Test
    fun 结构化大纲落库契约拒绝无头错位空头重复头和未知字段() {
        val invalidContents = listOf(
            encodeOutlineFields(listOf("姓名" to "林舟", "经历" to "归家")),
            encodeOutlineFields(listOf("姓名" to "林舟", "显示标签" to "主角", "经历" to "归家")),
            encodeOutlineFields(listOf("显示标签" to " ", "姓名" to "林舟")),
            encodeOutlineFields(listOf("显示标签" to "主角", "显示标签" to "另一个标题", "姓名" to "林舟")),
            """[{"n":"显示标签","v":"主角"},{"n":"姓名","v":"林舟","extra":"不能丢弃"}]"""
        )
        invalidContents.forEach { content ->
            val preview = outline(listOf(AgentPreviewOutlineItem("人设", "主角", content)))
            assertTrue(content, runCatching { AgentContentPreviewCodec.encode(preview) }.isFailure)
            // 绕过 encode 生成脏存储，decode 也不能把首项正文误认为标题。
            val raw = Json.encodeToString(AgentContentPreview.serializer(), preview)
            assertNull(content, AgentContentPreviewCodec.decode(raw))
        }
    }

    @Test
    fun 大纲状态往返且旧草稿默认关闭两种状态() {
        listOf(false, true).forEach { pinned ->
            listOf(false, true).forEach { updatable ->
                val preview = outline(listOf(AgentPreviewOutlineItem(
                    "CHARACTER", "主角", "药师", pinned = pinned, updatable = updatable
                )))
                assertEquals(preview, AgentContentPreviewCodec.decode(AgentContentPreviewCodec.encode(preview)))
            }
        }
        val legacy = AgentContentPreviewCodec.decode(
            """{"type":"OUTLINE","title":"旧草稿","outlineItems":[{"category":"CHARACTER","title":"主角","content":"药师"}]}"""
        )
        assertEquals(AgentPreviewOutlineItem("CHARACTER", "主角", "药师"), legacy?.outlineItems?.single())
    }

    @Test
    fun 删除全部后的空草稿可以保存但生成入参仍拒绝空列表() {
        val empty = outline(emptyList())
        assertEquals(empty, AgentContentPreviewCodec.decode(AgentContentPreviewCodec.encode(empty)))
        assertTrue(runCatching { AgentContentPreviewCodec.validateToolInput(empty) }.isFailure)
    }

    @Test
    fun 解码同时限制原始长度和UTF8字节数() {
        assertNull(AgentContentPreviewCodec.decode(" ".repeat(AgentContentPreviewCodec.MAX_JSON_CHARS + 1)))
        val encoded = AgentContentPreviewCodec.encode(text().copy(text = "文".repeat(200_000)))
        val padding = AgentContentPreviewCodec.MAX_JSON_BYTES - encoded.toByteArray(Charsets.UTF_8).size + 1
        val oversized = " ".repeat(padding) + encoded
        assertTrue(oversized.length < AgentContentPreviewCodec.MAX_JSON_CHARS)
        assertNull(AgentContentPreviewCodec.decode(oversized))
    }
}
