package com.lianwenqi.app.agent.tool

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentToolRegistryTest {

    private fun tool(
        name: String = "get_outline",
        permission: AgentToolPermission = AgentToolPermission.READ_ONLY
    ) = AgentTool(
        toolKey = name,
        name = name,
        description = "测试工具",
        capabilityKey = "READ_OUTLINE",
        permissionLevel = permission,
        execute = { _, _ -> AgentToolResult.ok("{}") }
    )

    @Test
    fun 注册并查询只读工具() {
        val registry = AgentToolRegistry()
        registry.register(tool())
        assertEquals("get_outline", registry.findByName("get_outline")?.name)
        assertEquals("get_outline", registry.findByKey("get_outline")?.name)
        assertEquals(1, registry.allReadOnly().size)
        assertEquals(1, registry.toSpecs().size)
        assertTrue(registry.isRegisteredReadOnly("get_outline"))
        assertNull(registry.findByName("missing"))
    }

    @Test
    fun 重复注册被拒绝() {
        val registry = AgentToolRegistry()
        registry.register(tool())
        val result = runCatching { registry.register(tool()) }
        assertTrue(result.isFailure)
    }

    @Test
    fun 受控写入工具可注册而删除工具被拒绝() {
        val registry = AgentToolRegistry()
        registry.register(tool("write_outline", AgentToolPermission.UPDATE))
        assertEquals("write_outline", registry.findByName("write_outline")?.name)
        assertEquals(0, registry.allReadOnly().size)

        val result = runCatching {
            registry.register(tool("delete_outline", AgentToolPermission.DELETE))
        }
        assertTrue(result.isFailure)
        assertNull(registry.findByName("delete_outline"))
    }

    @Test
    fun 生成工具可注册且不计入只读工具() {
        val registry = AgentToolRegistry()
        registry.register(
            tool("generate_chapter_synopsis", AgentToolPermission.GENERATE).copy(
                capabilityKey = "GENERATE_SYNOPSIS"
            )
        )
        assertEquals(
            "generate_chapter_synopsis",
            registry.findByCapability("GENERATE_SYNOPSIS").single().name
        )
        assertEquals(0, registry.allReadOnly().size)
        assertEquals(1, registry.toSpecs().size)
    }

    @Test
    fun 预览工具按能力注册为草稿权限且不扩展正式写入权限() {
        val registry = AgentToolRegistry()
        val previews = AgentPreviewTools { _, _ -> 1L }.create()
        registry.registerAll(previews)
        assertEquals(
            setOf("preview_chapter_content", "preview_outline", "preview_synopsis"),
            registry.all().map { it.name }.toSet()
        )
        previews.forEach { preview ->
            assertEquals(AgentToolPermission.GENERATE, preview.permissionLevel)
            assertTrue(preview.description.contains("AI 回复后"))
            assertTrue(preview.description.contains("预览按钮"))
            assertEquals(preview, registry.findByCapability(preview.capabilityKey).single())
            assertTrue(com.lianwenqi.app.agent.model.AgentCapabilityCatalog.find(preview.capabilityKey) != null)
            assertTrue(com.lianwenqi.app.agent.execution.AgentExecutionPolicy.isCapabilityExecutable(preview.capabilityKey))
            assertTrue(!com.lianwenqi.app.agent.execution.AgentExecutionPolicy.isWriteCapability(preview.capabilityKey))
        }
        assertEquals(0, registry.allReadOnly().size)
        assertEquals(3, registry.toSpecs().size)
        val content = registry.findByName("preview_chapter_content")!!
        val properties = kotlinx.serialization.json.Json.parseToJsonElement(content.parametersSchemaJson())
            .let { it as kotlinx.serialization.json.JsonObject }
        val required = properties.getValue("required") as kotlinx.serialization.json.JsonArray
        assertEquals(listOf("title", "text"), required.map { (it as kotlinx.serialization.json.JsonPrimitive).content })
        assertTrue(runCatching { registry.register(tool("delete_anything", AgentToolPermission.DELETE)) }.isFailure)
        assertTrue(runCatching { registry.register(tool("batch_write", AgentToolPermission.BATCH_WRITE)) }.isFailure)
    }

    @Test
    fun 非法工具名被拒绝() {
        val registry = AgentToolRegistry()
        val result = runCatching { registry.register(tool("Get Outline")) }
        assertTrue(result.isFailure)
    }

    @Test
    fun 按能力查询() {
        val registry = AgentToolRegistry()
        registry.register(tool("get_outline"))
        registry.register(
            tool("get_chapter_synopsis").copy(
                capabilityKey = "READ_CHAPTER_SYNOPSIS"
            )
        )
        assertEquals(1, registry.findByCapability("READ_OUTLINE").size)
        assertEquals(1, registry.findByCapability("READ_CHAPTER_SYNOPSIS").size)
        assertTrue(registry.findByCapability("READ_CHAPTER_CONTENT").isEmpty())
    }
}
