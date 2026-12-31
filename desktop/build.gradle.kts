import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

plugins {
    application
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    jvmToolchain(17)
    sourceSets["main"].kotlin.srcDir("../shared-ui/src/main/kotlin")
}
// Share the pure Kotlin protocols. Android persistence, UI and network code stay out of the JVM app.
tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>("compileKotlin") {
    source(fileTree("../app/src/main/java/com/lianwenqi/app") {
        include("data/OutlineFields.kt", "agent/context/ContextEstimator.kt",
            "agent/revision/RevisionPlanner.kt", "agent/revision/RevisionProtocol.kt", "agent/revision/RevisionEdits.kt")
    })
    source(fileTree("../app/src/main/java/com/lianwenqi/app/data/style") {
        include("StyleAnalysis.kt", "StyleAnalysisCodec.kt", "StyleAnalysisEditor.kt",
            "StyleAnalysisPrompt.kt", "StyleConstraintRenderer.kt", "StyleSample.kt", "StyleSampleSampler.kt")
    })
}
application {
    mainClass.set("com.lianwenqi.desktop.MainKt")
    applicationName = "Lianwenlu"
    applicationDefaultJvmArgs = listOf("-Dfile.encoding=UTF-8")
}

dependencies {
    implementation(project(":sync-core"))
    implementation("net.java.dev.jna:jna-platform:5.6.0")
    implementation("com.formdev:flatlaf:3.5.4")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    testImplementation("junit:junit:4.13.2")
}

tasks.processResources {
    from(rootProject.file("docs/DESKTOP_LAN.md")) { rename { "desktop-guide.md" } }
    from(rootProject.file("app/src/main/res/drawable-nodpi/author_wechat.png"))
}

val desktopVersion = file("src/main/resources/desktop-version.txt").readText().trim()
val portableImage = layout.buildDirectory.dir("windows-image")
val runtimeLibs = layout.buildDirectory.dir("install/Lianwenlu/lib")

// A user-selected library can have any name. Never delete or distribute it with a test image.
fun checkImageForLibrary(appDir: File) {
    check(Files.notExists(appDir.resolve("LianwenluData").toPath(), NOFOLLOW_LINKS) &&
        Files.walk(appDir.toPath()).use { files -> files.noneMatch { it.fileName.toString().equals("desktop.id", true) } }) {
        "构建目录中有书库，请先备份并将书库移出构建目录。"
    }
}

val windowsImage by tasks.registering(Exec::class) {
    dependsOn(tasks.installDist)
    inputs.dir(runtimeLibs)
    inputs.file("launcher.ico")
    inputs.property("appVersion", desktopVersion)
    outputs.dir(portableImage)
    val tool = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) }
    val outputDir = portableImage.get().asFile
    val icon = file("launcher.ico")
    doFirst {
        val jpackage = tool.get().metadata.installationPath.file("bin/jpackage.exe").asFile
        check(jpackage.isFile) { "请在 Windows 上使用带 jpackage 的 JDK 17" }
        val appDir = outputDir.resolve("Lianwenlu")
        if (appDir.exists()) {
            check(appDir.canonicalFile == outputDir.canonicalFile.resolve("Lianwenlu") &&
                appDir.resolve("Lianwenlu.exe").isFile) { "请检查 windows-image 中的旧构建目录" }
            checkImageForLibrary(appDir)
            val launcher = appDir.resolve("Lianwenlu.exe")
            check(launcher.canonicalFile == appDir.canonicalFile.resolve("Lianwenlu.exe") &&
                launcher.setWritable(true)) { "无法更新上次生成的 Windows 启动器" }
            check(appDir.deleteRecursively()) { "请关闭旧构建目录中的炼文炉程序" }
        }
        commandLine(jpackage, "--type", "app-image", "--name", "Lianwenlu", "--app-version", desktopVersion,
            "--input", runtimeLibs.get().asFile, "--dest", outputDir, "--icon", icon,
            "--main-jar", "desktop.jar", "--main-class", "com.lianwenqi.desktop.MainKt",
            "--java-options", "-Dfile.encoding=UTF-8", "--add-modules",
            "java.desktop,java.net.http,java.logging,java.management,jdk.crypto.ec,jdk.crypto.mscapi,jdk.unsupported,jdk.localedata,jdk.charsets")
    }
}

tasks.register<Zip>("windowsZip") {
    group = "distribution"
    description = "Build a standalone Windows application with a bundled Java 17 runtime."
    dependsOn(windowsImage)
    doFirst { checkImageForLibrary(portableImage.get().dir("Lianwenlu").asFile) }
    archiveFileName.set("Lianwenlu-$desktopVersion-Windows.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    from(portableImage) {
        include("Lianwenlu/Lianwenlu.exe", "Lianwenlu/app/**", "Lianwenlu/runtime/**")
    }
    into("Lianwenlu") {
        from(rootProject.file("LICENSE"))
        from(rootProject.file("docs/DESKTOP_LAN.md")) { rename { "使用说明.txt" } }
    }
}

tasks.register<Exec>("windowsExe") {
    group = "distribution"
    dependsOn(windowsImage)
    val resources = file("src/windows")
    inputs.file(resources.resolve("Lianwenlu-post-image.wsf"))
    val tool = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) }
    doFirst {
        val appDir = portableImage.get().dir("Lianwenlu").asFile
        checkImageForLibrary(appDir)
        commandLine(tool.get().metadata.installationPath.file("bin/jpackage.exe").asFile,
            "-J-Duser.language=zh", "-J-Duser.country=CN", "--resource-dir", resources,
            "--type", "exe", "--name", "Lianwenlu", "--app-version", desktopVersion,
            "--app-image", appDir,
            "--dest", layout.buildDirectory.dir("distributions").get().asFile,
            "--win-per-user-install", "--win-dir-chooser", "--win-shortcut", "--win-menu",
            "--win-upgrade-uuid", "a02e100c-16ac-4dde-af31-038e9ee34391")
    }
}
