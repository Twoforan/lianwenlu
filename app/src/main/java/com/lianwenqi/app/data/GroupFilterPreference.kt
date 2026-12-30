package com.lianwenqi.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 页面各用独立键；分组 id 依赖本机数据库，不进入系统设置备份。 */
internal enum class GroupFilterPage(val key: Preferences.Key<Long>) {
    BOOKSHELF(longPreferencesKey("shelf_group_filter")),
    MEMORY_PROGRESS(longPreferencesKey("memory_progress_group_filter"))
}

/** 外层 null 表示偏好尚未读出；groupId 为 null / -1 / 具体 id，分别表示全部 / 未分组 / 分组。 */
internal class GroupFilterSelection(val groupId: Long?)

/**
 * 由 Prefs 按页面共享，协程域使用应用级 scope：页面重建立即读到最近选择，销毁页面不中断待写入值。
 * 同步发布选择，串行落盘；等待锁的旧请求跳过，已开始的旧写入完成后仍由最新请求覆盖。
 */
internal class GroupFilterPreference(
    private val dataStore: DataStore<Preferences>,
    private val key: Preferences.Key<Long>,
    private val scope: CoroutineScope
) {
    private val _selection = MutableStateFlow<GroupFilterSelection?>(null)
    val selection = _selection.asStateFlow()
    private val writeMutex = Mutex()

    init {
        scope.launch {
            val saved = GroupFilterSelection(dataStore.data.first()[key])
            // 首次读盘期间已经发生用户选择时，不能再用旧偏好覆盖它。
            _selection.compareAndSet(null, saved)
        }
    }

    fun select(groupId: Long?): Job {
        val request = GroupFilterSelection(groupId)
        _selection.value = request
        return persist(request)
    }

    /** 只回退产生本次判定的选择，避免旧分组快照把刚切换的新选择清掉。 */
    fun clearDeletedSelection(expected: GroupFilterSelection) {
        val fallback = GroupFilterSelection(null)
        if (_selection.compareAndSet(expected, fallback)) persist(fallback)
    }

    private fun persist(request: GroupFilterSelection): Job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        writeMutex.withLock {
            if (_selection.value !== request) return@withLock
            dataStore.edit { prefs ->
                val groupId = request.groupId
                if (groupId == null) prefs.remove(key) else prefs[key] = groupId
            }
        }
    }
}
