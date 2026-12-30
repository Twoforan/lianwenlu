package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.GroupFilterPreference
import com.lianwenqi.app.data.entity.BookGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 书架与向量化进度共用加载、恢复及删除回退规则，偏好本身由各页面独立保存。 */
internal class PersistentGroupFilter(
    scope: CoroutineScope,
    private val preference: GroupFilterPreference,
    groupSource: Flow<List<BookGroup>>
) {
    private val _groups = MutableStateFlow<List<BookGroup>>(emptyList())
    val groups = _groups.asStateFlow()
    val selectedGroupId = preference.selection
        .map { it?.groupId }
        .stateIn(scope, SharingStarted.Eagerly, preference.selection.value?.groupId)

    init {
        scope.launch {
            // 直接组合 Room 源流：_groups 的初始空列表仅供显示，不是「分组已删除」的证据。
            groupSource.combine(preference.selection) { groups, selection -> groups to selection }
                .collect { (groups, selection) ->
                    _groups.value = groups
                    val loadedSelection = selection ?: return@collect
                    val id = loadedSelection.groupId
                    if (id != null && id != -1L && groups.none { it.id == id }) {
                        preference.clearDeletedSelection(loadedSelection)
                    }
                }
        }
    }

    fun select(groupId: Long?) = preference.select(groupId)
}
