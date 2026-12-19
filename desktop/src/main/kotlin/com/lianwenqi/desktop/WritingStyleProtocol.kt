package com.lianwenqi.desktop

import com.lianwenqi.app.data.style.*
import com.lianwenqi.sync.BoundStyle
import javax.swing.*

internal fun quickWritingSample(inputs:List<Passage>):Passage {
    val plan=StyleSampleSampler.plan(inputs.mapIndexed { i,part ->
        StyleSampleInput(part.label,detectStyleSampleFormat(part.label),i+1,part.text.length,part.text)
    })
    return Passage("${plan.strategy.label} · ${plan.analyzedSampleCount}/${plan.totalSampleCount} 个样本 · 原文 ${plan.totalChars} 字符",
        plan.blocks.joinToString("\n"){it.text})
}

internal fun validatedStyle(raw:String):StyleAnalysisParseResult.Success =
    when(val result=StyleAnalysisCodec.parse(raw)){
        is StyleAnalysisParseResult.Success -> result
        is StyleAnalysisParseResult.Failure -> throw IllegalArgumentException(result.message)
    }

private fun quality(value:String?)=when(value){
    "strong","high" -> "高"
    "moderate","medium" -> "中"
    "weak","low" -> "低"
    "broad" -> "广泛"
    "partial" -> "部分"
    "narrow" -> "有限"
    else -> "不足"
}

internal fun StyleAnalysis.sections():List<Opinion>{
    val dimensions=listOf("narration","sentenceRhythm","diction","description","paragraphStructure","dialogue","emotion","transition")
    val values=with(StyleAnalysisEditor.toForm(this)){
        listOf(overview,narration,sentenceRhythm,diction,description,paragraphStructure,dialogue,emotion,transition,writingGuidelines,avoidances)
    }
    val evidence=buildString{
        fun note(name:String,interval:StyleConfidenceInterval?,tier:String?,coverage:String?,reason:String,scope:String,limits:String){
            appendLine(name)
            append("可信度 "+(interval?.let{"${it.lower}–${it.upper}"} ?: quality(tier)))
            if(interval!=null)append("    证据质量 ${quality(tier)}    覆盖 ${quality(coverage)}")
            appendLine()
            appendLine(reason)
            if(scope.isNotBlank())appendLine("适用场景  $scope")
            if(limits.isNotBlank())appendLine("局限  $limits")
            appendLine()
        }
        evidenceAndConfidence.forEach {
            val index=dimensions.indexOf(it.dimension)
            val title=if(index<0)it.dimension else styleFields[index+1]
            note("$title  ${it.feature}",it.confidenceInterval,it.evidenceQuality ?: it.confidence,it.sampleCoverage,it.evidence,it.applicability,it.limitations)
        }
        guidelineConfidence.forEach {
            note("仿写指导  ${it.rule}",it.confidenceInterval,it.evidenceQuality,it.sampleCoverage,it.evidence,it.applicability,it.limitations)
        }
    }
    return styleFields.zip(values+evidence.trim()){key,value->Opinion(key,value)}
}

internal fun styleForShelf(name:String,raw:String,points:List<Opinion>):BoundStyle {
    require(name.isNotBlank() && name.length<=100){"文风名称限 1～100 字"}
    val original=validatedStyle(raw).analysis
    var form=StyleAnalysisEditor.toForm(original)
    StyleAnalysisField.entries.forEachIndexed { index,field ->
        val part=points.singleOrNull{it.name==styleFields[index]}
        require(part!=null){"缺少或重复的分析维度：${styleFields[index]}"}
        form=StyleAnalysisEditor.update(form,field,part.body)
    }
    val updated=StyleAnalysisEditor.toAnalysis(form,original)
    val validated=validatedStyle(StyleAnalysisCodec.encode(updated))
    val rendered=StyleConstraintRenderer.render(validated.analysis)
    require(rendered.isNotBlank()){"当前报告没有可用的创作约束"}
    return BoundStyle(name,rendered,validated.json)
}

internal fun editStructuredStyle(parent:java.awt.Component,data:ShelfData,name:String,raw:String){
    val original=validatedStyle(raw).analysis.sections()
    val fields=original.dropLast(1).map{section->
        EditorUi.area(section.name,8).apply{text=section.body;caretPosition=0}
    }
    val tabs=JTabbedPane().apply{
        tabLayoutPolicy=JTabbedPane.SCROLL_TAB_LAYOUT
        preferredSize=java.awt.Dimension(700,320)
        fields.forEachIndexed{i,field->addTab(original[i].name,JScrollPane(field))}
    }
    val body=JPanel(java.awt.BorderLayout(8,8)).apply{
        add(JLabel("每行一条。保留原始证据，不为新增规则虚构可信度。"),java.awt.BorderLayout.NORTH)
        add(tabs)
    }
    shelfDialog(parent,"编辑文风 · $name",body,"保存",fields.first()){
        val bound=styleForShelf(name,raw,fields.mapIndexed{i,field->original[i].copy(body=field.text)})
        data.update{state->
            require(state.syncedStyles[name]?.analysis==raw){"档案已变化，请重新打开"}
            state.copy(styles=state.styles+(name to bound.text),syncedStyles=state.syncedStyles+(name to bound))
        }
    }
}
