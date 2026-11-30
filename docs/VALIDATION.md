# 工作区整理验证记录

验证基于本轮整理后的源码，应用版本仍为 4.8.7（102）。本轮只创建本地提交，没有推送远端或发布版本。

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
