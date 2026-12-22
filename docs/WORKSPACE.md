# 开发工作区说明

「炼文炉」提供 Android 和 Windows 两个本地客户端。当前源码版本为 **Windows 1.0.0** 和 **Android 5.1.2 修订包（versionCode 120，Room 46）**。`:desktop` 使用 Kotlin/JVM、Swing 和 FlatLaf，`:sync-core` 由两端共享，负责书稿校验、合并与局域网传输。仅开发桌面端可用 JDK 17 执行 `./gradlew -PdesktopOnly :desktop:run`，无需 Android SDK。参见[跨端指南](DESKTOP_LAN.md)。

Android 端使用 Kotlin、Jetpack Compose、Room、DataStore、OkHttp 和 WorkManager。创作人格 V3 沿用既有表与分块历史存储，画像、修订和扮演版本保存在报告 JSON，四范围偏好在 DataStore。实现与实际请求表见 [V3 实现记录](CREATIVE_PERSONA_V3_IMPLEMENTATION.md)。

功能与源码对应见 [实现索引](IMPLEMENTATION.md)，文档入口见 [文档目录](README.md)，历史构建结果与当前工作区验证分别记录在 [验证记录](VALIDATION.md)。

## 目录与职责

主包为 `app/src/main/java/com/lianwenqi/app/`。

| 位置 | 职责与常用入口 |
| --- | --- |
| `MainActivity.kt`、`LianWenQiApplication.kt` | Activity、`AppContainer` 依赖组装、应用级仓储及恢复初始化 |
| `ui/navigation/` | Compose 导航；`ScreenNavigation` 校验来源页面与生命周期 |
| `ui/screens/Bookshelf*`、`BookDetail*` | 书架、分组、目录、大纲、梗概和书籍管理 |
| `ui/screens/ChapterEditor*`、`EditorPanels.kt`、`ChapterSummaryCard.kt` | 章节编辑、查找替换、排版、工具箱、梗概与滚动条 |
| `ui/screens/AiChat*`、`Chat*`、`ModelPromptDialogs.kt` | 普通 AI 对话、会话历史、模型选择、附件与提示词 |
| `ui/screens/Reader*` | 阅读器页面、目录、进度、样式和设置 |
| `ui/components/`、`ui/theme/` | 共用表单、弹窗、聊天工具栏及主题 |
| `ui/screens/*Settings*`、`Style*`、`Memory*`、`VolumeCompression*` | 个性化、文风、记忆和分卷压缩界面 |
| `data/`、`data/dao/`、`data/entity/` | Room、仓储、偏好、附件、导入及备份 |
| `data/style/`、`data/volume/` | 文风分析/标签/抽样、整卷压缩/大纲差异协调 |
| `ai/` | 模型协议、流式响应、生成服务、远程及本地向量化网关 |
| `agent/` | 自动化独立会话、规则、任务、执行、工具、写入确认和恢复；详见实现索引 |
| `background/` | 用户主动启用的常驻状态服务与 AI 请求保护 |
| `update/` | 更新检查、WorkManager 下载、校验、通知及安装 |
| `util/` | 文本排版、名字生成、字体/阅读设置和导入导出 |
| `app/src/main/java/ptq/mpga/ptqbookpageview/widget/` | PTQFlipper 派生的仿真翻页引擎 |
| `app/src/main/assets/manual.txt` | App 内置说明书的唯一维护源，由 `ManualSeeder` 导入 |
| `app/src/main/cpp/`、`third_party/llama.cpp/` | 本地向量化 JNI/CMake 与上游 Git 子模块 |
| `app/src/test/` | JVM 单元测试，无需安卓设备 |
| `app/src/androidTest/` | Room 迁移、仓储/ViewModel 集成、Compose UI 与设备测试 |
| `docs/`、`icons/`、`preview/` | 项目文档、可编辑图标源文件及 HTML 设计提案 |

## 构建与验证

使用 **JDK 17**、Android SDK / Build Tools 35、NDK 27.2.12479018、CMake 3.22.1。Gradle Wrapper 为 8.9，Android Gradle Plugin 为 8.7.3，Kotlin 为 2.0.21；不使用 JDK 25。通过 `JAVA_HOME` 或用户级 `~/.gradle/gradle.properties` 指定本机 JDK，不提交机器绝对路径。

首次克隆需要初始化原生依赖：

```bash
git clone --recurse-submodules https://github.com/Twoforan/lianwenlu.git
cd lianwenlu

# 已克隆的仓库执行一次
git submodule update --init --recursive
```

日常验证与打包分开执行：

```bash
# Git Bash / Linux / macOS；先将 JAVA_HOME 指向本机 JDK 17
./gradlew --no-daemon --console=plain :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintDebug

# 调试包：包含 arm64-v8a 与 x86_64 原生库
./gradlew :app:assembleDebug

# 发布包：arm64-v8a；本机使用 JDK 17、6 GiB 堆与最多两个 worker，签名配置见项目 README
./gradlew --offline --no-daemon --max-workers=2 --no-parallel -Dorg.gradle.jvmargs='-Xmx6g -Dfile.encoding=UTF-8' :app:assembleRelease

# 仅在可清理的专用测试设备运行；本机 UTP 测试结束会卸载被测应用
./gradlew :app:connectedDebugAndroidTest

# 检查源码补丁的空白问题
git diff --check
```

Windows CMD / PowerShell 将 `./gradlew` 换成 `gradlew.bat` / `.\gradlew.bat`。开发者本机 SDK 路径配置在被忽略的 `local.properties` 中。

JVM 测试不能替代设备上的 Room 迁移、Compose 交互、PackageManager、通知权限及真实安装验证。新增集成测试应记录自己创建的会话、书籍、模型和供应商 ID，在 `@After` 中回收，并恢复修改过的全局偏好。跨进程恢复用例单独运行和清理，避免操作真实书籍。

文风蒸馏的后台任务由 `data/style/StyleDistillationTaskManager` 管理，`background/style/` 通过 WorkManager 前台 Worker 执行。临时源文本与检查点仅存应用 `noBackupFilesDir/style_distillation/`，不进入 Room、系统备份或用户 ZIP 备份；最终档案保存 / 放弃后清理临时源文本，阶段保存保留样本用于继续蒸馏。任务以 id 与 generation 隔离旧响应，逐批先提交检查点再请求下一批；新进程遇到中断任务先暂停，用户继续时只重试未完成步骤。普通文风分析仍由页面 ViewModel 管理。新增设备测试使用独立临时仓储和内存 Room，不应把真实供应商任务带入夹具。

需要保留现有应用数据时，不直接在该设备运行 `connectedDebugAndroidTest`：先备份所需数据和系统权限状态，编译 APK，以 `adb install -r` 覆盖安装，再用 `adb shell am instrument -w -r -e class <测试类> com.lianwenqi.app.test/androidx.test.runner.AndroidJUnitRunner` 执行限定用例。结束后核对临时数据清理及原数据/偏好；启动阶段的内置说明书刷新和后台服务恢复也可能更改状态。仅备份 `databases` 与 `files/datastore` 不覆盖附件、背景图、字体或系统权限。

## 文件存放与清理

| 位置 | 维护规则 |
| --- | --- |
| `app/src/`、Gradle 配置、Wrapper、`third_party/` | 正式源码及构建输入；测试源码、字体/图片与许可不得当作临时文件清理 |
| `docs/` | 当前实现与维护文档；`plans/` 标明方案状态，`archive/` 原样保留历史资料 |
| `icons/` | SVG、Android vector 与许可；章节编辑图标源文件集中在 `icons/chapter_editor/` |
| `preview/` | HTML 设计/交互提案；不是运行时页面，PNG、UI XML、测试日志和临时 Gradle 脚本被忽略 |
| `dist/` | 被忽略的本地 APK、导出 ZIP 及其校验信息；保留历史交付物，不自动重命名或删除 |
| `app/build/`、`build/` | 可再生成的构建、测试和 lint 输出；需要释放空间时再执行 Gradle clean |
| `.gradle/`、`.kotlin/`、`app/.cxx/` | 本地构建与原生缓存，被忽略；不在源码整理时无差别清空 |
| `local.properties`、`keystore/` | 本机 SDK 与签名材料，被忽略；禁止把凭据写进源码、文档或构建日志 |
| `.vscode/`、`.FolderRemarks/`、`.trae/` | 本地编辑器配置，被忽略并保留 |
| `.local-backups/` | 本地补丁、脚本、样本与旧资料备份，被忽略；未核实用途前不批量删除 |
| `captures/`、`.screenshots/` | 本地设备截图及验证资料，被忽略 |

根目录原 `项目综述.txt` 与 `炼文炉使用说明书.txt` 已原样移入 [历史资料](archive/README.md)。应用仍读取 `assets/manual.txt`，归档操作不改变构建资源路径。历史更新日志提及旧文件名时，保留当时叙述。

## 代码整理约定

- 保持 `UI → ViewModel → Repository/Service → DAO/客户端` 的现有调用边界；业务写入、确认及事务放在已有仓储/服务中。
- 同一功能的界面组件放在同包的职责明确文件中；只为跨文件调用增加 `internal`，内部辅助函数保持 `private`。
- `AgentChatScreen` 负责页面状态收集与交互编排；消息行及其用量统计在 `AgentMessageRow.kt`，运行过程与状态卡在 `AgentTaskStatusCards.kt`。
- 提取组件时保留参数、默认值、testTag、回调、文案与布局；整理文件不顺带修改数据库、路由、依赖版本或产品行为。
- 对 `AiChatScreen`、`BookDetailScreen` 等仍较大的页面按实际维护需求逐步拆分，避免一次全项目改包和格式化。
- 修改前先检查工作树并保留已有改动；整理完成后审查差异并记录真实执行的验证范围。
