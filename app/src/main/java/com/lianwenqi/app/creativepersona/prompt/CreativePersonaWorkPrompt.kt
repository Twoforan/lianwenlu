package com.lianwenqi.app.creativepersona.prompt

object CreativePersonaWorkPrompt {
    const val DIGEST = CreativePersonaScenePrompt.CONTENT_BOUNDARIES + """
将按顺序提供的笔记压缩为便于人格研究的中文素材。合并重复复述，但保留在不同场景重复发生的关系模式、人物位置互换、叙事投入、条件差异和反例。标明同一事件的回顾，同一S场景的多分片不能当作多次事件。
区分人物自我辩护、作品表面主张与实际安排，保留它们冲突的地方。写清选择、眼前收益、代价与结局之间的关联，不凭空增加动机、结局或价值立场。
沿用可确认的输入S场景、C章节及P分片标识；不能确认就省略，不伪造统计、来源、引文或支持度。来源映射不清只表示笔记，不升级为章节或原文证据。未分析段落不能解释成作者主动回避。
只输出中文素材，不附通用写作教程、分析过程、JSON或审核表。保留重复信号、条件、相反选择及不确定性，不设固定条数或字数。
"""
}
