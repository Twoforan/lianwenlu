package com.lianwenqi.app.ui.screens

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.data.BackupPayload
import com.lianwenqi.app.data.BackupRepository
import com.lianwenqi.app.data.BackupStyleSelection
import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.data.RestoreResult
import com.lianwenqi.app.data.SortMode
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.Serializable

internal data class BackupExportSelection(
    val sections: Set<String>,
    val bookIds: Set<Long>,
    val bookContentSections: Set<String>,
    val styleProfileIds: Set<Long> = emptySet()
) : Serializable

class BackupRestoreViewModel(private val container: AppContainer) : ViewModel() {
    private val repository: BackupRepository = container.backupRepository

    val books: StateFlow<List<Book>> = container.bookRepository
        .observeBooks(SortMode.TIME, asc = false)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val groups: StateFlow<List<BookGroup>> = container.database.bookGroupDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val styleProfiles: StateFlow<List<StyleProfile>> = container.database.styleProfileDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val analyzedStyleProfiles: StateFlow<List<StyleProfile>> = styleProfiles
        .map { profiles -> profiles.filter(BackupStyleSelection::isAnalyzed) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val nightMode = container.prefs.nightMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    // 保留到导航条目退出；旋转屏幕不会丢失正在恢复的封面文件或重复提交任务。
    internal var busyText by mutableStateOf<String?>(null)
        private set
    internal var recoveryPayload by mutableStateOf<BackupPayload?>(null)
        private set
    internal var recoveryConflicts by mutableStateOf(emptyList<String>())
        private set
    internal var recoverySections by mutableStateOf(emptySet<String>())
    internal var recoveryBookTitles by mutableStateOf(emptySet<String>())
    internal var recoveryStyleIndexes by mutableStateOf(emptySet<Int>())

    fun defaultBackupName(): String = repository.defaultFileName()

    private fun <T> runOperation(message: String, onDone: (Result<T>) -> Unit, block: suspend () -> T) {
        if (busyText != null) return
        busyText = message
        viewModelScope.launch {
            try {
                val result = try {
                    Result.success(withContext(Dispatchers.IO) { block() })
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Result.failure(error)
                }
                onDone(result)
            } finally {
                busyText = null
            }
        }
    }

    internal fun saveBackupTo(uri: Uri, selection: BackupExportSelection, onDone: (Result<Int>) -> Unit) =
        runOperation("正在导出备份…", onDone) {
            repository.writeBackupTo(uri, selection.sections, selection.bookIds, selection.bookContentSections, selection.styleProfileIds)
        }

    internal fun createBackup(selection: BackupExportSelection, onDone: (Result<File>) -> Unit) =
        runOperation("正在打包备份…", onDone) {
            repository.createBackupZip(selection.sections, selection.bookIds, selection.bookContentSections, selection.styleProfileIds)
        }

    fun inspectBackup(uri: Uri, onDone: (Result<Unit>) -> Unit) =
        runOperation("正在检查备份…", onDone) {
            val loaded = repository.readBackup(uri)
            try {
                val conflicts = repository.conflictTitles(loaded)
                withContext(Dispatchers.Main.immediate) {
                    clearRecovery()
                    recoveryPayload = loaded
                    recoveryConflicts = conflicts
                    recoverySections = repository.availableSections(loaded)
                    recoveryBookTitles = loaded.books.map { it.title.trim() }.filter { it.isNotBlank() }.toSet()
                    recoveryStyleIndexes = loaded.styleProfiles.indices.toSet()
                }
            } catch (error: Throwable) {
                repository.cleanupImportedCoverFiles(loaded)
                throw error
            }
        }

    fun sectionsOf(payload: BackupPayload): Set<String> = repository.availableSections(payload)

    fun restoreBackup(
        payload: BackupPayload,
        overwrite: Boolean,
        sections: Set<String>,
        bookTitles: Set<String>,
        styleIndexes: Set<Int>,
        onDone: (Result<RestoreResult>) -> Unit
    ) = runOperation("正在恢复数据…", onDone) {
        repository.restore(payload, overwrite, sections, bookTitles, styleIndexes)
    }

    internal fun clearRecovery() {
        recoveryPayload?.let(repository::cleanupImportedCoverFiles)
        recoveryPayload = null
        recoveryConflicts = emptyList()
        recoverySections = emptySet()
        recoveryBookTitles = emptySet()
        recoveryStyleIndexes = emptySet()
    }

    override fun onCleared() {
        clearRecovery()
        super.onCleared()
    }
}
