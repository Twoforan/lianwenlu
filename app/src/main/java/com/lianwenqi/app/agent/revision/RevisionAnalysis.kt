package com.lianwenqi.app.agent.revision

import androidx.room.withTransaction
import com.lianwenqi.app.agent.data.*
import com.lianwenqi.app.agent.data.entity.*
import com.lianwenqi.app.ai.*
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable

@Serializable
internal data class Progress(
    val label: String, val expected: Int = 0, val attempts: Int = 0, val estimate: Long = 0,
    val inflight: String = "", val smaller: Int = 0, val extra: Int = 0, val approved: Int = 0,
    val completed: List<String> = emptyList(),
    val prompt: Int? = 0, val output: Int? = 0, val cached: Int? = 0, val elapsed: Long = 0
) {
    val needsConsent get() = inflight.isNotEmpty() || extra > approved
    val usage get() = "预计 $expected 次 · 已请求 $attempts 次 · 累计预计输入 $estimate Token\n输入 ${prompt ?: "未知"} / 输出 ${output ?: "未知"} · 缓存 ${cached ?: "未知"} · ${elapsed / 1000}s"
}

internal class RevisionPending(message: String) : Exception(message)
private class Reduce(val window: Int) : Exception()

internal suspend fun RevisionService.allowRetry(id: Long, observed: Progress) = db.withTransaction {
    val p = requireNotNull(dao.read<Progress>(id, "progress"))
    require(p == observed && tasks.getTask(id)?.status == AgentTaskStatus.PAUSED && p.needsConsent)
    // An interrupted send may have been billed even though no usage reached the device.
    val previous = if (p.inflight.isNotBlank() && p.label.contains("预计")) p.copy(prompt = null, output = null, cached = null) else p
    tasks.resetExecutionAttemptsAfterProgress(id)
    dao.save(id, "progress", previous.copy(inflight = "", approved = p.extra, label = "已确认继续"))
}

internal suspend fun RevisionService.analyze(task: AgentTask, runId: String, control: suspend () -> Unit): AgentFinalAnswerSaveRequest = withContext(Dispatchers.IO) {
    val id = task.id
    val input = input(id)
    val requests = AgentModelRequestRepository(db)
    val nodes = AgentExecutionNodeRepository(db)
    var p = requireNotNull(dao.read<Progress>(id, "progress")) { "计划检查点已丢失" }
    fun route(): String {
        val extracted = p.completed.count { it.startsWith("result:${RevisionPlanner.EXTRACT}:") }
        val compared = p.completed.count { it.startsWith("result:${RevisionPlanner.COMPARE}:") }
        return when {
            extracted > 0 -> "提取事实 $extracted 批 · 统一整合 $compared 次"
            compared > 0 -> "分组整理 $compared 次"
            else -> "整包直发"
        }
    }
    fun answer(review: Review) = AgentFinalAnswerSaveRequest(
        "《${input.bookTitle}》· ${input.modelName} · ${input.sources.size} 份资料 ${input.sources.sumOf { it.chars.toLong() }} 字符 · 已核对 ${input.items.size} 条大纲\n" +
            "${route()} · ${review.status} · ${review.proposals.size} 组建议，${review.conflicts.size} 项争议\n${p.usage}",
        p.prompt ?: AgentMessage.PROMPT_TOKENS_UNKNOWN, p.output ?: 0, p.cached ?: AgentMessage.CACHE_TOKENS_UNKNOWN)
    dao.read<Review>(id, "review")?.let { return@withContext answer(it) }
    if (p.inflight.isNotBlank()) throw RevisionPending("上次请求可能已计费，未自动重发。请确认是否重试该批。")
    validate(id, input)
    val sources = sources(id, input)
    checkAnalysisScope(input)
    suspend fun store(next: Progress) {
        db.withTransaction {
            control()
            require(dao.read<Progress>(id, "progress") == p) { "执行检查点已变化" }
            dao.save(id, "progress", next)
        }
        p = next
    }
    suspend fun request(call: RevisionCall, index: Int): String {
        control()
        val window = RevisionPlanner.window(p.smaller.takeIf { it > 0 } ?: input.window)
        require(RevisionPlanner.fits(call.tokens, window))
        val slot = "result:${call.stage}:$index:" + digest(call.turns.joinToString("\u0000") { it.content })
        // Recovery is allowed to reuse a verified checkpoint, never to silently resend a consumed slot.
        if (index <= p.completed.size) {
            require(p.completed[index - 1] == slot) { "计划分批已变化，请重新分析" }
            return requireNotNull(dao.read<String>(id, slot)) { "已完成批次的数据丢失，未自动重发" }
        }
        require(index == p.completed.size + 1) { "批次顺序异常，已停止" }
        // 提取可能耗时很久。传输旧条目前再次核查，不能把等待期间已归档的内容发到归并请求。
        val endpoint = validate(id, input)
        if (call.stage == RevisionPlanner.COMPARE) checkAnalysisScope(input)
        val position = index + if (p.smaller > 0) 1 else 0
        val label = "${call.stage} $position/${p.expected} · 预计 ${call.tokens} Token"
        val started = p.copy(label = label, inflight = slot, attempts = p.attempts + 1, estimate = p.estimate + call.tokens)
        val (node, record) = db.withTransaction {
            control()
            check(dao.read<Progress>(id, "progress") == p && p.inflight.isEmpty()) { "发送许可已使用" }
            val node = nodes.createNode(id, AgentNodeType.ANALYZE_RESULT, label, "revision:${started.attempts}")
            nodes.updateStatus(node, AgentNodeStatus.RUNNING)
            val record = requests.begin(id, node, runId, index, input.modelId, input.modelName)
            dao.save(id, "progress", started)
            node to record
        }
        p = started
        val limit = minOf(input.output.takeIf { it > 0 } ?: 16_384, window - call.tokens.toInt())
        val start = System.currentTimeMillis()
        val result = client.revisionOnce(endpoint.copy(maxTokens = limit), call.turns)
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(0)
        val usage = result.cacheUsage
        fun total(a: Int?, b: Int?) = if (a != null && b != null) a + b else null
        val measured = p.copy(prompt = total(p.prompt, usage.promptTokens), output = total(p.output, usage.completionTokens),
            cached = total(p.cached, usage.cachedTokens), elapsed = p.elapsed + elapsed)
        val failure = when {
            result.truncated -> "未收到完整结束标记或输出被截断，请核对接口与输出上限"
            result.error is AiError.Timeout || (result.error as? AiError.Network)?.cause is java.io.InterruptedIOException ->
                "模型请求超时，可能已计费"
            !result.success -> (result.error as? AiError.Server)?.let { "请求被拒绝（HTTP ${it.code}）" } ?: "模型请求失败，可能已计费"
            result.toolCalls.isNotEmpty() || result.leakedToolSyntax -> "响应含未授权的工具调用"
            else -> try {
                if (call.stage == RevisionPlanner.EXTRACT) RevisionProtocol.facts(result.content, call.evidence)
                else RevisionProtocol.changes(result.content, input, call.ids, call.evidence)
                null
            } catch (_: Exception) { "返回格式、字段、权限或证据校验未通过" }
        }
        val error = result.error as? AiError.Server
        val reduced = if (error?.code == 400 && call.stage == RevisionPlanner.DIRECT && p.smaller == 0) {
            Regex("""(?i)maximum context length (?:is|of) ([0-9,]+) tokens""").find(error.body.orEmpty())
                ?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()?.takeIf { it in 1 until window && it < call.tokens }
        } else null
        db.withTransaction {
            control()
            check(dao.read<Progress>(id, "progress") == started)
            if (failure == null) {
                dao.save(id, slot, result.content)
                tasks.resetExecutionAttemptsAfterProgress(id)
                requests.succeed(record.id, elapsed, result.content.length, 0)
                requests.markApplied(record.id)
                nodes.updateStatus(node, AgentNodeStatus.COMPLETED)
            } else {
                requests.fail(record.id, "REVISION", failure, elapsed)
                nodes.updateStatus(node, AgentNodeStatus.FAILED, errorMessage = failure)
            }
            p = measured.copy(inflight = if (failure == null || reduced != null) "" else slot,
                completed = if (failure == null) p.completed + slot else p.completed,
                smaller = reduced ?: p.smaller, label = failure ?: "$label · 已保存")
            dao.save(id, "progress", p)
        }
        if (reduced != null) throw Reduce(reduced)
        if (failure != null) throw RevisionPending("$failure；未自动重发，重试可能产生费用。")
        return result.content
    }
    suspend fun process(window: Int): Review {
        val planner = RevisionPlanner(input, window)
        val schedule = planner.plan(sources)
        val estimatedCalls = schedule.expected + if (p.smaller > 0) 1 else 0
        val label = if (p.smaller > 0) "窗口拒绝后改用 ${p.smaller} Token · " else ""
        store(p.copy(label = "${label}预计 $estimatedCalls 次 · ${input.items.size} 条大纲", expected = estimatedCalls))
        val facts = schedule.extract.flatMapIndexed { i, call ->
            RevisionProtocol.facts(request(call, i + 1), call.evidence)
        }
        val compare = if (schedule.extract.isEmpty()) schedule.compare else planner.comparisons(facts)
        val extra = compare.size - schedule.compare.size
        if (extra > p.approved) {
            val prompt = "归并需追加 $extra 次请求，预计额外 ${compare.drop(schedule.compare.size).sumOf { it.tokens }} Token，是否继续？"
            store(p.copy(label = prompt, extra = extra))
            throw RevisionPending(prompt)
        }
        if (extra > 0) store(p.copy(expected = estimatedCalls + extra))
        val responses = compare.mapIndexed { i, call ->
            RevisionProtocol.changes(request(call, i + 1 + schedule.extract.size), input, call.ids, call.evidence)
        }
        val book = input.scope.bookId
        return RevisionEdits.review(input, responses, db.outlineDao().getByBook(book) + db.outlineDao().archived(book))
    }
    val review = try { process(p.smaller.takeIf { it > 0 } ?: input.window) } catch (e: Reduce) { process(e.window) }
    db.withTransaction {
        control()
        dao.save(id, "review", review)
        dao.save(id, "progress", p.copy(label = review.status))
    }
    answer(review)
}
