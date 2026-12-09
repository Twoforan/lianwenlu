package com.lianwenqi.app.agent.novel

import com.lianwenqi.app.agent.model.AgentPlan
import com.lianwenqi.app.agent.model.AgentPlanStep
import com.lianwenqi.app.agent.model.AgentRiskLevel
import kotlinx.serialization.Serializable
import java.security.MessageDigest

object AgentNovelTarget {
    const val CONTENT = "content"
    const val CHARACTERS = "characters"
    const val WORLD = "world"
    val all = setOf(CONTENT, CHARACTERS, WORLD)
    fun label(target: String): String = when (target) {
        CONTENT -> "正文"
        CHARACTERS -> "人设"
        WORLD -> "世界观"
        else -> target
    }
}

@Serializable
data class AgentNovelSource(
    val path: String,
    val name: String,
    val length: Int,
    val fingerprint: String
)

@Serializable
data class AgentNovelExtractionSpec(
    val bookId: Long,
    val targets: List<String>,
    val sources: List<AgentNovelSource>,
    /** 仅用于识别旧计划；旧 request 不是当前自定义要求入口，仍禁止恢复。 */
    val request: String = "",
    /** 仅反序列化旧计划以阻止旧来源混用；新任务始终为空，不读取附件作为规则。 */
    val ruleSources: List<AgentNovelSource> = emptyList(),
    val rulesVersion: Int = 0,
    /** 仅本次任务的领域要求；优先于全局规则，不携带文件、书籍或写入授权。 */
    val customRequirements: String = ""
)

/** 原文中的正文写入段；多个短章可归入同一模型批次，但仍逐章建章。 */
@Serializable
data class AgentNovelContentSegment(
    val start: Int,
    val end: Int,
    val title: String
)

/** 原文的 UTF-16 半开区间；正文按 contentSegments 保存，不让模型重写原文。 */
@Serializable
data class AgentNovelBatch(
    val sourceIndex: Int,
    val start: Int,
    val end: Int,
    val title: String,
    /** 旧计划缺省为空；执行器向后兼容为一个原有章节段。 */
    val contentSegments: List<AgentNovelContentSegment> = emptyList()
)

data class AgentNovelInput(val path: String, val name: String, val text: String)

object AgentNovelExtractionPlans {
    const val GLOBAL_RULES_VERSION = 2
    const val CAPABILITY = "EXTRACT_NOVEL_BATCH"
    const val OFFER_THRESHOLD = 100_000L
    const val BATCH_CHARS = 50_000
    const val MAX_BATCHES = 2_000
    const val MAX_PLAN_CHARS = 2 * 1024 * 1024
    /** 与输入框共享的 UTF-16 字符上限；去除首尾空白后计数。 */
    const val MAX_CUSTOM_REQUIREMENTS_CHARS = 8_000

    internal fun normalizeCustomRequirements(value: String): String {
        val normalized = value.trim()
        require(normalized.length <= MAX_CUSTOM_REQUIREMENTS_CHARS) {
            "本次拆书要求最多 $MAX_CUSTOM_REQUIREMENTS_CHARS 字"
        }
        require(value.none { Character.isISOControl(it) && it !in "\n\r\t" }) {
            "本次拆书要求包含无效控制字符"
        }
        return normalized
    }

    /** 按提取后的文字计数，不计空白、文件名、JSON 或图片字节。 */
    fun plainCharCount(text: String): Long {
        var count = 0L
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            if (!Character.isWhitespace(codePoint) && !Character.isSpaceChar(codePoint)) count++
            index += Character.charCount(codePoint)
        }
        return count
    }

    fun shouldOffer(charCount: Long, goal: String, hasText: Boolean): Boolean =
        charCount > OFFER_THRESHOLD || (hasText && Regex("拆书|拆解小说|提取人设|提取世界观").containsMatchIn(goal))

    fun fingerprint(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    fun build(
        bookId: Long,
        targets: Set<String>,
        inputs: List<AgentNovelInput>,
        rulesVersion: Int = GLOBAL_RULES_VERSION,
        customRequirements: String = ""
    ): AgentPlan {
        require(bookId > 0) { "请先绑定书籍" }
        require(targets.isNotEmpty() && targets.all { it in AgentNovelTarget.all }) { "请选择有效的拆书范围" }
        require(inputs.isNotEmpty() && inputs.all { it.path.isNotBlank() && it.text.isNotBlank() }) {
            "拆书原文为空或已无法读取，请重新上传"
        }
        val spec = AgentNovelExtractionSpec(
            bookId = bookId,
            targets = AgentNovelTarget.all.filter { it in targets },
            sources = inputs.map { AgentNovelSource(it.path, it.name, it.text.length, fingerprint(it.text)) },
            rulesVersion = rulesVersion,
            customRequirements = normalizeCustomRequirements(customRequirements)
        )
        require(rulesVersion in 0..GLOBAL_RULES_VERSION) { "拆书规则版本无效" }
        require(rulesVersion != 0 || spec.customRequirements.isEmpty()) { "本次拆书要求需要冻结规则，请重新创建拆书任务" }
        require(inputs.map { it.path }.distinct().size == inputs.size) { "拆书原文来源重复" }
        val batches = inputs.flatMapIndexed { sourceIndex, input -> split(sourceIndex, input) }
        require(batches.size <= MAX_BATCHES) { "原文需要 ${batches.size} 批，超过 $MAX_BATCHES 批，请分次上传" }
        val scope = spec.targets.joinToString("、", transform = AgentNovelTarget::label)
        return AgentPlan(
            taskTitle = "拆书：$scope",
            goalSummary = "将 ${inputs.size} 份原文分 ${batches.size} 批拆解为$scope，并逐批保存到绑定书籍",
            thinkingSummary = if (spec.customRequirements.isEmpty()) {
                "检测完整原文并按章节、段落分批；优先应用 Agent 设置中已启用的全局规则，未规定的内容使用默认规则"
            } else {
                "检测完整原文并按章节、段落分批；优先应用本次自定义拆书要求，其次为 Agent 已启用全局规则，最后使用默认规则"
            },
            novelExtraction = spec,
            steps = batches.mapIndexed { index, batch ->
                AgentPlanStep(
                    stepId = "novel_${index + 1}",
                    title = "拆书 ${index + 1}/${batches.size}：${batch.title}".take(120),
                    description = "处理《${inputs[batch.sourceIndex].name.take(100)}》第 ${batch.start + 1}–${batch.end} 字，提取$scope",
                    capabilityKey = CAPABILITY,
                    expectedOutput = "本批原文按所选范围保存到绑定书籍；读取已存设定后整合更新并消除重复",
                    dependencies = if (index == 0) emptyList() else listOf("novel_$index"),
                    riskLevel = AgentRiskLevel.MEDIUM,
                    novelBatch = batch
                )
            }
        )
    }

    /** 专用计划不经过模型的 30 步归一化，且必须完整覆盖全部原文。 */
    fun validate(plan: AgentPlan): List<String> = buildList {
        val spec = plan.novelExtraction ?: run {
            if (plan.steps.any { it.novelBatch != null || it.capabilityKey == CAPABILITY }) add("缺少拆书来源清单")
            return@buildList
        }
        if (spec.bookId <= 0) add("拆书未绑定书籍")
        if (spec.targets.isEmpty() || spec.targets.distinct().size != spec.targets.size ||
            spec.targets.any { it !in AgentNovelTarget.all }) add("拆书范围无效")
        if (spec.sources.isEmpty() || spec.sources.map { it.path }.distinct().size != spec.sources.size) add("拆书来源为空或重复")
        if (spec.sources.any { it.path.isBlank() || it.length <= 0 || !Regex("[a-f0-9]{64}").matches(it.fingerprint) }) add("拆书来源清单无效")
        if (plan.steps.isEmpty() || plan.steps.size > MAX_BATCHES) add("拆书批次数量无效")
        if (spec.rulesVersion !in 0..GLOBAL_RULES_VERSION) add("拆书规则版本无效")
        if (spec.request.isNotBlank() || spec.ruleSources.isNotEmpty()) {
            add("旧版拆书任务包含已停用的规则来源，请重新导入小说原文，按 Agent 全局规则开始拆书；已保存内容保留")
        }
        runCatching { normalizeCustomRequirements(spec.customRequirements) }.exceptionOrNull()?.let {
            add(it.message ?: "本次拆书要求无效")
        }
        if (spec.rulesVersion == 0 && spec.customRequirements.isNotBlank()) {
            add("本次拆书要求需要冻结规则，请重新创建拆书任务")
        }
        val ends = IntArray(spec.sources.size)
        var previousSource = 0
        plan.steps.forEachIndexed { index, step ->
            val batch = step.novelBatch
            if (step.capabilityKey != CAPABILITY || batch == null) {
                add("拆书计划含无效批次")
            } else if (batch.sourceIndex !in spec.sources.indices) {
                add("拆书批次引用不存在的来源")
            } else {
                if (batch.sourceIndex < previousSource || batch.start != ends[batch.sourceIndex] ||
                    batch.end <= batch.start || batch.end > spec.sources[batch.sourceIndex].length ||
                    batch.end.toLong() - batch.start > BATCH_CHARS || batch.title.isBlank() || batch.title.length > 100) {
                    add("拆书批次范围不完整或超过单批上限")
                }
                if (batch.contentSegments.isNotEmpty()) {
                    var segmentEnd = batch.start
                    batch.contentSegments.forEach { segment ->
                        if (segment.start != segmentEnd || segment.end <= segment.start || segment.end > batch.end ||
                            segment.end.toLong() - segment.start > BATCH_CHARS ||
                            segment.title.isBlank() || segment.title.length > 100) {
                            add("拆书批次正文片段范围无效")
                        }
                        segmentEnd = segment.end
                    }
                    if (segmentEnd != batch.end) add("拆书批次正文片段未完整覆盖原文")
                }
                ends[batch.sourceIndex] = batch.end
                previousSource = batch.sourceIndex
            }
            val expected = if (index == 0) emptyList() else listOf(plan.steps[index - 1].stepId)
            if (step.dependencies != expected) add("拆书批次必须顺序执行")
        }
        if (spec.sources.indices.any { ends[it] != spec.sources[it].length }) add("拆书计划未覆盖全部原文")
    }.distinct()

    private fun split(sourceIndex: Int, input: AgentNovelInput): List<AgentNovelBatch> {
        val headings = CHAPTER_HEADING.findAll(input.text).toList()
        val starts = (listOf(0) + headings.map { it.range.first }).distinct()
        val baseTitle = input.name.substringBeforeLast('.').ifBlank { "导入原文" }.take(65)
        val segments = buildList {
            starts.forEachIndexed { chapterIndex, start ->
                val end = starts.getOrNull(chapterIndex + 1) ?: input.text.length
                val heading = headings.firstOrNull { it.range.first == start }?.value?.trim()
                val title = heading?.take(80) ?: if (headings.isEmpty()) baseTitle else "$baseTitle · 前言"
                var cursor = start
                var part = 1
                while (cursor < end) {
                    val hardEnd = minOf(cursor + BATCH_CHARS, end)
                    var cut = hardEnd
                    if (hardEnd < end) {
                        val paragraphEnd = input.text.lastIndexOf("\n\n", hardEnd - 2)
                        val lineEnd = input.text.lastIndexOf('\n', hardEnd - 1)
                        if (paragraphEnd >= cursor + BATCH_CHARS / 2) cut = paragraphEnd + 2
                        else if (lineEnd >= cursor + BATCH_CHARS / 2) cut = lineEnd + 1
                        if (cut > cursor && Character.isHighSurrogate(input.text[cut - 1]) &&
                            cut < input.text.length && Character.isLowSurrogate(input.text[cut])) cut--
                    }
                    val partTitle = if (cursor == start && cut == end) title else "$title（分段 $part）"
                    add(AgentNovelContentSegment(cursor, cut, partTitle.take(100)))
                    cursor = cut
                    part++
                }
            }
        }

        val batches = mutableListOf<AgentNovelBatch>()
        val pendingSegments = mutableListOf<AgentNovelContentSegment>()
        var pendingLength = 0
        fun flushBatch() {
            if (pendingSegments.isEmpty()) return
            val first = pendingSegments.first()
            val last = pendingSegments.last()
            val batchTitle = if (pendingSegments.size == 1) first.title
                else "${first.title} 等 ${pendingSegments.size} 段"
            batches += AgentNovelBatch(
                sourceIndex = sourceIndex,
                start = first.start,
                end = last.end,
                title = batchTitle.take(100),
                contentSegments = pendingSegments.toList()
            )
            pendingSegments.clear()
            pendingLength = 0
        }
        segments.forEach { segment ->
            val segmentLength = segment.end - segment.start
            require(segmentLength in 1..BATCH_CHARS) { "拆书正文片段超过单批安全上限" }
            if (pendingSegments.isNotEmpty() && pendingLength + segmentLength > BATCH_CHARS) flushBatch()
            pendingSegments += segment
            pendingLength += segmentLength
            if (pendingLength == BATCH_CHARS) flushBatch()
        }
        flushBatch()
        require(batches.size <= MAX_BATCHES) { "拆书超过 $MAX_BATCHES 批，请分次上传" }
        return batches
    }

    private val CHAPTER_HEADING = Regex(
        "^[\\t \\u3000]*(?:第[零〇一二三四五六七八九十百千万两0-9]{1,20}[章回节][^\\r\\n]{0,80}|[Cc][Hh][Aa][Pp][Tt][Ee][Rr] +[0-9]{1,8}[^\\r\\n]{0,80})$",
        RegexOption.MULTILINE
    )
}
