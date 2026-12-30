package com.lianwenqi.sync

import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap

class ShelfLinkTest {
    private class Memory : ShelfStore,DeviceSettings {
        val entries = ConcurrentHashMap<String,ShelfEntry>()
        val prefs = ConcurrentHashMap<String,String>()
        val baseline = ConcurrentHashMap<String,Map<String,String>>()
        @Volatile var endpoint = ""
        @Volatile var received = emptyList<ModelSpec>()
        override fun get(key: String) = prefs[key]
        override fun set(key: String, value: String) { prefs[key] = value }
        override fun ids(peer: String) = entries.keys.toList()
        override fun read(id: String,peer: String,scope: Scope) =
            entries[id]?.let { LocalEntry(it,baseline[id].orEmpty()) }
        override fun save(id: String,peer: String,scope: Scope,before: LocalEntry?,next: ShelfEntry) {
            entries[id] = next
            baseline[id] = next.draft!!.fingerprints()
        }
        override fun profiles() = received
        override fun importProfiles(items: List<ModelSpec>, preferRemote: Boolean) {
            if (items.isNotEmpty()) received = items
        }
        fun add(book: BookDraft, chats: List<Conversation> = emptyList()) {
            entries[book.id] = ShelfEntry(book,chats)
        }
        fun open(phone: Boolean) = ShelfLink(phone,newId(),this,this) {}.also { link ->
            link.configure(if (phone) "手机" else "电脑", Scope(true,true,true))
            link.startListening(InetAddress.getByName("127.0.0.1")) { _,port,_,_ ->
                endpoint = "127.0.0.1:$port"
                Closeable {}
            }
        }
    }
    @Test fun consentBothDirectionsManualAutoAndNewBooks() {
        val a = Memory()
        val b = Memory()
        val original = BookDraft(title = "共同")
        val chat = Conversation(newId(),"对话",listOf(Exchange(newId(),"问题",listOf("回答"),0)))
        a.add(original.copy(title = "手机版"),listOf(chat))
        a.add(BookDraft(title = "手机独有"))
        b.add(original.copy(title = "电脑版"))
        b.add(BookDraft(title = "电脑独有"))
        b.received = listOf(ModelSpec("厂商","https://example.com/v1","Chat","模型","test",0.8f,4096))
        a.open(true).use { mobile -> b.open(false).use { pc ->
            fun waitFor(condition: () -> Boolean) {
                repeat(200) { if (condition()) return; Thread.sleep(40) }
                fail("Timed out: ${mobile.state} / ${pc.state}")
            }
            waitFor { a.endpoint.isNotEmpty() && b.endpoint.isNotEmpty() }
            pc.connect(LanPeer("手机",a.endpoint,true))
            waitFor { mobile.state.verify.isNotEmpty() && pc.state.verify.isNotEmpty() }
            assertEquals(mobile.state.verify,pc.state.verify)
            mobile.approve(true)
            pc.approve(true)
            waitFor { pc.state.connected && mobile.state.connected }
            pc.mode(true,false)
            assertEquals(2,b.entries.size)
            pc.sync()
            waitFor { b.entries.size == 3 && a.entries == b.entries && !pc.state.working }
            assertEquals("手机版",b.entries[original.id]!!.draft!!.title)
            assertEquals(listOf(chat),b.entries[original.id]!!.chats)
            assertEquals(b.received,a.received)
            mobile.disconnect()
            waitFor { mobile.state.peer.isEmpty() && pc.state.peer.isEmpty() }
            a.add(BookDraft(title = "后来新增"))
            mobile.connect(LanPeer("电脑",b.endpoint))
            waitFor { mobile.state.connected && pc.state.connected }
            mobile.mode(false,true)
            waitFor { b.entries.size == 4 && a.entries == b.entries }
        } }
    }
    @Test fun metadataUsesIndependentBaselinesAndRespectsDisabledAi() {
        val scope = Scope(books = true,ai = true)
        val draft = BookDraft(title = "试书",intro = "原简介")
        val cover = BookCover(42,"月","MOON",1)
        val look = BookLook("初稿",false,cover)
        val original = ShelfEntry(draft, emptyList(),look,BoundStyle("旧文风","清淡"))
        val mobile = original.copy(look = look.copy(group = "连载",pinned = true),style = null)
        val desktop = original.copy(draft = draft.copy(intro = "新简介"),look = look.copy(cover = cover.copy(color = 99)))
        val baseline = draft.fingerprints() + original.metadataHashes(scope)
        for (primary in listOf(true,false)) {
            val merged = combineEntries(LocalEntry(mobile,baseline),desktop,primary,scope)
            assertEquals("新简介",merged.draft?.intro)
            assertEquals(BookLook("连载",true,cover.copy(color = 99)),merged.look)
            assertNull(merged.style)
            val other = desktop.copy(style = BoundStyle("新文风","冷峻"))
            assertEquals(if (primary) null else other.style,combineEntries(LocalEntry(mobile,baseline),other,primary,scope).style)
            assertNull(combineEntries(LocalEntry(original),other,primary,Scope()).style)
        }
    }

    @Test fun sharedScopeIsIntersection() {
        assertEquals(Scope(false,true,false),Scope(true,true,false).common(Scope(false,true,true)))
        assertFalse(ModelSpec("a","https://example.com?key=private","Chat","A","a",1f,512).valid())
    }
}
