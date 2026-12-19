package com.lianwenqi.desktop

import com.lianwenqi.sync.*
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.imageio.ImageIO
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopShelfSyncTest {
    @get:Rule val temp = TemporaryFolder()
    @Test fun coverGroupsAndBoundStylePersistWhenReopened() {
        val folder = temp.newFolder().toPath()
        val draft = newBook("连载作品").copy(intro = "简介")
        val peer = newId()
        val scope = Scope(true,true)
        val image = ByteArrayOutputStream().apply {
            ImageIO.write(BufferedImage(12,20,BufferedImage.TYPE_INT_ARGB),"png",this)
        }
        val cover = BookCover(123,"月","TEST",1,Base64.getEncoder().encodeToString(image.toByteArray()))
        val entry = ShelfEntry(draft,emptyList(),BookLook("连载",true,cover),BoundStyle("古风","含蓄克制","{}"))
        Library.open(folder).use { library ->
            val store = DesktopShelf(library,{true},{})
            store.addGroups(listOf("连载","连载","空分组"))
            store.save(draft.id,peer,scope,null,entry)
            val old = store.read(draft.id,peer,Scope())!!
            assertNull(old.value.style)
            store.save(draft.id,peer,Scope(),old,old.value)
        }
        Library.open(folder).use { library ->
            val store = DesktopShelf(library,{true},{})
            assertEquals(listOf("连载","空分组"),store.groups())
            assertEquals(entry,store.read(draft.id,peer,scope)?.value)
            val ai = Scope(false,true)
            val old = store.read(draft.id,peer,ai)!!
            store.save(draft.id,peer,ai,old,old.value.copy(style = null))
            assertEquals(entry.copy(style = null),store.read(draft.id,peer,scope)?.value)
        }
    }
}
