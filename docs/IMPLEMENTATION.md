# 当前实现索引

本索引描述仓库源码中已有的功能，便于从需求找到代码和测试。当前源码版本为 **Android 5.1.6 / versionCode 125** 与 **Windows 1.0.2**，Room 为 **v48**（45 → 46 增加书稿标识与同步指纹，46 → 47 新增独立阅读笔记表，47 → 48 保存大纲版本）。历史与本次变更见 [更新日志](../CHANGELOG.md)，实际验证范围见 [验证记录](VALIDATION.md)。

以下源码路径除特别标注外，均相对于 `app/src/main/java/com/lianwenqi/app/`。使用方法见 [项目 README](../README.md) 与 [内置说明书](../app/src/main/assets/manual.txt)，目录和构建规范见 [工作区说明](WORKSPACE.md)。

## 1. 总体结构

- [桌面模块](../desktop/src/main/kotlin/com/lianwenqi/desktop/) 由 `Main` 组装书架、`EditorPanel`、`AssistantPanel` 和 `SyncDialog`。`Library` 对每本书保存独立的 JSON 文件，替换前检查原内容并保留副本。`EditorPanelTest` 和 `LibraryTest` 覆盖编辑、存盘与模型接口。
- 写作页由 `EditorSplit` 控制侧栏宽度与收起状态，`EditorNavigator` 管理卷章目录和大纲切换。`OutlineCards` 管理分类和多选，`EditorOutline` 提供大纲表单。`DetailDialogs` 提供卷章菜单与通用删除确认。对应测试见 `CatalogTest`、`OutlineCardsTest` 和 `DetailDialogsTest`。
- 大纲版本由 Android 的 `OutlineVersionRepository` 和 Windows 的 `OutlineHistory` 管理。选择大纲备份时包含原始大纲和历史版本，局域网仍只同步当前大纲。
- Android 用 `ChapterGenerationTarget` 核对历史消息、会话和章节，`GeneratedContentWrites` 处理正文写入与确认。Windows 重建编辑器前取消旧助手请求，`EditorLifecycleTest` 覆盖延迟回包与预览返回。
- [共享模块](../sync-core/src/main/kotlin/com/lianwenqi/sync/) 的 `BookDraft` 只包含书稿数据。`MergePlan` 按上次成功同步的指纹逐项合并。`LanTransport` 负责一次性配对、加密、超时与回执，测试见 `LanSyncTest`。
- Android 的 `LanSyncScreen` 和 `LanSyncViewModel` 负责选书、比对与冲突确认。电脑保存后，`LanBookStore` 在 Room 事务内复核预览并更新书稿及基线。测试见 `LanMigrationTest`、`LanBookStoreTest` 和 `LanSyncUiTest`。详见[跨端指南](DESKTOP_LAN.md)。

Android `:app` 使用 MVVM + Repository，单 Activity + Compose Navigation。`AppContainer` 手动组装仓储、服务与任务协调器，普通聊天和 Agent 共用模型客户端等基础能力，但各自保存会话与任务数据。

```text
MainActivity / LianWenQiApplication
  └─ AppContainer：数据库、偏好、客户端、仓储、任务协调器
      ├─ ui/navigation → ui/screens → ViewModel → Repository / Service
      ├─ 普通聊天 → SendChatMessageUseCase / ChapterGenerationService → AiClient
      ├─ 自动化 → AgentChatViewModel → Controller / Scheduler → Runner / Engine
      │    └─ Context / Tool / Rules / Write → Repository → Room
      ├─ 分卷压缩 / 大纲同步 → Coordinator → Service → 候选 / 差异确认
      └─ 后台保护 / 更新下载 → Android Service / WorkManager
```

入口：[MainActivity](../app/src/main/java/com/lianwenqi/app/MainActivity.kt)、[应用与依赖容器](../app/src/main/java/com/lianwenqi/app/LianWenQiApplication.kt)、[导航](../app/src/main/java/com/lianwenqi/app/ui/navigation/)、[数据库](../app/src/main/java/com/lianwenqi/app/data/AppDatabase.kt)。

## 2. 功能与代码对应

| 功能 | 已有实现与主要入口 | 关键数据/服务 |
| --- | --- | --- |
| 首页磨砂背景 | `MainShell` 按标签提供壁纸，`FrostedPage` 按滑动位置混合原图和模糊图，`settingsTabTint` 在整个分页区绘制设置页底色 | `MainTabState.position`、`Prefs`、`FrostedGlassUiTest` |
| 书架与书籍 | `BookshelfScreen` / `BookshelfViewModel`：封面、分组、置顶、排序、编辑/预览模式、删除与复制选项 | `BookRepository`；复制可选大纲/全部梗概/正文，复制大纲时另迁移分类偏好 |
| 目录与分卷 | `BookDetailScreen`、`BookDetailCatalogUi`、`BookDetailManagementUi`：卷章创建、移动、排序、合并与批量管理 | `BookDetailViewModel` / `BookRepository`；大纲展开与最近章节偏好在 `Prefs` |
| 作品大纲 | `BookDetailOutlineUi` / `BookDetailOutlineCreationUi`：分类、字段、常驻/可更新标记和条目编辑 | `OutlineRepository`、`OutlineFields`、`OutlineWritePlanner`；AI 导入在 `AiOutlineImporter` |
| 章节编辑 | `ChapterEditorScreen` / `ChapterEditorViewModel`：标题/梗概/正文、自动保存、撤销/重做、查找替换、排版与工具箱 | `TextTool` / `ReaderSettings` / `Prefs`；各工具面板拆在 `ChapterEditor*` |
| 阅读器 | [ReaderScreen](../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderScreen.kt)、`ReaderChrome`、`Reader*Panel`。支持五种翻页方式、跨章、目录、进度、导入字体和背景。分页模式保留原阅读字符位置，系统栏或键盘改变高度时据此重排。滚动模式优先恢复列表位置，原文已离开视口时按字符定位 | `ReaderSettings`、[CurlFlipReader](../app/src/main/java/com/lianwenqi/app/ui/screens/CurlFlipReader.kt)。视窗失焦、打开编辑弹窗或退出全书预览时，提交最后一次有效翻页的进度 |
| 阅读书签 | [添加/编辑与列表](../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderBookmarkUi.kt)、[正文字符映射](../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderBookmarkPosition.kt)。可从顶栏或选文添加书签，当前页已有书签时图标显示紫色描边。[目录抽屉](../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderCatalogDrawer.kt)的目录、书签、笔记三个页签等宽，字号 12sp，最小高度 34dp。书签可排序，点卡片跳转，长按可编辑或删除。输入框提示与光标按首行基线对齐。滚动重排等待匹配布局，短章定位保留有效目标 | [仓储](../app/src/main/java/com/lianwenqi/app/data/ReaderBookmarkRepository.kt)、[DAO](../app/src/main/java/com/lianwenqi/app/data/dao/ReaderBookmarkDao.kt)、[42→43 迁移](../app/src/main/java/com/lianwenqi/app/data/ReaderBookmarkMigration42To43.kt)。书、章、字符位置共同确定一条书签，摘录和备注仍归原书签所有 |
| 阅读笔记 | [选文操作](../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderSelectionOverlay.kt)、[笔记编辑](../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderNoteEditor.kt)、[七种标注效果](../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderNoteDrawing.kt)、[笔记列表](../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderNoteList.kt)。正文浮窗自动保存，目录编辑需确认。点笔记卡片编辑，长按跳转。[原文定位](../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderNotePosition.kt)优先检查原位置，文本移动后结合前后文匹配，无法唯一定位则跳转前提示 | [仓储](../app/src/main/java/com/lianwenqi/app/data/ReaderNoteRepository.kt)、[DAO](../app/src/main/java/com/lianwenqi/app/data/dao/ReaderNoteDao.kt)、[46→47 迁移](../app/src/main/java/com/lianwenqi/app/data/ReaderNoteMigration46To47.kt)。书、章、原文 UTF-16 起点和选文共同确定一条笔记。选文、前后文和备注合计最多 256 KiB（UTF-8）。删除章节或书籍会级联删除所属书签和笔记，两者均不随书籍复制、局域网同步或备份 ZIP 导出 |
| 普通 AI 对话 | `AiChatScreen` / `AiChatViewModel`：会话换绑、章节分组、回复版本、编辑重发、附件、日志与用量 | `ChatRepository` / `SendChatMessageUseCase`；上下文与会话前缀在 `ContextSnapshot` / `SessionPrefix` |
| 梗概/正文生成 | 章节编辑器侧边 AI 入口、`AiChatViewModel`；先收集输入，再按设置生成，正文由用户决定是否写入 | `ChapterGenerationService`、`GenerationPlan`、`GenerationPrompt`；普通 AI 与 Agent 工具复用生成服务 |
| 正文尾部衔接 | 普通 / 侧边 AI 的 `GenerationOptionsMenu` 控制开关并回显段数；`AiToolsScreen` 正文设置仅保留始终可用的左右段数控件；默认关闭、2 段，可选 1～20 | `ChapterTailContext` 按书籍卷章顺序取紧邻上一章末尾完整自然段，仅供了解前情，开篇按本章梗概和用户要求决定，不强制接续；`GenerationPlan` 快照设置；仅本轮正文临时资料与 `PromptLog.tailContext`，不写会话前缀或历史重放，不进入梗概子调用 |
| AI 导入工具 | `AiToolsScreen`、普通聊天导入预览：原生 `import_outline` / `import_chapters`，兼容旧标记文本 | `AiOutlineTool`、`AiOutlineImporter`、`AiChapterImporter`；同名大纲覆盖字段，同卷同名章节覆盖梗概 |
| 供应商/模型/提示词 | `SettingsScreen`、`ModelPromptDialogs`、`PromptLibrary`；模型绑定、每 Key 协议、模型参数与系统/快捷提示词 | `ConfigRepository` / `AiClient` / `AiModels` / `Reasoning`；支持 Chat Completions、Responses、Anthropic 协议分支；非流式选项开启时不限读/整次调用等待，完整正文读取期间可取消，连接与上传仍有限时（4.9.8） |
| 长期记忆 | `MemorySettingsScreen` / `MemoryProgressScreen`：按书籍增量向量化与检索，切换来源后重建 | `MemoryRepository`、`EmbeddingGateway`；远程 API 或本地 llama.cpp，排除当前章、限制每章配额并去重 |
| 文风档案/样本/标签 | `Style*Screen` / `Style*Ui`：分析/蒸馏模式选择、累计预览、阶段保存、失败批次手动跳过、暂停重试、档案编辑、书籍绑定、样本切片、全局/专属标签 | `StyleAnalysisService` / `StyleRequestBudget` 根据模型上下文在不超过 12,000 字的范围内抽样，失败后可用最多 4,000 字的短节选重试；`StyleDistillationPlanner` / `StyleDistillationService` 默认每批约 50,000 字并最终整理，长文请求失败可从该批起改为每批约 12,000 字，保留已成功或跳过的批次；`StyleDistillationTaskManager` / `TaskRepository` / `TaskEngine` 与 `background/style/` 的前台 Worker 管理单个持久任务、逐批检查点、跳过游标、暂停续跑和保存对账；阶段保存固定打开时的累计分析与覆盖范围，不中断 Worker，明确选择更新原档案或另存，更新通过事务核对档案快照并保留书籍绑定。临时样本位于私有 `no_backup/style_distillation/`，最终结果保存或放弃后清理，中途保存保留用于续跑；通知和文风中心任务卡可返回原任务，恢复失败提供重读或确认放弃。档案只保存校验后的分析和来源元数据，仍标记测试中 |
| 创作人格 V3 | [管理与四标签详情](../app/src/main/java/com/lianwenqi/app/creativepersona/ui/)：总览、画像、深层心理、六价值；修订启停、遗漏补做、分析确认弹窗中的外发预览与补充概要、反向多模型绑定 | [数据与历史](../app/src/main/java/com/lianwenqi/app/creativepersona/data/)、[四阶段与检查点](../app/src/main/java/com/lianwenqi/app/creativepersona/service/)、[后台代次控制](../app/src/main/java/com/lianwenqi/app/creativepersona/background/)；新导入原文的场景目标及上限均为 50,000 UTF-16 字符，章节与语义边界可能使场景更短；场景模型上下文不足时由 Token 预算进一步无损切分，已有档案保留原边界；处理版本4（产品 V3），自然语言输出，本地 JSON 保存独立画像和人格，V3自身不再修改Room45表结构。试演／对照、原文定位保留底层组件，当前无生产入口。详见 [V3 实现、调用表与验收](CREATIVE_PERSONA_V3_IMPLEMENTATION.md) |
| 模型人格档案与四范围 | 模型编辑器保留原下拉框；人格详情反向绑定，设置页总开关与梗概/正文/Agent聊天/普通聊天四项共享。未选择范围时无隐式回退 | `AiModel.creativePersonaProfileId`；`PersonaRouteResolver` 与 `ConfigRepository` 按实际模型和用途冻结一次，`INTERNAL` 永不注入；列表轻量可用提示，实际正文发送前分块读取并检验当前修订；绑定失效、待更新或预算不足时发送前提示，不静默裁剪或退回原预设 |
| 梗概标签标注模型 | `StyleSettingsScreen` 的标签页顶部 `SummaryTaggingModelCard`，按供应商分组选择已配模型或跟随当前写作模型（4.9.7） | `Prefs.summaryTaggingModelId` 为本机偏好，备份导出/导入排除；`StyleTaggingService.analyzeSummary` 独立请求使用该模型，正文和样本分析不受影响；显式模型失效不回退，既有有效标签复用保持 |
| 整卷梗概 | `VolumeCompressionUi` / `VolumeCompressionSettingsScreen`：按梗概/正文压缩、批次进度、取消、继续与候选确认；配置、进度和候选待确认使用 `CompressionDialogComponents` 的居中卡片、固定头尾及滚动正文（候选待确认样式于 4.9.7 统一） | `VolumeCompressionCoordinator` / `VolumeCompressionService` / `VolumeSummaryRepository`；候选、当前与归档分开 |
| 大纲同步 | `OutlineUpdateUi`：压缩后建议预览、逐字段编辑与冲突检查 | `OutlineDiffService` / `VolumeOutlineUpdateCoordinator`；按目标 ID、版本与指纹校验，删除保留确认 |
| 自动化 Agent | `agent/ui/`：独立会话、任务/计划历史、执行过程、参考资料、模型与写入确认 | `agent/` 下规划、执行、工具、规则、写入、恢复分层，详见下一节 |
| 响应式布局 | [WindowLayout](../app/src/main/java/com/lianwenqi/app/ui/WindowLayout.kt) 按窗口宽度与「自动适配／强制手机／强制平板」偏好决定侧轨、双栏和三栏；[AdaptivePanes](../app/src/main/java/com/lianwenqi/app/ui/screens/AdaptivePanes.kt) 提供设置分类菜单、布局选择与宽屏会话列表，[EditorCatalog](../app/src/main/java/com/lianwenqi/app/ui/screens/EditorCatalog.kt) 提供可停靠目录／大纲与拖动分隔条。阅读器在宽屏分页模式可用 `asSpreads` 并排显示两页 | `Prefs.layoutMode`（默认自动）；`ReaderSettings.twoPageSpreads`（默认开启，滚动阅读不合并）；`WindowLayoutTest`、`TabletWorkspaceUiTest` |
| 个性化与后台 | `PersonalizationSettings*` / `BackgroundRunningSettings*`：书架/聊天/Agent 独立背景、字体颜色、后台运行开关 | `Prefs` / `ShelfBackgroundStore`；`BackgroundRunningController` 与前台状态服务管理权限及请求保护 |
| 存储管理 | `StorageManagementScreen` / `StorageManagementUi` / `StorageManagementPresenter`：六类占用、估算、确认与结果反馈 | `StorageManagementService` / `data/storage/StorageRepository`；`filesDir/updates/` 完整 APK 与残片物理占用统一归临时文件；临时文件、导出/分享副本及更新残片无保留天数，完整 APK 须核对同应用包名/签名及实际 `versionCode <= 已安装版本`（含同版本安装后副本）才可手动清理，兼容早期缓存目录遗留更新包并采用相同核对规则，较新/无法解析/其他包或签名/正在使用的 APK 保留；附件 24 小时并复核引用，模型与索引维护互斥 |
| 备份、恢复、导出、说明书 | `DataBackupScreen` / `DataRecoveryScreen`：独立页面；备份可按分组筛选并多选书籍，逐项选择大纲、章节梗概、正文与卷梗概；恢复可选分区与书籍，同名书默认跳过，确认覆盖后会整本替换并删除原书的本机书签和笔记；另有 `BookExportDialog`、书架/编辑器分享、`ManualGuideScreen` | `BackupRestoreViewModel` / `BackupRepository` 保留旧格式兼容、内置封面配置与导入封面附件，书籍事务恢复与部分备份数据损失提醒；提示词库、系统设置可单独选择。`ExportUtil` / `ExportFileNames` / `FileUtil` 支持整本 TXT/Word/PDF 与大纲 JSON/标签 ZIP；`ManualSeeder` 按版本和内容签名导入 `assets/manual.txt` |
| 应用更新 | `CheckUpdateScreen`：检查版本、下载状态、权限引导与安装；更新内容支持长按选择及一键复制完整说明 | `update/`：唯一 WorkManager 任务、文件/ZIP/包名/签名校验，发布提供哈希时校验 SHA-256 |

4.9.2 的大纲多选入口与操作栏位于 `BookDetailOutlineSelectionUi`，批量事务在 `OutlineRepository`；书架与向量化进度通过 `PersistentGroupFilter` 和 `GroupFilterPreference` 分页保存筛选。`CheckUpdateScreen` 在下载成功入队后保留弹窗，后台下载收起后继续，右上角 X 显式取消并关闭，再次进入重新检查；下载时拦截被动关闭。`AuthorQqContactCard` 共用联系信息；`MainActivity`、`UpdateAnnouncementPolicy` / `UpdateAnnouncementStore` 与 `UpdateAnnouncementDialog` 负责升级后的一次性公告，全新安装不显示。

相关目录：[界面](../app/src/main/java/com/lianwenqi/app/ui/screens/)、[业务与存储](../app/src/main/java/com/lianwenqi/app/data/)、[模型服务](../app/src/main/java/com/lianwenqi/app/ai/)、[更新](../app/src/main/java/com/lianwenqi/app/update/)。

## 3. Agent 分层与执行链路

| 子目录 | 负责内容 | 主要入口 |
| --- | --- | --- |
| `agent/ui/` | 会话、任务与参考资料展示、动作回调、写入预览；不直接执行数据库业务写入 | `AgentChatScreen` / `AgentChatViewModel`；消息行在 `AgentMessageRow.kt`，过程及状态卡在 `AgentTaskStatusCards.kt`；运行状态映射在 `AgentActivityPresentation.kt`，节点时间线及工具详情在 `AgentActivityTimeline.kt` |
| `agent/model/`、`agent/planning/` | 能力、计划、工具调用模型；历史计划解析、校验、规范化及模型请求 | `AgentPlanner` / `AgentModelClient` / `AgentPlanParser` / `AgentPlanValidator` |
| `agent/context/` | 组装、估算、预算与压缩上下文，解析引用 | `AgentContextAssembler` / `AgentContextCompressor` / `AgentReferenceResolver` |
| `agent/data/` | 独立 `agent_*` 会话、任务、节点、事件、请求、租约、引用快照与写入操作记录 | `AgentSessionRepository` / `AgentTaskRepository` / 各专用 Repository |
| `agent/execution/` | 自动/历史计划执行、续跑决策、失败处理、工具循环和结果收口 | `AgentTaskRunner` / `AgentExecutionEngine` / `AgentExecutionResumePlanner` |
| `agent/tool/` | 工具注册、参数及权限校验、只读/生成/交互工具 | `AgentToolRegistry` / `AgentToolValidator` / `AgentToolExecutor`；`AgentPreviewTools` 提供正文、大纲、梗概预览 |
| `agent/preview/` | 本次生成结果的独立草稿及编辑；复用 `agent_message.CONTENT_PREVIEW`，不变更 Room schema；正文/梗概仅通过显式操作写入或清空章节；大纲通过「确认写入」将编辑后剩余条目追加到绑定书籍，并在同一 Room 事务保存草稿，按分类、标题、内容及两个标记精确去重 | `AgentContentPreview` / `AgentContentPreviewCodec` / `AgentPreviewRepository`；UI 在 `AgentContentPreviewUi`、`AgentChapterContentPreviewUi`、`AgentOutlinePreviewUi`，正文清空复用 `DeleteConfirmDialog`；按钮由 `AgentPreviewPlacement` 按任务挂在回复之后 |
| `agent/novel/` | 长文本检测、无损分批计划、批次提取检查点及增量写入；正文原样建章，人设/世界观同名合并 | `AgentNovelExtractionPlans` / `AgentNovelExtractionProcessor`；入口与多选面板在 `AgentChatViewModel` / `AgentNovelExtractionSheet` |
| `agent/write/` | 操作提议、预览、确认、版本检查、事务写入及中断恢复 | `AgentWriteTools` / `AgentWriteExecutionService` / `AgentWriteRecoveryService` |
| `agent/rules/` | 全局规则 CRUD、提示词注入及受控规则写入 | `AgentPreferenceRuleRepository` / `AgentPreferenceRuleTools` / `AgentPreferenceRuleWritePolicy` |
| `agent/background/` | 调度、后台执行、暂停/继续/取消、通知与恢复扫描 | `AgentTaskController` / `AgentTaskScheduler` / `AgentTaskWorker` / `AgentTaskRecoveryCoordinator` |

正文、大纲、梗概预览是三个独立工具，可在同一轮调用并挂在同一回复下同时展示。工具保存各自完整快照，只有打开的窗口使用单一选中状态；关闭一个预览不会移除其他入口。预览调用幂等键额外包含工具名和参数指纹，避免上游跨轮复用 `call_0` 时误用另一类草稿的结果；旧工具幂等键保持兼容。

长篇拆书使用应用生成的 `AgentPlan.novelExtraction` 来源清单及每步 `novelBatch` 范围，保留最多 2,000 批、每批最多 50,000 字符。上传文件合计超过 100,000 个非空白字符时主动询问；导入文件统一为小说原文，确认页提供最多8,000个UTF-16字符的独立拆书要求。新任务用 `AgentNovelRules` 按本次自定义要求、已启用全局规则和默认兜底编译分类、字段、必需字段与精确条目名单；`AgentNovelRuleRuntime` 冻结规则及来源指纹，支持初始公开设定、明确连续章节基准和分章检查点，规则变化时停止旧结果继续写入。`AgentNovelRuleApprovalGuard` 在写入前重查来源，等待确认期间新建同名条目会冲突。规则不扩大勾选范围或写入权限；含非空旧 `request` 或 `ruleSources` 的任务明确拒绝恢复与旧审批，要求新建，已保存内容保留；无这些旧来源的任务保留兼容检查点。完整原文独立落盘并校验 SHA-256，普通附件发送预算不影响拆书。专用计划解析跳过通用的 30 步规范化，逐批检查点先保存到节点输出，再按任务/节点/类别/条目索引形成稳定写入键。确认、拒绝或恢复优先读取该键关联的记录，不重算已决定的写入；正文与新章节快照同事务保存，写入事务内复核绑定书籍。同名同分类设定保留旧字段与事实并补充新值，内容超过上限明确失败，重复名称需先人工整理。普通聊天及其附件预算保留原行为。

新任务、编辑重发与重新生成走自动执行；保留 `PLAN` 历史任务与计划书，打开历史不自动运行。调用链可从 `AgentChatViewModel` 追到任务仓储，再由 Controller/Scheduler 安排 Worker/Runner。Runner/Engine 获取执行租约，组装上下文、调用模型及工具，并把节点、事件和结果写回 Room。恢复流程按持久状态和检查点处理，不把“页面重新打开”当作一项新任务。

恢复扫描只自动重排租约失效的 `RUNNING` 任务；暂停、等待确认和终态不会被自动绕过。中断写入会比较操作前后快照：可确认成功的补记结果，未写入或冲突的保留失败/冲突状态；无法可靠定位结果的新建/删除操作要求人工核对，不承诺全部自动恢复。模型请求结果不明会记录潜在重复请求风险，具体边界由 `AgentWriteRecoveryService`、`AgentTaskRunner` 和失败策略决定。

规则是**全局**的，不跟随书籍绑定；启用规则用于规划、执行及 Agent 章节生成工具。规则管理弹窗普通模式提供新建与完成，长按卡片进入多选，底部切换为删除、关闭与启用；关闭/启用分别固定将选中规则设为停用/启用，成功后清空选择并返回普通模式，失败保留选择供重试。全选左侧的“退出多选”仅清空选择并返回普通模式，保存中禁用。右上角及批量启停直接调用仓储，删除保留确认；卡片支持展开正文、编辑和复制原始正文。Agent 新建规则属于默认关闭的低风险写入；Agent 修改、删除、启用或关闭规则均是高风险，需要逐项确认。规则改动不提供绕过新确认的直接撤销。待确认小说写入同样由本地策略裁决，不能仅信任模型声明的风险级别。

本次整理只将已有展示函数移入两个同包文件；参数、函数体、默认值与回调保持不变，跨文件调用才使用 `internal`，专用辅助函数保持 `private`。

## 4. 数据与兼容边界

- **Room v48** 的迁移链为 1→…→48。47→48 新增大纲版本、分块内容和新书首次保存标记，旧书不会自动补造历史。46→47 新增独立的 `reader_note` 表及索引，保留原书签表中的摘录和备注。45→46 新增 `lan_identity` 和 `lan_baseline`，分别保存跨端 UUID 与按书籍、电脑书库隔离的逐条目指纹。39→40为断流草稿，40→41创建独立创作人格基础表，41→42归档并替换历史报告结构，42→43新增阅读书签，43→44增加全局规则名称，44→45为模型增加可空 `creativePersonaProfileId`，历史模型默认不绑定。创作人格 V3 使用处理版本4，`analysis_v3` 保存探索报告、修订、启用观点和覆盖，`writing_persona` 保留旧正文/人工稿并记录来源；历史及当前大报告按字节分块读取。创作人格 V3 本身未增加实体列或表，旧六维保留历史，升级不自动请求。数据库版本与App versionCode不同。
- **DataStore**：`Prefs` 保存显示、生成、上下文、模型选择及按书籍/会话分隔的 UI 偏好；ID 相关偏好与业务实体不混为同一种数据迁移。
- **作品备份**：`BackupPayload` 支持书籍内容、提示词库、系统设置与独立文风方案分区；文风方案可多选已分析结果、仅文风导出及逐项恢复，选择规则由 `BackupStyleSelection` 复用。旧清单文风也独立识别，按清单下标选择以兼容无原 ID 的档案；同名方案复用不覆盖，绑定依赖随所选书籍携带并重映射。书籍分区含当前与最近一个历史卷梗概。
- **不在作品备份内**：创作人格档案、原文与分析数据，供应商/模型配置、普通/Agent 会话与任务、Agent 规则和运行记录、向量、文风样本库与标签、未保存分析任务、背景图与导入字体。书籍导入封面图片会进入 ZIP；其他 DataStore 路径或 ID 不代表对应二进制文件或业务数据已经导出，设置过滤以 `Prefs.exportSettings` 为准。
- **事务范围**：书籍与文风恢复在同一个 Room 事务内；提示词与设置另行恢复，不应承诺四个分区全局原子回滚。Agent 最终回复/完成状态/完成事件由任务仓储事务保存，待确认写入另走写入服务。
- **候选与生效**：卷梗概候选在确认前不替换当前版本；过期标记不自动删除旧梗概。大纲同步按差异写入，不做整本重建。
- **原生与资源**：release 仅 arm64-v8a，debug 额外支持 x86_64；本地向量化需要初始化 `third_party/llama.cpp` 子模块并在 App 内下载模型。许可随字体/第三方源文件保留。

## 5. 测试导航

下表列出已有覆盖入口，**不表示本轮全部在设备上运行通过**。实际执行结果以 [验证记录](VALIDATION.md) 为准。

| 领域 | JVM 单元测试（`app/src/test/java/`） | 设备/集成测试（`app/src/androidTest/java/`） |
| --- | --- | --- |
| 聊天与生成 | `ai/` 的协议、缓存、工具调用、生成与提示词；`data/SendChatMessageUseCaseTest`、会话前缀测试 | `ui/screens/Chat*`、`AiChatBook*`、`AiChatChapterRenameTest` |
| 目录/大纲/编辑 | 文本、标题、卷来源与选择逻辑 | `BookDetail*UiTest`、`ChapterEditor*UiTest`、`VolumeDeletionTest` |
| 记忆与文风 | `MemoryRepositoryTest`、`EmbeddingClientTest`、`data/style/` | `MemoryIncrementalVectorizeTest`、`Style*Test`、`data/style/` |
| 分卷压缩/大纲同步 | `data/volume/` 的切片、规划、阶段、用量、差异及选择测试 | `VolumeSummary*Test`、`BookDetailSummaryManagementUiTest`、`BookDetailOutlineDiffManagementUiTest` |
| Agent | `agent/` 的上下文、规划、执行策略、恢复规划、工具、规则、写入策略和 UI diff | `agent/` 的仓储、运行/恢复/写入、引用与 Compose UI；跨进程 Seed/Verify 用例需配套运行 |
| 数据升级/备份/配置 | `PromptBackupCompatTest`、`StyleProfileRulesTest` | `data/` 的 Agent/文风/整卷迁移、模型绑定、Key 协议、文风备份恢复 |
| 阅读笔记 | `ReaderNoteTextCapacityTest`、`ReaderNoteEditorTest`、`ReaderNotePositionTest` | `ReaderNoteMigrationTest`、`ReaderNoteRepositoryTest`、`ReaderNoteDrawingUiTest`、`ReaderNoteEditorUiTest`、`ReaderNoteListUiTest`、`ReaderNoteScreenUiTest` |
| 选文返回和阅读位置 | `ReaderBookmarkPositionTest` | `ReaderSelectionReturnUiTest`、`ReaderPageReflowUiTest`、`ReaderTextSelectionUiTest`、`ReaderBookmarkScrollBoundaryUiTest` |
| 阅读器/更新/后台 | `PageCurlMeshTest`、`ReaderFontCmapTest`、`update/`、`background/` | 翻页组件、字体/音量键、阅读面板、APK 校验、后台开关与更新调度 |

测试目录：[JVM](../app/src/test/java/)、[设备与集成](../app/src/androidTest/java/)。不连接外部供应商时，真实缓存探测 `CacheHitProbeTest` 需要跳过；不要在文档整理中填入真实 API Key。

## 6. 当前工作区与维护范围

整理开始时已有 13 个未提交文件，包含大纲展开持久化、按书籍记住最近章节、Agent 全部折叠/展开、独立背景、任务恢复及回复事务改进。本次保留这些功能改动，将它们从 v4.9.0 发布记录分离到“未发布”。

本次新增的整理内容是：展示组件提取、文档导航与实现索引、过时使用说明校正、原根目录两份历史文本归档，以及当前工作区的独立验证记录。编译时发现 `Prefs.markDetailOpened` 同名重复，移除旧实现，保留按书籍记录及兼容旧键的新实现。应用版本、数据库结构、依赖版本和路由不因此变更。

仍需按独立需求处理的事项：大型 ViewModel/页面可继续按职责逐步提取；文风功能仍处于测试阶段；设备上的进程中断/重启、系统权限、真实供应商及安装升级不能用源码阅读或 JVM 通过替代。历史设计与验证资料保留，位置见 [文档目录](README.md)。
