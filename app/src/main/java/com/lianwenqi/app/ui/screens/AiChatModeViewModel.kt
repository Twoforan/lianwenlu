package com.lianwenqi.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lianwenqi.app.data.Prefs
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 保留已加载的聊天模式，切换 Tab 后不再先渲染一次普通聊天。 */
internal class AiChatModeViewModel(private val prefs: Prefs) : ViewModel() {
    // null 表示偏好尚未读出，不能把它当成普通模式。
    val mode = prefs.aiChatMode.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setMode(next: String) {
        if (next != mode.value) viewModelScope.launch { prefs.setAiChatMode(next) }
    }
}
