package com.lianwenqi.app.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 检查更新的结果 */
sealed class UpdateCheckResult {
    /** 有新版本可用 */
    data class Newer(
        val info: UpdateInfo,
        /** 本次刷新失败，展示的是上次成功检查并保存的版本。 */
        val fromCache: Boolean = false,
        /** 最近一次刷新失败的原因；下载仍使用缓存中的版本信息。 */
        val refreshError: String? = null
    ) : UpdateCheckResult()

    /** 已是最新版本 */
    data object UpToDate : UpdateCheckResult()

    /**
     * 检查失败（网络 / 服务器 / 解析等）。
     * [canUseCachedFallback] 仅用于暂时性失败：此时可以展示上次成功检查到的可下载版本。
     */
    data class Failed(
        val message: String,
        val canUseCachedFallback: Boolean = false
    ) : UpdateCheckResult()
}

/** 新版本信息 */
@Serializable
data class UpdateInfo(
    /** 最新版本号（已去掉 v 前缀，如 3.1） */
    val versionName: String,
    /** 发布说明（Markdown 原文，按纯文本展示） */
    val releaseNotes: String,
    /** Release 页面地址（浏览器打开） */
    val htmlUrl: String,
    /** 安装包下载地址；发布里没有 apk 附件时为 null */
    val apkUrl: String?,
    /** 安装包文件名 */
    val apkName: String,
    /** GitHub 附件大小；未知为 0。 */
    val apkSizeBytes: Long = 0L,
    /** GitHub 提供的 SHA-256；没有摘要时仍校验长度、ZIP 和包签名。 */
    val apkSha256: String? = null
)

@Serializable
private data class GhRelease(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GhAsset> = emptyList()
)

@Serializable
private data class GhAsset(
    val name: String = "",
    @SerialName("browser_download_url") val url: String = "",
    val size: Long = 0L,
    val digest: String? = null
)

/**
 * 检查更新：请求本仓库 GitHub Releases 的最新发布，与当前安装版本对比。
 * 有新版本时可把 APK 附件下载到应用私有更新目录，再交给系统安装器安装。
 */
class UpdateChecker(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    /** 当前已安装的版本名（如 3.1） */
    fun currentVersionName(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty().ifBlank { "0" }

    /** 当前已安装的 versionCode（版本名命名不一致时用它比较更可靠） */
    internal fun currentVersionCode(): Long = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION") info.versionCode.toLong()
        }
    }.getOrDefault(0L)

    /** 请求最新发布并与当前版本对比 */
    suspend fun check(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/$REPO/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "LianWenLu-Android")
            .build()
        try {
            client.newCall(request).execute().use { response ->
                when {
                    response.code == 404 -> UpdateCheckResult.Failed("仓库暂无发布版本")
                    !response.isSuccessful -> {
                        val code = response.code
                        UpdateCheckResult.Failed(
                            message = "检查失败：服务器返回 $code",
                            // 限流、超时和服务端临时故障都应保留上次成功检查的结果。
                            canUseCachedFallback = code == 403 || code == 408 ||
                                code == 429 || code in 500..599
                        )
                    }
                    else -> {
                        val raw = response.body?.string().orEmpty()
                        val release = json.decodeFromString<GhRelease>(raw)
                        val latest = release.tagName.removePrefix("v").removePrefix("V")
                        if (latest.isBlank()) {
                            UpdateCheckResult.Failed("检查失败：发布信息不完整")
                        } else {
                            // 版本号命名历史不一致（3.0 → 3.01 → 3.02 → 3.1），
                            // 优先用发布说明里的 versionCode 比较；拿不到时退回 versionName 分段比较。
                            val remoteCode =
                                Regex("versionCode\\s*(\\d+)").find(release.body)
                                    ?.groupValues?.get(1)?.toLongOrNull()
                            val currentCode = currentVersionCode()
                            val newer = if (remoteCode != null && currentCode > 0) {
                                remoteCode > currentCode
                            } else {
                                isNewer(latest, currentVersionName())
                            }
                            if (!newer) {
                                UpdateCheckResult.UpToDate
                            } else {
                                val apk = release.assets.firstOrNull { it.name.endsWith(".apk", true) }
                                UpdateCheckResult.Newer(
                                    UpdateInfo(
                                        versionName = latest,
                                        releaseNotes = release.body.trim(),
                                        htmlUrl = release.htmlUrl,
                                        apkUrl = apk?.url,
                                        apkName = apk?.name ?: "lianwenlu-$latest.apk",
                                        apkSizeBytes = apk?.size?.coerceAtLeast(0L) ?: 0L,
                                        apkSha256 = apk?.digest
                                            ?.takeIf { it.startsWith("sha256:", ignoreCase = true) }
                                            ?.substringAfter(':')
                                    )
                                )
                            }
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            UpdateCheckResult.Failed(
                message = "检查失败：无法连接网络（${e.message ?: "未知错误"}）",
                canUseCachedFallback = true
            )
        } catch (e: Throwable) {
            UpdateCheckResult.Failed("检查失败：${e.message ?: "未知错误"}")
        }
    }

    /**
     * 下载至私有持久目录。取消会立即取消 OkHttp Call；临时文件、损坏文件不会成为可安装 APK。
     * [onProgress] 在下载线程回调（已下载字节, 总字节；未知为 0）。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun downloadApk(
        info: UpdateInfo,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): File {
        val url = info.apkUrl?.toHttpUrlOrNull()
            ?.takeIf { it.isHttps } ?: throw IOException("安装包下载地址无效，必须使用 HTTPS")
        val request = Request.Builder().url(url).header("User-Agent", "LianWenLu-Android").build()
        val call = client.newCall(request)
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    var downloadedApk: File? = null
                    try {
                        val apk = response.use {
                            if (!response.isSuccessful) {
                                throw IOException("下载失败：服务器返回 ${response.code}")
                            }
                            if (!response.request.url.isHttps) throw IOException("不允许不安全的下载重定向")
                            val body = response.body ?: throw IOException("下载失败：响应为空")
                            body.byteStream().use { input ->
                                UpdateDownloadFiles.writeVerified(
                                    directory = File(context.filesDir, UPDATE_DIRECTORY),
                                    fileName = UpdateDownloadFiles.apkFileName(info),
                                    input = input,
                                    responseLength = body.contentLength(),
                                    expectedLength = info.apkSizeBytes,
                                    expectedSha256 = info.apkSha256,
                                    checkActive = {
                                        if (!continuation.isActive) throw CancellationException("更新下载已取消")
                                    },
                                    onProgress = onProgress,
                                    verifyPackage = ::verifyInstallableApk
                                ).also { downloadedApk = it }
                            }
                        }
                        // Covers cancellation after atomic publication but before the caller receives it.
                        continuation.resume(apk) { apk.delete() }
                    } catch (e: Throwable) {
                        downloadedApk?.delete()
                        continuation.resumeWithException(e)
                    }
                }
            })
        }
    }

    @Suppress("DEPRECATION")
    internal fun archiveVersionCode(apk: File): Long {
        val info = context.packageManager.getPackageArchiveInfo(apk.absolutePath, 0)
            ?: throw IOException("安装包无法解析，请重新下载")
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
    }

    @Suppress("DEPRECATION")
    internal fun verifyInstallableApk(apk: File) {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else PackageManager.GET_SIGNATURES
        val manager = context.packageManager
        val archive = manager.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: throw IOException("安装包无法解析，请重新下载")
        if (archive.packageName != context.packageName) throw IOException("安装包与当前应用不匹配")
        val installed = manager.getPackageInfo(context.packageName, flags)
        fun certificates(info: android.content.pm.PackageInfo): Set<String> {
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.signingInfo?.let {
                    if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory
                }
            } else info.signatures
            return signatures.orEmpty().map { signature ->
                MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
                    .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            }.toSet()
        }
        val currentSigners = certificates(installed)
        val incomingSigners = certificates(archive)
        val multipleSigners = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            (installed.signingInfo?.hasMultipleSigners() == true || archive.signingInfo?.hasMultipleSigners() == true)
        if (currentSigners.isEmpty() || incomingSigners.isEmpty() ||
            (if (multipleSigners) currentSigners != incomingSigners else currentSigners.intersect(incomingSigners).isEmpty())
        ) throw IOException("安装包签名与当前应用不一致，不能覆盖安装")
    }

    /** 把下载好的安装包交给系统安装器（走 FileProvider，需 REQUEST_INSTALL_PACKAGES 权限） */
    fun installIntent(apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /** 安装未知应用授权页（系统未授权时引导用户开启） */
    fun unknownSourceSettingsIntent(): Intent =
        Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = android.net.Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /** 版本号比较：按「.」分段逐段比大小（支持 3.1 与 3.02 这类写法） */
    private fun isNewer(latest: String, current: String): Boolean {
        val a = latest.split('.').map { it.toIntOrNull() ?: 0 }
        val b = current.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    companion object {
        internal const val UPDATE_DIRECTORY = "updates"
        /** 本仓库坐标：GitHub Releases 即更新源 */
        private const val REPO = "Twoforan/lianwenlu"
    }
}
