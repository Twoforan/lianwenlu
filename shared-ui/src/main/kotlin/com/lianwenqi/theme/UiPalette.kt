package com.lianwenqi.theme

/** Android 与 Windows 共用的界面色。正文、封面和用户背景独立保存。 */
class UiPalette private constructor(private val night: Boolean) {
    private fun rgb(day: Int, dark: Int) = if (night) dark else day

    val accent = rgb(0x6658E8, 0x9F94FF)
    val onAccent = rgb(0xFFFFFF, 0x21194B)
    val accentSoft = rgb(0xF6F4FF, 0x29273A)
    val page = rgb(0xF7F7FB, 0x17161C)
    val surface = rgb(0xFFFFFF, 0x201F28)
    val text = rgb(0x181923, 0xF2EFF7)
    val muted = rgb(0x687187, 0xB1ACBD)
    val divider = rgb(0xEAECF2, 0x2E2C38)
    val success = rgb(0x2E7D32, 0x81C784)
    val warning = rgb(0xB65231, 0xFFBA9B)
    val danger = rgb(0xC63E4C, 0xFF8C99)
    val info = rgb(0x1565C0, 0x83B9FF)

    companion object {
        private val day = UiPalette(false)
        private val dark = UiPalette(true)
        fun forNight(night: Boolean) = if (night) dark else day
    }
}
