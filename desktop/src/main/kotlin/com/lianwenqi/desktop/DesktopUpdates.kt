package com.lianwenqi.desktop

import java.awt.Component
import java.awt.Desktop
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import javax.swing.JOptionPane
import javax.swing.SwingWorker
import kotlinx.serialization.json.*

internal object DesktopUpdates {
    val current = requireNotNull(javaClass.getResourceAsStream("/desktop-version.txt"))
        .bufferedReader().use { it.readText().trim() }
    private val page = URI.create("https://github.com/Twoforan/lianwenlu/releases/latest")
    private val asset = Regex("""Lianwenlu-(\d+\.\d+\.\d+)-Windows\.(zip|exe)""")
    private var checking = false

    private fun parts(version: String) = version.split('.').map(String::toInt)
    private val order = compareBy<String>({ parts(it)[0] }, { parts(it)[1] }, { parts(it)[2] })

    // The release tag follows Android. Only desktop artifacts carry the Windows version.
    fun latest(body: String): String = Json.parseToJsonElement(body).jsonObject.getValue("assets")
        .jsonArray.mapNotNull { asset.matchEntire(it.jsonObject.getValue("name").jsonPrimitive.content)?.groupValues?.get(1) }
        .maxWithOrNull(order) ?: error("没有找到 Windows 安装包")

    fun newer(remote: String, local: String = current) = order.compare(remote, local) > 0

    fun check(parent: Component) {
        if (checking) {
            JOptionPane.showMessageDialog(parent, "正在检查更新，请稍候。")
            return
        }
        val progress = JOptionPane("正在检查 Windows 更新…", JOptionPane.INFORMATION_MESSAGE,
            JOptionPane.DEFAULT_OPTION, null, arrayOf("隐藏")).createDialog(parent, "检查更新")
        progress.isModal = false
        progress.isVisible = true
        checking = true
        object : SwingWorker<String, Unit>() {
            override fun doInBackground(): String {
                val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()
                val request = HttpRequest.newBuilder(URI.create("https://api.github.com/repos/Twoforan/lianwenlu/releases/latest"))
                    .header("User-Agent", "Lianwenlu-Windows/$current").timeout(Duration.ofSeconds(15)).build()
                val response = client.send(request, HttpResponse.BodyHandlers.ofString())
                require(response.statusCode() == 200)
                return latest(response.body())
            }

            override fun done() {
                progress.dispose()
                checking = false
                if (!parent.isShowing) return
                val remote = runCatching { get().also { parts(it) } }.getOrNull()
                if (remote != null && !newer(remote)) {
                    JOptionPane.showMessageDialog(parent, "Windows $current 已是最新版本。")
                    return
                }
                val message = if (remote == null) "无法获取 Windows 版本，请检查网络或稍后重试。"
                    else "发现 Windows $remote（当前 $current）。更新前请退出程序并备份 LianwenluData。"
                if (JOptionPane.showConfirmDialog(parent, "$message\n打开 GitHub 发布页？", "检查更新",
                        JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                    runCatching { Desktop.getDesktop().browse(page) }.onFailure {
                        JOptionPane.showInputDialog(parent, "请复制地址到浏览器打开", page.toString())
                    }
                }
            }
        }.execute()
    }
}
