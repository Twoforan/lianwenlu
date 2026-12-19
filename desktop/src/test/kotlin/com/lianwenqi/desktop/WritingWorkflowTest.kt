package com.lianwenqi.desktop

import java.awt.Container
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import javax.swing.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WritingWorkflowTest {
    @get:Rule val temp=TemporaryFolder()
    private val parts=listOf(Passage("一","清晨\n【需抽象】本机保留","甲"),Passage("二","夜晚","甲"),Passage("三","黄昏","乙"))
    private val state=AnalysisState("小说","人格",genre="小说")
    private val answer=portraitFields.joinToString("\n"){"## $it\n观察与依据$it"}
    private fun WritingProject.waitUntilDone(){
        repeat(500){if(!busy)return;Thread.sleep(10)}
        fail("任务未结束")
    }
    @Test fun scenesChaptersAndRetry(){
        val p=WritingProject(temp.newFile().toPath(),state,parts)
        val requests=mutableListOf<String>()
        p.runAnalysis("分析",""){final,prompt,_->
            requests+=prompt
            when {
                !final -> "观察"
                prompt.startsWith("汇总同章") -> "章节一"
                prompt.startsWith("分析作品") -> answer
                else -> "成稿"
            }
        }
        p.waitUntilDone()
        assertEquals("成稿",p.state.text)
        assertFalse(requests.any{"本机保留" in it})
        assertEquals(6,requests.size)
        assertEquals(2,p.state.chapters.size)
        assertEquals(8,p.state.points.size)
        requests.clear()
        p.runAnalysis("画像",""){_,prompt,_->
            requests+=prompt
            if(prompt.startsWith("分析作品"))answer else "候选"
        }
        p.waitUntilDone()
        assertEquals(2,requests.size)
        assertEquals("候选",p.state.candidate)
        assertEquals("成稿",p.state.text)
        assertEquals("",p.state.restore(p.state.history.first()).candidate)
    }
    @Test fun approvalAndBackup(){
        val approved=state.copy(summaryOnly=true,summaries=mapOf(0 to "已确认"),published="旧绑定",first="旧模型")
        val p=WritingProject(temp.newFile().toPath(),approved,parts)
        assertEquals("已确认",p.input(0))
        assertEquals("",p.input(1))
        val backup=Json.decodeFromString<WritingArchive>(Json.encodeToString(WritingArchive(approved,parts)))
        val restored=backup.restored(true)
        assertTrue(restored.summaryOnly)
        assertEquals("",restored.first)
        assertEquals("",restored.published)
        assertThrows(IllegalArgumentException::class.java){backup.restored(false)}
        assertThrows(IllegalArgumentException::class.java){backup.copy(state=approved.copy(skipped=setOf(5))).restored(true)}
    }
    @Test fun concurrentStageSaveAndCancel(){
        val entered=CountDownLatch(1)
        val resume=CountDownLatch(1)
        val p=WritingProject(temp.newFile().toPath(),AnalysisState("样本","蒸馏"),parts)
        p.runAnalysis("分析",""){_,prompt,_->
            if("夜晚" in prompt){entered.countDown();resume.await(3,TimeUnit.SECONDS)}
            sampleJson()
        }
        assertTrue(entered.await(3,TimeUnit.SECONDS))
        p.markPublished("档案","累计")
        p.stop(true)
        resume.countDown()
        p.waitUntilDone()
        assertEquals("档案",p.state.published)
        assertEquals(1,p.state.results.size)
        assertEquals("已取消",p.state.phase)
    }
    @Test fun sampleArchiveAndLegacy(){
        val root=temp.newFolder().toPath()
        Library.open(root).use { lib->
            val legacy=Json.decodeFromString<StyleSampleLibrary>("""{"tags":["全局"],"samples":[{"id":"old","profile":"小说","title":"片段","text":"正文"}]}""")
            assertTrue(legacy.samples.single().annotations.isEmpty())
            val sample=legacy.samples.single().copy(annotations=mapOf(0 to listOf("暮色")))
            val library=legacy.copy(samples=listOf(sample),definitions=listOf(TagDefinition("小说","暮色","昏暗场景",true)))
            AssistantStyles(root).save(library)
            lib.shelfData.update{it.copy(styles=mapOf("小说" to "简洁"))}
            val snapshot=backupSnapshot(lib,null)
            restoreBackup(lib,null,snapshot)
            val after=AssistantStyles(root).load()
            val copy=after.samples.single{it.profile!="小说"}
            assertEquals("昏暗场景",after.definitions.single{it.profile==copy.profile}.description)
            assertEquals(sample.annotations,copy.annotations)
        }
    }
    @Test fun styleAnalysisRoundTrip(){
        val raw=sampleJson()
        val points=validatedStyle(raw).analysis.sections()
        val bound=styleForShelf("风格",raw,points)
        assertEquals(writingFixture(),validatedStyle(bound.analysis!!).analysis)
        assertTrue(bound.text.contains("可执行的仿写指导"))
        assertTrue(points.last().body.contains("可信度"))
        val root=temp.newFolder().toPath()
        Library.open(root).use{lib->
            lib.shelfData.update{it.copy(styles=mapOf(bound.name to bound.text),syncedStyles=mapOf(bound.name to bound))}
            val backup=backupSnapshot(lib,null)
            assertEquals(raw,backup.styleReports.getValue(bound.name))
            restoreBackup(lib,null,backup)
            val copies=lib.shelfData.state.syncedStyles
            assertEquals(2,copies.size)
            copies.forEach{(key,style)->assertEquals(key,style.name);assertEquals(raw,style.analysis)}
        }
    }
    @Test fun workspacesRender(){
        Library.open(temp.newFolder().toPath()).use{lib->
            SwingUtilities.invokeAndWait{
                setupUi(false,"wisteria")
                val ai=AiSettings(AssistantModelProfiles(lib.root),SessionModel(lib.root),lib.shelfData)
                lib.shelfData.update{it.copy(styles=mapOf("雨巷旧事" to "克制而沉静，用细小动作串起回忆。短句收束段落，将情绪留给读者。","长风入夜" to "以人物对白推进冲突，在场景转换时留出停顿。","山河远阔" to "全景视角，长句铺陈山川与行旅，短句点出人物的处境。","雾城来信" to "第一人称书信体。穿插气味与声音，让地名和日期成为段落间的线索。"))}
                AssistantStyles(lib.root).save(StyleSampleLibrary(tags=listOf("雨夜","暮色"),samples=listOf(
                    StyleSample(profile="雨巷旧事",title="街角的伞",text="雨落在桥面上。",tags=listOf("雨夜")),
                    StyleSample(profile="长风入夜",title="归途",text="他没有答话。"))))
                ai.update(ai.catalog.copy(templates=listOf(AiTemplate(TemplateType.PERSONA,"江上晚风","人物在取舍中逐渐显出立场，关系的变化由行动呈现。"),
                    AiTemplate(TemplateType.PERSONA,"渡口人家","偏爱普通人的两难抉择。写离别时，把重心放在留下来的人如何继续生活。"),
                    AiTemplate(TemplateType.PERSONA,"云外行舟","把冒险写成对未知世界的探索，让人物在旅程中学会信任同伴。"),
                    AiTemplate(TemplateType.PERSONA,"城南夜话","从小人物的日常出发，关注承诺与代价。让意外源于人物自己的决定。"))))
                for(night in listOf(false,true))for(persona in listOf(true,false)){
                    setupUi(night,"wisteria")
                    val suffix=if(night)"-dark" else ""
                    val home=writingHome(if(persona)null else lib,ai)
                    fun prepare(c:Container){c.doLayout();c.components.filterIsInstance<Container>().forEach(::prepare)}
                    home.setSize(960,620)
                    prepare(home)
                    val preview=BufferedImage(960,620,BufferedImage.TYPE_INT_RGB)
                    val graphics=preview.createGraphics()
                    home.printAll(graphics)
                    graphics.dispose()
                    ImageIO.write(preview,"png",File("build/writing-home-$persona$suffix.png"))
                    val fields=if(persona)portraitFields else styleFields
                    val sample=state.copy(mode=if(persona)"人格" else "蒸馏",genre=if(persona)"小说" else "",points=if(persona)fields.map{Opinion(it,"人物在不同立场间做出选择，关系随之改变。\n\n文本观察\n面对亲近之人的请求，主角先权衡对方的需要，再决定是否说出真相。\n\n创作影响\n用一次需要承担后果的行动，表现人物愿意为这段关系付出多少。")} else writingFixture().sections(),text="正文",phase="已完成",results=mapOf(0 to "观察",1 to "观察",2 to "观察"))
                    val p=WritingProject(temp.newFile().toPath(),sample,parts)
                    val panel=writingPage()
                    val refresh=projectView(panel,ai,if(persona)null else lib.shelfData,p)
                    refresh()
                    val tabs=panel.components.filterIsInstance<WritingPages>().single()
                    fun layout(c:Container){
                        c.doLayout()
                        c.components.filterIsInstance<Container>().forEach{layout(it)}
                    }
                    for(index in 0 until tabs.tabCount){
                        tabs.selectedIndex=index
                        panel.setSize(1020,650)
                        layout(panel)
                        val image=BufferedImage(panel.width,panel.height,BufferedImage.TYPE_INT_RGB)
                        val g=image.createGraphics()
                        panel.printAll(g)
                        g.dispose()
                        if(index<=3) ImageIO.write(image,"png",File("build/writing-$persona-$index$suffix.png"))
                        assertTrue(tabs.selectedComponent.height>100)
                    }
                }
            }
        }
    }
}
