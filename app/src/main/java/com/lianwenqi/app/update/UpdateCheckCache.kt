package com.lianwenqi.app.update

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** 只保存一次成功检查得到的、可下载的新版本信息，供网络失败时继续展示和下载。 */
@Serializable
internal data class CachedUpdate(
    val installedVersionCode: Long,
    val info: UpdateInfo
)

/** 更新检查结果与本地缓存之间的唯一协调点。 */
internal class UpdateCheckCache(private val storage: UpdateCheckStorage) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * 成功检查会覆盖或清除缓存；暂时性失败只读取缓存，不会把旧结果写成新结果。
     * 缓存损坏、版本已安装或并非可下载版本时均回退为原始失败。
     */
    fun resolve(result: UpdateCheckResult, installedVersionCode: Long): UpdateCheckResult =
        when (result) {
            is UpdateCheckResult.Failed -> {
                if (result.canUseCachedFallback) fallback(result, installedVersionCode) ?: result else result
            }
            is UpdateCheckResult.Newer -> {
                if (installedVersionCode > 0L && isDownloadable(result.info)) {
                    runCatching {
                        storage.write(json.encodeToString(CachedUpdate(installedVersionCode, result.info)))
                    }
                } else {
                    clearQuietly()
                }
                result
            }
            UpdateCheckResult.UpToDate -> {
                // 已是最新版本时，旧的“发现新版本”不能再作为稍后的下载入口。
                clearQuietly()
                result
            }
        }

    private fun fallback(
        failure: UpdateCheckResult.Failed,
        installedVersionCode: Long
    ): UpdateCheckResult.Newer? {
        val raw = runCatching { storage.read() }.getOrNull() ?: return null
        val cached = runCatching { json.decodeFromString<CachedUpdate>(raw) }.getOrNull()
        if (cached == null) {
            clearQuietly()
            return null
        }
        if (installedVersionCode <= 0L || cached.installedVersionCode != installedVersionCode ||
            !isDownloadable(cached.info)
        ) {
            clearQuietly()
            return null
        }
        return UpdateCheckResult.Newer(
            info = cached.info,
            fromCache = true,
            refreshError = failure.message
        )
    }

    private fun clearQuietly() {
        runCatching { storage.write(null) }
    }

    private fun isDownloadable(info: UpdateInfo): Boolean {
        val url = info.apkUrl?.toHttpUrlOrNull() ?: return false
        return url.isHttps && url.toString().length <= MAX_URL_LENGTH &&
            info.versionName.isNotBlank() && info.versionName.length <= MAX_VERSION_LENGTH &&
            info.apkSizeBytes >= 0L &&
            (info.apkSha256 == null || info.apkSha256.matches(SHA256))
    }

    private companion object {
        const val MAX_URL_LENGTH = 4096
        const val MAX_VERSION_LENGTH = 128
        val SHA256 = Regex("(?i)[0-9a-f]{64}")
    }
}

internal interface UpdateCheckStorage {
    fun read(): String?
    fun write(value: String?)
}

private class SharedPreferencesUpdateCheckStorage(context: Context) : UpdateCheckStorage {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override fun read(): String? = preferences.getString(KEY_LAST_DOWNLOADABLE, null)

    override fun write(value: String?) {
        val editor = preferences.edit()
        if (value == null) editor.remove(KEY_LAST_DOWNLOADABLE) else editor.putString(KEY_LAST_DOWNLOADABLE, value)
        editor.apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "app_update_check"
        const val KEY_LAST_DOWNLOADABLE = "last_downloadable_update"
    }
}

internal fun updateCheckCache(context: Context): UpdateCheckCache =
    UpdateCheckCache(SharedPreferencesUpdateCheckStorage(context))
