package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import java.awt.*
import java.awt.event.ActionEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.*

internal fun writingWindow(parent:Component,title:String,body:JComponent,width:Int=1000,height:Int=680){
    val owner=dialogOwner(parent) as? Window
    val dialog=JDialog(owner,title,Dialog.ModalityType.APPLICATION_MODAL)
    val screen=GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    dialog.defaultCloseOperation=WindowConstants.DISPOSE_ON_CLOSE
    dialog.contentPane=body
    body.editorShortcut("ESCAPE"){dialog.dispose()}
    dialog.minimumSize=Dimension(minOf(width,screen.width,820),minOf(height,screen.height,550))
    dialog.setSize(minOf(width,screen.width-40),minOf(height,screen.height-28))
    dialog.setLocationRelativeTo(owner)
    dialog.isVisible=true
}

internal fun writingPage()=panel(14).apply{
    isOpaque=true
    background=palette.page
    border=pad(12,20,20,20)
}

internal fun writingCard(gap:Int=10,inset:Int=16)=SurfacePanel(gap).apply{
    border=pad(inset,inset,inset,inset)
}

internal fun writingTile(mark:Mark,size:Int=44)=object:JLabel(mark.icon(size/2,palette.accent),SwingConstants.CENTER){
    init{preferredSize=Dimension(size,size);minimumSize=preferredSize}
    override fun paintComponent(g:Graphics){
        g.drawSmooth{
            color=palette.soft
            fillRoundRect((width-size)/2,(height-size)/2,size,size,22,22)
        }
        super.paintComponent(g)
    }
}

internal fun writingBar(title:String,actions:JComponent,back:(()->Unit)?=null)=panel(8).apply{
    add(shelfButton("",Mark.BACK,Tone.QUIET,"返回",40,22){back?.invoke() ?: SwingUtilities.getWindowAncestor(this)?.dispose()},BorderLayout.WEST)
    add(label(title,19,palette.ink,true))
    add(actions,BorderLayout.EAST)
}

internal fun writingText(value:String,size:Int=15)=EditorUi.area("正文",0,size).apply {
    text=value
    caretPosition=0
    isEditable=false
    border=pad(4,3,4,3)
}

internal fun writingScroll(body:JComponent,background:Color=palette.card)=JScrollPane(body).apply {
    border=null
    viewport.background=background
    horizontalScrollBarPolicy=ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
    verticalScrollBar.unitIncrement=22
}

internal fun writingRow(title:String,description:String,mark:Mark,after:JComponent?=null)=panel(12).apply{
    add(writingTile(mark),BorderLayout.WEST)
    add(panel(3).apply{
        add(label(title,15,palette.ink,true),BorderLayout.NORTH)
        add(label(description,13,palette.muted))
    })
    after?.let{add(it,BorderLayout.EAST)}
}

internal fun JComponent.writingClick(action:()->Unit){
    cursor=Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
    isFocusable=true
    editorShortcut("ENTER"){if(isFocusOwner)action()}
    val listener=object:MouseAdapter(){
        override fun mouseClicked(e:MouseEvent){if(SwingUtilities.isLeftMouseButton(e) && e.clickCount==1)action()}
        override fun mouseEntered(e:MouseEvent){if(this@writingClick is SurfacePanel){outline=palette.accent;repaint()}}
        override fun mouseExited(e:MouseEvent){if(this@writingClick is SurfacePanel){outline=palette.edge;repaint()}}
    }
    fun register(c:Component){
        if(c is AbstractButton || c is JComboBox<*>)return
        c.addMouseListener(listener)
        if(c is Container)c.components.forEach(::register)
    }
    register(this)
}

internal fun writingEntry(title:String,description:String,mark:Mark,action:()->Unit)=writingCard(8,14).apply{
    add(writingRow(title,description,mark,JLabel(Mark.CHEVRON.icon(20,palette.accent))))
    writingClick(action)
}

internal fun writingSegments(names:List<String>,current:Int,onSelect:(Int)->Unit)=writingCard(0,5).apply{
    layout=GridLayout(1,names.size,4,0)
    val group=ButtonGroup()
    names.forEachIndexed{i,name->
        val item=object:JToggleButton(name){
            init {
                isContentAreaFilled=false
                isBorderPainted=false
                isFocusPainted=false
                isOpaque=false
                cursor=Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                preferredSize=Dimension(95,40)
                border=pad(0,2,0,2)
            }
            override fun paintComponent(g:Graphics){
                g.drawSmooth{
                    if(isSelected || model.isRollover || hasFocus()){
                        color=if(isSelected)palette.soft else palette.page
                        fillRoundRect(0,0,width,height,18,18)
                    }
                    font=EditorUi.font(14,isSelected)
                    color=if(isSelected)palette.accent else palette.muted
                    drawString(text,(width-fontMetrics.stringWidth(text))/2,(height-fontMetrics.height)/2+fontMetrics.ascent)
                }
            }
        }
        group.add(item)
        item.isSelected=i==current
        item.addActionListener{onSelect(i)}
        add(item)
    }
}

internal fun writingMenu(items:List<JButton>,title:String="更多操作"):JButton{
    lateinit var anchor:JButton
    anchor=shelfButton("",Mark.MORE,Tone.QUIET,title,36,20){
        val menu=JPopupMenu()
        items.forEach{b->menu.add(JMenuItem(b.text,b.icon).apply{
            isEnabled=b.isEnabled
            addActionListener{b.doClick(0)}
        })}
        menu.show(anchor,anchor.width-menu.preferredSize.width,anchor.height)
    }
    return anchor
}

internal class WritingColumn: JPanel(),Scrollable{
    init {layout=BoxLayout(this,BoxLayout.Y_AXIS);isOpaque=false}
    fun row(item:JComponent,height:Int=item.preferredSize.height){
        if(componentCount>0)add(Box.createVerticalStrut(12))
        item.maximumSize=Dimension(Int.MAX_VALUE,height)
        item.preferredSize=Dimension(180,height)
        item.alignmentX=LEFT_ALIGNMENT
        add(item)
    }
    override fun getPreferredScrollableViewportSize()=preferredSize
    override fun getScrollableUnitIncrement(visibleRect:Rectangle,orientation:Int,direction:Int)=24
    override fun getScrollableBlockIncrement(visibleRect:Rectangle,orientation:Int,direction:Int)=visibleRect.height-24
    override fun getScrollableTracksViewportWidth()=true
    override fun getScrollableTracksViewportHeight()=false
}

internal fun WritingColumn.tiles(items:List<JComponent>,height:Int,columns:Int=2){
    items.chunked(columns).forEach { chunk ->
        row(JPanel(GridLayout(1,columns,12,0)).apply{
            isOpaque=false
            chunk.forEach{add(it)}
            repeat(columns-chunk.size){add(panel())}
        },height)
    }
}
