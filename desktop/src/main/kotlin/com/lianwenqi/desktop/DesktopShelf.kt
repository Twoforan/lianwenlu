package com.lianwenqi.desktop

import com.lianwenqi.sync.*
import java.nio.file.Files
import java.util.Properties
import java.util.concurrent.FutureTask
import javax.swing.SwingUtilities

internal class DesktopSettings(private val library: Library) : DeviceSettings {
    private val file = library.root.resolve("lan-device.properties")
    private val props = Properties().apply {
        if (Files.exists(file)) Files.newInputStream(file).use { load(it) }
    }
    override fun get(key: String): String? = props.getProperty(key) ?: if (key == "name")
        runCatching { Files.readString(library.root.resolve("lan-name.txt")) }.getOrNull() else null
    @Synchronized override fun set(key: String, value: String) {
        val next = Properties().apply { putAll(props); setProperty(key,value) }
        val out = java.io.ByteArrayOutputStream()
        next.store(out,null)
        atomicWrite(file,out.toByteArray())
        props.putAll(next)
    }
}

internal class DesktopShelf(private val library: Library, private val flush: () -> Boolean,
                            private val refresh: (BookDraft) -> Unit) : ShelfStore {
    private fun onUi(block: () -> Unit) {
        val task = FutureTask { block() }
        SwingUtilities.invokeAndWait(task)
        task.get()
    }
    private val data get() = library.shelfData
    override fun groups() = data.state.groups.map { it.name }
    override fun addGroups(names: List<String>) {
        if (names.all { name -> groups().any { it.equals(name,true) } }) return
        onUi {
            data.update { state ->
                val groups = state.groups.toMutableList()
                for (name in names) if (groups.none { it.name.equals(name,true) }) groups.add(ShelfGroup(newId(),name))
                state.copy(groups = groups)
            }
        }
    }
    private fun cover(path: String?): String? {
        val image = data.imagePath(path) ?: return null
        val bytes = javax.imageio.ImageIO.createImageInputStream(image.toFile()).use { stream ->
            val reader = javax.imageio.ImageIO.getImageReaders(stream).next()
            try {
                reader.input = stream
                val size = maxOf(reader.getWidth(0),reader.getHeight(0))
                if (size <= 1600 && Files.size(image) <= 12L * 1024 * 1024) Files.readAllBytes(image)
                else {
                    val step = (size + 1599) / 1600
                    val bitmap = reader.read(0,reader.defaultReadParam.apply { setSourceSubsampling(step,step,0,0) })
                    java.io.ByteArrayOutputStream().apply { check(javax.imageio.ImageIO.write(bitmap,"png",this)) }.toByteArray()
                }
            } finally { reader.dispose() }
        }
        return java.util.Base64.getEncoder().encodeToString(bytes)
    }

    override fun ids(peer: String): List<String> {
        onUi { check(flush()) { "请先保存编辑中的内容" } }
        return library.shelf().map { it.id }
    }
    override fun read(id: String, peer: String, scope: Scope): LocalEntry? {
        val book = synchronized(library) {
            if (scope.books) data.checkSync(id)
            library.shelf().find { it.id == id } ?: return null
        }
        val chats = if (!scope.ai) emptyList() else AssistantStore(library.root,id).load().sessions
            .filter { it.turns.isNotEmpty() }.map { session ->
                Conversation(session.id,session.title,session.turns.map { Exchange(it.id,it.prompt,it.variants,it.active) })
            }
        val state = data.state
        val meta = data.meta(id)
        val look = if (!scope.books) null else BookLook(state.groups.find { it.id == meta.groupId }?.name,
            meta.pinned,BookCover(meta.coverColor,meta.coverGlyph,meta.coverEnglish,meta.coverTitleMode,cover(meta.coverPath)))
        val style = if (!scope.ai) null else state.styles[meta.style]?.let { text ->
            state.syncedStyles[meta.style]?.takeIf { it.text == text } ?: BoundStyle(meta.style,text)
        }
        return LocalEntry(ShelfEntry(book.takeIf { scope.books },chats,look,style),token = book)
    }
    override fun save(id: String, peer: String, scope: Scope, before: LocalEntry?, next: ShelfEntry) = onUi {
        check(flush() && read(id,peer,scope) == before) { "电脑内容已变化，请重连" }
        val old = data.meta(id)
        val look = next.look
        val image = if (look?.cover?.png == before?.value?.look?.cover?.png) old.coverPath
            else look?.cover?.png?.let(data::saveSyncedCover)
        val original = before?.token as? BookDraft
        val book = next.draft ?: requireNotNull(original)
        if (book != original) library.save(book,original,sync = true)
        try {
            if (look != before?.value?.look || next.style != before?.value?.style) data.update { state ->
                var meta = data.meta(id)
                if (look != null) {
                    val groupId = look.group?.let { name -> state.groups.first { it.name.equals(name,true) }.id }
                    meta = meta.copy(groupId = groupId,pinned = look.pinned,coverPath = image,
                        coverColor = look.cover.color,coverEnglish = look.cover.english,
                        coverGlyph = look.cover.glyph,coverTitleMode = look.cover.titleMode)
                }
                val style = next.style
                if (scope.ai) meta = meta.copy(style = style?.name.orEmpty())
                state.copy(books = state.books + (id to meta),
                    styles = if (style == null) state.styles else state.styles + (style.name to style.text),
                    syncedStyles = if (style == null) state.syncedStyles else state.syncedStyles + (style.name to style))
            }
            if (scope.ai && next.chats.isNotEmpty() && before?.value?.chats != next.chats) {
                val store = AssistantStore(library.root,id)
                val current = store.load()
                val sessions = current.sessions.associateBy { it.id }.toMutableMap()
                for (chat in next.chats) {
                    val session = sessions[chat.id] ?: AssistantSession(id = chat.id,title = chat.title)
                    val turns = session.turns.associateBy { it.id }.toMutableMap()
                    for (turn in chat.turns) {
                        val old = turns[turn.id] ?: AssistantTurn(id = turn.id,prompt = turn.prompt)
                        turns[turn.id] = old.copy(prompt = turn.prompt,variants = turn.answers,active = turn.active)
                    }
                    sessions[chat.id] = session.copy(title = chat.title,turns = turns.values.toList())
                }
                store.save(current.copy(sessions = sessions.values.toList()))
            }
        } finally { refresh(book) }
    }
    // The LAN schema currently accepts only the two OpenAI-compatible protocols.
    override fun profiles() = AssistantModelProfiles(library.root).profiles.filter {
        (it.api == Api.Chat.name || it.api == Api.Responses.name) && it.maxTokens in 256..65536
    }.map {
        ModelSpec(it.provider,it.base,it.api,it.label,it.model,it.temperature.toFloat(),it.maxTokens)
    }
    override fun importProfiles(items: List<ModelSpec>, preferRemote: Boolean) {
        if (items.isEmpty()) return
        val profiles = AssistantModelProfiles(library.root)
        for (item in items) {
            val old = profiles.profiles.find { it.provider == item.provider && it.label == item.label }
            // Never re-target a local credential to a different endpoint.
            if (old != null && (old.base != item.base || old.api != item.api || old.model != item.model || !preferRemote)) continue
            val next = (old ?: AssistantModelProfile(provider = item.provider,label = item.label,model = item.model,
                base = item.base,api = item.api)).copy(temperature = item.temperature.toDouble(),maxTokens = item.tokens)
            if (old != next) profiles.save(next)
        }
    }
}
