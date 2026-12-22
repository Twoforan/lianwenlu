package com.lianwenqi.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class UpdateCheckCacheTest {
    private val installedCode = 118L
    private val info = UpdateInfo(
        versionName = "5.12",
        releaseNotes = "优化更新检查\n保留已发现的版本",
        htmlUrl = "https://github.com/Twoforan/lianwenlu/releases/tag/v5.12",
        apkUrl = "https://github.com/Twoforan/lianwenlu/releases/download/v5.12/lianwenlu-5.12.apk",
        apkName = "lianwenlu-5.12.apk",
        apkSizeBytes = 27_726_346L,
        apkSha256 = "a".repeat(64)
    )

    @Test fun successfulCheckCanBeReusedAfterRefreshFails() {
        val storage = MemoryStorage()
        val fresh = UpdateCheckCache(storage).resolve(UpdateCheckResult.Newer(info), installedCode)
        assertEquals(UpdateCheckResult.Newer(info), fresh)

        // 新实例模拟杀进程后重新打开：只依赖应用私有持久化，不依赖内存里的检查结果。
        val timeout = UpdateCheckResult.Failed("检查失败：无法连接网络（连接超时）", canUseCachedFallback = true)
        val fallback = UpdateCheckCache(storage).resolve(timeout, installedCode)
        assertEquals(
            UpdateCheckResult.Newer(info, fromCache = true, refreshError = timeout.message),
            fallback
        )
        assertTrue(storage.value != null)
    }

    @Test fun upToDateClearsTheOldDownloadCandidate() {
        val storage = MemoryStorage()
        val cache = UpdateCheckCache(storage)
        cache.resolve(UpdateCheckResult.Newer(info), installedCode)

        assertEquals(UpdateCheckResult.UpToDate, cache.resolve(UpdateCheckResult.UpToDate, installedCode))
        assertNull(storage.value)
        val failure = UpdateCheckResult.Failed("连接超时", canUseCachedFallback = true)
        assertSame(failure, cache.resolve(failure, installedCode))
    }

    @Test fun transientFailureWithoutHistoryKeepsTheRealError() {
        val cache = UpdateCheckCache(MemoryStorage())
        val failure = UpdateCheckResult.Failed("检查失败：无法连接网络", canUseCachedFallback = true)
        assertSame(failure, cache.resolve(failure, installedCode))
    }

    @Test fun definitiveServerFailureDoesNotPretendTheReleaseIsStillKnown() {
        val storage = MemoryStorage()
        val cache = UpdateCheckCache(storage)
        cache.resolve(UpdateCheckResult.Newer(info), installedCode)

        val failure = UpdateCheckResult.Failed("仓库暂无发布版本", canUseCachedFallback = false)
        assertSame(failure, cache.resolve(failure, installedCode))
        assertTrue(storage.value != null)
    }

    @Test fun installingOrChangingVersionInvalidatesTheCandidate() {
        val storage = MemoryStorage()
        val cache = UpdateCheckCache(storage)
        cache.resolve(UpdateCheckResult.Newer(info), installedCode)

        val failure = UpdateCheckResult.Failed("连接超时", canUseCachedFallback = true)
        assertSame(failure, cache.resolve(failure, installedCode + 1))
        assertNull(storage.value)
    }

    @Test fun newerReleaseReplacesTheCandidateAndRoundTripsAllDownloadFields() {
        val storage = MemoryStorage()
        val cache = UpdateCheckCache(storage)
        cache.resolve(UpdateCheckResult.Newer(info), installedCode)
        val newer = info.copy(
            versionName = "5.13",
            releaseNotes = "第三行\n含特殊字符：\" \\ <tag>",
            apkUrl = "https://github.com/Twoforan/lianwenlu/releases/download/v5.13/lianwenlu-5.13.apk",
            apkName = "lianwenlu-5.13.apk",
            apkSizeBytes = 28_000_001L,
            apkSha256 = "B".repeat(64)
        )
        cache.resolve(UpdateCheckResult.Newer(newer), installedCode)

        val fallback = UpdateCheckCache(storage).resolve(
            UpdateCheckResult.Failed("服务器返回 503", canUseCachedFallback = true),
            installedCode
        )
        assertEquals(UpdateCheckResult.Newer(newer, fromCache = true, refreshError = "服务器返回 503"), fallback)
    }

    @Test fun onlyCompleteHttpsDownloadInfoCanReplaceAWorkingCandidate() {
        val invalid = listOf(
            info.copy(apkUrl = null),
            info.copy(apkUrl = "http://github.com/app.apk"),
            info.copy(apkUrl = "not a url"),
            info.copy(versionName = " "),
            info.copy(apkSizeBytes = -1L),
            info.copy(apkSha256 = "not-a-sha256")
        )
        invalid.forEach { replacement ->
            val storage = MemoryStorage()
            val cache = UpdateCheckCache(storage)
            cache.resolve(UpdateCheckResult.Newer(info), installedCode)
            assertEquals(UpdateCheckResult.Newer(replacement), cache.resolve(UpdateCheckResult.Newer(replacement), installedCode))
            assertNull("不可下载的结果不应保留旧候选：$replacement", storage.value)
        }
    }

    @Test fun corruptCacheIsDiscardedWithoutHidingTheCurrentFailure() {
        val storage = MemoryStorage("{not-json")
        val cache = UpdateCheckCache(storage)
        val failure = UpdateCheckResult.Failed("连接超时", canUseCachedFallback = true)
        assertSame(failure, cache.resolve(failure, installedCode))
        assertNull(storage.value)
    }

    @Test fun storageFailureNeverBreaksChecking() {
        val storage = object : UpdateCheckStorage {
            override fun read(): String = throw IOException("disk unavailable")
            override fun write(value: String?) = throw IOException("disk unavailable")
        }
        val cache = UpdateCheckCache(storage)
        assertEquals(UpdateCheckResult.Newer(info), cache.resolve(UpdateCheckResult.Newer(info), installedCode))
        assertEquals(UpdateCheckResult.UpToDate, cache.resolve(UpdateCheckResult.UpToDate, installedCode))
        val failure = UpdateCheckResult.Failed("连接超时", canUseCachedFallback = true)
        assertSame(failure, cache.resolve(failure, installedCode))
    }

    private class MemoryStorage(var value: String? = null) : UpdateCheckStorage {
        override fun read(): String? = value

        override fun write(value: String?) {
            this.value = value
        }
    }
}
