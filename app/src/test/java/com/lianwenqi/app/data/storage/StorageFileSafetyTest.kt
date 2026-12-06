package com.lianwenqi.app.data.storage

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class StorageFileSafetyTest {
    private lateinit var root: java.io.File

    @Before
    fun setUp() {
        StorageFileSafety.clearForTests()
        root = Files.createTempDirectory("storage-safety").toFile()
    }

    @After
    fun tearDown() {
        StorageFileSafety.clearForTests()
        root.deleteRecursively()
    }

    @Test
    fun retainedFileAndDirectoryStayProtectedForProcessLifetime() {
        val directory = java.io.File(root, "exports").apply { mkdirs() }
        val child = java.io.File(directory, "backup.zip").apply { writeText("backup") }
        StorageFileSafety.retainForProcess(child)
        assertTrue(StorageFileSafety.isProtectedForProcess(child))
        assertNull(StorageFileSafety.whileUnprotected(child) { child.delete() })
        assertTrue(child.exists())

        StorageFileSafety.retainForProcess(directory)
        val later = java.io.File(directory, "later.zip").apply { writeText("new") }
        assertTrue(StorageFileSafety.isProtectedForProcess(later))
        assertFalse(StorageFileSafety.isProtectedForProcess(java.io.File(root, "exports-elsewhere/file")))
    }

    @Test
    fun nestedWriterProtectionUsesReferenceCounts() {
        val file = java.io.File(root, "attachment.txt")
        StorageFileSafety.withProtectedFile(file) {
            StorageFileSafety.withProtectedFile(file) {
                assertTrue(StorageFileSafety.isProtectedForProcess(file))
            }
            assertTrue(StorageFileSafety.isProtectedForProcess(file))
        }
        assertFalse(StorageFileSafety.isProtectedForProcess(file))
    }

    @Test
    fun retentionRegistrationCannotRacePastFinalDeleteCheck() {
        val file = java.io.File(root, "race.bin").apply { writeText("data") }
        val actionEntered = CountDownLatch(1)
        val allowDelete = CountDownLatch(1)
        val retained = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val deletion = pool.submit<Boolean> {
                StorageFileSafety.whileUnprotected(file) {
                    actionEntered.countDown()
                    check(allowDelete.await(3, TimeUnit.SECONDS))
                    file.delete()
                } ?: false
            }
            assertTrue(actionEntered.await(3, TimeUnit.SECONDS))
            val registration = pool.submit {
                StorageFileSafety.retainForProcess(file)
                retained.countDown()
            }
            assertFalse("retention must wait until the atomic delete gate exits", retained.await(100, TimeUnit.MILLISECONDS))
            allowDelete.countDown()
            assertTrue(deletion.get(3, TimeUnit.SECONDS))
            registration.get(3, TimeUnit.SECONDS)
            assertTrue(retained.await(3, TimeUnit.SECONDS))
            assertTrue(StorageFileSafety.isProtectedForProcess(file))
        } finally {
            allowDelete.countDown()
            pool.shutdownNow()
        }
    }

    @Test
    fun directoryRetentionIsBoundaryAwareAndExplicitForMissingPath() {
        val reserved = java.io.File(root, "reserved").apply { mkdirs() }
        StorageFileSafety.retainDirectoryForProcess(reserved)
        val child = java.io.File(reserved, "later/file")
        assertTrue(StorageFileSafety.isProtectedForProcess(child))
        val sibling = java.io.File(root, "reserved-elsewhere/file")
        assertFalse(StorageFileSafety.isProtectedForProcess(sibling))
        assertEquals(false, StorageFileSafety.whileUnprotected(child) { true } ?: false)
    }
}
