package com.lianwenqi.app.ui.screens

internal enum class ReaderSystemBarsMode { VISIBLE, STATUS_ONLY, HIDDEN }

/** Android 可能在恢复 Activity 或窗口重新获焦时重置系统栏，届时重新应用当前菜单对应的状态。 */
internal class ReaderSystemBarsSynchronizer(
    private val apply: (ReaderSystemBarsMode) -> Unit
) {
    private var desired: ReaderSystemBarsMode? = null

    fun setDesired(immersive: Boolean, menuVisible: Boolean) {
        val mode = when {
            !immersive -> ReaderSystemBarsMode.VISIBLE
            menuVisible -> ReaderSystemBarsMode.STATUS_ONLY
            else -> ReaderSystemBarsMode.HIDDEN
        }
        if (desired == mode) return
        desired = mode
        apply(mode)
    }

    fun onResume() = reapply()

    fun onWindowFocusChanged(hasFocus: Boolean) {
        if (hasFocus) reapply()
    }

    private fun reapply() {
        desired?.let(apply)
    }
}
