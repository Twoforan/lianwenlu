package com.lianwenqi.desktop

import java.io.File
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlinx.serialization.json.Json

class WritingAnalysisTest {
    @get:Rule val temp=TemporaryFolder()
    private fun report(fields:List<String>)=fields.joinToString("\n"){"## $it\n内容$it"}
    private fun WritingProject.awaitDone(){
        repeat(500){ if(!busy)return;Thread.sleep(10) }
        fail("timeout")
    }
    @Test fun importBooks(){
        fun archive(name:String, entries:Map<String,String>):File{
            val file=temp.newFile(name)
            ZipOutputStream(file.outputStream()).use{out->
                entries.forEach{(path,xml)->out.putNextEntry(ZipEntry(path));out.write(xml.toByteArray());out.closeEntry()}
            }
            return file
        }
        assertEquals("正文",readWriting(archive("a.docx",mapOf("word/document.xml" to "<document><p><t>正文</t></p></document>"))))
        val epub=archive("a.epub",mapOf(
            "META-INF/container.xml" to """<container><rootfile full-path="OEBPS/book.opf"/></container>""",
            "OEBPS/book.opf" to """<package><item id="a" href="a.xhtml" media-type="application/xhtml+xml"/><item id="b" href="b.xhtml" media-type="application/xhtml+xml"/><itemref idref="b"/><itemref idref="a"/></package>""",
            "OEBPS/a.xhtml" to "<body><p>下</p></body>",
            "OEBPS/b.xhtml" to "<body><p>上</p></body>"))
        assertEquals("上\n下",readWriting(epub))
        assertEquals("中文",readWriting(temp.newFile("a.txt").apply{writeText("中文",charset("GB18030"))}))
    }
    @Test fun chapterSplitting(){
        val text="第一章 雨\n"+"雨".repeat(50100)+"\n第二章 晴\n阳光"
        assertEquals(text,writingParts("作品",text,4500,true).joinToString(""){it.text})
        assertEquals(2,writingParts("作品",text,50000,false).size)
        val selected=quickWritingSample(listOf(Passage("作品",text))).text
        assertTrue(selected.endsWith("阳光"))
        assertTrue(selected.length<=12000)
        assertThrows(IllegalArgumentException::class.java){parseReport("空",styleFields)}
    }
    @Test fun resumeAfterFailure(){
        val parts=listOf(Passage("一","甲"),Passage("二","乙"))
        val file=temp.newFile().toPath()
        val project=WritingProject(file,AnalysisState("测试","蒸馏"),parts)
        project.runAnalysis("分析",""){_,prompt,_-> if("乙" in prompt)error("断开") else sampleJson("甲结果")}
        project.awaitDone()
        val restored=WritingProject(file,Json.decodeFromString(file.toFile().readText()),parts)
        assertEquals(1,restored.state.results.size)
        val requests=mutableListOf<String>()
        restored.runAnalysis("分析",""){final,prompt,_->requests+=prompt;if(final)sampleJson() else sampleJson("合并")}
        restored.awaitDone()
        assertEquals(2,requests.size)
        assertTrue("甲结果" in requests.first())
        assertEquals(12,restored.state.points.size)
    }
    @Test fun revisionsAndScopes(){
        val initial=AnalysisState("作品","人格",text="人工稿",points=listOf(Opinion("核心","保留"),Opinion("停用","忽略",active=false)))
        val p=WritingProject(temp.newFile().toPath(),initial,emptyList())
        var sent=""
        p.runAnalysis("提炼","1500"){_,prompt,_->sent=prompt;"新稿"}
        p.awaitDone()
        assertTrue("保留" in sent)
        assertFalse("忽略" in sent)
        assertEquals("人工稿",p.state.text)
        assertEquals("新稿",p.state.candidate)
        assertEquals("人工稿",p.state.archive().history.single().text)
    }
    @Test fun fragmentSelection(){
        val sample=StyleSample(profile="风",title="旧",text="甲".repeat(1200)+"结尾",annotations=mapOf(1 to listOf("悬疑")))
        val library=StyleSampleLibrary(samples=listOf(sample,sample.copy(profile="外",text="其他")))
        assertEquals("结尾",chooseFragments(library,"风",listOf("悬疑"),3).single().text)
        assertEquals(2,chooseFragments(library,"风",listOf("未命中"),3).size)
        assertTrue(chooseFragments(library,"",emptyList(),3).isEmpty())
    }
}
