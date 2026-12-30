package com.lianwenqi.desktop

import java.awt.*
import javax.swing.*

internal fun tagLibrary(parent:Component,initial:StyleSampleLibrary,names:Set<String>,profile:String,save:(StyleSampleLibrary)->Unit){
    var library=initial
    val choices=(listOf("")+names+profile+library.samples.map{it.profile}+library.definitions.map{it.profile}).distinct()
    val scope=JComboBox(choices.map{it.ifBlank{"全局标签"}}.toTypedArray()).apply{selectedIndex=choices.indexOf(profile)}
    fun key()=choices[scope.selectedIndex]
    val search=JTextField(16)
    val list=writingList()
    val detail=writingText("")
    val view=JPanel(BorderLayout(6,8)).apply{preferredSize=Dimension(800,440)}
    fun lookup(name:String)=library.definitions.find{it.profile==key() && it.name==name}
    fun refresh(){
        val values=if(key().isBlank())library.tags else library.labels(key())-library.tags.toSet()
        list.setListData(values.filter{(it+" "+lookup(it)?.description.orEmpty()).contains(search.text.trim(),true)}.toTypedArray())
        if(list.model.size>0)list.selectedIndex=0 else detail.text="暂无匹配标签"
    }
    list.addListSelectionListener{
        val name=list.selectedValue ?: return@addListSelectionListener
        val record=lookup(name)
        val hits=library.samples.filter{(key().isBlank() || key()==it.profile) && name in it.allTags()}
            .flatMap{it.fragments()}.filter{name in it.tags}
        detail.text=buildString {
            appendLine("$name    ·    "+when(record?.automatic){true->"AI 创建";false->"用户创建";null->"已有标签"})
            appendLine(record?.description.orEmpty().ifBlank{"暂无说明"})
            appendLine("\n${hits.size} 个片段使用")
            hits.forEach{appendLine("\n${it.title}\n${it.text}")}
        }
        detail.caretPosition=0
    }
    fun change(old:String?,delete:Boolean){
        val field=JTextField(old.orEmpty())
        val info=JTextArea(old?.let{lookup(it)?.description}.orEmpty(),5,32).apply{lineWrap=true}
        val form=JPanel(BorderLayout()).apply{add(field,BorderLayout.NORTH);add(JScrollPane(info))}
        if(JOptionPane.showConfirmDialog(view,if(delete)"同时移除样本片段上的「$old」？" else form,
                if(delete)"删除标签" else "名称与使用说明",JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE)!=0)return
        val name=field.text.trim()
        val global=key().isBlank()
        require(name.length in 1..80 && info.text.length<=500){"名称限 1～80 字，使用说明限 500 字"}
        require(old==name || (name !in library.labels(key()) && (!global || library.samples.none{name in it.allTags()} && library.definitions.none{it.name==name}))){"已有同名标签"}
        fun update(tags:List<String>)=tags.mapNotNull{if(it!=old)it else if(delete)null else name}.distinct()
        val definitions=library.definitions.filterNot{it.profile==key() && it.name==old}
        val next=library.copy(
            definitions=if(delete)definitions else definitions+TagDefinition(key(),name,info.text.trim(),old?.let{lookup(it)?.automatic} ?: false),
            tags=if(!global)library.tags else if(old==null)library.tags+name else update(library.tags),
            samples=library.samples.map{sample->
                if(old==null || (!global && sample.profile!=key()))sample else sample.copy(tags=update(sample.tags),
                    annotations=sample.annotations.mapValues{update(it.value)}.filterValues{it.isNotEmpty()})
            })
        save(next)
        library=next
        refresh()
        list.setSelectedValue(name,true)
    }
    scope.addActionListener{refresh()}
    search.onEditorInput{refresh()}
    view.add(flow().apply{add(scope);add(JLabel("搜索名称或说明"));add(search)},BorderLayout.NORTH)
    view.add(JSplitPane(JSplitPane.HORIZONTAL_SPLIT,writingScroll(list),writingScroll(detail)).apply{dividerLocation=240;border=null})
    view.add(flow().apply{
        add(shelfButton("新增标签",Mark.ADD,Tone.ACTIVE){shelfAction(view){change(null,false)}})
        add(shelfButton("编辑",Mark.PEN){shelfAction(view){list.selectedValue?.let{change(it,false)}}})
        add(shelfButton("删除",Mark.TRASH,Tone.DANGER){shelfAction(view){list.selectedValue?.let{change(it,true)}}})
    },BorderLayout.SOUTH)
    refresh()
    view.isOpaque=false
    val page=writingPage().apply{
        add(writingBar("标签库",EditorUi.panel()),BorderLayout.NORTH)
        add(writingCard(16).apply{
            add(writingRow("标签与使用片段","选择标签，查看定义、来源和对应原文。",Mark.BOOKMARK),BorderLayout.NORTH)
            add(view)
        })
    }
    writingWindow(parent,"标签库与使用片段",page,950,620)
}
