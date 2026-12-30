package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridLayout
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.awt.event.HierarchyEvent
import java.nio.file.Path
import java.util.Base64
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JCheckBox
import javax.swing.JPanel
import javax.swing.JSlider
import javax.swing.JToggleButton
import javax.swing.SwingUtilities
import javax.swing.SwingWorker

/** The same chapter export and naming controls as Android's toolbox. */
internal class ChapterToolbox(
    private val chapter: () -> DraftChapter?,
    private val book: () -> BookDraft?,
    private val root: () -> Path?,
    private val insert: (String) -> Unit,
    private val ai: (String, (String) -> Unit) -> Unit
) : JPanel(BorderLayout()) {
    private var placeNames = false
    private var gender = 0
    private var nameLength = 4
    private var generation = 0
    private val count = JSlider(1, 20, 5).apply { name = "toolbox.count"; isOpaque = false }
    private val result = EditorUi.area("随机取名结果", 2).apply {
        name = "toolbox.result"
        isEditable = false
        background = palette.page
        border = pad(8, 12, 8, 12)
    }
    private val male = choice("男", "toolbox.male") { gender = if (gender == 1) 0 else 1; updateChoices() }
    private val female = choice("女", "toolbox.female") { gender = if (gender == 2) 0 else 2; updateChoices() }
    private val lengths = (2..4).map { length ->
        choice("${length}字", "toolbox.length.$length") {
            nameLength = if (nameLength == length) 0 else length
            updateChoices()
        }
    }
    private val options = grid(5).apply { add(male); add(female); lengths.forEach(::add) }
    private val awake = ScreenAwake()
    private val keepOn = JCheckBox("保持屏幕常亮").apply { name = "toolbox.keepScreenOn"; isOpaque = false }
    private val more = panel(8)
    private var displayed = false

    init {
        name = "chapter.toolbox"
        isOpaque = false
        count.foreground = palette.accent
        val contents = EditorColumn().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = pad(8, 8, 14, 8)
        }
        fun addSection(caption: String, body: JPanel) {
            contents.add(panel(10).apply {
                add(label(caption, 12), BorderLayout.NORTH)
                add(body)
                alignmentX = 0f
                maximumSize = Dimension(Int.MAX_VALUE, preferredSize.height)
            })
        }
        addSection("分享章节", grid(4).apply {
            for (format in ChapterExportFormat.entries) add(shelfButton(format.title, height = 34) {
                val current = chapter() ?: return@shelfButton
                val draft = book() ?: return@shelfButton
                val directory = root() ?: throw IllegalStateException("书库尚未打开。")
                exportChapter(this@ChapterToolbox, directory, draft, current, format)
            }.apply {
                name = "toolbox.export.${format.name.lowercase()}"
                font = EditorUi.font(12)
                border = pad(0, 3, 0, 3)
            })
        })
        contents.add(Box.createVerticalStrut(16))
        val countText = label("5 个", 12, palette.accent)
        count.addChangeListener { countText.text = "${count.value} 个" }
        val namePanel = panel(8).apply {
            add(panel(6).apply {
                add(panel().apply { add(label("数量")); add(countText, BorderLayout.EAST) }, BorderLayout.NORTH)
                add(count)
            }, BorderLayout.NORTH)
            add(panel(8).apply {
                add(grid(2).apply {
                    val person = choice("人名生成", "toolbox.person") { placeNames = false; updateChoices() }
                    val place = choice("地名生成", "toolbox.place") { placeNames = true; updateChoices() }
                    add(person); add(place)
                    putClientProperty("toolbox.typeButtons", listOf(person, place))
                }, BorderLayout.NORTH)
                add(options)
                add(shelfButton("生成", tone = Tone.PRIMARY, height = 34) {
                    result.text = if (placeNames) NameGenerator.placeNames(count.value, nameLength).joinToString("、")
                        else NameGenerator.personNames(count.value, gender, nameLength).joinToString("、")
                }.apply { name = "toolbox.generate" }, BorderLayout.SOUTH)
            })
            add(panel(8).apply {
                add(EditorUi.scroll(result))
                add(grid(2).apply {
                    add(shelfButton("复制结果", tone = Tone.QUIET, height = 32) {
                        if (result.text.isNotBlank()) shelfAction(this@ChapterToolbox) {
                            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(result.text), null)
                        }
                    })
                    add(shelfButton("插入正文", tone = Tone.QUIET, height = 32) {
                        if (result.text.isNotBlank() && chapter() != null) {
                            insert("\n" + result.text)
                            result.text = ""
                        }
                    }.apply { name = "toolbox.insert" })
                }, BorderLayout.SOUTH)
            }, BorderLayout.SOUTH)
        }
        addSection("随机取名", namePanel)
        contents.add(Box.createVerticalStrut(8))
        val moreToggle = shelfButton("更多工具 ▾", tone = Tone.QUIET, height = 36) {
            more.isVisible = !more.isVisible
            contents.revalidate()
            contents.repaint()
        }.apply { name = "toolbox.more"; alignmentX = 0f }
        contents.add(moreToggle)
        more.apply {
            isVisible = false
            add(grid(2).apply {
                add(shelfButton("AI 人名", height = 34) { generateAi(false) })
                add(shelfButton("AI 地名", height = 34) { generateAi(true) })
            }, BorderLayout.NORTH)
            add(keepOn)
            maximumSize = Dimension(Int.MAX_VALUE, 80)
            alignmentX = 0f
        }
        contents.add(more)
        contents.add(Box.createVerticalGlue())
        add(EditorUi.scroll(contents))
        updateChoices()
        keepOn.addActionListener { applyScreenAwake(keepOn.isSelected) }
        addHierarchyListener { event ->
            if ((event.changeFlags and HierarchyEvent.DISPLAYABILITY_CHANGED.toLong()) != 0L) {
                if (isDisplayable) displayed = true else if (displayed) disposeTools()
            }
        }
    }

    private fun grid(columns: Int) = JPanel(GridLayout(1, columns, 7, 0)).apply { isOpaque = false }

    private fun choice(text: String, id: String, action: () -> Unit) = JToggleButton(text).apply {
        name = id
        font = EditorUi.font(12)
        preferredSize = Dimension(48, 34)
        isFocusPainted = false
        putClientProperty("JButton.buttonType", "roundRect")
        addActionListener { action() }
    }

    private fun updateChoices() {
        male.isSelected = gender == 1; female.isSelected = gender == 2
        options.removeAll()
        (options.layout as GridLayout).columns = if (placeNames) 3 else 5
        if (!placeNames) { options.add(male); options.add(female) }
        lengths.forEach(options::add)
        lengths.forEachIndexed { index, button -> button.isSelected = nameLength == index + 2 }
        fun visit(container: java.awt.Container) {
            for (component in container.components) {
                if (component is JToggleButton && component.name in listOf("toolbox.person", "toolbox.place")) {
                    component.isSelected = (component.name == "toolbox.place") == placeNames
                }
                if (component is java.awt.Container) visit(component)
            }
        }
        visit(this)
        revalidate(); repaint()
    }

    private fun generateAi(place: Boolean) {
        val request = ++generation
        val length = if (nameLength == 0) "" else "，每个${if (place) "地名" else "名字"}${nameLength}个汉字${if (place) "" else "（含姓氏）"}"
        val sex = when (gender) { 1 -> "男性"; 2 -> "女性"; else -> "" }
        val prompt = "请生成${count.value}个中文小说${if (place) "地名" else sex + "人名"}$length，用顿号分隔，只输出名字。"
        ai(prompt) { text ->
            val apply = { if (generation == request) result.text = text }
            if (SwingUtilities.isEventDispatchThread()) apply() else SwingUtilities.invokeLater(apply)
        }
    }

    private fun applyScreenAwake(enabled: Boolean) {
        if (!enabled) { awake.close(); return }
        keepOn.isEnabled = false
        object : SwingWorker<Unit, Unit>() {
            override fun doInBackground() = awake.open()
            override fun done() {
                keepOn.isEnabled = true
                shelfAction(this@ChapterToolbox) {
                    try { get() } catch (error: Exception) { keepOn.isSelected = false; throw error }
                }
            }
        }.execute()
    }

    fun resetBook() {
        disposeTools()
        result.text = ""
    }

    fun disposeTools() {
        generation++
        awake.close()
        keepOn.isSelected = false
    }
}

/** A hidden helper owns the Windows execution request. Its termination releases the request automatically. */
private class ScreenAwake : AutoCloseable {
    private var process: Process? = null
    private var epoch = 0

    fun open() {
        val request = synchronized(this) { ++epoch }
        require(System.getProperty("os.name").startsWith("Windows")) { "屏幕常亮需要 Windows。" }
        val script = """
            Add-Type -TypeDefinition 'using System; using System.Runtime.InteropServices; public class LianwenluScreen { [DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint flags); }'
            if ([LianwenluScreen]::SetThreadExecutionState([uint32]2147483651) -eq 0) { exit 2 }
            [Console]::Out.WriteLine('READY')
            [Console]::Out.Flush()
            [Console]::In.ReadLine() | Out-Null
            [LianwenluScreen]::SetThreadExecutionState([uint32]2147483648) | Out-Null
        """.trimIndent()
        val executable = Path.of(System.getenv("SystemRoot") ?: "C:\\Windows", "System32", "WindowsPowerShell", "v1.0", "powershell.exe")
        val helper = ProcessBuilder(executable.toString(), "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand",
            Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))).redirectErrorStream(true).start()
        synchronized(this) {
            if (epoch != request) { helper.destroy(); return }
            process?.destroy()
            process = helper
        }
        val ready = helper.inputStream.bufferedReader().use { reader ->
            generateSequence(reader::readLine).take(30).any { it == "READY" }
        }
        if (!ready) {
            close()
            throw IllegalStateException("无法启用屏幕常亮，请检查系统电源设置。")
        }
    }

    @Synchronized override fun close() {
        epoch++
        process?.destroy()
        process = null
    }
}
