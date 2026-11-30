# 计划书：导航栏 AI 与导入工具拆分（工具调用版）

> 状态：历史方案归档；当前实现与功能说明以仓库源码及 README 为准
> 涉及模块：AI 客户端（工具调用）、AI 聊天（导航栏）、设置-AI 工具页、导入解析
> 目标版本：v4.5.0（待定）

## 1. 背景

现在「AI 工具」是**提示词约束型**：勾选后把固定格式要求塞进请求前缀，模型被迫输出 `<<<AI_OUTLINE_JSON_V1>>>` / `<<<AI_CHAPTER_JSON_V1>>>` 标记块，回答被格式污染，解析失败（畸形 JSON）时体验差。

现状代码路径：

| 环节 | 位置 | 行为 |
| --- | --- | --- |
| 工具定义 | [AiOutlineTool.kt](../../app/src/main/java/com/lianwenqi/app/util/AiOutlineTool.kt#L19-L30) | `写入大纲工具`、`章节梗概导入` |
| 格式提示词 | [AiOutlineTool.kt](../../app/src/main/java/com/lianwenqi/app/util/AiOutlineTool.kt#L39-L58)、[L140-L162](../../app/src/main/java/com/lianwenqi/app/util/AiOutlineTool.kt#L140-L162) | 两个标记格式 |
| 注入请求 | [GenerationPrompt.kt](../../app/src/main/java/com/lianwenqi/app/ai/GenerationPrompt.kt#L44-L54) | 勾选时把提示词插进前缀（聊天 / 生成共用） |
| 回答解析 | [SendChatMessageUseCase.kt](../../app/src/main/java/com/lianwenqi/app/data/SendChatMessageUseCase.kt#L291-L309) | 按标记解析并上报导入事件 |
| 自动弹窗 | [AiChatScreen.kt](../../app/src/main/java/com/lianwenqi/app/ui/screens/AiChatScreen.kt#L653-L691) | 回答结束后按队列弹导入确认框 |
| 工具多选 | [AiChatScreen.kt](../../app/src/main/java/com/lianwenqi/app/ui/screens/AiChatScreen.kt#L642-L651) | 导航栏 AI 页勾选工具 |
| 设置页 | [AiToolsScreen.kt](../../app/src/main/java/com/lianwenqi/app/ui/screens/AiToolsScreen.kt#L244-L410) | 启用开关、复制提示词、粘贴导入 |
| 模型客户端 | [AiClient.kt](../../app/src/main/java/com/lianwenqi/app/ai/AiClient.kt) | 目前只发 `messages`，不支持 tools |

## 2. 已确认的需求决策

| 决策点 | 结论 |
| --- | --- |
| 提取方式 | **原生工具调用（function calling）**，结构化数据直接放在工具参数里，正文正常输出，不再二次请求 |
| 触发方式 | 勾选 AI 工具后，由模型自行判断本轮是否调用导入工具；调用即代表“要导入” |
| 界面表现 | 模型判定命中（发起工具调用）后**直接弹导入确认框**（预览条目 + 选目标书 + 取消/确认），确认后自动写入 |
| 设置页形态 | **仅改名**，保留现有结构（启用开关 / 复制提示词 / 粘贴导入）；「章节梗概导入工具」→「批量写入章节梗概工具」 |
| 旧格式兼容 | 继续识别 `<<<AI_..._JSON_V1>>>`（粘贴文本、回答自带标记） |
| 不支持工具调用时 | 降级为手动导入：回答操作栏保留「导入」按钮，点击后用旧标记提示词做一次二次解析，再走预览确认 |

## 3. 目标交互

### 3.1 导航栏 AI（勾选工具后）

1. 用户正常对话；请求里附带工具定义（`import_outline` / `import_chapters`），**不再附带格式提示词**。
2. 模型照常输出自然语言；若它认为本轮内容适合导入，会在回答同时发起工具调用，参数即结构化数据。
3. 应用在流式过程中单独累积工具调用（不混进正文），回答结束后：
   - 有工具调用 → 直接弹出导入确认框：
     - 预览将写入的条目（大纲：标签 + 名称 + 字段；章节：分卷 + 章节名 + 梗概摘要），默认全选；
     - 选择目标书籍（复用现有书籍选择 / 现场新建）；
     - 确认 → 调用现有 `confirmOutlineImport` / `confirmChapterImport` 落库，并提示结果统计；
     - 取消 → 不写入，回答保留。
   - 无工具调用 → 回答照常展示，不弹窗。
4. 回答操作栏新增「导入」按钮（仅导航栏 AI、且勾选了工具时显示）：
   - 正常路径：手动触发一次二次解析（把该条回答发给当前模型，用旧标记提示词转换），再弹预览确认；
   - 用于模型不支持工具调用 / 工具调用失败时的降级。

### 3.2 设置页「AI 工具」

- 卡片「章节梗概导入工具」改名为 **「批量写入章节梗概」**；「写入大纲工具」名称不变。
- 保留：启用开关、复制工具提示词、粘贴导入。
- 「复制工具提示词」内容改为**工具定义说明**（工具名 + 用途 + 参数 JSON Schema），供外部 AI 使用；旧标记格式说明保留在文末作为兼容提示。
- 粘贴导入：粘贴自由文本或旧标记文本 → 解析/二次提取 → 预览 → 批量写入（同名章节覆盖、同标签同名大纲条目覆盖规则不变）。

## 4. 技术方案

### 4.1 AI 客户端支持工具调用（核心）

新增/调整（`ai/` 包）：

```kotlin
data class AiToolSpec(
    val name: String,
    val description: String,
    /** JSON Schema 字符串，直接透传给供应商 */
    val parametersJson: String
)

data class AiToolCall(val id: String, val name: String, val arguments: String)

data class AiRequest(
    // ...现有字段
    val tools: List<AiToolSpec> = emptyList()
)

data class AiResult(
    // ...现有字段
    val toolCalls: List<AiToolCall> = emptyList()
)
```

按接口类型分别适配：

| apiType | 请求 | 非流式响应 | 流式响应 |
| --- | --- | --- | --- |
| CHAT_COMPLETIONS | `tools:[{type:"function",function:{name,description,parameters}}]` | `choices[0].message.tool_calls[]`（arguments 为 JSON 字符串） | `delta.tool_calls[]` 按 `index` 累积 id/name/arguments |
| RESPONSES | `tools:[{type:"function",name,description,parameters}]` | `output[]` 中 `type=="function_call"` 的 item | `response.output_item.added` + `response.function_call_arguments.delta/done` |
| ANTHROPIC_MESSAGES | `tools:[{name,description,input_schema}]` | `content[]` 中 `type=="tool_use"` | `content_block_start`(tool_use) + `input_json_delta` 累积 |

注意点：
- 流式解析时工具调用参数是分片到达的，必须按索引累积、结束后再解析 JSON；**绝不能把工具参数写进正文或思考内容**。
- `finish_reason` 为 `tool_calls` / `tool_use` / `stop_reason=="tool_use"` 时表示本轮以工具调用结束。
- 供应商不认识 `tools` 字段时可能直接报 400：捕获该错误后**自动重试一次不带 tools 的请求**，成功后提示“当前模型不支持工具调用，可点回答上的『导入』手动导入”，并记住该模型不支持（本次会话内）。

### 4.2 工具定义

在 `util/AiOutlineTool.kt` 增加：

- `AI_TOOL_IMPORT_OUTLINE_NAME = "import_outline"`，参数 schema 与现有大纲标记 JSON 一致：
  `{ "blocks": [ { "type": string, "name": string, "fields": [ { "key": string, "value": string } ] } ] }`
- `AI_TOOL_IMPORT_CHAPTER_NAME = "import_chapters"`，参数 schema 与现有章节标记 JSON 一致：
  `{ "chapters": [ { "volume": string, "chapterName": string, "summary": string, "order": integer } ] }`
- description 中明确：
  - “回答请照常输出自然语言，不要因为本工具把回答改写成 JSON”；
  - “仅当本轮内容确实包含可写入的人设/世界观（或章节名+梗概）时调用”；
  - 字段名不要含特殊符号，值中的引号/换行按 JSON 转义。

保留旧的 `AI_OUTLINE_TOOL_PROMPT` / `AI_CHAPTER_TOOL_PROMPT` 仅用于：复制给外部 AI、手动导入的二次解析、旧标记兼容解析。

### 4.3 请求组装

- `SendChatRequest` 增加 `tools: List<AiToolSpec>`（或保留布尔开关，由 UseCase 映射为工具定义）。
- [SendChatMessageUseCase.kt](../../app/src/main/java/com/lianwenqi/app/data/SendChatMessageUseCase.kt) 组装时：
  - 工具定义仅聊天路径携带，且仅在「导航栏 AI + 勾选工具 + 设置启用」时携带；
  - `buildGenerationPrefixTurns` 的 `writeOutlineTool` / `chapterImportTool` 参数移除，不再注入任何工具提示词；
  - 生成正文/梗概路径不携带 tools。
- 工具调用结果的处理：
  1. 优先解析 `result.toolCalls` → 转成 `AiOutlineBlock` / `AiChapterBlock` → 发 `OutlineBlocksReady` / `ChapterBlocksReady`；
  2. 无工具调用时，保留旧标记解析（兼容历史或模型自行输出标记）；
  3. 调用参数 JSON 畸形 → 发 `Error("AI 返回的导入数据格式有误，可在回答上点『导入』重试")`，正文仍正常展示。

### 4.4 UI

- 复用现有 `PendingImport` 队列与 `ImportConfirmDialog`（[AiChatScreen.kt](../../app/src/main/java/com/lianwenqi/app/ui/screens/AiChatScreen.kt#L653-L691)）：工具调用命中后入队 → 自动弹窗。
- `ImportConfirmDialog` 增补：条目预览列表（可取消勾选）+ 覆盖项标注（同名章节 / 同标签同名大纲）。
- 回答操作栏新增「导入」按钮：
  - 仅在主导航 AI 页面、且至少勾选一个工具时显示；
  - 点击 → 弹「选择导入类型（大纲 / 章节梗概）」→ 二次解析（旧标记提示词，一次性请求，不进历史）→ 预览确认；
  - 解析中显示 loading，失败给出可重试提示。
- 侧边 AI（`enableAiTools=false`）不变，不出现导入按钮。

### 4.5 设置页

- [AiToolsScreen.kt](../../app/src/main/java/com/lianwenqi/app/ui/screens/AiToolsScreen.kt#L244-L410)：
  - 第二张卡片标题改「批量写入章节梗概」，副标题改为“把 AI 生成的章节名与梗概批量写入书籍分卷与章节”；
  - 「复制工具提示词」改为复制工具定义说明（含参数 Schema）；
  - 粘贴导入流程不变，解析器同时支持旧标记与自由文本（自由文本走二次提取）。
- `AI_TOOLS` 显示名同步修改（[AiOutlineTool.kt](../../app/src/main/java/com/lianwenqi/app/util/AiOutlineTool.kt#L19-L30)）。
- 启用开关语义改为“是否在导航栏 AI 请求中提供该工具”，保留原数据结构，无需迁移。

## 5. 分阶段实施

| 阶段 | 内容 | 验收 |
| --- | --- | --- |
| P1 | AiClient 三种接口的 tools 请求 + 工具调用解析（含流式累积），单测覆盖 JSON 样例 | 单测通过；抓包确认请求含 tools |
| P2 | 工具定义与请求组装；移除工具提示词注入 | 「本轮提示词」日志里不再有格式要求，正文正常 |
| P3 | 工具调用 → 自动弹导入预览 → 落库；操作栏「导入」降级路径 | 模拟器实测大纲 / 章节两种导入 |
| P4 | 设置页改名、复制提示词内容、粘贴导入支持自由文本 | 设置页可独立批量写入 |
| P5 | 兼容旧标记、失败重试、文档与版本发布 | CHANGELOG + 说明书 + Release |

## 6. 风险与规避

1. **各供应商工具调用差异大**：分接口实现 + JSON 样例单测；不支持的模型自动重试无 tools 请求并提示手动导入。
2. **部分模型仍可能把 JSON 写进正文**：工具 description 明确“正文照常输出”；如果正文里出现工具参数，UI 不特殊处理（用户可照常阅读）。
3. **流式工具参数分片**：单独累积缓冲、结束才解析；解析失败不阻塞正文展示。
4. **前缀缓存**：移除工具提示词后首次请求缓存未命中，一次性影响。
5. **重复导入**：同一回答重复点导入按现有规则覆盖（章节覆盖梗概、大纲同标签同名覆盖），预览中会标注。
6. **DeepSeek / 千问等是否支持 tools**：需要在实机上验证；不支持即走降级路径。

## 7. 验收标准

- 导航栏 AI 勾选工具后，正常提问，回答是自然语言，不含标记块。
- 当内容适合导入时，回答结束自动弹出导入确认框；确认后数据正确落库（分卷/章节顺序、梗概、大纲字段）。
- 模型不支持工具调用时，回答操作栏「导入」可用，点击后能解析并写入。
- 设置页「批量写入章节梗概」可独立粘贴自由文本并批量写入。
- 旧标记文本仍可导入；侧边 AI 行为不变；生成正文/梗概流程不受影响。
