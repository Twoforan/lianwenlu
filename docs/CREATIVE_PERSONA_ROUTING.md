# 创作人格 V3：用途路由与最终请求调用表

4.9.9 收录本次用途路由重构；开发起点为 `6d7c2d9`（当时 `4.9.8 / 114`、Room 45）。人格由实际请求的模型和用途决定。`SUMMARY`、`BODY`、`AGENT_CHAT`、`CHAT` 对应全局四项选择；省略用途、未知持久化值和其他任务统一为 `INTERNAL`。聊天里自由输入“写梗概”仍是聊天，不分析用户文字猜用途。

## 偏好与兼容

[Prefs](../app/src/main/java/com/lianwenqi/app/data/Prefs.kt) 提供 `personaPreferences: Flow<PersonaPreferences>`、`initializePersonaPreferences(existingUser)`、`setPersonaEnabled`、`setPersonaScope`、`setPersonaCompileTargetChars`、`acknowledgePersonaReview`。

[PersonaPreferences](../app/src/main/java/com/lianwenqi/app/data/PersonaPreferences.kt) 沿用 `settings` DataStore：默认总开关开，梗概、正文、普通聊天开，Agent 关；编译目标默认 2250 字，`null` 为不设目标。关闭总开关保留四项选择，全不选无隐式回退。应用启动仅初始化一次，检测已有模型或既有使用记录的安装时设置一次复核提示，不自动请求、重编译或覆盖旧档案。

本次 V3 相对开发起点不新增 Room 表，仍为 Room 45。正式 `v4.9.8`（`4b91b71`）为 Room 39，升级至 4.9.9 会执行 `AppDatabase` 已注册的 39→45 显式迁移，不能表述为正式版升级没有迁移。旧 `writing_persona` 的生成稿和人工稿仍由 `CreativePersonaWritingPersona.currentText` 读取，优先人工稿；观点变动导致正文待更新或正文为草稿时不再注入，启用范围的已绑定请求会在发送前报错。模型选择器使用轻量投影，只说明是否存在扮演版本，不把全部报告加载为候选标签；实际发送前重新校验当前正文。

## 当前用户入口

设置 → 通用 → 创作人格分析；首页右上角齿轮进入总开关、四范围与目标长度设置。档案详情实际为“总览／画像／深层心理／六价值”四标签，最终创作人格、历史和模型绑定位于总览；模型编辑器也可选择人格档案。没有独立“作品依据”或“人格扮演”标签。

开始/重新分析确认弹窗中的“预览发送内容”可逐场景预览实际外发输入，并填写/修改非露骨概要。当前 UI 启动与预览使用自动抽象，补充概要保存为 `supplements`，没有仅发送已确认摘要的模式选择器。底层 `CONFIRMED_SUMMARY` 兼容限制仍保留，继续/恢复旧任务不静默扩大外发范围；明确确认新分析后才切回自动抽象。试演/对照、来源跳转、作品依据浏览和原文定位未接入当前生产页面，不作为 4.9.9 已可用入口。

## 决策与冻结

[PersonaRouting](../app/src/main/java/com/lianwenqi/app/ai/PersonaRouting.kt) 的 `PersonaRouteResolver` 依次判断用途、总开关、范围、实际模型绑定、当前有效正文。`INTERNAL` 连偏好都不读取；总开关或范围关闭时不读取模型绑定和人格大文本。

[ConfigRepository](../app/src/main/java/com/lianwenqi/app/data/ConfigRepository.kt) 在 `prepareRequest(modelId, request)` 冻结模型名、采样参数、系统词和路由元数据，标记 `systemPromptResolved=true`。`sendToModel` 对已解析快照不重新注入。新请求重新读取全局设置、模型绑定和当前正文。同一个逻辑请求内的 SSE、无 SSE 降级、底层重试和抗截断续写继续使用原端点；没有按轮隐式人格编译调用。

模型预设或任务规则形成后，只追加一段带边界的人格正文。边界明确限制人格仅影响创作选择和交流立场，保留用户事实、禁用桥段、任务格式与工具权限。Agent 使用独立系统词，不继承普通模型预设。

`PersonaRouteInfo` 只含用途、状态、档案 ID、正文摘要哈希、长度和可操作原因。人格正文不加入聊天历史、工具参数或长期记忆。聊天日志、生成日志及 Agent 生成工具结果中的请求快照统一经过 `redactForLog`，人格块替换为用途/状态/版本/长度，不进入后续 Agent 上下文；其他提示内容保持原样。实际发包及当轮冻结请求保留完整正文，正文可在档案总览的“最终创作人格”卡片查看。

未绑定、总开关关闭或范围关闭时，正常使用原任务请求。对应范围启用且已绑定，但目标档案缺失、正文缺失、草稿或待更新时，配置预览可返回原预设，真正准备/发送前会返回可读的配置错误；不会静默按原预设发送。用户可到档案总览更新最终创作人格，或关闭本范围、解除绑定后继续。已知模型窗口不足时也在传输前阻止请求，提示缩短正文/输入或关闭范围；不静默裁掉人格和任务规则。窗口未知时沿用既有预算策略。

## 调用表

所有业务最终通过既有 `AiClient.chat`；系统字段仍由 Chat Completions、Responses、Anthropic Messages 各自的协议构造器编码。

| 实际入口与操作 | 用途与模型 | 解析/冻结点 | 最终发送路径 | 对应验证 |
| --- | --- | --- | --- | --- |
| 导航栏普通 AI、章节侧边栏；发送、重新生成、编辑重发、继续 | `CHAT`；本次选定模型 | [SendChatMessageUseCase](../app/src/main/java/com/lianwenqi/app/data/SendChatMessageUseCase.kt) 在发包前调用 `ConfigRepository.prepareRequest` | `ConfigRepository.sendToModel` → `AiClient.chat` | [SendChatMessageUseCaseTest](../app/src/test/java/com/lianwenqi/app/data/SendChatMessageUseCaseTest.kt)、[矩阵测试](../app/src/test/java/com/lianwenqi/app/ai/PersonaRoutingRequestMatrixTest.kt)、[Config Android 集成测试](../app/src/androidTest/java/com/lianwenqi/app/data/ConfigCreativePersonaPromptTest.kt) |
| 点击生成梗概、候选重生成 | `SUMMARY`；本步实际选定模型 | [AiChatViewModel](../app/src/main/java/com/lianwenqi/app/ui/screens/AiChatViewModel.kt) 明示用途 → [ChapterGenerationService](../app/src/main/java/com/lianwenqi/app/ai/ChapterGenerationService.kt) → 应用注入的 `prepareRequest` | `ConfigRepository.sendToModel` → `AiClient.chat` | [共享生成测试](../app/src/test/java/com/lianwenqi/app/ai/ChapterGenerationServiceTest.kt)、[矩阵测试](../app/src/test/java/com/lianwenqi/app/ai/PersonaRoutingRequestMatrixTest.kt) |
| 生成正文、续写、从梗概生成正文、正文候选重生成 | `BODY`；本步实际选定模型 | 同一共享生成服务；在请求冻结前明确 `BODY` | 同上 | 同上；断言梗概/正文模型不同，分别使用甲/乙人格 |
| 先梗概再正文 | 第一请求 `SUMMARY`，第二请求 `BODY` | 两次独立准备，不继承上一阶段人格 | 两次独立生成请求 | [矩阵测试](../app/src/test/java/com/lianwenqi/app/ai/PersonaRoutingRequestMatrixTest.kt) 的逐步模型与冻结用例 |
| Agent 自动模式自然交流、构思、建议；只读工具循环中的创作判断和自然语言答复 | `AGENT_CHAT`；实际任务模型 | [AgentExecutionEngine](../app/src/main/java/com/lianwenqi/app/agent/execution/AgentExecutionEngine.kt) 明示用途；[AgentModelClient](../app/src/main/java/com/lianwenqi/app/agent/planning/AgentModelClient.kt) 单独解析人格，并清空普通模型预设 | 应用注入的 Agent invoke / invokeWithTools / invokeWithToolsStreaming → `AiClient.chat` | [矩阵测试](../app/src/test/java/com/lianwenqi/app/ai/PersonaRoutingRequestMatrixTest.kt)：独立系统词、工具定义不变、边界只约束自然交流 |
| Agent 计划生成、JSON 修复、批量步骤拆分；计划执行；审批/写入确认之后、恢复执行、格式纠正 | `INTERNAL` | [AgentPlanner](../app/src/main/java/com/lianwenqi/app/agent/planning/AgentPlanner.kt) 显式传入；执行引擎在程序阶段边界切回内部用途 | AgentModelClient → `AiClient.chat` | [矩阵测试](../app/src/test/java/com/lianwenqi/app/ai/PersonaRoutingRequestMatrixTest.kt)：计划及协议修复不读取人格 |
| Agent 上下文压缩 | `INTERNAL`；实际压缩请求模型 | [AgentContextCompressor](../app/src/main/java/com/lianwenqi/app/agent/context/AgentContextCompressor.kt) 显式传入；人格不保存在被压缩的 turns 中 | AgentModelClient.complete → `AiClient.chat` | [矩阵测试](../app/src/test/java/com/lianwenqi/app/ai/PersonaRoutingRequestMatrixTest.kt) |
| Agent `generate_chapter_synopsis` | `SUMMARY`；任务模型 | [AgentGenerationTools](../app/src/main/java/com/lianwenqi/app/agent/tool/AgentGenerationTools.kt) → `generateSynopsis` 自动声明用途；不接收 Agent 系统词 | 共享生成服务 → ConfigRepository → AiClient | 共享生成与矩阵测试；实际工具调用仍沿用原权限和保存流程 |
| Agent `generate_chapter_content` | `BODY`；独立正文模型，缺省跟随任务模型 | 同上，经 `generateContent` 声明用途 | 同上 | 同上 |
| 手动导入/自由文本转标记；工具参数协议转换 | `INTERNAL`；当前模型 | 已有转换系统词使用 resolved 快照，未指定业务用途 | ConfigRepository → AiClient | 默认内部用途用例及原导入测试 |
| 文风分析、文风蒸馏、文风标签；整卷压缩、大纲差异；人格分析自身/汇总/编译 | `INTERNAL` | 无用途的 `endpointFor(modelId)` 默认内部；各服务保留自己的任务系统词 | 各原服务 → AiClient | 默认内部用途、原领域测试；此路由改动不额外调用分析模型 |
| 工具箱取名等未纳入四范围的任务、测试连接、向量化 | `INTERNAL` | AiRequest 默认内部，或使用独立专用客户端 | 原内部路径 | 未知用途/默认用途用例；无新增高级范围 |
| 试演/对照底层组件（当前无用户入口） | 专用隔离路径，不通过普通用途越过全局范围 | [PersonaTrialService](../app/src/main/java/com/lianwenqi/app/creativepersona/service/PersonaTrialService.kt) 可从内部端点取基础模型后显式构建分支；当前生产页面未调用该服务或试演 UI/会话组件 | 组件内部可调用 AiClient，不改真实绑定或全局偏好；不列为当前可达生产发送 | 保留试演模块组件测试；本路由矩阵只验证基础端点不会隐式带入绑定人格，不证明试演入口已接通 |

## 测试范围与结果记录

[PersonaRoutingRequestMatrixTest](../app/src/test/java/com/lianwenqi/app/ai/PersonaRoutingRequestMatrixTest.kt) 用合成人格、独立真假值表和 OkHttp 应用拦截器检查最终 JSON。拦截器不调用 `proceed`，不打开 socket、不访问供应商。覆盖：

- 四范围 16 组合 × 总开关两态 × 绑定两态 × 五用途，共 320 个最终请求；人格哨兵出现次数恰好 0 或 1，任务规则与模型预设保留。
- 三种协议 × 流式/非流式，共六种编码；工具定义保留、无原作/依据哨兵、一次注入。
- 同一共享生成服务分别生成梗概和正文，使用不同模型绑定，准备后的请求不受中途偏好/正文变化影响，下一新请求读取最新偏好。
- Agent 自然讨论携带受限人格，保持独立系统词；计划、计划修复、压缩不携带人格或普通模型预设。
- OFF/INTERNAL 不访问绑定或大文本；未知用途缺省内部。
- 两个 Agent 生成工具使用不同模型；实际 SSE HTTP 含各自人格，返回的工具结果及 `updateToolExecutionResult` 记录均只含人格元数据，普通任务提示保留。嵌套或不完整的人格分隔符不会导致正文残留在日志中。
- 无效绑定、已知窗口过小时发送前失败，无静默裁剪；明确关闭范围后可发送基线请求。

[PersonaPreferencesTest](../app/src/test/java/com/lianwenqi/app/data/PersonaPreferencesTest.kt) 检查新装/旧用户默认、一次复核、关闭总开关保留选择、全空无回退，以及真实临时 DataStore 关闭并重新打开后保留范围与空编译目标。

[ConfigCreativePersonaPromptTest](../app/src/androidTest/java/com/lianwenqi/app/data/ConfigCreativePersonaPromptTest.kt) 使用临时 Room 数据库，显式验证聊天用途、无用途端点内部默认、人工稿/大报告、多模型绑定、实时编辑和轻量候选列表，并验证真实 ConfigRepository 的无效绑定准备/发送在传输前失败。仅编译通过不能代替设备运行结果；2026-12-12 V3 实现时的定向设备与源码验证记录保留在 [V3 实现与验收](CREATIVE_PERSONA_V3_IMPLEMENTATION.md)，并保留其真实供应商、正式设备覆盖安装等未验证边界。

本次 4.9.9 文档入口核对不运行 Gradle 或设备测试；发布验证由主会话统一执行，最终运行数和设备实测范围记录在 [VALIDATION](VALIDATION.md)。此文档中的“覆盖”指已实现的断言，不预先宣称当前版本通过或入口已接通；组件断言不替代生产入口核对。
