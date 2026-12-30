package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import com.lianwenqi.sync.requireId
import java.awt.*
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.swing.*
import javax.swing.filechooser.FileNameExtensionFilter

internal fun <T> working(parent: Component?, title: String, operation: () -> T): T {
    val dialog = JDialog(parent?.let { SwingUtilities.getWindowAncestor(it) }, title, Dialog.ModalityType.APPLICATION_MODAL)
    dialog.defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
    dialog.contentPane = JProgressBar().apply { isIndeterminate = true; preferredSize = Dimension(340, 20) }
    dialog.pack()
    dialog.setLocationRelativeTo(parent?.let(::dialogOwner))
    val worker = object : SwingWorker<T, Unit>() {
        override fun doInBackground() = operation()
        override fun done() { dialog.dispose() }
    }
    worker.execute()
    dialog.isVisible = true
    return try { worker.get() } catch (failure: java.util.concurrent.ExecutionException) {
        throw IllegalArgumentException(failure.cause?.message ?: "操作失败。", failure)
    }
}

private fun chooseBackup(parent: Component, source: DesktopBackup, restore: Boolean): DesktopBackup? {
    val list = JPanel(GridLayout(0, 1, 0, 4))
    fun choice(text: String, selected: Boolean = true) = JCheckBox().apply {
        putClientProperty("html.disable", true)
        this.text = text
        isSelected = selected
        list.add(this)
    }
    val books = source.books.associate { entry ->
        val draft = entry.book
        draft.id to choice("《" + draft.title + "》   " + draft.chapters.size + " 章  ·  " + draft.outlines.size + " 条大纲")
    }
    val styles = (source.styles.keys + source.samples.samples.map { it.profile }).associateWith { choice("文风 · $it") }
    val prompts = if (source.templates.isNotEmpty()) choice("提示词库与人格档案（" + source.templates.size + " 条）") else null
    val preferences = source.preferences?.let { choice("主题、前缀词与分卷压缩设置" + if (restore) "（替换当前设置）" else "", !restore) }
    val outline = JCheckBox("大纲", true)
    val summary = JCheckBox("梗概", true)
    val body = JCheckBox("正文", true)
    val view = panel(10).apply {
        preferredSize = Dimension(570, 375)
        add(flow().apply {
            add(shelfButton("全选") { list.components.filterIsInstance<JCheckBox>().forEach { it.isSelected = true } })
            add(shelfButton("全不选") { list.components.filterIsInstance<JCheckBox>().forEach { it.isSelected = false } })
            if (books.isNotEmpty()) { add(label("书稿内容")); add(outline); add(summary); add(body) }
        }, BorderLayout.NORTH)
        add(scroll(panel().apply { add(list, BorderLayout.NORTH) }))
        add(label(if (restore) "书稿将恢复为独立副本。同名文风和提示词会自动改名。"
            else "ZIP 为明文，不含密钥、模型、聊天历史和检索索引。", 13), BorderLayout.SOUTH)
    }
    var selected: DesktopBackup? = null
    shelfDialog(parent, if (restore) "预览备份" else "数据备份", view, if (restore) "恢复所选" else "选择保存位置") {
        selected = source.selected(books.filterValues { it.isSelected }.keys, styles.filterValues { it.isSelected }.keys,
            prompts?.isSelected == true, preferences?.isSelected == true, outline.isSelected, summary.isSelected, body.isSelected)
    }
    return selected
}

private fun zipChooser() = JFileChooser().apply { fileFilter = FileNameExtensionFilter("电脑端备份 ZIP", "zip") }

internal fun exportBackup(parent: Component, library: Library, ai: AiSettings?) {
    val selected = chooseBackup(parent, backupSnapshot(library, ai), false) ?: return
    val chooser = zipChooser()
    val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
    chooser.selectedFile = java.io.File("炼文炉-$stamp.zip")
    if (chooser.showSaveDialog(dialogOwner(parent)) != JFileChooser.APPROVE_OPTION) return
    val file = chooser.selectedFile.toPath()
    val path = if (file.toString().endsWith(".zip", true)) file else file.resolveSibling(file.fileName.toString() + ".zip")
    working(parent, "正在备份…") { writeBackup(path, selected, library.shelfData) }
    JOptionPane.showMessageDialog(dialogOwner(parent), "备份已保存至\n$path")
}

internal fun importBackup(parent: Component, library: Library, ai: AiSettings?, refresh: () -> Unit) {
    val chooser = zipChooser()
    if (chooser.showOpenDialog(dialogOwner(parent)) != JFileChooser.APPROVE_OPTION) return
    val path = chooser.selectedFile.toPath()
    val backup = working(parent, "正在检查备份…") { readBackup(path) }
    val selected = chooseBackup(parent, backup, true) ?: return
    try {
        working(parent, "正在恢复…") { restoreBackup(library, ai, selected) }
        JOptionPane.showMessageDialog(dialogOwner(parent), "已恢复所选内容，新增 " + selected.books.size + " 本书。")
    } catch (error: Exception) {
        throw IllegalArgumentException("恢复中断。已恢复的副本会保留，请先检查书库。\n" + error.message, error)
    } finally { refresh() }
}

internal fun indexFiles(root: Path): List<Path> {
    val folder = root.resolve("assistant")
    if (!Files.isDirectory(folder, NOFOLLOW_LINKS)) return emptyList()
    return Files.newDirectoryStream(folder, "*.vectors.json").use { paths ->
        paths.filter { Files.isRegularFile(it, NOFOLLOW_LINKS) &&
            runCatching { requireId(it.fileName.toString().removeSuffix(".vectors.json")) }.isSuccess }
    }
}

internal fun storageManager(parent: Component, library: Library) {
    val root = library.root
    val indexes = indexFiles(root)
    val names = library.shelf().associate { it.id to it.title }
    fun size(bytes: Long) = if (bytes < 1024) "$bytes B" else if (bytes < 1048576) "%.1f KiB".format(bytes / 1024.0)
        else "%.1f MiB".format(bytes / 1048576.0)
    val usage = working(parent, "正在统计书库占用…") {
        val totals = mutableMapOf<String, Long>()
        Files.walk(root).use { paths ->
            paths.filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }.forEach { file ->
                val key = when (root.relativize(file).first().toString()) {
                    "books" -> "书稿"
                    "images" -> "图片"
                    "backups" -> "本地副本"
                    "assistant" -> if (file in indexes) "向量索引" else "对话与附件"
                    else -> "其他文件"
                }
                totals[key] = totals.getOrDefault(key, 0L) + Files.size(file)
            }
        }
        totals
    }
    val list = JPanel(GridLayout(0, 1, 0, 5))
    list.add(label("书库合计 " + size(usage.values.sum()), 16, palette.ink, true))
    usage.forEach { (title, bytes) -> list.add(label("$title   " + size(bytes))) }
    list.add(label(if (indexes.isEmpty()) "暂无可清理的向量索引" else "选择要清理的向量索引，重建可能产生费用。", 13, palette.ink, true))
    val checks = indexes.associateWith { path ->
        val id = path.fileName.toString().substringBefore('.')
        JCheckBox().apply {
            putClientProperty("html.disable", true)
            text = (names[id] ?: id) + "  ·  " + size(Files.size(path))
            list.add(this)
        }
    }
    val view = scroll(panel().apply { add(list, BorderLayout.NORTH) }).apply { preferredSize = Dimension(500, 330) }
    if (checks.isEmpty()) return JOptionPane.showMessageDialog(dialogOwner(parent), view, "存储管理", JOptionPane.PLAIN_MESSAGE)
    shelfDialog(parent, "存储管理", view, "清理所选", danger = true, beforeAccept = {
        val total = checks.values.count { it.isSelected }
        require(total > 0) { "请先选择要清理的索引。" }
        confirmDeletion(list, "向量索引", "$total 项", "书稿、对话及备份将保留。")
    }) {
        val valid = indexFiles(root).toSet()
        checks.filterValues { it.isSelected }.keys.forEach { require(it in valid); Files.delete(it) }
    }
}
