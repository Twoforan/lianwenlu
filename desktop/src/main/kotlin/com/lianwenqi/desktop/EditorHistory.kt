package com.lianwenqi.desktop

import javax.swing.text.AbstractDocument
import javax.swing.text.AttributeSet
import javax.swing.text.DocumentFilter
import javax.swing.text.JTextComponent
import javax.swing.undo.CompoundEdit
import javax.swing.undo.UndoManager

/**
 * Swing 的一次替换可能分别发出删除、插入事件。用同一个编辑单元撤销二者，
 * 并且只在操作完成后通知外层，避免把替换过程中的空正文交给存盘或同步。
 */
internal class EditorHistory(private val publish: () -> Unit, private val onLimit: () -> Unit) {
    private val history = UndoManager().apply { limit = 200 }
    private var pending: CompoundEdit? = null
    private var loading = false
    val undo = shelfButton("撤销", Mark.UNDO, Tone.QUIET, "撤销  Ctrl+Z", 32) { undo() }
    val redo = shelfButton("重做", Mark.REDO, Tone.QUIET, "重做  Ctrl+Y", 32) { redo() }

    fun watch(field: JTextComponent, limit: Int = Int.MAX_VALUE,
              transform: ((Int, Int, String) -> String)? = null) {
        val document = field.document as AbstractDocument
        document.addUndoableEditListener { event -> pending?.addEdit(event.edit) }
        document.documentFilter = object : DocumentFilter() {
            override fun replace(fb: FilterBypass, offset: Int, length: Int, text: String?, attrs: AttributeSet?) {
                val next = if (!loading && attrs?.isDefined(javax.swing.text.StyleConstants.ComposedTextAttribute) != true)
                    transform?.invoke(offset, length, text.orEmpty()) ?: text else text
                edit(length, next) { fb.replace(offset, length, next, attrs) }
            }

            override fun insertString(fb: FilterBypass, offset: Int, string: String?, attr: AttributeSet?) {
                val next = if (!loading && attr?.isDefined(javax.swing.text.StyleConstants.ComposedTextAttribute) != true)
                    transform?.invoke(offset, 0, string.orEmpty()) ?: string else string
                edit(0, next) { fb.insertString(offset, next, attr) }
            }

            override fun remove(fb: FilterBypass, offset: Int, length: Int) = edit(length, null) { fb.remove(offset, length) }

            private fun edit(removed: Int, inserted: String?, applyChange: () -> Unit) {
                if (loading) return applyChange()
                if (document.length - removed > limit - inserted.orEmpty().length) return onLimit()
                val originalDot = field.caret.dot
                val originalMark = field.caret.mark
                val step = object : CompoundEdit() {
                    private var redoDot = 0
                    private var redoMark = 0
                    private fun restore(mark: Int, dot: Int) {
                        field.caretPosition = mark.coerceIn(0, document.length)
                        field.moveCaretPosition(dot.coerceIn(0, document.length))
                    }
                    override fun undo() {
                        redoDot = field.caret.dot
                        redoMark = field.caret.mark
                        super.undo()
                        restore(originalMark, originalDot)
                    }
                    override fun redo() {
                        super.redo()
                        restore(redoMark, redoDot)
                    }
                }
                pending = step
                try {
                    applyChange()
                } finally {
                    pending = null
                    step.end()
                }
                if (step.isSignificant) {
                    history.addEdit(step)
                    changed()
                }
            }
        }
    }

    fun load(populate: () -> Unit) {
        loading = true
        try {
            populate()
        } finally {
            loading = false
            history.discardAllEdits()
            updateButtons()
        }
    }

    fun undo() {
        if (history.canUndo()) {
            history.undo()
            changed()
        }
    }

    fun redo() {
        if (history.canRedo()) {
            history.redo()
            changed()
        }
    }

    private fun changed() {
        updateButtons()
        publish()
    }

    private fun updateButtons() {
        undo.isEnabled = history.canUndo()
        redo.isEnabled = history.canRedo()
    }
}
