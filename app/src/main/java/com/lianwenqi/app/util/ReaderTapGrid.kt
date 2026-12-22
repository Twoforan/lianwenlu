package com.lianwenqi.app.util

enum class TapAction(val code: Char, val label: String) {
    PREVIOUS('2', "上一页"), MENU('0', "菜单"), NEXT('1', "下一页"), NONE('-', "无操作")
}

/** Row-major layout and 33% / 66% boundaries match Legado's ReaderTapActionGrid. */
@ConsistentCopyVisibility
data class ReaderTapGrid private constructor(val encoded: String) {
    operator fun get(index: Int) = TapAction.entries.first { it.code == encoded[index] }

    fun actionAt(x: Float, y: Float, width: Int, height: Int): TapAction {
        if (width <= 0 || height <= 0 || x !in 0f..width.toFloat() || y !in 0f..height.toFloat()) {
            return TapAction.NONE
        }
        fun band(value: Float, extent: Int) = when {
            value < extent * .33f -> 0
            value < extent * .66f -> 1
            else -> 2
        }
        return get(band(y, height) * 3 + band(x, width))
    }

    fun assign(index: Int, action: TapAction) =
        restore(encoded.replaceRange(index, index + 1, action.code.toString()), this)

    companion object {
        val Default = ReaderTapGrid("221201211")
        fun restore(value: String?, fallback: ReaderTapGrid = Default): ReaderTapGrid {
            if (value == null || value.length != 9 || TapAction.MENU.code !in value ||
                value.any { c -> TapAction.entries.none { it.code == c } }) return fallback
            return ReaderTapGrid(value)
        }
    }
}
