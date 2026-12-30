# Windows 章节编辑页与 Android 功能核对表

核对日期为 2026-12-16。Android 源码是本表的功能依据，Windows 交付结果需逐项核验。本表记录需求及依赖，不将新建文件、已有按钮或通过编译视为功能已完成。真实模型、向量检索与 Android 数据互通需要单独验证。

## 页面结构及编辑操作

| Android 功能 | 行为与视觉要求 | 源码依据 |
| --- | --- | --- |
| 顶栏 | 返回书籍、新建章节、撤回、还原、章节标题、预览、回到顶部、AI，窄屏保留全部操作 | `ChapterEditorChrome.kt` 的 `ChapterEditorHeader` |
| 章节标题 | 点标题打开修改弹窗，确认同步当前编辑缓冲，退出或切章时保留修改 | `ChapterEditorScreen.kt` 的 `editingTitle` |
| 顶栏新建 | 新建章节并打开 AI 侧栏，切换前将旧正文保存到旧章 ID | `ChapterEditorScreen.kt` 的 `onNewChapter`、`DisposableEffect(currentId)` |
| 撤回及还原 | 正文变化进入独立编辑步骤，保留光标，撤回后新输入清空还原栈，最多保留 200 步 | `ChapterEditorScreen.kt` 的 `pushChange` |
| 阅读预览 | 从当前章节进入只读阅读预览，再返回当前编辑章 | `ChapterEditorScreen.kt` 的 `onPreview` |
| 回到顶部 | 滚动正文视口到顶部，不改变正文及选区 | `ChapterEditorScreen.kt` 的 `onScrollToTop` |
| 上次光标 | 按快速定位设置载入上次光标并滚动至可见位置，关闭该设置时从章首开始 | `ChapterEditorScreen.kt` 的 `restoreCursor`、`ChapterEditorViewModel.kt` |
| 自动保存 | 输入停止约 600 毫秒保存，切章按原 ID 保存，避免旧缓冲覆盖新章 | `ChapterEditorViewModel.kt` 的 `onChange`、`saveChapter` |
| 梗概卡片 | 默认收起，高度约 63dp，显示一行梗概预览，空态显示“尚未添加章节梗概”，展开可编辑 | `ChapterSummaryCard.kt` |
| 梗概与正文焦点 | 点正文收起梗概和本章标签，正文与梗概各自保存，不覆盖对方缓冲 | `ChapterEditorScreen.kt` |
| 正文滚动 | 正文和梗概处于同一滚动视口，快速滚动条可拖动，回顶与查找定位生效 | `ChapterEditorScrollBar.kt`、`ChapterEditorScreen.kt` |
| 底部工具栏 | 一键排版、样式、排版、查看、工具箱五入口，选中面板高亮，重复点击收起，面板含关闭入口和滚动内容 | `ChapterEditorChrome.kt` 的 `EditorBottomBar`、`EditorPanelSheet` |
| 面板互斥 | 查找面板、样式面板、排版面板、查看面板与工具箱切换有明确状态，Esc 可逐层收起 | `nextEditorPanel`、`ChapterEditorScreen.kt` 的 `BackHandler` |
| 编辑限制 | 超长正文不可打开时显示原因并阻止空缓冲写回，既有正文必须保留 | `ChapterEditorScreen.kt` 的 `oversizedChapter`、`ChapterEditorViewModel.kt` |

Windows 的系统键盘及桌面滚动条可按平台实现。手机输入法弹出时的专用布局需转化为窄窗口和面板打开后仍可见、可操作的桌面布局。

## 样式与排版

| 功能 | Android 可调内容 | 核对要点 |
| --- | --- | --- |
| 正文字体 | 默认、楷体、衬线、宋体、等宽、手写，展开全部字体 | 保留中文回退字体，显示当前选中值 |
| 导入字体 | 导入 TTF、OTF 等系统可识别字体 | 文件复制到本机资源目录，重启后可用 |
| 移除导入字体 | 长按导入字体后统一删除确认 | Windows 可使用右键或独立删除按钮，取消后保留字体 |
| 字号 | 12 至 40，滑块及 A−、A+ | 实时应用且重启恢复 |
| 字重 | 粗体、细体，互斥 | 更改显示样式不改书稿正文 |
| 斜体 | 可独立切换 | 与字号、字体选择组合生效 |
| 对齐 | 左对齐、居中 | 包括多行和自动换行 |
| 文字颜色 | 8 个预设及自定义颜色 | 保留原颜色，取消自定义不写入 |
| 阅读背景 | 8 个预设及自定义颜色 | 正文视口与文本区域背景一致 |
| 左右边距 | 0 至 64 | 窄窗及 AI 侧栏展开时仍有可写宽度 |
| 行距 | 1.00 至 3.00 倍 | 仅显示变化 |
| 段距 | 0 至 2 行 | 作为一键排版的段落分隔设置 |
| 首行缩进 | 0 至 4 个全角空格 | 输入换行和一键排版使用同一设置 |
| 底部留白 | 0 至 120 | 最后一行可滚至完整可见位置 |
| 快速定位上次光标 | 开关 | 按章节 ID 保存，书稿重排后不串章 |
| 中文冒号接双引号 | 开关 | 全角冒号或中文后半角冒号补“”，光标置于引号中间，删除时不重复补回，避免干扰输入法组合 |
| 成对标点自动补全 | 开关 | 与智能标点处理结合核对，手机的设置和工具函数存在，正文单字符处理主要调用冒号与缩进函数 |
| 文本底线 | 开关 | 显示行底参考线，不修改正文 |
| 一键排版 | 去除空段、段首按设置缩进、按段距插入换行 | 操作为一次可撤回编辑，随后保存 |

源码依据为 `EditorPanels.kt` 的 `StylePanel`、`ChapterEditorFormatPanel.kt` 的 `FormatPanel`、`util/TextTool.kt` 的 `FormatSettings`、`StyleSettings` 和 `oneKeyFormat`，以及 `ChapterEditorScreen.kt` 的输入处理。手机 `autoPair` 开关的界面存在，但当前 Screen 未直接调用 `completePairs`，核验时需区分已显示的设置与实际输入行为。

## 查看、查找和工具箱

| 功能 | Android 行为 | 源码依据 |
| --- | --- | --- |
| 查找替换 | 本章正文按字面、区分大小写、不重叠匹配，全体高亮，当前匹配强调 | `ChapterEditorFindReplace.kt` |
| 上一处、下一处 | 循环跳转并滚动至可见位置，单一命中重复定位也生效 | `nextChapterMatch`、Screen 的 `selectFindMatch` |
| 替换当前 | 替换选中命中，未选中时取下一处，然后定位剩余命中 | Screen 的 `replaceMatch` |
| 全部替换 | 一次替换所有命中，空替换值表示删除，允许撤回 | Screen 的 `replaceAllMatches` |
| 全书查找 | 默认搜索所有章节正文，可勾“搜索章节标题”，显示各章次数及正文片段 | `BookSearchScreen.kt` |
| 全书结果导航 | 结果卡片可选中，上一章、下一章和打开章节，显示总命中数 | `BookSearchScreen.kt` |
| 查找范围边界 | 手机版全书查找不包含章节梗概、大纲和卷梗概 | `BookSearchScreen.kt` 的 `hits` |
| 字数统计 | CJK 逐字，英文连续字母数字按词，标点空白不计 | `TextTool.countWords`、`ViewGridPanel` |
| 粘贴 | 在当前光标插入，存在选区时替换选区，作为可撤回编辑 | Screen 的 `onPaste` |
| 全选 | 全选正文并回正文编辑焦点 | Screen 的 `onSelectAll` |
| 清空 | 清空正文并保留撤回能力 | Screen 的 `onClear` |
| 生成图片 | 当前章节标题及正文生成 PNG | `ChapterEditorToolboxPanel.kt`、`ExportUtil.chapterToImage` |
| 分享 TXT | 当前章标题、梗概和正文按当前编辑缓冲快照导出 | `ExportUtil.chapterToTxt` |
| 分享 Word | 当前章内容生成 Word 兼容文档 | `ExportUtil.chapterToWord` |
| 分享 PDF | 当前章快照生成分页 PDF，失败有提示 | `ExportUtil.chapterToPdf` |
| 本地随机人名 | 数量 1 至 20，男、女可选，长度 2 至 4 字或不限 | `ChapterEditorToolboxPanel.kt`、`NameGenerator` |
| 本地随机地名 | 数量 1 至 20，长度 2 至 4 字或不限 | 同上 |
| 取名结果 | 可选中文本、复制结果、插入正文末尾 | `ToolboxPanel` |
| AI 人名和地名 | 更多工具中提供，使用当前模型生成，失败显示原因 | `ToolboxPanel`、`ChapterEditorViewModel.aiGenerate` |
| 保持屏幕常亮 | 开关，退出页面释放系统状态 | `ToolboxPanel`、Screen 的 `DisposableEffect(keepScreenOn)` |

Windows 的“分享”可落实为保存文件、复制文件到剪贴板，再由用户选择发送位置。文件的格式和当前章节范围需与移动端一致。

## 梗概标签

| 功能 | Android 行为与依赖 |
| --- | --- |
| 本章标签展开与收起 | 梗概卡片内显示，默认收起，提示已标注段数，展开状态持久化 |
| 句段切分 | 在中文句末标点、省略号、换行等处切句，每 3 句合并一段，保存精确起止位置 |
| 句段标签 | 点击句段打开多选弹窗，显示当前句段、候选标签、已选数量，可选择多个或全部清空 |
| 标签候选 | 来自用户全局标签及当前书籍绑定的文风档案标签，按来源分组 |
| 原文与关联分离 | 标签不拼接到梗概字符串，单独持久化，避免污染生成和导出原文 |
| 关联有效性 | 按梗概哈希、段序号、起止范围及标签是否存在校验。梗概改动后旧关联不显示，也不参与正文参考 |
| 旧版手动标签 | 单独显示，可删除，不参与句段抽样 |
| 正文抽样依赖 | 标签需与文风档案、样本文本和生成流程连接，单纯展示标签不能视为完整对齐 |

源码依据为 `StyleTagScreens.kt` 的 `ChapterSummaryTagsSection`、`SummarySegmentTagDialog`，`ChapterEditorViewModel.kt` 的标签 API，以及 `data/style/SummarySentenceTagging.kt`。

## AI 侧栏及其跨模块依赖

| 功能 | 手机具体行为 | 依赖范围 |
| --- | --- | --- |
| 抽屉布局 | 右侧滑出，关闭、模型选择、预览、新开对话、章节胶囊、同卷上下章 | `AiChatScreen.kt` 的 `AiAssistantDrawer`、`AiAssistantPanel` |
| 同卷上一章 | 仅跳同卷上一章，已是首章提示，不跨卷 | Screen 的 `onPrevChapter` |
| 同卷下一章 | 有下章则打开，到末章则在本卷新建并保持 AI 打开 | Screen 的 `onNextChapter` |
| 章名编辑 | 点章节胶囊或长按分组改章名，同步编辑器标题缓冲 | Drawer 回调 `onChapterRenamed` |
| 会话记录 | 按章节分组，支持未绑定章的轮次名，展开收起状态持久化 | `AiChatViewModel`、聊天仓库 |
| 模型选择 | 从供应商模型列表选择当前模型 | 配置仓库、当前模型偏好 |
| 聊天上下文 | 章节梗概与正文分别勾选，章、卷及全部级别批量选择 | `ContextPicker`、`AiChatViewModel` |
| 整卷梗概 | 选择有效卷梗概，支持来源询问、候选确认、手动压缩等流程 | `VolumeSummaryDialogs`、卷梗概任务与仓库 |
| 大纲选材 | 按条目、分类或全部选择，保留常驻化与可更新标记 | `OutlinePicker`、大纲仓库 |
| 长期记忆 | 开关、模型可用性检查、首次向量化询问、范围选择、进度与取消 | 向量存储、嵌入模型、召回工具、全书向量化任务 |
| 文风样本 | 开关、文风档案、句段标签分析与表达样本抽样 | 文风档案、样本库、标签及生成编排 |
| 快捷提示词 | 展开选择本机快捷提示词并加入输入 | `QuickPromptPanel`、PromptType.QUICK |
| 文件清单 | 展示选材表格或 TXT，查看实际注入内容与来源 | `ContextManifestDialog`、`contextPreview` |
| 发送与停止 | 普通发送，生成过程中可停止，显示错误及当前阶段 | 网络请求、取消及请求归属检查 |
| 流式与推理 | 流式正文、推理内容渲染，用户在底部时跟随，向上读时保持位置 | 模型协议解析、聊天状态 |
| 生成梗概 | 按设置选择大纲范围、目标字数并生成独立轮次 | `startGenerateSummary`、GenerationPlan |
| 生成正文 | 可先生成梗概，或使用已有梗概，串联标签分析、记忆检索、文风样本及正文生成 | `startGenerateContent`、章节生成服务 |
| 生成设置 | 非流式接收、抗截断有限续写、上一章尾部衔接开关 | `GenerationOptionsMenu.kt`、生成服务 |
| 设置的外部来源 | 梗概/正文字数范围、自动生成梗概、梗概范围限制、尾部段数来自 AI 工具设置 | 应用偏好与 AI 工具设置页 |
| 生成失败处理 | 梗概失败可重试、使用已有梗概继续或取消，无法生成时明确说明 | `GenerationDialogHost` |
| 重新检索确认 | 编辑或重新生成已有轮次时选择重新检索、沿用上次或取消 | `AskRefreshRetrieval` |
| 生成草稿恢复 | 失败、停止或中断后保留未完成内容，可恢复或删除草稿 | `GenerationDraftRecoveryUi.kt`、生成草稿存储 |
| 回答操作 | 复制、编辑、保存、保存并继续、重新生成、删除、展开收起、切换回答版本 | `ChatMessageItem`、聊天仓库 |
| 日志与提示词 | 查看每轮实际提示词、请求日志及选材记录，可复制提示词 | `onViewLog`、`onViewPrompt` |
| 写入正文 | 从回答写入当前章，已有正文先覆盖确认，按当前排版设置格式化并立即保存 | `writeAiToChapter`、`ChapterOverwriteDialog.kt` |
| 写入梗概 | 本章回答可写入本章梗概，已有梗概先确认，更新本地缓冲再保存并展开梗概卡 | `applyGeneratedSummary`、`ChapterOverwriteDialog.kt` |
| 请求归属 | 切章、切书、取消或重开后，旧请求不得写入新的目标章节 | Screen 和 ViewModel 的章节、会话及生成序号 |

手机章节 AI 侧栏明确关闭普通聊天的 AI 工具解析。不要将普通 AI 页或 Agent 页的附件、网页检索、写入工具等全部误认为章节侧栏功能。侧栏本身的上下文、记忆、文风和生成编排仍是对齐范围。

## Windows 5.1.6 核验记录

以下结果来自独立生成的《长夜渡口》样例书库、JVM 测试和 Windows 实际窗口。表内 Android 行为是核对依据。Windows 保留了可调宽度的目录、鼠标操作、快捷键和桌面保存对话框。

| 检查项 | 本次验证范围 |
| --- | --- |
| 桌面和同步核心 | 离线重新编译，桌面 109 项、同步核心 8 项均通过，0 跳过 |
| 编辑与布局 | 实际打开浅色和深色窗口、窄窗与宽窗，操作底部五项入口、折叠面板、改名和撤销、当前章预览、全书查找窗口、顶栏新建和同卷翻章 |
| 正文与设置 | 检查中文换行、样式即时生效与正文独立、字号步进、粗细互斥、输入辅助、章节光标、本章查找替换及撤回、超长稿保护。独立测试重开书库读取偏好和光标 |
| 书稿保护 | 实际取消和确认清空、应用本机示例回答、撤销覆盖，关闭并重新读取书稿。对话记录使用本地测试数据，未发送真实书稿 |
| 梗概和文风 | 测试三句分组、标签新增和清空、哈希失效、重开持久化和对应文风样本的筛选。自动分析只用于本轮抽样，不直接改写人工标签 |
| 取名与导出 | 检查本机取名和插入、模拟 AI 取名、四种格式的快照及写入保护。PNG 解码、TXT 原文、Word 兼容 HTML 转义和 PDF 页结构已测。未使用每一种外部阅读器逐项打开 |
| 模型及生成 | 本机回环测试覆盖梗概、句段分析、文风筛选、正文生成链和生成时切章。另测两类协议解析、流式响应、向量请求与余弦排序、模型绑定、前缀保留及会话持久化 |
| 发行包 | 核对 ZIP 内 173 个文件、运行时、启动器、应用 JAR 和说明。隔离副本从两个不同工作目录启动并正常退出，使用同一个便携书库。发布包没有书库数据和本机配置 |

### 平台差异和未测范围

- 章节导出通过 Windows 选择保存位置或复制文件完成分享。Word 采用兼容 .doc 的 HTML 格式。字体名称按本机可用字体映射，显示可能与手机不同。
- AI 会话、标签、文风样本、卷梗概、模型设置、向量记忆和光标属于本机资料。未导入手机历史会话或旧版手动标签。卷压缩由用户选择各章梗概或正文，核对候选稿后再保存。
- 未使用外部供应商账号，未调用付费接口，未做安卓真机配对、长时间常亮和全部第三方字体的兼容性测试。现有结果不能替代这些场景下的验证。
