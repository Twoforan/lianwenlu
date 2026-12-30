package com.lianwenqi.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.data.StorageManagementService
import com.lianwenqi.app.data.storage.StorageCleanupResult
import com.lianwenqi.app.data.storage.StorageSnapshot
import com.lianwenqi.app.ui.appViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

private class ServiceStorageOperations(private val service: StorageManagementService) : StorageManagementOperations {
    override suspend fun scan(): StorageSnapshot = service.scan()

    override suspend fun preview(action: StorageAction): StorageCleanupResult = when (action) {
        StorageAction.TEMPORARY -> service.previewTemporaryCleanup()
        StorageAction.ATTACHMENTS -> service.previewOrphanAttachmentCleanup()
        StorageAction.MODELS -> service.previewLocalModelRemoval()
        StorageAction.INDEX -> service.previewSearchIndexCleanup()
        StorageAction.REBUILD -> error("Rebuilding requires explicit confirmation, not a cleanup preview")
    }

    override suspend fun execute(action: StorageAction, onProgress: (String) -> Unit): StorageCleanupResult = when (action) {
        StorageAction.TEMPORARY -> service.cleanTemporaryFiles()
        StorageAction.ATTACHMENTS -> service.cleanOrphanAttachments()
        StorageAction.MODELS -> service.removeLocalModels()
        StorageAction.INDEX -> service.clearSearchIndex()
        StorageAction.REBUILD -> service.rebuildSearchIndex(onProgress)
    }
}

internal class StorageManagementViewModel(
    service: StorageManagementService,
    nightMode: Flow<Boolean>
) : ViewModel() {
    val presenter = StorageManagementPresenter(ServiceStorageOperations(service), viewModelScope)
    val nightMode = nightMode.stateIn(viewModelScope, SharingStarted.Eagerly, false)
}

@Composable
fun StorageManagementScreen(onBack: () -> Unit) {
    val vm = appViewModel { StorageManagementViewModel(it.storageManagement, it.prefs.nightMode) }
    val state by vm.presenter.state.collectAsState()
    val nightMode by vm.nightMode.collectAsState()
    StorageManagementPage(
        state = state,
        nightMode = nightMode,
        onBack = onBack,
        onRefresh = vm.presenter::refresh,
        onRequestAction = vm.presenter::request,
        onConfirm = vm.presenter::confirm,
        onDismissConfirmation = vm.presenter::dismissConfirmation
    )
}
