package com.lianwenqi.app.data

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.util.IMPORTED_IMAGE_PREFIX
import com.lianwenqi.app.util.ReaderBackgroundType
import com.lianwenqi.app.util.ReaderImport
import com.lianwenqi.app.util.importedPath
import com.lianwenqi.app.util.readerBackgroundModel
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingBackgroundPrefsTest {
    @Test
    fun sameNameImportsKeepIndependentSelectionsAndDeletingOnlyResetsAffectedPages() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = Prefs(context)
        val editor = prefs.editorBackground.first()
        val reader = prefs.readerSettings.first()
        val source = File.createTempFile("paper", ".png", context.cacheDir)
        val copies = mutableListOf<File>()
        fun importCopy(): String {
            val spec = requireNotNull(ReaderImport.importImage(context, Uri.fromFile(source)).entry)
            copies += File(importedPath(spec))
            return spec
        }
        try {
            val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            prefs.addImportedImage(importCopy(), forEditor = false)
            val preview = prefs.readerSettings.first().background
            assertEquals(editor.copy(importedImages = preview.importedImages), prefs.editorBackground.first())

            prefs.addImportedImage(importCopy(), forEditor = true)
            val selected = Prefs(context).editorBackground.first()
            assertEquals(ReaderBackgroundType.IMAGE, selected.type)
            assertTrue(selected.image.startsWith(IMPORTED_IMAGE_PREFIX))
            assertNotEquals(preview.image, selected.image)
            assertEquals(copies.last(), readerBackgroundModel(selected.image, selected.importedImages))
            assertEquals(preview.copy(importedImages = selected.importedImages), prefs.readerSettings.first().background)

            val editorCopy = (selected.importedImages - preview.importedImages).single()
            prefs.removeImportedImage(editorCopy)
            assertFalse(copies.last().exists())
            assertEquals(ReaderBackgroundType.COLOR, prefs.editorBackground.first().type)
            assertEquals(preview, prefs.readerSettings.first().background)

            prefs.setEditorBackground(preview)
            prefs.removeImportedImage((preview.importedImages - reader.importedImages).single())
            assertEquals(ReaderBackgroundType.COLOR, prefs.readerSettings.first().backgroundType)
            assertEquals("", prefs.readerSettings.first().backgroundImage)
            assertEquals(ReaderBackgroundType.COLOR, prefs.editorBackground.first().type)
            assertEquals("", prefs.editorBackground.first().image)
            assertFalse(copies.first().exists())
            assertTrue(source.exists())
        } finally {
            prefs.editorBackground.first().importedImages.filter { entry ->
                copies.any { it.absolutePath == importedPath(entry) }
            }.forEach { prefs.removeImportedImage(it) }
            prefs.setEditorBackground(editor)
            prefs.updateReaderSettings { it.copy(backgroundType = reader.backgroundType, backgroundImage = reader.backgroundImage) }
            copies.forEach { it.delete() }
            source.delete()
        }
    }
}
