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
            AboutSection("AI 生成内容", "AI 可能编造事实、遗漏细节或生成与已有作品相似的内容。开发者无法保证结果准确、原创、可取得著作权或不侵犯他人权利。请先核实事实、来源和授权，再决定是否采纳、发表或商用。"),
            AboutSection("第三方服务与费用", "第三方接口可能中断、限流、调价或停止服务。自动任务、批量处理和重试可能多次计费。即使取消请求或未收到完整结果，服务商仍可能收费。请核对价格和额度，自行承担你调用或授权调用服务产生的费用。"),
            AboutSection("数据与备份", "误删、同步冲突、批量修改、设备故障或恢复备份可能导致内容丢失或被覆盖。自动保存和同步无法保证恢复。请定期另存重要书稿，并在升级、迁移或批量操作前检查备份能否打开。"),
            AboutSection("使用风险与法律责任", "你自行决定如何使用软件及 AI 输出，并依法承担因自身违法使用、侵权、违规发布或泄露他人信息产生的相应责任。使用 AI 不免除你的审核和合规义务。"),
            AboutSection("开发者的责任范围", "在法律允许的范围内，对仅因用户不当操作、第三方服务异常或其他不可归责于开发者的原因造成的损失，开发者不承担责任。本声明不排除或限制开发者依法不得免除的责任，包括造成人身损害或因故意、重大过失造成财产损失的责任。")
        )
    }
}

internal fun firstUseSummary(platform: AboutPlatform) = listOf(
    AboutSection("内容由你审核", "请遵守法律和平台规则，尊重他人著作权和隐私。AI 可能出错或与他人作品相似。你对自己的输入、采纳、修改、发布和传播行为依法负责。"),
    AboutSection("书稿与联网", when (platform) {
        AboutPlatform.ANDROID -> "书稿保存在本机，系统可能备份。"
        AboutPlatform.WINDOWS -> "书稿以明文保存在本机书库。"
    } + "在线 AI 或自动任务可能把书稿、对话和附件发给所配置的服务商。启动时默认联网检查更新。"),
    AboutSection("费用与风险", "你承担授权调用的费用，重试可能重复计费。请备份重要资料。对仅因用户误操作或第三方故障造成的损失，开发者在法律允许的范围内免责。")
)

private fun privacy(platform: AboutPlatform) = listOf(
    AboutSection("作品与使用约定", "使用炼文炉不会将你对作品享有的权利转让给开发者。请遵守适用的法律法规及服务商、发布平台的规则，仅导入、发送和使用有权处理的资料，不得侵犯他人的著作权、隐私权等合法权益。"),
    AboutSection("你的责任", "请自行审核输入、生成、修改和采纳的内容。发布、传播或商用前，请核实内容合法性、授权范围及适用的 AI 内容标识要求。因你的使用行为引发的侵权、违法或违约后果，由你依法承担相应责任。"),
    AboutSection("本机数据", when (platform) {
        AboutPlatform.ANDROID -> "书稿、聊天记录、附件和设置保存在本机应用目录，供编辑、检索和恢复使用。书库未做整体加密。系统备份或换机迁移可能包含这些数据。请保护设备访问权限，清除应用数据或卸载前先导出重要内容。"
        AboutPlatform.WINDOWS -> "书稿、聊天记录和附件缓存在本机书库中以明文保存，供编辑、检索和恢复使用。请限制书库访问权限，留意所在文件夹的云同步设置。勾选「在此电脑记住密钥」后，程序使用当前 Windows 用户的凭据加密保存该密钥。"
    }),
    AboutSection("在线 AI 与附件", "使用在线生成、分析或自动任务时，软件会根据功能和设置，向配置的模型接口发送提示词，还可能自动附带小说正文、大纲、人物设定、世界观、聊天记录、文风样本、人格资料及附件内容。任务可能分批或连续发送，范围可能超过当前选中的文字。"),
    AboutSection("向量化与检索", when (platform) {
        AboutPlatform.ANDROID -> "使用在线向量服务时，建立记忆、导入文风样本或检索可能自动将文本片段或查询内容发给向量服务商。即使使用本地向量模型，检索命中的片段仍可能随请求发送给在线写作模型。"
        AboutPlatform.WINDOWS -> "使用在线向量服务建立记忆或检索时，所选书稿片段或查询内容会发送给向量服务商。命中的片段还可能随请求发送给写作模型。"
    }),
    AboutSection("第三方如何处理数据", "查询模型列表、测试连接和调用接口会访问配置的地址，可能携带接口密钥。代理或中转服务也可能接触请求内容。数据的保存期限、是否用于训练及删除方式取决于服务商的政策和你的账户设置。请先核实接收方，避免发送敏感或未获授权的资料。"),
    AboutSection("链接、搜索与分享", when (platform) {
        AboutPlatform.ANDROID -> "添加链接附件时就会访问目标网站读取网页，即使你还没发送消息。使用查词、朗读或分享时，所选内容可能交给相应的应用或系统服务。"
        AboutPlatform.WINDOWS -> "发送含链接附件的消息时，软件会尝试访问目标网站读取网页。分享书籍时，导出的文件会放入系统剪贴板。"
    } + "开启模型联网搜索后，服务商可能根据对话内容向搜索服务提交查询。"),
    AboutSection("局域网同步", "开启可见后，同一局域网内的设备可以看到你的设备名称和同步地址。请在可信网络中核对身份指纹。配对后只同步双方共同勾选的内容，厂商配置不含 API 密钥。可关闭可见并清除已授权设备。"),
    AboutSection("检查更新", when (platform) {
        AboutPlatform.ANDROID -> "启动应用或手动检查更新时，应用会访问 GitHub 查询发布信息。检查更新不会上传书稿。"
        AboutPlatform.WINDOWS -> "安装版和便携版默认在启动时访问 GitHub 检查更新，也可手动检查。可在「检查更新」中关闭启动检查。自动下载更新包默认关闭。检查更新不会上传书稿。"
    }),
    AboutSection("删除与备份", "你可以在软件内管理和删除书稿、对话等资料。删书后，聊天历史、备份、已同步或已发送的副本可能仍然保留，请分别清理或联系相应服务商。" + when (platform) {
        AboutPlatform.ANDROID -> "导出的 ZIP 未加密，勾选「系统设置」时可能包含向量接口密钥。请勿公开分享。"
        AboutPlatform.WINDOWS -> "删除书籍后本机可能保留恢复副本，删除会话不会同时清除附件缓存。导出的 ZIP 未加密，请妥善保管。"
    }),
    AboutSection("首次确认", when (platform) {
        AboutPlatform.ANDROID -> "同意记录仅保存在本次安装的本机应用目录。清除应用数据或卸载重装后需重新确认。"
        AboutPlatform.WINDOWS -> "同意记录保存在本机当前 Windows 用户的设置目录，安装版与便携版共用，更换书库无需重新确认。"
    } + "确认协议不会自动开通付费服务。你可以随时在「设置 → 关于软件」查看条款。如有隐私或使用问题，可通过「检查更新」中的作者 QQ 联系开发者，请勿附上密钥或未公开的书稿。")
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
