package com.lianwenqi.app.ai

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** 在一次对话的生成、规划和工具调用之间传递会话标识，并发协程互不影响。 */
internal class AiConversation private constructor(val conversationKey: String?) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<AiConversation> {
        fun chat(id: Long, createdAt: Long?) = of("chat", id, createdAt)
        fun agent(id: Long, createdAt: Long?) = of("agent", id, createdAt)

        // 两张表分别自增，加入创建时间以区分不同设备上的同号会话。
        private fun of(kind: String, id: Long, createdAt: Long?) =
            AiConversation(if (id > 0) "android:$kind:$id:${createdAt ?: 0L}" else null)
    }
}
