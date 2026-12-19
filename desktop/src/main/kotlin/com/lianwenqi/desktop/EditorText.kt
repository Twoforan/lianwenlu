package com.lianwenqi.desktop

/** 与 Android TextTool 保持同一口径，标点和空白不计入字数。 */
internal fun editorWordCount(text: String): Int {
    var words = 0
    var inWord = false
    for (c in text) {
        val cjk = c.code in 0x4E00..0x9FFF || c.code in 0x3400..0x4DBF ||
            c.code in 0x3040..0x30FF || c.code in 0xAC00..0xD7AF
        val letter = !cjk && c.isLetterOrDigit()
        if (cjk || (letter && !inWord)) words++
        inWord = letter
    }
    return words
}

private const val DIGITS = "零一二三四五六七八九"

private fun chinese(value: Int): String = when {
    value >= 1000 -> value.toString()
    value < 10 -> DIGITS[value].toString()
    else -> {
        val unit = if (value >= 100) 100 else 10
        val rest = value % unit
        val first = if (value < 20) "" else DIGITS[value / unit].toString()
        first + (if (unit == 100) "百" else "十") + when {
            rest == 0 -> ""
            unit == 100 && rest < 10 -> "零" + chinese(rest)
            else -> chinese(rest)
        }
    }
}

/** Android 的第 %N 卷写法在 999 之后也会使用阿拉伯数字。 */
private fun readIndex(text: String): Int {
    text.toIntOrNull()?.let { return it }
    var result = 0
    var current = 0
    for (c in text) {
        when (c) {
            '十', '百' -> {
                result += current.coerceAtLeast(1) * if (c == '百') 100 else 10
                current = 0
            }
            else -> current = DIGITS.indexOf(c).coerceAtLeast(0)
        }
    }
    return result + current
}

/** 只传入同卷标题，允许自定义前后缀和缺号。 */
internal fun nextEditorTitle(template: String, titles: List<String>): String {
    val token = Regex("%[nN]").find(template) ?: return template
    val prefix = Regex.escape(template.substring(0, token.range.first))
    val suffix = Regex.escape(template.substring(token.range.last + 1).substringBefore('%'))
    val digits = if (token.value == "%n") "[0-9]" else "[0-9${DIGITS}十百]"
    val matcher = Regex("$prefix($digits+)$suffix")
    val last = titles.maxOfOrNull { title ->
        matcher.find(title)?.let { readIndex(it.groupValues[1]) } ?: 0
    } ?: 0
    val next = if (last == Int.MAX_VALUE) titles.size + 1 else last + 1
    return numberedTitle(template, next)
}

internal fun numberedTitle(template: String, number: Int) =
    template.replace("%n", number.toString()).replace("%N", chinese(number))
