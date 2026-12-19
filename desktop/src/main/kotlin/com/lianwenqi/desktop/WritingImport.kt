package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.panel
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridLayout
import java.io.File
import javax.swing.*
import javax.swing.filechooser.FileNameExtensionFilter

internal fun writingImport(parent:JComponent,persona:Boolean,prefs:WritingPrefs,save:(AnalysisState,List<Passage>)->Unit){
    val method=JComboBox(arrayOf("文风分析 · 快速分析","文风蒸馏 · 全量分批"))
    val name=EditorUi.input("档案名称")
    val work=EditorUi.input("作品名称")
    val genre=JComboBox(arrayOf("小说","散文","其他"))
    val files=linkedMapOf<File,Passage>()
    val list=writingList()
    val preview=writingText("")
    val text=writingText("").apply{isEditable=true;putClientProperty("JTextField.placeholderText","粘贴文字")}
    val hint=label("支持 TXT、EPUB、DOCX，可一次选取多份文件。",13)
    val count=label("",13,palette.accent)
    var busy=false
    val tabs=JTabbedPane()
    fun refresh(){
        val valid=files.values.count{it.text.trim().length>=if(persona)1 else 100}
        val total=files.values.sumOf{it.text.length}+text.document.length
        count.text="$valid / ${files.size} 个可用文件    ·    共 $total 字符"
    }
    fun showFiles(){
        list.setListData(files.values.map{"${it.label}   ·   ${it.text.length} 字符"}.toTypedArray())
        if(files.isNotEmpty())list.selectedIndex=files.size-1 else preview.text=""
        refresh()
    }
    list.addListSelectionListener {
        preview.text=files.values.elementAtOrNull(list.selectedIndex)?.text?.take(4000).orEmpty()
        preview.caretPosition=0
    }
    text.onEditorInput(::refresh)
    val chooser=JFileChooser().apply{
        isMultiSelectionEnabled=true
        fileFilter=FileNameExtensionFilter("作品 · TXT / EPUB / DOCX","txt","epub","docx")
    }
    val body=panel(12).apply{preferredSize=Dimension(740,445)}
    val choose=shelfButton("选择文件",Mark.ADD,Tone.ACTIVE){
        if(busy || chooser.showOpenDialog(body)!=JFileChooser.APPROVE_OPTION)return@shelfButton
        val selected=chooser.selectedFiles
        if(selected.isEmpty())return@shelfButton
        busy=true
        hint.text="正在本机读取 ${selected.size} 个文件…"
        tabs.selectedIndex=0
        object:SwingWorker<List<Pair<File,Result<Passage>>>,Unit>(){
            override fun doInBackground()=selected.map{file->
                file to runCatching{
                    val value=readWriting(file)
                    require(value.isNotBlank()){"未提取到正文"}
                    require(value.length<=2_000_000){"单个文件最多 200 万字符"}
                    Passage(file.name,value)
                }
            }
            override fun done(){
                busy=false
                if(!body.isShowing)return
                shelfAction(body){
                    val errors=mutableListOf<String>()
                    get().forEach{(file,entry)->
                        entry.onSuccess{files[file]=it}.onFailure{errors+="${file.name}   ${it.message}"}
                    }
                    val default=files.keys.firstOrNull()?.nameWithoutExtension.orEmpty()
                    if(name.text.isBlank())name.text=default
                    if(work.text.isBlank())work.text=default
                    hint.text="文件可继续添加，右侧预览前 4,000 字符。"
                    showFiles()
                    if(errors.isNotEmpty())JOptionPane.showMessageDialog(body,errors.joinToString("\n"),"部分文件无法导入",JOptionPane.WARNING_MESSAGE)
                }
            }
        }.execute()
    }
    fun field(title:String,c:JComponent)=panel(6).apply{add(label(title,13),BorderLayout.NORTH);add(c)}
    body.add(panel(12).apply{
        add(JPanel(GridLayout(1,0,12,0)).apply{
            isOpaque=false
            add(field("档案名称",name))
            if(persona){add(field("作品名称",work));add(field("作品类型",genre))}
            else add(field("创建方式",method))
        },BorderLayout.NORTH)
        add(writingCard(8,12).apply{
            add(writingRow(if(persona)"作品信息" else "文本样本","TXT、EPUB、DOCX    ·    支持多选",Mark.DOCUMENT,choose))
        })
    },BorderLayout.NORTH)
    tabs.addTab("已选文件",panel(8).apply{
        add(panel(4).apply{
            preferredSize=Dimension(265,150)
            add(writingScroll(list))
            add(shelfButton("移除所选",Mark.TRASH,Tone.QUIET,height=30){
                files.keys.elementAtOrNull(list.selectedIndex)?.let{files.remove(it);showFiles()}
            },BorderLayout.SOUTH)
        },BorderLayout.WEST)
        add(writingScroll(preview))
    })
    tabs.addTab("粘贴文本",writingScroll(text))
    body.add(tabs)
    body.add(panel(6).apply{
        add(hint,BorderLayout.NORTH)
        add(count)
        add(label(if(persona)"原文保存在本机。确认模型并开始分析后，才会发送预览中的内容。"
            else "每份样本至少 100 字符。快速分析均匀节选至 12,000 字符，蒸馏每批约 50,000 字符。",13),BorderLayout.SOUTH)
    },BorderLayout.SOUTH)
    refresh()
    shelfDialog(parent,if(persona)"新建创作人格档案" else "新建文风档案",body,"创建并预览",name){
        check(!busy){"请等待文件读取完成"}
        val title=name.text.trim()
        require(title.length in 1..100){"档案名称请输入 1 至 100 字"}
        val inputs=(files.values+Passage("粘贴文本",text.text)).filter{it.text.isNotBlank()}
        require(inputs.isNotEmpty()){"请选取文件或粘贴文字"}
        require(persona || inputs.all{it.text.trim().length>=100}){"每个文风样本至少需要 100 个字符，请移除过短样本"}
        val mode=if(persona)"人格" else if(method.selectedIndex==0)"快速" else "蒸馏"
        val parts=if(mode=="快速")listOf(quickWritingSample(inputs)) else inputs.flatMap{
            writingParts(it.label,it.text,if(persona)4500 else 50000,persona)
        }
        save(AnalysisState(title,mode,if(persona)genre.selectedItem.toString() else "",prefs.first,prefs.second,
            workTitle=if(persona)work.text.trim().ifBlank{title} else ""),parts)
    }
}
