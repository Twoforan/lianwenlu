package com.lianwenqi.app.ui.screens

/**
 * Keeps the persisted reader immersion choice authoritative when Android resumes the
 * activity or gives its window focus again. Some system UI implementations restore
 * their own bar state during those transitions.
 */
internal class ReaderSystemBarsSynchronizer(
    private val apply: (immersive: Boolean) -> Unit
) {
    private var desiredImmersive: Boolean? = null

    /** Update the policy and apply only when the persisted choice actually changes. */
    fun setDesired(immersive: Boolean) {
        if (desiredImmersive == immersive) return
        desiredImmersive = immersive
        apply(immersive)
    }

    fun onResume() = reapply()

    fun onWindowFocusChanged(hasFocus: Boolean) {
        if (hasFocus) reapply()
    }

    private fun reapply() {
        desiredImmersive?.let(apply)
    }
}
