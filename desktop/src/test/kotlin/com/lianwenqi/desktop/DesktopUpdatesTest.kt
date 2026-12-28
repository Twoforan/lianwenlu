package com.lianwenqi.desktop

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopUpdatesTest {
    @get:Rule val temp = TemporaryFolder()
    private val hash = "ab".repeat(32)
    private val base = "https://github.com/Twoforan/lianwenlu/releases/download/v5.2.0/"

    private fun asset(version: String, extension: String = "exe"): String {
        val name = "Lianwenlu-$version-Windows.$extension"
        return """{"name":"$name","browser_download_url":"$base$name","size":1234,"digest":"sha256:$hash"}"""
    }

    @Test fun ignoresAndroidTagAndChecksums() {
        val body = """{"tag_name":"v5.1.0","assets":[{"name":"app.apk"},
            {"name":"Lianwenlu-9.9.9-Windows.zip.sha256"},{"name":"Lianwenlu-1.9.0-Windows.zip"},
            {"name":"Lianwenlu-1.10.0-Windows.exe"}]}"""
        assertEquals("1.10.0", DesktopUpdates.latest(body))
        assertTrue(DesktopUpdates.newer("1.10.0", "1.9.9"))
        assertFalse(DesktopUpdates.newer(DesktopUpdates.current))
        assertFalse(DesktopUpdates.newer("1.0.9", "1.1.0"))
    }

    @Test(expected = IllegalStateException::class)
    fun missingWindowsPackageIsNotSuccess() {
        DesktopUpdates.latest("""{"assets":[{"name":"android.apk"}]}""")
    }

    @Test fun combinedReleaseKeepsOnlyWindowsNotesAndMatchingPackagesForHighestVersion() {
        val body = """{"tag_name":"v5.2.0",
            "body":"- **Android · 双页阅读。**\r\n- **Windows · 新增自动更新。**\r\n* Windows：选择书库。",
            "assets":[null,{},${asset("1.9.9")},${asset("1.10.0", "zip")},${asset("1.10.0")},
                ${asset("999999999999.0.0")},{"name":"app.apk"}]}"""
        val release = DesktopUpdates.parse(body)
        assertEquals("1.10.0", release.version)
        assertEquals("• 新增自动更新。\n\n• 选择书库。", release.notes)
        assertEquals(2, release.assets.size)
        assertEquals(release.assets, release.downloadable)
        val exe = requireNotNull(release.preferred(portable = false))
        assertEquals("Lianwenlu-1.10.0-Windows.exe", exe.name)
        assertEquals(base + exe.name, exe.url.toString())
        assertEquals(1234L, exe.size)
        assertEquals(hash, exe.sha256)
        assertEquals("Lianwenlu-1.10.0-Windows.zip", release.preferred(portable = true)?.name)
    }

    @Test fun invalidDownloadMetadataStillReportsVersionWithoutChoosingAnotherFormatOrOlderPackage() {
        val exe = asset("1.1.0")
        for (invalid in listOf(exe.replace("sha256:", "sha512:"), exe.replace("1234", "null"),
            exe.replace(base, "bad url/"), exe.replace(base, "https://example.org/"))) {
            val release = DesktopUpdates.parse("""{"assets":[${asset("1.0.9")},$invalid,${asset("1.1.0", "zip")}]}""")
            assertEquals("1.1.0", release.version)
            assertNull(release.preferred(portable = false))
            assertTrue(release.downloadable.single().portable)
        }
        val noDigest = DesktopUpdates.parse("""{"assets":[{"name":"Lianwenlu-1.1.0-Windows.exe"}]}""")
        assertTrue(noDigest.downloadable.isEmpty())
        assertTrue(noDigest.notes.isNotBlank())
    }

    @Test fun portableDetectionUsesLauncherDirectoryAndDefaultsToPortableOutsideJpackage() {
        assertTrue(DesktopUpdates.isPortable(null))
        val installed = temp.newFolder("安装目录")
        val launcher = installed.resolve("Lianwenlu.exe").path
        assertFalse(DesktopUpdates.isPortable(launcher))
        temp.newFile("安装目录/使用说明.txt")
        assertTrue(DesktopUpdates.isPortable(launcher))
        val image = temp.newFolder("便携版", "app")
        image.resolve(".jpackage.xml").createNewFile()
        assertTrue(DesktopUpdates.isPortable(image.parentFile.resolve("Lianwenlu.exe").path))
    }

    @Test fun latestWindowsReleaseUsesOneRequestAndFallsBackToPlainReleaseNotes() {
        val calls = mutableListOf<String>()
        val result = DesktopUpdates.fetch { suffix ->
            calls += suffix
            """{"body":"**修复自动保存**","assets":[${asset("1.2.3")}]}"""
        }
        assertEquals(listOf("/latest"), calls)
        assertEquals("修复自动保存", result.notes)
        assertNull(result.preferred(portable = true))
    }

    @Test fun androidOnlyLatestFindsHighestStableWindowsVersionInRecentReleases() {
        val calls = mutableListOf<String>()
        val android = """{"assets":[{"name":"app.apk"}]}"""
        val result = DesktopUpdates.fetch { suffix ->
            calls += suffix
            when (suffix) {
                "/latest" -> android
                "?per_page=20" -> """[$android,{"draft":true,"assets":[${asset("3.0.0")}]},
                    {"prerelease":true,"assets":[${asset("2.0.0")}]},
                    {"assets":[${asset("1.0.9")}]},{"body":"新版说明","assets":[${asset("1.0.10", "zip")}]},
                    {"assets":[${asset("1.0.1")}]}]"""
                else -> error("Unexpected request $suffix")
            }
        }
        assertEquals(listOf("/latest", "?per_page=20"), calls)
        assertEquals("1.0.10", result.version)
        assertEquals("新版说明", result.notes)
        assertTrue(result.downloadable.single().portable)
    }

    @Test fun noStableWindowsReleaseInEitherResponseIsAnError() {
        assertThrows(IllegalStateException::class.java) {
            DesktopUpdates.fetch { suffix ->
                if (suffix == "/latest") """{"assets":[]}"""
                else """[{"prerelease":true,"assets":[${asset("2.0.0")}]},{"assets":[]}]"""
            }
        }
    }
}
