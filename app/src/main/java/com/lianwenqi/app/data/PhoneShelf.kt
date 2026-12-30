package com.lianwenqi.app.data

import androidx.room.withTransaction
import com.lianwenqi.app.data.entity.*
import com.lianwenqi.sync.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

internal class PhoneShelf(private val db: AppDatabase, covers: java.io.File? = null) : ShelfStore {
    private val details = LanBookDetails(db,covers)
    override fun groups() = runBlocking { db.bookGroupDao().getAll().map { it.name } }
    override fun addGroups(names: List<String>) {
        runBlocking {
            db.withTransaction {
                val groups = db.bookGroupDao().getAll()
                val known = groups.map { it.name.lowercase() }.toMutableSet()
                var order = groups.maxOfOrNull { it.sortOrder } ?: 0
                for (name in names) if (known.add(name.lowercase())) {
                    db.bookGroupDao().insert(BookGroup(name = name,sortOrder = ++order))
                }
            }
        }
    }

    private val books = LanBookStore(db)
    private val dao = db.lanSyncDao()
    private val chat = db.chatDao()
    private val ids = mutableMapOf<String, Long>()

    override fun ids(peer: String) = runBlocking {
        ids.clear()
        val manual = db.manualBookId.first()
        db.bookDao().getAll().filterNot { it.id == manual || it.title == ManualSeeder.TITLE }.forEach { book ->
            val key = dao.identities(book.id).firstOrNull { it.kind == "book" }?.syncId
                ?: books.snapshot(book.id,peer).draft!!.id
            ids[key] = book.id
        }
        ids.keys.toList()
    }

    private suspend fun conversations(book: Long): List<Conversation> {
        dao.pruneDeletedItems(book)
        val mapping = dao.identities(book).associateBy { it.kind to it.localId }
        suspend fun uuid(type: String, local: Long) = mapping[type to local]?.syncId ?: newId().also {
            dao.insertIdentities(listOf(LanIdentity(it,book,type,local)))
        }
        val chapters = mapping.values.filter { it.kind == "chapter" }.map { it.localId }.toSet()
        return chat.allForSync().filter { it.bookId == book || it.chapterId in chapters }.mapNotNull { session ->
            val messages = chat.getMessages(session.id)
            val responses = messages.filter { it.role == ChatRole.ASSISTANT }.groupBy { it.replyToId }
            val turns = messages.filter { it.role == ChatRole.USER }.map { user ->
                val variants = responses[user.id].orEmpty().sortedBy { it.variantIndex }
                Exchange(uuid("turn",user.id),user.content,variants.map { it.content },variants.indexOfFirst { it.active }.coerceAtLeast(0))
            }
            if (turns.isEmpty()) null else Conversation(uuid("session",session.id),session.title,turns)
        }
    }

    private suspend fun entry(book: Long, peer: String, scope: Scope): LocalEntry {
        val snapshot = if (scope.books) books.snapshot(book,peer) else null
        val row = requireNotNull(db.bookDao().getById(book))
        val look = if (scope.books) details.look(row) else null
        val style = if (scope.ai) details.style(row) else null
        val baseline = snapshot?.baseline ?: dao.baseline(book,peer).associate { it.syncId to it.fingerprint }
        return LocalEntry(ShelfEntry(snapshot?.draft, if (scope.ai) conversations(book) else emptyList(),look,style),
            baseline,snapshot)
    }
    override fun read(id: String, peer: String, scope: Scope) = runBlocking {
        ids[id]?.let { db.withTransaction { entry(it,peer,scope) } }
    }
    override fun save(id: String, peer: String, scope: Scope, before: LocalEntry?, next: ShelfEntry) {
        runBlocking {
            db.withTransaction {
                val old = ids[id]
                if (old != null) check(entry(old,peer,scope).value == before?.value) { "手机内容已变化，请重新同步" }
                val book = if (scope.books) books.apply(before?.token as? LanSnapshot ?: books.snapshot(null,peer),peer,next.draft!!)
                    else requireNotNull(old)
                details.apply(book,peer,scope,before?.value,next)
                if (scope.ai) {
                    val mapping = dao.identities(book).associateBy { it.syncId }
                    for (session in next.chats) {
                        val sid = mapping[session.id]?.also { require(it.kind == "session") }?.localId
                            ?: chat.insertSession(ChatSession(bookId = book,title = session.title)).also {
                                dao.insertIdentities(listOf(LanIdentity(session.id,book,"session",it)))
                            }
                        if (chat.getSession(sid)?.title != session.title) chat.updateSessionTitle(sid,session.title)
                        val messages = chat.getMessages(sid)
                        for (turn in session.turns) {
                            val uid = mapping[turn.id]?.also { require(it.kind == "turn") }?.localId
                                ?: chat.insertMessage(ChatMessage(sessionId = sid, role = ChatRole.USER, content = turn.prompt)).also {
                                    dao.insertIdentities(listOf(LanIdentity(turn.id,book,"turn",it)))
                                }
                            if (turn.id in mapping) {
                                val prompt = messages.first { it.id == uid && it.role == ChatRole.USER }
                                if (prompt.content != turn.prompt) chat.updateContent(uid,turn.prompt)
                            }
                            val existing = messages.filter { it.replyToId == uid && it.role == ChatRole.ASSISTANT }
                            val selected = turn.answers.getOrNull(turn.active)
                            val change = selected != null && existing.none { it.active && it.content == selected }
                            if (change && existing.isNotEmpty()) {
                                chat.deactivateVariants(uid)
                                existing.find { it.content == selected }?.let { chat.activateMessage(it.id) }
                            }
                            turn.answers.forEachIndexed { index, answer ->
                                if (existing.none { it.content == answer }) chat.insertMessage(ChatMessage(
                                    sessionId = sid, role = ChatRole.ASSISTANT, content = answer, replyToId = uid,
                                    variantIndex = existing.size + index, active = turn.active == index))
                            }
                        }
                    }
                }
                ids[id] = book
            }
        }
    }

    override fun profiles() = runBlocking {
        val providers = db.providerDao().getAll().associateBy { it.id }
        db.aiModelDao().getAll().mapNotNull { model ->
            val provider = providers[model.providerId] ?: return@mapNotNull null
            val api = db.providerKeyDao().getById(model.providerKeyId)?.apiType ?: provider.apiType
            if (api == ApiType.ANTHROPIC_MESSAGES) return@mapNotNull null
            ModelSpec(provider.name,provider.baseUrl,if (api == ApiType.RESPONSES) "Responses" else "Chat",
                model.displayName,model.name,model.temperature,model.maxTokens.coerceIn(256,65536))
        }
    }
    override fun importProfiles(items: List<ModelSpec>, preferRemote: Boolean) {
        runBlocking {
            db.withTransaction {
                for (spec in items) {
                    val type = if (spec.api == "Responses") ApiType.RESPONSES else ApiType.CHAT_COMPLETIONS
                    val provider = db.providerDao().getAll().find { it.name == spec.provider && it.baseUrl == spec.base }?.id
                        ?: db.providerDao().insert(Provider(name = spec.provider, baseUrl = spec.base, apiType = type))
                    val keys = db.providerKeyDao().getByProvider(provider)
                    val match = db.aiModelDao().getByProvider(provider).find { m ->
                        m.displayName == spec.label && m.name == spec.model &&
                            keys.any { it.id == m.providerKeyId && it.apiType == type }
                    }
                    if (match == null) {
                        val key = keys.find { it.apiType == type && it.apiKey.isBlank() }?.id
                            ?: db.providerKeyDao().insert(ProviderKey(providerId = provider, name = "局域网导入", apiType = type))
                        db.aiModelDao().insert(AiModel(providerId = provider, providerKeyId = key, name = spec.model,
                            alias = spec.label, temperature = spec.temperature, maxTokens = spec.tokens, custom = true))
                    } else if (preferRemote && (match.temperature != spec.temperature || match.maxTokens != spec.tokens)) {
                        db.aiModelDao().update(match.copy(temperature = spec.temperature,maxTokens = spec.tokens))
                    }
                }
            }
        }
    }
}
