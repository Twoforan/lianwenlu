package com.lianwenqi.app.ui.screens

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.room.withTransaction
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.ai.aiChapterBody
import com.lianwenqi.app.data.GeneratedContentWriteMode
import com.lianwenqi.app.data.MAX_CHAPTER_CONTENT_CHARS
import com.lianwenqi.app.data.OpenChapterEditor
import com.lianwenqi.app.util.TextTool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 编辑页各章的侧栏共用一个写入队列，收起侧栏、切章或旋转屏幕不会把结果交给另一章。 */
class GeneratedContentWrites internal constructor(private val container: AppContainer) {
    internal class Request(
        val target: ChapterGenerationTarget,
        val activeSession: StateFlow<Long?>,
        val title: String,
        val body: String
    ) {
        val chapterId: Long get() = target.chapterId
    }

    // 仅在编辑器已加载且仍在显示期间绑定。以包含未保存修改的编辑缓冲为准。
    internal var editor: OpenChapterEditor?
        get() = container.openChapterEditor
        set(value) { container.openChapterEditor = value }
    private val confirmations = mutableStateListOf<Request>()
    internal val pending: Request? get() = confirmations.firstOrNull()

    internal suspend fun generated(
        target: ChapterGenerationTarget,
        activeSession: StateFlow<Long?>,
        text: String
    ) = attempt {
        val prefs = container.prefs
        val mode = prefs.generatedContentWriteMode.first()
        if (mode == GeneratedContentWriteMode.MANUAL || text.isBlank()) return@attempt
        val body = TextTool.oneKeyFormat(aiChapterBody(text, prefs.filterAiMarkdown.first()), prefs.format.first())
        if (body.isBlank()) return@attempt
        if (body.length > MAX_CHAPTER_CONTENT_CHARS) {
            Toast.makeText(container.app, "正文过长，未自动写入，请在对话中分段处理", Toast.LENGTH_LONG).show()
            return@attempt
        }
        apply(target, activeSession, body, mode)
    }

    internal fun dismiss(request: Request) = confirmations.remove(request)

    internal fun dismissSession(id: Long) {
        confirmations.removeAll { it.target.sessionId == id }
    }

    internal suspend fun confirm(request: Request) = attempt {
        if (dismiss(request)) apply(request.target, request.activeSession, request.body, GeneratedContentWriteMode.OVERWRITE)
    }

    private suspend fun apply(
        target: ChapterGenerationTarget,
        activeSession: StateFlow<Long?>,
        body: String,
        mode: GeneratedContentWriteMode
    ) {
        currentCoroutineContext().ensureActive()
        val applied = container.database.withTransaction {
            val chapter = target.currentChapter(container) ?: return@withTransaction false
            if (target.userId <= 0L || activeSession.value != target.sessionId) return@withTransaction false
            // 等待数据库期间可能已切章。仅在主线程重新取得原章编辑器并使用其最新缓冲。
            val handled = withContext(Dispatchers.Main.immediate) {
                if (activeSession.value != target.sessionId) return@withContext false
                val active = editor?.takeIf { it.bookId == target.bookId && it.chapterId == target.chapterId }
                when {
                    mode.shouldConfirm(active?.content?.invoke() ?: chapter.content) -> {
                        confirmations.add(Request(target, activeSession, active?.title?.invoke() ?: chapter.title, body))
                        true
                    }
                    active != null -> {
                        active.replace(body)
                        true
                    }
                    else -> false
                }
            }
            if (handled) return@withTransaction true
            if (activeSession.value != target.sessionId) return@withTransaction false
            // 导航栏重生成或已切章时，只更新经过核验的原章。
            container.bookRepository.updateChapterContent(target.chapterId, body)
            true
        }
        if (!applied) {
            Toast.makeText(container.app, "会话或章节已变更，未写入正文，请在对话中查看结果", Toast.LENGTH_LONG).show()
        }
    }

    // 写入失败不改变已保存回答的生成状态。
    private suspend fun attempt(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Toast.makeText(container.app, "正文写入失败，生成结果已保留在对话中", Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
internal fun GeneratedContentWriteDialog(writes: GeneratedContentWrites) {
    val scope = rememberCoroutineScope()
    val request = writes.pending ?: return
    ChapterOverwriteDialog(
        target = ChapterOverwriteTarget.CONTENT,
        chapterTitle = request.title,
        onDismiss = { writes.dismiss(request) },
        onConfirm = { scope.launch { writes.confirm(request) } }
    )
}
