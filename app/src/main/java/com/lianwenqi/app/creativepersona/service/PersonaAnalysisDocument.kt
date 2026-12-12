package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.creativepersona.data.CreativePersonaScene
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

/** Local, versioned analysis. External models always return prose, never this storage schema. */
@Serializable
data class PersonaEvidenceLink(
    val chapterId: Long? = null,
    val sceneId: Long? = null,
    val partKey: String? = null,
    val kind: String = "SUPPORT",
    val note: String = ""
)

@Serializable
data class PersonaInsight(
    val id: String,
    val category: String = "OTHER",
    val title: String,
    val originalText: String,
    val editedText: String? = null,
    val enabled: Boolean = true,
    val removed: Boolean = false,
    val hypothesis: Boolean = false,
    val evidence: List<PersonaEvidenceLink> = emptyList(),
    val counterExamples: String = "",
    val alternatives: String = "",
    val creativeImpact: String = ""
) {
    val text: String get() = editedText ?: originalText
    val linkedSceneCount: Int get() = evidence.mapNotNull { it.sceneId }.distinct().size
}

@Serializable
data class PersonaCoverage(
    val total: Int = 0,
    val complete: Int = 0,
    val partial: Int = 0,
    val restricted: Int = 0,
    val failed: Int = 0,
    val waiting: Int = 0,
    val unrun: Int = 0
) {
    val usable: Int get() = complete + partial
    val processed: Int get() = complete + partial + restricted + failed + waiting
    val hasGaps: Boolean get() = usable < total || partial > 0
    val label: String get() = "共 $total 个场景，$complete 个完整，$partial 个部分可用，$restricted 个受限，$failed 个其他失败，$waiting 个待补充，$unrun 个未运行"

    companion object {
        fun from(scenes: List<CreativePersonaScene>): PersonaCoverage = PersonaCoverage(
            total = scenes.size,
            complete = scenes.count { it.status == "COMPLETED" },
            partial = scenes.count { it.status == "PARTIAL" },
            restricted = scenes.count { it.status == "RESTRICTED" },
            failed = scenes.count { it.status == "FAILED" },
            waiting = scenes.count { it.status == "WAITING_INPUT" },
            unrun = scenes.count { it.status !in setOf("COMPLETED", "PARTIAL", "RESTRICTED", "FAILED", "WAITING_INPUT") }
        )
    }
}

@Serializable
data class PersonaAnalysisDocument(
    val schemaVersion: Int = 1,
    val revision: Long = 1,
    val originalReport: String,
    val editedReport: String? = null,
    val insights: List<PersonaInsight> = emptyList(),
    val coverage: PersonaCoverage = PersonaCoverage(),
    val roleInvalidated: Boolean = false,
    val roleSourceRevision: Long = 0,
    val roleCandidate: String? = null,
    val roleCandidateIsDraft: Boolean = false,
    val roleError: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    val report: String get() = editedReport ?: originalReport
    val enabledInsights: List<PersonaInsight> get() = insights.filter { it.enabled && !it.removed }
    /** Never reconstruct from the old report: disabled/deleted claims must stay out. */
    fun compilationMaterial(): String = enabledInsights.joinToString("\n\n") { "${it.title}\n${it.text}" }
    fun enabledFingerprint(): String = PersonaDocuments.hash(enabledInsights.joinToString("\u0000") { "${it.id}\u0001${it.text}" })
}

object PersonaDocuments {
    const val KEY = "analysis_v3"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    val valueCategories = listOf("INTIMACY", "HUMANITY", "DESIRE_MORALITY", "POWER", "SUFFERING", "FATE")
    val categoryNames = linkedMapOf(
        "CORE" to "人格核心", "PSYCHOLOGY" to "深层心理", "INTIMACY" to "亲密关系观",
        "HUMANITY" to "人性观", "DESIRE_MORALITY" to "欲望与道德观", "POWER" to "权力与控制观",
        "SUFFERING" to "痛苦与救赎观", "FATE" to "存在与命运观", "MOTIFS" to "反复母题",
        "INSTINCT" to "创作本能", "OTHER" to "其他分析"
    )

    fun read(raw: String): PersonaAnalysisDocument? = runCatching {
        val root = json.parseToJsonElement(raw) as? JsonObject
        root?.get(KEY)?.let { json.decodeFromJsonElement<PersonaAnalysisDocument>(it) }
    }.getOrNull()

    fun put(raw: String, value: PersonaAnalysisDocument): String {
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())
        val previous = root[KEY] as? JsonObject
        val encoded = json.encodeToJsonElement(value) as JsonObject
        return JsonObject(root + (KEY to JsonObject(previous.orEmpty() + encoded))).toString()
    }

    fun hash(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    private val sectionPrefix = Regex("""^(?:#{1,6}\s*|[-+*•>|]\s*|[（(]?[一二三四五六七八九十0-9]+[、.．）)]\s*|[【\[]\s*)+""")
    private val headingSeparator = Regex("""^[】\]*\s:：—–\-、|]+""")

    /** Tolerant section splitting; all non-heading prose survives, including unknown sections. */
    fun parse(report: String, scenes: List<CreativePersonaScene> = emptyList()): List<PersonaInsight> {
        val knownScenes = scenes.associateBy { it.id }
        val result = mutableListOf<PersonaInsight>()
        var title = "其他分析"
        var category = "OTHER"
        val paragraphs = StringBuilder()
        fun flush() {
            val text = paragraphs.toString().trim()
            if (text.isNotEmpty()) {
                val sceneLinks = Regex("(?:\\[|〔|【)?S(\\d+)(?:\\]|〕|】)?").findAll(text).mapNotNull { match ->
                    knownScenes[match.groupValues[1].toLongOrNull()]?.let { scene ->
                        PersonaEvidenceLink(chapterId = scene.chapterId, sceneId = scene.id,
                            note = scene.summary.take(600))
                    }
                }.distinctBy { it.sceneId }.toList()
                val knownChapters = scenes.groupBy { it.chapterId }
                val chapterLinks = Regex("(?:\\[|〔|【)?C(\\d+)(?:\\]|〕|】)?").findAll(text).mapNotNull { match ->
                    val chapter = match.groupValues[1].toLongOrNull()
                    knownChapters[chapter]?.takeIf { _ -> sceneLinks.none { it.chapterId == chapter } }?.let { linked ->
                        PersonaEvidenceLink(chapterId = chapter, note = linked.joinToString("\n") { it.summary }.take(600))
                    }
                }.distinctBy { it.chapterId }.toList()
                fun labeled(names: String): String = Regex("(?:^|\\n)\\s*(?:$names)[：:]\\s*([^\\n]*)")
                    .findAll(text).joinToString("\n") { it.groupValues[1] }
                val speculative = if (category in valueCategories) {
                    Regex("^(?:判断[：:]\\s*)?(?:可能|推测|假设|待核实|尚不能|依据不足|材料不足|无法判断|未观察到)").containsMatchIn(text.trimStart('*', ' '))
                } else Regex("可能|推测|假设|待核实|尚不能|依据不足").containsMatchIn(text)
                result += PersonaInsight(id = hash("$category\n$title\n$text\n${result.size}").take(24),
                    category = category, title = title, originalText = text,
                    hypothesis = speculative, enabled = !speculative, evidence = sceneLinks + chapterLinks,
                    counterExamples = labeled("反例|相反材料|反向线索"), alternatives = labeled("替代解释|其他解释"),
                    creativeImpact = labeled("创作影响|创作表现"))
            }
            paragraphs.clear()
        }
        report.lineSequence().forEach { line ->
            val clean = line.trim().removePrefix("```").trim().trim('*').trim()
            val heading = clean.replace(sectionPrefix, "").trim().trim('*').trimEnd('：', ':')
            val mapped = categoryNames.entries.firstOrNull { (_, name) ->
                heading == name || (heading.startsWith(name) && headingSeparator.containsMatchIn(heading.drop(name.length)))
            }
            val inline = mapped?.let { heading.drop(it.value.length).replace(headingSeparator, "").trim().trimEnd('*', '|').trim() }.orEmpty()
            val nested = mapped == null && category in valueCategories &&
                (clean.startsWith("###") || line.trim().startsWith("**")) &&
                heading.substringBefore('：').substringBefore(':') in setOf("判断", "依据", "反例", "例外", "创作影响", "创作表现", "替代解释", "触发条件")
            val isHeading = !nested && (mapped != null || clean.startsWith('#') ||
                (line.trim().startsWith("**") && line.trim().endsWith("**") && heading.length <= 45))
            if (isHeading && heading.isNotBlank()) {
                flush(); title = if (inline.isNotBlank()) requireNotNull(mapped).value else heading
                category = mapped?.key ?: when {
                    heading.contains("欲望") && heading.contains("恐惧") -> "CORE"
                    heading.contains("心理") -> "PSYCHOLOGY"
                    heading.contains("母题") || heading.contains("象征") -> "MOTIFS"
                    heading.contains("本能") -> "INSTINCT"
                    else -> "OTHER"
                }
                if (inline.isNotBlank()) paragraphs.appendLine(inline)
            } else if (line.trim() != "```" && line.trim() != "```markdown") paragraphs.appendLine(line)
        }
        flush()
        if (result.isEmpty() && report.isNotBlank()) result += PersonaInsight(
            id = hash(report).take(24), title = "完整分析", originalText = report, category = "OTHER")
        return result
    }
}
