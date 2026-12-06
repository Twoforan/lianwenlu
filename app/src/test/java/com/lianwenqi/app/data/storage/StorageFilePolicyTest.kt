package com.lianwenqi.app.data.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class StorageFilePolicyTest {
    @Test
    fun categoriesClassifyPrivateRootsAndKeepNoBackupSeparate() {
        assertEquals(
            StorageCategory.ATTACHMENTS_AND_PERSONAL_RESOURCES,
            StorageFilePolicy.category("attachments/item.jpg", StorageFilePolicy.Scope.APP_FILES)
        )
        assertEquals(
            StorageCategory.LOCAL_MODELS_AND_RETRIEVAL_INDEXES,
            StorageFilePolicy.category("models/embed.gguf", StorageFilePolicy.Scope.EXTERNAL_FILES)
        )
        assertEquals(
            StorageCategory.TEMPORARY_FILES,
            StorageFilePolicy.category("exports/archive.zip", StorageFilePolicy.Scope.CACHE)
        )
        assertEquals(
            StorageCategory.OTHER,
            StorageFilePolicy.category("style_distillation/source.txt", StorageFilePolicy.Scope.NO_BACKUP)
        )
        assertEquals(
            StorageCategory.OTHER,
            StorageFilePolicy.category("preferences.xml", StorageFilePolicy.Scope.APP_FILES)
        )
    }

    @Test
    fun temporaryFilesExportsAndUpdatePartsHaveNoRetentionPeriod() {
        listOf(
            "exports/book.txt", "exports/shared-page.pdf", "exports/backup.zip",
            "style_samples/sample.txt", "work/file.tmp", "work/file.part"
        ).forEach { path ->
            assertTrue(path, StorageFilePolicy.isTemporaryCandidate(StorageFilePolicy.Scope.CACHE, path))
        }
        assertTrue(StorageFilePolicy.isTemporaryCandidate(StorageFilePolicy.Scope.UPDATES, "download.part"))
    }

    @Test
    fun cleanupAllowlistStillExcludesUserBackupsTasksAndCompletedUpdates() {
        assertFalse(StorageFilePolicy.isTemporaryCandidate(StorageFilePolicy.Scope.CACHE, "style_distillation/task.txt"))
        assertFalse(StorageFilePolicy.isTemporaryCandidate(StorageFilePolicy.Scope.CACHE, "saved-backup.zip"))
        assertFalse(StorageFilePolicy.isTemporaryCandidate(StorageFilePolicy.Scope.UPDATES, "ready-update.apk"))
        assertFalse(StorageFilePolicy.isTemporaryCandidate(StorageFilePolicy.Scope.UPDATES, "state.json"))
        assertFalse(StorageFilePolicy.isTemporaryCandidate(StorageFilePolicy.Scope.APP_FILES, "attachments/file.tmp"))
        assertFalse(StorageFilePolicy.isTemporaryCandidate(StorageFilePolicy.Scope.NO_BACKUP, "task.part"))
        assertFalse(StorageFilePolicy.isTemporaryCandidate(StorageFilePolicy.Scope.EXTERNAL_FILES, "models/file.part"))
        assertFalse(StorageFilePolicy.isTemporaryCandidate(StorageFilePolicy.Scope.CACHE, ""))
    }

    @Test
    fun updateDirectoryIsTemporaryButSimilarAndUserDirectoriesAreNot() {
        listOf("updates/old.apk", "updates/next.apk", "updates/download.part").forEach {
            assertEquals(StorageCategory.TEMPORARY_FILES,
                StorageFilePolicy.category(it, StorageFilePolicy.Scope.APP_FILES))
        }
        assertEquals(StorageCategory.OTHER,
            StorageFilePolicy.category("updates-archive/old.apk", StorageFilePolicy.Scope.APP_FILES))
        assertEquals(StorageCategory.OTHER,
            StorageFilePolicy.category("updates/old.apk", StorageFilePolicy.Scope.NO_BACKUP))
    }

    @Test
    fun completeApksRequireManagedDownloadPathsAndCannotUseTheOrdinaryExportAllowlist() {
        assertTrue(StorageFilePolicy.isUpdateApkCandidate(StorageFilePolicy.Scope.UPDATES, "old.apk"))
        assertTrue(StorageFilePolicy.isUpdateApkCandidate(StorageFilePolicy.Scope.CACHE, "exports/legacy.APK"))
        assertFalse(StorageFilePolicy.isTemporaryCandidate(StorageFilePolicy.Scope.CACHE, "exports/next.apk"))
        listOf("old.apk", "other/old.apk", "exports/nested/old.apk").forEach {
            assertFalse(StorageFilePolicy.isUpdateApkCandidate(StorageFilePolicy.Scope.CACHE, it))
        }
        assertFalse(StorageFilePolicy.isUpdateApkCandidate(StorageFilePolicy.Scope.APP_FILES, "updates/old.apk"))
        assertFalse(StorageFilePolicy.isUpdateApkCandidate(StorageFilePolicy.Scope.UPDATES, "other/old.apk"))
    }

    @Test
    fun installedVersionAndOlderAreExpendableButNewerVersionsAreRetained() {
        assertTrue(StorageFilePolicy.isInstalledUpdateApk("app", 110L, "app", 109L))
        assertTrue(StorageFilePolicy.isInstalledUpdateApk("app", 110L, "app", 110L))
        assertFalse(StorageFilePolicy.isInstalledUpdateApk("app", 110L, "app", 111L))
        val largeCode = Int.MAX_VALUE.toLong() + 5L
        assertTrue(StorageFilePolicy.isInstalledUpdateApk("app", largeCode, "app", largeCode - 1L))
        assertFalse(StorageFilePolicy.isInstalledUpdateApk("app", largeCode, "app", largeCode + 1L))
    }

    @Test
    fun unknownInstalledVersionUnreadableOrOtherApplicationsAreRetained() {
        assertFalse(StorageFilePolicy.isInstalledUpdateApk("app", 0L, "app", 1L))
        assertFalse(StorageFilePolicy.isInstalledUpdateApk("app", 110L, null, null))
        assertFalse(StorageFilePolicy.isInstalledUpdateApk("app", 110L, "other", 109L))
        assertFalse(StorageFilePolicy.isInstalledUpdateApk("app", 110L, "app", 0L))
        assertFalse(StorageFilePolicy.isInstalledUpdateApk("app", 110L, "app", -1L))
        assertFalse(StorageFilePolicy.isInstalledUpdateApk("", 110L, "", 109L))
    }

    @Test
    fun containmentUsesCanonicalPathBoundariesNotStringPrefixes() {
        val root = Files.createTempDirectory("storage-root").toFile()
        try {
            val inside = java.io.File(root, "child/item")
            assertTrue(StorageFilePolicy.isContained(root.canonicalPath, inside.canonicalPath))
            assertFalse(StorageFilePolicy.isContained(root.canonicalPath, java.io.File(root.parentFile, root.name + "-other").canonicalPath))
            assertTrue(StorageFilePolicy.isContained(root.canonicalPath, root.canonicalPath))
        } finally {
            root.deleteRecursively()
        }
    }
}
