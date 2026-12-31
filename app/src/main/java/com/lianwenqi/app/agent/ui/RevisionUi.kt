package com.lianwenqi.app.agent.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.agent.data.entity.AgentWritePermissionPolicy
import com.lianwenqi.app.agent.revision.*
import com.lianwenqi.app.data.ChatAttachment
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.outlineCategoryLabel
import com.lianwenqi.app.ui.theme.appColors
import kotlinx.coroutines.*

@Composable
internal fun RevisionConfirmation(title: String, detail: String, action: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, text = {
        Text(detail, Modifier.verticalScroll(rememberScrollState()))
    }, confirmButton = { TextButton(onClick = confirm) { Text(action) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
}

@Composable
internal fun RevisionReceipt(service: RevisionService, id: Long, open: () -> Unit) {
    val progress by remember(id) { service.progress(id) }.collectAsState(null)
    TextButton(onClick = open, modifier = Modifier.padding(horizontal = 8.dp)) {
        Text("查看大纲清单与撤销 · ${progress?.label.orEmpty()}")
    }
}

@Composable
internal fun RevisionProgressLine(service: RevisionService, task: AgentTask) {
    val progress by remember(task.id) { service.progress(task.id) }.collectAsState(null)
    progress?.let {
        Text(listOf(task.errorMessage.ifBlank { it.label }, it.usage).joinToString("\n"),
            Modifier.padding(horizontal = 14.dp), color = appColors.text, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
internal fun RevisionRetryDialog(vm: AgentChatViewModel) {
    val pending by vm.retryConsent.collectAsState()
    pending?.second?.let { p ->
        RevisionConfirmation("确认继续分析？", if (p.inflight.isNotEmpty())
            "${p.label}\n该批可能已计费。只重新请求未完成批次，已保存的结果会复用。" else p.label,
            "继续请求", { vm.retryConsent.value = null }, { vm.authorizeRetry() })
    }
}

@Composable
private fun Sheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(12.dp).widthIn(max = 680.dp).fillMaxWidth().fillMaxHeight(.93f).imePadding(),
            shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = close) { Text("关闭") }
                }
                HorizontalDivider()
                content()
            }
        }
    }
}

@Composable
private fun Choice(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.toggleable(checked, role = Role.Checkbox, onValueChange = change).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, null); Spacer(Modifier.width(6.dp)); Text(label, fontSize = 14.sp)
    }
}

@Composable
internal fun RevisionScopeBar(vm: AgentChatViewModel, current: RevisionScope?, title: String?, outline: List<OutlineItem>,
                              attachments: List<ChatAttachment>, input: String, chooseBook: () -> Unit) {
    val book = current?.bookId
    var open by remember(book) { mutableStateOf(false) }
    var history by remember(book) { mutableStateOf(false) }
    val hasNew = attachments.isNotEmpty() || current?.chapters?.isNotEmpty() == true
    val readable = outline.filter { it.bookId == book && (current?.readIds == null || it.id in current.readIds) }
    val writable = readable.count { (current?.writeCategories?.contains(it.category) != false) &&
        (current?.lightningOnly != true || it.updatable) && it.id !in current?.readOnly.orEmpty() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("计划模式 · " + if (hasNew) "更新已有大纲" else "整理已有大纲", color = AgentAccent,
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(if (book == null) "请先绑定书籍" else "《${title.orEmpty()}》读 ${readable.size} · 可改 $writable · 先预览，确认后写入",
                    color = appColors.text, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (input.isNotBlank()) TextButton(onClick = vm::pasteAsSource) { Text("转为原文") }
            TextButton(onClick = { if (book == null) chooseBook() else open = true }) { Text(if (book == null) "选书" else "范围") }
        }
        if (input.isBlank()) Text("默认：${AgentChatViewModel.REVISION_DEFAULT}", color = AgentMuted, fontSize = 11.sp, lineHeight = 15.sp)
    }
    if (book == null) return
    if (open) {
        var draft by remember(current) { mutableStateOf(current) }
        var categories by remember(book) { mutableStateOf(emptyList<String>()) }
        LaunchedEffect(book, outline) {
            categories = (vm.revisionCategories(book) + outline.filter { it.bookId == book }.map { it.category }).distinct()
        }
        Sheet("大纲范围 · ${title.orEmpty()}", { open = false }) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text("读取 ${readable.size} 条大纲，${current.chapters.size} 章正文，${current.summaries.size + current.volumes.size} 份梗概。" +
                        "使用顶部大纲按钮限定读取项。仅引用资料不发送。", fontSize = 14.sp)
                    if (current.readIds != null) {
                        TextButton(onClick = { vm.readEntireOutline(); open = false }) { Text("重新允许参考全书大纲") }
                    }
                    attachments.forEach { Text("附件 · ${it.name}") }
                    Choice("仅允许修改有闪电标记的条目", draft.lightningOnly) { draft = draft.copy(lightningOnly = it) }
                    Text("按分类授权", fontWeight = FontWeight.Bold)
                }
                items(categories) { category ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(outlineCategoryLabel(category), Modifier.weight(1f))
                        val writes = draft.writeCategories ?: categories.toSet()
                        val adds = draft.addCategories ?: categories.toSet()
                        Choice("修改", category in writes) { draft = draft.copy(writeCategories = if (it) writes + category else writes - category) }
                        Spacer(Modifier.width(16.dp))
                        Choice("新增", category in adds) { draft = draft.copy(addCategories = if (it) adds + category else adds - category) }
                    }
                }
                item {
                    TextButton(onClick = { history = true }) { Text("本书写入记录与回收站") }
                    Text("单独保护 · 只读不改", fontWeight = FontWeight.Bold)
                }
                items(readable, key = { it.id }) { row ->
                    Choice("${row.title} · ${outlineCategoryLabel(row.category)}", row.id in draft.readOnly) {
                        draft = draft.copy(readOnly = if (it) draft.readOnly + row.id else draft.readOnly - row.id)
                    }
                }
            }
            Button(onClick = { vm.revisionScope.value = draft; open = false }, modifier = Modifier.fillMaxWidth()) { Text("使用此范围") }
        }
    }
    if (history) BookHistory(vm.revisions, book) { history = false }
}

@Composable
private fun BookHistory(service: RevisionService, book: Long, close: () -> Unit) {
    var reload by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    var action by remember { mutableStateOf<Pair<String, suspend () -> Unit>?>(null) }
    val scope = rememberCoroutineScope()
    var history by remember(book) { mutableStateOf(emptyList<Pair<String, String>>()) }
    var archived by remember(book) { mutableStateOf(emptyList<OutlineItem>()) }
    LaunchedEffect(book, reload) {
        history = service.history(book)
        archived = service.archived(book)
    }
    Sheet("写入记录与回收站", close) {
        Text("有归档条目时将暂停本书局域网同步，防止旧端补回副本。恢复单条不会还原合并后的主项。", fontSize = 13.sp)
        if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.primary)
        LazyColumn(Modifier.weight(1f)) {
            items(history) { (key, receipt) ->
                Text(receipt)
                TextButton(onClick = { action = "撤销本次更新" to { message = service.undo(book, key) } }) { Text("撤销本次更新") }
            }
            item { Text("回收站 · ${archived.size} 条", fontWeight = FontWeight.Bold) }
            items(archived) { row ->
                Text("${row.title} · ${outlineCategoryLabel(row.category)}" + (row.archivedTo?.takeIf { it > 0 }?.let { " → 主项 #$it" } ?: ""))
                TextButton(onClick = { action = "还原“${row.title}”" to { service.restore(row); message = "已还原" } }) { Text("还原") }
            }
        }
    }
    action?.let { (title, apply) ->
        RevisionConfirmation("$title？", "将在本地保存写前版本，不请求模型。", "确认", { action = null }) {
            action = null
            scope.launch {
                try { apply(); reload++ } catch (e: CancellationException) { throw e }
                catch (e: Exception) { message = e.message ?: "无法恢复" }
            }
        }
    }
}

@Composable
internal fun RevisionReviewDialog(service: RevisionService, id: Long, close: () -> Unit) {
    var page by remember(id) { mutableStateOf<RevisionPage?>(null) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<String, suspend () -> Unit>?>(null) }
    var disputeEditor by remember { mutableStateOf<Pair<Int, OutlineItem>?>(null) }
    var editor by remember { mutableStateOf<Int?>(null) }
    var evidence by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun refresh(action: suspend () -> Unit = {}) {
        if (busy) return
        busy = true; error = ""
        scope.launch {
            try { action(); page = service.page(id) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "清单已变化，请重新核对" }
            finally { busy = false }
        }
    }
    LaunchedEffect(id) { refresh() }
    Sheet("大纲变更清单", close) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        val (input, review, undone, saved) = page ?: return@Sheet
        val pending = review.pending
        val low = pending.filterNot { review.proposals[it].risk }.toSet()
        var selected by remember(review.revision) { mutableStateOf(saved?.selected ?:
            if (input.policy == AgentWritePermissionPolicy.AUTO_ALLOW_NORMAL) low else emptySet()) }
        var explicit by remember(review.revision) { mutableStateOf(saved?.explicit.orEmpty()) }
        val choice = Selection(review.revision, selected, explicit)
        var preview by remember(choice) { mutableStateOf<WriteSet?>(null) }
        var blocked by remember(choice) { mutableStateOf("") }
        LaunchedEffect(choice) {
            try {
                service.rememberSelection(id, choice)
                if (choice.selected.isNotEmpty()) preview = service.preview(input, Approval(review, choice.selected, choice.explicit))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { blocked = e.message ?: "无法核对选中项" }
        }
        var filter by remember(review.revision) { mutableStateOf("全部") }
        val filters = listOf("全部", "高风险", "争议") + pending.map { review.proposals[it].label }.distinct() +
            pending.map { outlineCategoryLabel(review.proposals[it].result.category) }.distinct()
        Text("《${input.bookTitle}》 · ${input.modelName} · ${review.status}", fontWeight = FontWeight.Bold)
        Text("${input.items.size} 条大纲 · ${input.sources.size} 份资料 · ${pending.size} 组待审 · ${review.conflicts.size} 项争议", fontSize = 13.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            filters.distinct().forEach { item -> FilterChip(filter == item, { filter = item }, label = { Text(item) }) }
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(review.commits.indices.toList()) { i ->
                val key = review.commits[i]
                Text(review.receipts[i])
                if (key in undone) Text("本批已撤销") else TextButton(onClick = {
                    confirm = "撤销本次更新？手动改动过的条目不会被覆盖。" to { service.undo(input.scope.bookId, key) }
                }) { Text("撤销本次更新") }
            }
            if (filter == "全部" || filter == "争议") {
                items(review.decisions) { Text(it, fontSize = 13.sp) }
                itemsIndexed(review.conflicts) { index, conflict ->
                    Text("争议 · 默认保留原文\n${conflict.reason}", color = MaterialTheme.colorScheme.error)
                    EvidenceLinks(conflict.evidence) { evidence = it }
                    input.items.filter { it.id in conflict.candidateIds }.forEach { row ->
                        Text(row.describe("候选"), fontSize = 13.sp)
                        if (!review.discarded && input.editable(row)) TextButton(onClick = {
                            disputeEditor = index to row
                        }) { Text("人工修改 #${row.id}") }
                    }
                    if (!review.discarded) Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton(onClick = { refresh { service.resolve(id, review, index, null) } }) { Text("保留原文") }
                        input.additions.forEach { category ->
                            TextButton(onClick = {
                                disputeEditor = index to OutlineItem(bookId = input.scope.bookId, category = category,
                                    title = "", content = encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to "", "内容" to "")))
                            }) { Text("另建 · ${outlineCategoryLabel(category)}") }
                        }
                    }
                }
            }
            items(pending.filter { i ->
                val p = review.proposals[i]
                filter == "全部" || (filter == "高风险" && p.risk) || filter == p.label || filter == outlineCategoryLabel(p.result.category)
            }, key = { "proposal$it" }) { i ->
                val p = review.proposals[i]
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Choice("${p.label} · ${p.result.title}" + if (p.risk) "（单独确认）" else "", i in selected) { check ->
                            fun toggle() { selected = if (check) selected + i else selected - i; explicit = if (check) explicit + i else explicit - i }
                            if (check && p.risk) confirm = "${p.label}“${p.result.title}”，涉及 ${p.before.size} 个原条目，归档 ${p.archived.size} 条。请核对差异。" to { toggle() }
                            else toggle()
                        }
                        p.before.forEach { row ->
                            Text(row.describe(if (row in p.archived) "将归档" else "原值"), fontSize = 13.sp)
                            if (p.before.size > 1 && row.id != p.result.id) TextButton(onClick = {
                                refresh { service.edit(id, review, i, primary = row.id) }
                            }) { Text("改为保留 #${row.id}（重新合并）") }
                        }
                        if (p.result.archivedTo == null) Text(p.result.describe("建议") + (p.anchor?.let { " · 移至 #$it 后" } ?: ""),
                            color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
                        if (p.warning.isNotEmpty()) Text(p.warning, color = MaterialTheme.colorScheme.error)
                        Text(p.ops.joinToString("；") { it.reason }, fontSize = 13.sp)
                        EvidenceLinks(p.evidence) { evidence = it }
                        Row {
                            if (p.result.archivedTo == null) TextButton(onClick = { editor = i }) { Text("编辑建议") }
                            TextButton(onClick = { refresh { service.edit(id, review, i) } }) { Text("保留原文") }
                        }
                    }
                }
            }
            if (!review.discarded && (pending.isNotEmpty() || review.conflicts.isNotEmpty())) item {
                TextButton(onClick = { confirm = "放弃剩余建议？不会影响已写入的内容。" to { service.edit(id, review, null) } }) { Text("放弃剩余草案") }
            }
        }
        if (pending.isNotEmpty()) {
            if (input.policy != AgentWritePermissionPolicy.ASK_EVERY_TIME && low.isNotEmpty()) {
                Choice("选中全部普通项 (${low.size})", selected.containsAll(low)) {
                    selected = if (it) selected + low else selected - low
                    explicit = explicit intersect selected
                }
            }
            val plan = preview
            if (blocked.isNotEmpty()) Text(blocked, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            val count = plan?.after.orEmpty().count { it.archivedTo != null }
            val affected = plan?.let { it.after.size + it.adds.size } ?: 0
            Button(onClick = {
                if (plan == null) return@Button
                val approval = Approval(review, selected, explicit)
                val direct = selected.flatMap { review.proposals[it].before }.map { it.id }.toSet()
                val reordered = plan.after.filterNot { it.id in direct }
                val detail = buildString {
                    append("本地写入 $affected 条，其中 $count 条移入回收站。写入前将保存独立版本。")
                    if (count > 0) append("\n归档期间将暂停本书局域网同步，避免旧端补回副本。")
                    if (reordered.isNotEmpty()) append("\n同时调整顺序：" + reordered.joinToString { it.title })
                }
                confirm = detail to { service.apply(id, approval, plan) }
            }, enabled = !busy && plan != null, modifier = Modifier.fillMaxWidth()) {
                Text(when {
                    selected.isEmpty() -> "请选择要写入的建议"
                    blocked.isNotEmpty() -> "请先核对选中项"
                    plan == null -> "核对中…"
                    else -> "确认写入 $affected 条 · 归档 $count 条"
                })
            }
        }
        disputeEditor?.let { (index, row) -> ProposalEditor(row, { disputeEditor = null }) { updated ->
            disputeEditor = null; refresh { service.resolve(id, review, index, updated) }
        } }
        editor?.let { index -> ProposalEditor(review.proposals[index].result, { editor = null }) { updated ->
            editor = null; refresh { service.edit(id, review, index, updated) }
        } }
        evidence?.let { key ->
            var source by remember(id, key) { mutableStateOf<Pair<String, String>?>(null) }
            LaunchedEffect(id, key) {
                source = try {
                    if (key.startsWith("o")) "" to input.items.first { it.id == key.drop(1).toLong() }.describe("大纲")
                    else withContext(Dispatchers.IO) {
                        val original = service.sources(id, input)[key.substringAfter('s').substringBefore('.').toInt() - 1]
                        original.stamp.label to original.text
                    }
                } catch (e: CancellationException) { throw e } catch (_: Exception) { "" to "来源已变化或无法读取" }
            }
            val (name, text) = source ?: ("" to "读取中…")
            var start by remember(key, text) { mutableIntStateOf(if (name.isEmpty()) 0 else key.substringAfterLast('p').toInt()) }
            fun boundary(offset: Int): Int {
                val i = offset.coerceIn(0, text.length)
                return if (i > 0 && i < text.length && text[i].isLowSurrogate()) i - 1 else i
            }
            val end = boundary(start + 1500)
            AlertDialog(onDismissRequest = { evidence = null }, title = { Text("证据 $key") },
                text = { key(start) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (name.isNotEmpty()) Text("$name · 第 ${start + 1}–$end 字 / ${text.length}", fontSize = 13.sp)
                        Text(text.substring(start, end))
                    }
                } }, confirmButton = {
                    Row {
                        if (start > 0) TextButton(onClick = { start = boundary(start - 1500) }) { Text("上页") }
                        if (end < text.length) TextButton(onClick = { start = end }) { Text("下页") }
                        TextButton(onClick = { evidence = null }) { Text("返回") }
                    }
                })
        }
    }
    confirm?.let { (detail, apply) -> RevisionConfirmation("核对操作", detail, "确认", { confirm = null }) {
        confirm = null; refresh(apply)
    } }
}

private fun OutlineItem.describe(prefix: String) = buildString {
    append("$prefix · ${outlineCategoryLabel(category)} / $title")
    if (id != 0L) append(" #$id")
    revisionFields().filter { it.first != OUTLINE_HEAD_LABEL }.forEach { append("\n${it.first}：${it.second}") }
}

@Composable
private fun EvidenceLinks(keys: List<String>, open: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        keys.forEach { key -> TextButton(onClick = { open(key) }) { Text("证据 $key") } }
    }
}

@Composable
private fun ProposalEditor(row: OutlineItem, close: () -> Unit, save: (OutlineItem) -> Unit) {
    var title by remember { mutableStateOf(row.title) }
    var fields by remember { mutableStateOf(row.revisionFields().filterNot { it.first == OUTLINE_HEAD_LABEL }) }
    var newField by remember { mutableStateOf("") }
    Sheet("编辑建议 · 保存后需重新审核", close) {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { OutlinedTextField(title, { title = it }, label = { Text("显示标签") }) }
            items(fields.indices.toList()) { i ->
                OutlinedTextField(fields[i].second, { value -> fields = fields.toMutableList().apply { this[i] = fields[i].first to value } },
                    label = { Text(fields[i].first) }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { fields = fields.filterIndexed { index, _ -> index != i } }) { Text("移除此字段") }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newField, { newField = it.take(100) }, Modifier.weight(1f), label = { Text("新字段名") })
                    TextButton(enabled = newField.isNotBlank() && newField.trim() != OUTLINE_HEAD_LABEL, onClick = {
                        fields = fields + (newField.trim() to "")
                        newField = ""
                    }) { Text("添加字段") }
                }
            }
        }
        Button(onClick = { save(row.copy(title = title.trim(), content = encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to title.trim()) + fields))) },
            enabled = title.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("保存建议") }
    }
}
