package com.lianwenqi.desktop

import javax.swing.*

internal fun writingList()=object:JList<String>(){
    override fun getScrollableTracksViewportWidth()=true
}.apply{
    fixedCellHeight=46
    background=palette.card
    selectionMode=ListSelectionModel.SINGLE_SELECTION
    cellRenderer=ListCellRenderer{_,value,_,selected,_->
        val state=value.substringBefore(" · ")
        val title=if(state in listOf("已采纳","停用","已移除"))value.substringAfter(" · ")+"    "+state else value
        EditorUi.label(title,14,if(selected)palette.accent else palette.ink,selected).apply{
            border=EditorUi.pad(6,12,6,6)
            isOpaque=true
            background=if(selected)palette.soft else palette.card
            toolTipText=value
        }
    }
}
