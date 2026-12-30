package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.button
import com.lianwenqi.desktop.EditorUi.input
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.panel
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.nio.file.InvalidPathException
import java.nio.file.Path
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.JPanel

/** The first-run dialog and Settings share the same folder picker and validation. */
internal class LibraryChooser(
    defaultRoot: Path, current: Path?, pending: Path?,
    browse: (Component, Path) -> Path? = ::browseLibrary
) : JPanel(BorderLayout(0, 12)) {
    val path = input("书库文件夹", (pending ?: current ?: defaultRoot).toString()).apply {
        name = "library.destination"
        preferredSize = Dimension(445, 36)
        caretPosition = text.length
    }

    init {
        isOpaque = false
        add(label("选择空文件夹新建书库，或打开已有书库（包含 desktop.id 和 books）。", 14, palette.ink), BorderLayout.NORTH)
        add(panel(8).apply {
            add(path)
            add(shelfButton("浏览…", Mark.FOLDER) {
                shelfAction(this) {
                    val initial = runCatching { destination() }.getOrDefault(defaultRoot)
                    browse(this, initial)?.let { path.text = it.toString() }
                }
            }, BorderLayout.EAST)
        })
        add(panel(6).apply {
            add(panel().apply {
                add(label(if (current == null) "书稿、备份和设置将保存在此文件夹。" else "完全退出并重开后生效。不会移动或合并原书库。", 13))
                add(button("使用默认位置", defaultRoot.toString()) { path.text = defaultRoot.toString() }, BorderLayout.EAST)
            }, BorderLayout.NORTH)
            if (current != null) add(label("如需搬家，请先退出并复制整个书库，再选择副本。换路径后可能需要重填模型密钥。", 12))
        }, BorderLayout.SOUTH)
    }

    fun destination(): Path {
        val root = try { Path.of(path.text.trim()) } catch (_: InvalidPathException) {
            error("书库路径无效，请通过「浏览」选择文件夹。")
        }
        check(root.isAbsolute) { "请填写完整路径或通过「浏览」选择文件夹。" }
        return root.normalize()
    }
}

private fun browseLibrary(parent: Component, initial: Path): Path? {
    val folder = initial.toFile()
    val chooser = JFileChooser(if (folder.isDirectory) folder else folder.parentFile).apply {
        dialogTitle = "选择书库文件夹"
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        isAcceptAllFileFilterUsed = false
    }
    return if (chooser.showDialog(dialogOwner(parent), "选择文件夹") == JFileChooser.APPROVE_OPTION)
        chooser.selectedFile.toPath() else null
}

internal fun <T> chooseLibrary(parent: Component?, startup: LibraryStartup, current: Path?, accept: (Path) -> T): T? {
    val form = LibraryChooser(startup.defaultRoot, current, startup.pendingRoot)
    var selected: T? = null
    shelfDialog(parent, if (current == null) "选择书库位置" else "更换书库", form,
        if (current == null) "打开书库" else "下次启动使用", form.path) {
        val path = form.destination()
        selected = working(form, "正在检查书库…") {
            try { accept(path) } catch (e: Exception) {
                throw IllegalStateException(startup.failureMessage(e), e)
            }
        }
    }
    return selected
}

internal fun resolveLibrary(startup: LibraryStartup, failure: Throwable?): Library? {
    var error = failure
    while (error != null) {
        val message = startup.failureMessage(error)
        if (!startup.packaged || runCatching { startup.defaultRoot }.isFailure) {
            JOptionPane.showMessageDialog(null, message, "无法打开书库", JOptionPane.ERROR_MESSAGE)
            kotlin.system.exitProcess(1)
        }
        when (JOptionPane.showOptionDialog(null, message, "无法打开书库", JOptionPane.DEFAULT_OPTION,
            JOptionPane.WARNING_MESSAGE, null, arrayOf("重试", "重新选择书库", "退出"), "重试")) {
            0 -> {
                val retry = working(null, "正在打开书库…") { runCatching { startup.open() } }
                retry.getOrNull()?.let { return it }
                error = retry.exceptionOrNull()
            }
            1 -> break
            else -> return null
        }
    }
    return chooseLibrary(null, startup, null, startup::openSelected)
}
