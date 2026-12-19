# 炼文炉基础配色清单与统一色板

**状态 · 2026-12-17**　Android 和 Windows 直接引用同一份 [UiPalette.kt](../../shared-ui/src/main/kotlin/com/lianwenqi/theme/UiPalette.kt)，分别由 [Compose](../../app/src/main/java/com/lianwenqi/app/ui/theme/Color.kt) 和 [Swing](../../desktop/src/main/kotlin/com/lianwenqi/desktop/ShelfUi.kt) 转换成界面颜色。Android 可在「设置 → 主题」切换配色。Windows 继续使用默认色板。

## 手机主题色

下表每格依次列出主色 `accent`、主色上的文字或图标 `onAccent`、选中底色 `accentSoft`。其余九种颜色仍取自共用色板。

| 名称 | 日间 | 夜间 |
| --- | --- | --- |
| 紫藤（默认） | `#6658E8` `#FFFFFF` `#F6F4FF` | `#9F94FF` `#21194B` `#29273A` |
| 闲云 | `#2369B4` `#FFFFFF` `#EEF6FF` | `#87C1FF` `#0A2C52` `#202E42` |
| 苍松 | `#13745B` `#FFFFFF` `#EAF8F2` | `#73D6B1` `#0C382E` `#1D332E` |
| 烘炉 | `#B7471D` `#FFFFFF` `#FFF2E9` | `#FF9F73` `#481D0A` `#3D2822` |
| 金桂 | `#92600B` `#FFFFFF` `#FFF6DE` | `#F2C268` `#402B08` `#382F21` |
| 海棠 | `#B33967` `#FFFFFF` `#FFF0F5` | `#FF98B9` `#4D142D` `#3B2432` |

主题选择使用独立的 DataStore 键 `theme_accent_id`。缺失或无法识别时回退到紫藤。日夜切换与书架共用 `night_mode`，不会改写主题或三处背景图。[配色测试](../../app/src/test/java/com/lianwenqi/app/ui/theme/AppPaletteTest.kt) 检查主色在页面、卡片及选中底色上的对比度，以及实心按钮上的字色对比度，最低为 4.5∶1。

## 统一前的配色记录

以下两张表记录改造前的源代码，便于追溯旧颜色。实际使用的颜色见[两端共用的默认色板](#两端共用的默认色板)。

下表按用途列出主要色值。标为“固定”的值来自组件直接指定的颜色，未见该处提供独立的夜间值。一个页面可能同时使用全局主题和局部色板。

### Android

| 界面或用途 | 日间 | 夜间 | 来源与差异 |
| --- | --- | --- | --- |
| Material 主色 | `#3F51B5` | `#B3C0FF` | [主题入口](../../app/src/main/java/com/lianwenqi/app/ui/theme/Theme.kt)中未单独指定颜色的主控件使用这组靛蓝 |
| Material 辅色、第三色 | `#5B5D72`、`#00796B` | `#C5C6D6`、`#9CD6D2` | [全局色值](../../app/src/main/java/com/lianwenqi/app/ui/theme/Color.kt)中的灰靛与青绿 |
| Material 页面和表面 | `#FAF9F7` | `#16171A` | 全局背景与表面同色，局部页面另分底色和卡片 |
| 书架页面、卡片 | `#F5F6FA`、`#FFFFFF` | `#17161C`、`#201F28` | [书架](../../app/src/main/java/com/lianwenqi/app/ui/screens/BookshelfScreen.kt)与 Windows 书架一致 |
| 书架强调、置顶文字 | `#6658E8`、`#6658E8` | `#8677F0`、`#9F94FF` | 夜间填充与文字已经区分 |
| 书架主文字、次文字 | `#000000`、`#939BAD` | `#F2EFF7`、`#9C97A8` | 书架卡片描边为 `#EAECF2` / `#2E2C38` |
| 设置、文风、创作人格 | `#6658E8`、`#F0EFFF` | `#9F94FF`、`#302A4D` | [文风与人格共用色板](../../app/src/main/java/com/lianwenqi/app/ui/screens/StyleSettingsScreen.kt)的强调色与选中底色，标题为 `#202133` / `#F2EFF7` |
| 目录、阅读菜单强调色 | `#6658E8` | `#9F94FF` | [阅读菜单](../../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderChrome.kt)与阅读正文分开取色 |
| 搜索、Agent 历史、模型弹窗强调色 | `#6658E8` | `#B0A7FF` | [模型提示词弹窗](../../app/src/main/java/com/lianwenqi/app/ui/screens/ModelPromptDialogs.kt)的按钮前景为白色 / `#231A54` |
| 操作渐变 | `#6658E8 → #8376F1` | `#B0A7FF → #C6BDFF` | [Agent 历史色板](../../app/src/main/java/com/lianwenqi/app/agent/ui/AgentHistoryComponents.kt)提供两组，部分保存按钮固定使用日间渐变 |
| 聊天选择器、设置开关 | `#6E60E0`、`#7967D8` | 固定 | [聊天选择器](../../app/src/main/java/com/lianwenqi/app/ui/screens/AiChatScreen.kt)与[开关默认值](../../app/src/main/java/com/lianwenqi/app/ui/screens/SettingsSwitch.kt)各有一套紫色 |
| 编辑、阅读样式面板 | `#6658E8`、`#F0EDFF` | 固定 | [编辑样式](../../app/src/main/java/com/lianwenqi/app/ui/screens/EditorPanels.kt)和[阅读样式](../../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderStylePanel.kt)的操作色与选中底色 |
| 成功、执行中、待处理、拒绝 | `#2E7D32`、`#1565C0`、`#F57C00`、`#C62828` | 固定 | [Agent 写入状态](../../app/src/main/java/com/lianwenqi/app/agent/ui/AgentWriteUi.kt)有独立业务含义 |

统一前，在 Android 的 `ui`、`agent/ui` 和 `creativepersona/ui` 目录中，41 个 Kotlin 文件共直接写了 57 次 `Color(0xFF6658E8)`。另有 22 个 XML 资源文件含同色值。图标绘制时可能重新着色，文件数不等于实际显示的控件数。仅改全局主题会遗漏这些局部定义。

### Windows

| 界面或用途 | 日间 | 夜间 | 来源与差异 |
| --- | --- | --- | --- |
| 书架页面、卡片 | `#F5F6FA`、`#FFFFFF` | `#17161C`、`#201F28` | [书架与通用控件](../../desktop/src/main/kotlin/com/lianwenqi/desktop/ShelfUi.kt) |
| 书架主操作、链接 | `#6658E8`、`#6051DB` | `#8677F0`、`#A99EFF` | [编辑器](../../desktop/src/main/kotlin/com/lianwenqi/desktop/EditorUi.kt)也复用书架链接和选中底色 |
| 选中底、悬停底 | `#EEECFF`、`#F3F2FB` | `#37304F`、`#302D40` | 鼠标悬停比已选中更淡 |
| 主文字、次文字 | `#181923`、`#687187` | `#F2EFF7`、`#B1ACBD` | 桌面小字比 Android 书架的次文字更深 |
| 卡片描边、控件边框 | `#EAECF2`、`#E3E6EE` | `#2E2C38`、`#383543` | 日间与 Android 书架一致 |
| 目录快捷操作、危险操作 | `#1664CB`、`#C63E4C` | `#83B9FF`、`#FF8C99` | [目录快捷操作](../../desktop/src/main/kotlin/com/lianwenqi/desktop/EditorNavigator.kt)的蓝色表示可点击，删除红色表示风险 |
| AI 侧栏强调、选中底 | `#6658E8`、`#F0EDFF` | `#968BFF`、`#2E2B4A` | [AI 侧栏](../../desktop/src/main/kotlin/com/lianwenqi/desktop/AssistantWorkspace.kt)使用 `sidebarPalette` |
| AI 侧栏面板、成功色 | `#FFFFFF`、`#3FA776` | `#24252B`、`#74C69D` | [侧栏与章节详情色板](../../desktop/src/main/kotlin/com/lianwenqi/desktop/StudioUi.kt) |
| 章节详情强调、选中底 | `#CF4B29`、`#FCEAE3` | `#FF9673`、`#482F27` | [章节详情](../../desktop/src/main/kotlin/com/lianwenqi/desktop/ChapterDetails.kt)使用 `warmPalette`，暖橙可留作后续主题候选 |
| 章节详情纸面、主文字 | `#FFFFFF`、`#262521` | `#222322`、`#F2EFE8` | 这组暖灰只用于局部界面，正文另有用户样式 |

## 两端共用的默认色板

按 5 类用途合并为 12 对日夜颜色。前 3 对用于主题色，另外 9 对只随日夜模式变化。两端保留阴影、遮罩、禁用态等透明效果。

| 类别 | 用途 | 名称 | 日间 | 夜间 | 使用位置 |
| --- | --- | --- | --- | --- | --- |
| 主题 | 主色与强调文字 | `accent` | `#6658E8` | `#9F94FF` | 主按钮、开关开启态、当前导航、光标、链接、选中文字、焦点边框 |
| 主题 | 主色上的文字与图标 | `onAccent` | `#FFFFFF` | `#21194B` | 实心按钮文字、勾选标记 |
| 主题 | 选中与轻提示底色 | `accentSoft` | `#F6F4FF` | `#29273A` | 当前章节、选中标签、图标底、悬停、AI 消息底 |
| 背景 | 页面与输入区 | `page` | `#F7F7FB` | `#17161C` | 书架、设置、工作区底层、输入区、卡片内分组 |
| 背景 | 卡片 | `surface` | `#FFFFFF` | `#201F28` | 卡片、弹窗、面板 |
| 文字 | 主要文字 | `text` | `#181923` | `#F2EFF7` | 标题、列表内容、常规图标 |
| 文字 | 次要文字 | `muted` | `#687187` | `#B1ACBD` | 时间、字数、辅助说明 |
| 线条 | 分隔线与边框 | `divider` | `#EAECF2` | `#2E2C38` | 行分隔、控件轮廓、面板边界 |
| 状态 | 成功 | `success` | `#2E7D32` | `#81C784` | 已完成、差异新增 |
| 状态 | 提醒 | `warning` | `#B65231` | `#FFBA9B` | 需确认、不可撤销提示 |
| 状态 | 错误与危险 | `danger` | `#C63E4C` | `#FF8C99` | 删除、失败、差异移除 |
| 状态 | 信息 | `info` | `#1565C0` | `#83B9FF` | 执行中、信息提示 |

### 合并时的取舍

- **同一用途共用颜色。** Windows 目录快捷操作和选中标签文字使用 `accent`，执行中状态仍用 `info`。暖橙和靛蓝可以后续补齐为可选主题。
- **按钮底和字色成对变化。** 夜间主色 `#9F94FF` 配白字的对比度约 2.58∶1，配 `#21194B` 为 6.25∶1。日间主色配白字为 5.09∶1。建议按钮统一使用主色纯色底，避免白字落在对比度仅 3.60∶1 的 `#8376F1` 上。
- **区分已选中和悬停。** 选中底搭配 `accent`，日间和夜间的文字对比度分别约为 4.68∶1、5.64∶1。鼠标悬停与选中共用底色，当前项另有勾选、下划线或侧边标记。常规浅边框仅作辅助，焦点使用强调色。
- **状态保持含义。** 状态色用于页面和卡片上的文字或图标，同时标注状态名称。即便用户挑了红色主题，“删除”仍用危险色并保留删除图标和确认文案。

上述对比度按不透明 sRGB 前景与背景计算。叠加图片、透明色或渐变时需另看实际合成效果。

### 独立保留的内容配色

两端已有相同的三组预设。切换主题时只改变选择框、选中标记和菜单，保留用户设置的文字、纸张、封面和背景图。

| 用途 | 现有预设 |
| --- | --- |
| 书籍封面 · 7 色 | `#3E446D` `#B17D6B` `#D9D3C6` `#8699B6` `#C5A461` `#A68FBC` `#5A8178` |
| 正文文字 · 8 色 | `#1A1A1A` `#37474F` `#8D6E63` `#00695C` `#283593` `#6A1B9A` `#AD1457` `#C62828` |
| 纸张背景 · 8 色 | `#FFFFFF` `#F7F5F0` `#FFF8E1` `#E8F5E9` `#E3F2FD` `#F3E5F5` `#1B1B1B` `#ECEFF1` |

来源见 [Android 封面](../../app/src/main/java/com/lianwenqi/app/ui/components/Common.kt)、[Android 正文](../../app/src/main/java/com/lianwenqi/app/ui/screens/EditorPanels.kt)、[Windows 封面](../../desktop/src/main/kotlin/com/lianwenqi/desktop/ShelfCover.kt)和 [Windows 正文](../../desktop/src/main/kotlin/com/lianwenqi/desktop/EditorAppearance.kt)。例如 `#C62828` 既是正文预设，也出现在风险提示中，换色应按用途处理，避免全局替换色值。
