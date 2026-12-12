package com.lianwenqi.app.creativepersona.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.creativepersona.data.CreativePersonaDetails
import com.lianwenqi.app.creativepersona.data.CreativePersonaHistory
import com.lianwenqi.app.creativepersona.data.CreativePersonaRepository
import com.lianwenqi.app.creativepersona.text.CreativePersonaTextImporter
import com.lianwenqi.app.data.ConfigRepository
import com.lianwenqi.app.data.style.StyleExtractResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Commands enqueue application-owned work; the UI never owns an analysis coroutine. */
internal data class CreativePersonaCommands(
    val start: suspend (Long, Long, Long, Boolean) -> Unit,
    val pause: suspend (Long) -> Unit,
    val resume: suspend (Long) -> Unit,
    val cancel: suspend (Long) -> Unit,
    val delete: suspend (Long) -> Unit,
    val compose: suspend (Long, Long) -> Unit = { _, _ -> }
)

internal fun AppContainer.personaCommands() = CreativePersonaCommands(
    start = { id, scene, work, reanalyze -> creativePersonaTasks.start(id, scene, work, reanalyze) },
    pause = { creativePersonaTasks.pause(it) },
    resume = { creativePersonaTasks.resume(it) },
    cancel = { creativePersonaTasks.cancel(it) },
    delete = { creativePersonaTasks.delete(it) },
    compose = { id, work -> creativePersonaTasks.composePersona(id, work) }
)

internal data class PersonaImportedWork(val fileName: String, val text: String)

internal data class PersonaSourceLocation(
    val title: String,
    val chapterTitle: String,
    val chapterText: String,
    val chapterStart: Int,
    val startOffset: Int,
    val endOffset: Int
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class CreativePersonaViewModel(
    private val repository: CreativePersonaRepository,
    private val commands: CreativePersonaCommands,
    configRepository: ConfigRepository,
    context: Context,
    private val profileId: Long? = null
) : ViewModel() {
    private val extractor = CreativePersonaTextImporter(context.applicationContext)
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _imported = MutableStateFlow<PersonaImportedWork?>(null)
    val imported = _imported.asStateFlow()
    private val _location = MutableStateFlow<PersonaSourceLocation?>(null)
    val location = _location.asStateFlow()
    private val _history = MutableStateFlow<CreativePersonaHistory?>(null)
    val history = _history.asStateFlow()
    // Reports include unrestricted work material: keep editing state out of the saved-state Bundle.
    private val _writingEdit = MutableStateFlow<PersonaWritingEditSnapshot?>(null)
    val writingEdit = _writingEdit.asStateFlow()
    private val _writingDraft = MutableStateFlow("")
    val writingDraft = _writingDraft.asStateFlow()

    private val reload = MutableStateFlow(0)
    private val _profilesLoading = MutableStateFlow(true)
    val profilesLoading = _profilesLoading.asStateFlow()
    private val _profilesReadError = MutableStateFlow<String?>(null)
    val profilesReadError = _profilesReadError.asStateFlow()
    private val _detailsLoading = MutableStateFlow(profileId != null)
    val detailsLoading = _detailsLoading.asStateFlow()
    private val _detailsReadError = MutableStateFlow<String?>(null)
    val detailsReadError = _detailsReadError.asStateFlow()

    val profiles = reload.flatMapLatest {
        repository.observeProfiles()
            .onStart { _profilesLoading.value = true; _profilesReadError.value = null }
            .onEach { _profilesLoading.value = false }
            .catch {
                _profilesReadError.value = it.message ?: "读取创作人格档案失败"
                _profilesLoading.value = false
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val models = configRepository.observeModels()
        .catch { _error.value = it.message ?: "读取已配置模型失败" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val providers = configRepository.observeProviders()
        .catch { _error.value = it.message ?: "读取供应商失败" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val details: StateFlow<CreativePersonaDetails?> = profileId?.let { id ->
        reload.flatMapLatest {
            repository.observeDetails(id).map<CreativePersonaDetails, CreativePersonaDetails?> { it }
                .onStart { _detailsLoading.value = true; _detailsReadError.value = null }
                .onEach { _detailsLoading.value = false }
                .catch {
                    _detailsReadError.value = it.message ?: "读取档案详情失败"
                    _detailsLoading.value = false
                }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    } ?: MutableStateFlow(null)
    val historyEntries: StateFlow<List<CreativePersonaHistory>> = profileId?.let { id ->
        reload.flatMapLatest {
            repository.observeHistory(id)
                .catch { _error.value = it.message ?: "读取历史记录失败" }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    } ?: MutableStateFlow(emptyList())

    fun retryRead() { reload.value += 1 }
    fun dismissError() { _error.value = null }
    fun clearImport() { if (!_busy.value) _imported.value = null }
    fun closeSource() { _location.value = null }
    fun closeHistory() { _history.value = null }
    fun openWritingEditor(text: String, expectedRaw: String) {
        _writingDraft.value = text
        _writingEdit.value = PersonaWritingEditSnapshot(text, expectedRaw)
    }
    fun updateWritingDraft(text: String) { _writingDraft.value = text }
    fun closeWritingEditor() {
        _writingEdit.value = null
        _writingDraft.value = ""
    }

    fun openHistory(historyId: Long) = command {
        val record = requireNotNull(withContext(Dispatchers.IO) { repository.getHistory(historyId) }) { "历史记录已不存在" }
        require(record.profileId == profileId) { "这条历史记录不属于当前档案" }
        _history.value = record
    }

    /** Busy is claimed before launching so two taps cannot schedule duplicate commands. */
    private fun command(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _error.value = error.message?.takeIf { it.isNotBlank() } ?: "操作失败，请重试"
            } finally {
                _busy.value = false
            }
        }
    }

    fun importFile(uri: Uri) = command {
        _imported.value = null
        val name = withContext(Dispatchers.IO) { extractor.displayName(uri) }
        when (val result = extractor.extract(uri, name)) {
            is StyleExtractResult.Success -> _imported.value = PersonaImportedWork(name, result.text)
            is StyleExtractResult.Failure -> _error.value = result.message
        }
    }

    fun create(name: String, workTitle: String, workType: String, onCreated: (Long) -> Unit) = command {
        require(name.isNotBlank()) { "请输入档案名称" }
        require(workTitle.isNotBlank()) { "请输入作品名称" }
        val imported = requireNotNull(_imported.value) { "请先导入 TXT、EPUB 或 DOCX 作品" }
        val id = withContext(Dispatchers.IO) {
            repository.createProfile(name.trim(), workTitle.trim(), workType, imported.fileName, imported.text)
        }
        _imported.value = null
        onCreated(id)
    }

    fun rename(id: Long, name: String, onDone: () -> Unit) = command {
        require(name.isNotBlank()) { "档案名称不能为空" }
        withContext(Dispatchers.IO) { repository.renameProfile(id, name.trim()) }
        onDone()
    }

    fun delete(id: Long, onDone: () -> Unit) = command { commands.delete(id); onDone() }
    fun start(id: Long, sceneModelId: Long, workModelId: Long, reanalyze: Boolean, onDone: () -> Unit) = command {
        require(sceneModelId > 0L && workModelId > 0L) { "请选择场景素材模型和综合模型" }
        require(models.value.any { it.id == sceneModelId } && models.value.any { it.id == workModelId }) {
            "所选模型已被删除，请重新选择已配置模型"
        }
        commands.start(id, sceneModelId, workModelId, reanalyze)
        onDone()
    }
    fun pause(id: Long) = command { commands.pause(id) }
    fun resume(id: Long) = command { commands.resume(id) }
    fun cancel(id: Long, onDone: () -> Unit) = command { commands.cancel(id); onDone() }

    fun editWritingPersona(text: String, expectedRaw: String, onDone: () -> Unit) = command {
        withContext(Dispatchers.IO) { repository.editWritingPersona(requireNotNull(profileId), text, expectedRaw) }
        onDone()
    }

    fun restoreWritingPersona(expectedRaw: String, onDone: () -> Unit) = command {
        withContext(Dispatchers.IO) { repository.restoreWritingPersona(requireNotNull(profileId), expectedRaw) }
        onDone()
    }

    fun composePersona(workModelId: Long, onDone: () -> Unit) = command {
        require(workModelId > 0L && models.value.any { it.id == workModelId }) { "请选择可用的已配置模型" }
        commands.compose(requireNotNull(profileId), workModelId)
        onDone()
    }

    fun showSource(start: Int, end: Int, title: String) = command {
        val id = requireNotNull(profileId)
        val source = withContext(Dispatchers.IO) { repository.readSource(id) }
        require(start >= 0 && end > start && end <= source.length) { "这条记录的原文位置无效，无法定位" }
        val chapter = details.value?.chapters?.firstOrNull { start >= it.startOffset && start < it.endOffset }
        val chapterStart = chapter?.startOffset?.coerceIn(0, start) ?: 0
        val chapterEnd = (chapter?.endOffset ?: source.length).coerceIn(end, source.length)
        _location.value = PersonaSourceLocation(
            title, chapter?.title ?: "作品原文", source.substring(chapterStart, chapterEnd), chapterStart, start, end
        )
    }
}
