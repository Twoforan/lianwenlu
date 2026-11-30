# 开发工作区说明

本项目是纯本地存储的 Android 写作应用「炼文炉」，使用 Kotlin、Jetpack Compose、Room、DataStore、OkHttp 和 WorkManager。当前发布版本为 **4.8.8 / versionCode 103**；更新内容见 [更新日志](../CHANGELOG.md)，验证结果见 [验证记录](VALIDATION.md)。

## 代码入口与职责

以下路径均相对于仓库根目录；主包为 `app/src/main/java/com/lianwenqi/app/`。

| 位置 | 职责与常用入口 |
| --- | --- |
| `MainActivity.kt`、`LianWenQiApplication.kt` | Activity、依赖容器及应用级仓储/任务初始化 |
| `ui/navigation/` | Compose 导航；`ScreenNavigation` 校验来源页面与生命周期，避免过渡期间旧回调误操作返回栈 |
| `ui/screens/Bookshelf*`、`BookDetail*` | 书架、分组、目录、大纲、梗概和书籍管理 |
| `ui/screens/ChapterEditor*`、`EditorPanels.kt`、`ChapterSummaryCard.kt` | 章节编辑、查找替换、排版、工具箱、梗概与滚动条 |
| `ui/screens/AiChat*`、`Chat*`、`ModelPromptDialogs.kt` | 普通 AI 对话、会话历史、模型选择、附件与提示词 |
| `ui/screens/Reader*` | 阅读器页面、目录、进度、样式和设置；仿真翻页引擎在主包外的 `ptq/mpga/ptqbookpageview/widget/` |
| `ui/components/` | 书籍表单、快捷提示词、聊天工具及通用弹窗触摸处理 |
| `ui/screens/*Settings*`、`Style*`、`Memory*`、`VolumeCompression*`、`OutlineUpdateUi.kt` | 设置、个性化、文风、长期记忆、分卷压缩及大纲同步界面 |
| `data/` | Room 数据库、DAO、实体、Repository、偏好、附件和备份；业务数据以仓储为入口 |
| `ai/` | 模型协议、流式响应、请求组装、生成和向量化客户端 |
| `agent/` | 自动化会话、计划、工具、执行、写入确认、恢复与后台任务；`agent/ui/` 为展示层 |
| `update/` | 更新检查、下载校验、WorkManager 持久任务、通知和安装流程 |
| `util/` | 文本排版、名字生成、导入导出等；章节 PDF 导出在 `ExportUtil` |
| `app/src/main/cpp/`、`third_party/llama.cpp/` | 本地向量化 JNI/CMake 与上游子模块 |
| `app/src/test/` | JVM 单元测试，可在没有安卓设备时运行 |
| `app/src/androidTest/` | Room 迁移、ViewModel 集成、Compose UI 和设备相关测试 |

## 本轮未发布改动

- **数据配置**：书籍可绑定 AI 模型，删除模型时清空相关书籍绑定；每个供应商 Key 记录接口协议。Room 提供 36→37→38 迁移，保留旧数据。偏好新增书架编辑/阅读入口、AI 聊天独立背景及编辑器参考线，并将排版偏好的读改写放进同一事务。
- **写作界面**：拆分大型页面中的对话框、选择面板和工具栏；统一书架、目录/大纲、编辑器、阅读器、聊天、Agent 和设置的交互组件，保留现有业务仓储。补充相应 UI 回归测试。
- **阅读器**：改进仿真翻页的位图缓存复用、动画完成状态、连续输入和网格密度。
- **更新**：使用唯一 WorkManager 下载任务，校验 HTTPS、文件大小、SHA-256（有提供时）、ZIP、包名与签名；安装前经过权限和有效文件检查。
- **工作区**：本地配置和生成物忽略规则集中维护，源文件统一换行规则；移除项目级机器专属 JDK 路径；历史方案归档，设计稿与图标源文件独立保留。

## 构建与验证

使用 **JDK 17**，Android SDK / Build Tools 35、NDK 27.2.12479018、CMake 3.22.1。Gradle Wrapper 为 8.9，不使用 JDK 25。通过 `JAVA_HOME` 或用户级 `~/.gradle/gradle.properties` 指定本机 JDK 路径。

```bash
# Git Bash / Linux / macOS；先将 JAVA_HOME 指向本机 JDK 17
./gradlew --no-daemon --console=plain :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintDebug

# 构建调试安装包（包含本地原生库）
./gradlew :app:assembleDebug

# 仅在测试设备或模拟器上执行，会安装并运行测试应用
./gradlew :app:connectedDebugAndroidTest

# 清除本模块的构建输出与测试报告
./gradlew :app:clean
```

Windows CMD / PowerShell 将上面的 `./gradlew` 换成 `gradlew.bat` / `.\gradlew.bat`。

JVM 测试不能替代设备上的 Room 迁移、Compose 交互、PackageManager、通知权限和真实安装流程验证。需要重新检查这些行为时，应在专用测试设备上运行对应的 `androidTest`。

## 文件与清理规则

| 位置 | 处理规则 |
| --- | --- |
| `app/src/`、Gradle 配置、Wrapper、`third_party/` | 正式源码与构建输入，提交到 Git；不将测试源码当作临时数据删除 |
| `preview/` | 保留 5 份 HTML 设计/交互提案；PNG、UI XML、测试日志和临时 Gradle 脚本忽略 |
| `icons/` | 保留可编辑 SVG、Android vector 和随附许可；章节编辑图标为唯一源文件位置 |
| `docs/plans/ai-import-tools.md` | 原根目录 AI 导入工具历史方案；已标记归档并修复本机绝对链接 |
| `dist/` | 本地 APK 和图标打包导出，整体忽略；本轮仅清除与 `icons/chapter_editor/` 哈希一致的 12 份散装副本，已有 APK 和 ZIP 保留 |
| `app/build/` | 可再生成的构建、单测、lint 和 UI 测试输出；验证后使用 Gradle clean 清理 |
| `.gradle/`、`.kotlin/`、`app/.cxx/` | 忽略本地缓存，保留 Gradle 缓存和原生配置元数据；原生对象/库随 Gradle clean 一并清除 |
| `local.properties`、`keystore/` | 本机 SDK 路径和签名材料，忽略并保留，禁止提交凭据 |
| `.vscode/`、`.FolderRemarks/`、`.trae/` | 本地编辑器配置，忽略并保留 |
| `.local-backups/` | 旧发布脚本、本地凭据与样本备份，忽略并保留；未核实用途前不批量删除 |

新增集成测试需要记录自己创建的会话、书籍、模型和供应商 ID，在 `@After` 中回收，并恢复修改过的全局偏好。跨进程恢复用例应单独运行和清理，避免误操作真实书籍。

## 继续开发建议

本轮以已有改动的审查、必要修复和归档为范围。后续功能继续在当前包结构中维护；拆分展示组件时优先保持 ViewModel/Repository 的业务入口稳定。`AiChatScreen`、`BookDetailScreen` 和部分设置页仍较大，可在独立任务中逐步提取状态和组件。
