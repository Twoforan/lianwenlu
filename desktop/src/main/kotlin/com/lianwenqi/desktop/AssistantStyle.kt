package com.lianwenqi.desktop

import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.newId
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.GridLayout
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import javax.swing.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class StyleSample(val id: String = newId(), val profile: String, val title: String,
                                val text: String, val tags: List<String> = emptyList(),
                                val annotations: Map<Int,List<String>> = emptyMap()) {
    fun allTags() = (tags + annotations.values.flatten()).distinct()
}
@Serializable
internal data class TagDefinition(val profile:String,val name:String,val description:String="",val automatic:Boolean=false)
@Serializable
internal data class StyleSampleLibrary(val tags: List<String> = emptyList(), val samples: List<StyleSample> = emptyList(),
    val definitions:List<TagDefinition> = emptyList()){
    fun labels(profile:String) = (tags + definitions.filter{it.profile==profile}.map{it.name} +
        samples.filter{it.profile==profile}.flatMap{it.allTags()}).distinct().sorted()
}

internal class AssistantStyles(private val root: Path) {
    private val file = root.resolve("style-samples.json")
    private val json = Json { encodeDefaults = true }
    private var snapshot: String? = null
    fun load(): StyleSampleLibrary {
        if (Files.notExists(file, NOFOLLOW_LINKS)) return StyleSampleLibrary()
        require(Files.isRegularFile(file, NOFOLLOW_LINKS)) { "文风样本库无法读取。" }
        val text = Files.readString(file)
        val value = json.decodeFromString<StyleSampleLibrary>(text)
        require(value.samples.map { it.id }.distinct().size == value.samples.size)
        snapshot = text
        return value
    }
    fun save(value: StyleSampleLibrary) {
        val current = if (Files.notExists(file, NOFOLLOW_LINKS)) null else {
            require(Files.isRegularFile(file, NOFOLLOW_LINKS)); Files.readString(file)
        }
        require(current == snapshot) { "文风样本库已变化，请重新打开。" }
        val text = json.encodeToString(value)
        atomicWrite(file, text.toByteArray(Charsets.UTF_8)); snapshot = text
    }
}

internal fun assistantTagCandidates(root: Path?, profile: String = ""): List<String> {
    if (root == null) return emptyList()
    val library = AssistantStyles(root).load()
    return library.labels(profile)
}

internal fun styleSampleContext(root: Path?, profile: String, chapter: DraftChapter?, entries: List<SummaryTagEntry>,
                                count: Int): String {
    if (root == null || chapter == null || profile.isBlank() || count <= 0) return ""
    val library = AssistantStyles(root).load()
    val segments = summaryTagSegments(chapter.summary)
    val valid = entries.filter { entry -> entry.chapterId == chapter.id && segments.any { entry.matches(chapter.summary, it) } }
    val samples = chooseFragments(library,profile,valid.flatMap { it.tags },count)
    if (samples.isEmpty()) return ""
    return buildString {
        appendLine("文风样本，学习语言和节奏，禁止复制人物、情节或原句。")
        valid.forEach { appendLine("本章句段 ${it.segmentIndex + 1} 的文风标签 ${it.tags.joinToString("、")}\n${it.segmentText}") }
        samples.forEach { appendLine("\n样本 ${it.title} · ${it.tags.joinToString("、")}\n${it.text.take(3000)}") }
    }
}

internal fun manageAssistantStyles(parent: Component, root: Path, profile: String, ai: AiSettings? = null, names: Set<String> = emptySet(), initialId:String?=null, create:Boolean=false, onChange: () -> Unit = {}) {
    val store = AssistantStyles(root)
    var library = store.load()
    val rows = DefaultListModel<StyleSample>()
    val list = JList(rows).apply {
        name = "assistant.styleSamples"
        fixedCellHeight=44
        selectionBackground=palette.soft
        selectionForeground=palette.accent
        cellRenderer = object : DefaultListCellRenderer() {
            override fun getListCellRendererComponent(list: JList<*>?, value: Any?, index: Int, selected: Boolean, focus: Boolean): Component {
                val label = super.getListCellRendererComponent(list, value, index, selected, focus) as JLabel
                label.putClientProperty("html.disable", true)
                val sample = value as StyleSample
                label.text = "${sample.profile.ifBlank{"未绑定"}} · ${sample.title} · ${sample.text.length} 字符 · ${sample.allTags().joinToString("、")}"
                return label
            }
        }
    }
    val categories=(names+library.samples.map{it.profile}.filter{it.isNotBlank()}+profile).filter{it.isNotBlank()}.distinct()
    val scope=JComboBox((listOf("全部样本","未绑定")+categories).toTypedArray()).apply{
        selectedIndex=if(profile in categories)categories.indexOf(profile)+2 else 0
    }
    val query=searchBox("搜索标题或标签")
    fun refresh() {
        rows.clear()
        library.samples.filter{sample->
            val matches=when(scope.selectedIndex){
                0 -> true
                1 -> sample.profile.isBlank()
                else -> sample.profile==categories[scope.selectedIndex-2]
            }
            matches && (sample.title+" "+sample.allTags().joinToString()).contains(query.text.trim(),true)
        }.forEach(rows::addElement)
    }
    scope.addActionListener{refresh()}
    query.onEditorInput{refresh()}
    fun edit(existing: StyleSample?) {
        val style = JComboBox((listOf("") + names + profile + library.samples.map{it.profile}).distinct().toTypedArray()).apply {
            isEditable = names.isEmpty()
            selectedItem = existing?.profile ?: if(scope.selectedIndex>=2)categories[scope.selectedIndex-2] else ""
        }
        val title = EditorUi.input("样本标题", existing?.title.orEmpty())
        val tags = EditorUi.input("标签，顿号或逗号分隔", existing?.tags?.joinToString("、").orEmpty())
        val content = EditorUi.area("样本文本", 10).apply { text = existing?.text.orEmpty() }
        val form = EditorUi.panel(6).apply {
            preferredSize = Dimension(510, 400)
            add(JPanel(GridLayout(0, 1, 0, 3)).apply {
                add(EditorUi.label("所属文风档案")); add(style); add(EditorUi.label("样本标题")); add(title)
                add(EditorUi.label("标签")); add(tags)
            }, BorderLayout.NORTH)
            add(EditorUi.scroll(content))
            add(EditorUi.button("导入 TXT / EPUB / DOCX") {
                val chooser = JFileChooser()
                if (chooser.showOpenDialog(dialogOwner(parent)) == JFileChooser.APPROVE_OPTION) {
                    shelfAction(content){
                        content.text = readWriting(chooser.selectedFile)
                        if(title.text.isBlank()) title.text=chooser.selectedFile.nameWithoutExtension
                    }
                }
            }, BorderLayout.SOUTH)
        }
        shelfDialog(parent, if (existing == null) "添加文风样本" else "编辑文风样本", form, "保存", title) {
            require(title.text.isNotBlank() && content.text.isNotBlank()) { "请填写标题和样本正文，档案留空可解绑。" }
            require(content.text.length <= 200000) { "单条样本最多 20 万字符。" }
            val updated = StyleSample(existing?.id ?: newId(), (if(style.isEditable) style.editor.item else style.selectedItem)?.toString().orEmpty().trim(), title.text.trim(), content.text,
                tags.text.split(Regex("[、,，\\n]")).map { it.trim() }.filter { it.isNotBlank() }.distinct(),
                existing?.takeIf{it.text==content.text}?.annotations.orEmpty())
            val next=library.copy(samples=library.samples.filterNot{it.id==updated.id}+updated)
            store.save(next)
            library=next
            scope.selectedIndex=0
            query.text=""
            refresh()
            list.setSelectedValue(updated,true)
            onChange()
        }
    }
    refresh()
    lateinit var fragments:JButton
    val view = EditorUi.panel(8).apply {
        preferredSize = Dimension(840, 460)
        add(EditorUi.panel(8).apply{add(scope,BorderLayout.WEST);add(query)},BorderLayout.NORTH)
        add(EditorUi.scroll(list))
        add(JPanel(GridLayout(1, 0, 4, 0)).apply {
            fragments=EditorUi.button("片段与标签") {
                shelfAction(list) {
                    val selected=requireNotNull(list.selectedValue){"请选择样本"}
                    fragmentManager(if(initialId==null)list else parent,selected,library,ai){edited,automatic->
                        val additions=(edited.allTags()-library.labels(edited.profile).toSet()).map{
                            TagDefinition(edited.profile,it,automatic=automatic)
                        }.filter{it.profile.isNotBlank()}
                        val next=library.copy(samples=library.samples.map{if(it.id==edited.id)edited else it},
                            definitions=library.definitions+additions)
                        store.save(next)
                        library=next
                        refresh()
                        list.setSelectedValue(edited,true)
                        onChange()
                    }
                }
            }
            add(fragments)
            add(EditorUi.button("添加样本") { edit(null) })
            add(EditorUi.button("编辑样本") { list.selectedValue?.let(::edit) })
            add(EditorUi.button("删除样本") {
                list.selectedValue?.let { sample ->
                    if (confirmDeletion(parent, "文风样本", sample.title)) {
                        shelfAction(list){val next=library.copy(samples=library.samples.filterNot{it.id==sample.id});store.save(next);library=next;refresh();onChange()}
                    }
                }
            })
            add(EditorUi.button("标签库") {
                shelfAction(list){
                    tagLibrary(list,library,names, list.selectedValue?.profile ?: profile){next->
                        store.save(next);library=next;refresh();onChange()
                    }
                }
            })
            add(EditorUi.button("全局标签批录") {
                val field = EditorUi.area("全局标签，每行一个", 8).apply { text = library.tags.joinToString("\n") }
                shelfDialog(parent, "全局标签库", EditorUi.scroll(field).apply { preferredSize = Dimension(350, 240) }, "保存", field) {
                    val values = field.text.lines().map { it.trim() }.filter { it.isNotBlank() }.distinct()
                    require(values.all { it.length <= 80 }) { "标签名称不能超过 80 个字符。" }
                    val next=library.copy(tags=values,definitions=library.definitions.filter{it.profile.isNotBlank() || it.name in values});store.save(next);library=next;onChange()
                }
            })
        }, BorderLayout.SOUTH)
    }
    if(create){edit(null);return}
    if(initialId!=null){
        list.setSelectedValue(library.samples.firstOrNull{it.id==initialId},true)
        fragments.doClick(0)
        return
    }
    val page=writingPage().apply{
        add(writingBar("文风样本与标签",EditorUi.panel()),BorderLayout.NORTH)
        add(writingCard().apply{add(view)})
    }
    writingWindow(parent,"文风样本与标签",page,965,635)
}
