package com.lianwenqi.app.ai

import com.lianwenqi.app.data.GEN_CONTENT_TAIL_PARAGRAPHS_DEFAULT
import com.lianwenqi.app.data.GEN_CONTENT_TAIL_PARAGRAPHS_MAX
import com.lianwenqi.app.data.GEN_CONTENT_TAIL_PARAGRAPHS_MIN
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.Volume

/** 单次正文生成的配置快照；执行中不再跟随设置变化。 */
data class ChapterTailOptions(
    val enabled: Boolean = false,
    val paragraphs: Int = GEN_CONTENT_TAIL_PARAGRAPHS_DEFAULT
)

const val CHAPTER_TAIL_CONTEXT_HEADER = "【尾部衔接·上一章结尾】"

/**
 * 按书籍原始顺序取紧邻上一章，渲染仅供本轮正文生成使用的参考资料。
 * 顺序与阅读器一致：未分卷在前，之后按卷序、卷内章序排列；不受目录倒序影响。
 * 只接受当前章同书的有效章节，上一章正文为空时不跳到更早章节。
 * 返回值不得写入会话前缀、用户消息的 promptExtra 或上下文快照。
 */
fun buildChapterTailContext(
    currentChapterId: Long,
    chapters: List<Chapter>,
    volumes: List<Volume>,
    options: ChapterTailOptions
): String {
    if (!options.enabled || currentChapterId <= 0L) return ""
    val current = chapters.firstOrNull { it.id == currentChapterId } ?: return ""
    val bookVolumes = volumes.filter { it.bookId == current.bookId }
        .sortedWith(compareBy({ it.sortOrder }, { it.id }))
    val volumeIds = bookVolumes.map { it.id }.toSet()
    val chapterOrder = compareBy<Chapter>({ it.sortOrder }, { it.id })
    // 与 getValidByBook 的有效性口径一致：分卷必须存在且属于本书。
    val byVolume = chapters.filter {
        it.bookId == current.bookId && (it.volumeId == null || it.volumeId in volumeIds)
    }.groupBy { it.volumeId }
    val ordered = buildList {
        addAll(byVolume[null].orEmpty().sortedWith(chapterOrder))
        bookVolumes.forEach { volume ->
            addAll(byVolume[volume.id].orEmpty().sortedWith(chapterOrder))
        }
    }
    val index = ordered.indexOfFirst { it.id == currentChapterId }
    val previous = ordered.getOrNull(index - 1) ?: return ""
    val tail = trailingNaturalParagraphs(previous.content, options.paragraphs)
    if (tail.isEmpty()) return ""
    return buildString {
        append(CHAPTER_TAIL_CONTEXT_HEADER).append('\n')
        append("来源章节：《").append(previous.title.trim()).append("》\n")
        append("以下是上一章末尾的 ").append(tail.size).append(" 个自然段，仅作为上一章结尾的参考资料。")
        append("可用来了解前情；本章如何开篇以本章梗概和本轮用户要求为准，")
        append("可按需要切换时间、场景或叙述视角，不要求紧接上一章结尾续写。")
        append("不要照抄或复述上一章，也不要把这些参考说明写入正文。\n")
        append(tail.joinToString("\n\n"))
    }
}

/** 换行即自然段，忽略空白行；保留末尾完整段落，不按字符数截断。 */
internal fun trailingNaturalParagraphs(content: String, paragraphs: Int): List<String> {
    val count = paragraphs.coerceIn(GEN_CONTENT_TAIL_PARAGRAPHS_MIN, GEN_CONTENT_TAIL_PARAGRAPHS_MAX)
    return content.lineSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .toList()
        .takeLast(count)
}
