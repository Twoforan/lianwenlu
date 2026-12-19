package com.lianwenqi.desktop

import java.awt.Component
import java.awt.Container
import java.awt.GraphicsEnvironment
import java.awt.Window
import java.awt.event.MouseEvent
import java.nio.file.Files
import javax.swing.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WritingDialogTest {
    @get:Rule val temp=TemporaryFolder()

    private fun descendants(c:Component):List<Component> =
        listOf(c) + if(c is Container)c.components.flatMap(::descendants) else emptyList()

    @Test fun createOpensOnlyImportAndCancelNeverEntersStudio(){
        assumeFalse(GraphicsEnvironment.isHeadless())
        Library.open(temp.newFolder().toPath()).use { lib ->
            SwingUtilities.invokeAndWait {
                setupUi(false,"wisteria")
                val ai=AiSettings(AssistantModelProfiles(lib.root),SessionModel(lib.root),lib.shelfData)
                for(persona in listOf(false,true))for(submit in listOf(false,true)){
                    val home=writingHome(if(persona)null else lib,ai)
                    val title=if(persona)"新建创作人格档案" else "新建文风档案"
                    val folder=lib.root.resolve(if(persona)"persona-work" else "style-work")
                    val seen=mutableListOf<String>()
                    var failure:Throwable?=null
                    val timer=Timer(100,null)
                    timer.addActionListener {
                        val dialogs=Window.getWindows().filterIsInstance<JDialog>().filter{it.isShowing}
                        try{
                            val dialog=dialogs.single()
                            seen.add(dialog.title)
                            if(seen.size==1){
                                assertEquals(title,dialog.title)
                                val fields=descendants(dialog)
                                if(submit){
                                    fields.filterIsInstance<JTextField>().first{it.toolTipText=="档案名称"}.text="测试作品"
                                    fields.filterIsInstance<JTextArea>().first{it.isEditable}.text="测试片段".repeat(45)
                                    if(!persona)fields.filterIsInstance<JComboBox<*>>().first{it.itemCount==2}.selectedIndex=1
                                }else timer.stop()
                                val button=if(submit)"创建并预览" else "取消"
                                fields.filterIsInstance<JButton>().single{it.text==button}.doClick(0)
                            }else{
                                timer.stop()
                                assertEquals(if(persona)"作品分析与画像" else "文风分析与蒸馏",dialog.title)
                                dialog.dispose()
                            }
                        }catch(t:Throwable){
                            timer.stop()
                            failure=t
                            dialogs.forEach{it.dispose()}
                        }
                    }
                    timer.start()
                    try{
                        val fields=descendants(home)
                        if(persona)fields.filterIsInstance<JButton>().single{it.text=="导入作品并新建"}.doClick(0)
                        else {
                            val link=fields.filterIsInstance<JLabel>().single{it.text=="新建文风档案"}
                            link.dispatchEvent(MouseEvent(link,MouseEvent.MOUSE_CLICKED,0,0,1,1,1,false,MouseEvent.BUTTON1))
                        }
                    } finally {timer.stop()}
                    failure?.let{throw it}
                    assertEquals(if(submit)2 else 1,seen.size)
                    if(!submit)assertTrue(Files.notExists(folder)) else {
                        val file=Files.newDirectoryStream(folder,"*.json").use{it.single()}
                        val state=Json.decodeFromString<AnalysisState>(Files.readString(file))
                        assertEquals(if(persona)"人格" else "蒸馏",state.mode)
                        assertEquals("待分析",state.phase)
                    }
                }
            }
        }
    }
}
