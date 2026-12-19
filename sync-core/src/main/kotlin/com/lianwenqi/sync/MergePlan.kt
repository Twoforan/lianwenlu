package com.lianwenqi.sync

/** Compare rows against the last acknowledged state. An absent row is never a deletion request. */
class MergePlan(val phone: BookDraft?, val desktop: BookDraft?, baseline: Map<String, String>) {
    data class Conflict(val id: String, val label: String, val phoneText: String, val desktopText: String)
    enum class Keep { PHONE, DESKTOP }

    private val mobile = phone?.validated()?.fingerprints().orEmpty()
    private val pc = desktop?.validated()?.fingerprints().orEmpty()
    private val fromPhone = mutableSetOf<String>()
    private val fromDesktop = mutableSetOf<String>()
    private val collisions = mutableSetOf<String>()
    val toDesktop get() = fromPhone.size
    val toPhone get() = fromDesktop.size
    val title: String get() = (phone ?: requireNotNull(desktop)).title
    val conflicts: List<Conflict>

    init {
        require(phone != null || desktop != null) { "请至少在一端选择书籍" }
        if (phone != null && desktop != null) {
            require(phone.id == desktop.id) { "两端选择了不同的书。首次发送请选择另一端的“接收新书”，已有书籍请选上次同步的那一本。" }
        }
        for (key in mobile.keys + pc.keys) {
            val here = mobile[key]
            val there = pc[key]
            when {
                here == there -> Unit
                there == null -> fromPhone.add(key)
                here == null -> fromDesktop.add(key)
                here == baseline[key] -> fromDesktop.add(key)
                there == baseline[key] -> fromPhone.add(key)
                else -> collisions.add(key)
            }
        }
        conflicts = if (collisions.isEmpty()) emptyList() else {
            val a = requireNotNull(phone).descriptions()
            val b = requireNotNull(desktop).descriptions()
            collisions.map { key ->
                val (label, local) = a.getValue(key)
                val (otherLabel, other) = b.getValue(key)
                require(label == otherLabel) { "两端数据类型不一致" }
                Conflict(key, label, local, other)
            }
        }
    }

    fun defaults(primary: Keep?): Map<String, Keep> =
        if (primary == null) emptyMap() else collisions.associateWith { primary }

    fun resolve(choices: Map<String, Keep> = emptyMap()): BookDraft {
        require(choices.keys.containsAll(collisions)) { "还有冲突没有处理" }
        if (phone == null) return requireNotNull(desktop).canonical()
        if (desktop == null) return phone.canonical()
        fun takeDesktop(key: String) = key in fromDesktop || (key in collisions && choices[key] == Keep.DESKTOP)
        fun <T> merge(left: List<T>, right: List<T>, id: (T) -> String): List<T> {
            val rows = left.associateByTo(linkedMapOf(), id)
            for (row in right) if (takeDesktop(id(row))) rows[id(row)] = row
            return rows.values.toList()
        }
        val result = (if (takeDesktop(phone.id)) desktop else phone).copy(
            volumes = merge(phone.volumes, desktop.volumes) { it.id },
            chapters = merge(phone.chapters, desktop.chapters) { it.id },
            outlines = merge(phone.outlines, desktop.outlines) { it.id }
        ).validated().canonical()
        require(result.containsAllOf(phone) && result.containsAllOf(desktop)) { "书稿条目类型或标识不一致" }
        return result
    }

    private fun BookDraft.descriptions() = buildMap {
        val names = volumes.associate { it.id to it.title }
        if (id in collisions) put(id, "书籍资料" to "$title\n$intro\n卷名前缀 $volumePrefix · 章名前缀 $chapterPrefix")
        volumes.filter { it.id in collisions }.forEach { put(it.id, "分卷" to "${it.title} · 顺序 ${it.order}") }
        chapters.filter { it.id in collisions }.forEach {
            put(it.id, "章节" to "${names[it.volumeId] ?: "未分卷"} · ${it.title} · 顺序 ${it.order}\n\n梗概\n${it.summary}\n\n正文\n${it.content}")
        }
        outlines.filter { it.id in collisions }.forEach {
            put(it.id, "大纲" to "${it.category} · ${it.title} · ${it.tag} · 顺序 ${it.order}\n常驻 ${it.pinned} · 可更新 ${it.updatable}\n${it.content}")
        }
    }
}
