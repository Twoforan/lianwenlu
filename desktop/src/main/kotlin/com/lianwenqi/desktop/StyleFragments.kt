package com.lianwenqi.desktop

import java.awt.*
import javax.swing.*
import kotlin.random.Random

internal fun StyleSample.fragments()=writingParts(title,text,1200,false).mapIndexed { index,part ->
    copy(title=part.label,text=part.text,tags=(tags+annotations[index].orEmpty()).distinct(),annotations=emptyMap())
}

internal fun chooseFragments(library:StyleSampleLibrary,profile:String,tags:List<String>,limit:Int):List<StyleSample>{
    if(profile.isBlank()) return emptyList()
    val weights=tags.groupingBy{it}.eachCount().mapValues { (tag,count)->
        count*when {
            listOf("场景","情节","表达","描写","句式").any{it in tag}-> 3.0
            listOf("情绪","氛围","节奏").any{it in tag}-> 2.0
            else -> 1.5
        }
    }
    val all=library.samples.filter{it.profile==profile}.flatMap{it.fragments()}
    val pool=all.map{it to it.tags.sumOf{tag->weights[tag] ?: 0.0}}.filter{it.second>0}.toMutableList()
    val size=limit.coerceIn(0,20)
    if(pool.isEmpty())return all.shuffled().take(size)
    return List(minOf(size,pool.size)){
        var ticket=Random.nextDouble(pool.sumOf{it.second})
        val i=pool.indexOfFirst{ticket-=it.second; ticket<0}
        pool.removeAt(if(i<0)pool.lastIndex else i).first
    }
}

internal fun fragmentManager(parent:Component,sample:StyleSample,library:StyleSampleLibrary,ai:AiSettings?,save:(StyleSample,Boolean)->Unit){
    val view=JPanel(BorderLayout(6,8)).apply{preferredSize=Dimension(830,455)}
    val parts=sample.fragments()
    var draft=sample
    val list=JList<Int>().apply{fixedCellHeight=44;selectionBackground=palette.soft;selectionForeground=palette.accent}
    val area=writingText("")
    val filter=JTextField(14)
    val info=EditorUi.label("",13)
    val known=library.labels(sample.profile)
    val definitions=library.definitions.filter{it.profile==sample.profile || it.profile.isBlank()}.joinToString("；"){it.name+"："+it.description}
    val model=ai?.let{ModelChoice(it,"")}
    list.cellRenderer=object:DefaultListCellRenderer(){
        override fun getListCellRendererComponent(l:JList<*>?,v:Any?,i:Int,selected:Boolean,focus:Boolean):Component{
            val index=v as Int
            val name="片段 ${index+1}    "+draft.annotations[index].orEmpty().joinToString("、").ifBlank{"未标记"}
            return super.getListCellRendererComponent(l,name,i,selected,focus)
        }
    }
    fun refresh(){
        val old=list.selectedValue
        list.setListData(parts.indices.filter{i->(draft.tags+draft.annotations[i].orEmpty()).joinToString().contains(filter.text.trim(),true)}.toTypedArray())
        if(old!=null)list.setSelectedValue(old,true)
        if(list.selectedIndex<0 && list.model.size>0)list.selectedIndex=0
        info.text="${parts.size} 个片段   ·   已标记 ${draft.annotations.size}   ·   样本标签 ${draft.tags.joinToString("、")}"
    }
    list.addListSelectionListener{area.text=list.selectedValue?.let{parts[it].text}.orEmpty();area.caretPosition=0}
    filter.onEditorInput{refresh()}
    var job:AssistantJob?=null
    fun button(name:String,fn:()->Unit)=shelfButton(name,tone=if(name.startsWith("分析"))Tone.PRIMARY else Tone.NORMAL){shelfAction(view,fn)}
    view.isOpaque=false
    view.add(EditorUi.panel(8).apply{add(info);add(flow().apply{add(EditorUi.label("搜索标签"));add(filter)},BorderLayout.EAST)},BorderLayout.NORTH)
    view.add(JSplitPane(JSplitPane.HORIZONTAL_SPLIT,writingScroll(list),writingScroll(area)).apply{dividerLocation=300;border=null})
    view.add(flow().apply{
        add(button("编辑片段标签"){
            check(job==null)
            val i=requireNotNull(list.selectedValue)
            val value=JOptionPane.showInputDialog(view,"多个标签用顿号分隔",draft.annotations[i].orEmpty().joinToString("、")) ?: return@button
            val tags=value.split('、',',','，').map{it.trim()}.filter{it.isNotBlank()}.distinct()
            val updated=draft.copy(annotations=if(tags.isEmpty())draft.annotations-i else draft.annotations+(i to tags))
            save(updated,false);draft=updated;refresh()
        })
        if(ai!=null && model!=null){
            model.preferredSize=Dimension(180,30)
            add(model)
            add(button("分析未标记片段"){
                check(job==null){"正在分析"}
                require(sample.profile.isNotBlank()){"请先绑定档案"}
                val runtime=resolveAssistantModel(ai.root,"",ai.config,model.id())
                checkCredential(runtime.base,runtime.key)
                val pending=parts.indices.filter{it !in draft.annotations}
                require(pending.isNotEmpty()){"已全部标记"}
                if(JOptionPane.showConfirmDialog(view,"向 ${runtime.model} 发送 ${pending.size} 个片段及现有标签，可能产生多次费用。","分析标签",JOptionPane.OK_CANCEL_OPTION)!=0)return@button
                val token=AssistantJob()
                job=token
                kotlin.concurrent.thread(isDaemon=true){
                    try {
                        val labels=known.toMutableSet()
                        for(i in pending){
                            val answer=askWriting(runtime,"为片段提取1至6个文风标签。优先复用${labels.joinToString("、")}。定义：$definitions。新标签用分类：名称，只输出顿号分隔的标签，不解释。\n${parts[i].text}",token)
                            val tags=answer.split('、','，',',').map{it.trim()}.distinct()
                            require(tags.size in 1..6 && tags.all{it.length in 1..40 && '\n' !in it}){"标签格式错误"}
                            labels.addAll(tags)
                            SwingUtilities.invokeAndWait{
                                token.check()
                                val updated=draft.copy(annotations=draft.annotations+(i to tags))
                                save(updated,true);draft=updated;refresh()
                            }
                        }
                    }catch(e:Exception){
                        SwingUtilities.invokeLater{if(!token.cancelled)JOptionPane.showMessageDialog(view,e.cause?.message ?: e.message)}
                    }finally{SwingUtilities.invokeLater{job=null;refresh()}}
                }
            })
            add(button("停止"){job?.cancel()})
        }
    },BorderLayout.SOUTH)
    refresh()
    val page=writingPage().apply{
        add(writingBar("样本样式",EditorUi.label(sample.profile.ifBlank{"未绑定"},14,palette.accent,true)),BorderLayout.NORTH)
        add(writingCard(16).apply{
            add(writingRow(sample.title,"${sample.text.length} 字符   ·   ${parts.size} 个片段",Mark.DOCUMENT),BorderLayout.NORTH)
            add(view)
        })
    }
    try{writingWindow(parent,"样本样式",page,950,620)}finally{job?.cancel()}
}
