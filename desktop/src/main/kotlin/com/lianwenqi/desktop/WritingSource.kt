package com.lianwenqi.desktop

import java.io.File
import java.nio.charset.Charset
import java.nio.file.Path
import java.util.zip.ZipFile
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants as Event
import kotlinx.serialization.Serializable

@Serializable
internal data class Passage(val label:String, val text:String, val chapter:String="")

internal fun readWriting(file:File):String {
    require(file.length() in 1..67108864L) { "请选择 64 MB 以内的非空文件" }
    val kind=file.extension.lowercase()
    if(kind=="txt"){
        val bytes=file.readBytes()
        return runCatching { bytes.decodeToString(throwOnInvalidSequence=true) }
            .getOrElse { String(bytes,Charset.forName("GB18030")) }.removePrefix("\uFEFF")
    }
    require(kind=="epub" || kind=="docx") { "支持 TXT、EPUB、DOCX" }
    return ZipFile(file).use { zip ->
        val factory=XMLInputFactory.newFactory().apply {
            setProperty(XMLInputFactory.SUPPORT_DTD,false)
            setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES,false)
        }
        var remaining=67108864L
        fun parse(path:String, start:(String,Map<String,String>)->Unit={_,_->}):String {
            val entry=requireNotNull(zip.getEntry(path)) { "缺少文档内容 $path" }
            require(entry.size in 0..remaining) { "解压后的作品过大" }
            remaining-=entry.size
            return zip.getInputStream(entry).use { input ->
                val xml=factory.createXMLStreamReader(input)
                val out=StringBuilder()
                var hidden=0
                while(xml.hasNext()) when(xml.next()){
                    Event.START_ELEMENT -> {
                        val name=xml.localName
                        if(name in listOf("head","script","style")) hidden++
                        if(xml.attributeCount>0) start(name,(0 until xml.attributeCount).associate {
                            xml.getAttributeLocalName(it) to xml.getAttributeValue(it)
                        })
                        if(name=="br") out.appendLine()
                    }
                    Event.CHARACTERS,Event.CDATA -> if(hidden==0 && !xml.isWhiteSpace) out.append(xml.text)
                    Event.END_ELEMENT -> {
                        if(xml.localName in listOf("head","script","style")) hidden--
                        if(xml.localName in listOf("p","div","h1","h2","h3","li")) out.appendLine()
                    }
                }
                xml.close()
                out.toString().trim()
            }
        }
        if(kind=="docx") return@use parse("word/document.xml")
        var opf=""
        parse("META-INF/container.xml"){name,a->if(name=="rootfile") opf=a.getValue("full-path")}
        val files=mutableMapOf<String,String>()
        val order=mutableListOf<String>()
        parse(opf){name,a->
            if(name=="item" && a["media-type"]?.contains("html")==true) files[a.getValue("id")]=a.getValue("href")
            if(name=="itemref") order+=a.getValue("idref")
        }
        order.mapNotNull(files::get).joinToString("\n"){
            val relative=java.net.URLDecoder.decode(it.substringBefore('#').replace("+","%2B"),Charsets.UTF_8)
            parse(Path.of(opf).resolveSibling(relative).normalize().toString().replace('\\','/'))
        }
    }
}

internal fun writingParts(name:String,raw:String,limit:Int,scenes:Boolean):List<Passage> {
    val text=raw.replace("\r","").trim()
    require(limit>=2)
    val chapterPattern=Regex("""(?im)^[ \t　]*(?:第[零〇一二三四五六七八九十百千万两\d]+[卷章节回部]|chapter[ \t]+\d+)""")
    val blocks=if(scenes) text.split(Regex("""(?im)(?=^[ \t　]*(?:第[零〇一二三四五六七八九十百千万两\d]+[卷章节回部]|chapter[ \t]+\d+|[*＊]{3,}|-{4,}))""")) else listOf(text)
    return buildList {
        var offset=0
        var chapter=name
        for(block in blocks){
            if(scenes && chapterPattern.containsMatchIn(block))chapter="$name · "+block.substringBefore('\n').trim().take(48)
            val title=if(scenes)chapter else name
            var i=0
            while(i<block.length){
                var end=minOf(i+limit,block.length)
                if(end<block.length){
                    val cut=block.lastIndexOf('\n',end-1)
                    if(cut>i+limit/2) end=cut+1
                    if(block[end-1].isHighSurrogate()) end--
                }
                val part=block.substring(i,end)
                if(part.isNotBlank()) add(Passage("$title · ${offset+i+1}–${offset+end}",part,if(scenes)chapter else ""))
                i=end
            }
            offset+=block.length
        }
    }
}
