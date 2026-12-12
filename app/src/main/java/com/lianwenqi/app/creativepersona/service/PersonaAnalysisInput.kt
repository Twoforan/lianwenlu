package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.creativepersona.data.CreativePersonaScene
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

@Serializable
enum class PersonaAnalysisInputMode { AUTO_ABSTRACT, CONFIRMED_SUMMARY }

/** Local approval, never a model instruction. No source text is copied into this record. */
@Serializable
data class PersonaAnalysisInputSettings(
    val mode: PersonaAnalysisInputMode = PersonaAnalysisInputMode.AUTO_ABSTRACT,
    val confirmedSummaries: Map<Long, String> = emptyMap(),
    val supplements: Map<Long, String> = emptyMap()
)

@Serializable
data class PersonaInputSpan(val startOffset: Int, val endOffset: Int, val omitted: Boolean)

data class PersonaAnalysisInputPreview(
    val sceneId: Long,
    val text: String,
    val omittedParagraphs: Int,
    val waitingForSummary: Boolean,
    val inputHash: String,
    val mode: PersonaAnalysisInputMode,
    val spans: List<PersonaInputSpan> = emptyList(),
    val hasSupplement: Boolean = false
)

object PersonaAnalysisInputs {
    // Not namespaced by prompt version: a prompt upgrade must not erase the user's approvals.
    const val KEY = "analysis-input:v1"
    const val POLICY = "conservative-paragraph-omission-v1"
    const val REPORT_STAMP_KEY = "analysis-report-input:v1"
    private const val GAP = "〔本段在本机省略，未推断其中事件；可补充非露骨概要。〕"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    fun encode(settings: PersonaAnalysisInputSettings): String = json.encodeToString(settings)
    fun decode(raw: String?): PersonaAnalysisInputSettings = if (raw == null) PersonaAnalysisInputSettings() else
        runCatching { json.decodeFromString<PersonaAnalysisInputSettings>(raw) }
            .getOrElse { throw IllegalStateException("分析输入设置无法读取，请重新确认外发模式") }

    fun preview(scene: CreativePersonaScene, source: String, settings: PersonaAnalysisInputSettings): PersonaAnalysisInputPreview {
        val confirmed = settings.mode == PersonaAnalysisInputMode.CONFIRMED_SUMMARY
        val sourcePart = if (confirmed) settings.confirmedSummaries[scene.id].orEmpty() else {
            require(scene.startOffset >= 0 && scene.endOffset <= source.length && scene.startOffset < scene.endOffset) {
                "场景原文位置无效，请检查导入文件；未发送本场景"
            }
            source.substring(scene.startOffset, scene.endOffset)
        }
        val safe = sanitize(sourcePart, if (confirmed) 0 else scene.startOffset)
        val supplement = sanitize(settings.supplements[scene.id].orEmpty())
        // A supplement alone is not confirmation of this scene in summary-only mode.
        val waiting = if (confirmed) safe.usable.isBlank() else safe.usable.isBlank() && supplement.usable.isBlank()
        val text = if (waiting) "" else listOf(safe.text, supplement.usable.takeIf(String::isNotBlank)
            ?.let { "用户补充的非露骨概要：\n$it" }.orEmpty()).filter(String::isNotBlank).joinToString("\n\n")
        val identity = listOf(POLICY, settings.mode.name, scene.id.toString(), scene.startOffset.toString(),
            scene.endOffset.toString(), sourcePart, settings.supplements[scene.id].orEmpty()).joinToString("\u0000")
        return PersonaAnalysisInputPreview(scene.id, text, safe.omitted + supplement.omitted, waiting,
            PersonaDocuments.hash(identity), settings.mode, if (confirmed) emptyList() else safe.spans,
            supplement.usable.isNotBlank())
    }

    /** All legacy material passes the same output gate before it can become a new request. */
    fun safeNotes(text: String): String = sanitize(text).usable
    fun hasUnsafeParagraph(text: String): Boolean = sanitize(text).omitted > 0
    fun settingsHash(settings: PersonaAnalysisInputSettings): String = PersonaDocuments.hash(encode(settings))

    internal data class SafeText(val text: String, val usable: String, val omitted: Int, val spans: List<PersonaInputSpan>)
    internal fun sanitize(text: String, offset: Int = 0): SafeText {
        if (text.isBlank()) return SafeText("", "", 0, emptyList())
        val kept = mutableListOf<String>()
        val preview = mutableListOf<String>()
        val spans = mutableListOf<PersonaInputSpan>()
        var omitted = 0
        // Paragraphs separated by any newline, including single-newline plain-text imports.
        val paragraphs = Regex("[^\\r\\n]+(?:\\r?\\n|$)").findAll(text)
        for (match in paragraphs) {
            val paragraph = match.value.trimEnd('\r', '\n')
            val blocked = riskyParagraph.containsMatchIn(paragraph)
            spans += PersonaInputSpan(offset + match.range.first, offset + match.range.first + paragraph.length, blocked)
            if (blocked) { omitted++; preview += GAP } else {
                preview += paragraph
                if (paragraph.isNotBlank()) kept += paragraph
            }
        }
        if (omitted == 0) return SafeText(text, text, 0, spans)
        return SafeText(preview.joinToString("\n"), kept.joinToString("\n"), omitted, spans)
    }

    // Conservative omission, not a local semantic classifier. No euphemistic reconstruction.
    // General literary observations about consent, harm or rejection do not themselves trigger it.
    private val riskyParagraph = Regex(
        "【需抽象】|\\[需抽象\\]|性行为|性交|做爱|交媾|淫秽|色情细节|露骨(?:描写|细节)|" +
            "生殖器|阴茎|阴道|口交|肛交|射精|自慰|强奸|轮奸|性侵过程|" +
            "自杀(?:方法|步骤)|自残(?:方法|步骤)|割腕|肢解|虐杀(?:过程|细节)|" +
            "\\b(?:explicit sexual|pornograph\\w*|genitals?|intercourse|suicide instructions)\\b",
        RegexOption.IGNORE_CASE
    )
}
