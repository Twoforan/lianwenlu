package com.lianwenqi.app.ui.screens

import android.content.res.AssetManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.DictionaryEntry
import com.lianwenqi.app.data.ReaderDictionary
import com.lianwenqi.app.data.ReaderDictionarySimplifier
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.ui.components.revealOnIme
import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.uiBorderStroke
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun ReaderDictionaryDialog(
    selection: String,
    actions: ReaderExcerptActions,
    onDismiss: () -> Unit,
    onLeaveReader: () -> Unit
) {
    val colors = readerChromeColors()
    val assets = LocalContext.current.assets
    var conversion by remember(assets) { mutableStateOf<Result<ReaderDictionarySimplifier>?>(null) }
    LaunchedEffect(assets) {
        conversion = readDictionary {
            ReaderDictionarySimplifier { assets.open(ReaderDictionary.SIMPLIFIED_MAP_ASSET, AssetManager.ACCESS_STREAMING) }
        }
    }
    val simplifier = conversion?.getOrNull()
    val dictionary = remember(assets) {
        ReaderDictionary(open = { assets.open(ReaderDictionary.ASSET, AssetManager.ACCESS_RANDOM) })
    }
    // 保留输入法的原始编辑串，避免分次键入时把“乾清宫”提前改成“干清宫”。
    var input by remember(selection) { mutableStateOf(ReaderDictionary.term(selection)) }
    var edited by remember(selection) { mutableStateOf(false) }
    val term = remember(input, simplifier) { input?.let { ReaderDictionary.term(it) }?.let { simplifier?.simplify(it) } }
    val display = remember(simplifier) {
        VisualTransformation { source -> simplifiedText(source, simplifier) }
    }
    val characters = remember(term) { ReaderDictionary.characters(term.orEmpty()) }
    var single by remember(input) { mutableStateOf<String?>(null) }
    val query = single ?: term.orEmpty()
    var result by remember(query) { mutableStateOf<Result<DictionaryEntry?>?>(null) }
    var info by remember { mutableStateOf(false) }
    var choosingApp by remember(query) { mutableStateOf(false) }
    LaunchedEffect(query, dictionary) {
        if (query.isEmpty()) return@LaunchedEffect
        if (edited && single == null) delay(150)
        result = readDictionary { dictionary.lookup(query) }
    }
    CenteredDialog(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 16.dp)) {
        val focus = LocalFocusManager.current
        Surface(
            modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth().heightIn(max = 580.dp)
                .testTag("reader-dictionary").semantics { paneTitle = "离线字典" }.dialogContentTouchShield(),
            shape = RoundedCornerShape(20.dp), color = overlayColor(colors.surface), contentColor = colors.text,
            border = uiBorderStroke(1.dp, colors.divider), shadowElevation = 8.dp
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(21.dp), tint = colors.accent)
                    Text("离线字典", Modifier.weight(1f).padding(start = 8.dp), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    IconButton(onClick = { focus.clearFocus(); info = true }) {
                        Icon(Icons.Outlined.Info, "词库来源", Modifier.size(20.dp), tint = colors.secondary)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "关闭字典", Modifier.size(22.dp)) }
                }
                val scroll = rememberScrollState()
                LaunchedEffect(query) { scroll.scrollTo(0) }
                Column(Modifier.weight(1f, fill = false).verticalScroll(scroll).padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    BasicTextField(
                        value = if (simplifier == null) "" else input.orEmpty(),
                        enabled = simplifier != null,
                        visualTransformation = display,
                        onValueChange = {
                            // 超大粘贴不进入排版和转换，也不截断后发送给其他应用。
                            input = if (it.length <= ReaderDictionary.MAX_LENGTH * 2) it else ReaderDictionary.term(it)
                            edited = true
                        },
                        modifier = Modifier.fillMaxWidth().revealOnIme().testTag("reader-dictionary-input")
                            .semantics { contentDescription = "查询字词" },
                        textStyle = TextStyle(fontSize = 16.sp, color = colors.text), singleLine = true,
                        cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                        decorationBox = { inner ->
                            Row(Modifier.fillMaxWidth().background(colors.secondary.copy(alpha = .08f), RoundedCornerShape(12.dp))
                                .heightIn(min = 48.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = colors.secondary)
                                Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                    if (input.isNullOrEmpty()) Text("输入要查的字词", color = colors.secondary, fontSize = 15.sp)
                                    inner()
                                }
                                if (!input.isNullOrEmpty()) IconButton(onClick = { input = ""; edited = true }) {
                                    Icon(Icons.Outlined.Cancel, "清空查询", Modifier.size(18.dp), tint = colors.secondary)
                                }
                            }
                        }
                    )
                    if (characters.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (item in listOf(null) + characters) {
                                val active = item == single
                                val tint = if (active) colors.accent else colors.secondary
                                Box(Modifier.clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = if (active) .13f else .06f))
                                    .selectable(active, role = Role.Tab, onClick = { single = item; focus.clearFocus() })
                                    .widthIn(min = 48.dp).heightIn(min = 48.dp).padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center) {
                                    Text(item ?: "整词", color = tint, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                    val loaded = result
                    val entry = loaded?.getOrNull()
                    val message = when {
                        conversion == null -> "正在查词…"
                        conversion?.isFailure == true -> "离线词库读取失败，请重新打开字典。"
                        term == null -> "最多查 ${ReaderDictionary.MAX_LENGTH} 个字，请输入短一些的字词。"
                        query.isEmpty() -> "请输入要查的字词。"
                        loaded == null -> "正在查词…"
                        loaded.isFailure -> "离线词库读取失败，请重新打开字典。"
                        entry == null -> if (characters.isEmpty() || single != null) "离线字典暂未收录这个字词。" else "未收录这个词，点上方的单字可分别查询。"
                        else -> null
                    }
                    if (message != null) {
                        Text(message, Modifier.padding(vertical = 12.dp), color = colors.secondary, fontSize = 14.sp)
                    } else if (entry != null) {
                        DictionaryDefinition(query, entry)
                    }
                }
                HorizontalDivider(color = colors.divider)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(enabled = query.isNotEmpty(), onClick = { focus.clearFocus(); choosingApp = true }) {
                        Text("系统字典")
                    }
                    TextButton(enabled = query.isNotEmpty(), onClick = { if (actions.search(query)) onLeaveReader() }) {
                        Text("网页搜索")
                    }
                }
            }
        }
    }
    if (info) DictionarySources(result?.getOrNull()) { info = false }
    if (choosingApp) {
        DictionaryAppPicker(query, actions, onDismiss = { choosingApp = false }) { app ->
            choosingApp = false
            if (actions.define(query, app)) onLeaveReader()
        }
    }
}

@Composable
private fun DictionaryAppPicker(
    query: String,
    actions: ReaderExcerptActions,
    onDismiss: () -> Unit,
    onPick: (DictionaryApp) -> Unit
) {
    val colors = readerChromeColors()
    var result by remember(actions) { mutableStateOf<Result<List<DictionaryApp>>?>(null) }
    LaunchedEffect(actions) { result = readDictionary { actions.dictionaryApps() } }
    val apps = result?.getOrNull().orEmpty()
    CenteredDialog(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 20.dp)) {
        Surface(Modifier.widthIn(max = 400.dp).fillMaxWidth().dialogContentTouchShield(),
            shape = RoundedCornerShape(18.dp), color = overlayColor(colors.surface), contentColor = colors.text) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("选择字典应用", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                val message = when {
                    result == null -> "正在查找字典应用…"
                    result?.isFailure == true -> "无法获取字典应用列表，请稍后重试。"
                    apps.isEmpty() -> "未找到支持查词的字典应用。你可以继续使用离线字典。"
                    else -> "将“$query”发送给所选应用。"
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Text(message, color = colors.secondary, fontSize = 14.sp, lineHeight = 22.sp)
                    for (app in apps) {
                        Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(app) }
                            .padding(vertical = 10.dp)) {
                            Text(app.label, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(app.component.packageName, color = colors.secondary, fontSize = 12.sp)
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("返回离线字典") }
            }
        }
    }
}

private suspend fun <T> readDictionary(read: () -> T): Result<T> = try {
    Result.success(withContext(Dispatchers.IO) { read() })
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Result.failure(error)
}

// 简化表逐字对应，但扩展区汉字转简前后占用的 UTF-16 长度可能不同。
private fun simplifiedText(source: AnnotatedString, simplifier: ReaderDictionarySimplifier?): TransformedText {
    val original = source.text
    val simplified = simplifier?.simplify(original) ?: original
    if (original == simplified) return TransformedText(source, OffsetMapping.Identity)
    val offsets = object : OffsetMapping {
        override fun originalToTransformed(offset: Int) =
            simplified.offsetByCodePoints(0, original.codePointCount(0, offset))
        override fun transformedToOriginal(offset: Int) =
            original.offsetByCodePoints(0, simplified.codePointCount(0, offset))
    }
    return TransformedText(AnnotatedString(simplified), offsets)
}

@Composable
private fun DictionaryDefinition(query: String, entry: DictionaryEntry) {
    val colors = readerChromeColors()
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("reader-dictionary-result"),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(query, Modifier.weight(1f), fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold)
            entry.strokes?.let { Text("$it 画", color = colors.secondary, fontSize = 13.sp) }
        }
        if (entry.pinyin.isNotEmpty()) {
            Text(entry.pinyin.joinToString("  ·  "), color = colors.accent, fontSize = 16.sp, lineHeight = 23.sp)
        }
        if (entry.glosses.isEmpty()) {
            Text("暂未收录中文释义。", color = colors.secondary, fontSize = 14.sp)
        }
        entry.glosses.forEachIndexed { index, definition ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (entry.glosses.size > 1) Text((index + 1).toString(), Modifier.widthIn(min = 18.dp),
                    color = colors.accent, fontSize = 14.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium)
                Text(definition, fontSize = 16.sp, lineHeight = 24.sp)
            }
        }
    }
}

@Composable
private fun DictionarySources(entry: DictionaryEntry?, onDismiss: () -> Unit) {
    val colors = readerChromeColors()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    fun open(url: String) {
        try {
            uriHandler.openUri(url)
        } catch (_: Exception) {
            Toast.makeText(context, "无法打开网页", Toast.LENGTH_SHORT).show()
        }
    }
    CenteredDialog(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 20.dp)) {
        Surface(Modifier.widthIn(max = 400.dp).fillMaxWidth().dialogContentTouchShield(),
            shape = RoundedCornerShape(18.dp), color = overlayColor(colors.surface), contentColor = colors.text) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("词库来源", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (entry?.supplemental == true) {
                    Text("这条释义由炼文炉补充。", color = colors.accent, fontSize = 14.sp)
                }
                Text("中文维基词典贡献者提供的词条经 Kaikki 提取、筛选、简化和合并，改编词库按 CC BY-SA 4.0 共享。单字读音和笔画由 Unicode Unihan 补充，简繁转换使用 OpenCC 词表。",
                    fontSize = 14.sp, lineHeight = 22.sp)
                Text("离线查词不联网。选择字典应用、点网页搜索或打开下方链接时，才会跳转到其他应用。",
                    color = colors.secondary, fontSize = 13.sp, lineHeight = 20.sp)
                val sources = entry?.sources.orEmpty()
                sources.forEachIndexed { index, source ->
                    TextButton(onClick = { open("https://zh.wiktionary.org/zh-hans/" + Uri.encode(source)) }) {
                        Text(if (sources.size == 1) "查看词条原文" else "查看词条原文 " + (index + 1))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { open("https://creativecommons.org/licenses/by-sa/4.0/deed.zh-hans") }) { Text("CC BY-SA 4.0") }
                    TextButton(onClick = onDismiss) { Text("知道了") }
                }
            }
        }
    }
}
