package com.lianwenqi.app.agent.rules

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.agent.data.AgentWriteOperationRepository
import com.lianwenqi.app.agent.data.entity.AgentSession
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationStatus
import com.lianwenqi.app.agent.data.entity.AgentWritePermissionPolicy
import com.lianwenqi.app.agent.data.entity.AgentWriteRiskLevel
import com.lianwenqi.app.agent.tool.AgentExecutionContext
import com.lianwenqi.app.agent.tool.AgentToolArgs
import com.lianwenqi.app.agent.write.AgentWriteExecutionService
import com.lianwenqi.app.agent.write.AgentWriteTransactionRunner
import com.lianwenqi.app.agent.write.RoomAgentWriteBusinessWriter
import com.lianwenqi.app.agent.write.RoomAgentWriteTransactionRunner
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.BookRepository
import com.lianwenqi.app.data.OutlineRepository
import com.lianwenqi.app.data.entity.Book
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentPreferenceRuleWriteTest {
    private lateinit var db: AppDatabase
    private lateinit var rules: AgentPreferenceRuleRepository
    private lateinit var operations: AgentWriteOperationRepository
    private lateinit var executionContext: AgentExecutionContext
    private var policy = AgentWritePermissionPolicy.ASK_EVERY_TIME

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        rules = AgentPreferenceRuleRepository(db)
        operations = AgentWriteOperationRepository(db)
        val sessionId = db.agentDao().insertSession(AgentSession(title = "规则测试"))
        val taskId = db.agentTaskDao().insertTask(AgentTask(sessionId = sessionId, title = "规则任务", userGoal = "管理规则"))
        executionContext = AgentExecutionContext(sessionId, taskId, 1, bookId = null)
    }

    @After fun tearDown() { db.close() }

    private fun service(runner: AgentWriteTransactionRunner = RoomAgentWriteTransactionRunner(db)) =
        AgentWriteExecutionService(operations, RoomAgentWriteBusinessWriter(db, BookRepository(db), OutlineRepository(db)),
            policyProvider = { policy }, transactionRunner = runner, preferenceRules = rules)

    private fun tools(service: AgentWriteExecutionService = service()) =
        AgentPreferenceRuleTools({ rules.all() }, { rules.get(it) }, { service.propose(it) }).create().associateBy { it.name }

    private fun args(block: JsonObjectBuilder.() -> Unit) = AgentToolArgs(buildJsonObject(block))

    @Test fun 新增默认关闭低风险自动执行且重复调用不重复新增() = runBlocking {
        val tool = tools().getValue("create_preference_rule")
        val args = args { put("content", "保留人物原名") }
        val results = List(3) { async { tool.execute(args, executionContext) } }.awaitAll()
        results.forEach { assertTrue(it.success); assertFalse(it.writeRequiresConfirmation) }
        assertEquals(1, rules.all().size)
        assertFalse(rules.all().single().enabled)
        val operation = operations.ofTask(executionContext.taskId).single()
        assertEquals(AgentWriteRiskLevel.LOW_RISK_WRITE, operation.riskLevel)
        assertEquals(AgentWriteOperationStatus.SUCCEEDED, operation.executionStatus)
        assertNotNull(operation.createdTargetId)
        assertTrue(runCatching { service().rollback(operation.id) }.isFailure)
        assertEquals(1, rules.all().size)
    }

    @Test fun 最高权限下编辑删除启用关闭仍等待逐项确认() = runBlocking {
        policy = AgentWritePermissionPolicy.AUTO_ALLOW_NORMAL
        val id = rules.create("使用第三人称", enabled = false)
        val tools = tools()
        val edit = tools.getValue("update_preference_rule").execute(args { put("ruleId", id); put("content", "使用第一人称") }, executionContext)
        val delete = tools.getValue("delete_preference_rule").execute(args { put("ruleId", id) }, executionContext)
        val enable = tools.getValue("set_preference_rule_enabled").execute(args { put("ruleId", id); put("enabled", true) }, executionContext)
        listOf(edit, delete, enable).forEach { assertTrue(it.writeRequiresConfirmation) }
        assertEquals("使用第三人称", rules.get(id)?.content)
        assertFalse(rules.get(id)!!.enabled)
        service().approveAndExecute(enable.writeOperationId!!)
        assertTrue(rules.get(id)!!.enabled)
        val disable = tools.getValue("set_preference_rule_enabled").execute(args { put("ruleId", id); put("enabled", false) }, executionContext)
        assertTrue(disable.writeRequiresConfirmation)
        assertTrue(rules.get(id)!!.enabled)
        service().reject(disable.writeOperationId!!)
        assertTrue(rules.get(id)!!.enabled)
    }

    @Test fun 预览后内容或启用状态变化旧操作确认后冲突() = runBlocking {
        val id = rules.create("保持人物口吻", enabled = true)
        val proposed = tools().getValue("update_preference_rule").execute(args { put("ruleId", id); put("content", "口吻简洁") }, executionContext)
        rules.setEnabled(listOf(id), false)
        val result = service().approveAndExecute(proposed.writeOperationId!!)
        assertEquals(AgentWriteOperationStatus.CONFLICT, result.executionStatus)
        assertEquals("保持人物口吻", rules.get(id)?.content)
        assertFalse(rules.get(id)!!.enabled)
    }

    @Test fun 预览后用户重命名会让旧操作冲突并保留名称正文和状态() = runBlocking {
        val id = rules.create("保持人物口吻", enabled = true, name = "人设规则")
        val proposed = tools().getValue("update_preference_rule").execute(args {
            put("ruleId", id); put("content", "口吻简洁")
        }, executionContext)
        rules.update(id, "保持人物口吻", name = "新的规则名称")
        val renamed = rules.get(id)
        val result = service().approveAndExecute(proposed.writeOperationId!!)
        assertEquals(AgentWriteOperationStatus.CONFLICT, result.executionStatus)
        assertEquals(renamed, rules.get(id))
    }

    @Test fun 确认编辑只改内容删除确认后才删除() = runBlocking {
        val id = rules.create("原规则", enabled = true, name = "用户命名规则")
        val edit = tools().getValue("update_preference_rule").execute(args { put("ruleId", id); put("content", "新规则") }, executionContext)
        assertEquals("原规则", rules.get(id)?.content)
        assertEquals(AgentWriteOperationStatus.SUCCEEDED, service().approveAndExecute(edit.writeOperationId!!).executionStatus)
        assertEquals("新规则", rules.get(id)?.content)
        assertEquals("用户命名规则", rules.get(id)?.name)
        assertTrue(rules.get(id)!!.enabled)
        val delete = tools().getValue("delete_preference_rule").execute(args { put("ruleId", id) }, executionContext)
        assertNotNull(rules.get(id))
        service().approveAndExecute(delete.writeOperationId!!)
        assertNull(rules.get(id))
    }

    @Test fun 绑定换书解绑和删书始终使用同一套全局规则() = runBlocking {
        val firstBook = db.bookDao().insert(Book(title = "第一本书"))
        val secondBook = db.bookDao().insert(Book(title = "第二本书"))
        val agentDao = db.agentDao()
        val tools = tools()
        val content = "所有任务都保留人物原名"
        val created = tools.getValue("create_preference_rule")
            .execute(args { put("content", content) }, executionContext)
        assertTrue(created.success)
        val id = rules.all().single().id
        val listTool = tools.getValue("list_preference_rules")
        val unboundList = listTool.execute(args {}, executionContext).contentJson

        suspend fun bind(bookId: Long?) {
            agentDao.bindBook(executionContext.sessionId, bookId, System.currentTimeMillis())
            executionContext = executionContext.copy(bookId = bookId)
        }

        bind(firstBook)
        assertEquals(unboundList, listTool.execute(args {}, executionContext).contentJson)
        val enable = tools.getValue("set_preference_rule_enabled")
            .execute(args { put("ruleId", id); put("enabled", true) }, executionContext)
        assertTrue(enable.writeRequiresConfirmation)
        assertTrue(rules.enabled().isEmpty())

        // 书籍在预览后发生变化，也不能改变本次操作的全局目标。
        bind(secondBook)
        val enabled = service().approveAndExecute(enable.writeOperationId!!)
        assertEquals(AgentWriteOperationStatus.SUCCEEDED, enabled.executionStatus)
        val enabledList = listTool.execute(args {}, executionContext).contentJson
        assertEquals(listOf(id), rules.enabled().map { it.id })
        assertTrue(AgentPreferenceRulePrompt.prepend("系统提示", rules.enabled()).contains(content))

        bind(null)
        assertEquals(enabledList, listTool.execute(args {}, executionContext).contentJson)
        BookRepository(db).deleteBook(firstBook)
        BookRepository(db).deleteBook(secondBook)
        assertNull(db.bookDao().getById(firstBook))
        assertNull(db.bookDao().getById(secondBook))
        assertEquals(enabledList, listTool.execute(args {}, executionContext).contentJson)
        val savedOperations = operations.ofTask(executionContext.taskId)
        assertEquals(2, savedOperations.size)
        assertTrue(savedOperations.all { it.bookId == 0L && it.bookTitleSnapshot == "全局规则偏好" })
    }

    @Test fun 写入事务提交失败规则和成功状态一起回滚() = runBlocking {
        val runner = object : AgentWriteTransactionRunner {
            override suspend fun <T> run(block: suspend () -> T): T = db.withTransaction {
                block()
                error("模拟事务提交失败")
            }
        }
        val result = tools(service(runner)).getValue("create_preference_rule")
            .execute(args { put("content", "不可留下半次写入") }, executionContext)
        assertFalse(result.success)
        assertTrue(rules.all().isEmpty())
        assertEquals(AgentWriteOperationStatus.FAILED, operations.get(result.writeOperationId!!)!!.executionStatus)
    }
}
