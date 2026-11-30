package com.lianwenqi.app.update

enum class UpdateDownloadPhase { IDLE, QUEUED, DOWNLOADING, READY, FAILED }

data class UpdateDownloadState(
    val versionName: String? = null,
    val phase: UpdateDownloadPhase = UpdateDownloadPhase.IDLE,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val error: String? = null
) {
    val isActive: Boolean
        get() = phase == UpdateDownloadPhase.QUEUED || phase == UpdateDownloadPhase.DOWNLOADING
}
