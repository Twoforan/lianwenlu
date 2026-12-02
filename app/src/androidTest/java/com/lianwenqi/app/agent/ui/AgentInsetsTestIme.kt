package com.lianwenqi.app.agent.ui

import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** A docked, offline system IME used only by instrumentation layout checks. */
class AgentInsetsTestIme : InputMethodService() {
    override fun onEvaluateInputViewShown(): Boolean = true

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val height = (240 * resources.displayMetrics.density).toInt()
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumHeight = height
            setBackgroundColor(Color.rgb(225, 228, 235))
            addView(TextView(context).apply {
                text = "布局测试输入法（仅测试包）"
                textSize = 18f
                setTextColor(Color.DKGRAY)
                gravity = Gravity.CENTER
            })
            addView(Button(context).apply {
                text = "输入测试回答"
                setOnClickListener {
                    currentInputConnection?.commitText("  Keep the original point of view.  ", 1)
                }
            })
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height)
        }
    }
}
