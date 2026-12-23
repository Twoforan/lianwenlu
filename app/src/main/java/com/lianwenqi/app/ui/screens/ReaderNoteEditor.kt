package com.lianwenqi.app.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import com.lianwenqi.app.data.ReaderNoteTextCapacity
import com.lianwenqi.app.data.entity.ReaderNote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 选文浮层即时保存，目录编辑经确认保存。关闭时提交最后一次输入，删除与在途写入串行。 */
internal class ReaderNoteEditor(
    initial: ReaderNote,
    val anchor: Rect?,
    private val scope: CoroutineScope,
    private val save: suspend (ReaderNote) -> ReaderNote,
    private val delete: suspend (ReaderNote) -> Unit,
    private val close: () -> Unit
) {
    val quick get() = anchor != null
    var draft by mutableStateOf(initial)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var finishing by mutableStateOf(false)
        private set
    private var stored = initial.takeIf { it.id != 0L }
    private val writes = Mutex()
    private var pending: Job? = null
    private var version = 0

    fun start() {
        if (quick && stored == null) commit()
    }

    fun change(value: ReaderNote) {
        if (finishing || value == draft) return
        val typing = value.note != draft.note
        draft = value
        error = null
        if (!quick) return
        pending?.cancel()
        if (typing) pending = scope.launch { delay(450); commit() } else commit()
    }

    fun dismiss() {
        if (finishing) return
        if (quick) finish() else {
            finishing = true
            close()
        }
    }

    fun finish() = commit(done = true)
    fun remove() = commit(done = true, remove = true)

    /** 保存失败时允许退出，保留此前已落库的版本。 */
    fun discardUnsaved() {
        if (finishing || error == null) return
        finishing = true
        pending?.cancel()
        version++
        close()
    }

    private fun commit(done: Boolean = false, remove: Boolean = false) {
        if (finishing) return
        finishing = done
        if (done) pending?.cancel()
        val request = ++version
        val value = draft
        scope.launch {
            writes.withLock {
                if (request != version) return@withLock
                try {
                    val previous = stored
                    if (remove) {
                        if (previous != null) delete(previous)
                    } else {
                        val next = previous?.copy(style = value.style, color = value.color, note = value.note,
                            enabled = value.enabled) ?: value
                        if (next != previous) {
                            ReaderNoteTextCapacity.requireFits(next)
                            stored = save(next)
                        }
                    }
                    if (request == version) {
                        error = null
                        if (done) close()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (request == version) {
                        error = failure.message ?: if (remove) "删除笔记失败" else "保存笔记失败"
                        finishing = false
                    }
                }
            }
        }
    }
}
