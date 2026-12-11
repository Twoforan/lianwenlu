package com.lianwenqi.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 每次请求独享写入器：旧回调只能更新自己的草稿，收尾后不能重新写回已清理的记录。 */
class GenerationDraftWriter(
    private val store: GenerationDraftStore,
    private val scope: CoroutineScope,
    initial: GenerationDraft,
    private val intervalMillis: Long = 500L,
    private val onError: (Throwable) -> Unit = {}
) {
    val id: String = initial.id
    private val lock = Any()
    private var current = initial
    private var finished: Deferred<Unit>? = null
    private val updates = Channel<Unit>(Channel.CONFLATED)
    private val worker = scope.launch {
        for (ignored in updates) {
            val snapshot = synchronized(lock) { current }
            try {
                store.upsert(snapshot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            }
            delay(intervalMillis)
        }
    }

    init {
        updates.trySend(Unit)
    }

    fun record(content: String, reasoning: String) = synchronized(lock) {
        if (finished == null) {
            current = current.copy(content = content, reasoning = reasoning)
            updates.trySend(Unit)
        }
    }

    /** 应用级协程完成最后一笔，页面销毁或外层取消不会打断收尾。null 表示回答已保存，可删除检查点。 */
    fun finish(
        status: String? = null,
        error: String = "",
        persistReply: (suspend (GenerationDraft) -> Unit)? = null
    ): Deferred<Unit> = synchronized(lock) {
        finished?.let { return@synchronized it }
        val final = current.copy(status = status ?: current.status, error = error)
        updates.close()
        worker.cancel()
        scope.async(start = CoroutineStart.LAZY) {
            worker.join()
            try {
                if (persistReply != null && final.hasContent) {
                    // 提交回复期间的检查点不进入草稿列表；进程退出后仍可恢复。
                    store.upsert(final.copy(status = GenerationDraft.STATUS_GENERATING))
                    try {
                        persistReply(final)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        store.upsert(final)
                        throw e
                    }
                    store.remove(final.id)
                } else if (status == null || !final.hasContent) store.remove(final.id) else store.upsert(final)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 检查点 I/O 错误通过界面提示，不能阻止主请求 finally 复位生成态。
                onError(e)
            }
        }.also {
            finished = it
            it.start()
        }
    }
}
