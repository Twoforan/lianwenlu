# Agent 构建规则（本机 Windows）

本文件记录构建环境、命令和故障处理，不包含签名密码、API Key 或其他凭据。工作区为项目仓库根目录；机器专属工具路径通过环境变量配置，不入库。

## 1. 项目与工具链

- 必须使用 **JDK 17**，不要使用系统默认的 JDK 25。先将本机 JDK 17 安装路径配置到 `JAVA_HOME`。
- Git Bash 环境变量：

  ```bash
  export PATH="$JAVA_HOME/bin:$PATH"
  ```

- Gradle Wrapper：8.9。
- Android Gradle Plugin：8.7.3。
- Kotlin：2.0.21。
- Android SDK / Build Tools：35。
- NDK：27.2.12479018。
- CMake：3.22.1。
- Release 仅包含 `arm64-v8a`；Debug 额外包含 `x86_64`。
- 本机约 24 GB 内存。Release D8 构建需要较大的 Java 堆；构建期间尽量关闭占内存较大的程序。

## 2. 每次构建前检查

在仓库根目录执行，先确认没有并行 agent 或旧 Gradle 任务正在写同一份 `app/build`：

```bash
export PATH="$JAVA_HOME/bin:$PATH"
java -version
./gradlew --version
./gradlew --status
git status --short --branch
git diff --check
```

首次克隆或子模块缺失时执行：

```bash
git submodule update --init --recursive
```

不要把 `local.properties`、`keystore/`、API Key、密码或机器绝对路径写入源码、提交或日志。

## 3. 日常验证命令

JVM 测试、AndroidTest Kotlin 编译和 Release Lint：

```bash
./gradlew --offline --no-daemon --console=plain \
  :app:testDebugUnitTest \
  :app:compileDebugAndroidTestKotlin \
  :app:lintRelease
```

历史验证基线：93 个 JVM 测试套件、765 项测试，764 通过、1 跳过、0 失败；AndroidTest Kotlin 编译通过；Release Lint 为 0 errors。当前结果以本次构建报告为准。跳过项需要真实供应商配置，不要为了消除它而发送真实 API 请求。

### Kotlin 增量编译与耗时诊断

- 常规构建保留默认 **Kotlin daemon**。不要额外强制 `-Pkotlin.compiler.execution.strategy=in-process`：本项目 Kotlin 2.0.21 的这条路径会清理任务输出及本地增量状态，源码有变化时重编整个 Kotlin 任务；仅作为已确认 daemon 故障时的一次性回退。Gradle 的 `UP-TO-DATE` 检查仍可命中，不能据此认定文件级增量编译正常。
- Gradle JVM 与 Kotlin daemon 是两个进程。配置堆上限时分别考虑，可通过 `-Pkotlin.daemon.jvmargs='-Xmx4g'` 显式限制编译器堆，避免盲目将两个进程都设为大堆。`--no-daemon` 不等于禁用 Kotlin daemon。
- `--no-parallel` 只关闭项目并行，不会阻止同一 app 的不同编译任务通过 worker 并发。在本机资源紧张、同时检查 Debug/Release 与测试时可用 `--max-workers=1` 降低竞争，不把 worker 数加倍视为必然提速。
- 异常变慢时给原命令增加 `--profile --info`，分别记录 KSP、Kotlin、JVM 测试、Lint 和打包耗时及重编原因。对比相同任务是否实际执行，不用已复用 Kotlin 输出的 `assembleRelease` 或无改动增量结果代替全量编译耗时。

普通 Debug 包：

```bash
./gradlew --offline --no-daemon --console=plain :app:assembleDebug
```

## 4. 本机 Release 构建规则（重要）

根目录 `gradle.properties` 默认堆只有约 2 GiB。本工作区的 Release 在 `:app:dexBuilderRelease` 阶段可能让 D8 堆接近耗尽，表现为长时间高 CPU、没有新日志、但没有立即报错。**Release 不要只使用默认 2 GiB 堆。**

推荐命令：

```bash
./gradlew --offline --no-daemon --max-workers=2 --no-parallel \
  -Dorg.gradle.jvmargs='-Xmx6g -Dfile.encoding=UTF-8' \
  --console=plain :app:assembleRelease
```

历史成功构建使用上述 6 GiB 堆配置，耗时约 7 分 45 秒。Release 签名由被忽略的 `local.properties` 配置决定；不要在命令行回显或日志中打印签名密码。

如果仍需 PowerShell，先将 `JAVA_HOME` 配置为本机 JDK 17：

```powershell
$env:Path = "$env:JAVA_HOME\bin;" + $env:Path
.\gradlew.bat --offline --no-daemon --max-workers=2 --no-parallel `
  "-Dorg.gradle.jvmargs=-Xmx6g -Dfile.encoding=UTF-8" `
  --console=plain :app:assembleRelease
```

Git Bash 命令优先；PowerShell 中的反引号是续行符，不要改成 Bash 的反斜杠。

## 5. D8 构建异常处理

### 症状

- `app/build/outputs/apk/release/output-metadata.json` 仍显示旧的 versionCode；
- `app-release.apk` 修改时间没有更新；
- Gradle 停在 `dexBuilderRelease`，进程持续高 CPU，长时间没有新输出；
- `jcmd <Gradle-Daemon-PID> GC.heap_info` 显示约 2 GiB 堆已接近满载。

### 处理顺序

1. 不要把旧 APK 当成新包交付，先读取 `output-metadata.json`。
2. 先停止当前 agent 自己启动的 Gradle 任务；不要误杀其他项目的 Java 进程：

   ```bash
   ./gradlew --stop
   ```

3. 确认没有遗留的本项目 `assembleRelease` / `GradleDaemon` 进程。
4. 用第 4 节的 6 GiB 堆、`--max-workers=2 --no-parallel` 重试。
5. 若需要诊断，使用本机 JDK 的 `jcmd`：

   ```bash
   "$JAVA_HOME/bin/jcmd.exe" <PID> GC.heap_info
   "$JAVA_HOME/bin/jcmd.exe" <PID> Thread.print > .local-backups/gradle-threads.txt
   ```

6. 只有确认进程属于本次任务且已经停止后，才清理对应临时构建输出；不要无差别删除 `.gradle/`、`app/.cxx/` 或其他 agent 的缓存。

## 6. Release 产物核验

构建完成后必须核对：

```python
import json
import re
from pathlib import Path

build_file = Path('app/build.gradle.kts').read_text(encoding='utf-8')
version_name = re.search(r'versionName\s*=\s*"([^"]+)"', build_file).group(1)
version_code = int(re.search(r'versionCode\s*=\s*(\d+)', build_file).group(1))
metadata = json.loads(Path('app/build/outputs/apk/release/output-metadata.json').read_text(encoding='utf-8'))
element, = metadata['elements']
assert metadata['applicationId'] == 'com.lianwenqi.app'
assert element['versionName'] == version_name
assert element['versionCode'] == version_code
assert element['outputFile'] == 'app-release.apk'
print('metadata OK:', element)
```

还必须完成：

- `apksigner verify --verbose --print-certs` 通过；
- Release 证书 SHA-256 与既有正式包一致，确保可以覆盖升级；
- `aapt2 dump badging` 确认包名 `com.lianwenqi.app`、版本与 `app/build.gradle.kts` 当前源码值一致，且不是 debuggable；
- `zipalign -c -P 16 4` 通过；
- APK ZIP `testzip()` 无损坏；
- APK 内 native ABI 只有 `arm64-v8a`；
- 生成 APK 的 SHA-256 校验文件；
- 用 `git rev-parse HEAD` 与 APK VCS provenance（若构建开启该信息）比对；
- 在 `dist/` 保存 APK、校验文件、构建信息和测试说明。`dist/` 被 `.gitignore` 忽略，不要把 APK 或签名材料加入 Git。

## 7. 版本与提交

- 版本号以 `app/build.gradle.kts` 为准，不要只根据旧 APK 或旧文档判断版本。
- 当前发布版本约定为 `Android versionName 5.1.2 / versionCode 120（修订包）、Windows 1.0.0`；版本变化时，必须同步检查 README、CHANGELOG 和验证记录。
- 提交前执行 `git diff --check`、`git status --short --branch`。
- 不移动或覆盖已有 `v4.9.0` 标签；旧标签指向历史正式发布提交。
- 提交范围只包含源码、测试和文档；不要提交 `local.properties`、`keystore/`、`app/build/`、`dist/`、`.local-backups/`、截图或设备数据。

## 8. 设备测试注意事项

- `connectedDebugAndroidTest` / UTP 可能卸载被测应用。设备有重要数据时不要直接运行完整 connected 测试。
- 先备份数据库、DataStore、附件、背景图、字体和权限状态，再使用 `adb install -r` 覆盖安装，并用限定的 `am instrument` 执行目标测试类。
- 设备测试结束后核对临时书籍、会话、模型、偏好和文件是否清理；恢复用户数据与系统权限状态。
- JVM 测试、Lint 和 APK 构建通过不等于设备 UI、Room 迁移、通知权限、后台恢复或真实供应商请求已验证。
