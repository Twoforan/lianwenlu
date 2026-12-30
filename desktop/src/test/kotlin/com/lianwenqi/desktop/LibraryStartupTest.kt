package com.lianwenqi.desktop

import java.nio.file.AccessDeniedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryStartupTest {
    @get:Rule val temp = TemporaryFolder()
    private val executable get() = temp.root.toPath().resolve("解压 目录/Lianwenlu.exe")
    private val portable get() = executable.resolveSibling("LianwenluData")
    private val external get() = temp.root.toPath().resolve("其他目录/.lianwenlu")
    private val settings get() = temp.root.toPath().resolve("本机设置")
    private fun startup() = LibraryStartup(executable.toString(), external.toString(), settings)

    @Test fun firstLaunchWaitsForChoiceAndIgnoresDevelopmentOverride() {
        val start = startup()
        assertNull(start.open())
        assertFalse(Files.exists(portable))
        assertFalse(Files.exists(settings))
        start.openSelected(start.defaultRoot).use {
            assertTrue(start.packaged)
            assertEquals(portable, it.root)
            assertTrue(Files.isDirectory(portable.resolve("books")))
            assertTrue(Files.isDirectory(portable.resolve("backups")))
        }
        assertFalse(Files.exists(external.parent))
    }

    @Test fun upgradeReusesExistingPortableBooksBackupsAndIdentity() {
        val book = newBook("旧版书库", "第一稿")
        val changed = book.copy(intro = "新简介")
        val id = Library.open(portable).use { it.save(book); it.save(changed); it.desktopId }
        Library.open(external).use { it.save(newBook("其他书库")) }
        requireNotNull(startup().open()).use {
            assertEquals(id, it.desktopId)
            assertEquals(changed, it.shelf().single())
            assertTrue(Files.exists(it.root.resolve("backups/${book.id}.previous.json")))
        }
        Library.open(external).use { assertEquals("其他书库", it.shelf().single().title) }
        Files.move(portable, portable.resolveSibling("移动后的书库"))
        assertThrows(IllegalStateException::class.java) { startup().open() }
        assertFalse(Files.exists(portable))
    }

    @Test fun switchingWorkingDirectoryOrMovingThePackagePreservesTheBook() {
        val book = newBook("临时书稿", "在便携版写作")
        val id = startup().openSelected(portable).use { it.save(book); it.desktopId }
        val moved = temp.root.toPath().resolve("搬家 & 新文件夹")
        assertEquals(temp.root.toPath().toRealPath(), executable.parent.toRealPath().parent)
        assertEquals(temp.root.toPath().toRealPath(), moved.toAbsolutePath().parent.toRealPath())
        Files.move(executable.parent, moved)
        requireNotNull(LibraryStartup(moved.resolve("Lianwenlu.exe").toString(), null, settings).open()).use {
            assertEquals(id, it.desktopId)
            assertEquals(book, it.shelf().single())
            assertEquals(moved.resolve("LianwenluData"), it.root)
        }
        assertFalse(Files.exists(external))
    }

    @Test fun lockedLibraryNeverFallsBack() {
        startup().openSelected(portable).use {
            assertThrows(IllegalStateException::class.java) { startup().open() }
        }
        assertFalse(Files.exists(external))
    }

    @Test fun unusableBackupFolderDoesNotChangeTheSelectionOrLeaveProbeFiles() {
        val start = startup()
        start.openSelected(portable).close()
        Library.open(external).close()
        val backups = external.resolve("backups")
        Files.delete(backups)
        Files.writeString(backups, "保留")
        assertThrows(java.io.IOException::class.java) { start.openSelected(external) }
        assertEquals("保留", Files.readString(backups))
        Files.walk(external).use { paths -> assertFalse(paths.anyMatch { it.fileName.toString().endsWith(".tmp") }) }
        requireNotNull(startup().open()).use { assertEquals(portable, it.root) }
    }

    @Test fun damagedIdentityStaysInPlace() {
        Files.createDirectories(portable)
        Files.writeString(portable.resolve("desktop.id"), "broken")
        assertThrows(IllegalArgumentException::class.java) { startup().open() }
        assertEquals("broken", Files.readString(portable.resolve("desktop.id")))
        assertFalse(Files.exists(external))
    }

    @Test fun unusableDestinationDoesNotRedirectToOtherDrives() {
        Files.createDirectories(portable.parent)
        Files.writeString(portable, "keep")
        val start = startup()
        val error = assertThrows(FileAlreadyExistsException::class.java) { start.open() }
        assertTrue(start.failureMessage(error).contains("同名文件"))
        assertEquals("keep", Files.readString(portable))
        val message = start.failureMessage(AccessDeniedException(portable.toString()))
        assertTrue(message.contains(portable.toString()))
        assertFalse(message.contains("LIANWENLU_HOME"))
        assertFalse(Files.exists(external))
    }

    @Test fun malformedLauncherDoesNotDefaultToWorkingDirectory() {
        assertThrows(IllegalStateException::class.java) { LibraryStartup("Lianwenlu.exe", null).open() }
        assertThrows(InvalidPathException::class.java) { LibraryStartup("bad\u0000path", null).open() }
    }

    @Test fun developmentRunCanStillSelectAnIsolatedLibrary() {
        val start = LibraryStartup(null, external.toString())
        requireNotNull(start.open()).use { assertEquals(external, it.root) }
        assertFalse(start.packaged)
        assertFalse(Files.exists(portable))
    }

    @Test fun choosingAnEmptyFolderPersistsAcrossRestartsAndKeepsCopiesIndependent() {
        Files.createDirectories(external)
        val book = newBook("可选目录", "跨次启动的正文")
        val id = startup().openSelected(external).use { it.save(book); it.desktopId }
        requireNotNull(startup().open()).use {
            assertEquals(external, it.root)
            assertEquals(id, it.desktopId)
            assertEquals(book, it.shelf().single())
        }
        assertFalse(Files.exists(portable))
        val second = LibraryStartup(temp.root.toPath().resolve("第二份/Lianwenlu.exe").toString(), null, settings)
        assertNull(second.open())
        assertNull(LibraryStartup(executable.toString(), null, settings.resolveSibling("其他用户")).open())
    }

    @Test fun switchingUsesTheOriginalUntilRestartAndCanBeUndoneWithoutMovingBooks() {
        val start = startup()
        val original = newBook("原稿")
        val other = newBook("另一本书")
        val id = Library.open(external).use { it.save(other); it.desktopId }
        start.openSelected(portable).use { current ->
            start.selectForNextLaunch(current, external)
            assertEquals(external, start.pendingRoot)
            current.save(original)
            assertEquals(original, current.shelf().single())
            assertThrows(IllegalStateException::class.java) { Library.open(portable) }
            start.selectForNextLaunch(current, current.root)
            assertNull(start.pendingRoot)
        }
        requireNotNull(startup().open()).use { current ->
            assertEquals(original, current.shelf().single())
            start.selectForNextLaunch(current, external)
        }
        requireNotNull(startup().open()).use {
            assertEquals(id, it.desktopId)
            assertEquals(other, it.shelf().single())
        }
        Library.open(portable).use { assertEquals(original, it.shelf().single()) }
    }

    @Test fun missingOrReplacedLibraryNeverCreatesDataOrFallsBackToNearbyBooks() {
        val start = startup()
        start.openSelected(external).close()
        Library.open(portable).use { it.save(newBook("不能自动切换")) }
        val moved = external.resolveSibling("备份")
        Files.move(external, moved)
        val error = assertThrows(IllegalStateException::class.java) { start.open() }
        assertTrue(start.failureMessage(error).contains(external.toString()))
        assertFalse(Files.exists(external))
        Files.createDirectory(external)
        assertThrows(IllegalStateException::class.java) { startup().open() }
        assertFalse(Files.exists(external.resolve("desktop.id")))
        Library.open(external).close()
        assertThrows(IllegalStateException::class.java) { startup().open() }
        start.openSelected(moved).close()
        requireNotNull(startup().open()).use { assertEquals(moved, it.root) }
    }

    @Test fun invalidChoicesNeverModifyOtherFoldersOrReplacePreviousChoice() {
        val start = startup()
        val unrelated = temp.newFolder("普通文件夹").toPath()
        val file = Files.writeString(unrelated.resolve("草稿.txt"), "保留")
        val incomplete = temp.newFolder("损坏的书库").toPath()
        Files.writeString(incomplete.resolve("desktop.id"), com.lianwenqi.sync.newId())
        start.openSelected(portable).use { current ->
            Library.open(external).use {
                assertThrows(IllegalStateException::class.java) { start.selectForNextLaunch(current, external) }
            }
            for (target in listOf(unrelated, incomplete, portable.resolve("books"), portable.resolve("backups/新建"),
                Path.of("相对路径"), executable.resolveSibling("app/错误位置"), executable.resolveSibling("runtime"))) {
                assertThrows(IllegalStateException::class.java) { start.selectForNextLaunch(current, target) }
            }
            assertThrows(FileAlreadyExistsException::class.java) { start.selectForNextLaunch(current, file) }
            assertNull(start.pendingRoot)
        }
        assertFalse(Files.exists(incomplete.resolve("books")))
        assertFalse(Files.exists(portable.resolve("books/desktop.id")))
        assertFalse(Files.exists(unrelated.resolve("library.lock")))
        assertEquals("保留", Files.readString(file))
        requireNotNull(startup().open()).use { assertEquals(portable, it.root) }
    }

    @Test fun corruptedPreferenceRequiresExplicitRecoveryAndFailedWriteReleasesLock() {
        startup().openSelected(external).close()
        val config = Files.newDirectoryStream(settings).use { it.single() }
        Files.writeString(config, "invalid")
        assertThrows(IllegalStateException::class.java) { startup().open() }
        assertFalse(Files.exists(portable))
        startup().openSelected(external).close()
        val badSettings = LibraryStartup(executable.toString(), null, temp.newFile().toPath())
        assertThrows(java.io.IOException::class.java) { badSettings.openSelected(external) }
        requireNotNull(startup().open()).use { assertEquals(external, it.root) }
    }
}
