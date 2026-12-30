package com.lianwenqi.app.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.PhoneShelf
import com.lianwenqi.sync.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LanSyncUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun chooseScopeWithoutPairingForm() {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
        lateinit var vm: LanSyncViewModel
        try {
            compose.setContent {
                vm = viewModel { LanSyncViewModel(db) }
                MaterialTheme { LanSyncContent(vm) {} }
            }
            compose.onAllNodes(hasSetTextAction()).assertCountEquals(1)
            compose.onNodeWithText("一次性配对码").assertDoesNotExist()
            compose.onAllNodes(isToggleable())[1].performScrollTo().performClick()
            compose.runOnIdle { assertTrue(vm.state.value.scope.ai) }
            compose.onNodeWithText("开启可见并搜索").performScrollTo().assertIsEnabled()
        } finally { db.close() }
    }

    @Test fun wholeLibraryAndDialogsAreIdempotent() {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
        try {
            val store = PhoneShelf(db)
            val peer = newId()
            val scope = Scope(true,true,true)
            val talk = Conversation(newId(),"构思",listOf(Exchange(newId(),"问题",listOf("甲","乙"),1)))
            val first = BookDraft(title = "书一",chapters = listOf(DraftChapter(title = "章一",content = "正文")))
            store.addGroups(listOf("连载","空分组"))
            store.addGroups(listOf("连载"))
            assertEquals(listOf("连载","空分组"),store.groups())
            val next = ShelfEntry(first,listOf(talk),BookLook("连载",true,BookCover(42,"月","MOON",1)),
                BoundStyle("手写文风","用短句，少用比喻。"))
            store.save(first.id,peer,scope,null,next)
            val second = BookDraft(title = "书二")
            store.save(second.id,peer,scope,null,ShelfEntry(second,emptyList()))
            assertEquals(setOf(first.id,second.id),store.ids(peer).toSet())
            val previous = requireNotNull(store.read(first.id,peer,scope))
            assertEquals(next,previous.value)
            store.save(first.id,peer,scope,previous,next)
            assertEquals(next,store.read(first.id,peer,scope)?.value)
            val withoutAi = store.read(first.id,peer,Scope())!!
            assertNull(withoutAi.value.style)
            store.save(first.id,peer,Scope(),withoutAi,withoutAi.value)
            assertEquals(next,store.read(first.id,peer,scope)?.value)
            val model = ModelSpec("测试","https://example.com/v1","Chat","模型","test",0.8f,4096)
            repeat(2) { store.importProfiles(listOf(model),true) }
            assertEquals(listOf(model),store.profiles())
        } finally { db.close() }
    }
}
