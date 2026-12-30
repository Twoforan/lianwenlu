package com.lianwenqi.app.util

import androidx.compose.ui.text.font.FontFamily
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.R
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderSettingsFontTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun importedAndroidFontIsLoadedAsTypefaceFamily() {
        val fontFile = File(context.cacheDir, "reader-font-valid-test.ttf")
        try {
            context.resources.openRawResource(R.font.reader_kaiti).use { input ->
                fontFile.outputStream().use(input::copyTo)
            }

            val family = readerFontFamily(
                label = IMPORTED_FONT_PREFIX + "fixture",
                importedFonts = setOf(importedSpec("fixture", fontFile.absolutePath))
            )

            assertNotSame(FontFamily.Default, family)
        } finally {
            fontFile.delete()
        }
    }

    @Test
    fun badFontWithValidHeaderFallsBackWithoutEscapingParsingError() {
        val fontFile = File(context.cacheDir, "reader-font-invalid-test.ttf")
        try {
            // This used to pass the old signature-only import check.
            fontFile.writeBytes(byteArrayOf(0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0))
            val family = readerFontFamily(
                label = IMPORTED_FONT_PREFIX + "broken",
                importedFonts = setOf(importedSpec("broken", fontFile.absolutePath))
            )
            assertEquals(FontFamily.Default, family)
        } finally {
            fontFile.delete()
        }
    }

    @Test
    fun userReportedLegacyGbFontIsRejectedWhenLocalFixtureIsAvailable() {
        val fixture = File(
            requireNotNull(context.getExternalFilesDir("font-fixtures")),
            "user-reported-legacy-font.ttf"
        )
        assumeTrue("Optional local font fixture was not installed", fixture.isFile)

        assertFalse(hasAndroidCompatibleCmap(fixture))
        assertEquals(
            FontFamily.Default,
            readerFontFamily(
                label = IMPORTED_FONT_PREFIX + "legacy",
                importedFonts = setOf(importedSpec("legacy", fixture.absolutePath))
            )
        )
    }

}
