package com.lianwenqi.app.agent.tool

import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentContentPreviewCodec
import com.lianwenqi.app.agent.preview.AgentContentPreviewType
import com.lianwenqi.app.agent.preview.AgentPreviewOutlineItem
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.outlineFieldsForDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPreviewToolsTest {
    private val context = AgentExecutionContext(1L, 2L, 3L, null)
    private val saved = mutableListOf<Pair<AgentExecutionContext, AgentContentPreview>>()
    private val tools = AgentPreviewTools { execution, preview ->
        saved += execution to preview
        42L
    }.create().associateBy { it.name }
    private val validator = AgentToolValidator()

    private fun args(tool: AgentTool, raw: JsonObject): AgentToolArgs {
        val parsed = validator.parse(tool, raw.toString())
        assertTrue(parsed.toString(), parsed is AgentToolParseResult.Success)
        return (parsed as AgentToolParseResult.Success).args
    }

    private fun outlineArgs(itemsJson: String) = buildJsonObject {
        put("title", "本次大纲")
        put("itemsJson", itemsJson)
    }

    private fun encodeItems(vararg items: AgentPreviewOutlineItem): String =
        Json.encodeToString(ListSerializer(AgentPreviewOutlineItem.serializer()), items.toList())

    @Test
    fun 正文与梗概无需绑定书籍即可保存完整草稿且结果只返回元数据() = runBlocking {
        val text = "  正文：雨夜\n\n归途\n".repeat(3_000)
        listOf(
            "preview_chapter_content" to AgentContentPreviewType.CONTENT,
            "preview_synopsis" to AgentContentPreviewType.SYNOPSIS
        ).forEach { (name, type) ->
            val tool = tools.getValue(name)
            val raw = buildJsonObject {
                put("title", " 第一章 ")
                put("text", text)
            }
            val result = tool.execute(args(tool, raw), context)
            assertTrue(result.success)
            val (execution, preview) = saved.last()
            assertSame(context, execution)
            assertEquals(AgentContentPreview(type, "第一章", text), preview)
            val payload = Json.parseToJsonElement(result.contentJson).jsonObject
            assertEquals(42L, payload.getValue("messageId").jsonPrimitive.long)
            assertEquals(type, payload.getValue("previewType").jsonPrimitive.content)
            assertFalse(payload.getValue("written").jsonPrimitive.boolean)
            assertFalse(payload.containsKey("text"))
            assertTrue(result.contentJson.length < 1_000)
            assertNull(result.writeOperationId)
            assertFalse(result.writeRequiresConfirmation)
        }
        assertEquals(2, saved.size)
    }

    @Test
    fun 可选章节ID被保留() = runBlocking {
        val tool = tools.getValue("preview_chapter_content")
        val raw = buildJsonObject {
            put("title", "第七章")
            put("text", "正文")
            put("chapterId", 71L)
        }
        assertTrue(tool.execute(args(tool, raw), context).success)
        assertEquals(71L, saved.single().second.chapterId)
    }

    @Test
    fun 参数缺失类型非法超限和越权字段被校验器拒绝() {
        val tool = tools.getValue("preview_chapter_content")
        listOf(
            "{}",
            """{"title":"章","text":12}""",
            """{"title":"章","text":"文","chapterId":0}""",
            """{"title":"章","text":"文","chapterId":-1}""",
            """{"title":"章","text":"文","chapterId":null}""",
            """{"title":"章","text":"文","bookId":999}""",
            buildJsonObject {
                put("title", "章")
                put("text", "文".repeat(AgentContentPreviewCodec.MAX_TEXT_CHARS + 1))
            }.toString()
        ).forEach { assertTrue(it.take(100), validator.parse(tool, it) is AgentToolParseResult.Failure) }
        assertTrue(validator.parse(tools.getValue("preview_outline"), """{"title":"纲","itemsJson":[]}""") is AgentToolParseResult.Failure)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun 空白内容虽为字符串仍拒绝且不会调用保存() = runBlocking {
        val tool = tools.getValue("preview_synopsis")
        listOf(" " to "正文", "标题" to " \n\t").forEach { (title, text) ->
            val raw = buildJsonObject { put("title", title); put("text", text) }
            assertFalse(tool.execute(args(tool, raw), context).success)
        }
        assertTrue(saved.isEmpty())
    }

    @Test
    fun 大纲归一内置分类保留自定义分类并复用现有字段格式() = runBlocking {
        val structured = encodeOutlineFields(listOf("显示标签" to "海港", "规则" to "夜间封港"))
        val raw = outlineArgs(encodeItems(
            AgentPreviewOutlineItem("人设", " 主角 ", "姓名：林舟\n性格：谨慎"),
            AgentPreviewOutlineItem(" 自定义势力 ", "海港", structured)
        ))
        val tool = tools.getValue("preview_outline")
        assertTrue(tool.execute(args(tool, raw), context).success)
        val preview = saved.single().second
        assertEquals(AgentContentPreviewType.OUTLINE, preview.type)
        assertEquals("", preview.text)
        assertEquals(listOf("CHARACTER", "自定义势力"), preview.outlineItems.map { it.category })
        val first = preview.outlineItems.first()
        assertEquals("主角", first.title)
        val fields = outlineFieldsForDisplay(first.title, first.content)
        assertEquals("显示标签" to "主角", fields.first())
        assertTrue(fields.contains("姓名" to "林舟"))
        assertTrue(fields.contains("性格" to "谨慎"))
        assertEquals(structured, preview.outlineItems.last().content)
    }

    @Test
    fun 结构化大纲无头或错位头会规范到首位且所有实际字段完整保留() = runBlocking {
        val tool = tools.getValue("preview_outline")
        val body = listOf("姓名" to "林舟", "经历" to "雨夜\n归家", "经历" to "另一个同名字段也保留")
        val variants = listOf(
            body to "条目标题",
            (body.take(1) + ("显示标签" to "实际显示名") + body.drop(1)) to "实际显示名",
            (listOf("显示标签" to " ") + body) to "条目标题"
        )
        variants.forEach { (original, expectedHead) ->
            val raw = outlineArgs(encodeItems(
                AgentPreviewOutlineItem("自定义势力", "条目标题", encodeOutlineFields(original))
            ))
            assertTrue(tool.execute(args(tool, raw), context).success)
            val preview = saved.last().second
            val item = preview.outlineItems.single()
            val fields = outlineFieldsForDisplay(item.title, item.content)
            assertEquals("显示标签" to expectedHead, fields.first())
            // 与 UI 的 drop(1) / 编辑器首项标题口径一致，第一项正文不能丢失。
            assertEquals(body, fields.drop(1))
            assertEquals(preview, AgentContentPreviewCodec.decode(AgentContentPreviewCodec.encode(preview)))
        }
        assertEquals(3, saved.size)
    }

    @Test
    fun 结构化大纲规范前严格拒绝非法字段未知数据和重复显示标签() = runBlocking {
        val tool = tools.getValue("preview_outline")
        listOf(
            """[{"n":"姓名","v":"林舟","extra":"不能静默丢弃"}]""",
            """[{"n":"姓名"}]""",
            """[{"n":12,"v":"林舟"}]""",
            """[{"n":"姓名","v":["林舟"]}]""",
            encodeOutlineFields(listOf("显示标签" to "甲", "显示标签" to "乙", "内容" to "正文")),
            encodeOutlineFields(List(AgentContentPreviewCodec.MAX_OUTLINE_FIELDS) { "字段$it" to "内容$it" })
        ).forEach { content ->
            val raw = outlineArgs(encodeItems(AgentPreviewOutlineItem("人设", "主角", content)))
            val result = tool.execute(args(tool, raw), context)
            assertFalse(content.take(100), result.success)
        }
        assertTrue(saved.isEmpty())
    }

    @Test
    fun 大纲拒绝无效数组字段类型未知字段空白和超量条目() = runBlocking {
        val tool = tools.getValue("preview_outline")
        val overCount = encodeItems(*Array(AgentContentPreviewCodec.MAX_OUTLINE_ITEMS + 1) {
            AgentPreviewOutlineItem("故事", "条目", "内容")
        })
        listOf(
            "{}", "[", "[]", "[1]",
            """[{"category":"故事","title":"标题"}]""",
            """[{"category":"故事","title":"标题","content":null}]""",
            """[{"category":"故事","title":"标题","content":"正文","bookId":999}]""",
            encodeItems(AgentPreviewOutlineItem(" ", "标题", "内容")),
            encodeItems(AgentPreviewOutlineItem("故事", "标题", " ")),
            overCount
        ).forEach { raw ->
            when (val parsed = validator.parse(tool, outlineArgs(raw).toString())) {
                is AgentToolParseResult.Success -> assertFalse(
                    raw.take(100), tool.execute(parsed.args, context).success
                )
                is AgentToolParseResult.Failure -> Unit
            }
        }
        assertTrue(saved.isEmpty())
    }

    @Test
    fun 保存失败不伪造成功且取消继续传播() = runBlocking {
        val raw = buildJsonObject { put("title", "标题"); put("text", "正文") }
        val badIdTool = AgentPreviewTools { _, _ -> 0L }.create().first()
        assertFalse(badIdTool.execute(args(badIdTool, raw), context).success)
        val rejectingTool = AgentPreviewTools { _, _ -> throw IllegalArgumentException("任务不属于当前会话") }
            .create().first()
        assertEquals("任务不属于当前会话", rejectingTool.execute(args(rejectingTool, raw), context).errorMessage)
        val cancellation = CancellationException("停止")
        val cancelled = AgentPreviewTools { _, _ -> throw cancellation }.create().first()
        try {
            cancelled.execute(args(cancelled, raw), context)
            org.junit.Assert.fail("取消必须传播")
        } catch (e: CancellationException) {
            assertSame(cancellation, e)
        }
    }
}
