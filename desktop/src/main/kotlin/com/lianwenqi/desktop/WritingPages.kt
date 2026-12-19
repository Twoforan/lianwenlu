package com.lianwenqi.desktop

import java.awt.BorderLayout
import java.awt.CardLayout
import java.awt.Dimension
import javax.swing.*

/** Keep the four portrait sections visible while reading supporting material. */
internal class WritingPages(private val persona:Boolean):JPanel(BorderLayout(0,12)) {
    private val names=mutableListOf<String>()
    private val stack=JPanel(CardLayout()).apply{isOpaque=false}
    private val header=EditorUi.panel(6)
    private var primary=0
    private var navigation: JPanel?=null
    val tabCount get()=names.size
    val selectedComponent get()=stack.getComponent(selectedIndex)
    var selectedIndex=0
        set(value){
            field=value
            (stack.layout as CardLayout).show(stack,names[value])
            if(value<mainCount)primary=value
            else if(persona)primary=if(value<=5)1 else 0
            refresh()
        }
    private val mainCount get()=if(persona)4 else names.size
    init {
        isOpaque=false
        add(header,BorderLayout.NORTH)
        add(stack)
    }
    fun addTab(title:String,content:JComponent){
        names+=title
        stack.add(content,title)
    }
    fun refresh(){
        val actions=EditorUi.panel(6)
        val labels=names.take(mainCount).map{if(it=="AI 原始报告")"原始报告" else it}
        navigation=writingSegments(labels,primary){selectedIndex=it}
        header.removeAll()
        header.add(navigation)
        if(persona){
            val options=when(primary){
                0 -> listOf(0,6,7)
                else -> listOf(primary,4,5)
            }
            val links=flow(5)
            options.forEach{i->
                val text=when(i){
                    0 -> "作品进度"
                    6 -> "最终人格与候选稿"
                    7 -> "历史版本"
                    else -> if(i==primary)"观点列表" else names[i]
                }
                links.add(shelfButton(text,tone=if(i==selectedIndex)Tone.ACTIVE else Tone.QUIET,height=32){selectedIndex=i})
            }
            actions.add(links)
            header.add(actions,BorderLayout.SOUTH)
        }
        header.revalidate()
        header.repaint()
    }
}
