package com.lianwenqi.app.ui.screens

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.Locale

@Composable
internal fun rememberReaderExcerptActions(): ReaderExcerptActions {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val actions = remember(context) { ReaderExcerptActions(context) }
    DisposableEffect(actions, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) actions.stop()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            actions.stop()
        }
    }
    return actions
}

internal data class DictionaryApp(val component: ComponentName, val label: String)

// Intent.ACTION_DEFINE 从 API 29 起才公开，低版本也沿用同一个 action。
private const val DEFINE = "android.intent.action.DEFINE"

/** 仅在用户点选操作后才把本次选文交给对应的系统服务。 */
internal class ReaderExcerptActions(
    private val context: Context,
    private val queryActivities: (Intent) -> List<ResolveInfo> = {
        context.packageManager.queryIntentActivities(it, PackageManager.MATCH_DEFAULT_ONLY)
    }
) {
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var session = 0
    var speaking by mutableStateOf(false)
        private set

    private fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    // 为 Binder 中的 Intent、剪贴板内容及系统附加数据留出空间。超限不静默截断。
    private inline fun perform(text: String, limit: Int, error: String, action: () -> Unit): Boolean {
        if (text.length > limit) {
            toast("选文太长，请缩短后重试")
            return false
        }
        return try {
            action()
            true
        } catch (_: Exception) {
            toast(error)
            false
        }
    }

    fun copy(text: String): Boolean = perform(text, 128 * 1024, "复制失败，请重试") {
        val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
        clipboard.setPrimaryClip(ClipData.newPlainText("阅读摘录", text))
        if (Build.VERSION.SDK_INT < 33) toast("已复制")
    }

    fun share(text: String): Boolean = perform(text, 64 * 1024, "无法打开系统分享") {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(intent, "分享选文"))
    }

    fun search(text: String): Boolean = perform(text, 4096, "未找到支持网页搜索的应用") {
        context.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text))
    }

    // 查询候选时不带选文。部分系统把 DEFINE 也交给默认搜索应用。
    fun dictionaryApps(): List<DictionaryApp> {
        val searchApps = queryActivities(Intent(Intent.ACTION_WEB_SEARCH)).mapTo(mutableSetOf()) {
            it.activityInfo.packageName
        }
        // 即使系统没有列出网页搜索入口，也排除 Google 搜索和 Google Go。
        searchApps += "com.google.android.googlequicksearchbox"
        searchApps += "com.google.android.apps.searchlite"
        return queryActivities(Intent(DEFINE)).asSequence()
            .map { it.activityInfo }
            .filter { it.exported && it.packageName !in searchApps && it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .map {
                val name = it.applicationInfo.loadLabel(context.packageManager).toString()
                DictionaryApp(ComponentName(it.packageName, it.name), name)
            }.toList()
    }

    fun define(text: String, app: DictionaryApp): Boolean = perform(text, 4096, "无法打开所选字典，请重新选择") {
        context.startActivity(Intent(DEFINE).setComponent(app.component).putExtra(Intent.EXTRA_TEXT, text))
    }

    fun speak(text: String) {
        stop()
        if (text.isBlank()) return
        speaking = true
        val request = session
        try {
            engine = TextToSpeech(context.applicationContext) { status ->
                // 初始化可能在构造完成前回调。停止或重新选文后，丢弃旧请求的回调。
                main.post {
                    if (request != session) return@post
                    val tts = engine
                    if (status != TextToSpeech.SUCCESS || tts == null) {
                        failSpeech()
                    } else {
                        startSpeech(tts, text, request)
                    }
                }
            }
        } catch (_: Exception) {
            failSpeech()
        }
    }

    private fun startSpeech(tts: TextToSpeech, text: String, request: Int) {
        val locale = if (text.any { it in '\u3400'..'\u9fff' }) Locale.SIMPLIFIED_CHINESE else Locale.getDefault()
        var offset = 0
        fun speakNext() {
            if (offset == text.length) return stop()
            var end = minOf(text.length, offset + TextToSpeech.getMaxSpeechInputLength())
            if (end < text.length && text[end].isLowSurrogate() && text[end - 1].isHighSurrogate()) end--
            val chunk = text.substring(offset, end)
            offset = end
            val result = runCatching { tts.speak(chunk, TextToSpeech.QUEUE_ADD, null, end.toString()) }
            if (result.getOrNull() != TextToSpeech.SUCCESS) failSpeech()
        }

        try {
            val voice = tts.voices.orEmpty().filter {
                it.locale.language == locale.language && !it.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
            }.maxByOrNull { it.locale == locale }
            if (voice == null || tts.setVoice(voice) != TextToSpeech.SUCCESS) {
                failSpeech("请在系统中安装可用的离线语音")
                return
            }
            val listener = object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) {
                    main.post { if (request == session && utteranceId == offset.toString()) speakNext() }
                }

                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    main.post { if (request == session) stop() }
                }

                @Deprecated("系统兼容回调")
                override fun onError(utteranceId: String?) {
                    main.post { if (request == session) failSpeech() }
                }
            }
            if (tts.setOnUtteranceProgressListener(listener) == TextToSpeech.SUCCESS) speakNext() else failSpeech()
        } catch (_: Exception) {
            failSpeech()
        }
    }

    private fun failSpeech(message: String = "朗读失败，请检查系统语音引擎") {
        stop()
        toast(message)
    }

    fun stop() {
        session++
        speaking = false
        val tts = engine ?: return
        engine = null
        runCatching { tts.stop() }
        runCatching { tts.shutdown() }
    }
}
