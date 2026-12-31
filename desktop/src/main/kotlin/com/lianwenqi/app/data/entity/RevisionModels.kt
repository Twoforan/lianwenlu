package com.lianwenqi.app.data.entity

import kotlinx.serialization.Serializable

/** Local projection for the shared revision protocol. Numeric IDs only exist within one task. */
@Serializable
internal data class OutlineItem(
    val id: Long = 0, val bookId: Long, val category: String = "STORY", val tag: String = "",
    val title: String, val content: String = "", val sortOrder: Int = 0, val updatedAt: Long = 0,
    val updatable: Boolean = false, val pinned: Boolean = false, val archivedTo: Long? = null
)

internal object ChatRole {
    const val SYSTEM = "system"
    const val USER = "user"
}
