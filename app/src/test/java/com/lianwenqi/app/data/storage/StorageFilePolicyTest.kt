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
    fun cleanupAllowlistRequiresItsSpecificAgeAndNeverIncludesUserBackupsOrApks() {
        val now = 100L * 24 * 60 * 60 * 1000
        fun eligible(scope: StorageFilePolicy.Scope, path: String, age: Long) =
            StorageFilePolicy.isTemporaryCandidate(scope, path, now - age, now)

        assertFalse(eligible(StorageFilePolicy.Scope.CACHE, "exports/backup.zip", StorageFilePolicy.EXPORT_MIN_AGE_MILLIS - 1))
        assertTrue(eligible(StorageFilePolicy.Scope.CACHE, "exports/backup.zip", StorageFilePolicy.EXPORT_MIN_AGE_MILLIS))
        assertTrue(eligible(StorageFilePolicy.Scope.CACHE, "style_samples/sample.tmp", StorageFilePolicy.TEMP_MIN_AGE_MILLIS))
        assertFalse(eligible(StorageFilePolicy.Scope.CACHE, "style_distillation/task.txt", StorageFilePolicy.TEMP_MIN_AGE_MILLIS * 10))
        assertFalse(eligible(StorageFilePolicy.Scope.CACHE, "saved-backup.zip", StorageFilePolicy.TEMP_MIN_AGE_MILLIS * 10))
        assertFalse(eligible(StorageFilePolicy.Scope.UPDATES, "ready-update.apk", StorageFilePolicy.UPDATE_PART_MIN_AGE_MILLIS * 10))
        assertFalse(eligible(StorageFilePolicy.Scope.UPDATES, "download.part", StorageFilePolicy.UPDATE_PART_MIN_AGE_MILLIS - 1))
        assertTrue(eligible(StorageFilePolicy.Scope.UPDATES, "download.part", StorageFilePolicy.UPDATE_PART_MIN_AGE_MILLIS))
        assertFalse(StorageFilePolicy.isTemporaryCandidate(
            StorageFilePolicy.Scope.CACHE, "cache/file.tmp", now + 1, now
        ))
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
