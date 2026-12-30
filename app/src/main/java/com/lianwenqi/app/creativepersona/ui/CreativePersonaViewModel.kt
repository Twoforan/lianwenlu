package com.lianwenqi.app.creativepersona.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.ai.PersonaPurpose
import com.lianwenqi.app.creativepersona.data.CreativePersonaDetails
import com.lianwenqi.app.creativepersona.data.CreativePersonaHistory
import com.lianwenqi.app.creativepersona.data.CreativePersonaRepository
import com.lianwenqi.app.creativepersona.service.PersonaAnalysisInputMode
import com.lianwenqi.app.creativepersona.service.PersonaAnalysisInputPreview
import com.lianwenqi.app.creativepersona.service.PersonaAnalysisInputSettings
import com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona
import com.lianwenqi.app.creativepersona.text.CreativePersonaTextImporter
import com.lianwenqi.app.data.ConfigRepository
import com.lianwenqi.app.data.PersonaPreferences
import com.lianwenqi.app.data.Prefs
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

/** Commands enqueue application-owned analysis. */
internal data class CreativePersonaCommands(
    val start: suspend (Long, Long, Long, Boolean) -> Unit,
    val pause: suspend (Long) -> Unit,
    val resume: suspend (Long) -> Unit,
    val cancel: suspend (Long) -> Unit,
    val delete: suspend (Long) -> Unit,
    val compose: suspend (Long, Long) -> Unit = { _, _ -> },
    val inputSettings: suspend (Long) -> PersonaAnalysisInputSettings = { PersonaAnalysisInputSettings() },
    val configureInput: suspend (Long, PersonaAnalysisInputSettings) -> Unit = { _, _ -> },
    val inputPreview: suspend (Long, Long, PersonaAnalysisInputSettings?) -> PersonaAnalysisInputPreview? = { _, _, _ -> null },
    val retryMissing: suspend (Long) -> Unit = {},
    val rebuildAnalysis: suspend (Long, Long) -> Unit = { _, _ -> }
)

internal fun AppContainer.personaCommands() = CreativePersonaCommands(
    start = { id, scene, work, reanalyze -> creativePersonaTasks.start(id, scene, work, reanalyze, useAutomaticInput = true) },
    pause = { creativePersonaTasks.pause(it) }, resume = { creativePersonaTasks.resume(it) },
    cancel = { creativePersonaTasks.cancel(it) }, delete = { creativePersonaTasks.delete(it) },
    compose = { id, work -> creativePersonaTasks.composePersona(id, work) },
    inputSettings = { creativePersonaTasks.inputSettings(it) },
    configureInput = { id, settings -> creativePersonaTasks.configureInput(id, settings) },
    inputPreview = { id, scene, settings -> creativePersonaTasks.inputPreview(id, scene, settings) },
    retryMissing = { creativePersonaTasks.retryMissing(it) },
    rebuildAnalysis = { id, model -> creativePersonaTasks.rebuildAnalysis(id, model) }
)

internal data class PersonaImportedWork(val fileName: String, val text: String)
internal data class PersonaSourceLocation(
    val title: String, val chapterTitle: String, val chapterText: String, val chapterStart: Int,
    val startOffset: Int, val endOffset: Int
)
internal enum class PersonaEditKind { REPORT, INSIGHT, NEW_INSIGHT, SUMMARY }
internal data class PersonaTextEditSnapshot(
    val kind: PersonaEditKind, val text: String, val expectedRaw: String,
    val insightId: String = "", val category: String = "OTHER", val title: String = "", val sceneId: Long = 0,
    val inputSettings: PersonaAnalysisInputSettings? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class CreativePersonaViewModel(
    private val repository: CreativePersonaRepository,
    private val commands: CreativePersonaCommands,
    configRepository: ConfigRepository,
    context: Context,
    private val profileId: Long? = null,
    private val prefs: Prefs? = null
) : ViewModel() {
    private val extractor = CreativePersonaTextImporter(context.applicationContext)
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _imported = MutableStateFlow<PersonaImportedWork?>(null)
    val imported = _imported.asStateFlow()
    private val _history = MutableStateFlow<CreativePersonaHistory?>(null)
    val history = _history.asStateFlow()
    // Long text and optimistic-lock snapshots never go into a saved-state Bundle.
    private val _writingEdit = MutableStateFlow<PersonaWritingEditSnapshot?>(null)
    val writingEdit = _writingEdit.asStateFlow()
    private val _writingDraft = MutableStateFlow("")
    val writingDraft = _writingDraft.asStateFlow()
    private val _textEdit = MutableStateFlow<PersonaTextEditSnapshot?>(null)
    val textEdit = _textEdit.asStateFlow()
    private val _textDraft = MutableStateFlow("")
    val textDraft = _textDraft.asStateFlow()
    private val _inputSettings = MutableStateFlow(PersonaAnalysisInputSettings())
    val inputSettings = _inputSettings.asStateFlow()
    private val _inputPreview = MutableStateFlow<PersonaAnalysisInputPreview?>(null)
    val inputPreview = _inputPreview.asStateFlow()
    val preferences = (prefs?.personaPreferences ?: MutableStateFlow(PersonaPreferences()))
        .catch { _error.value = "读取人格全局设置失败，请重试。" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PersonaPreferences())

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
            .catch { _profilesReadError.value = it.message ?: "读取创作人格档案失败"; _profilesLoading.value = false }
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
                .catch { _detailsReadError.value = it.message ?: "读取档案详情失败"; _detailsLoading.value = false }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    } ?: MutableStateFlow(null)
    val historyEntries: StateFlow<List<CreativePersonaHistory>> = profileId?.let { id ->
        reload.flatMapLatest {
            repository.observeHistory(id).catch { _error.value = it.message ?: "读取历史记录失败" }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    } ?: MutableStateFlow(emptyList())

    init { if (profileId != null) viewModelScope.launch { try { _inputSettings.value = commands.inputSettings(profileId) } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { _error.value = "读取分析输入设置失败，请重新打开档案。" } } }

    fun retryRead() { reload.value += 1 }
    fun dismissError() { _error.value = null }
    fun clearImport() { if (!_busy.value) _imported.value = null }
    fun closeHistory() { _history.value = null }
    fun closePreview() { _inputPreview.value = null }
    fun openWritingEditor(text: String, expectedRaw: String) { _writingDraft.value = text; _writingEdit.value = PersonaWritingEditSnapshot(text, expectedRaw) }
    fun updateWritingDraft(text: String) { _writingDraft.value = text }
    fun closeWritingEditor() { _writingEdit.value = null; _writingDraft.value = "" }
    fun openTextEditor(snapshot: PersonaTextEditSnapshot) { _textDraft.value = snapshot.text; _textEdit.value = snapshot }
    fun updateTextDraft(text: String) { _textDraft.value = text }
    fun closeTextEditor() { _textEdit.value = null; _textDraft.value = "" }
    fun openHistory(historyId: Long) = command {
        val record = requireNotNull(withContext(Dispatchers.IO) { repository.getHistory(historyId) }) { "历史记录已不存在" }
        require(record.profileId == profileId) { "这条历史记录不属于当前档案" }
        _history.value = record
    }
    fun restoreHistory(historyId: Long, expectedRaw: String, onDone: () -> Unit) = command {
        withContext(Dispatchers.IO) { repository.restoreHistory(requireNotNull(profileId), historyId, expectedRaw) }; onDone()
    }

    /** Claim busy before launch to prevent two taps scheduling duplicate commands. */
    private fun command(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true; _error.value = null
        viewModelScope.launch {
            try { block() } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { _error.value = error.message?.takeIf { it.isNotBlank() } ?: "操作失败，请重试" }
            finally { _busy.value = false }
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
        require(name.isNotBlank()) { "请输入档案名称" }; require(workTitle.isNotBlank()) { "请输入作品名称" }
        val imported = requireNotNull(_imported.value) { "请先导入 TXT、EPUB 或 DOCX 作品" }
        val id = withContext(Dispatchers.IO) { repository.createProfile(name.trim(), workTitle.trim(), workType, imported.fileName, imported.text) }
        _imported.value = null; onCreated(id)
    }
    fun rename(id: Long, name: String, onDone: () -> Unit) = command {
        require(name.isNotBlank()) { "档案名称不能为空" }
        withContext(Dispatchers.IO) { repository.renameProfile(id, name.trim()) }; onDone()
    }
    fun delete(id: Long, onDone: () -> Unit) = command { commands.delete(id); onDone() }
    fun start(id: Long, sceneModelId: Long, workModelId: Long, reanalyze: Boolean, onDone: () -> Unit) = command {
        require(sceneModelId > 0 && workModelId > 0 && models.value.any { it.id == sceneModelId } && models.value.any { it.id == workModelId }) { "请选择可用的场景素材模型和综合模型" }
        commands.start(id, sceneModelId, workModelId, reanalyze)
        _inputSettings.value = _inputSettings.value.copy(mode = PersonaAnalysisInputMode.AUTO_ABSTRACT)
        onDone()
    }
    fun pause(id: Long) = command { commands.pause(id) }
    fun resume(id: Long) = command { commands.resume(id) }
    fun cancel(id: Long, onDone: () -> Unit) = command { commands.cancel(id); onDone() }
    fun retryMissing() = command { commands.retryMissing(requireNotNull(profileId)) }
    fun editWritingPersona(text: String, expectedRaw: String, onDone: () -> Unit) = command {
        withContext(Dispatchers.IO) { repository.editWritingPersona(requireNotNull(profileId), text, expectedRaw) }; onDone()
    }
    fun restoreWritingPersona(expectedRaw: String, onDone: () -> Unit) = command {
        withContext(Dispatchers.IO) { repository.restoreWritingPersona(requireNotNull(profileId), expectedRaw) }; onDone()
    }
    fun composePersona(workModelId: Long, onDone: () -> Unit) = command {
        require(workModelId > 0 && models.value.any { it.id == workModelId }) { "请选择可用的已配置模型" }
        commands.compose(requireNotNull(profileId), workModelId); onDone()
    }
    fun editInsight(id: String, expectedRaw: String, enabled: Boolean? = null, removed: Boolean? = null) = command {
        withContext(Dispatchers.IO) { repository.editInsight(requireNotNull(profileId), id, enabled = enabled, removed = removed, expectedRawResult = expectedRaw) }
    }
    fun restoreInsight(id: String, expectedRaw: String) = command {
        withContext(Dispatchers.IO) { repository.restoreInsight(requireNotNull(profileId), id, expectedRaw) }
    }
    fun saveTextEdit(title: String = _textEdit.value?.title.orEmpty()) = command {
        val edit = requireNotNull(_textEdit.value)
        val id = requireNotNull(profileId)
        val draft = _textDraft.value
        require(draft.isNotBlank()) { "正文不能为空" }
        when (edit.kind) {
            PersonaEditKind.REPORT -> withContext(Dispatchers.IO) { repository.editAnalysisReport(id, draft, edit.expectedRaw) }
            PersonaEditKind.INSIGHT -> withContext(Dispatchers.IO) { repository.editInsight(id, edit.insightId, text = draft, expectedRawResult = edit.expectedRaw) }
            PersonaEditKind.NEW_INSIGHT -> {
                require(title.isNotBlank()) { "请输入观点标题" }
                withContext(Dispatchers.IO) { repository.addInsight(id, edit.category, title.trim(), draft, edit.expectedRaw) }
            }
            PersonaEditKind.SUMMARY -> {
                val previous = requireNotNull(edit.inputSettings)
                require(commands.inputSettings(id) == previous) { "输入设置已变更，请保留本次文本，重新打开后再保存。" }
                val next = previous.copy(supplements = previous.supplements + (edit.sceneId to draft))
                commands.configureInput(id, next); _inputSettings.value = next
            }
        }
        closeTextEditor()
    }
    fun rebuildAnalysis(modelId: Long, onDone: () -> Unit) = command {
        require(models.value.any { it.id == modelId }) { "请选择可用的已配置模型" }
        commands.rebuildAnalysis(requireNotNull(profileId), modelId); onDone()
    }
    fun resolveRoleCandidate(raw: String, accept: Boolean) = command {
        withContext(Dispatchers.IO) { repository.resolveRoleCandidate(requireNotNull(profileId), raw, accept) }
    }
    fun editSummary(sceneId: Long) = command {
        val settings = commands.inputSettings(requireNotNull(profileId))
        _inputSettings.value = settings
        val text = settings.supplements[sceneId]
        openTextEditor(PersonaTextEditSnapshot(PersonaEditKind.SUMMARY, text.orEmpty(), "", sceneId = sceneId, inputSettings = settings))
    }
    fun previewInput(sceneId: Long) = command {
        _inputPreview.value = null
        _inputPreview.value = commands.inputPreview(requireNotNull(profileId), sceneId, _inputSettings.value.copy(mode = PersonaAnalysisInputMode.AUTO_ABSTRACT))
    }
    fun bindModels(ids: Set<Long>, onDone: () -> Unit) = command {
        withContext(Dispatchers.IO) { repository.bindModels(requireNotNull(profileId), ids) }; onDone()
    }
    fun saveAnalysisModels(scene: Long, work: Long, done: () -> Unit) = command {
        require(models.value.any { it.id == scene } && models.value.any { it.id == work }) { "所选模型已不可用，请重新选择" }
        requireNotNull(prefs).setPersonaAnalysisModels(scene, work)
        done()
    }
    fun setEnabled(enabled: Boolean) = command { requireNotNull(prefs) { "全局设置暂不可用" }.setPersonaEnabled(enabled) }
    fun setScope(purpose: PersonaPurpose, enabled: Boolean) = command { requireNotNull(prefs).setPersonaScope(purpose, enabled) }
    fun setTarget(chars: Int?) = command { requireNotNull(prefs).setPersonaCompileTargetChars(chars) }
    fun acknowledgeReview() = command { requireNotNull(prefs).acknowledgePersonaReview() }
}
