package com.lianwenqi.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.theme.uiBorderStroke

private const val UNGROUPED = -1L
private const val UNBOUND = -1L

/** 两种历史共用同一份可选书目和匹配规则。未绑定的会话不属于「未分组」。 */
internal class HistoryBookFilter(
    groups: List<BookGroup>, books: List<Book>, selectedGroupId: Long?, selectedBookId: Long?
) {
    val groupOptions = listOf<Pair<Long?, String>>(null to "全部分组", UNGROUPED to "未分组") +
        groups.map { it.id to it.name }
    val groupId = selectedGroupId?.takeIf { id -> groupOptions.any { it.first == id } }
    private val groupBooks = when (groupId) {
        null -> books
        UNGROUPED -> books.filter { it.groupId == null }
        else -> books.filter { it.groupId == groupId }
    }
    private val groupBookIds = groupBooks.mapTo(mutableSetOf()) { it.id }
    val bookOptions = buildList<Pair<Long?, String>> {
        add(null to "全部书籍")
        if (groupId == null) add(UNBOUND to "未绑定书籍")
        groupBooks.forEach { add(it.id to it.title) }
    }
    val bookId = selectedBookId?.takeIf { id -> bookOptions.any { it.first == id } }
    val boundBookId = bookId?.takeUnless { it == UNBOUND }
    val active = groupId != null || bookId != null

    fun matches(sessionBookId: Long?): Boolean = when (bookId) {
        null -> groupId == null || sessionBookId in groupBookIds
        UNBOUND -> sessionBookId == null
        else -> sessionBookId == bookId
    }
}

@Composable
internal fun HistoryBookFilters(
    filter: HistoryBookFilter,
    onSelectGroup: (Long?) -> Unit,
    onSelectBook: (Long?) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HistoryDropdown("筛选分组", filter.groupOptions, filter.groupId, Modifier.weight(1f), onSelectGroup)
        HistoryDropdown("筛选书籍", filter.bookOptions, filter.bookId, Modifier.weight(1.2f), onSelectBook)
    }
}

@Composable
private fun HistoryDropdown(
    description: String,
    options: List<Pair<Long?, String>>,
    selectedId: Long?,
    modifier: Modifier,
    onSelect: (Long?) -> Unit
) {
    val colors = appColors
    val focus = LocalFocusManager.current
    var expanded by remember { mutableStateOf(false) }
    val active = selectedId != null || expanded
    val shape = RoundedCornerShape(10.dp)
    Box(modifier) {
        Surface(
            onClick = { focus.clearFocus(); expanded = true },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
            shape = shape,
            color = if (active) colors.accentSoft else colors.surface,
            contentColor = if (active) colors.accent else colors.text,
            border = uiBorderStroke(1.dp, if (active) colors.accent.copy(alpha = 0.35f) else colors.divider)
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(options.first { it.first == selectedId }.second, Modifier.weight(1f),
                    fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(18.dp))
            }
        }
        DropdownMenu(
            expanded = expanded, onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 156.dp, max = 280.dp).heightIn(max = 320.dp),
            shape = shape, containerColor = colors.overlay, tonalElevation = 0.dp,
            border = uiBorderStroke(1.dp, colors.divider)
        ) {
            options.forEach { (id, label) ->
                val chosen = id == selectedId
                DropdownMenuItem(
                    modifier = Modifier.semantics { selected = chosen },
                    text = {
                        Text(label, fontSize = 13.sp, color = if (chosen) colors.accent else colors.text,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    },
                    trailingIcon = if (chosen) {
                        { Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = colors.accent) }
                    } else null,
                    onClick = { expanded = false; onSelect(id) }
                )
            }
        }
    }
}
