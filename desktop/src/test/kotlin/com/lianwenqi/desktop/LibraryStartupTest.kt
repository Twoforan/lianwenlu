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
    private fun startup() = LibraryStartup(executable.toString(), external.toString())

    @Test fun firstLaunchAlwaysUsesExecutableDirectoryEvenWithAnOverride() {
        val start = startup()
        start.open().use {
            assertTrue(start.portable)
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
        startup().open().use {
            assertEquals(id, it.desktopId)
            assertEquals(changed, it.shelf().single())
            assertTrue(Files.exists(it.root.resolve("backups/${book.id}.previous.json")))
        }
        Library.open(external).use { assertEquals("其他书库", it.shelf().single().title) }
    }

    @Test fun switchingWorkingDirectoryOrMovingThePackagePreservesTheBook() {
        val book = newBook("临时书稿", "在便携版写作")
        val id = startup().open().use { it.save(book); it.desktopId }
        val moved = temp.root.toPath().resolve("搬家 & 新文件夹")
        assertEquals(temp.root.toPath().toRealPath(), executable.parent.toRealPath().parent)
        assertEquals(temp.root.toPath().toRealPath(), moved.toAbsolutePath().parent.toRealPath())
        Files.move(executable.parent, moved)
        LibraryStartup(moved.resolve("Lianwenlu.exe").toString(), null).open().use {
            assertEquals(id, it.desktopId)
            assertEquals(book, it.shelf().single())
            assertEquals(moved.resolve("LianwenluData"), it.root)
        }
        assertFalse(Files.exists(external))
    }

    @Test fun lockedLibraryNeverFallsBack() {
        startup().open().use {
            assertThrows(IllegalStateException::class.java) { startup().open() }
        }
        assertFalse(Files.exists(external))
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
        start.open().use { assertEquals(external, it.root) }
        assertFalse(start.portable)
        assertFalse(Files.exists(portable))
    }
}
