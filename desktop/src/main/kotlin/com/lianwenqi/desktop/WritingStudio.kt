package com.lianwenqi.desktop

import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.GridLayout
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import javax.swing.*
import javax.swing.filechooser.FileNameExtensionFilter
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private fun confirmWriting(parent:Component,title:String,content:Any)=
    JOptionPane.showConfirmDialog(parent,content,title,JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE)==0

private fun reading(textValue:String)=JTextArea(textValue,14,44).apply {
    font=EditorUi.font(15)
    foreground=palette.ink
    background=palette.card
    selectionColor=palette.soft
    selectedTextColor=palette.ink
    isEditable=false
    lineWrap=true
    wrapStyleWord=true
    caretPosition=0
    margin=java.awt.Insets(12,12,12,12)
}
private fun column(vararg rows:Component)=JPanel(GridLayout(0,1,0,5)).apply { rows.forEach { add(it) } }
internal class ModelChoice(ai:AiSettings,id:String):JComboBox<String>() {
    private val ids=listOf("")+ai.catalog.profiles.map{it.id}
    init {
        addItem("默认模型")
        ai.catalog.profiles.forEach { addItem(it.bindingName) }
        selectedIndex=ids.indexOf(id)
    }
    fun id():String {
        require(selectedIndex>=0){"原模型已不可用，请重新选择"}
        return ids[selectedIndex]
    }
}
internal fun writingOptions(parent:Component,ai:AiSettings){
    val old=ai.root.writingPrefs()
    val enabled=JCheckBox("启用创作人格",old.enabled)
    val scopes=writingScopes.map { JCheckBox(it,it in old.scopes) }
    val first=ModelChoice(ai,old.first)
    val second=ModelChoice(ai,old.second)
    val length=JTextField(old.length)
    val body=column(enabled,flow().apply{ scopes.forEach{add(it)} },
        JLabel("全局与档案同时勾选才生效。自动化对应 Agent 聊天。"),
        JLabel("新任务 · 场景模型"),first,JLabel("综合模型"),second,
        JLabel("最终人格目标汉字数，留空由模型决定"),length)
    if(confirmWriting(parent,"创作人格全局设置",body)){
        val n=length.text.trim()
        require(n.isBlank() || n=="1500～3000" || (n.toIntOrNull() ?: 0)>0){"请输入正整数或留空"}
        val prefs=WritingPrefs(enabled.isSelected,scopes.filter{it.isSelected}.map{it.text}.toSet(),first.id(),second.id(),n)
        atomicWrite(ai.root.resolve("writing-settings.json"),Json.encodeToString(prefs).toByteArray())
    }
}
internal fun bindWriting(parent:Component,ai:AiSettings,item:AiTemplate){
    require(item.type==TemplateType.PERSONA){"请选择人格档案"}
    val catalog=ai.catalog
    val boxes=catalog.profiles.associateWith { model ->
        val old=catalog.templates.find{it.id==model.personaId}
        JCheckBox(model.bindingName+"    ·    "+(old?.title ?: "未绑定"),old==item)
    }
    require(boxes.isNotEmpty()){"请先添加模型"}
    val list=JScrollPane(column(*boxes.values.toTypedArray())).apply{preferredSize=Dimension(480,260)}
    if(!confirmWriting(parent,"绑定至「${item.title}」 · 勾选将替换原绑定",list)) return
    val updated=catalog.profiles.map {
        when {
            boxes.getValue(it).isSelected -> it.copy(personaId=item.id)
            it.personaId==item.id -> it.copy(personaId="")
            else -> it
        }
    }
    val changes=updated.filter { it !in catalog.profiles }
    if(changes.isNotEmpty() && confirmWriting(parent,"确认更改以下模型",changes.joinToString("\n"){it.bindingName+" → "+if(it.personaId=="")"未绑定" else item.title}))
        ai.update(catalog.copy(profiles=updated))
}

private val runningProjects=mutableMapOf<Path,WritingProject>()
internal fun hasActiveWritingProject() = runningProjects.values.any { it.busy }
private fun saveNewProject(folder:Path,state:AnalysisState,parts:List<Passage>):Path{
    require(!Files.isSymbolicLink(folder))
    Files.createDirectories(folder)
    val file=folder.resolve("${UUID.randomUUID()}.json")
    val source=file.resolveSibling(file.fileName.toString()+".source")
    atomicWrite(source,Json.encodeToString(parts).toByteArray())
    try {
        WritingProject(file,state,parts).save(state)
    } catch(e:Exception) {
        Files.deleteIfExists(source)
        throw e
    }
    return file
}

internal fun createWritingProject(parent:JComponent,ai:AiSettings,persona:Boolean):Path? {
    val folder=ai.root.resolve(if(persona)"persona-work" else "style-work")
    var created:Path?=null
    writingImport(parent,persona,if(persona)ai.root.writingPrefs() else WritingPrefs()){state,parts->
        created=saveNewProject(folder,state,parts)
    }
    return created
}

internal fun writingStudio(parent:Component,ai:AiSettings,data:ShelfData?,initial:Path?=null){
    val persona=data==null
    val folder=ai.root.resolve(if(persona)"persona-work" else "style-work")
    require(!Files.isSymbolicLink(folder))
    Files.createDirectories(folder)
    fun source(file:Path)=file.resolveSibling(file.fileName.toString()+".source")
    val view=writingPage()
    val files=Files.newDirectoryStream(folder,"*.json").use { it.filter{p->!Files.isSymbolicLink(p)}.sortedByDescending{p->p.toFile().lastModified()}.toMutableList() }
    val picker=JComboBox<String>()
    fun reload(){
        picker.removeAllItems()
        files.forEach { file ->
            picker.addItem(runCatching{
                val state=runningProjects[file]?.state ?: Json.decodeFromString<AnalysisState>(Files.readString(file))
                "${state.title}  ·  ${state.mode} ${state.genre}"
            }.getOrDefault("读取失败 · ${file.fileName}"))
        }
    }
    reload()
    var current:WritingProject?=null
    val body=EditorUi.panel(12)
    view.add(body)
    fun button(title:String,action:()->Unit)=shelfButton(title,tone=when(title){
        "新建任务" -> Tone.ACTIVE
        "删除任务" -> Tone.DANGER
        else -> Tone.NORMAL
    },height=32){shelfAction(view,action)}
    var refresh:()->Unit={}
    fun open(){
        body.removeAll()
        current=null
        refresh={}
        val file=files.getOrNull(picker.selectedIndex)
        if(file==null){
            body.add(writingCard().apply{
                layout=java.awt.GridBagLayout()
                add(EditorUi.panel(12).apply{
                    add(writingTile(if(persona)Mark.BOOK else Mark.BRUSH,58),BorderLayout.NORTH)
                    add(EditorUi.label("新建任务或从右上角菜单导入任务备份。",15,palette.ink))
                    add(EditorUi.label("原文与分析进度保存在本机。",13).apply{horizontalAlignment=SwingConstants.CENTER},BorderLayout.SOUTH)
                })
            })
        } else {
            require(!Files.isSymbolicLink(source(file)))
            val p=runningProjects[file]?.takeIf{it.busy} ?: WritingProject(file,Json.decodeFromString(Files.readString(file)),
                Json.decodeFromString(Files.readString(source(file))))
            if(!p.busy)runningProjects.remove(file)
            current=p
            refresh=projectView(body,ai,data,p)
            refresh()
        }
        body.revalidate()
        body.repaint()
    }
    fun selectNewProject(file:Path){
        files.add(0,file)
        reload()
        picker.selectedIndex=0
    }
    picker.preferredSize=Dimension(300,32)
    if(initial!=null && initial in files)picker.selectedIndex=files.indexOf(initial)
    picker.addActionListener { shelfAction(view){open()} }
    val commands=mutableListOf<JButton>().apply{
        add(button("导出"){
            val p=requireNotNull(current){"请选择任务"}
            if(!confirmWriting(view,"导出任务","备份包含本地原文、处理进度、修订和历史稿，文件未加密。"))return@button
            val chooser=JFileChooser().apply{selectedFile=java.io.File("${p.state.mode}-${System.currentTimeMillis()}.lwlwork")}
            if(chooser.showSaveDialog(view)!=JFileChooser.APPROVE_OPTION)return@button
            val target=chooser.selectedFile.toPath()
            require(Files.notExists(target,java.nio.file.LinkOption.NOFOLLOW_LINKS)){"请选择新的文件名"}
            Files.writeString(target,Json.encodeToString(WritingArchive(p.state,p.parts)),java.nio.file.StandardOpenOption.CREATE_NEW)
        })
        add(button("导入"){
            val chooser=JFileChooser().apply{fileFilter=FileNameExtensionFilter("本地任务备份","lwlwork")}
            if(chooser.showOpenDialog(view)!=JFileChooser.APPROVE_OPTION)return@button
            require(chooser.selectedFile.length() in 1..268435456L){"请选择 256 MB 以内的任务备份"}
            val archive=Json.decodeFromString<WritingArchive>(chooser.selectedFile.readText())
            selectNewProject(saveNewProject(folder,archive.restored(persona),archive.passages))
        })
        add(button("删除任务"){
            val p=current ?: return@button
            check(!p.busy){"请先暂停任务"}
            if(confirmWriting(view,"删除任务","删除原文、进度和历史版本？已保存的档案将保留。")){
                Files.deleteIfExists(source(p.file))
                Files.deleteIfExists(p.file)
                files.remove(p.file)
                runningProjects.remove(p.file)
                reload()
                open()
            }
        })
        if(persona)add(button("全局设置"){writingOptions(view,ai)})
    }
    view.add(writingBar(if(persona)"创作人格档案" else "文风分析与蒸馏",flow(6).apply{
        add(picker)
        add(button("新建任务"){createWritingProject(view,ai,persona)?.let(::selectNewProject)})
        add(writingMenu(commands))
    }),BorderLayout.NORTH)
    open()
    val timer=Timer(600){runningProjects.entries.removeIf{!it.value.busy};refresh()}
    timer.start()
    try { writingWindow(parent,if(persona)"作品分析与画像" else "文风分析与蒸馏",view,1100,760) }
    finally {timer.stop()}
}

internal fun projectView(view:JPanel,ai:AiSettings,data:ShelfData?,p:WritingProject):()->Unit {
    val persona=data==null
    val first=ModelChoice(ai,p.state.first)
    val second=ModelChoice(ai,p.state.second)
    val tabs=WritingPages(persona)
    val status=JLabel().apply{putClientProperty("html.disable",true)}
    val progress=JProgressBar(0,p.parts.size).apply{
        foreground=palette.accent
        background=palette.soft
        preferredSize=Dimension(140,6)
    }
    val totals=JLabel().apply{foreground=palette.muted}
    val batch=writingList()
    val input=reading("")
    val result=reading("")
    val chapterSummary=reading("")
    val localOriginal=reading("")
    val report=reading("")
    val raw=reading("")
    val finalText=reading("")
    val candidate=reading("")
    val history=writingList()
    val old=reading("")
    val opinionLists=mutableListOf<Pair<JList<String>,(Opinion)->Boolean>>()
    fun action(title:String,allowBusy:Boolean=false,fn:(AnalysisState)->Unit)=shelfButton(title,
        tone=when(title){
            "开始 / 继续" -> Tone.PRIMARY
            "保存 / 更新档案","采用右侧候选稿","编辑" -> Tone.ACTIVE
            "取消任务" -> Tone.DANGER
            else -> Tone.NORMAL
        },height=32){
        shelfAction(view){
            check(allowBusy || !p.busy){"请先暂停分析"}
            fn(p.state)
        }
    }
    fun showText(area:JTextArea,value:String){area.text=value;area.caretPosition=0}
    fun edit(title:String,value:String,save:(String)->Unit){
        val field=reading(value).apply{isEditable=true}
        if(confirmWriting(view,title,JScrollPane(field))) save(field.text.trim())
    }
    fun split(left:JComponent,right:JComponent,width:Int)=JSplitPane(JSplitPane.HORIZONTAL_SPLIT,writingScroll(left),writingScroll(right)).apply{
        border=null
        dividerSize=10
        dividerLocation=width
        resizeWeight=0.3
    }
    fun panel(center:Component,buttons:JPanel)=writingCard(10,12).apply{
        add(center);add(buttons,BorderLayout.SOUTH)
    }
    fun launch(s:AnalysisState,op:String){
        require(s.candidate.isBlank()){"请先处理候选稿"}
        val a=first.id()
        val b=if(persona)second.id() else a
        fun model(id:String)=resolveAssistantModel(ai.root,"",ai.config,id).also{
            require(it.model.isNotBlank()){"请选择模型"}
            checkCredential(it.base,it.key)
        }
        val m=model(if(op=="画像" || op=="提炼")b else a)
        val n=if(a==b || op=="画像" || op=="提炼")m else model(b)
        val length=ai.root.writingPrefs().length
        val scope=when(op){
            "提炼" -> "仅发送已采纳观点"
            "画像" -> "使用已提取素材重新分析，当前画像将归档"
            "补做" -> if(persona)"补做跳过的场景并更新综合分析" else "累计蒸馏将从首个跳过批次起重新处理其后的全部批次"
            "重做" -> "重新发送全部输入并替换处理进度，当前报告将归档"
            else -> if(persona)"发送待处理场景。自动省略敏感段落可能有遗漏，请先核对外发预览。" else "发送待处理的样本，并整理分析结果"
        }
        if(!confirmWriting(view,"$op · 确认模型请求","$scope\n模型：${m.model} / ${n.model}。可能产生多次费用。\n关闭窗口后继续，退出应用后可手动恢复。"))return
        val next=when(op){
            "重做" -> s.archive().copy(results=emptyMap(),skipped=emptySet(),points=emptyList(),chapters=emptyMap(),rawReport="",dirty=persona)
            "补做" -> s.copy(skipped=emptySet(),results=if(persona)s.results else s.results.filterKeys{it<(s.skipped.minOrNull() ?: Int.MAX_VALUE)})
            else -> s
        }
        p.save(next.copy(first=a,second=b))
        runningProjects[p.file]=p
        p.runAnalysis(op,length){final,prompt,job-> askWriting(if(final)n else m,prompt,job,style=!persona)}
    }
    fun publish(s:AnalysisState,copy:Boolean,partial:Boolean=false){
        val value=when{
            partial -> s.results.maxByOrNull{it.key}?.value.orEmpty()
            persona -> s.text
            else -> s.report(true)
        }
        require(value.isNotBlank()){"暂无可保存的内容"}
        val target=if(copy)"" else s.published
        val existing=ai.catalog.templates.find{it.id==target && it.type==TemplateType.PERSONA}
        if(persona && s.dirty)require(confirmWriting(view,"人格待更新","当前稿可能仍含已停用的观点，确定继续保存？")){"已取消保存"}
        val name=if(target.isBlank()) JOptionPane.showInputDialog(view,"档案名称",s.title)?.trim() ?: return
            else if(persona)requireNotNull(existing){"原档案已删除，请另存"}.title else target
        require(name.isNotBlank())
        if(target.isNotBlank() && !confirmWriting(view,"确认更新","更新「$name」并保留绑定？"))return
        val key=if(data!=null){
            require(data.state.styles[name]==if(target.isBlank())null else s.previous){"已存在同名档案或档案已变化，请另存"}
            val style=if(partial)styleForShelf(name,value,validatedStyle(value).analysis.sections())
                else styleForShelf(name,s.rawReport,s.points)
            data.update{it.copy(styles=it.styles+(name to style.text),syncedStyles=it.syncedStyles+(name to style))}
            name
        } else {
            require(existing==null || existing.content==s.previous){"原稿已修改，请另存"}
            val item=existing?.copy(content=value) ?: AiTemplate(TemplateType.PERSONA,name,value)
            ai.update(ai.catalog.copy(templates=ai.catalog.templates.filterNot{it.id==item.id}+item))
            item.id
        }
        p.markPublished(key,data?.state?.styles?.get(key) ?: value)
        JOptionPane.showMessageDialog(view,"已保存「$name」")
    }
    val side=writingCard(12,14).apply{
        preferredSize=Dimension(216,380)
        add(writingRow(if(persona)"作品分析" else "文风提炼",p.state.mode+"  ·  "+p.state.genre.ifBlank{"分析任务"},if(persona)Mark.BOOK else Mark.BRUSH),BorderLayout.NORTH)
    }
    val rail=WritingColumn()
    side.add(writingScroll(rail))
    view.add(side,BorderLayout.WEST)
    rail.row(totals,22)
    rail.row(progress,6)
    rail.row(status,22)
    rail.row(EditorUi.label("分析模型",15,palette.ink,true),22)
    if(persona)rail.row(EditorUi.label("场景素材",13),18)
    rail.row(first,34)
    if(persona){
        rail.row(EditorUi.label("综合分析",13),18)
        rail.row(second,34)
    }
    view.add(tabs)
    val controls=mutableListOf<JButton>().apply{
        add(action("开始 / 继续"){s->
            if(s.points.isNotEmpty() && s.results.size+s.skipped.size>=p.parts.size){tabs.selectedIndex=if(persona && s.text.isNotBlank())6 else 1;return@action}
            launch(s,"分析")
        })
        add(action("暂停",true){p.stop()})
        add(action("取消任务",true){
            if(p.busy && confirmWriting(view,"取消任务","停止本次分析并保留已完成的批次？"))p.stop(true)
        })
        add(action("补做遗漏"){require(it.skipped.isNotEmpty()){"没有跳过的批次"};launch(it,"补做")})
        add(action("从头分析"){launch(it,"重做")})
        if(persona){
            add(action("重建画像"){launch(it,"画像")})
            add(action("仅提炼人格"){launch(it,"提炼")})
        } else add(action("保存累计文风",true){s->
            val choice=JOptionPane.showOptionDialog(view,"已成功 ${s.results.size} 批，跳过 ${s.skipped.size} 批。仅保存已完成批次。","保存阶段结果",JOptionPane.DEFAULT_OPTION,JOptionPane.PLAIN_MESSAGE,null,arrayOf("保存或更新","另存为新档案","取消"),null)
            if(choice in 0..1) publish(s,choice==1,true)
        })
        add(action("保存 / 更新档案"){publish(it,false)})
        add(action("另存为新档案"){publish(it,true)})
    }
    val main=controls.first()
    val pause=controls[1]
    val publishButton=controls[controls.lastIndex-1]
    rail.row(main,40)
    rail.row(pause,38)
    if(persona)rail.row(controls.first{it.text=="仅提炼人格"},36)
    else rail.row(controls.first{it.text=="保存累计文风"},36)
    val more=writingMenu(controls.filterNot{it in listOf(main,pause,publishButton) || it.text in listOf("仅提炼人格","保存累计文风")})
    side.add(EditorUi.panel(3).apply{
        add(publishButton);add(more,BorderLayout.EAST)
    },BorderLayout.SOUTH)
    val detailStatus=writingText("",13)
    rail.row(writingScroll(detailStatus),62)
    fun displayPart(){
        val i=batch.selectedIndex
        if(i<0)return
        val outgoing=p.input(i)
        showText(input,outgoing)
        val rawInput=p.state.summaries[i] ?: if(p.state.summaryOnly)"" else p.parts[i].text
        input.toolTipText=if(persona)"本机已省略 ${(rawInput.lines().size-outgoing.lines().size).coerceAtLeast(0)} 段" else null
        val material=p.state.results[i].orEmpty()
        showText(result,if(persona || material.isBlank())material else runCatching{
            validatedStyle(material).analysis.sections().joinToString("\n\n"){it.name+"\n"+it.body}
        }.getOrDefault(material))
        showText(localOriginal,p.parts[i].text)
        val index=p.chapterGroups.indexOfFirst{i in it}
        showText(chapterSummary,p.state.chapters[index].orEmpty())
    }
    batch.addListSelectionListener{displayPart()}
    val preview=JTabbedPane().apply{
        tabLayoutPolicy=JTabbedPane.SCROLL_TAB_LAYOUT
        font=EditorUi.font(13,true)
        addTab(if(persona)"外发预览" else "实际发送的作品内容",writingScroll(input))
        addTab(if(persona)"场景素材" else "累计结果",writingScroll(result))
        if(persona)addTab("章节汇总",writingScroll(chapterSummary))
        addTab("本地原文",writingScroll(localOriginal))
    }
    tabs.addTab("总览",panel(JSplitPane(JSplitPane.HORIZONTAL_SPLIT,writingScroll(batch),preview).apply{dividerLocation=225;border=null;dividerSize=8},flow().apply{
        if(persona)add(JCheckBox("仅发手填概要",p.state.summaryOnly).apply{
            addActionListener{
                shelfAction(view){
                    check(!p.busy && p.state.results.isEmpty()){"分析开始后不能切换模式"}
                    p.save(p.state.copy(summaryOnly=isSelected))
                }
                isSelected=p.state.summaryOnly
                displayPart()
            }
        })
        add(action("修改外发内容"){s->
            val i=batch.selectedIndex
            require(i>=0 && i !in s.results){"请选择未处理的批次"}
            edit("仅发送编辑后的内容，原文保留在本机",p.input(i)){v->p.save(s.copy(summaries=s.summaries+(i to v)))}
        })
        add(action("恢复原文"){s->
            val i=batch.selectedIndex
            require(i !in s.results)
            p.save(s.copy(summaries=s.summaries-i))
        })
        add(action("跳过本批"){s->
            val i=batch.selectedIndex
            require(i>=0 && i !in s.results){"请选择未处理的批次"}
            if(confirmWriting(view,"确认跳过",p.parts[i].label))p.save(s.copy(skipped=s.skipped+i))
        })
    }))
    fun opinions(title:String,filter:(Opinion)->Boolean){
        val list=writingList()
        opinionLists+=list to filter
        val detail=reading("")
        fun selected(s:AnalysisState)=s.points.filter(filter).getOrNull(list.selectedIndex)
        list.addListSelectionListener{showText(detail,selected(p.state)?.body.orEmpty())}
        fun change(label:String,fn:(Opinion)->Opinion)=action(label){s->
            val item=requireNotNull(selected(s)){"请先选择条目"}
            require(persona || item.name!=styleFields.last()){"证据与可信度保留分析原稿"}
            val replacement=fn(item)
            if(item!=replacement)p.save(s.archive().copy(points=s.points.map{if(it===item)replacement else it},dirty=persona))
        }
        tabs.addTab(title,panel(split(list,detail,252),flow().apply{
            add(change("编辑"){item->var value=item;edit(item.name,item.body){require(it.isNotBlank());value=item.copy(body=it)};value})
            if(persona)add(change("采纳 / 停用"){it.copy(active=!it.active)})
            if(persona)add(change("移除 / 撤销"){it.copy(removed=!it.removed)})
            add(change("恢复原稿"){it.copy(body=it.original,removed=false,active=!it.original.startsWith("依据不足"))})
            if(persona)add(action("补写"){s->
                val name=JOptionPane.showInputDialog(view,"观点标题")?.trim() ?: return@action
                require(name.isNotBlank())
                edit("补写观点",""){v->require(v.isNotBlank());p.save(s.archive().copy(points=s.points+Opinion(if(title=="六价值")"价值补充 · $name" else if(title=="深层心理")"深层心理 · $name" else name,v),dirty=persona))}
            })
        }))
    }
    opinions(if(persona)"画像" else "文风特征"){!persona || (!it.name.startsWith("深层心理") && !it.name.startsWith("价值补充 · ") && it.name !in portraitFields.drop(2))}
    if(persona){
        opinions("深层心理"){it.name.startsWith("深层心理")}
        opinions("六价值"){it.name.startsWith("价值补充 · ") || it.name in portraitFields.drop(2)}
    }
    tabs.addTab("完整报告",panel(writingScroll(report),flow().apply{
        add(action("复制全文",true){report.selectAll();report.copy()})
        if(persona)add(action("编辑报告"){s->
            require(s.points.isNotEmpty()){"暂无报告"}
            edit("保留每项 ## 标题，按原顺序编辑正文",s.report()){v->
                val fields=s.points.filterNot{it.removed}.map{it.name}
                require(fields.distinct().size==fields.size){"存在同名观点，请逐项编辑"}
                val parsed=parseReport(v,fields).associateBy{it.name}
                val changed=s.points.map{if(it.removed)it else it.copy(body=parsed.getValue(it.name).body)}
                p.save(s.archive().copy(points=changed,dirty=persona))
            }
        })
    }))
    tabs.addTab("AI 原始报告",writingCard().apply{add(writingScroll(raw))})
    if(persona)tabs.addTab("最终人格与候选稿",panel(split(finalText,candidate,420),flow().apply{
        add(action("编辑当前稿"){s->edit("编辑当前人格",s.text){require(it.isNotBlank());p.save(s.archive().copy(text=it,dirty=false))}})
        add(action("恢复 AI 原稿"){s->require(s.original.isNotEmpty());p.save(s.archive().copy(text=s.original))})
        add(action("采用右侧候选稿"){s->require(s.candidate.isNotBlank()){"没有待确认的候选稿"};if(confirmWriting(view,"采用新版","保留当前版本到历史，并采用候选稿？"))p.save(s.archive().copy(text=s.candidate,original=s.candidate,candidate="",dirty=false,phase="已完成"))})
        add(action("保留左侧稿"){s->require(s.candidate.isNotBlank()){"没有待确认的候选稿"};if(confirmWriting(view,"保留当前稿","确定放弃新版候选稿？"))p.save(s.copy(candidate="",phase="已保留当前稿"))})
    }))
    history.addListSelectionListener{
        val entry=p.state.history.getOrNull(history.selectedIndex)
        showText(old,entry?.let{it.text+"\n\n"+it.points.joinToString("\n\n"){o->o.name+"\n"+o.body}}.orEmpty())
    }
    tabs.addTab("历史",panel(split(history,old,215),flow().apply{
        add(action("恢复所选版本"){s->
            val h=requireNotNull(s.history.getOrNull(history.selectedIndex))
            if(confirmWriting(view,"恢复画像与正文","当前稿将先存入历史，未采用的候选稿将移除。"))p.save(s.restore(h))
        })
    }))
    tabs.refresh()
    var last:AnalysisState?=null
    return refresh@{
        val s=p.state
        status.text="${if(p.busy)"运行中" else "未运行"} · ${s.phase}    成功 ${s.results.size} / ${p.parts.size}    跳过 ${s.skipped.size}    ${if(s.dirty)"人格待更新" else ""}  ${p.error}"
        status.toolTipText=status.text
        detailStatus.text=p.error.ifBlank{if(s.dirty && s.candidate.isNotBlank())"候选稿已生成，请在总览中对比并确认。" else if(s.dirty)"观点已更新，请重新提炼人格。" else if(p.busy)"可返回其他页面，任务会在后台继续。" else "结果保存在本机，保存档案后可绑定使用。"}
        detailStatus.foreground=if(p.error.isBlank())palette.muted else palette.danger
        main.isEnabled=!p.busy
        main.text=when{p.busy->"分析中";s.points.isNotEmpty() && s.results.size+s.skipped.size==p.parts.size->"查看结果";s.results.isEmpty()->"开始分析";else->"继续分析"}
        first.isEnabled=!p.busy
        second.isEnabled=!p.busy
        pause.isEnabled=p.busy
        status.text=if(p.busy)s.phase else if(s.phase.startsWith("正在"))"已中断，可继续" else s.phase
        status.foreground=if(p.error.isBlank())palette.accent else palette.danger
        status.font=EditorUi.font(13,true)
        if(last===s)return@refresh
        last=s
        progress.value=s.results.size+s.skipped.size
        totals.text="${p.parts.sumOf{it.text.length}} 字符 · ${s.results.size}/${p.parts.size} "+if(persona)"场景" else "批"
        fun fill(list:JList<String>,values:List<String>){
            val index=list.selectedIndex.coerceAtLeast(0)
            list.setListData(values.toTypedArray())
            if(values.isNotEmpty())list.selectedIndex=index.coerceAtMost(values.lastIndex)
        }
        fill(batch,p.parts.mapIndexed{i,b->(if(i in s.results)"成功 " else if(i in s.skipped)"跳过 " else "待处理 ")+b.label})
        opinionLists.forEach{(list,filter)->fill(list,s.points.filter(filter).map{
            (if(it.removed)"已移除" else if(it.active)"已采纳" else "停用")+" · "+it.name+if(it.original!=it.body)" *" else ""
        })}
        fill(history,s.history.map{it.date})
        showText(report,s.report())
        showText(raw,s.rawReport)
        showText(finalText,s.text)
        showText(candidate,s.candidate)
    }
}
