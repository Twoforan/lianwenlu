# 验证记录

## Android 5.1.7 与 Windows 1.0.3（2027-01-01）

以 GitHub 正式版 `v5.1.6` 为基线，Android 升至 5.1.7（versionCode 126），Windows 升至 1.0.3，联合发布标签为 `v5.1.7`。Android Room 从 48 非破坏性迁移至 49。下方旧的 Windows 1.0.3 条目仍是历史本地测试记录，与本次发行包不同。

- **自动化检查。** 使用 JDK 17.0.20.1、Gradle 8.9 离线执行 Android JVM、桌面和同步核心测试，三个测试任务均实际执行。Android 171 套件、1,414 项，1,413 通过，唯一跳过项为需要真实供应商配置的 `CacheHitProbeTest.probeRealProviderCache`；Windows 45 套件、274 项，同步核心 2 套件、13 项全部通过。AndroidTest Kotlin 编译通过，Release Lint 为 0 errors、41 warnings、40 information。
- **MuMu 设备回归。** 仅在 Android-Dev 实例 1（Android 15、API 35）使用独立包名，共 28 个测试类、117 项通过：数据库迁移与备份 39 项，计划分析、执行引擎及会话 51 项，审核撤销、首次使用确认、背景和快捷提示词 27 项。覆盖旧数据迁移至 v49、写前版本、归档、撤销、事务回滚、未知请求确认、分批复用、审核两次确认，以及普通 Agent 连续工具调用。测试结束已移除独立应用及测试包，现有用户应用的版本、首次安装和最后更新时间保持不变，未改显示设置。
- **Android 正式包核验。** 使用 6 GiB Gradle 堆构建 ARM64 正式签名包。包名、5.1.7 / 126、minSdk 26 / targetSdk 35、非 debuggable、ZIP CRC、16 KiB ZIP 及原生库对齐、内置说明书、执行协程 DEX 大小均通过核验。签名证书 SHA-256 为 `57e7ba02b70cfe0370af2bf2156f77d09fbea6d2a1bdbffc522901275ed3ee4f`，与本轮从 GitHub 下载且核对摘要的当前 5.1.6 正式包一致；发行包的 VCS provenance 与构建提交一并保存在本地核验记录。
- **Windows 发行包核验。** 生成 1.0.3 安装版和含 Java 17 运行时的便携版。独立检查 PE / MSI / JAR 版本、沿用正式版的 UpgradeCode、安装目录选择导航、禁止递归清空用户目录的规则、201 个 ZIP 条目的 CRC 与隐私文件排查；EXE 和 ZIP 内的 `desktop.jar` 逐字节一致。使用发行 JAR 又通过计划模式及首次确认的 8 类 47 项测试，测试用的本机模拟 HTTP 服务另加载 `jdk.httpserver`，不改变发行模块列表。
- **Windows 构建环境限制。** 本机 WiX 默认临时目录权限及 Windows Installer ICE 服务访问失败；只在本次工具副本中使用 .NET 临时目录兼容配置，并通过 WiX `-sval` 离线链接完成安装包。ICE 校验未执行，上述独立结构核验不等同于 ICE 或实际安装、升级验证；未改系统设置、共享 WiX 工具或安装目录清理逻辑。
- **范围。** 模型行为通过本机模拟响应验证，未发起真实付费供应商请求，未在实体手机覆盖升级。Windows 未执行实际安装、卸载或旧版覆盖升级；不将静态安装包核验视为实际升级验证。书籍存在归档时阻止旧协议书稿同步，跨设备实机配对未在本轮重测。
- **本地记录。** 本次产物、构建日志、测试汇总与核验信息保存在被忽略的 `dist/5.1.7-release-20270101/`，不随源码提交。

## Android 5.1.6 修订版（versionCode 125，2026-12-29）

本次在 5.1.6 初版（124，`06c13e1`）上修复首页磨砂壁纸和设置页底色的滑动过渡。版本名保持 5.1.6，版本码升至 125，更新检查可区分两个安装包。Room 仍为 v48，Windows 1.0.2 与同步核心未改动。

- **构建检查。** 使用 JDK 17 和 Gradle 8.9 离线验证。JVM 测试 168 个套件共 1,391 项，1,390 通过，仅跳过需要真实供应商配置的 `CacheHitProbeTest.probeRealProviderCache`。AndroidTest Kotlin 编译和调试包构建通过。Release Lint 为 0 个错误、41 个警告。
- **设备回归。** 在 MuMu Android-Dev 1（Android 15、API 35）使用独立包名。竖屏 900 × 1600（320 dpi）和横屏 1600 × 900（240 dpi）各通过 34 项：磨砂背景 6 项、首页导航 20 项、个性化设置 7 项、设置页标题栏 1 项。检查了拖动中途反向、取消回弹、不同透明度下的壁纸与卡片过渡、切换默认背景及设置页两侧亮度。测试后已移除两个临时包并恢复显示设置。
- **范围。** 未覆盖安装用户应用，未在实体设备或真实供应商上验证。初版文件保留在 `dist/5.1.6/`，修订包及核验记录另存于 `dist/5.1.6-r125/`。

## Android 5.1.6 初版（versionCode 124，2026-12-29）

以 `v5.1.5` 为基线，Android 从 5.1.5（123）升至 5.1.6（124）。Room 仍为 v48。Windows 1.0.2 和同步核心未修改，本次不重新打包 Windows。

- **构建检查。** JDK 17、Gradle 8.9 离线运行。JVM 测试 168 个套件共 1,391 项，1,390 通过，跳过需要真实供应商的 `CacheHitProbeTest.probeRealProviderCache`。AndroidTest Kotlin 编译通过。Release Lint 为 0 个错误、41 个警告。
- **设备测试。** 使用 MuMu Android-Dev 1（Android 15、API 35）和独立调试包名，竖屏 900 × 1600（320 dpi）、横屏 1600 × 900（240 dpi）分别通过同一组 80 项测试。覆盖进出阅读器、菜单开合、选文返回、字典选择与搜索、文风蒸馏、磨砂壁纸、首页导航和仿真翻页。
- **复测说明。** 首轮发现设备没有系统导航栏、文风进度断言仍用旧文案，且宽屏短拖超过快速滑动阈值、折角取样偏晚。测试按设备可用的系统栏和实际进度字段核对，限制短拖速度，并在横屏提前采样折角，保留方向、位置和翻页结果断言。竖屏复测期间模拟器反复旋转，固定方向后整组通过。测试结束已移除独立测试包并恢复显示设置。
- **范围。** 未覆盖安装现有应用，未在实体设备或真实供应商上验证。正式包与校验记录保存在本机 `dist/5.1.6/`，不随源码提交。

## Android 5.1.5 与 Windows 1.0.2（2026-12-28）

以 GitHub 正式版 `v5.1.4` 为基线，Android 从 5.1.4（122）升至 5.1.5（123），Windows 从 1.0.1 升至 1.0.2。下方同名的 Windows 1.0.2 和 1.0.3 记录均为先前本地测试，不能据此认定已经发布。双方共用的关于软件菜单有调整，同步核心没有源码改动。

- **正文写入保护。** Windows 使用临时书库和本机模拟响应复现了全屏助手切换明暗模式后，旧请求覆盖新手写稿的问题。修复后旧请求停止，当前编辑器、磁盘以及退出重开后的正文均保留手写稿。另测预览返回时读取最新章节、旧编辑器失效和正常生成。Android 在真实会话和数据库中验证了错书错章、重发历史请求、生成中换绑、确认前解除绑定、自动写入、撤回与权限提示。所有模拟回答均来自本机。
- **自动化测试。** 使用 JDK 17 和 Gradle 8.9 离线运行。Android JVM 168 个套件共 1,389 项，1,388 通过，按项目规定跳过需要真实供应商的 `CacheHitProbeTest.probeRealProviderCache`。Windows 37 个套件 223 项、同步核心 2 个套件 13 项全部通过。AndroidTest Kotlin 编译通过，Release Lint 为 0 个错误、41 个警告。
- **Android 模拟器专项。** 在隔离的 Android 15（API 35，x86_64）模拟器使用独立测试包名，最终 211 项通过。写入、权限和预览 55 项，字典、背景、历史、导航及编辑栏 56 项，翻页 50 项，大纲、备份和迁移 28 项，其他历史迁移 22 项。首次界面检查的两项要求 440 dp，改用 480 dp 窗口复测。另有一项把背景横滑计为整屏按钮点击，已缩小测试按钮范围并保留原断言，整组复测通过。测试后未遗留模拟供应商、模型和对话。
- **验证边界。** 测试未使用真实付费服务或用户书库，未在实体手机上覆盖安装，未执行 Windows 旧版安装、卸载或升级。正式包、校验文件和发布后的核验记录单独保存在本机 `dist/5.1.5/`，不随源码提交。

## Windows 1.0.3（本地测试包，未发布）

- 使用 JDK 17.0.20.1、Gradle 8.9 和 WiX 3.14.1 离线执行 `-PdesktopOnly :sync-core:test :desktop:test :desktop:windowsZip :desktop:windowsExe`。桌面 34 个套件共 203 项，同步核心 2 个套件共 13 项，全部通过，无跳过。同步核心复用了已有结果。桌面测试覆盖版本比较、仅 Android 发布时的回退、设置保存、下载校验、取消、重试和安装前复验。
- 用本次打包的更新模块访问项目 GitHub 公开发布接口，识别出 Windows 1.0.1 的 EXE 和 ZIP。下载 44,086,754 字节的正式便携 ZIP 到独立测试目录，大小和 SHA-256 校验通过，与本地留存的正式包逐字节一致。未运行下载文件。
- 在独立目录中用随包运行时和 Swing 测试入口验证首次选书库、设置中更换、重启和原路径失效后的恢复。模拟版本升级和断网，验证一次性公告、微信赞赏码、手动检查、自动发现新版、切换下载格式、缓存校验、稍后安装和二次确认。安装回调由测试替代，未操作真实书库。
- 只读预览 Windows Installer 的欢迎页、目标文件夹、浏览和确认页，复查 6 组旧版书库保护条件。升级标识与历史版本一致，未发现递归清空安装目录的动作。未执行实际安装、卸载或覆盖升级。
- 安装版和便携版的 `desktop.jar` 逐字节一致。ZIP 共 201 个条目，CRC 和书库文件排查通过。包内版本、公告、使用说明和微信赞赏码与项目资源一致。本次测试包、校验值及构建记录保存在 `dist/windows-1.0.3/`。

## Windows 1.0.2（本地测试包，未发布）

- 使用 JDK 17、Gradle 8.9 和 WiX 3.14.1 离线执行 `-PdesktopOnly :sync-core:test :desktop:test :desktop:windowsZip :desktop:windowsExe`。桌面 29 个套件共 170 项，同步核心 2 个套件共 13 项，全部通过，无跳过。同步核心复用了已有测试结果。
- 在独立临时目录解压便携版并运行启动器。取消首次选择没有创建书库，已有默认书库可正常打开，移走书库后出现恢复提示。使用随包运行时和 Swing 测试入口验证了浏览取消、中文和空格路径、设置中更换书库、重启后打开目标书库、失效后重选。测试未使用真实用户书库。
- 用 Windows Installer 只读预览了欢迎页、目标文件夹、浏览和确认页。确认有可编辑的安装路径与「更改」按钮。内嵌 MSI 的升级标识与 1.0.1 一致，已移除递归清理安装目录的动作。用实际 MSI 在临时默认目录执行目录搜索，模拟旧版本与安装状态的 6 组条件均符合预期。未执行实际安装、卸载、旧版覆盖升级或真实注册表路径检测。
- 安装版与便携版的 `desktop.jar` 逐字节一致。ZIP 共 201 个条目，CRC 和书库文件排查通过。本地交付目录 `dist/windows-1.0.2/` 包含安装版、便携版、SHA-256 校验文件和构建信息。

## Android 5.1.4 与 Windows 1.0.1（2026-12-27）

本次同时更新 Android 与 Windows：Android 新增平板、折叠屏与宽屏多栏布局、宽屏双页阅读，按模型上下文安排文风任务并支持失败后缩短节选或缩小批次，改善 AI 网关兼容和连续仿真翻页，并加强章节切换时的自动保存；Windows 补齐 OpenCode Go 的会话标识。共享同步模块 `sync-core` 本次没有源码变化，桌面仍使用相同的库目录与升级标识。

- **Android 自动化验证。** 使用 JDK 17.0.20.1、Gradle 8.9，离线执行 `:app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintRelease`；最终以 `--no-daemon --max-workers=2 --no-parallel -Pkotlin.daemon.jvmargs=-Xmx4g` 完成，BUILD SUCCESSFUL（2 分 2 秒，62 个任务中 7 个执行、55 个为最新）。JVM 报告为 160 套件、1,354 项：1,353 通过、0 失败／错误，唯一跳过项为需要真实供应商配置的 `CacheHitProbeTest.probeRealProviderCache`，未发送真实 API 请求。AndroidTest Kotlin 编译通过；Release Lint 为 0 errors、40 warnings。新增和修改的仪器测试已编译，但本轮未在模拟器或实体设备上执行。
- **Android 正式包。** 从干净提交 `8635aa5b59090be134c9274fae7ca54ae9fb9756` 使用 6 GiB Gradle 堆、两个 worker、关闭项目并行执行 `:app:assembleRelease`，BUILD SUCCESSFUL（1 分 28 秒，55 个任务中 17 个执行、38 个为最新），`dexBuilderRelease`、`extractReleaseVersionControlInfo` 与 `packageRelease` 实际执行。APK 为 28,067,196 字节，SHA-256 `d119db271c375a2355089e652c3b76e9640a515c3a0c00dffd0cce575396e30b`；v2 签名证书 SHA-256 `57e7ba02b70cfe0370af2bf2156f77d09fbea6d2a1bdbffc522901275ed3ee4f`，与 GitHub 正式 5.1.3 包一致。`apksigner`、`aapt2 dump badging`、`zipalign -c -P 16 4`、ZIP CRC、仅 `arm64-v8a`、包名 `com.lianwenqi.app`、版本 5.1.4 / 122、minSdk 26 / targetSdk 35、非 debuggable、原生库 16 KiB 对齐、内置说明书与 APK VCS provenance（对应本次提交，构建时工作树干净）均通过。构建信息见本地 `dist/5.1.4/build-info.json`。
- **Windows 自动化与正式包。** 使用 JDK 17、Gradle 8.9 离线运行 `-PdesktopOnly :sync-core:test :desktop:test`：桌面 29 套件 162 项、同步核心 2 套件 13 项全部通过，无失败、无跳过。提交后执行 `-PdesktopOnly :desktop:windowsZip :desktop:windowsExe`，生成 `Lianwenlu-1.0.1-Windows.zip` 与 `Lianwenlu-1.0.1.exe`；发布附件按既有命名将后者保存为 `Lianwenlu-1.0.1-Windows.exe`。便携 ZIP 44,086,754 字节，SHA-256 `9a5f88c333b51896b88346690e4cda60d151c88ebea00047ca56ace7af99a1f5`；ZIP 共 201 个条目，CRC 无损坏，内置 `desktop.jar` 的版本资源为 1.0.1，包含本次 OpenCode Go 会话标识改动。安装版 EXE 45,168,128 字节，SHA-256 `4d40da25a49e2c40e30fdc770c497073ba5dcc97f0929836e5a55c6665515d2e`；PE 文件／产品版本为 1.0.1，内嵌 MSI 的 ProductVersion 为 1.0.1，UpgradeCode 与既有正式 1.0.0 安装版一致，内嵌应用 JAR 与 ZIP 中 JAR 逐字节一致。未运行交互式安装向导或实测旧版覆盖安装。完整解压便携 ZIP 到独立目录并实际启动，`炼文炉`窗口响应正常，只在启动器旁创建 `LianwenluData`，关闭主窗口后全部测试进程退出；未使用或改动真实用户书库。详见本地 `dist/5.1.4/windows-build-info.json`。
- **已知边界与未验证范围。** 静态审查未确认崩溃、安全或数据丢失的阻断缺陷，但新增的宽屏交互仍需真机验收：外接鼠标、触控板或键盘在等待回复时用滚轮／键盘上翻旧对话，首段正文到达后可能仍自动定位到最新回复（触摸拖动路径已覆盖，并在更新日志和发布说明中注明）；极窄的宽屏窗口在系统栏或侧栏占用后可能只显示单页，正文可用宽度足够才显示双页；编辑页调宽手柄约 14dp，便于拖动但小于建议触控目标，也尚无键盘或读屏调宽操作；宽屏滚动阅读保持单栏，但仍按整窗宽度排版，不承诺限制行宽。文风任务对极小上下文窗口及较大累计结果仍可能失败，已在更新日志与发布说明中披露。本轮未在实体手机、平板或折叠屏上执行 UI、旋转、软键盘、覆盖升级测试，未验证真实第三方供应商；Windows 安装版未做交互式安装验证。

## Android 5.1.3（versionCode 121，2026-12-24）

升版前，同一版阅读器和网络请求代码通过 134 项模拟器测试。返回原页专项测试用测试 Activity 接收外部请求，覆盖分享、搜索、字典及笔记键盘。OpenCode Go 的 5 项单元测试使用模拟响应，未连接真实账号。未逐一验证第三方应用或真机覆盖安装。

## Android 5.1.2 修订发布（versionCode 120，2026-12-22）

本次替换 GitHub `v5.1.2` 发布中的 Android 安装包与校验文件；版本名保持 5.1.2，versionCode 从 119 升至 120。仅更新 Android 端，Windows 桌面版 1.0.0 的安装包和便携版未修改、未重新上传。

- 使用 JDK 17.0.20.1、Gradle 8.9，离线执行 `:app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintRelease`，BUILD SUCCESSFUL（4 分 54 秒，62 个任务中 17 个执行、45 个为最新）。JVM 测试报告为 153 套件、1,294 项：1,293 通过、0 失败／错误，唯一跳过项为需要真实供应商配置的 `CacheHitProbeTest.probeRealProviderCache`；Gradle 判定 `testDebugUnitTest`、`compileDebugAndroidTestKotlin` 及 Kotlin 编译为 UP-TO-DATE（输入与产物匹配）。Release Lint 实际分析并生成报告，为 0 errors、40 warnings、37 information。
- 使用 6 GiB Gradle 堆、两个 worker、关闭项目并行，从干净提交 `ac95cd767606c775aec9912aa4c904304e319ccc` 执行 `:app:assembleRelease`，BUILD SUCCESSFUL（1 分 32 秒，55 个任务中 10 个执行、45 个为最新）；`:app:packageRelease` 实际执行，Kotlin 与 D8 任务按输入复用已编译输出。与初始 119 包对比确认 `classes3.dex` CRC 已变化，斜向翻页修复已进入 APK。修订 APK 为 27,966,876 字节，SHA-256 为 `de6eb277aac506f6fde6eb72e0eb498a21e574e92be947be17978693a2a1bdcd`；v2 签名证书 SHA-256 为 `57e7ba02b70cfe0370af2bf2156f77d09fbea6d2a1bdbffc522901275ed3ee4f`，与既有正式包一致。`aapt2 dump badging`、`zipalign -c -P 16 4`、ZIP CRC、仅 `arm64-v8a`、包名 `com.lianwenqi.app`、版本 5.1.2 / 120、minSdk 26 / targetSdk 35、非 debuggable 及 APK VCS provenance 与 HEAD 一致均通过；完整交付信息见本地 `dist/5.1.2/BUILD_INFO.md`（交付目录按约定不入库）。
- 本次修订修复 `CurlFlipReader` 的竖屏斜向拖动识别（横向达到触控阈值即可开始翻页）和前翻折角范围约束，并为普通、iOS、Google 三种仿真样式补充仪器测试源码。新仪器测试已通过 Kotlin 编译与 Lint，但本轮未在连接设备上执行；未做实体机覆盖安装、真实供应商请求或设备 UI 回归。

## Android 5.1.2 初次发布（versionCode 119，2026-12-22）

本次发布只包含 Android APK，版本为 5.1.2 / versionCode 119；Windows 桌面版 1.0.0 的安装包和便携版未修改、未重新上传。

- 使用 JDK 17.0.20.1、Gradle 8.9，离线执行 `:app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintRelease`，BUILD SUCCESSFUL（5 分 55 秒，62 个任务中 33 个执行、2 个来自缓存、27 个为最新）。JVM 测试 153 套件、1,294 项：1,293 通过、0 失败／错误，唯一跳过项为需要真实供应商配置的 `CacheHitProbeTest.probeRealProviderCache`。AndroidTest Kotlin 编译通过（UP-TO-DATE）；Release Lint 为 0 errors、40 warnings、37 information。
- 使用 6 GiB Gradle 堆、两个 worker、关闭项目并行，从干净提交 `361f160cc70d0e244405690a041c3c277eaee6a6` 执行 `:app:assembleRelease`，BUILD SUCCESSFUL（2 分 42 秒，55 个任务中 17 个执行、38 个为最新），`:app:dexBuilderRelease` 与 `:app:packageRelease` 实际执行。APK 为 27,966,876 字节，SHA-256 为 `06f3bb0412b4c3c89bd2a7d6ed321686987f6ef3c0e4c1ddc462e6f9d7d7527b`；v2 签名证书 SHA-256 为 `57e7ba02b70cfe0370af2bf2156f77d09fbea6d2a1bdbffc522901275ed3ee4f`，与 GitHub 官方 5.11 包一致。`aapt2 dump badging`、`zipalign -c -P 16 -v 4`、ZIP CRC、16 KiB 对齐、仅 `arm64-v8a` 及 APK VCS provenance 与 HEAD 一致均通过；包名 `com.lianwenqi.app`、版本 5.1.2 / 119、minSdk 26 / targetSdk 35、非 debuggable。完整交付信息见本地 `dist/5.1.2/BUILD_INFO.md`（交付目录按约定不入库）。
- 本包纳入工作区的三种仿真翻页样式、九宫格阅读点击动作、四档翻页速度、书架／导航栏独立透明度与描边开关、独立设置页背景、AI 写入过滤 Markdown、启动自动检查更新、更新信息缓存回退和作者赞赏入口，并同步 README、CHANGELOG、内置说明书和开源许可声明。未做实体机覆盖安装、真实供应商请求或设备 UI 回归；正式包沿用既有签名，供实机审查时请先备份书库并覆盖安装。

## Android 5.11（2026-12-22）

本次发布只包含 Android APK，版本为 5.11 / versionCode 118；Windows 桌面版 1.0.0 的安装包和便携版未修改、未重新上传。

- 使用 JDK 17.0.20.1、Gradle 8.9，离线执行 `:app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintRelease`，BUILD SUCCESSFUL；AndroidTest Kotlin 编译通过，Release Lint 0 errors、40 warnings。首次合并验证中测试任务复用缓存，随后对最终源码用 `--rerun-tasks` 全量重跑 `:app:testDebugUnitTest`：146 套件、1,255 项，1,254 通过，唯一跳过项为需要真实供应商配置的 `CacheHitProbeTest.probeRealProviderCache`，0 失败／错误。
- 使用 6 GiB Gradle 堆、两个 worker、关闭项目并行执行 `:app:assembleRelease`，BUILD SUCCESSFUL。签名证书 SHA-256 为 `57e7ba02b70cfe0370af2bf2156f77d09fbea6d2a1bdbffc522901275ed3ee4f`，与既有正式包一致；v2 签名、16 KiB ZIP 对齐、ZIP CRC、包名 `com.lianwenqi.app`、版本 5.11 / 118、非 debuggable、仅 `arm64-v8a` 均通过核验；完整交付信息见随包 `BUILD_INFO.md`。
- 本包纳入工作区的磨砂透明效果、阅读翻页速度与纸张透字、梗概编辑键盘定位、AI 会话面板与聊天/设置外观调整，并同步 README、CHANGELOG 和内置说明书。未做实体机覆盖安装、真实供应商请求或设备 UI 回归；供实机审查时请先备份书库并使用同签名覆盖安装。

## Windows 1.0.0 与 Android 5.1.0（2026-12-20）

- Windows 桌面模块 160 项测试通过，同步模块 13 项通过。涵盖设置入口、跨位数版本比较、忽略 Android 标签及校验文件、缺少桌面附件时的失败处理。
- Android 5.1.0（117）通过 assembleRelease 和 lintVitalRelease，APK 签名证书 SHA-256 与 GitHub v5.0.0 正式包一致。
- 本轮未验证真机覆盖安装、两台设备实际配对或 Windows 安装向导。

## Windows 5.1.6 章节编辑页（2026-12-16，本地构建）

- JDK 17、Gradle 8.9，离线执行 `-PdesktopOnly :desktop:test :sync-core:test :desktop:windowsZip --rerun-tasks`。13 个任务重新执行，桌面 109 项，同步核心 8 项，共 117 项通过，无失败、无跳过。
- 用 ZIP 内的应用 JAR 和独立示例书库检查 910 × 620、1180 × 790 和 1366 × 880 窗口，含浅色和深色、侧栏拖动和自动收起、正文查找、当前章节预览、底部五入口、字体和字重、标题修改、标签和取名插入。检查清空及 AI 写入的取消、确认和撤销。检查顶栏新建、关闭程序后重读正文和标签。
- 使用本机回环服务模拟生成梗概、选择标签、按标签抽取样本和生成正文。请求期间切章，结果保留在原章节会话，新章写入按钮禁用。测试模型绑定、会话持久化、流式响应、向量接口、长文换行和超长稿保护。本次未用真实供应商或真实用户书稿，未进行手机真机配对。其他差异见 WINDOWS_EDITOR_PARITY.md。
- 逐一核对 ZIP 内 173 个文件、内置运行时、应用 JAR 和说明。测试进程的 PATH 中移除系统 Java，在不同工作目录两次启动解压测试副本的 Lianwenlu.exe。两次均打开 1180 × 790 书架并正常退出，使用同一启动器旁的书库。交付目录从原 ZIP 重新解压，不含示例书库。
- 压缩包 SHA-256 为 `c4136cb39e3465ad7a3d199d7cc082d97618fe04ad6534b912b0c7746f6074e4`。

## Windows 5.1.5 写作侧栏（2026-12-15，本地构建）

- 使用 JDK 17、Gradle 8.9 离线执行 `-PdesktopOnly :desktop:test :sync-core:test :desktop:windowsZip --rerun-tasks`。Kotlin 后台编译器无法写入用户缓存目录，Gradle 自动改用独立编译。13 个任务执行成功，桌面 72 项、同步核心 8 项全部通过，无跳过。
- 新增回归测试，覆盖最小宽度 292 像素下三个蓝色按钮的文字和点击行为、空书禁用「继续上次」、单卷正倒序切换，以及排序后保留当前章节、正文与撤销记录。
- 用压缩包内的应用 JAR 和独立示例书库验证编辑书籍、新建章节、新建分卷和分卷排序弹窗的打开与取消。切换章节后「继续上次」可返回原章，切换正倒序后正文保持不变。检查浅色和深色窗口、侧栏折叠和拖动、查找替换、卷章菜单、大纲卡片及删除备份。
- 校验 ZIP、应用 JAR、使用说明和 173 个发行文件。在测试进程的 PATH 中移除系统 Java，从两个不同工作目录直接运行解压副本的 Lianwenlu.exe。两次都打开 1180 × 790 书架并正常退出，书库标识一致。未接触用户书库，未重测 Android 真机配对或调用真实 AI 服务。

## Windows 5.1.4 章节目录和作品大纲（2026-12-15，本地构建）

- 使用 JDK 17、Gradle 8.9 和项目内的临时目录，离线执行 `-PdesktopOnly :desktop:test :sync-core:test :desktop:windowsZip --rerun-tasks`。13 个任务重新执行，桌面 70 项、同步核心 8 项通过，无失败、无跳过。
- 使用最终 ZIP 中的应用 JAR 和独立示例书库进行窗口测试。验证侧栏拖动、折叠和重启恢复，卷章菜单、整卷梗概、排序、改名、删除及取消，大纲分类切换、卡片展开、新建、模板保存、字段删除及取消。删除当前章节后切换到相邻章节，操作前的备份包含最后输入的文字。
- 在 910 × 620 窗口先打开查找替换，再展开 AI 助手。修复前五个按钮首次布局高度为 0，修复后均完整显示，实际点击「下一个」可选中正文匹配项。回归测试覆盖宽窄切换后的首次布局。
- 校验 ZIP、应用 JAR、173 个发行文件、随包说明和运行时模块映像。使用本机 JDK 17，按随包模块清单限制可用模块，并指定解压副本启动器路径，从两个工作目录启动应用主类。两次均出现 1180 × 790 书架，正常退出，书库标识一致。
- 直接启动解压副本的 EXE 时，75 秒内未检测到书架窗口。测试目录内另行复制的 Java 启动程序也未完成启动，原因未确定。随包启动器的独立启动仍待验证。本次未操作用户书库，未重测 Android 真机配对或调用真实 AI 供应商。

## Windows 5.1.3 首页和书架（2026-12-15，本地构建）

- 使用 JDK 17 和 Gradle 8.9 离线执行 `-PdesktopOnly :sync-core:test :desktop:test :desktop:windowsZip --rerun-tasks`。13 个任务均重新执行。桌面 51 项、共享同步模块 8 项全部通过，无失败、无跳过。
- 用最终 ZIP 内的应用代码和独立临时书库操作 Swing 窗口，验证新建、编辑后返回保存、左侧三页切换、预览、日夜模式、列表和图墙、重开书库。检查 1180 × 790 与 910 × 620 窗口，并测试图墙缩放时滚动条和末行的可见性。
- 通过实际弹窗验证卷梗概与模板的取消及保存、按选项复制、在副本中新建大纲时应用模板、切换分类保留输入、取消及确认删除。自动化测试另覆盖旧书库兼容、同名分卷映射、同名书与不同版本的删除备份恢复、批量删除失败回滚、五类导出和本机剪贴板分享。
- ZIP 及应用 JAR 完整性检查通过。核对 173 个发行文件、随包说明和 5.1.3 启动器，包内没有用户书库。在测试进程的 PATH 中移除系统 Java，从两个工作目录启动解压副本，均正常退出且使用同一份便携书库。窗口测试出现 PNG 色彩配置警告，图标与书架正常显示。
- 本轮未在用户书库上执行覆盖升级，未重跑 Android 真机配对，未调用真实 AI 供应商。书架本机资料的保存和恢复步骤见[桌面使用指南](DESKTOP_LAN.md#保存位置与恢复)。

## Windows 5.1.2 固定便携书库（2026-12-15，本地构建）

- JDK 17、Gradle 8.9 离线执行 `-PdesktopOnly :sync-core:test :desktop:test :desktop:windowsZip`。桌面 24 项通过，含 8 项书库启动和 5 项目录栏测试。共享模块复用 8 项已通过的测试结果。Android 和同步协议未改，本轮未重跑手机端。
- 完整解压最终 ZIP，在两个工作目录下启动并正常退出。两次使用相同的书库标识，书库位于启动器同级的 `LianwenluData`，用户目录和另一工作目录都未新建书库。另用独立副本设置其他 `LIANWENLU_HOME`，确认打包版仍读取启动器旁的书库。
- 用随包运行时和临时书稿验证「查看书库」展开、收起及「打开书库目录」显示只读清单，清单包含实际路径、书名和文件名，不含正文。验证中文书稿切回书架、关闭前保存、重开、上一版备份及书库标识一致。模拟系统拒绝打开文件夹时验证路径可选取、可复制。实际点击未再出现错误弹窗，本机仍未观测到资源管理器显示目标窗口，可用应用内清单或复制路径手动打开。
- ZIP 完整性校验通过，包内没有便携书库。对 5.1.1 解压副本原地更新前备份有差异的五个程序及说明文件。更新后 173 个发行文件与最终包逐字节一致，原书库文件的数量、大小、修改时间均保持不变。详见[保存位置与恢复](DESKTOP_LAN.md#保存位置与恢复)。

## Windows 5.1.1 书库首次启动修复（2026-12-15，本地构建）

- Windows 5.1.0 测试曾指定独立书库，未覆盖默认路径。在本机用原版启动器与运行时复现 `AccessDeniedException`，创建用户目录下的 `.lianwenlu` 失败，手动创建后也无法打开写锁。未更改 Windows 权限。
- 用 JDK 17 和 Gradle 8.9 离线执行 `-PdesktopOnly :sync-core:test :desktop:test :desktop:windowsZip`。桌面端 18 项通过，含 7 项启动回归。共享模块复用 8 项已通过的测试结果。Android 和同步协议未变，本轮没有重跑手机端。
- 完整解压后移除测试进程的 `LIANWENLU_HOME`、`JAVA_HOME` 和系统 Java 搜索路径。实际启动器连续两次打开书架并正常退出，第二次从另一工作目录启动，仍使用相同的便携书库。另在独立副本用随包运行时验证中文书稿创建、切书、关闭前保存、重开后正文和书库标识一致、备份存在。
- ZIP 完整性校验通过。交付目录的 173 个程序、运行时和说明文件与测试副本一致。直接启动交付目录中的程序，确认书架正常打开、关闭并初始化空的便携书库。便携模式更新说明见[使用指南](DESKTOP_LAN.md)。

## v5.1.0 桌面写作与局域网同步（2026-12-15，本地构建，Android 117，Room 46）

使用 JDK 17.0.20.1、Gradle 8.9、Kotlin 2.0.21。全局 Gradle 缓存缺少元数据，改用独立缓存恢复依赖。Android Release 使用 Gradle 6 GiB、Kotlin daemon 4 GiB 和单 worker。安装与配对步骤见[跨端指南](DESKTOP_LAN.md)。

- **JVM 测试**　Android 144 个套件共 1,251 项，1,250 项通过，跳过 1 项需要真实供应商的 `CacheHitProbeTest`。桌面 11 项、共享模块 8 项全部通过。三模块合计 1,269 项通过，1 项跳过，0 失败。桌面 AI 的 Chat Completions / Responses 使用本地模拟服务验证。
- **Android**　Debug、AndroidTest 和 Release 构建成功。Release Lint 为 0 errors、39 warnings、47 information。独立 Android 15（API 35，x86_64）模拟器运行 18 个指定测试类，49 项通过，覆盖 Room 45→46 和历史迁移、保留书签与本地绑定、基线隔离、并发改稿拒绝、回滚及 Compose 同步交互。修正冲突页测试对屏外按钮的定位后，已验证选择版本前禁止提交。
- **跨端**　使用临时 Windows 书库和模拟器内存数据库，手机通过模拟器宿主地址连接桌面 JVM 的 `LanHost`。从电脑接收新书、分别修改两章后双向合并、同章冲突后保留手机稿三轮均收到保存确认。重新打开电脑书库，两章与手机内容一致。此项使用 Android 同步界面和桌面传输、存储代码，最终桌面改动只涉及主窗口退出。
- **Windows x64**　使用 `-PdesktopOnly :sync-core:test :desktop:test :desktop:windowsZip` 构建。修复图标读取依赖临时目录、关闭书架后进程残留的问题。完整解压最终包，清除测试进程的 `JAVA_HOME` 并从 `PATH` 移除 Java，指定不可用的临时目录。连续两次打开同一独立书库，核实载入随包 JVM，关闭后书架和启动器进程均以 0 退出。启动时出现 PNG 色彩配置警告，书架正常显示。另用测试书稿验证切书和关闭前保存、磁盘外部更改时保留两份稿件，以及解决冲突后重试、重新打开。
- **Android 发布包**　核对源码、元数据和 `aapt2`，包名 `com.lianwenqi.app`、版本 5.1.0 / 117、非 debuggable、仅 arm64-v8a。`apksigner` 校验通过，证书 SHA-256 与本地 5.0.0 正式包一致。16 KiB ZIP 对齐、ZIP CRC、内置说明书内容、APK VCS 基准提交均已核对。本次从含未提交变更的工作区构建，VCS 基准提交不能单独还原该工作区。交付目录另附校验值和构建信息。

未在实体手机、实际 Wi-Fi 路由器或其他操作系统上验证。未在真实用户书库上覆盖安装，未调用真实 AI 供应商，未向远端发布。

## v5.0.0 发布验证（2026-12-13，versionCode 116，Room 45）

整合阅读入口首帧交接与位置恢复、Agent 生文子请求用量、人格原文场景默认 50,000 UTF-16 字符及新版内置说明书。人格仍保留章节与语义边界、场景模型 Token 预算和旧档案切片，不保证每五万字一次请求或总调用少于100次；最终人格目标仍为2250汉字。

JDK17.0.20.1、Gradle8.9离线、Gradle6GiB/Kotlin daemon4GiB、单worker，执行 `:app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintRelease`，BUILD SUCCESSFUL（5分55秒，60任务中28执行、32复用）。JVM144套件1251项：1250通过、1项既有真实供应商探测跳过、0失败/错误；AndroidTest Kotlin编译通过；Release Lint为0 errors、37 warnings、47 information。834项构建输入哈希核对未变，随后仅补充此验证记录。

静态审阅未确认阻塞缺陷，但最终设备回归未完成：此前独立模拟器崩溃中断不计为通过。截图失败/超时、旋转和窗口变化会回退；非沉浸式带键盘进入、分卷快照晚到、实际背景资源缓慢/失败及无障碍交互仍需设备核对，不能承诺所有机型无白屏或无重排。未操作正式设备数据、请求真实供应商。生文统计补齐不等同于完整历史账单，主Agent跨恢复及抗截断用量仍沿用原范围。

正式包从包含本节的提交构建，核验版本元数据、包名、签名与原正式包一致、非debuggable、仅arm64-v8a、16KiB ZIP对齐、ZIP完整性、APK VCS来源与源码输入。最终构建结果、SHA-256、实际提交及测试说明随 `dist/` 产物交付，源文件和更新说明提交Git，APK及签名材料不入库。

## 阅读入口首帧交接（本地，2026-12-13，4.9.9 / 115）

阅读入口记录来源画面并覆盖加载过程；等保存设置、全屏布局、初始定位、背景资源及实际绘制首帧就绪后淡出160ms。覆盖期屏蔽正文触摸、可访问性及翻页按键，本地返回处理暂停，由外层取消导航。8秒仍未就绪则保留来源画面并显示可返回的小卡；截图失败回退原入口，旋转/显示尺寸变化放弃旧坐标快照。保留已有恢复阅读位置与Agent生文用量补丁，版本和数据库不变。

JDK17.0.20.1、Gradle8.9离线、Gradle6GiB/Kotlin daemon4GiB，最终 `testDebugUnitTest assembleDebug assembleDebugAndroidTest lintRelease` 构建成功（9分28秒，101任务中28执行、73复用）。JVM144套件1249项：1248通过、1项真实供应商缓存探测跳过、0失败/错误；AndroidTest编译及打包通过；Release Lint为0 errors、37 warnings、47 information。独立只读Android15模拟器首轮55项中53通过；暂停测试时钟的首帧等待、LazyColumn屏外节点两处断言已校正，最终回归结果和正式APK核验随包记录。第二次测试因Windows模拟器原生进程0xc0000005崩溃中断，未计为通过；改独立端口关闭Vulkan重测。未操作正式设备数据或请求真实供应商，未发布远端。

## Agent 生文子请求用量漏传修复（本地，2026-12-13）

版本保持 4.9.9 / 115、Room 45。正文及梗概工具内部独立请求的输入、输出和缓存读取 Token 现在以 `generationUsage` 随完整工具结果持久化，工具详情新增「生文模型用量」，最终回复统计合入当前执行批次的生成用量。按持久化执行 ID 去重，恢复和幂等复用不重复累计；汇总不依赖可能被长正文截断的模型回显，排除其他批次和无节点记录。供应商未报告缓存量时保持未知，明确 0 与未知仍严格区分，不回填旧记录中已丢失的用量。

同时保留失败片段、空输出但已报告用量、预览保存失败及收到完整结果后取消时的统计；只保存草稿，不自动写入章节。该修复不意味着供应商实际缓存命中率提高，已有主 Agent 请求跨恢复的计数范围和抗截断请求的用量行为仍沿用原实现。

JDK 17、Gradle 8.9，离线、Gradle 堆 6 GiB / Kotlin daemon 堆 4 GiB、单 worker、关闭项目并行：生成工具、用量汇总、工具详情与共享生成服务的定向 JVM 回归 **59/59 通过**。最终执行 `:app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintRelease`，以 BUILD SUCCESSFUL 结束，耗时 7 分 52 秒，60 项任务中 17 项执行、43 项 UP-TO-DATE。整仓 JVM 为 **144 套件、1249 项，1248 通过、1 跳过、0 失败 / 错误**；唯一跳过项为既有真实供应商缓存探测。Debug / Release Kotlin、AndroidTest Kotlin 编译及 Lint 分析实际执行；Lint 为 **0 errors、37 warnings、47 information**，报告内容未变而由 Gradle 复用报告输出。`git diff --check` 通过。

新增 3 项使用真实仓库和模拟模型的 AndroidTest：超长正文仍从完整记录汇总、重复调用只计一次生文用量、所有节点完成后恢复提交仅统计当前批次。测试源码已编译，本轮未在设备运行；未调用真实供应商、覆盖安装、修改正式用户数据或生成发布 APK。工作区已有阅读器未提交改动保持原样，本补丁未提交或推送。

## v4.9.9 发布验证（2026-12-12，versionCode 115，Room 45）

本次相对正式标签 `v4.9.8`（`4b91b71`）整合创作人格与用途路由、阅读书签、停止/断流保留、拆书自定义要求、命名规则和文风档案管理；版本升为 4.9.9 / 115。正式 4.9.8 为 Room 39，本版保留 39→45 连续显式迁移；V3 相对其开发起点不再新增数据库列，不能据此省略正式升级迁移。用户说明见 [v4.9.9](releases/v4.9.9.md)。

使用 JDK 17.0.20.1、Gradle 8.9、离线、Gradle 堆 6 GiB / Kotlin daemon 堆 4 GiB、单 worker、关闭项目并行，执行 `:app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintRelease`。首轮以 BUILD SUCCESSFUL 结束，耗时 16 分 22 秒，60 项任务中 26 项执行、34 项 UP-TO-DATE：JVM 为 142 套件、1232 项，1231 通过、1 项真实供应商缓存探测按既有规则跳过、0 失败/错误；AndroidTest Kotlin 编译通过；Release Lint 为 0 errors、37 warnings、47 information。未为消除跳过而调用真实供应商。

随后只校正 README 与内置说明书中人格生效条件、历史前缀和普通聊天连续历史的描述，未改产品逻辑或测试。对最终输入再次执行同三项检查，以 BUILD SUCCESSFUL 结束，耗时 4 分 22 秒，60 项任务中 3 项执行、57 项 UP-TO-DATE；Release 源码 Lint 分析实际执行，其余符合条件的成功输出由 Gradle 复用，报告结果与首轮一致，不称为全量重跑。两次检查前后各自文件集合及 SHA-256 均保持一致，原生依赖提交未变。最终验证后仅补充本节记录，`git diff --check` 与暂存差异检查通过。

正式签名 Release 从包含本节的干净提交构建，使用 Gradle 堆 6 GiB、Kotlin daemon 堆 4 GiB、最多 2 个 worker。交付时核对版本元数据、包名、非 debuggable、仅 arm64-v8a、16 KiB ZIP 对齐、ZIP 完整性、APK 内嵌 revision 与源码提交、构建前后输入指纹，以及证书与 GitHub 正式 v4.9.8 APK 一致。最终构建耗时、提交号、核验结果、SHA-256、源码清单及未覆盖范围随 Release 的构建信息和测试说明保存于被忽略的 `dist/`；原始记录保存在 `.local-backups/v499-release/`。

本轮不执行设备仪器测试、覆盖安装、操作正式用户数据或真实供应商请求。先前 V3 隔离模拟器 92 项通过属于历史功能工作区记录，不等同本正式包覆盖升级、多机型、通知/后台权限或真实文学质量已验证。当前生产入口为总览/画像/深层心理/六价值四页，试演/对照及原文定位未作为已提供用户功能列入说明。书签、人格档案/原文及模型人格绑定仍不在作品/文风备份 ZIP 内。

## 创作人格 V3 全面重构（本地未发布，2026-12-12）

完成 F0–F6 工作区实现及验收说明，版本保持 4.9.8 / 114、Room 45；未提交或推送，未生成 Release 交付。具体变更与限制见[实现记录](<CREATIVE_PERSONA_V3_IMPLEMENTATION.md>)及[用途路由调用表](<CREATIVE_PERSONA_ROUTING.md>)。

JDK 17.0.20.1、Gradle 8.9、离线、单 worker、Kotlin daemon 4 GiB。最终命令：

```powershell
.\gradlew.bat --offline --no-daemon --max-workers=1 --no-parallel `
  "-Dorg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8" `
  "-Pkotlin.daemon.jvmargs=-Xmx4g" --console=plain `
  :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin `
  :app:assembleDebug :app:assembleDebugAndroidTest :app:lintRelease
```

JVM 报告为 141 个测试套件、1229 项：1228 通过、1 项真实供应商缓存探测按既有规则跳过、0 失败／错误。AndroidTest Kotlin 编译、Debug 应用及测试包打包全部通过。Release Lint 为 0 errors、37 warnings、49 information。`git diff --check` 通过。

Android 15 API 35 只读隔离模拟器（`emulator-5586`，360×800、density 240、fontScale 2.0）安装本轮 Debug/AndroidTest APK 后，限定运行 9 个测试类 **92/92 通过**：任务控制 29、恢复存储 5、人格仓储 13、修订仓储 7、V3 UI 6、布局 UI 5、既有 UI 14、路由配置 10、模型绑定迁移 3。首轮发现的检查点 fixture 和 Compose 懒加载/嵌套确认框测试失败已修正，最新包完整定向复测通过；逐类日志位于被忽略的 `.local-backups/persona-v3/device-tests-final.log`。

未执行真实供应商请求、计费、原作品外发、正式设备覆盖安装、Release 签名 APK 交付、人工多机型/屏幕目视验收或远端发布。孤立设备测试不能代表真实模型质量、正式用户升级数据或其它设备兼容性。

## 工作区提交与 Release 打包（2026-12-12，4.9.8 / 114，Room 45）

整合当前已完成的创作人格界面、模型人格档案绑定和规则批量操作修正；版本沿用 4.9.8 / 114，Room 44→45 为模型增加可空人格档案 ID，历史模型默认未绑定。同步 README、更新日志和版本说明，保留既有正式包与标签。

JDK 17.0.20.1、Gradle 8.9，离线、Gradle 堆 6 GiB／Kotlin daemon 4 GiB、单 worker，`:app:testDebugUnitTest`、`:app:compileDebugAndroidTestKotlin`、`:app:lintRelease` 以 BUILD SUCCESSFUL 结束，耗时 18 秒；60 项任务中 59 项 UP-TO-DATE、1 项执行。Gradle 根据当前输入复用已有成功的测试、编译及 Lint 分析输出，本轮未强制全量重跑。JUnit 报告为 133 套件、1176 项，其中 1175 通过、1 项真实供应商探测按原规则跳过，0 失败／错误；创作人格 7 套件 62 项全部通过。Release Lint 0 errors、37 warnings、47 information，AndroidTest Kotlin 编译通过。864 项源码、测试和文档指纹核对一致，随后仅补充本节记录，不改产品和测试输入。

正式签名 Release 从包含本节的提交构建，使用 6 GiB 堆、最多两个 worker 及默认 Kotlin daemon。交付前核对版本元数据、既有正式证书、非 debuggable、仅 arm64-v8a、16 KiB ZIP 对齐、ZIP 完整性、提交来源和构建前后源码指纹；具体提交、APK／ZIP 校验值、构建任务状态及最终核验结果保存于被忽略的 `dist/`。原始验证与构建日志在被忽略的 `.local-backups/release-workspace-20261212/`。

本轮不执行设备测试、覆盖安装、真实供应商请求或操作正式用户数据。此前模块设备记录继续保留，但不作为本次正式整包覆盖升级、多机型、通知／后台权限或真实模型质量的验证结果。本次只完成本地提交与打包，未推送 Git 或发布远端。

## 模型预设人格档案选择（4.9.8 / 114，Room 45，本地）

添加模型和模型详情的「预设提示词」区域新增人格档案下拉选择，复用既有白底、描边、字号、圆角及行样式；选择单独保存到模型的可空 `creativePersonaProfileId`，重新打开回显，可选「不使用人格档案」。未提炼档案禁用，删除或无有效正文的档案不注入。44→45 迁移保留旧模型配置，默认不绑定；应用版本保持 4.9.8 / 114。

普通聊天和共享梗概／正文生成在预设之后追加「你将扮演的人格档案」，使用当前人格正文，人工修订优先；只注入正文，不发送报告 JSON 或内部提炼素材。发送前固定快照，成功、断流和异常日志沿用当次实际内容，避免重复注入或响应后读取到另一版本。专用分析、压缩与标记转换使用各自提示词。设置列表仅投影档案名称与报告 ID，报告正文复用字节分块读取，避免超过 2 MiB 时触发 CursorWindow 单行限制。人格与模型配置仍不在现有作品／文风备份 ZIP 中。

JDK 17.0.20.1、Gradle 8.9 离线、Gradle 4 GiB／Kotlin daemon 4 GiB、单 worker：最终整仓检查以 BUILD SUCCESSFUL 结束，耗时 8 分 32 秒；133 套件、1176 项 JVM 中 1175 通过、1 项真实供应商探测按既有规则跳过、0 失败／错误。Debug 应用、AndroidTest 编译与测试包打包通过；Release Lint 为 0 errors、37 warnings、47 information。最终仅调整嵌套滚动测试，再次编译测试包通过，未再改动产品源码。

Android 15 独立只读模拟器执行人格功能 **14/14 通过**（15.637 秒）：3 项真实 Room 迁移／持久化、8 项配置注入／报告更新／超长报告／请求快照、3 项真实 Compose 交互。覆盖选择→保存→重开回显→清除绑定，原预设保留，未完成项禁用，空列表及删除后的提示，以及 320dp、1.3 倍字体、长名称省略时输入框／下拉框／选项的左右边界一致。另在先前空白模拟器执行受迁移影响的历史回归 **37/37 通过**（37.793 秒）。截图为最终测试自动截取的[窄屏大字体下拉框](<../dist/persona-prompt-narrow-large-font-verified.png>)；当前模型不支持图片输入，未将坐标断言等同于人工目视验收。

首轮设备测试发现整卡片空 `clickable` 合并了滚动语义，使表单末尾字段被误判为可见；两个模型弹窗改用项目已有 `dialogContentTouchShield`，外观尺寸不变，并验证标题区域点击保持弹窗。嵌套列表测试显式滚动外层表单后再执行真实点击，不用直接调用回调替代交互。原模拟器在最终复验前断开，改用独立端口只读实例完成测试；失败及成功日志、19 项功能源码／测试指纹保存在被忽略的 `.local-backups/persona-prompt-verification/`。本轮未调用真实供应商、操作正式用户数据、构建正式 Release 或发布远端；临时只读模拟器在测试后关闭。

## 规则偏好“退出多选”截图校正（本地）

用户指出交付图未显示“退出多选”。核对确认产品代码已在“全选”左侧调用退出按钮，动作清空选择并返回普通模式；当前界面和测试源码的 SHA-256 与上一轮 26 项通过的隔离输入一致。本轮发现 `adb pull` 将新图放入已存在目录的 `preference-rules-screenshots/` 子目录，而导图脚本仍读取父目录旧图；上一轮“新图”与旧对照图的 SHA-256 完全相同，不能作为新按钮的截图证据。

已修正导出脚本，固定读取实际新图并记录完整相对路径、修改时间和 SHA-256；Windows 内置离线 OCR 确认真实原图及最终[批量模式整图](<../dist/rule-preferences-batch-exit-verified.png>)均包含“退出多选”和“全选”，且退出文字位于全选左侧、同一行。另提供[按钮位置局部图](<../dist/rule-preferences-exit-control.png>)，仅加红框定位、未重绘界面文字；上一轮[对照图](<../dist/rule-preferences-batch-close-and-exit.png>)也已从正确来源重新导出。本轮未修改产品代码或重新执行设备测试，保留上一轮26项结果的实际覆盖范围，未操作其它会话的模拟器。原始OCR及来源记录保存在本会话忽略目录。

## 规则偏好批量关闭与退出多选修正（本地）

按用户纠正，多选底部固定为“删除 / 关闭 / 启用”；“关闭”将选中规则批量设为停用，“启用”固定设为启用。在“全选”左侧新增“退出多选”，仅清空选择并回到普通模式。批量写入成功后返回普通模式，失败保留选择供重试；空选或读取中禁用批量写入，保存中同时禁用退出。

JDK 17、Gradle 8.9 离线、Gradle 4 GiB / Kotlin daemon 3 GiB、单 worker：本次规则实现修改后的整仓 JVM 和 Release Lint 以 BUILD SUCCESSFUL 结束，耗时 7 分 50 秒。132 套件、1170 项 JVM 中 1169 通过，1 项真实供应商探测按原规则跳过，0 失败 / 错误；Release Lint 0 errors、35 warnings。该检查完成后另会话继续修改创作人格界面，未将其后续改动视为已通过本轮完整检查；随后主工程 AndroidTest Kotlin 编译通过（46 秒）。

Android 15 独立应用 `com.lianwenqi.ruleprefverification` 的真实 Compose 仪器回归 **26/26 通过**，耗时 134.05 秒。覆盖混合启停的准确 ID、已全启用仍可批量启用、批量关闭失败重试、退出不写入且重进清空选择、空选/读取中/保存中状态，并核对普通及窄屏大字体下“退出多选”位于“全选”左侧且不重叠。11 项实际界面及依赖源码原样同步到隔离工程，Debug 与 AndroidTest 打包通过；回调使用内存夹具。最新截图见[关闭与退出多选对照](<../dist/rule-preferences-batch-close-and-exit.png>)。临时两包已卸载，专用只读模拟器已关闭；未覆盖正式应用或操作用户数据。

## 当前工作区整合 Release（4.9.8 / 114，Room 44，本地）

整合创作人格正文、阅读书签与定位/布局、命名全局规则与新版编辑界面、停止/断流内容保留和供应商结束原因处理。整合前已通过完整 JVM（131 套件1165项，1164通过、1项真实供应商探测跳过）、AndroidTest Kotlin编译及Release Lint（0 errors）；源码与该轮791项冻结输入一致。发布准备清理一条临时编译诊断注释并补齐整合说明；另根据复查发现的SQLite单行读取边界，在书签保存入口限制正文与备注合计UTF-8容量，并补充边界和拒绝后保留原数据的测试。最终提交需重新完成整仓验证。

对冻结的提交候选重新执行上述三项检查，通过后提交同一份输入，再以正式签名构建Release；签名需与原正式包一致，核对版本、非debuggable、仅arm64-v8a、16KiB对齐、ZIP完整性、源码输入及内嵌提交号。最终运行结果、实际提交、APK SHA-256及未覆盖边界随包写入`dist/`的整合版构建信息和测试说明，原正式安装包保留。此次不自动上传远端、不覆盖设备应用或调用真实供应商；旧的独立界面设备记录不代替本次整包覆盖升级验证。

## 规则偏好弹窗设计稿重做（本地未发布）

依据规则偏好弹窗设计稿，改为浅灰底、白色卡片、紫色选择边框与圆形勾选；普通模式底部为“新建 / 完成”，长按卡片进入多选，底部切换为“删除 / 关闭 / 启用或停用”。“关闭”退出多选并清空选择；卡片右上角与批量启停直接保存，删除仍确认。卡片支持编辑、复制原始正文、展开与收起，长正文展开后在不超过 160dp 的区域内部滚动；实时列表移除删除确认中的目标时返回列表，避免持续提交已失效 ID。实现见[规则弹窗](<../app/src/main/java/com/lianwenqi/app/agent/ui/AgentPreferenceRulesDialog.kt>)。

JDK 17、Gradle 8.9 离线：将本次弹窗、既有编辑器及其实际依赖共 11 项源码原样复制到被忽略的独立验证工程，输入 SHA-256 核对一致；Debug 应用 / AndroidTest 打包与 Release Lint 通过。隔离 Lint 为 0 errors、1 warning，仅临时宿主 Manifest 未设置应用图标。Android 15 只读临时模拟器（API 35，1080×1920），独立应用包 `com.lianwenqi.ruleprefverification` 定向仪器测试 **26/26 通过**，耗时 87.194 秒：普通/长按多选转换、全选/空选/退出、精确 ID 的直接启停/批量启停与删除、保存中禁用/失败重试、剪贴板原文和无写入、160dp 内滚动、命名编辑/草稿保留、4000 字正文、40 条窄屏大字体与键盘下固定操作，以及实时删除目标失效后重新确认。测试渲染真实 Compose 界面，回调使用内存夹具，不等同于仓储或完整 Agent 链路验证；测试代码见[交互用例](<../app/src/androidTest/java/com/lianwenqi/app/agent/ui/AgentPreferenceRulesUiTest.kt>)。

首轮 25 项中复制测试误在断言时重建带当前时间戳的规则对象，修正为固定原始集合后保留全部断言，并新增实时删除边界用例，完整重跑全部通过。原始失败/成功日志、输入清单与截图保存在被忽略的 `.local-backups/rule-preferences-session-865fe8b6/`；另提供[普通/批量模式实际截图对照](<../dist/rule-preferences-normal-and-batch.png>)。当前模型不支持图片输入，本轮未声称已完成截图的人工目视验收。

整仓检查在同工作区正在改造的创作人格模块处出现编译错误，未完成整包集成验证；上述通过结果仅适用于原样抽取的规则界面验证工程。本轮未生成正式应用 APK、修改版本或数据库、覆盖正式应用、操作真实用户数据、请求真实供应商或发布远端。临时宿主及测试包均已卸载，仅关闭本会话启动的只读模拟器。

## 创作人格自然语言改造（4.9.8 / 114，本地未发布）

按最终用途重写为场景素材、章节整理和人格正文，删除旧六维完整性、证据审核、置信度门槛与复杂响应解析。模型输出普通中文；本地保存、任务代次、完整响应及非空检查保留。界面只保留人格、作品和历史，旧报告可手动改写，复制正文与人工修订/原稿恢复保持。

JDK 17.0.20.1、Gradle 8.9，离线、Gradle 6 GiB／Kotlin daemon 4 GiB、单 worker：最终完整运行 6 分 59 秒，以 BUILD SUCCESSFUL 结束，60 项任务中 15 项执行、45 项复用。JVM 131 套件 1165 项中 1164 通过、1 项真实供应商缓存探测按原规则跳过，0 失败／错误；创作人格 6 套件 58 项全部通过。AndroidTest Kotlin 编译通过；Release Lint 源码分析执行，结果为 0 errors、35 warnings、47 information。791 项冻结输入的文件集合与 SHA-256 核对一致。

首轮因测试误用取消异常的对象身份断言失败，改为检查取消类型、原始异常链及单次调用后完整重跑通过；产品取消行为未因此修改，首轮失败日志保留。已将旧协议测试替换为自由文本、长篇素材、失败续跑、迟到响应与正文存储测试，不将旧套件数量当作本轮基线。原始日志与输入清单位于被忽略的 `.local-backups/persona-writing/`；本轮未生成安装包。

本轮不调用真实供应商、不覆盖设备应用、不操作正式用户数据。设备 UI、正式覆盖升级及真实文学质量未以本地假响应代替验证。

## 创作人格汇总超长及输出截断修复（4.9.8 / 114，Room 43，本地未发布）

修复章节／阶段汇总超出 6000 字符而中断：提示词目标 4200 字符，硬上限保留且包括模型 contradiction_notes；输出 Token 目标 8192，仍受配置和上下文约束。长度或明确截断最多请求三次，持续失败只二分当前失败组；成功其他组及子汇总用确定性检查点复用，再继续合并。空正文输出上限新增结构化类型，网络断流／HTTP 文案不误触发拆分。未定位支持／反例引用完整留为待核对说明，原文证据不裁剪、不伪造；详情及边界见[重构记录](<CREATIVE_PERSONA_VALUES.md>)。

基于上一母题修复已验证快照的 12 文件补丁，790 项输入前后哈希一致，保留 explanation 和母题状态修复，不改协议 2 或 Room 43，未混入其他功能的后续改动。JDK 17.0.20.1、Gradle 8.9、离线、Gradle 6 GiB／Kotlin daemon 4 GiB、单 worker：最终 JVM 131 套件、1227 项中 1226 通过、1 项真实供应商配置探测跳过、0 失败／错误；创作人格 137 项全部通过，其中母题状态 12、explanation 14 项，另有本地三种 API 输出上限回归 3 项通过。AndroidTest Kotlin 编译通过；Release Lint 0 errors、35 warnings、46 information，源码分析实际执行，内容未变报告由 Gradle 复用。整体验证 6 分 51 秒、60 项任务中 11 项执行；签名 Release 构建 2 分 42 秒、53 项中 11 项执行。

拆分恢复回归严格核对七次汇总请求，并验证模拟发布失败后恢复不重复成功场景／汇总／审核；不是对所有拆分中途暂停位置的设备验证。实际原供应商完整 JSON 未取得。成功且有效的场景可复用，提示词和输出预算变化可能使旧摘要及下游检查点重新计算并产生模型费用。未调用真实供应商、未安装本轮设备包或操作正式用户数据。

交付[汇总超长修复 APK](<../dist/lianwenlu-release4.9.8-persona-digest-overflow-fix.apk>)，27,408,326 字节，SHA-256 `816ae1443e751ebdcea935a9ec32443b0432ec0fc05649cb96ea6d89cea6aabb`；正式证书与上一包一致，包名／版本、非 debuggable、仅 arm64-v8a、16 KiB 对齐和 ZIP 完整性通过。附[续跑和测试说明](<../dist/lianwenlu-v4.9.8-persona-digest-overflow-fix-test-notes.md>)、[构建信息](<../dist/lianwenlu-v4.9.8-persona-digest-overflow-fix-build-info.json>)及[输入清单](<../dist/lianwenlu-v4.9.8-persona-digest-overflow-fix-source-manifest.json>)。实际主工作区／构建 HEAD 和原生依赖一致，AGP 链接工作树内嵌 revision 缺失（NO_VALID_GIT_FOUND）如实记录；输入哈希另行核验。旧包保留，未提交或发布远端。

## 创作人格章节／阶段母题状态修复（4.9.8 / 114，Room 43，本地未发布）

针对用户报告“章节或阶段汇总：母题验证状态无效”，补汇总母题完整示例及三种允许状态，区分自由文本未知与状态枚举。场景／阶段解析对结构有效但未知的字符串状态保守降为 UNCERTAIN、置信度最多0.49并记录固定复核说明；支持、反例、含义和原上下文均保留。结构、引用、置信度和模型预算先验证，不能借降级修补无效数据；全书母题、假设及审核仍严格校验。更多行为边界见[重构记录](<CREATIVE_PERSONA_VALUES.md>)。

基于上一 explanation 修复包源码快照的四文件补丁，未回退引用修复，不改协议2或数据库结构，保留已有Room43；不混入其他功能的后续工作区改动。JDK17.0.20.1、Gradle8.9、离线、Gradle6GiB/Kotlin daemon4GiB、单worker：JVM 130套件1217项中1216通过、1项真实供应商配置探测跳过、0失败／错误，创作人格130项、新母题状态12项全部通过。AndroidTest Kotlin编译通过；Release Lint通过：0 errors、35 warnings、46 information，源码分析任务实际执行，报告内容未变由Gradle复用；整组验证耗时12分16秒（60项任务中17项实际执行）。正式签名构建2分21秒通过，789项输入前后哈希一致，基线提交与原生依赖保持一致。APK包名/版本、非debuggable、仅arm64-v8a、16KiB对齐、ZIP完整性通过，证书SHA-256与前正式修复包相同。交付[母题状态修复APK](<../dist/lianwenlu-release4.9.8-persona-motif-status-fix.apk>)，27,391,942字节，SHA-256 `a58acf053f7aa1603612974536447289bc32db73e3c49dbb40fd78759c01ecbe`，附[使用与测试说明](<../dist/lianwenlu-v4.9.8-persona-motif-status-fix-test-notes.md>)及[构建信息](<../dist/lianwenlu-v4.9.8-persona-motif-status-fix-build-info.json>)。AGP未嵌入revision、返回NO_VALID_GIT_FOUND，实际HEAD与输入哈希已另行核验；未声称不存在的内嵌比对通过。旧APK保留，未提交或发布远端。

原始响应及实际状态值未取得，构造样本覆盖该错误类别，不声称复现原供应商响应。成功场景在协议2中继续复用，提示词变化会使旧摘要、全书和审核检查点可能重算，继续分析仍可能消耗模型费用。测试验证同补丁内的恢复复用，未访问真实供应商、安装设备包或修改用户数据。

## 书签切换恢复半宽（4.9.8 / 114，Room 43，本地未发布）

按用户最后确认，保留刚调整后的 12sp 字号、18sp 行高与至少 34dp 按钮高度，仅将“目录 / 书签”改为左右各占整行一半，去掉固定 64dp 宽和两项间隔；24dp 选中下划线继续在对应项中居中。紫色空心状态、通用删除确认和输入光标对齐均保留。

JDK 17、Gradle 8.9 离线重新构建成功；788 个构建输入的前后哈希一致，相对上一轮仅目录页签所在源文件变化。JVM 129 套件、1205 项中 1204 通过、1 项真实供应商探测跳过、0 失败 / 错误；AndroidTest Kotlin 编译与 Debug 应用 / 测试包通过。本次宽度微调未重跑全项目 Release Lint；紧接本轮之前的完整 UI 验证为 0 errors、35 warnings、46 information，详见下一条记录。

最新包在 MuMu Android 15 定向回归 **13/13 通过**。另对常规及窄屏大字号目录截图作像素位置核对，两个标签与选中下划线均处于左右半区中心。重新备份后覆盖安装，48 张既有业务表按原字段逐行一致，包括原有两条书签；用户偏好、私有资源、外部文件、通知权限保持，测试数据与截图已清理，数据库完整性及外键检查通过。

已安装并重新打开[最终半宽布局 Debug APK](<../dist/lianwenlu-debug4.9.8-reader-bookmarks-halfwidth.apk>)，64,477,763 字节，SHA-256 `7ea3e2eaf9e3d8285579525771c67f02f8d93bc7f3ea9dd0409eaca6755c9393`；签名与原包一致，包名 / 版本、Debug 标记、arm64-v8a + x86_64、ZIP 完整性和 16 KiB 对齐通过，设备 APK 哈希与交付包一致。附[使用与验证说明](<../dist/lianwenlu-reader-bookmarks-halfwidth-test-notes.md>)、[构建信息](<../dist/lianwenlu-reader-bookmarks-halfwidth-build-info.json>)；原始记录保留于被忽略的本轮半宽布局验证目录。未请求真实供应商或发布远端，真实手机和其他 Android 版本未验证。

## 书签界面尺寸、描边与输入对齐（4.9.8 / 114，Room 43，本地未发布）

按用户反馈缩小“目录 / 书签”切换项：12sp 字号、64dp 宽、至少 34dp 高；当前页书签使用随主题强调色变化的紫色空心描边。删除入口复用项目通用 DeleteConfirmDialog，保留取消与删除中保护。添加 / 编辑共用字段统一完整文字样式、行高度量和首行基线，备注居中、内容顶部对齐。

JDK 17、Gradle 8.9 离线构建全部通过；788 个构建输入的前后 SHA-256 一致。JVM 129 套件、1205 项：1204 通过、1 项需真实供应商的探测跳过、0 失败 / 错误；AndroidTest Kotlin 编译与两种 Debug APK 打包通过。Release Lint 为 0 errors、35 warnings、46 information，未新增错误。

MuMu Android 15 定向设备回归 **13/13 通过**：实际添加 / 编辑弹窗空框中文提示、横向起点、首行基线及空白 / 中文 / 长单行 / 多行光标 2 项，真实 ReaderScreen 紫色像素与空心中心、同页编辑、Room 重进恢复及通用删除取消 / 确认 1 项，书签表单与列表 3 项，既有目录 7 项。

安装前重新备份原应用及数据，安装后 48 张既有业务表按原字段逐行一致（内置说明书更新），包括原有两条书签；用户偏好、私有资源、外部文件与通知权限核对保留，临时书章 / 书签和测试截图已清理。唯一私有文件变化确认为 AndroidX ProfileVerifier 的 profileInstalled 安装优化缓存，未回写旧缓存；数据库保持 v43，完整性与外键检查通过。

已安装[界面修正 Debug APK](<../dist/lianwenlu-debug4.9.8-reader-bookmarks-ui-refined.apk>)，64,477,973 字节，SHA-256 `abe1fa0fc89f7106c361559207ae72aeb0ffd4ebae4c839b89c938ffc0ae87c8`；与原模拟器包签名相同，包名 / 版本、Debug 标记、arm64-v8a + x86_64、ZIP 完整性及 16 KiB 对齐通过，设备实际 APK 哈希与交付文件一致且已打开。附[使用与验证说明](<../dist/lianwenlu-reader-bookmarks-ui-refined-test-notes.md>)和[构建信息](<../dist/lianwenlu-reader-bookmarks-ui-refined-build-info.json>)。原始记录在被忽略的本轮书签界面验证目录；本轮未请求真实供应商或发布远端。

## 阅读预览书签与 MuMu 安装（4.9.8 / 114，Room 43，本地未发布）

按用户提供的两份 UI 实现预览顶栏书签入口、当前页红色状态、可选备注与可编辑摘录、目录 / 书签页签、阅读位置排序、编辑 / 删除与原文定位。书签使用原正文 UTF-16 字符锚点；42→43 仅新增书签表及索引，删章 / 删书级联清理。Agent 未写入草稿禁用书签，书签暂不随书籍复制或现有备份 ZIP 导出。实现见[书签界面](<../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderBookmarkUi.kt>)、[字符映射](<../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderBookmarkPosition.kt>)及[仓储](<../app/src/main/java/com/lianwenqi/app/data/ReaderBookmarkRepository.kt>)。

JDK 17.0.20.1、Gradle 8.9、离线、Gradle 堆 6 GiB、Kotlin daemon 4 GiB、单 worker：最终 JVM、AndroidTest Kotlin 编译、Debug / 测试包及 Release Lint 合并以 BUILD SUCCESSFUL 结束（9 分 33 秒）。129 套件、1205 项 JVM 中 1204 通过、1 项真实供应商探测跳过、0 失败 / 错误；Lint 0 errors、35 warnings、46 information。787 个构建输入前后 SHA-256 一致，保留工作区其他未提交功能。

MuMu Android 15（emulator-5554）定向仪器回归 **68/68 通过**：真实 ReaderScreen 添加 / 红色像素 / Room 恢复 / 编辑 / 删除 1、滚动短章 / 缩短正文 / 同帧重排 4、五种翻页字符定位 5、书签弹窗 / 列表 3、书签仓储与迁移 10、既有阅读器 38、历史迁移 7。滚动重排曾出现“新文字已按 416px 测量，结果仍归入旧 576px 键，宽度更新后相同结果不再回调”，改为按章节保留实际结果，并统一核对文本、宽度、density/fontScale 与指定排版属性；未加固定延时或放宽原断言。旧设备测试字节码引用过期接口，经完整重编后重跑通过，首轮失败日志保留。

覆盖安装前已备份原应用私有数据、外部文件、安装包与权限。MuMu 原 v39 数据库升级至 v43 后 integrity_check 为 ok，foreign_key_check 无错误；37 张既有业务表按原字段逐行比对一致（内置说明书随新资源更新），用户偏好保持，唯一内部偏好变化为 manual_signature。临时书章、书签、截图与 UI dump 已清理，外部文件字节与备份一致，通知权限和临时日志开关已核对恢复。

交付并已安装[MuMu Debug APK](<../dist/lianwenlu-debug4.9.8-reader-bookmarks-mumu.apk>)，64,475,518 字节，SHA-256 `0449aa3fb7a1ef94dda177cffe1fca868038f87c48840dcfeeadd5d11a0f02de`。签名与原模拟器调试包一致；包名 / 版本、Debug 标记、arm64-v8a + x86_64、ZIP 完整性与 16 KiB 对齐通过，设备实际 APK 哈希与交付文件一致且启动成功。附[使用与测试说明](<../dist/lianwenlu-reader-bookmarks-test-notes.md>)、[构建信息](<../dist/lianwenlu-reader-bookmarks-build-info.json>)、[源码清单](<../dist/lianwenlu-reader-bookmarks-source-manifest.json>)、[校验文件](<../dist/lianwenlu-debug4.9.8-reader-bookmarks-mumu.apk.sha256>)；原始记录位于[最终构建日志](<../.local-backups/reader-bookmarks-final-build.log>)及[设备汇总](<../.local-backups/reader-bookmarks-mumu-validation/instrumentation-results.json>)。本轮未请求真实供应商、未运行 connected / UTP、未发布远端；真实手机、多 Android 版本及跨设备备份未验证。

## 创作人格嵌套证据 explanation 漏字段修复（4.9.8 / 114，本地未发布）

针对用户报告缺少 `$.value_signals[0].supporting_evidence[0].explanation`，补完整嵌套证据示例，重试明确只禁止 JSON 外说明、保留 JSON 内 explanation；只允许 scene/digest 当前响应内同场景、同原文和偏移且说明唯一的顶层证据复用已有说明。无唯一来源仍受控重试，不凭观察或假设造理由，全书结论和审核继续严格校验。创作人格协议保持 2；从包含现有书签 Room 43 的独立工作树快照构建，本次四文件补丁未改数据库。

JDK 17.0.20.1、Gradle 8.9、离线、Gradle 堆 6 GiB、Kotlin daemon 4 GiB、单 worker：全量 JVM、AndroidTest Kotlin 编译、Release Lint 合并以 BUILD SUCCESSFUL 结束，耗时 14 分 8 秒。129 套件、1205 项中 1204 通过、1 项真实供应商配置探测跳过、0 失败/错误；创作人格 118 项全通过，其中新增 explanation 回归 14 项，包括同身份复用、冲突/错误类型拒绝、偏移歧义、精确定位、有限重试，以及复用已成功场景后完成发布。Lint 0 errors、35 warnings、46 information。788 个输入按 SHA-256 核对一致；四个补丁文件与主工作区相同。

原文引用、解释唯一性、现有说明不被覆盖和全书/审核范围由只读复核确认。用户完整原始响应未取得，手写样本仅复现所报路径；本轮未调用真实供应商、未执行设备测试或修改用户数据。覆盖安装修复包后原失败档案使用同一场景模型“重试失败项目”，成功场景保留；失败场景及后续指纹变化的汇总/审核可能消耗模型额度。实际交付[场景证据修复 APK](<../dist/lianwenlu-release4.9.8-persona-evidence-fix.apk>)，27,391,942 字节，SHA-256 `9457c19707a33e8b5bac78071c2bfb3fcfd02ea271aff3cf816ad2787a653b44`，版本保持 4.9.8 / 114、Room 43。Release 以 BUILD SUCCESSFUL 结束（19 分 54 秒）；签名与既有正式包一致，包名/版本、非 debuggable、仅 arm64-v8a、16 KiB 对齐和 ZIP 完整性通过。附[安装说明](<../dist/lianwenlu-v4.9.8-persona-evidence-fix-test-notes.md>)及[构建信息](<../dist/lianwenlu-v4.9.8-persona-evidence-fix-build-info.json>)。AGP 在链接工作树未采集到 Git revision，APK 中为 NO_VALID_GIT_FOUND；已记录此项缺失，实际两个目录 HEAD 一致并逐项核对 788 个输入哈希。首轮测试语法和 Windows 工作树预检问题修正后完整重跑通过，旧包保留、未提交或发布远端。更多细节见[重构记录](<CREATIVE_PERSONA_VALUES.md>)。

## 创作人格六大深层价值观重构（4.9.8 / 114，Room 42，本地未发布）

当前创作人格已整体替换为六大作品价值观，新增可检验假设、象征母题、主动反例搜索与替代解释审核。41→42 先完整归档旧九表、人工修订与 AI 备份，再替换当前报告结构；原文、章节场景及 UTF-16 索引保留，升级后不自动调用模型。完整修改清单与分析边界见[重构记录](<CREATIVE_PERSONA_VALUES.md>)。

JDK 17.0.20.1、Gradle 8.9、离线、Gradle 6 GiB 堆、Kotlin daemon 4 GiB、单 worker：全量 JVM、AndroidTest Kotlin 编译与 Release Lint 合并检查成功（22 分 37 秒）。127 套件、1184 项中 1183 通过、1 项真实供应商探测跳过、0 失败/错误，创作人格 104 项全通过；Lint 0 errors、35 warnings、46 information。

Android 15 只读隔离模拟器、独立应用 `com.lianwenqi.app.personavaluesv2test` 定向设备回归 **76/76 通过**：新迁移/归档回滚 3、仓储/修订 16、任务控制/恢复/发布 16、严格导入 6、Compose UI 12、既有文风导入 10、既有迁移/规则/模型绑定 13。覆盖超过 2 MiB 的旧场景/检查点、NUL 与 emoji、跨档案历史隔离、归档失败回滚、维度修订后总览与检索同步、证据唯一归属及旧协议恢复栅栏。测试两包已移除；未运行 connected/UTP 或覆盖正式应用。

首轮设备最后三项旧迁移夹具未移除当前创作人格表就回设旧版本，造成结构与版本不一致。修正四份 AndroidTest 文件，先检查空表再移除旧版本不存在的表，保留数据与迁移断言；重编并完整重跑七组通过。773 项最终清单仅在这四份测试文件与全量验证清单不同，产品、构建、资源及 JVM 输入与全量验证和 Release 构建一致。首轮 Kotlin 编译的阅读器 API 引用问题已在统一验证前更新。失败日志保留，未放宽检查或修改产品迁移来适应错误夹具。

本地 Release 构建成功（3 分 28 秒），交付[价值观重构 APK](<../dist/lianwenlu-release4.9.8-creative-persona-values-v2.apk>)，27,326,130 字节，SHA-256 `913764611e03e3ad3ac5c44f0830378c9eef6f1e9281942db294389144d94089`。正式证书与既有 4.9.8/统一修复包一致，包名/版本、非 debuggable、仅 arm64-v8a、16 KiB ZIP 对齐、ZIP 完整性与 VCS 基线均核验。附[校验文件](<../dist/lianwenlu-release4.9.8-creative-persona-values-v2.apk.sha256>)、[构建信息](<../dist/lianwenlu-v4.9.8-creative-persona-values-v2-build-info.json>)、[安装与测试说明](<../dist/lianwenlu-v4.9.8-creative-persona-values-v2-test-notes.md>)、[源码输入清单](<../dist/lianwenlu-v4.9.8-creative-persona-values-v2-source-manifest.json>)。既有安装包保留，未提交、推送或发布远端。

未请求真实供应商或操作正式用户数据。真实文学分析质量、正式覆盖升级、强杀/重启、真实前台 WorkManager、通知与后台权限及多机型未验证；创作人格数据尚不在现有书籍/文风备份 ZIP 内。原始日志与差异保存在被忽略的 `.local-backups/persona-values/`。

## 全屏阅读预览进入布局稳定（4.9.8 / 114，本地未发布）

开启全屏阅读时，先铺出阅读底色并收起输入法，等待系统栏隐藏、Insets 归零且实际视口连续稳定 120 ms 后，再创建正文与菜单；系统拒绝隐藏系统栏时最多等待 1 秒，非全屏进入立即显示。就绪状态只在首次进入等待，临时唤出系统栏、旋转或修改全屏选项不会再次移除正文。阅读进度恢复、保存与焦点请求在内容就绪后启动；阅读路由取消进入淡入，避免旧页面在系统栏切换时透出。实现见 [ReaderEntryLayout](../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderEntryLayout.kt)、[ReaderScreen](../app/src/main/java/com/lianwenqi/app/ui/screens/ReaderScreen.kt) 与[阅读路由](../app/src/main/java/com/lianwenqi/app/ui/navigation/AppNavigation.kt)。既有翻页/章内定位修复保留。

JDK 17、Gradle 8.9、离线：已核对同工作区本次共享构建的日志及新生成报告，`:app:testDebugUnitTest`、`:app:compileDebugAndroidTestKotlin`、`:app:lintRelease` 合并执行以 BUILD SUCCESSFUL 结束，耗时 22 分 37 秒；127 套件、1184 项中 1183 通过、1 项真实供应商探测跳过、0 失败，Release Lint 为 0 errors、35 warnings。Debug / Release 均包含本次实现的编译输出，新增 [ReaderEntryLayoutUiTest](../app/src/androidTest/java/com/lianwenqi/app/ui/screens/ReaderEntryLayoutUiTest.kt) 的四项场景已完成 Kotlin 编译。本会话启动的重叠构建在确认另一个会话写入相同构建目录后主动取消；上述成功结果取自之后完成的共享构建，未将取消任务算作成功。

验证边界：设备枚举只见 offline 模拟器，没有安装或执行上述 UI 测试，也没有确认真实手机的系统栏动画效果。本次没有生成新的交付 APK、改变版本或调用真实供应商。静态与编译检查通过只代表代码验证；不同 ROM、分屏及从编辑页带键盘进入的实际过渡仍需设备复测。

## 创作人格与断流/停止回复统一验证（4.9.8 / 114，Room 41，本地未发布）

合并创作人格 JSON 兼容、检查点预算/引用偏移/人物置信度边界与断流回复保留、停止后直接保存、同章继续发送上下文和等待保存时切换会话/再次停止的代次保护。JDK 17.0.20.1、Gradle 8.9、离线、6 GiB 堆、最多两个 worker：全量 JVM、AndroidTest Kotlin 编译、Release Lint 以 BUILD SUCCESSFUL 结束，耗时 37 分 54 秒。127 套件、1161 项中 1160 通过、1 项真实供应商缓存探测跳过、0 失败/错误，创作人格 81 项全通过；Lint 0 errors、35 warnings、46 information。本轮没有设备仪器测试或真实供应商请求。

首次单独 Release 打包 profile 为 2 分 22.59 秒，主要任务为 lintVitalAnalyzeRelease（2 分 7.69 秒）与 dexBuilderRelease（1 分 9.43 秒，任务有重叠）。整组验证期间线程快照显示 Lint 在 Kotlin FIR/UAST 和 Compose 检查中推进，没有发现死锁或持续 GC 压力；系统存在资源竞争，但没有足够证据将单个应用认定为根因。命令执行器重定向留下空日志后，使用原生子进程做增量确认，10 秒以成功退出并保存日志；核验脚本兼容 aapt2 的 minSdkVersion 输出键名后核验通过。未跳过检查或修改产品源码来规避失败。

交付 [统一修复 APK](<../dist/lianwenlu-release4.9.8-combined-fixes-20261210.apk>)，27,260,178 字节，SHA-256 `3d9b59737fd5e94b417339dfcd23b4aa7a4685b0a5e0a7f17cce43e26b505bf2`。正式签名与既有 4.9.8 相同，包名/版本、非 debuggable、仅 arm64-v8a、16 KiB ZIP 对齐、ZIP 完整性及 VCS 基线均核验；766 项构建输入哈希前后一致。本地未提交改动由源码清单标识，旧正式包保留。附 [构建信息](<../dist/lianwenlu-v4.9.8-combined-fixes-20261210-build-info.json>) 与 [自测说明](<../dist/lianwenlu-v4.9.8-combined-fixes-20261210-test-notes.md>)；未安装正式应用、修改设备用户数据或发布远端。真实供应商原始失败响应、设备交互与覆盖升级仍待用户自测。

## 创作人格 JSON 响应兼容修复（4.9.8 / 114，Room 41，本地未发布）

用户反馈分析持续报“JSON字段或类型不完整”。修正异常捕获顺序并保留受控的阶段/字段/长度错误；兼容声明字段的驼峰别名、单项列表、非核心默认字段空值、完整对象外围说明和闭合围栏；省略编码默认值以避免空人物字段及空偏移导致的长度误判，重试在完整原文与预算内附具体原因及可容纳的前次响应。必需六维/证据、冲突命名、无效置信度、截断、多对象及追加数组继续拒绝，原文精确匹配和语义审核保持。细节及恢复方式见[创作人格 V1 交付记录](CREATIVE_PERSONA_V1.md)。

JDK 17.0.20.1、Gradle 8.9、离线、6 GiB 堆、单 worker：全量 JVM、AndroidTest Kotlin 编译、Release Lint 合并执行成功（9 分 21 秒）。127 套件、1148 项中 1147 通过、1 项真实供应商探测跳过、0 失败/错误；创作人格 74 项全通过，新增手写响应兼容性 17 项。Lint 0 errors、35 warnings、46 information。首轮唯一失败为语法测试夹具使用了树解析器可接受的裸词，改用明确缺逗号样本后保留断言并完整重跑；日志保留，未放宽校验或关闭检查。

本地 Release 构建成功（1 分 55 秒），交付 [JSON 修复 APK](../dist/lianwenlu-release4.9.8-creative-persona-json-fix.apk)，27,260,142 字节，SHA-256 `884cfc68833139a3069fef124571593bb885a911d688f615993c76550b8da20b`。正式签名与既有两包一致、版本/包名、非 debuggable、仅 arm64-v8a、16 KiB ZIP 对齐及 ZIP 完整性均核验。764 个构建输入前后 SHA-256 一致；包含本地未提交改动，APK VCS revision 仅指基线，源码清单与任务状态随构建信息交付。旧正式包和创作人格初版保留。

本轮未请求真实供应商、覆盖正式应用或重跑设备测试；原失败响应未取得，不能把构造样本等同于用户实际故障响应。先前 63 项隔离设备结果属于 V1 初版，本修复需由用户在原供应商上复测。原始日志及源码清单位于被忽略的 `.local-backups/persona-v1/protocol-fix/`，附件位于 `dist/`；未发布远端。

## 创作人格分析 V1 本地交付（4.9.8 / 114，Room 41，未发布）

新增设置 → 通用 → 创作人格分析，完成单作品导入、章节/场景索引、分层六维分析、结构化规则、支持/反例及原文定位、人工修订和恢复、后台任务控制及事务发布。修复汇总/审核检查点封装不一致导致的重复调用、旧提示词自动恢复混用协议、取消调度失败阻断删除、原文删除失败丢失清理引用，以及完整作品导入接受超限前缀/缺章 EPUB 的问题；既有文风导入默认行为保持。实现与完整边界见[创作人格 V1 交付记录](CREATIVE_PERSONA_V1.md)。

JDK 17.0.20.1、Gradle 8.9、离线、6 GiB 堆、单 worker、Kotlin 进程内编译：全量 JVM、AndroidTest Kotlin 编译与 Release Lint 合并检查成功（11 分 38 秒）。126 套件、1131 项 JVM 测试中 1130 通过、1 项真实供应商探测跳过、0 失败/错误，创作人格 57 项全部通过；Lint 0 errors、35 warnings、46 information。首轮 JAVA_HOME 路径格式失败已修正后完整重跑，未修改检查规则或 baseline。

Android 15 独立应用 `com.lianwenqi.app.personav1test` 使用定向 `am instrument` 执行 7 组、63 项，全部通过：40→41 迁移 1、仓储 12、任务控制 13、严格导入 6、生产 Compose 界面 8、既有文风导入 10、既有迁移/规则/书籍模型绑定 13。覆盖删除失败后重建仓储重试、数据库回滚保留原文、旧协议恢复栅栏、取消失败不阻断已隔离任务的删除，以及最后一张报告表写入失败时完整回滚旧数据。测试包及测试宿主均已卸载，正式应用安装路径前后一致；未运行 connected/UTP、未操作正式用户数据、未调用真实供应商。

本地 Release 构建成功（2 分 4 秒），交付 [创作人格 V1 APK](../dist/lianwenlu-release4.9.8-creative-persona-v1.apk)，27,243,758 字节，SHA-256 `0125592f72a92b5918344dedb69de88b1ff339f3ab8aa55e5c821a4634b8cece`。包名、4.9.8 / 114、非 debuggable、仅 arm64-v8a、正式签名与既有 4.9.8 一致、16 KiB ZIP 对齐、ZIP 完整性及输出元数据全部核验。762 个构建输入在检查与构建前后逐一核对 SHA-256；包含当前工作区未提交改动，APK VCS revision 仅表示基线提交，源码清单和实际任务状态随构建信息保存。既有正式 APK 保留，未推送或发布远端。

验证边界：模型协议与分析流水线采用本地假响应；真实文学分析质量、正式应用覆盖升级、实际强杀/重启、真实 WorkManager 前台任务与系统后台限制、通知权限及多机型未验证。创作人格尚不包含在现有书籍/文风备份 ZIP 中。原始日志及源码清单位于被忽略的 `.local-backups/persona-v1/`，APK、校验、构建信息和测试说明位于被忽略的 `dist/`。

## v4.9.8 发布前整合验证（versionCode 114）

本次将 4.9.7 发布后的备份/恢复独立页面与文风方案选择、文风阶段保存与失败跳过、Agent 拆书领域规则和文件用途、大纲预览确认写入、重新生成选版、本机代理、非流式长等待、章节覆盖确认及阅读/聊天界面调整统一纳入 4.9.8 / 114。Room 保持 v39，沿用正式签名；图标概念 HTML 留在工作区，不纳入发布提交。

JDK 17.0.20.1、Gradle 8.9、离线、6 GiB 堆、单 worker、关闭并行项目构建及 Kotlin 进程内编译：`:app:testDebugUnitTest`、`:app:compileDebugAndroidTestKotlin`、`:app:lintRelease` 合并执行以 BUILD SUCCESSFUL 结束，耗时 9 分 55 秒。JUnit XML 汇总为 117 套件、1006 项，其中 1005 通过、1 项真实供应商探测跳过、0 失败/错误；Release Lint 为 0 errors、35 warnings（另有 44 information）。构建前后 718 个源码、构建和测试文件逐一核对 SHA-256，无差异；未为消除跳过项而访问真实供应商。

该轮编译覆盖新增拆书规则契约/运行时、文件用途、版本筛选、阶段保存/覆盖元数据、备份兼容、回环代理、非流式取消与阅读系统栏测试。AndroidTest 只完成 Kotlin 编译：设备枚举仅见 offline 模拟器，未安装 APK、执行 connected/UTP 或设备仪器测试；此前各模块的隔离设备结果保留在下方，不能当作本次正式 APK 已设备实测。

发布 APK 从包含本节的提交构建，交付前强制核对源码快照、输出元数据、包名/4.9.8/114、非 debuggable、仅 arm64-v8a、正式证书与已发布 4.9.7 一致、16 KiB ZIP 对齐、ZIP 完整性和 SHA-256；APK VCS provenance 与发布提交比对。最终提交号、构建任务缓存状态、产物大小与所有核验结果随 Release 的 build-info 和测试说明记录。原始日志与来源清单位于被忽略的 `.local-backups/v498-release/`，交付附件位于被忽略的 `dist/`。

未覆盖：正式应用覆盖升级、真实 vivo/PG Proxy 连接、完整 Agent UI→停止→WorkManager→重新生成闭环、真实供应商提取/文风质量、通知与后台权限、多机型/Android 版本。本轮没有修改用户设备数据或调用真实供应商。

## 4.9.7 文风方案独立多选备份与恢复（本地未发布）

新增文风方案独立分区，备份只列出已保存且通过分析协议校验的结果，支持搜索、多选、全选/清空及仅文风导出；恢复按清单下标逐项选择，兼容旧 ZIP 中无原 ID 的方案。书籍关联方案标记随书备份/恢复并重映射绑定，同名方案复用本机结果而不覆盖。两页沿用原圆角卡片、紫色选中态及浅深色配色。

在隔离 worktree 使用 JDK 17、离线、6 GiB 堆、单 worker 完成 JVM 107 套件共 881 项：880 通过、1 项真实供应商探测跳过、0 失败/错误；AndroidTest 编译、Release Lint（0 errors、35 warnings）、独立 Debug 与测试包构建通过。Android 15 隔离应用 `com.lianwenqi.app.backuptest` 15/15 设备回归通过，覆盖多方案仅文风 ZIP 往返、按下标选择恢复、取消独立方案后保留书籍绑定、同名复用、旧档案及原备份/封面功能；真实 Compose 测试覆盖多选与清空禁用、保存状态模拟恢复、旧 ZIP 仅恢复勾选方案。额外旧文风兼容设备用例 6/6 通过，合计设备验证 21/21；测试后两套隔离包已卸载。正式应用安装路径未变，未请求真实供应商。

页面截图：[浅色文风备份](../preview/backup-styles-light.png)、[深色文风恢复](../preview/recovery-styles-dark.png)。产品与新增测试已按 SHA-256 核对同步回主目录；结论针对隔离构建，主工作区其他并行修改未在该轮综合复验。未构建或发布正式 APK，版本保持 4.9.7 / 113、Room v39。

## 4.9.7 文风蒸馏阶段保存与失败跳过（versionCode 113，本地未发布）

至少一个成功批次即可保存打开弹窗时的累计结果，不增加模型请求；运行中的后台任务继续，暂停及失败状态保留。失败批次核对文件和字符范围后可手动跳过，以新 generation 继续；成功、跳过、剩余和实际成功字数独立统计。后续保存明确选择更新或另存；更新通过 Room 事务核对原档案版本，保留书籍绑定并拒绝覆盖手动改名或内容编辑。保存意图和收据支持进程中断对账；最终整理失败可保存累计结果，全跳过不整理、不保存。阶段保存保留临时样本，最终档案保存成功才结束任务并清理样本。

JDK 17、Gradle 8.9、离线、6 GiB 堆、单 worker：全量检查以 BUILD SUCCESSFUL 结束，117 套件、1002 项 JVM 测试中 1001 通过、1 项真实供应商探测跳过、0 失败/错误；新增阶段任务与覆盖元数据 17/17 通过。AndroidTest 编译、Release Kotlin 编译、Release Lint（0 errors、35 warnings）和隔离 Debug/AndroidTest 包构建通过。首轮设备发现大字体取消按钮文字布局宽度不足，补充 fillMaxWidth，保留原字形断言，重新编译并构建隔离包成功。

Android 15 隔离应用 com.lianwenqi.app.distillationprogresstest 标准回归 23/23 通过：真实 Room 阶段保存与更新/另存 4 项、生产界面 12 项、后台生命周期 4 项、Worker 与通知统计 3 项。覆盖运行中冻结保存、失败后跳过续跑及重启、最终整理失败保留、绑定不丢失、手动编辑与事务期间竞争编辑保护、保存失败保留输入和收据重试、全跳过禁存。随后实际将系统 font_scale 从 1.0 调为 1.8，界面回归 12/12 通过，检查文字逐行范围、完整末字、无省略和固定操作区可见；验证后恢复 1.0，两套隔离包均卸载，正式应用安装路径不变。

验证范围：全量检查完成后，其他会话修改了 Agent、备份等模块，完整源码清单校验因此报告差异；不将旧全量结果等同于当前整个工作区已复验。文风范围 55 个文件核对，仅弹窗上述一行调整及 AppContainer 的其他 Agent 接线变化；文风保存回调保持。最终设备包已重编并完成上述 35 次测试执行。最终弹窗 SHA-256 为 0567fb03a99842328c3a844260d51c8f40c13c0bf4937b82bde322bb0be235f6。原始日志、源码清单和汇总位于 .local-backups/style-distillation-progress/；未请求真实供应商、未消耗用户额度、未安装或重打正式 APK、未修改发布版本。

预览：[阶段保存浅色](../preview/style-distillation-snapshot-light.png)、[跳过批次浅色](../preview/style-distillation-skip-light.png)、[阶段保存深色大字](../preview/style-distillation-snapshot-dark-font18.png)、[跳过批次深色大字](../preview/style-distillation-skip-dark-font18.png)。真实供应商分析质量、正式覆盖升级及多机型未在本轮验证。

## 4.9.7 Agent 重新生成与本机反代修复（versionCode 113，本地未发布）

消息重复来自展示投影：旧 continuousMessages 同时保留当前任务的父链与停止/暂停任务，把同一提问的不同版本拼成额外对话。现共用 AgentConversationMessages 的按 root 分组选版规则；每轮只展示所选版本，其余独立轮次选最新版本，保留会话级消息、原消息顺序、附件与冻结快照。新建任务前保留上一轮所选问答；执行当前任务时排除该轮的全部版本，避免同次提问的父版本或兄弟版本再次作为历史注入。未删除旧消息或修改数据库结构。既有“切换历史版本后新建后续轮次”的持久化选择语义未扩展，执行端其他轮次仍默认选最新版本。

网络客户端仅为 127.0.0.1、localhost、::1 返回 DIRECT，非回环地址和代理失败回调原样委派系统选择器，保持 VPN 路由和远程代理语义；不回显原异常地址或密钥，细化权限、连接建立、解析、TLS、协议与响应中断提示。此前已用本机 fixture 复现旧客户端在不可用系统代理下读取本机模型失败；本轮对应本机 HTTP 读取与代理选择的 8/8 测试通过，错误分类 8/8 通过，未访问真实供应商。

使用 JDK 17、Gradle 8.9、离线、6 GiB 堆及最多两个 worker：本次 JVM 执行汇总 928 项，927 通过、1 项真实供应商探测跳过、0 失败；新增 Agent 界面投影与历史筛选测试 16/16 通过，恢复相关现有用例 3/3 通过。AndroidTest Kotlin 编译、Release Kotlin 编译和合并清单检查通过，清单继续引用本机 HTTP 策略。Release Lint 通过（0 errors、35 warnings），整组检查以 BUILD SUCCESSFUL 结束，耗时 11 分 27 秒。首轮检查修正了本次新增测试中不存在的 SYSTEM 角色常量，以及并行文风页面两处 nullable stage 访问；并行文风测试的截图 helper 补齐后完成设备测试编译。

设备枚举只见 offline 模拟器，本轮没有安装 APK、运行设备测试或修改用户数据；未重打或发布正式包。上述通过项代表该次执行的源码输入，工作区同时存在其他会话的预览、文风、备份等未提交改动；真实 vivo 上 PG Proxy 的根因与应用完整 UI→停止→WorkManager→重新生成闭环仍待设备复测。

## 4.9.7 独立数据备份与恢复页面本地改进

JDK 17、Gradle 8.9、离线、6 GiB 堆、单 worker：`:app:testDebugUnitTest` 共 877 项，876 通过、1 项真实供应商探测跳过、0 失败；`:app:compileDebugAndroidTestKotlin` 通过；`:app:lintRelease` 通过，0 errors、35 warnings。该轮检查在隔离 worktree 构建，避开主工作区并行编辑；最终验证过的备份/恢复实现及两项新增 AndroidTest 随后以 SHA-256 核对后同步回主工作区。

Android 15 专用只读快照模拟器中，独立测试 applicationId `com.lianwenqi.app.backuptest` 的设备回归 9/9 通过：覆盖只导出选中书籍及大纲/章节梗概/正文独立选择、卷梗概单独备份、无书籍时提示词和设置可独立导出、旧 ZIP 与未绑定文风档案兼容、封面 ZIP 导入/恢复及共享封面覆盖保留、同名跳过与按书筛选恢复、无效附件拒绝及临时文件清理；真实 Compose 页面验证按分组选择状态、旋转后选择恢复、同名覆盖确认，以及只恢复提示词时原书不变。测试 APK 与测试数据仅存在隔离测试应用中；运行前后均核对正式 `com.lianwenqi.app` 的安装路径一致，未覆盖正式应用或修改正式用户数据。

真实设备截图及拼图预览：[`preview/data-backup-recovery-pages.png`](../preview/data-backup-recovery-pages.png)、[`preview/data-backup-page-light.png`](../preview/data-backup-page-light.png)、[`preview/data-backup-books-filter-light.png`](../preview/data-backup-books-filter-light.png)、[`preview/data-recovery-page-dark.png`](../preview/data-recovery-page-dark.png)。验证过程中首轮发现两个测试夹具问题（未设置偏好值、分组菜单节点定位歧义），修正后重跑全组 9/9 通过。未重打或发布正式 APK；其他并行改动的全项目综合状态不属于本次独立构建结论。

## 4.9.7 章节正文与梗概覆盖确认弹窗（本地改动，未发布）

侧栏回答的“写入当前章节”与“写入梗概”统一使用 ChapterOverwriteDialog：480dp 最大宽度、24dp 圆角、浅深色卡片与紫色图标，显示目标章节和覆盖范围，固定标题及底部等宽取消/确认按钮，中间说明可滚动。正文继续在确认后调用原排版、更新缓冲与保存；已有梗概新增覆盖确认，确认后才调用原更新梗概缓冲与即时保存，空正文和空梗概仍直接写入。待确认状态按当前章节隔离，取消、右上关闭、点外部和返回只关闭弹窗，不写入内容；未改变 Agent、整卷梗概或导入流程。

JDK 17、离线、6 GiB 堆、单 worker：首轮全量 JVM 890 项中 889 通过、1 项真实供应商探测跳过，AndroidTest 编译与 Release Lint 通过（0 errors、35 warnings）。最终按钮文字补充 fillMaxWidth 后重新构建 Debug 与测试包成功。Android 15 隔离包 `com.lianwenqi.app.overwritedialogtest` 4/4 通过：真实 ChapterEditorScreen → AiAssistantDrawer 入口分别验证正文与梗概确认写入、取消/右上关闭/外部点击/系统返回后原内容与数据库不变、空内容直接写入，并验证浅深色与长标题时固定操作区。另把系统字体从 1.0 实际调为 1.8 后重跑显示用例 1/1，通过逐行字形边界、末字、可见节点尺寸与无省略检查；标题实测从 216×52 增至 330×80，避免把 Dialog 外 LocalDensity 覆盖误当成窗口内大字体验证。

验证后系统字体恢复 1.0，两套隔离包均卸载，正式应用安装路径不变，未调用真实模型、未修改用户书籍、未重打正式 APK。最终两处产品文件 SHA-256：ChapterEditorScreen `4ffd27977482a6f9f3d462141c3373ce2088ff162461c5f51a885f6679c677db`；ChapterOverwriteDialog `69b4b5153dd85b60048a1759fd4b703226abfe8382f99ebfd55009e294d2c594`。预览为 `preview/chapter-overwrite-dialogs-light.png` 和 `preview/chapter-overwrite-dialogs-dark-font18.png`，原图与日志保存在 `.local-backups/chapter-overwrite-dialog/`。

验证边界：最终全项目复检期间，其他会话正在修改 BackupRepository，两次编译分别读到缺少附件读取辅助定义、insertBook 参数与附件删除函数未同步的中间状态。`final-checks.log` 与 `final-checks-retry.log` 均未通过，不能将首轮 Lint/JVM 报告算作当前整个工作区的最终通过结果。本任务没有改写或回滚该并行模块；已验证的是上述哈希对应的弹窗构建及 5 次设备测试执行，整个工作区需待备份模块完成后再做全量复检。

## 4.9.7 非流式长等待本地修复包（versionCode 113，未发布）

开启“非流式接收”时，Chat Completions、Responses、Anthropic 三条非流式请求使用共享连接池的专用客户端，读超时及整次调用时限设为 0，连接建立 30 秒、上传 60 秒仍继承原值。取消监听延续到完整正文读取和关闭结束，覆盖响应头前等待与响应头已到但正文未结束两种情况。普通生成没有上层 180 秒拦截；Agent 执行预算、反代和供应商自身的超时仍独立生效，不把网络不限等待解释为整个任务不受其他限制。流式、开关关闭时的无回调请求及 SSE 回退、模型列表和独立 embedding 客户端保持原有超时。

JDK 17、Gradle 8.9、离线、6 GiB 堆与单 worker：JVM 107 套件、882 项中 881 通过、1 项真实供应商探测跳过，0 失败/错误；AndroidTest 编译及 Release 构建通过，Lint 为 0 errors、35 warnings。新增 7 项本机 HTTP 单测，用注入的短超时验证三协议头前与正文中延迟均能跨过原读/整次调用限制，停止后断连接并平衡请求守卫，切回原模式及模型列表仍有限等待。构建后同步既有菜单字形用例中的说明文字，逐一核对仅该测试断言变化，产品源码不变；原始快照、最终快照与窄范围测试重编日志均保留。

Android 15 独立应用 `com.lianwenqi.app.nonstreamwaittest` 共 8/8 通过：生产 AppContainer/AiClient 在三协议并行真实等待 200 秒后取得完整结果，Responses 在返回部分正文后继续等待，另外两个协议延迟响应头；6 种协议/响应阶段组合的取消均观察到服务端断连接（合计 2 项，执行 202.219 秒）。另复测真实标注分流与正文生成 1 项、生成菜单设置与字形显示 5 项。该取消回归直接取消客户端协程，未将其等同于已完成 Agent UI→WorkManager 的设备停止闭环。两套隔离包已卸载，原应用安装路径保持不变，没有请求真实供应商或消耗用户额度。

交付 `dist/lianwenlu-release4.9.7-nonstream-wait.apk`，26,651,392 字节，SHA-256 `bcb5b0c91eb47f3fdd17dfdbda060c6d82a65018a548dedc5b96e545bd3482a2`；版本保持 4.9.7 / 113、非 debuggable、仅 arm64-v8a，正式签名与已发布 4.9.7 一致，16 KiB ZIP 对齐及 ZIP 完整性通过。基于 `2b26ea02c4b91a395a5a66c9337e6e3c8876e72f` 加本地未提交修复，693 个源码/构建/测试文件哈希核对通过，APK VCS revision 仅代表已发布基线；附源码清单、校验、构建信息和使用验证说明。未改 GitHub Release，原正式 APK 哈希核对保留，未安装正式包。日志在 `.local-backups/nonstream-wait-497/`；真实反代 400～500 秒请求、供应商质量、覆盖升级、多机型及 Agent 完整停止闭环未在本轮设备验证。

## v4.9.7 独立梗概标注模型与待确认弹窗发布验证（versionCode 113）

正式纳入此前两个 4.9.6 本地补充：文风管理标签页可选择独立梗概标签标注模型，默认跟随写作模型；正文前的独立标签请求才使用此选择，正文、样本分析及生成梗概时同次输出标签的原流程保持。有效标签继续复用，显式选择失效不自动回退主力模型。压缩完成待确认弹窗统一圆角卡片、紫色和浅深色配色，固定标题和操作区，候选全文与真实用量分区滚动；编辑完成只回预览，确认后才使候选生效。

本次 4.9.7 / 113 发布前检查使用 JDK 17、Gradle 8.9、离线、6 GiB 堆及单 worker：JVM 106 套件、875 项中 874 通过，1 项真实供应商探测跳过，0 失败/错误；AndroidTest Kotlin 编译通过，Release Lint 为 0 errors、35 warnings。691 个源码、构建与测试文件在检查前后逐一校验哈希，未在构建中修改产品代码。正式签名构建从发布提交执行同组检查与 assembleRelease，任务缓存状态及最终版本、签名、对齐、完整性和 VCS revision 核对结果随 Release 构建信息记录。

Android 15 独立应用 `com.lianwenqi.app.release497test` 按 4 组运行，共 14/14 通过：真实 AppContainer/VM/客户端走本机回环 HTTP 验证指定标注模型、正文模型与第二次标签复用（1 项）；内存 Room 与真实偏好验证默认跟随、独立分流、失效不回退、空标签跳过、取消、样本分析及备份隔离（7 项）；生产模型选择卡片验证选择/跟随/关闭、删除/空列表、3 组供应商 6 模型的选中状态与浅深色弹窗截图、末项滚动可达（3 项）；生产候选弹窗验证编辑完成不确认、放弃编辑不删除候选、原确认/重试/关闭回调及长文用量可达（3 项）。原忽略目录中的候选组件测试现已纳入版本库，可复现；模型截图直接截取弹窗内容，不依赖整屏截图时序。

隔离应用及测试包已卸载，原应用安装路径保持不变。日志、源码快照与本次设备记录位于 `.local-backups/v497-release/`；浅深色模型选择和候选弹窗演示截图在 `dist/`。未访问真实供应商或消耗用户额度，未安装正式包；本轮未覆盖真实反代计费、供应商标注质量、完整先梗概后正文生成、实际软键盘收起、真实压缩与候选确认落库、正式覆盖升级和多机型。标注模型设置分流请求，不减少总请求数，共用额度池仍按供应商规则计次。

版本同步为 4.9.7 / 113，Room 保持 v39，沿用正式签名；发布说明为 `docs/releases/v4.9.7.md`，正式 APK 和 SHA-256、构建信息、测试说明随新 v4.9.7 Release 交付，保留原 v4.9.6 正式包及两份本地补充包。源码与标签只包含本次功能、测试和文档，既有未跟踪图标设计预览不纳入发布。

## 4.9.6 梗概标签标注模型本地补充包（versionCode 112，未发布）

“文风管理 → 标签”顶部新增符合现有浅深色卡片、紫色强调和居中选择弹窗的“梗概标签标注模型”，按供应商分组选择已配置模型，默认 0 跟随当前写作模型。仅正文生成前独立的 `StyleTaggingService.analyzeSummary` 请求使用该选择；正文、样本分析和生成梗概时同次附带标签保持原模型与流程，有效标签继续复用。显式选择删除、配置缺失或密钥不可用时不回退正文模型，提示后继续生成正文；本机模型 ID 排除设置备份导出和导入。

JDK 17、Gradle 8.9、离线、6 GiB 堆和单 worker：JVM 106 套件、875 项中 874 通过、1 项真实供应商探测跳过，0 失败/错误；AndroidTest Kotlin 编译、Release 构建通过；Lint 0 errors、35 warnings。首轮 AndroidTest 编译发现新 UI 测试误将成员断言 `assertDoesNotExist` 作为顶层函数导入，删除该导入后通过；重新快照前逐一核对 690 个源文件，唯一变化为该测试导入，产品代码保持不变。首轮日志和快照保留在 `.local-backups/summary-tagging-model-496/build.log` 与 `source-manifest.json`，最终日志和清单为 `build-retry.log` 与 `source-manifest-retry.json`。

Android 15 隔离包 `com.lianwenqi.app.summarytaggingtest` 回归 14/14：真实 AppContainer/生成 VM/客户端通过本机回环 HTTP 验证“指定标注模型 → 正文模型 → 缓存复用后的正文模型”3 个请求及原梗概/正文未被自动改写（1 项）；内存 Room、真实 Prefs 与注入响应验证默认跟随、独立分流、失效不回退、空标签跳过、取消、样本分析及备份隔离（7 项）；生产卡片验证选择/跟随/关闭、删除/空列表和长列表浅深色截图（3 项）；此前候选确认弹窗回归（3 项）。两套隔离包已卸载，原应用安装路径保持不变。未访问真实供应商或消耗用户额度；未安装正式包，真实反代计费、语义标注质量、覆盖升级和多机型未验证。

交付 `dist/lianwenlu-release4.9.6-tagging-model.apk`，26,651,104 字节，SHA-256 `a8f9cea214d5722dd8ac302151513985fb01bc8a97684c1e5e92f013bf8dcae3`；保持 4.9.6 / 112、非 debuggable、仅 arm64-v8a、正式签名与发布版一致，16 KiB ZIP 对齐和 ZIP 完整性通过。基于 `0140f0bcabb52d6a87899c1f9edc8a5bf52f33f9` 加本地未提交改动，690 个源码/构建/测试文件哈希已核对，VCS revision 只代表基线。附校验、构建信息、源码清单、测试说明及两张生产组件演示截图；包含此前待确认弹窗改版，原正式包和弹窗补充包均核对保留，未提交、推送或发布 GitHub。此设置分流请求，不减少总请求数；两个模型共用额度池时仍按供应商规则计次。

## 4.9.6 待确认弹窗本地补充包（versionCode 112，未发布）

“压缩完成 · 待确认”复用压缩配置/进度的居中圆角卡片、紫色强调和浅深色配色，展示实际卷名；固定标题、关闭入口及操作区。候选信息、梗概全文和真实用量分区，预览改为外壳正文统一滚动并可选择文字。编辑完成仅返回预览，放弃编辑恢复候选内容，预览态确认、放弃和重试继续使用原回调；未改仓储、压缩协调器或确认后的大纲分支。

使用 JDK 17、Gradle 8.9、离线、6 GiB 堆及单 worker，JVM 875 项中 874 通过、1 项真实供应商探测跳过，0 失败/错误；AndroidTest Kotlin 编译及 Release 构建通过，Lint 为 0 errors、35 warnings。Android 15 独立包 `com.lianwenqi.app.candidatedialogtest` 的生产弹窗组件回归 3/3 通过：完成编辑不确认、放弃编辑不删除候选及预览回调区分、长文用量可达与固定操作；使用内存演示候选生成浅深色实际截图。两个隔离测试包已卸载，原应用安装路径保持不变；未请求真实供应商、未安装正式包。本轮未覆盖真实压缩到候选落库、真实键盘、多机型与正式覆盖安装。

交付 `dist/lianwenlu-release4.9.6-candidate-dialog.apk`，26,650,784 字节，SHA-256 `bf6d5ad3e6025d6f70a5bad4fa161fd6db8c315b0337ac9484fdfa518fa2f8f9`；版本保持 4.9.6 / 112、非 debuggable、仅 arm64-v8a、正式签名同已发布包，16 KiB ZIP 对齐和 ZIP 完整性通过。基于 `0140f0bcabb52d6a87899c1f9edc8a5bf52f33f9` 加本地未提交改动构建，686 个源码/构建文件哈希清单逐一核对，VCS revision 仅代表基线。附校验、构建信息、测试说明、源码清单及两张截图；未提交/推送/发布 GitHub，原 4.9.6 安装包哈希已核对保留。日志与隔离回归记录在 `.local-backups/candidate-dialog-496/`。

## v4.9.6 下载弹窗与正文参考发布验证（versionCode 112）

本次把此前 4.9.5 本地补充中的尾部参考、段数控件、压缩配置/进度弹窗和更新说明复制纳入正式版本，并调整更新下载：普通下载成功入队后保留弹窗，“后台下载”收起后继续，右上角 X 取消并关闭；再次进入先等待前次取消完成，再重新检查。下载时禁止外部点击和系统返回误关闭，关闭意图等待当前导航页面恢复到 RESUMED 后再实际退栈，避免权限回调期间导航拒绝退出。

下载安排与取消共用互斥锁；取消代次拦截旧启动请求，连续取消按顺序完成，状态监听取得锁后重查 WorkManager，避免旧排队/下载状态覆盖取消结果。权限标记跨重建保存；已经关闭的 VM 及迟到权限回调不会再次启动下载。已完成安装包与安装桥接不删除、不顺带改动。

首轮设备回归中，下载前的返回键关闭计数未满足预期，等待 5 秒仍未收到事件。检查本机 Compose 1.7.5 / Activity 1.9.3 字节码后，对 BackHandler 局部绑定原生 Dialog 的 dispatcher 和 lifecycle，规避默认回调注册顺序差异；页面导航仍使用原目的地生命周期。进一步对注入返回值作断言，确认旧测试构造的按键被系统拒收，改用真实 uptime、虚拟键盘设备及输入源后，两个返回键用例均通过。真实 Screen 的模拟重开还补上旧界面退出后的空闲同步，避免复用 closeRequested。原关闭期望、取消和状态断言均保留，前几轮日志保存在 `.local-backups/v496-release/` 各 device-results 及 rebuild 日志中。

本次功能阶段检查使用 JDK 17、Gradle 8.9、离线、6 GiB 堆、单 worker 和 Kotlin 进程内编译：JVM 106 套件、875 项中 874 通过、1 项真实供应商探测跳过，0 失败/错误；AndroidTest 编译通过；Release Lint 0 errors、35 warnings。比前版多 1 条 ApplySharedPref 提示，对应取消路径在 IO 上同步保存下载任务标识，保留持久化语义，未关闭检查或新增 baseline。正式发布构建会从提交后的源码再次执行同组检查，实际任务缓存状态随附件构建信息记录。

Android 15 独立包 `com.lianwenqi.app.release496test` 最终 6 组、27 项全部通过：更新弹窗组件 10 项、真实 WorkManager 调度 7 项、真实检查更新页面 2 项、尾部设置 UI 5 项、偏好与备份 3 项。真实页面验证普通入队保留弹窗、转后台不取消、X 取消并复位 IDLE、目的地暂停时立即取消且恢复后再退出、重新进入重新检查、迟到启动拒绝及无效 HTTPS 入队错误留窗。调度使用延迟 1 天的 sentinel 任务，验证 12 个旧启动与连续取消后新任务仍可正常使用，全程没有真实安装包联网下载。

独立测试包与测试宿主均已卸载，原应用安装路径前后一致；结果位于 `.local-backups/v496-release/device-results-complete/summary.json`。未安装正式包，真实系统通知权限弹窗、完整导航退栈闭环、运行中联网下载/系统安装器、多 Android 版本、压缩供应商流程及 AI 实际生成质量仍未设备覆盖。既有 4.9.5 三个安装包保留，4.9.6 发布使用新标签及正式签名附件；最终提交号、APK 大小、哈希及发布核验结果见 Release 构建信息和测试说明。

## 4.9.5 尾部参考与弹窗整理本地补充包（versionCode 111，未发布）

普通 AI / 侧边 AI 的快捷生成菜单保留尾部衔接开关并回显段数；设置 → AI 工具 → 生成设置 → 生成正文只保留始终可调的 1～20 段数字控件，默认 2 段。上一章末尾仅作为本轮了解前情的参考资料，本章如何开篇以本章梗概和本轮用户要求为准，可切换时间、场景或叙述视角，不要求紧接上一章结尾续写；原有当轮隔离、前缀/历史不写入规则保持。

“压缩本卷”配置和进度弹窗改用现有居中圆角卡片、紫色强调与浅深色配色，标题和底部操作固定、正文滚动；统计、来源、预估、进度、服务商用量和错误分区展示，保留原开始/取消/关闭/后台运行/恢复/查看结果回调。没有改动压缩协调器、仓储、数据库或供应商请求。

检查更新的更新内容支持长按选取，并可一键复制完整原文（含换行）。Android 15 独立包共 2 项浅深色回归通过：截图调用生产 `CheckUpdateDialogContent` 与本地演示更新说明，核对系统剪贴板全文等于更新内容、换行保留，复制未触发下载、安装或关闭。两个测试包已卸载，原应用安装路径前后一致。截图和记录位于被忽略的 `.local-backups/dialog-ui-495/device-results/`，原图交付在 `dist/`。

本轮设备验证仅针对更新内容复制和截图；未重跑段数设置、压缩业务或正式包覆盖安装，也未请求真实供应商。此前尾部衔接版本的 8 项设备回归见下节；其设置页重复开关断言已随本次控件变化调整，本轮只编译该组测试，不将此前结果当作新布局已设备实测。

最终按新尾部参考说明重新执行 JVM、AndroidTest 编译、Release Lint 和正式 APK 构建：106 套件、875 项中 874 通过、1 项真实供应商探测跳过，0 失败/错误；AndroidTest 编译结果为有效输入对应的 UP-TO-DATE；Lint 0 errors、34 warnings。正式包版本 4.9.5 / 111，包名 `com.lianwenqi.app`，非 debuggable、仅 arm64-v8a，签名与既有正式包一致，16 KiB ZIP 对齐及 ZIP 完整性通过。最终更新弹窗源码哈希与截图构建前的源码一致，截图可对应最终更新界面。

交付 `dist/lianwenlu-release4.9.5-dialog-ui.apk`，26,634,260 字节，SHA-256 `08beb191204c0745404fc20fe5ce2becb5b85383393b5f88034f368b3afa7652`；附校验、构建信息、测试说明及 686 个源码/构建/测试文件的 SHA-256 清单。构建前后逐项核对，基线仍为 `38ecfdae55c7d5e78e2a7324c9e90fa3eceb878e`，APK VCS 信息代表基线，不代表本地改动已提交。此前两个 APK 已核对保留，本包未提交、推送或发布 GitHub；正式包由用户自行安装。

## 4.9.5 尾部衔接首轮本地补充包（versionCode 111，未发布）

按用户澄清仅用于普通 AI / 侧边 AI 的生成正文：快捷生成菜单增加“尾部衔接”，段数设置放在设置 → AI 工具 → 生成设置 → 生成正文，复用原有子卡片、配色与开关，左右数字调节默认 2 段、范围 1～20，默认关闭。未改历史梗概或普通发送。按书籍原始顺序读取紧邻上一章末尾的完整自然段；首章、紧邻空章跳过，不跳到更早非空章，跨卷可以衔接。

参考仅进入本轮正文临时资料和当轮提示词日志，不写入 SessionPrefix、ContextSnapshot、用户消息 promptExtra 或后续历史重放，也不进入正文之前的梗概子调用。旧提示词日志缺少新字段时按空值兼容。

JVM 全量已完成：106 套件、875 项中 874 通过、1 项真实供应商探测跳过，0 失败、0 错误。新增 17 项覆盖紧邻章 / 卷序 / 同序号、跨书和孤儿过滤、LF / CRLF / CR、空白行、长段完整、段数夹取、临时位置、共享前缀与梗概隔离、旧日志和历史重放。生成期间配置采用本轮快照；快速点击段数在同次 DataStore 写入里递增，避免丢步。

Release Lint 通过，0 errors、34 warnings；正式包 4.9.5 / 111 构建通过，包名、非 debuggable、仅 arm64-v8a、签名与已发布 4.9.5 一致、16 KiB ZIP 对齐、ZIP 完整性及 SHA-256 核验通过。APK 基于发布提交 `38ecfdae55c7d5e78e2a7324c9e90fa3eceb878e` 加本地未提交改动构建；VCS 记录是基线提交，另存 441 个构建源码文件的 SHA-256 清单，并核对快照后未改动，不将基线提交本身视为包含新功能的发布提交。

AndroidTest 编译和独立 Debug / AndroidTest APK 构建通过。Android 15 独立应用 `com.lianwenqi.app.tailcontinuitytest` 共 8 项通过：UI 5 项覆盖真实普通聊天与侧边菜单切换并持久化、控件回调、段数 1 / 20 边界、旧 Agent 菜单参数兼容、浅深色字形边界；设置组件在 320dp 宽和 2 倍字号下验证，菜单截图仅按实际弹窗密度记录。Prefs 3 项覆盖缺失键默认值、重建 Prefs 读取、12 次并发递增 / 9 次递减不丢步、超大步长夹取，以及备份导出 / 恢复与越界导入后调整。两个独立测试包已卸载，原应用安装路径前后一致。

首轮 AndroidTest 编译发现测试中多余的 `onNode` import，删除后编译通过。首轮设备 UI 的真实菜单用例点击后立即断言，在 DataStore 异步回写前读到旧值；改为先等待偏好写入并等待界面状态更新，再断言两处实际开关状态，所有 8 项回归通过。生产代码未因测试调整而改变；首轮诊断和截图已保留。全部日志和源码清单位于被忽略的 `.local-backups/tail-continuity-495/`。

本地交付 `dist/lianwenlu-release4.9.5-tail-continuity.apk`，SHA-256 为 `cc91e009bbbdfd091cd02c9828c76b856678dad0abb8eaab7d9d4d42242c2c78`，附校验、构建信息、源码清单和测试说明。未发布 GitHub，原 Release 与原安装包保持原样；未由代理安装正式包、未请求真实供应商，供用户自行安装验证覆盖升级和实际衔接效果。

## v4.9.5 发布范围与核验（2026-12-07，versionCode 111）

本次发布纳入 v4.9.4 后的临时文件取消保留天数、旧完整更新 APK 统计与手动清理，以及下载 / 校验 / 任务交接和文风样本解析期间的文件保护。修复 Android 私有目录路径别名导致更新文件占用归类错误。版本同步为 4.9.5 / 111，Room 保持 v39。

功能完成阶段使用 4.9.4 / 110 源码验证：105 个套件、858 项 JVM 测试中 857 通过、1 项真实供应商探测跳过，AndroidTest 编译通过，Release Lint 为 0 errors、34 warnings、44 information；Android 15 独立包的仓储 / SQLite 和存储页面共 16 项全部通过。完整结果和首轮统计问题的修复记录见下节。设备回归没有安装正式签名 4.9.5 包或清理真实用户文件，不作为正式包覆盖升级已实测的结论。

发布构建从干净提交执行 `:app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintRelease :app:assembleRelease`，使用 JDK 17、Gradle Wrapper 8.9、离线模式、6 GiB 堆、单 worker、关闭并行项目构建。实际执行结果随 Release 的 build-info 和测试说明归档；真实供应商探测保持跳过。

正式交付要求核对包名、4.9.5 / 111 版本、非 debuggable、仅 arm64-v8a、正式签名与 v4.9.4 一致、16 KiB ZIP 对齐、ZIP 完整性、SHA-256，以及 APK VCS revision 与发布提交一致。APK、SHA-256、构建信息、测试说明及[用户更新说明](releases/v4.9.5.md)共五个附件保存到被忽略的 `dist/` 并上传 Release；远端附件大小和哈希与本地逐一比对。

## 旧完整更新安装包统计与清理：功能阶段验证（2026-12-07，4.9.4 / 110）

应用内部更新目录中的完整 APK、下载残片与其他更新文件占用统一计入“临时文件”，总占用按实际文件大小统计且不重复相加。清理仍需用户查看预计数量和大小并确认；完整 APK 须实际包名及签名与当前应用相符，且实际 versionCode 小于或等于已安装版本（包含当前版本安装后留下的副本）。兼容早期缓存导出目录中的更新包；较新版本、无法解析、其他包名/签名以及非更新存放位置的 APK 保留。扫描与删除前均核对，后一次校验位于共用文件删除保护内。

下载层保护完整目标的替换、写入、校验和重命名；Worker 在下载前登记相同目标的挂起保护，覆盖返回后的版本解析及结果生成，成功、异常或取消均释放。较新待安装包不符合旧包条件，既有更新管理器也已将已安装版本排除出安装入口，无需重写 WorkManager 记录。

| 检查 | 本次结果 |
| --- | --- |
| JDK / Gradle | JDK 17、Gradle Wrapper 8.9；离线、6 GiB 堆、单 worker、Kotlin 进程内编译 |
| JVM 全量 | 105 个套件、858 项：857 通过、1 项真实供应商探测跳过、0 失败、0 错误 |
| 定向 JVM | 临时文件策略 8、文件保护 5、更新下载文件 16，共 29 项全部通过；覆盖低于/等于/高于已安装版本、无有效版本、其他包名、旧缓存位置、长整型版本和挂起取消释放 |
| AndroidTest / 隔离 APK | Kotlin 编译、独立 Debug 与 AndroidTest APK 构建通过 |
| Release Lint | 0 errors、34 warnings、44 information；未关闭规则或增加 baseline |
| Android 15 设备回归 | 独立包 `com.lianwenqi.app.tempcleanuptest`：仓储 / SQLite 8 项、存储页面 8 项，共 16 项全部通过；实际复制当前已安装的签名 APK，验证内部更新目录与历史缓存位置的统计、预览、删除和清理后大小变化；活跃文件、其他包名、损坏文件、非更新位置与符号链接保留 |
| 设备清理 | 两个独立测试包均已卸载，原 `com.lianwenqi.app` 安装路径前后一致，未覆盖原应用或操作其私有数据 |

首轮设备回归暴露实际分类错误：Android 对同一私有目录同时使用 `/data/user/0` 与 `/data/data` 别名，混用绝对路径和规范路径导致内部更新目录未归入“临时文件”。已统一用规范路径计算相对位置，保留原统计大小和删除断言，重新执行全量 JVM、编译、Lint、隔离包构建及全部 16 项设备用例后通过。

最终设备结果位于 `.local-backups/old-apk-cleanup-device-tests/summary.json`；首轮失败及诊断保存在 `.local-backups/old-apk-cleanup-device-tests-first-attempt/` 与 `.local-backups/old-apk-cleanup-verification-first-attempt.log`。未运行 connected / UTP，未请求真实供应商，未清理用户设备上的实际安装包。

本阶段验证完成时，源码及取消保留天数的改动尚未提交，版本仍为 4.9.4 / 110，未构建正式 Release APK 或重新发布；后续统一纳入 4.9.5 / 111。构建日志与汇总位于 `.local-backups/old-apk-cleanup-verification.log`、`.local-backups/old-apk-cleanup-verification-summary.json`。

## 临时文件取消保留天数：前一阶段验证（2026-12-07）

按本轮要求取消普通临时文件的 7 天保留限制，以及导出/分享副本、更新下载残片的 30 天保留限制。扫描候选和执行前复核两处均不再对临时文件检查年龄；手动预览、确认、目录与文件类型限制、文件身份及进程保护保留。无引用附件的 24 小时与引用校验规则不变；完整更新 APK、书籍正文、聊天和有效资源不纳入临时清理。

补齐活跃文件保护：更新下载预先分配 UUID 路径，在创建文件前进入 `withProtectedFile`，持续保护到写入、校验、重命名及异常清理结束；文风样本副本在创建前登记进程保护，覆盖复制和后续 EPUB/DOCX 解析，保留原有解析结束删除逻辑。导出/分享沿用既有 `exports` 整目录进程保护：本进程调用导出后该目录仍会被跳过，进程重启后可重新扫描，不等同于天数限制。

使用 JDK 17、Gradle Wrapper 8.9，离线、6 GiB 堆、单 worker、Kotlin 进程内编译。JVM 全量已完成：853 项中 852 通过、1 项真实供应商缓存探测跳过、0 失败；临时文件策略 4 项、文件保护 4 项、更新文件 16 项全部通过。新增下载回归验证真实写入/包校验回调期间共用删除门不可执行，以及成功和校验失败后的保护释放；该 JVM 检查不等同于设备上的仓储清理集成。

AndroidTest Kotlin 编译及 `:app:lintRelease` 通过，Lint 为 0 errors、34 warnings、44 information；未关闭规则或增加 baseline。隔离 Debug 与 AndroidTest APK 构建通过。Android 15 独立包 `com.lianwenqi.app.tempcleanuptest` 定向回归 3 组、23 项全部通过：仓储/SQLite 5 项、存储页面 8 项、样本文本解析 10 项。仓储新增用例实际创建并立即预览/删除新的临时文件、导出副本与更新残片（含未来时间戳），核对预估和释放大小、保留进程保护文件与完整 APK，并确认新附件仍受 24 小时限制。

仅安装/卸载本轮独立包，两个测试包均已卸载，原应用安装路径前后一致，未覆盖原应用或清理其数据；未运行 connected / UTP，未请求真实供应商。最终日志与汇总位于 `.local-backups/temp-cleanup-verification.log`、`.local-backups/temp-cleanup-verification-summary.json`、`.local-backups/temp-cleanup-device-build.log` 和 `.local-backups/temp-cleanup-device-tests/summary.json`。工作区版本仍为 4.9.4 / 110，本轮未构建正式 Release APK、提交或发布；已发布的 4.9.4 安装包不包含此后续改动。

## v4.9.4 发布验证（2026-12-07，versionCode 110）

本次汇总 v4.9.3 后的存储管理、Agent 预览与大纲操作、导出格式、本机反代兼容及完整正文保留改动；发布前补齐正文清空二次确认与按标签 ZIP 文件名唯一分配。版本同步为 4.9.4 / 110，Room 仍为 v39。

| 检查 | 本次结果 |
| --- | --- |
| JDK / Gradle | JDK 17、Gradle Wrapper 8.9，离线构建；6 GiB 堆、单 worker、Kotlin 进程内编译 |
| JVM 全量 | 105 个套件、850 项：849 通过、1 项真实供应商缓存探测跳过、0 失败、0 错误 |
| 文件名回归 | `ExportFileNamesTest` 9 项全部通过，覆盖非法字符清洗、空名、截断、大小写、自然数字后缀与 Unicode；正文服务回归包含超限保留及流式完整结果 |
| AndroidTest 编译 | `:app:compileDebugAndroidTestKotlin` 通过；最终隔离 Debug / AndroidTest APK 构建通过 |
| Release Lint | `:app:lintRelease` 通过，0 errors、34 warnings、44 information；未关闭规则或新增 baseline |
| Android 15 设备回归 | 独立 applicationId `com.lianwenqi.app.release494test`：10 组、29 项全部通过；包含正文确认组件 4、真实 ZIP/JSON 导出 2、真实 Agent 页面确认清空后阅读及重写 1、存储页面 8、隔离目录/SQLite 3、导出弹窗 1、HTTP 回环策略 3、大纲分类菜单 2、大纲草稿操作 4、草稿持久化 1 |
| 设备清理 | 仅安装和卸载本次独立测试包；两包卸载成功，原 `com.lianwenqi.app` 安装路径前后一致，未覆盖原应用或操作其私有数据 |
| 正式安装包 | 从干净发布提交构建，正式签名、包名/版本、非 debuggable、仅 arm64-v8a、16 KiB ZIP 对齐、ZIP 完整性、SHA-256 与 VCS revision 均作为交付前强制核验；最终结果及提交号随 Release 的 build-info 保存 |
| Git | `git diff --check` 通过；仅提交源码、测试与文档，设计概念页保留在工作区 |

首轮设备扩展检查中，大字号操作文字的 `hasVisualOverflow` 断言失败。最终测得 Material 按钮段落宽度为 400 px，而文字节点宽度 291 px、文字实际右边界约 290 px，文字完整位于节点内；该标志比较段落宽度，不能据此判定文字裁切。测试已改为逐行核对实际文字边界、无省略、全部字符、纵向溢出与可见区域，五个操作均通过；保留诊断和截图，没有通过改变生产布局或跳过用例取得通过。

全量 JVM 与 Lint 报告位于被忽略的 `app/build/test-results/testDebugUnitTest/` 和 `app/build/reports/`；最终设备结果为 `.local-backups/v494-device-tests/summary.json`，首轮失败记录保留在 `.local-backups/v494-device-tests-first-attempt/`，大字号布局诊断及截图位于最终设备目录的 `screenshots/`。设备采用独立包和定向 `am instrument`，未运行 connected / UTP。回环 HTTP 使用测试进程内夹具；未下载模型、调用真实供应商或清理用户文件。截图已留存，未进行人工目视验收；真实供应商、多机型、正式包覆盖安装及 JNI 模型卸载仍未实测。

APK、SHA-256、build-info、测试说明及更新说明归档在被忽略的 `dist/`，发布内容见 [4.9.4 更新说明](releases/v4.9.4.md)。

## 存储管理实现阶段验证（2026-12-07，发布前）

按本轮授权增加设置中的存储管理，沿用现有卡片、紫色配色及夜间模式。版本保持 4.9.3 / versionCode 109，阅读状态栏代码不变；未提交、打包或发布。

| 检查 | 本次结果 |
| --- | --- |
| JDK / Gradle | JDK 17.0.20.1、Gradle Wrapper 8.9；离线验证，6 GiB 堆、单 worker、Kotlin 进程内编译 |
| JVM 单元测试 | 104 个套件、840 项：839 通过、1 跳过、0 失败、0 错误；跳过项为真实供应商探测 `CacheHitProbeTest.probeRealProviderCache`，未为消除跳过而发送真实请求 |
| 存储及索引相关 JVM 用例 | `StorageFilePolicyTest` 3 项、`StorageFileSafetyTest` 4 项、`StorageManagementPresenterTest` 10 项及 `MemoryRepositoryTest` 18 项全部通过；其中本轮新增 22 项 |
| AndroidTest Kotlin 编译 | `:app:compileDebugAndroidTestKotlin` 通过（Gradle 构建缓存命中）；包含新增 8 项存储页面 UI 用例和 3 项隔离目录 / Room 集成用例，仅编译，未在设备执行 |
| Release Lint | `:app:lintRelease` 通过：0 errors、34 warnings、44 information；存储管理相关源码无 Lint 提示，未关闭规则或增加 baseline |
| SQLite 引用匹配补充检查 | 主机 SQLite 3.53.1 的 5 项定向检查通过，覆盖 Unicode 转义路径、文件名、无关路径、回滚快照及畸形 JSON；不等同于 Android SQLite 已实测 |
| Git 与范围 | `git diff --check` 通过；保留其他未提交改动，阅读状态栏与版本配置无差异 |

安全边界：扫描 / 刷新只读且不联网；文件物理大小与数据库 TEXT / BLOB 内容估算分开展示，不重复相加。普通允许清理的临时文件至少保留 7 天，导出 / 分享副本及更新下载残片至少保留 30 天；完整 APK、后台蒸馏任务、创作正文、聊天历史、有效附件、字体与背景不纳入自动回收。附件须超过 24 小时、未被本进程保留且引用校验通过；JSON 能力不足、目录不可读或引用不确定时保留并提示。

模型删除与下载、推理及索引维护互斥；索引清理不承诺立即缩小数据库文件。重建需二次确认，API 模式可能联网并产生费用；每章新索引生成成功后才替换旧数据，离页取消未完成部分。

最终验证在独立构建目录 `.local-backups/storage-validation-build/` 与独立项目缓存中完成，避免并发写入共享的 `app/build/`；日志为 `.local-backups/storage-verify-isolated.log`，JUnit XML 与 Lint 报告位于该隔离构建目录的 `app/` 下。初次编译遇到默认堆不足后，最终采用上述 6 GiB / 单 worker 配置，三项任务合并执行成功（6 分 43 秒）。另修正当前工作区整本 PDF 导出中的一行换行转义编译错误，保留导出功能的其余改动。

验证范围为当前工作区源码与 JVM 测试。未运行 connected / UTP 或设备仪器测试，未安装应用、清理真实设备文件、下载模型或调用真实向量供应商；设备 UI、Android SQLite 实际清理及 JNI 模型卸载仍待设备验证。

## v4.9.3 发布范围与构建说明（versionCode 109）

- 仅纳入已验收的大纲卡片长按多选、圆形紫边选择框、多选时隐藏标签栏与移除灰色阴影，以及「文火成书」启动图标；无关 Agent 预览改动继续保留在原工作区。
- 按用户要求，本轮只执行 `:app:assembleRelease`，使用 JDK 17、Gradle Wrapper 8.9、6 GiB 堆、最多 2 workers、关闭并行项目构建；不追加 JVM 单元测试、AndroidTest 编译、Lint 或设备自动化测试。
- 发布核验范围为包名、4.9.3 / 109 版本、正式签名与 v4.9.2 一致、非 debuggable、仅 `arm64-v8a`、16 KiB ZIP 对齐、ZIP 完整性、SHA-256，以及 APK 中的提交号与发布提交一致。最终构建结果及校验值随 Release 的 build-info 附件保存。
- 对应界面此前使用 4.9.2 / 108 调试包覆盖安装到 MuMu 并截图，用户已验收；4.9.3 正式包本轮不再安装或进行设备测试，不引用旧版测试数量作为本版测试结果。
- 沿用 v4.9.2 的 Git worktree VCS 元数据兼容脚本，从干净发布提交构建；APK、SHA-256、build-info 与必要说明保存到被忽略的 `dist/`。

## v4.9.2 发布验证（2026-12-05，versionCode 108）

在独立发布工作树中仅纳入大纲多选、分组筛选记忆、检查更新及升级公告相关改动；原工作区的 Agent 预览和启动图标改动保留待单独处理。

| 检查 | 本次结果 |
| --- | --- |
| JDK / Gradle | JDK 17.0.20.1、Gradle Wrapper 8.9；离线构建 |
| JVM 单元测试 | 100 个套件、811 项：810 通过，1 项 `CacheHitProbeTest.probeRealProviderCache` 真实供应商探测跳过，0 失败、0 错误 |
| AndroidTest Kotlin 编译 | `:app:compileDebugAndroidTestKotlin` 通过；实际启动 Activity 的设备测试夹具改为读取安装版本，避免 4.9.2 触发旧版本夹具未处理的公告 |
| Release Lint | `:app:lintRelease` 通过：0 errors、33 warnings、44 information；未关闭规则或新增 baseline |
| Release APK | `:app:assembleRelease` 通过；包名 `com.lianwenqi.app`、版本 4.9.2、versionCode 108；6 GiB 堆、最多 2 workers、关闭并行项目构建 |
| 签名 | `apksigner verify --verbose --print-certs` 通过；证书 SHA-256 `57e7ba02b70cfe0370af2bf2156f77d09fbea6d2a1bdbffc522901275ed3ee4f`，与已发布 v4.9.1 正式包一致 |
| APK 结构 | `aapt2 dump badging` 确认 minSdk 26 / targetSdk 35、非 debuggable；`zipalign -c -P 16 4`、ZIP `testzip()` 通过，native ABI 仅 `arm64-v8a` |
| VCS provenance | 最终交付从干净的发布提交重新打包；Git worktree 的本地 Gradle 初始化脚本读取实际 `git rev-parse HEAD` 生成标准 VCS 元数据，交付校验要求 APK revision 与发布提交完全一致 |
| Git 空白检查 | `git diff --check` 通过 |

AGP 8.7.3 原生提取器无法识别 worktree 的 `.git` 文件，初次产物记录 `NO_VALID_GIT_FOUND`，因此未作为交付包。最终打包使用被忽略的 `.local-backups/worktree-vcs.init.gradle` 兼容提取步骤，只有工作树干净且 Git 返回有效提交号时才写入元数据；功能源码、签名和校验规则保持原有配置。APK、SHA-256、build-info、更新说明及测试说明保存在 `dist/`，最终哈希、提交号与提取方式以 build-info 为准。

## v4.9.2 功能设备验证（2026-12-05）

本次发布对应“大纲多选与更新体验优化”及“MuMu测试大纲多选与更新”两段会话。功能设备验证使用版本号调整前的 **4.9.1 / versionCode 107 调试包**，运行在 MuMu Android 15；不等同于 4.9.2 正式签名包已在设备上安装验证。

| 检查 | 已核对结果 |
| --- | --- |
| 核心设备用例 | `OutlineBatchOperationsTest`、`BookDetailOutlineSelectionUiTest`、`BookshelfInteractionTest`、`CheckUpdateDialogUiTest`、`UpdateAnnouncementDialogUiTest` 共 20 项全部通过 |
| 下载与公告流程 | 4/4：入队失败保留弹窗、普通与后台下载成功入队后关闭、公告跨 Activity 重建只显示一次、区分全新安装与旧版升级 |
| 分组跨进程恢复 | Seed 后重启进程，Verify 用例通过；书架与向量化进度各自恢复，删除分组后回到全部 |
| 真实主界面操作 | `realMainActivityBatchMoveAndDeletePersistWithoutComposeClock` 1/1：触摸主界面完成大纲批量移动、删除并核对持久化 |
| 数据恢复 | 私有与外部文件的清单及 SHA-256 与备份精确匹配，清理 3 个私有测试文件、10 个外部测试文件；SQLite 完整性为 ok（41 张表） |
| 权限与安装 | 通知权限及 app-op 恢复；设备保留 4.9.1 / 107 调试包，安装 APK 哈希与测试构建一致，原 AndroidTest APK 已恢复 |

设备证据保存在原工作区被忽略的 `.local-backups/mumu-selection-update-20261205/`：`core-instrumentation.txt`、`device-flow-v4.txt`、`group-verify.txt`、`real-main-touch.txt` 与 `restore-verification.json`。中间的语义节点读取失败未计入通过结果，最终改用真实触摸用例复测通过。本次发布不重新运行会影响原设备数据的 connected / UTP 测试，也不发起真实供应商请求。

## v4.9.1 发布验证（2026-12-03，versionCode 107）

| 检查 | 本轮结果 |
| --- | --- |
| JDK / Gradle | JDK 17.0.20.1、Gradle Wrapper 8.9 |
| JVM 单元测试 | 98 个套件、796 项：795 通过、1 项真实供应商缓存探测跳过，0 失败、0 错误 |
| AndroidTest Kotlin 编译 | `:app:compileDebugAndroidTestKotlin` 通过，含 Agent 单条展开、文风结果弹窗及后台任务 UI 回归用例 |
| Release Lint | `:app:lintRelease` 通过 |
| Release APK | `:app:assembleRelease` 通过；包名 `com.lianwenqi.app`、版本 4.9.1、versionCode 107 |
| 签名 | `apksigner verify --verbose --print-certs` 通过；证书 SHA-256 与既有正式包一致 |
| APK 结构 | `aapt2 dump badging` 确认非 debuggable；`zipalign -c -P 16 4` 与 ZIP `testzip()` 通过；native ABI 仅 `arm64-v8a` |
| VCS provenance | APK 内 revision 与本次发布提交一致 |
| 设备仪器测试 | 本轮未运行，以免在未备份设备数据前运行可能影响应用数据的测试 |
| Git 空白检查 | `git diff --check` 通过（保留已有 CRLF 转换提醒） |

APK、SHA-256、build-info 与测试说明保存在 `dist/`，该目录忽略于 Git。

## v4.9.1 发布验证（2026-12-03，versionCode 107）

| 检查 | 本轮结果 |
| --- | --- |
| JDK / Gradle | JDK 17.0.20.1、Gradle Wrapper 8.9 |
| JVM 单元测试 | 98 个套件、796 项：795 通过、1 项真实供应商缓存探测跳过，0 失败、0 错误 |
| AndroidTest Kotlin 编译 | `:app:compileDebugAndroidTestKotlin` 通过，含 Agent 单条展开和文风结果弹窗回归用例 |
| Release Lint | `:app:lintRelease` 通过 |
| 设备仪器测试 | 本轮未运行；避免对连接设备执行可能重装或影响应用数据的完整 connected / UTP 测试 |
| Git 空白检查 | `git diff --check` 通过（保留已有 CRLF 转换提醒） |

Release APK 构建及签名、版本、ABI、ZIP 对齐和 SHA-256 核验结果随本次构建信息保存在 `dist/`。

## 拆书与正文预览续测：根导航阅读返回（2026-12-03，4.9.0 / versionCode 106）

接续上一轮尚未通过的两个根 `RootNavHost` 正文草稿阅读返回用例，修复测试宿主并完成隔离设备回归。最终只调整 AndroidTest 与验证记录，生产源码保持续测开始时的内容，已有 Release APK 未重新构建或替换。

| 检查 | 本轮实际结果 |
| --- | --- |
| Debug / AndroidTest 构建 | JDK 17.0.20.1、Gradle 8.9，离线 `:app:assembleDebug :app:assembleDebugAndroidTest` 通过；独立 applicationId `com.lianwenqi.app.agentflowtest` |
| 定向设备回归 | MuMu Android 15 / `emulator-5554`：9 类、61 项全部通过，0 失败、0 跳过 |
| 拆书 | `AgentNovelExtractionFlowTest` 16 项通过，包含约 50,000 字符切片、增量合并与冲突保护 |
| 预览持久化与取消 | 仓储 13 项、预览 Flow 3 项、取消结果留存 1 项通过；仓储测试移除 `allowMainThreadQueries()`，新增真实主线程调用 `readerTarget`、调用线程恢复及正式章节未变的检查 |
| 预览界面与页面 | 组件 8 项、真实聊天页面 6 项通过；覆盖草稿编辑、显式写入、新草稿自动打开，以及根导航阅读后的工具栏返回和系统返回 |
| 正文与进度隔离 | 两种根导航用例都确认阅读器显示草稿正文、数据库章节正文保持原样、书籍阅读进度仍为预置值，返回后原回复和预览入口可见 |
| 控件与写入保护 | 响应控件 2 项、写入拦截 4 项通过 |
| 导航转场防护 | 既有 `ScreenNavigationTest` 8 项通过，继续检查真实转场期间的来源校验、旧回调拒绝及重复点击保护 |
| 测试宿主清理 | 根导航组合先卸载，再停止其 Recomposer / 协程域；整轮仪器测试正常结束，无 `INITIALIZED` 销毁崩溃 |
| 正式应用保护 | 正式包安装路径未变；测试前后数据库、files 与 no_backup 共 17 个私有文件逐文件 SHA-256 一致；两个隔离包均卸载成功 |
| 既有 Release | SHA-256 仍为 `a36a14d6f4d1e3e2cf4e7115627fc769d97b6da7ef2f0d1a75dac1f56d449663` |
| Git 空白检查 | `git diff --check` 通过，既有 CRLF 转换提醒保留；未提交、推送或发布 |

诊断首先修复了上轮使用不存在的 `UiAutomation.dumpWindowHierarchy` 而导致的 AndroidTest 编译失败。随后语义树证实：点击阅读预览后弹窗关闭，但仍停在 Agent；临时日志捕获到 Room 挂起恢复后在 `arch_disk_io_0` 调用 Navigation，抛出“必须在主线程调用”的异常。仅给 Compose 测试规则指定主线程还不足够：测试时钟的 `ApplyingContinuationInterceptor` 又把 Room 事务恢复调度到主线程。独立仓储的真实主线程调用通过，确认问题来自测试宿主调度干扰。

最终根导航用例使用 `AndroidUiDispatcher.Main` 与真实帧时钟的独立 Recomposer，关闭该宿主的动画；原有转场行为仍由 8 项专用导航测试检查。正文、两种返回、进度与清理断言均保留，未通过放宽 Room 线程检查、改写生产导航或吞掉测试异常取得通过。临时生产诊断日志已撤回。

本轮仅重跑 Debug / AndroidTest 构建与上述设备回归，未重新运行 JVM 全量、Lint 或 Release 构建；这些检查的上一轮结果仍见下节。本轮未请求真实模型供应商，截图已保存但未进行模型目视验收；真实生成质量、多机型及其他先前未覆盖项仍未验证。

证据保存在被忽略的 `.local-backups/agent-flow-nav-df726778/`：最终构建 `build-real-host.log`、设备日志 `final-regression/instrumentation.txt`、逐用例统计 `final-regression/test-counts.json`、清理汇总 `final-regression/summary.json`、原应用前后文件校验 `final-regression/original-integrity.json`，以及诊断失败和修复后的语义树 / 截图。测试脚本通过两包包名与 SHA-256 核对实际安装的产物，未运行 connected / UTP。

## Agent 拆书增量更新、正文草稿预览与 release4.9.0 测试包（2026-12-03，versionCode 106）

本轮完成：拆书连续约 50,000 UTF-16 字符批次及短章 `contentSegments` 还原、v2 完整字段替换与基准指纹保护、任务继续/结束紧凑按钮、正文生成只保存可编辑草稿、显式「写入本章」CAS、书内阅读器草稿临时显示与返回 Agent。旧 v1 检查点仍按旧追加语义恢复。

| 检查 | 本轮实际结果 |
| --- | --- |
| JDK / Gradle | JDK 17.0.20.1、Gradle Wrapper 8.9 |
| JVM 全量测试 | 98 个 XML 套件、796 项：795 通过、1 项真实供应商缓存探测跳过、0 失败、0 错误 |
| AndroidTest Kotlin 编译 | `:app:compileDebugAndroidTestKotlin` 通过 |
| Release Lint | `:app:lintRelease` 通过，0 errors、32 warnings、44 information |
| Debug / AndroidTest APK | 隔离 applicationId `com.lianwenqi.app.agentflowtest` 构建通过；测试包为 `com.lianwenqi.app.agentflowtest.test` |
| 定向设备回归 | MuMu Android 15 / `emulator-5554`：50 项通过；覆盖拆书流程、预览仓储/Flow、取消 trace、草稿 UI、响应控件、写入拦截；隔离包均卸载，正式包安装状态保持不变 |
| 截图 | 15 张 PNG 已从隔离包导出并通过 PNG 头校验，包含草稿弹窗、三类预览、响应控件及大字体场景 |
| Release 构建 | `:app:assembleRelease` 通过；包名 `com.lianwenqi.app`、版本 `4.9.0`、versionCode 106 |
| 签名 | `apksigner verify --verbose --print-certs` 通过；证书 SHA-256 `57e7ba02b70cfe0370af2bf2156f77d09fbea6d2a1bdbffc522901275ed3ee4f` 与既有正式包一致 |
| APK 结构 | `aapt2 dump badging` 确认非 debuggable；`zipalign -c -P 16 4` 和 ZIP `testzip()` 通过；native ABI 仅 `arm64-v8a` |
| VCS provenance | APK 内 revision `6c3d80f98ac9f27b82412bd15e90ff26c746862d` 与构建时 `git rev-parse HEAD` 一致 |
| Release SHA-256 | `a36a14d6f4d1e3e2cf4e7115627fc769d97b6da7ef2f0d1a75dac1f56d449663` |
| Git 空白检查 | `git diff --check` 通过（保留已有 CRLF 转换提醒） |

交付 APK、校验和、build-info 与测试说明位于 `dist/`，文件名以 `lianwenlu-4.9.0-agent-flow-20261203` 开头。

当时根 `RootNavHost` 阅读返回回归尚未通过：曾在 Activity 销毁时出现 `NavBackStackEntry` 生命周期处于 INITIALIZED 的崩溃，后续诊断也复现过等待阅读器正文超时；这些失败均不计入前述 50 项通过结果。此前“正文与返回断言已执行”的说明不足以代表整项通过。续测已确认测试宿主协程 / Room 事务调度干扰并修复，两种返回及完整 61 项最终结果见本页顶部续测记录。

未向真实模型供应商发起请求；真实小说抽取质量、约 50,000 字符上下文兼容性、多机型体验及截图目视验收仍需实际配置和人工验收。

## Agent 预览 UI 对齐与 release4.9.0 测试包（历史记录）


Agent 的正文、大纲、梗概预览入口改为白底紫边紫字；大纲预览分类筛选复用书籍大纲页分类胶囊；编辑大纲复用章节编辑页 `OutlineEditorDialog`。预览编辑隐藏分类模板保存操作，仍只修改本次草稿。版本名和内部构建号沿用现有 `4.9.0 / 106`。

| 检查 | 本轮结果 |
| --- | --- |
| JDK / Gradle | JDK 17.0.20.1、Gradle Wrapper 8.9 |
| JVM 全量测试 | 97 个 XML 套件、784 项：783 通过、1 项真实供应商缓存探测跳过、0 失败、0 错误 |
| AndroidTest Kotlin 编译 | `:app:compileDebugAndroidTestKotlin` 通过；未运行设备仪器测试 |
| Release Lint | `:app:lintRelease` 通过，0 errors |
| Release 构建 | `:app:assembleRelease` 通过；包名 `com.lianwenqi.app`、版本 `4.9.0`、versionCode 106 |
| 签名 | `apksigner verify --verbose --print-certs` 通过；证书 SHA-256 与已有 `dist/lianwenlu-release4.9.0.apk` 一致 |
| APK 结构 | `aapt2 dump badging` 确认非 debuggable；`zipalign -c -P 16 4` 和 ZIP `testzip()` 通过；native ABI 仅 `arm64-v8a` |
| VCS provenance | APK 内 revision 与构建时 `git rev-parse HEAD` 一致（`6c3d80f98ac9f27b82412bd15e90ff26c746862d`） |
| SHA-256 | `3545d86bc20e89a6ec8778bd90a22c32a90a18b2c24e2d63b8e0c07b2048d3e3` |
| Git 空白检查 | `git diff --check` 通过 |

交付 APK、校验和、build-info 与测试说明位于 `dist/`，文件名以 `lianwenlu-release4.9.0-agent-ui` 开头。自动化 UI 仪器用例已编译但未在设备上执行，因此尚未做设备端视觉/交互验收。

## Agent 长篇小说分批拆书（2026-12-03，4.9.0 / versionCode 105，未发布）

新增上传长文本的拆书询问、正文/世界观/人设多选、完整原文保存、章节/段落分批及同名设定增量合并。单批最多 12,000 字符；正文原样新建章节，初始正文与执行后快照同事务保存；提取检查点先于写入提议落库，确认及恢复优先复用成功/拒绝记录。写入事务内再次检查会话绑定。应用版本、Room v39 和依赖未因拆书功能改变。

| 检查 | 本轮最终结果 |
| --- | --- |
| Debug / AndroidTest 构建 | 独立源码副本两包构建成功，修正测试夹具后 AndroidTest 再构建成功 |
| JVM 全量 | 93 个套件、765 项：764 通过、1 项真实供应商缓存探测跳过，0 失败/错误 |
| 拆书专用 JVM | 20/20：100k 边界、无损覆盖超过 30 批、Unicode/编码/短读/容量边界、合并去重、检查点校验与章节撤销快照 |
| Android 15 设备回归 | 独立应用 ID `com.lianwenqi.app.noveltest`，33/33 通过，最终 `OK (33 tests)`，23.997 秒 |
| Engine/Room 集成 | 14/14：108,037 字全量逐批请求、每批最多 12,000 字、同名人设/世界观保留旧字段、正文无损且不请求模型、范围隔离、多于五轮确认、拒绝恢复、用户手工编辑保留、绑定及来源变化保护 |
| 上传/发送入口 | 10/10：真实 `Uri.fromFile` → AttachmentStore → ViewModel，单文件/合计/粘贴超过 100k 提示、恰好 100k 不提示、非空白字符计数、短文明确拆书、取消/移除及过期快照拒绝，询问前不建任务 |
| 多选面板 | 9/9：默认不选、多选/取消选择、未绑书禁用、普通附件与关闭互不误触发、返回保留输入、长书名和放大字号下固定操作区 |
| Debug Lint | 0 errors、33 warnings、44 information；未新增 baseline 或关闭规则 |
| 源码核对 | 独立副本与工作区 19 个拆书关键源码/测试文件 SHA-256 一致；Git 空白检查通过 |
| 设备清理 | 两个独立测试包均卸载成功，核对独立包名无残留；未覆盖安装或卸载原 `com.lianwenqi.app` |

首轮 33 项设备用例中 3 项失败均位于测试对新建目标书籍的“章节为空”断言：`BookRepository.createBook` 默认创建首章。最终改为比较换绑前后真实章节快照，保留阻止模型/写入、操作冲突及原书籍未变的断言；生产代码无需为此修改，随后完整 33 项复跑通过。

共享工作区构建期间出现过并行构建清理对方 R.jar 的编译/Lint 异常，最终将源码与构建输入复制到独立目录验证，未禁用检查或修改依赖。初次独立构建及最终测试/Lint 复核均成功；测试包仅为本地验证，未生成发布包、提交或推送。日志、独立源码校验、初次失败与最终设备结果在 `.local-backups/novel-extraction/`；最终设备日志为 `instrumentation.log`，汇总为 `test-summary.json`。

模型为确定性夹具，未请求真实供应商；恢复用例重建 Engine/Processor 并读取 Room 检查点，未执行真实杀进程/重启、长时间锁屏、断网/限流、系统文件选择器整页链路或大文件性能验证。真实小说的人设/世界观抽取质量及复杂别名归并仍需使用实际模型验收。

## 文风蒸馏后台运行（2026-12-03，4.9.0 / versionCode 105，未发布）

文风蒸馏改由应用级任务管理器和 WorkManager 前台 Worker 执行。单个待处理任务的源文本写入 `no_backup/style_distillation/`，检查点独立原子更新；成功批次提交后才开始下一批，最终结果和用户名称持久保留，等待确认保存。页面重开恢复进度、累计结果、模型与名称；离开页面、销毁 ViewModel 不取消蒸馏或保存。新进程恢复中断任务时先暂停，由用户决定是否重试未完成步骤。通知 Intent 和文风中心任务卡提供返回入口。普通单次分析保留页面会话语义，应用 / Room 版本及依赖保持原样。

补齐保存对账：档案已落库而任务状态写入失败时保留收据，重试只确认检查点，不重复创建档案；重启依据持久 SAVING 状态核对已保存结果。读取失败禁止覆盖旧任务，提供重新读取和确认放弃；暂停、放弃先隔离旧代次响应，清理失败可在下次启动重试，进程中断遗留的临时源文件也纳入清理。修正重复保存错误提示及 Worker 测试清理方法的返回类型。

| 检查 | 本轮最终结果 |
| --- | --- |
| Debug / AndroidTest 构建 | 修复后两包构建成功；已装两包 SHA-256 与最终构建产物一致，文风关键源码未晚于测试 APK |
| JVM 全量 | 93 个套件、765 项：764 通过、1 跳过、0 失败、0 错误；报告保存到本轮独立目录 |
| 核心后台任务 JVM | `StyleDistillationTaskTest` 19/19：检查点读回、模拟进程重建暂停、旧代次/重复执行隔离、最终整理续跑、保存对账及存储/清理故障保护 |
| 定向设备回归 | 最终 `OK (43 tests)`，59.16 秒；生命周期 4、后台界面 6、调度 2、Worker 2、新建文风界面 16、蒸馏保存 2、普通分析保存 5、备份恢复 6，全部通过 |
| 页面恢复与后台保存 | 真实 ViewModel 销毁/重建后保留进度、最终草稿、模型和名称；暂停恢复不重跑成功批次；最终整理和保存均可在页面销毁后完成。夹具使用独立临时任务文件和内存 Room |
| 通知入口 | 通知相同 extra/flags 的冷启动与热 Intent 返回均到达文风新建页；解析每次新生成的页面层级确认，不等同于实际点击系统通知栏的完整链路 |
| 大字体与界面 | 360dp、1.7 倍字体的操作可见性、完整文字边界/省略检查与回调通过；截图已留存，本轮模型不支持图像输入，未进行截图目视验收 |
| Debug Lint | 最终通过：0 errors、33 warnings、44 information；未关闭规则或新增 baseline |
| 设备恢复 | 17 个私有持久文件与 12 个外部文件的文件名/字节与测试前备份一致；10 项权限授权一致；`lianwenqi.db` 的 SQLite 完整性为 ok；应用保留安装且停止 |
| Git 空白检查 | 通过；既有 CRLF 提醒保留。未提交、推送、构建 Release 或发布 |

首轮 42 项设备结果包含两处失败：保存错误文案重复导致语义匹配歧义，以及 Worker 测试的 `@After` 返回布尔值使测试类无法初始化。修正后重新构建并完整复跑为 43/43。系统层级工具在该模拟器写出完整 XML 后以 139 退出；冒烟脚本先删除旧文件，再校验新 XML 可解析且包含目标页面内容，两次 Intent 检查均通过，退出码异常保留在证据中。

使用 MuMu Android 15，先做新备份，再 `adb install -r` 覆盖安装并限定 `am instrument`；未运行会卸载应用的 connected / UTP。模型使用确定性夹具，唯一 JVM 跳过项为真实供应商 `CacheHitProbeTest.probeRealProviderCache`。共享构建曾出现报告被其他会话覆盖及源文件晚于 APK 的情况，最终固定文风源码后重新构建，独立归档完整 JVM 报告，并核对实际安装包哈希；中途失败/终止日志保留。

仍未覆盖真实供应商整书蒸馏质量、约 50,000 字符请求的上下文兼容性、真实断网/限流/超时、长时间锁屏后台、系统杀进程/设备重启后的实际恢复、通知权限与前台服务启动失败、实际通知栏点击、多机型、大文件性能，以及文件选择器到真实模型和保存的整页端到端链路。下方 26 项记录为后台改造之前的历史结果，其中页面内存限制仅描述该阶段。

本轮日志、前后设备快照、截图、完整 JVM 报告和恢复证据位于被忽略的 `.local-backups/style-distillation-308b/`：最终构建 `verified-packages.log`、Lint `verified-lint.log`、设备 `final-regression.log`、统计 `test-stats.json`、恢复 `restore-check.json`、最终核对 `final-audit.json`。

## 文风蒸馏续作与回归（2026-12-03，4.9.0 / versionCode 105，未发布）

本轮接续全量分批蒸馏、累计预览、页面会话内暂停续跑、失败批次重试、独立最终整理及档案保存。复核并修正错误状态正文的前缀处理，使专用最终整理错误与旧批次错误的展示一致。另修复独立文风档案的备份恢复：空备份判断包含档案，旧备份可从档案推断书籍分区；勾选该分区时，即使没有书籍也在事务内恢复档案。未修改应用 / Room 版本或依赖。

| 检查 | 本轮结果 |
| --- | --- |
| Debug / AndroidTest 构建与 Debug Lint | 最终源码全部通过；Lint 0 errors / 32 warnings / 44 information |
| JVM 单元测试 | 88 个套件、723 项：722 通过、1 跳过、0 失败、0 错误；最终全量统计已另存本轮目录 |
| 定向设备回归 | 最终 `OK (26 tests)`，42.608 秒：新建文风界面 13 项、蒸馏专用集成 2 项、普通分析保存 5 项、备份恢复 6 项，全部通过 |
| 蒸馏专用持久化 | 新增 2 项设备测试已通过：真实 Service → Runner → Saver → Room → 写作约束；蒸馏档案 ZIP 往返保持来源元数据、v2 可信度和书籍绑定重映射 |
| 独立档案备份 | 新增 3 项设备测试已通过：仅档案 ZIP、无书籍的档案与提示词混合备份、未选择书籍分区时不恢复档案；既有绑定 / 同名复用 / 旧格式测试保留 |
| 设备数据 | 最终数据库、DataStore、files 与 no_backup 共 17 个持久文件，以及 12 个外部文件的文件名 / 字节与本轮备份一致；10 项权限授权状态一致；SQLite 完整性为 ok，应用保留安装且停止 |
| Git 空白检查 | 通过，既有 CRLF 提醒保留；未提交 / 推送 / 发布 |

上轮标记为“大字体裁切”的两项在当前布局中属于测试误报：`TextLayoutResult.didOverflowWidth` 比较保留父约束宽度的段落与收紧后的节点。例如段落宽 536px，实际行右边界约 265.70px，节点宽 267px，实际文字未超过节点。回归现检查实际行左右边界、纵向溢出、字符完整性、省略情况及可见节点范围，保留 1px 的坐标取整容差；同时补齐错误正文滚动定位。此结论来自设备语义与文字布局断言，当前模型不支持图像输入，未完成截图目视验收。

唯一跳过项仍为 `CacheHitProbeTest.probeRealProviderCache`，本轮未请求真实供应商。设备测试使用 MuMu Android 15 上的覆盖安装与限定 `am instrument`，未运行会卸载应用的 connected / UTP；新增持久化测试使用内存 Room，模型响应用确定性夹具，ZIP 使用独立临时文件并清理；涉及绑定往返的夹具清空无关大纲偏好，避免写入真实 DataStore。

仍未覆盖真实供应商的整本书蒸馏质量、约 50,000 字符请求的上下文兼容性、真实断网 / 限流 / 超时、长时间锁屏后台运行、多机型与大文件性能，以及文件选择器 → ViewModel → 真实模型 → 保存的整页端到端链路。暂停续跑仅保证当前页面会话内的检查点；离开页面、杀进程、设备重启后的持久化续跑尚未实现，不能记为已验证支持。本轮未构建 Release 包或发布。

本轮日志、前后设备快照、截图和统计保存在被忽略的 `.local-backups/style-distillation-4907/`。

## Agent 补充信息底部面板（2026-12-02，4.9.0 / versionCode 105，未发布）

根据用户查看截图后的反馈，将 `AgentClarificationSheet` 从居中弹窗改为 `ModalBottomSheet` 底部上拉面板；保留现有配色、正文滚动、点选提交、长按展开和输入 trim 行为。底部操作区独立固定，面板的独立窗口显式选择键盘 resize 模式，由 Material 组件处理 IME 与导航栏避让，关闭时恢复原窗口模式。未修改应用 / Room 版本或依赖。

| 检查 | 本轮最终结果 |
| --- | --- |
| Debug / AndroidTest 构建、JVM 与 Lint | 全部构建成功；JVM 86 套件、703 项，702 通过、1 项真实供应商探测跳过；Lint 0 errors / 32 warnings / 44 information |
| 保留安装设备回归 | 4 个测试类合计 `OK (15 tests)`：补充信息面板 4 项、时间线组件 4 项、聊天页集成 2 项、计划编辑 5 项；使用覆盖安装与限定 `am instrument`，未运行会卸载应用的 connected / UTP 清理 |
| 面板位置与长内容 | 实际底部操作区贴底；滚动长问题和候选回答时操作区不移动；关闭不提交，点选及输入提交有效 |
| 键盘避让 | 测试包内原生停靠 `InputMethodService` 提供真实 480px IME 遮挡；900×1600 屏幕中操作区为 y=976～1120，键盘顶端 y=1120，两个按钮完整触控区域均在键盘上方，提交交互通过 |
| 新鲜备份与恢复 | 本轮开始前重新备份数据库、files 与 no_backup 共 17 个文件；最终所有文件名与字节一致，SQLite 完整性为 ok，权限授权一致，原默认输入法、启用列表、子类型和硬件键盘显示设置均恢复；应用仍安装且停止 |
| 截图 | 共 11 张正式 PNG 完整性通过；新图为聊天页上拉框、常态面板、长内容及键盘场景，未将诊断图片计入正式清单；修正后仍待用户目视确认 |
| Git 空白检查 | `git diff --check` 通过，既有 CRLF 提醒保留；未提交、推送或发布 |

设备原有输入法虽报告已显示，但对被测窗口返回的 IME 遮挡高度为 0，因此没有将其记录为键盘避让通过。最终键盘验收明确使用仅存在于 AndroidTest APK 的原生停靠输入法；测试后已切回原输入法并恢复相关设置，未新增生产依赖或生产输入法组件。中间失败日志、窗口坐标及本轮恢复证据保存在 `.local-backups/agent-activity/clarification-validation-20261202/`，最终结果对应 `instrumentation-5.log` 与 `restore-verification.json`；汇总为 `.local-backups/agent-activity/final-summary.json`。

`running-collapsed.png` 是时间线组件的独立测试截图，不代表新增了独立运行页面。正式代码的当前任务运行过程位于 Agent 聊天回复卡片内；新图 `clarification-in-agent-chat.png` 来自真实 Room → ViewModel → AgentChatScreen 的集成夹具。当前模型未目视图片，文件检查和布局断言不等同于用户验收。

## Agent 运行节点时间线（2026-12-02，4.9.0 / versionCode 105，未发布）

自动模式新增「运行过程」卡片，读取已有模型请求、工具执行、步骤与补充信息记录，回显思考、调用工具、等待回答、写入确认、暂停、恢复及终态。活动状态收起时保留最近 3 个节点，展开后保留完整记录；工具节点可展开参数、结果、错误与耗时。问题和待确认写入共存时保留两个操作入口。只展示公开执行状态，不读取隐藏推理正文；不更改应用版本、Room 版本或依赖。

| 检查 | 实际结果 |
| --- | --- |
| 主程序与 AndroidTest 编译 | 通过；最终 AndroidTest 构建与 Debug Lint 为 `BUILD SUCCESSFUL in 1m 7s` |
| JVM 单元测试 | 86 个套件、703 项：702 通过、1 跳过、0 失败、0 错误 |
| 新增状态映射单测 | `AgentActivityPresentationTest` 8 项通过，覆盖事件顺序、问题与写入共存、终态、旧任务/执行轮次隔离、未知结果、长内容截断和空记录 |
| MuMu Android 15 组件测试 | `AgentActivityTimelineUiTest` 4/4 通过，覆盖最近节点、完整展开与工具详情、问题重开、问题与写入两个入口、完成后移除待处理操作 |
| MuMu Android 15 页面集成 | `AgentActivityScreenTest` 2/2 通过，串联真实 Room → ViewModel → 页面，覆盖暂停且没有最终回复的工具/模型记录、关闭问题弹窗后从时间线重新打开 |
| 保留安装复跑 | 使用 `adb shell am instrument` 执行上述两类测试，`OK (6 tests)`，8.625 秒；结束后应用仍安装 |
| Debug Lint | 0 errors、32 warnings、44 information；未新增 baseline 或关闭规则 |
| 数据恢复核对 | 数据库主文件、WAL、SHM 和 DataStore 共 4 个文件与测试前备份逐字节一致；SQLite `integrity_check` 为 `ok`；两张原背景图已从更早备份恢复并逐字节校验 |
| 截图验收 | 原 7 张 900 × 1600 PNG 已保存；用户已确认看到重发截图，并指出补充信息应改为底部上拉框且避让底部按钮。原实现未获验收；修正与新截图验证另记于本页补充信息底部面板一节 |
| Git 空白检查 | `git diff --check` 通过；既有 CRLF 转换提醒保留 |

唯一跳过项为需真实供应商的 `CacheHitProbeTest.probeRealProviderCache`。设备夹具只创建本地临时会话和执行记录，未发起真实模型请求；暂停页测试修正为查找未合并语义树并先滚入视口，问题断言限定弹窗祖先。最终生产代码未因测试选择器问题改写。

本机 `connectedDebugAndroidTest` 的 UTP 清理在结束后移除了被测应用安装，因此最终改用覆盖安装 Debug/AndroidTest APK 后直接执行仪器测试。恢复时保留中间快照并核对设备没有新增业务变更；测试后的章节差异全部属于启动时按内容签名刷新的内置说明书（14 章），偏好差异为 `manual_signature` 和 `background_running`。最终已从测试前备份恢复原数据库与偏好，4 个文件 SHA-256 全部一致；应用保持停止状态，未再次启动触发说明书刷新。本轮最早备份只包含数据库与 DataStore；随后检查偏好引用，另从 `chat-collapse` 与 `agent-preview-490` 两份更早备份中找回两张同名、同内容的原书架/阅读背景图，按原路径恢复并逐字节核对。原数据库、偏好及这两张背景图均已还原；未保存测试前系统权限快照，不能声明系统权限或完整应用状态已恢复。

截图位于被忽略的 `.screenshots/agent-activity/`，备份、构建日志、仪器测试日志、数据差异和 `final-restore-verification.json` / `final-summary.json` 留在 `.local-backups/agent-activity/`。当前模型不支持图像输入，模型自身未查看截图；文件完整性检查和 Compose 断言不等同于目视验收。此前错误记录的验收完成状态已撤销；重发后用户确认看到截图，并指出补充信息面板位置不符合要求。修正后的用户验收仍待确认，最新状态见 `visual-review-confirmation.json`。`running-collapsed.png` 来自 `AgentActivityTimelineUiTest` 单独挂载组件的测试；正式页面通过 `AgentChatScreen` 的 `AutoLiveAssistantCard` 在回复卡片中展示，当前任务生成回复后由 `AgentMessageRow` 内展示，未新增单独的运行状态页面。该核查不等同于确认开始下一轮 AUTO 后旧任务仍保留时间线入口；当前历史工件流只收集 PLAN，这一既有边界未在本轮改写。未创建 Git 提交、标签、推送或 Release 发布包。

## 侧边 AI 单条消息折叠状态回归（4.9.0 / versionCode 105，未发布）

修复普通 AI 对话与编辑器侧栏的 `ChatMessageItem`：用户消息、当前回答版本和独立助手消息均读取 `ChatMessage.contentCollapsed`，展开 / 收起经现有 ViewModel → Repository → DAO 链路写回。顶部 AI 收起入口与回答工具栏共用同一条回复的状态；不新增偏好键、不变更数据库版本。

在 MuMu Android 15（`127.0.0.1:16384`）上保留数据覆盖安装 Debug 包，实际运行以下设备回归：

- 用最终的两个问题回归用例验证修复前实现，两项均在滚动回看 / 整组重开后的折叠状态断言失败，确认覆盖用户报告的行为。
- 修复后 `AiChatCollapseStateUiTest` **5/5 通过**：24 轮对话中最后回复滚出列表再回看、整组开合后用户消息和回复各自保持状态、关闭重开抽屉与重建 ViewModel、回答版本各自记忆、独立助手消息恢复。
- 既有 `ChatConversationUiTest` **4/4 通过**：分组头尾开合、长内容尾条、文件清单、窄工具栏操作。两类合计 **9/9**，运行耗时 14.874 秒。

使用 JDK 17、Gradle Wrapper 8.9 执行 `:app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug`，随后重新编译最终设备测试夹具并运行上述设备用例：

| 检查 | 结果 |
| --- | --- |
| Debug 与 AndroidTest APK | 构建通过 |
| JVM 单元测试 | 85 个套件、695 项：694 通过、1 跳过、0 失败、0 错误 |
| Debug Lint | 0 errors、32 warnings，未新增 baseline 或关闭规则 |
| 修复差异 | 对照修改前工作区源码快照检查，仅接入现有折叠持久化回调及状态读取；保留已有编辑 |
| Git 空白检查 | 通过 |

跳过项仍为需真实供应商的 `CacheHitProbeTest.probeRealProviderCache`。本轮未发起真实 AI 请求，设备回归使用临时书籍和会话；最终测试在结束时回收自建记录、移除自建展开偏好并恢复原模型选择。模拟器测试前的数据备份、构建与仪器测试日志及 3 张截图保存在被忽略的 `.local-backups/chat-collapse/`；截图已保存，验收依据是设备上的 Compose 交互与 Room 状态断言，未逐图目视复核。本轮未构建或发布 Release 包。

## Agent 三类草稿预览回归（4.9.0 / versionCode 105）

本轮新增正文、大纲和梗概三个独立预览工具；三者可在同一轮调用，并在同一条 AI 回复下同时展示入口。正文复用现有阅读器，大纲复用现有分类和卡片，大纲与梗概编辑只保存本次草稿。Room 仍为 v39。

已在 MuMu Android 15（`127.0.0.1:16384`）保留数据覆盖安装 Debug 4.9.0，执行最终的四个预览测试类，共 **14/14 通过**：

- `AgentPreviewRepositoryTest`：3 项，覆盖持久化重开、同内容重试、会话隔离、编辑重读及类型约束。
- `AgentContentPreviewFlowTest`：3 项，覆盖三类完整快照、正式书籍数据隔离、Flow 通知、任务/回复关联、删除旧回复保留现有草稿；并通过真实 `AgentToolExecutor` 验证同任务三类工具复用上游 `call_0` 时仍分别保存，原样重试不覆盖用户编辑，参数变化可另存新草稿。
- `AgentContentPreviewUiTest`：6 项，覆盖三按钮同时显示且位于回复卡片外、正文阅读与两种返回路径、输入与滚动位置保持、大纲分类和字段编辑、取消/保存及失败后保留编辑内容。
- `AgentContentPreviewScreenTest`：2 项，串联已注册工具、真实 Room、`AgentChatScreen`、预览打开和编辑重开，确认三按钮可同时存在；暂停且无最终回复的任务仍可打开已保存草稿。

预览幂等键仅对三个新工具追加工具名和参数指纹，避免部分供应商跨轮复用工具 ID 时丢失另外两类预览；既有工具键不变。新增 5 项 JVM 回归核对稳定重试、三工具及参数隔离、旧工具键兼容。

设备测试通过确定性工具参数执行，没有向真实供应商发送生成请求。仪器测试临时会话在结束时删除，并恢复原会话与阅读设置；未卸载模拟器原应用。已保存 12 张设备截图，界面验收依据为 Compose 交互和布局边界断言，未完成截图逐图目视审查。原应用数据备份留在被忽略的 `.local-backups/agent-preview-490/`。

最终构建与交付复核均已完成，未创建 Git 提交、标签或推送：

| 检查 | 最终结果 |
| --- | --- |
| Debug / AndroidTest 构建及 JVM | `BUILD SUCCESSFUL in 1m 24s`；85 个套件，695 项：694 通过、1 跳过、0 失败、0 错误 |
| Release 构建与两种 Lint | `BUILD SUCCESSFUL in 7m 4s`；Debug 为 0 errors / 32 warnings，Release 为 0 errors / 30 warnings |
| 跳过项 | 仅 `CacheHitProbeTest.probeRealProviderCache`，未请求真实供应商 |
| 版本与包名 | 两包均为 4.9.0 / versionCode 105，`com.lianwenqi.app` |
| Release 签名与 ABI | `apksigner verify` 通过；证书与既有 4.9.0 Release 一致；arm64-v8a，未启用 debuggable |
| Debug 签名与 ABI | 签名验证通过；arm64-v8a / x86_64；保留 MuMu 原调试签名覆盖升级路径 |
| APK 完整性 | 两包 ZIP CRC、16 KiB ZIP 对齐及复制后 SHA-256 一致性检查均通过 |

交付文件保存在 `dist/`：

- `lianwenlu-4.9.0-release-agent-previews.apk`：26,171,276 字节，SHA-256 `fbfe953e6dc67e023ff5846daa3351a4ae73e7e06b73ab7a2f3e56985634729a`。
- `lianwenlu-4.9.0-debug-agent-previews.apk`：61,804,636 字节，SHA-256 `4de6673ec17726ce0dec6e665697ee7bb95c288be735fc37e00cd1f2c6cdd33a`。
- 同目录附两份 `.apk.sha256` 及 `lianwenlu-4.9.0-agent-previews-build-info.json`。原有历史 APK 保持原样。

Release 与模拟器当前 Debug 签名不同，不能相互直接覆盖；MuMu 测试使用 Debug 包，不卸载或清空应用数据。用户手机若安装的是既有正式签名版本，可使用 Release 包测试。

## 当前工作区整理（4.9.0 / versionCode 105，未发布）

本轮保留整理前已有的 13 个修改文件，整理 Agent 展示组件、文档入口和历史资料；不变更应用/数据库版本、依赖或路由，也未创建发布包或提交。以下是本轮实际执行结果，与后面的历史发布验证分开记录。

使用 JDK 17 与 Gradle Wrapper 8.9，在 Git Bash 中执行：

```bash
JAVA_HOME=/d/jdk17 PATH=/d/jdk17/bin:$PATH ./gradlew --offline --no-daemon --console=plain :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintDebug
```

最终输出 `BUILD SUCCESSFUL in 4m 37s`，43 项 Gradle 任务中 18 项执行、25 项为最新。

| 检查 | 本轮结果 |
| --- | --- |
| 主程序 Kotlin 编译 | 通过 |
| JVM 单元测试 | 81 个套件，共 658 项：657 通过、1 跳过、0 失败、0 错误 |
| Android 测试 Kotlin 编译 | 通过；未执行设备仪器测试 |
| Debug Lint | 0 errors、32 warnings；未创建 baseline 或关闭规则 |
| Agent 提取前后核对 | 对照整理前源码快照，22 个函数的参数、默认值和函数体一致；10 个声明移入两个同包文件，仅 6 个跨文件函数由 private 改 internal |
| 原有工作区改动 | 从整理前补丁还原比对；除组件提取、更新日志重分类和下述重复声明修复外，原有代码改动保留 |
| 历史文本归档 | 归档内容与 Git 原文一致（比较时统一换行符），原文件直接移动并保留 |
| 文档与说明书 | 46 个相对链接目标有效；说明书按现有 `## ` 切章规则检查，14 章均有正文，Agent 为第十三章、FAQ 为第十四章 |
| Git 空白检查 | `git diff --check` 通过 |

首轮编译发现 `Prefs.markDetailOpened(bookId, chapterId)` 在原工作区存在两个同名声明。移除仅写旧键的重复方法，保留按书籍记录最近章节、同时兼容旧键的新实现，随后重跑上述完整命令通过。未顺带改动其他偏好逻辑。

唯一跳过项为 `CacheHitProbeTest.probeRealProviderCache`，本轮未发起真实供应商探测。现有 `AgentConversationUiTest` 涉及提取后的消息行；实时思考头、实时回复卡和三张状态卡没有直接组件测试，源码逐字核对与编译通过不能代替其渲染验证。

本轮未运行 `connectedDebugAndroidTest`，未验证设备上的界面、Room 迁移、进程中断/重启恢复、后台权限、真实网络或安装升级；未重新打包 APK、校验签名或发布版本。详细构建日志、整理前补丁/源码快照与核对脚本留存在被忽略的 `.local-backups/`，测试和 Lint 报告位于 `app/build/`。

## 4.9.0 Release（versionCode 105）

本次包含发布前工作区已有的全局规则偏好、聊天/阅读界面、自定义取色器与字体管理更新，以及书籍预览页收起字体列表显示前 8 个的修复。

使用 Temurin JDK 17.0.20.1 与 Gradle Wrapper 8.9 执行：

```bash
JAVA_HOME=/d/jdk17 PATH=/d/jdk17/bin:$PATH ./gradlew --no-daemon --console=plain :app:assembleRelease :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintRelease
```

| 检查 | 结果 |
| --- | --- |
| Release APK 构建 | 通过，4.9.0 / versionCode 105，包名 `com.lianwenqi.app`，arm64-v8a |
| JVM 单元测试 | 81 个套件，共 658 项：657 通过、1 跳过、0 失败、0 错误 |
| Android 测试 Kotlin 编译 | 通过；模拟器离线，未执行设备仪器测试 |
| Release Lint | 0 errors、30 warnings |
| APK 签名 | `apksigner verify` 通过；证书 SHA-256 与既有 4.8.9 发布证书一致 |
| APK 完整性与 ZIP 对齐 | ZIP 完整性与 16 KiB ZIP 对齐检查通过 |
| 字体收起逻辑 | 合并内置字体与已排序导入字体后取前 8 个，继续每行 4 个排列；展开时展示完整列表 |

唯一跳过项仍为需真实供应商配置的 `CacheHitProbeTest.probeRealProviderCache`，未发起真实供应商探测。未在真机或模拟器上验证两行字体的实际渲染、数据库迁移及新增界面交互。

## 4.8.9 Release（versionCode 104）

使用 Temurin JDK 17.0.20.1 与 Gradle Wrapper 8.9 执行：

```bash
JAVA_HOME=/d/jdk17 PATH=/d/jdk17/bin:$PATH ./gradlew --no-daemon --console=plain :app:assembleRelease :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintRelease
```

| 检查 | 结果 |
| --- | --- |
| Release APK 构建 | 通过，4.8.9 / versionCode 104，包名 `com.lianwenqi.app`，arm64-v8a，release 构建 |
| JVM 单元测试 | 635 项：634 通过、1 跳过、0 失败、0 错误 |
| Android 测试 Kotlin 编译 | 通过；未在设备或模拟器上执行 |
| Release Lint | 0 errors、30 warnings |
| Release 签名配置 | Gradle `signingReport` 的 SHA-256 与既有 4.8.8 发布证书一致 |
| Git 空白检查 | `git diff --check` 通过 |

唯一跳过项为需真实供应商配置的 `CacheHitProbeTest.probeRealProviderCache`；本次没有发起真实供应商探测。真机安装、后台运行权限/重启恢复、弹窗键盘与长文本交互及字体实际渲染未验证。

## 4.8.8 Release（versionCode 103）

本次包含打包前工作区内全部源码与测试改动，创建本地发布提交；不推送远端、不移动已有 `v4.8.8` 标签，也不在设备上自动安装。

使用 JDK 17 与 Gradle Wrapper 8.9 执行：

```bash
JAVA_HOME=/d/jdk17 ./gradlew --no-daemon --console=plain :app:assembleRelease :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintRelease
```

| 检查 | 结果 |
| --- | --- |
| 签名 Release APK 构建 | 通过，4.8.8 / versionCode 103，arm64-v8a，未启用 debuggable |
| JVM 单元测试 | 78 个套件，共 635 项：634 通过、1 跳过、0 失败、0 错误 |
| Android 测试 Kotlin 编译 | 通过；未在设备上执行 |
| Release Lint | 0 errors、30 warnings |
| APK 签名与升级证书 | 验证通过，证书与已有 4.8.7 安装包一致 |
| APK 完整性与 ZIP 对齐 | ZIP 完整性与 16 KiB ZIP 对齐检查通过 |
| 包名与系统版本 | `com.lianwenqi.app`，minSdk 26、targetSdk 35 |

打包复核中修正了字体 Unicode cmap format 4 的段数组偏移及最小长度；测试样本补齐完整表头，增加仅终止段与截短数组回归。修正测试样本后先复现旧实现的 3 项失败，再修正实现并运行完整验证。唯一跳过项仍为需真实供应商配置的 `CacheHitProbeTest.probeRealProviderCache`，没有发起真实供应商探测。

提交后重新打包并核对 APK 内的 VCS revision 与发布提交一致；交付文件位于被忽略的 `dist/`，同目录附 SHA-256 和构建记录。真机安装、通知与电池权限、后台/锁屏恢复、弹窗键盘与长文本交互及字体实际渲染由用户自行验证。

## 历史工作区整理验证（4.8.7 / versionCode 102）

以下为此前工作区整理时的验证记录；当时只创建本地提交，没有推送远端或发布版本。

## 已执行

使用 JDK 17.0.20.1 与 Gradle Wrapper 8.9，在 Git Bash 中执行：

```bash
JAVA_HOME=/d/jdk17 ./gradlew --no-daemon --console=plain :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintDebug
```

最终输出为 `BUILD SUCCESSFUL`，43 项 Gradle 任务中 17 项执行、26 项为最新。

| 检查 | 结果 |
| --- | --- |
| 主程序 Kotlin 编译 | 通过 |
| JVM 单元测试 | 75 个测试套件，共 622 项：621 通过、1 跳过、0 失败、0 错误 |
| Android 测试 Kotlin 编译 | 通过；未在设备上执行 |
| Android Lint | 0 errors、28 warnings |
| Git diff 空白检查 | 通过 |
| 重复图标导出 | 12 份文件与 `icons/chapter_editor/` 中同名源文件 SHA-256 一致，已清除散装副本 |

跳过项为 `CacheHitProbeTest.probeRealProviderCache`：真实供应商探测需要显式配置测试端点、模型和 API Key；本轮没有发起该外部请求。

## 审查中修复

- 修正新增 UI 测试的缺失导入、无效扩展导入、当前依赖不支持的同步调用以及测试边界几何计算。
- 新增 AI 模型绑定集成测试原本会留下 `bookId = null` 的新会话；现记录会话归属并在 teardown 回收，恢复原有活动模型。
- 编辑器撤销/重做改用 `removeAt(lastIndex)`，避免 `List.removeLast()` 在 Android API 35 之前不可用。
- PDF 排版使用当前 API 标注认可的换行策略常量。
- 移除两个未使用约束的 `BoxWithConstraints`，保留原布局行为。
- 附件预览用按路径/类型记忆的 State 与 `LaunchedEffect` 读取缓存，明确管理加载结果与切换时重置。
- 添加换行约定，重建未改变内容的 Gradle shell wrapper 为 LF，修复本机 Git Bash 启动问题；项目配置不再固定本机 JDK 绝对路径。

## 限制与后续

28 条 Lint 警告主要为 Compose API/命名约定、长矢量路径、ChromeOS ABI 提醒及 SharedPreferences/Application 单例的静态分析提示。它们不阻止构建，本轮没有创建 baseline 或关闭 Lint 规则。

本轮未运行 `connectedDebugAndroidTest`，没有操作设备上的真实数据库。Room 迁移与 Compose UI 的运行时断言、实际网络下载/重定向/取消、通知权限、未知来源授权和系统安装流程仍需要在专用安卓设备或模拟器上验证。未重新执行含 JNI 原生库的完整 APK 打包；`dist/` 中已有安装包与 ZIP 保留，原生配置元数据保留，原生编译产物随 Gradle clean 清除。

验证后使用 `:app:clean` 清除约 721 MiB 的构建与测试输出，以及约 360 MiB 的原生编译产物，合计释放约 **1.06 GiB**。原始详细 Lint 文本留存在被忽略的 `.local-backups/` 内，JVM 测试统计记录于此；重新执行上述命令即可再生成报告。
