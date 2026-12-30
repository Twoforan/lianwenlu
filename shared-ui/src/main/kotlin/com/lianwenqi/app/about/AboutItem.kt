package com.lianwenqi.app.about

internal enum class AboutPlatform { ANDROID, WINDOWS }

internal data class AboutSection(val heading: String, val body: String)

/** 两端按声明顺序展示。使用说明和检查更新由各端的原有功能处理。 */
internal enum class AboutItem(val title: String) {
    MANUAL("使用说明"),
    UPDATE("检查更新"),
    PRIVACY("用户隐私与协议"),
    LICENSES("开源许可"),
    DISCLAIMER("免责声明");

    fun sections(platform: AboutPlatform): List<AboutSection> = when (this) {
        MANUAL, UPDATE -> emptyList()
        PRIVACY -> privacy(platform)
        LICENSES -> licenses(platform)
        DISCLAIMER -> listOf(
            AboutSection("AI 生成内容", "AI 可能编造事实、遗漏细节，或生成与已有作品相似的文字。请在写入书稿或公开发表前核对内容和授权。"),
            AboutSection("第三方服务", "模型的可用性、价格和使用限额由服务商决定。批量处理或重试可能产生额外费用，请先确认计费方式。"),
            AboutSection("数据与备份", "自动保存和同步无法保证找回被覆盖或删除的内容。批量修改、同步、恢复或升级前，请将重要书稿另存到安全位置，并确认副本可以打开。")
        )
    }
}

private fun privacy(platform: AboutPlatform) = listOf(
    AboutSection("本机数据", when (platform) {
        AboutPlatform.ANDROID -> "书稿、对话和设置保存在本机。根据设备设置，系统备份或换机迁移可能包含这些数据。清除应用数据或卸载前，请先导出重要内容。"
        AboutPlatform.WINDOWS -> "书稿、对话和附件缓存在本机书库中以明文保存。请限制他人访问书库。勾选「在此电脑记住密钥」后，程序会使用当前 Windows 用户的凭据加密保存该密钥。"
    }),
    AboutSection("在线 AI 与附件", "使用在线模型时，应用会按功能和设置将提示词、对话历史、附件内容、书稿片段或文风样本发送给所选服务商。在线向量化也会发送待处理的文本。读取链接附件时会访问目标网站。请在发送前核对资料和服务商的隐私政策。"),
    AboutSection("局域网同步", "开启可见后，同一局域网内的设备可以看到你的设备名称和同步地址。请在可信网络中核对身份指纹。配对后只同步双方共同勾选的内容，厂商配置不含 API 密钥。可关闭可见并清除已授权设备。"),
    AboutSection("检查更新", when (platform) {
        AboutPlatform.ANDROID -> "启动应用或手动检查更新时，应用会访问 GitHub 查询发布信息。检查更新不会上传书稿。"
        AboutPlatform.WINDOWS -> "安装版和便携版默认在启动时访问 GitHub 检查更新，也可手动检查。可在「检查更新」中关闭启动检查。自动下载更新包默认关闭。检查更新不会上传书稿。"
    }),
    AboutSection("使用约定", "请仅导入、发送和分享你有权使用的内容，尊重他人的隐私与著作权。使用第三方服务时请遵守其使用条款。导出或分享后，请妥善保管副本和备份文件。")
)

private fun licenses(platform: AboutPlatform) = buildList {
    add(AboutSection("炼文炉", "项目根目录的 LICENSE 采用 MIT 许可。转载或分发时请保留版权和许可声明。第三方组件各自适用其许可。\n\nhttps://github.com/Twoforan/lianwenlu"))
    when (platform) {
        AboutPlatform.ANDROID -> {
            add(AboutSection("Android 主要组件", "Kotlin、kotlinx、AndroidX（含 Jetpack Compose、Room 和 WorkManager）、OkHttp、Coil 和 Material Icons 采用 Apache License 2.0。jsoup 和 llama.cpp 采用 MIT 许可。"))
            add(AboutSection("阅读器翻页", "部分翻页代码改编自 HapeLee 和贡献者的 Legado with MD3，采用 GPL-3.0。iOS 和 Google 翻页几何代码另附 MIT 许可。原项目声明及许可见应用资源中的 legado/NOTICE.txt 和 legado/LICENSE.txt。"))
            add(AboutSection("内置字体", "Long Cang 和 Noto Serif SC 采用 SIL Open Font License 1.1。"))
        }
        AboutPlatform.WINDOWS -> {
            add(AboutSection("Windows 主要组件", "Kotlin、kotlinx 和 FlatLaf 采用 Apache License 2.0。JNA 和 JNA Platform 提供 LGPL 2.1 或 Apache License 2.0 双许可。"))
            add(AboutSection("内置字体", "Noto Serif SC 采用 SIL Open Font License 1.1。"))
        }
    }
    add(AboutSection("MIT License", MIT_LICENSE))
}

private const val MIT_LICENSE = """Copyright (c) 2026 炼文炉

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE."""
