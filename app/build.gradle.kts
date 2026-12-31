import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// release 签名凭据放在不入库的 local.properties 中；
// 开源仓库不含签名文件，其他人克隆后可直接构建 debug 版。
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val keystoreFile = localProps.getProperty("keystore.file")?.let { rootProject.file(it) }
val hasReleaseSigning = keystoreFile?.exists() == true

android {
    sourceSets["main"].java.srcDir("../shared-ui/src/main/kotlin")
    namespace = "com.lianwenqi.app"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    // 词库已按块压缩，保留 APK 内随机读取能力。
    androidResources { noCompress += "lwd" }

    // 本地向量化（llama.cpp）需要的 NDK；仅编 arm64-v8a，模型推理在 64 位才够内存
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.lianwenqi.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 126
        versionName = "5.1.7"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        vectorDrawables { useSupportLibrary = true }

        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_shared"
                // NDK 27 需显式启用，确保本地推理库的 ELF 段兼容 16 KiB 内存页。
                arguments += "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = keystoreFile
                storePassword = localProps.getProperty("keystore.storePassword")
                keyAlias = localProps.getProperty("keystore.keyAlias")
                keyPassword = localProps.getProperty("keystore.keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            // 本地向量化（llama.cpp）只发 arm64-v8a；debug 额外编 x86_64，
            // 方便在没有 arm64 设备时用 x86_64 模拟器安装运行。
            ndk { abiFilters += "x86_64" }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        // JVM 单元测试里 Android 的 Log 等桩方法返回默认值，便于直接测试 AiClient 的请求组装
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":sync-core"))
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    // F7：持久化任务调度、进程死亡恢复、设备重启恢复与前台服务承载
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.4")

    // Room
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // DataStore
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Serialization
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Network
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // HTML 正文提取（链接附件）
    implementation("org.jsoup:jsoup:1.18.3")

    // Image loading (book cover)
    implementation("io.coil-kt:coil-compose:2.7.0")

    debugImplementation("androidx.compose.ui:ui-tooling")

    // JVM 单元测试（手写 fake，不用 Mockito/MockK）
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.0")

    // 仪器测试：Room 数据层与数据库迁移验证（需连接设备 / 模拟器）
    androidTestImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.0")
    // F7：Worker 唯一调度 / 重复入队测试
    androidTestImplementation("androidx.work:work-testing:2.9.1")
    // F5 UI 测试：无 Activity 的 Compose 测试规则
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.10.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
