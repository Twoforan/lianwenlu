package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.pad
import java.awt.*
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.*
import kotlinx.serialization.json.Json

internal fun writingHome(library:Library?,settings:AiSettings?):JPanel {
    val persona=library==null
    val page=writingPage()
    var tab=0
    var order=1
    val picked=mutableSetOf<String>()
    var selecting=false
    fun date(time:Long?)=if(time==null || time==0L)"时间未知" else java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(java.util.Date(time))
    lateinit var render:()->Unit
    fun perform(action:()->Unit){
        shelfAction(page,action)
        render()
    }
    fun button(text:String,mark:Mark?=null,tone:Tone=Tone.QUIET,action:()->Unit)=
        shelfButton(text,mark,tone,height=36){perform(action)}
    fun studio(create:Boolean=false,file:Path?=null){
        val ai=requireNotNull(settings){"请先修复模型配置"}
        val selected=if(create)createWritingProject(page,ai,persona) ?: return else file
        writingStudio(page,ai,library?.shelfData,selected)
    }
    fun taskList():List<Pair<Path,AnalysisState>>{
        val dir=(library?.root ?: requireNotNull(settings).root).resolve(if(persona)"persona-work" else "style-work")
        if(!Files.isDirectory(dir) || Files.isSymbolicLink(dir))return emptyList()
        return Files.newDirectoryStream(dir,"*.json").use{files->
            files.filterNot{Files.isSymbolicLink(it)}.sortedByDescending{it.toFile().lastModified()}.mapNotNull{file->
                runCatching{file to Json.decodeFromString<AnalysisState>(Files.readString(file))}.getOrNull()
            }
        }
    }
    fun card(name:String,subtitle:String,mark:Mark,body:String,foot:String,actions:JPanel,open:()->Unit):SurfacePanel=
        writingCard(10,15).apply{
            add(writingRow(name,subtitle,mark,JLabel(Mark.CHEVRON.icon(19,palette.muted))),BorderLayout.NORTH)
            add(writingText(body.trim().take(160),14).apply{
                isFocusable=false
                border=pad(0,0,0,0)
                cursor=Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            })
            add(panel(4).apply{
                border=BorderFactory.createMatteBorder(1,0,0,0,palette.edge)
                add(label(foot,12,palette.muted))
                add(actions,BorderLayout.EAST)
            },BorderLayout.SOUTH)
            writingClick{perform(open)}
        }
    fun empty(title:String,tip:String,mark:Mark)=writingCard().apply{
        val center=panel(10).apply {
            add(writingTile(mark,54),BorderLayout.NORTH)
            add(label(title,16,palette.ink,true).apply{horizontalAlignment=SwingConstants.CENTER})
            add(label(tip,13).apply{horizontalAlignment=SwingConstants.CENTER},BorderLayout.SOUTH)
        }
        layout=GridBagLayout()
        add(center)
    }
    fun heading(title:String,actions:JPanel)=panel().apply{
        add(label(title,17,palette.ink,true))
        add(actions,BorderLayout.EAST)
    }
    fun tasks(column:WritingColumn,items:List<Pair<Path,AnalysisState>>){
        if(items.isEmpty())return
        column.tiles(items.map{(file,s)->
            writingEntry(s.title,"${s.mode}  ·  ${s.phase}    成功 ${s.results.size}    跳过 ${s.skipped.size}",Mark.STATS){
                perform{studio(file=file)}
            }
        },74)
    }
    fun personas(column:WritingColumn,ai:AiSettings){
        val prefs=ai.root.writingPrefs()
        fun model(id:String)=if(id.isBlank())ai.active?.label ?: "默认模型" else ai.catalog.profiles.find{it.id==id}?.label ?: "待配置"
        val summary=if(prefs.first==prefs.second)"场景与综合分析  ·  "+model(prefs.first) else "场景  ·  "+model(prefs.first)+"      综合  ·  "+model(prefs.second)
        column.row(writingCard().apply{
            add(writingRow("分析模型",summary,Mark.MAGIC,button("配置模型",tone=Tone.ACTIVE){writingOptions(page,ai)}))
        },80)
        val saved=ai.catalog.templates.filter{it.type==TemplateType.PERSONA}
        val jobs=taskList()
        val pending=jobs.filter{(_,s)->saved.none{it.id==s.published}}
        column.row(heading("我的档案",flow().apply{add(label("${saved.size+pending.size} 个档案",13))}),30)
        tasks(column,pending)
        if(saved.isEmpty() && pending.isEmpty()){
            column.row(empty("还没有创作人格档案","导入一部 TXT、EPUB 或 DOCX 作品，创建后进入总览，点击「开始分析」。",Mark.BOOK),212)
            column.row(button("导入作品并新建",Mark.ADD,Tone.PRIMARY){studio(true)},48)
        }
        column.tiles(saved.map{item->
            val bound=ai.catalog.profiles.filter{it.personaId==item.id}
            val job=jobs.find{it.second.published==item.id}
            val active=if(prefs.enabled)item.scopes.intersect(prefs.scopes) else emptySet()
            fun detail(){
                val body=writingPage()
                body.add(writingBar(item.title,flow(5).apply{
                    if(job!=null)add(shelfButton("查看画像",Mark.MAGIC,Tone.ACTIVE){shelfAction(body){studio(file=job.first)}})
                    add(shelfButton("复制",Mark.PASTE){writingAreaCopy(item.content)})
                    add(shelfButton("编辑",Mark.PEN){
                        editPersonaText(body,ai,item)
                        SwingUtilities.getWindowAncestor(body)?.dispose()
                    })
                }),BorderLayout.NORTH)
                body.add(writingCard(14,20).apply{
                    add(writingRow("最终创作人格","${item.content.length} 字符   ·   "+active.joinToString("、").ifBlank{"未启用"},Mark.BOOK),BorderLayout.NORTH)
                    add(writingScroll(writingText(item.content)))
                    add(label("绑定模型    "+bound.joinToString("、"){it.label}.ifBlank{"暂未绑定"}),BorderLayout.SOUTH)
                })
                writingWindow(page,"创作人格档案",body,850,590)
            }
            card(item.title,job?.second?.let{"${it.genre}   ·   ${it.phase}"} ?: "人格档案   ·   ${item.content.length} 字符",
                Mark.BOOK,item.content,"已绑定 ${bound.size} 个模型",flow(2).apply{
                    add(button("绑定模型",tone=Tone.QUIET){bindWriting(page,ai,item)})
                    add(writingMenu(listOf(
                        button("编辑正文"){editPersonaText(page,ai,item)},
                        button("复制正文"){writingAreaCopy(item.content)},
                        button("删除档案"){
                            if(confirmDeletion(page,"人格档案",item.title,"同时解除模型绑定。原文与任务记录可在作品分析内另行删除。")){
                                ai.update(ai.catalog.copy(templates=ai.catalog.templates-item,profiles=ai.catalog.profiles.map{
                                    if(it.personaId==item.id)it.copy(personaId="") else it
                                }))
                            }
                        }
                    )))
                },::detail)
        },184)
    }
    fun styles(column:WritingColumn,library:Library,samples:StyleSampleLibrary){
        val data=library.shelfData
        val state=data.state
        fun manage(name:String="",selected:StyleSample?=null,create:Boolean=false){
            manageAssistantStyles(page,library.root,name,settings,state.styles.keys,selected?.id,create)
        }
        fun tags(name:String){
            val store=AssistantStyles(library.root)
            tagLibrary(page,store.load(),state.styles.keys,name,store::save)
        }
        fun edit(name:String){
            val json=state.syncedStyles[name]?.analysis
            if(json!=null)editStructuredStyle(page,data,name,json) else addStyle(page,data,name)
        }
    fun change(keys:Set<String>, target:String="") {
        val store=AssistantStyles(library.root)
        val old=store.load()
        val next=old.copy(definitions=old.definitions.mapNotNull{if(it.profile !in keys)it else if(target.isBlank())null else it.copy(profile=target)},samples=old.samples.map { if(it.profile in keys) it.copy(profile=target) else it })
        if(next!=old)store.save(next)
        try {
            data.update { state ->
                val styles=state.styles-keys
                state.copy(styles=if(target.isBlank())styles else styles+(target to state.styles.getValue(keys.single())),
                    styleCreated=if(target.isBlank())state.styleCreated else state.styleCreated+(target to (state.styleCreated[keys.single()] ?: 0L)),
                    syncedStyles=if(target.isBlank())state.syncedStyles-keys else (state.syncedStyles-keys)+state.syncedStyles[keys.single()]?.let{mapOf(target to it.copy(name=target))}.orEmpty(),
                    books=state.books.mapValues { (_,meta)->if(meta.style in keys)meta.copy(style=target) else meta })
            }
        } catch(e:Exception) {
            if(next!=old)store.save(old)
            throw e
        }
    }
        if(tab==1){
            column.row(heading("我的文风样本",flow().apply{
                add(button("管理样本",Mark.LIST){manage()})
            }),36)
            column.row(writingEntry("导入文风样本","选择文件或粘贴文本，保存喜欢的文字",Mark.ADD){perform{manage(create=true)}},74)
            if(samples.samples.isEmpty())column.row(empty("还没有文风样本","收集喜欢的文字，积累创作的语感。",Mark.DOCUMENT),195)
            column.tiles(samples.samples.map{sample->
                card(sample.title,sample.profile.ifBlank{"未绑定"}+"  ·  ${sample.text.length} 字符",Mark.DOCUMENT,
                    sample.text,"已标记 ${sample.annotations.size} / ${sample.fragments().size} 个片段",flow(2).apply{
                        add(button("片段与标签"){manage(sample.profile,sample)})
                    }){manage(sample.profile,sample)}
            },178)
            return
        }
        if(tab==2){
            column.row(heading("标签库",flow().apply{add(label("按档案查看专属标签与样本标记",13))}),32)
            column.row(writingEntry("全局标签库","所有档案共用的写作特征标签    ·    ${samples.tags.size} 个标签",Mark.BOOKMARK){perform{tags("")}},74)
            if(state.styles.isEmpty())column.row(empty("还没有档案标签","创建文风档案后，可以为每个档案单独管理标签。",Mark.BOOKMARK),198)
            column.tiles(state.styles.keys.map{name->
                val rows=samples.samples.filter{it.profile==name}
                val labels=samples.labels(name)-samples.tags.toSet()
                writingCard(12).apply{
                    add(writingRow(name,"查看专属标签与样式",Mark.BRUSH,JLabel(Mark.CHEVRON.icon(18,palette.muted))),BorderLayout.NORTH)
                    add(JPanel(GridLayout(1,3,8,0)).apply{
                        isOpaque=false
                        listOf("专属标签" to labels.size,"文风样本" to rows.size,"已标记片段" to rows.sumOf{it.annotations.size}).forEach{(text,n)->
                            add(panel(2).apply{add(label(n.toString(),18,palette.ink,true));add(label(text,12),BorderLayout.SOUTH)})
                        }
                    })
                    writingClick{perform{tags(name)}}
                }
            },142)
            return
        }

        val names=state.styles.keys.toList()
        val sorted=when(order){
            0->names.sortedBy{state.styleCreated[it] ?: 0L}
            1->names.reversed().sortedByDescending{state.styleCreated[it] ?: 0L}
            2->names.sorted()
            3->names.sortedDescending()
            else->names.sortedByDescending{state.styleUpdated[it] ?: 0L}
        }
        column.row(heading(if(selecting)"已选择 ${picked.size} 个档案" else "${names.size} 个档案",flow(4).apply{
            if(!selecting){
                add(JComboBox(arrayOf("创建时间升序","最近创建","名称升序","名称降序","最近修改")).apply{
                    selectedIndex=order
                    addActionListener{order=selectedIndex;render()}
                })
                if(names.isNotEmpty())add(button("多选",Mark.SELECT){selecting=true})
            }else{
                add(button("取消"){selecting=false;picked.clear()})
                add(button("删除",Mark.TRASH,Tone.DANGER){
                    if(picked.isNotEmpty() && confirmDeletion(page,"文风档案",picked.joinToString("、"),"解除书籍与样本绑定。样本保留。")){
                        change(picked.toSet());picked.clear();selecting=false
                    }
                })
            }
        }),38)
        val jobs=taskList()
        if(!selecting){
            column.row(writingEntry("新建文风档案","导入文本样本，分析并保存专属风格",Mark.ADD){perform{studio(true)}},74)
            tasks(column,jobs.filter{it.second.published !in names || it.second.phase!="已完成"})
        }
        if(names.isEmpty() && jobs.isEmpty())column.row(empty("还没有文风档案","点击上方「新建文风档案」，从文字中提炼专属文风。",Mark.BRUSH),214)
        column.tiles(sorted.map{name->
            val style=state.styles.getValue(name)
            val raw=state.syncedStyles[name]?.analysis
            val analysis=raw?.let{runCatching{validatedStyle(it).analysis}.getOrNull()}
            val items=samples.samples.filter{it.profile==name}
            val books=state.books.values.count{it.style==name}
            val source=if(raw==null)"手动填写" else if(analysis==null)"分析数据无法识别" else "文风分析"
            val job=jobs.find{it.second.published==name}
            fun detail(){
                val body=writingPage()
                val content=writingCard(14,20)
                val area=writingText("")
                val top=panel(12)
                val sections=listOf("文风要求","文风分析","证据与可信度","原始数据")
                fun display(i:Int){
                    area.text=when(i){
                        0->style
                        1->analysis?.sections()?.dropLast(1)?.joinToString("\n\n"){it.name+"\n"+it.body} ?: "此档案暂无结构化分析"
                        2->analysis?.sections()?.last()?.body ?: "此档案暂无证据"
                        else->raw ?: "此档案暂无原始数据"
                    }
                    area.caretPosition=0
                }
                top.add(writingBar(name,flow(4).apply{
                    if(job!=null)add(shelfButton("分析任务",Mark.MAGIC,Tone.QUIET){shelfAction(body){studio(file=job.first)}})
                    add(shelfButton("编辑",Mark.PEN,Tone.ACTIVE){
                        shelfAction(body){edit(name);SwingUtilities.getWindowAncestor(body)?.dispose()}
                    })
                }),BorderLayout.NORTH)
                top.add(writingSegments(sections,0,::display))
                body.add(top,BorderLayout.NORTH)
                content.add(writingRow("专属文风档案","创建于 ${date(state.styleCreated[name])}    ·    更新于 ${date(state.styleUpdated[name])}",Mark.BRUSH),BorderLayout.NORTH)
                content.add(writingScroll(area))
                content.add(flow(6).apply{
                    add(shelfButton("专属标签库",Mark.BOOKMARK,Tone.ACTIVE){shelfAction(body){tags(name)}})
                    add(shelfButton("文风样本",Mark.DOCUMENT){shelfAction(body){manage(name)}})
                },BorderLayout.SOUTH)
                display(0)
                body.add(content)
                writingWindow(page,"文风档案",body,850,610)
            }
            card(name,"$source   ·   $books 本书   ·   ${items.size} 条样本",
                if(name in picked)Mark.CHECK else Mark.BRUSH,analysis?.overview ?: style,
                "更新于 ${date(state.styleUpdated[name])}",flow(2).apply{
                    if(!selecting){
                        add(button("查看标签库"){tags(name)})
                        add(writingMenu(listOf(
                            button("编辑"){edit(name)},
                            button("改名"){
                                val target=JOptionPane.showInputDialog(page,"新名称",name)?.trim() ?: return@button
                                require(target.isNotBlank() && target.length<=100 && target !in names){"名称为空、过长或已存在"}
                                change(setOf(name),target)
                            },
                            button("删除档案"){
                                if(confirmDeletion(page,"文风档案",name,"同时解除书籍和样本绑定，样本保留。"))change(setOf(name))
                            }
                        )))
                    }
                }){
                    if(selecting){if(!picked.add(name))picked.remove(name)}else detail()
                }.apply{if(name in picked)outline=palette.accent}
        },184)
    }
    render={
        page.removeAll()
        val top=panel(10)
        val content=WritingColumn()
        val actions=flow(6,FlowLayout.RIGHT)
        if(persona){
            val ai=requireNotNull(settings)
            actions.add(button("全局设置",Mark.SETTINGS){writingOptions(page,ai)})
            actions.add(button("新建档案",Mark.ADD,Tone.ACTIVE){studio(true)})
            actions.add(writingMenu(listOf(
                button("快速分析片段"){analyzePersona(page,ai)},
                button("手动新建"){editPersonaText(page,ai,null)},
                button("分析任务与备份"){studio()}
            )))
            personas(content,ai)
        }else{
            val source=requireNotNull(library)
            val samples=AssistantStyles(source.root).load()
            actions.add(button("分析任务",Mark.STATS){studio()})
            actions.add(button("手动新建",Mark.PEN){addStyle(page,source.shelfData)})
            top.add(writingSegments(listOf("档案   ${source.shelfData.state.styles.size}","样本   ${samples.samples.size}","标签"),tab){
                tab=it;selecting=false;picked.clear();render()
            })
            styles(content,source,samples)
        }
        top.add(writingBar(if(persona)"创作人格" else "文风管理",actions),BorderLayout.NORTH)
        page.add(top,BorderLayout.NORTH)
        page.add(writingScroll(content,palette.page))
        page.revalidate()
        page.repaint()
    }
    render()
    return page
}

private fun writingAreaCopy(text:String){
    Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text),null)
}
