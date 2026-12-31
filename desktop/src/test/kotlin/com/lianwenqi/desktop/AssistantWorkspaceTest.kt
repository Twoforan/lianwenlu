package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.DraftVolume
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.http.HttpClient
import java.nio.file.Files
import java.awt.Component
import java.awt.Container
import java.awt.Dimension
import javax.swing.JTree
import javax.swing.SwingUtilities
import javax.swing.text.JTextComponent
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AssistantWorkspaceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun assistantPickersShareFilesAndKeepFilteredSelectionsAcrossTabs() = SwingUtilities.invokeAndWait {
        setupUi()
        val root = temp.newFolder().toPath()
        Library.open(root).use { library ->
            val v = DraftVolume(title = "第一卷 · 风起长安")
            val next = DraftVolume(title = "第二卷 · 雪落关山", order = 1)
            val a = DraftChapter(title = "第一章  雨夜来客", volumeId = v.id, summary = "旧事重提")
            val b = DraftChapter(title = "第二章  细雨中的一封来信", volumeId = v.id, content = "重逢", order = 1)
            val other = DraftChapter(title = "第三章  归途", volumeId = next.id)
            val free = DraftChapter(title = "尾声")
            val pinned = DraftOutline(title = "主线发展", pinned = true, content = "长安初遇，旧案重启。")
            val normal = DraftOutline(title = "城南旧事", content = "线索在第二卷揭晓。")
            val person = DraftOutline(title = "沈知远", category = "CHARACTER", content = "身份不明的旅人")
            val book = BookDraft(title = "长安夜雨", volumes = listOf(v, next), chapters = listOf(a, b, other, free),
                outlines = listOf(pinned, normal, person))
            library.save(book)
            val editor = EditorPanel {}.apply { libraryRoot = root; open(book) }
            val panel = AssistantPanel(editor, SessionModel(root), library.shelfData,
                binding = { ShelfMeta(volumeSummaries = mapOf(v.id to "前情")) })
            val tabs = panel.descendants().filterIsInstance<StudioTabs>().first()
            fun pick(name: String) = panel.descendants().filterIsInstance<StudioCheckRow>().single { it.toolTipText == name }
            fun button(title: String) = panel.descendants().filterIsInstance<StudioButton>().single { it.text == title }
            fun search() = panel.descendants().filterIsInstance<JTextComponent>().single { it.name == "assistant.search" }
            fun saved() = AssistantStore(root, book.id).load().context
            fun layoutAt(width: Int) {
                panel.size = Dimension(width, 660)
                repeat(3) { panel.doLayout(); panel.descendants().filterIsInstance<Container>().forEach { it.doLayout() } }
            }
            fun openTab(index: Int) {
                layoutAt(360)
                tabs.dispatchEvent(java.awt.event.MouseEvent(tabs, java.awt.event.MouseEvent.MOUSE_CLICKED,
                    0L, 0, tabs.width * (2 * index + 1) / 8, 12, 1, false))
                for (width in listOf(360, 456)) {
                    layoutAt(width)
                    val files = button("查看文件清单")
                    assertTrue(files.width >= files.preferredSize.width)
                    assertTrue(panel.descendants().filterIsInstance<StudioCheckRow>().all { it.width >= 16 })
                    val picker = panel.descendants().filterIsInstance<AssistantPicker>().single()
                    assertEquals(palette.page, picker.background)
                    assertTrue(SwingUtilities.convertRectangle(files.parent, files.bounds, panel)
                        .let { java.awt.Rectangle(panel.size).contains(it) })
                }
            }
            openTab(1)
            fun column(tip: String) = SwingUtilities.convertPoint(pick(tip), 0, 0, panel).x
            assertEquals(column("${v.title} · 梗概"), column("${a.title} · 梗概"))
            pick("${v.title} · 梗概").doClick(0)
            pick("选择所有已填写的卷梗概").doClick(0)
            assertEquals(setOf(a.id, b.id), saved().summaries)
            assertEquals(setOf(v.id), saved().volumeSummaries)
            button(v.title).doClick(0)
            search().text = "重逢"
            pick("${b.title} · 正文").doClick(0)
            assertEquals(setOf(a.id, b.id), saved().contents)
            openTab(2)
            button("普通大纲").doClick(0)
            search().text = "线索"
            pick("全选当前结果").doClick(0)
            assertEquals(setOf(pinned.id, normal.id), saved().outlines)
            search().text = ""
            pick("选择故事大纲").doClick(0)
            assertEquals(setOf(pinned.id), saved().outlines)
            pick("全选当前结果").doClick(0)
            setupUi(true)
            try {
                panel.refreshTheme()
                openTab(2)
                openTab(1)
            } finally {
                setupUi()
            }
            assertEquals("重逢", search().text)
            assertTrue(pick("${b.title} · 正文").isSelected)
            search().text = ""
            pick("全选全书章节的梗概和正文").doClick(0)
            assertEquals(book.chapters.map { it.id }.toSet(), saved().contents)
            pick("全选全书章节的梗概和正文").doClick(0)
            assertEquals(AssistantContext(outlines = book.outlines.map { it.id }.toSet(), volumeSummaries = setOf(v.id)), saved())
        }
    }

    @Test fun fileListCombinesChapterPartsAndKeepsTheTextPreviewSeparate() = SwingUtilities.invokeAndWait {
        setupUi()
        val v = DraftVolume(title = "第一卷 · 风起长安")
        val a = DraftChapter(title = "第一章  雨夜来客", volumeId = v.id)
        val b = DraftChapter(title = "第二章  归来", volumeId = v.id)
        val outline = DraftOutline(title = "主线发展")
        val book = BookDraft(title = "长安夜雨", volumes = listOf(v), chapters = listOf(a, b), outlines = listOf(outline))
        val selected = AssistantContext(setOf(a.id, b.id), setOf(a.id), setOf(outline.id), setOf(v.id))
        val files = selected.files(book, ShelfMeta(volumeSummaries = mapOf(v.id to "前情")))
        assertEquals(listOf("卷梗概", "梗概 + 正文", "章节梗概", "大纲"), files.map { it.kind })
        assertEquals(3, selected.files(book, ShelfMeta()).size)
        var copied = ""
        var previews = 0
        val sheet = assistantFileList(files, { previews++; "完整上下文" }) { copied = it }
        fun click(text: String) = sheet.descendants().filterIsInstance<StudioButton>().single { it.text == text }.doClick(0)
        click("复制")
        val manifest = copied
        assertEquals(4, manifest.lines().size)
        assertEquals(0, previews)
        click("查看TXT")
        click("复制")
        assertEquals("完整上下文", copied)
        click("返回清单")
        click("复制")
        assertEquals(manifest, copied)
    }

    @Test fun shortAssistantKeepsConversationAndInputUsableAndRestoresChapterGroups() = SwingUtilities.invokeAndWait {
        setupUi()
        val root = temp.newFolder().toPath()
        Library.open(root).use { library ->
            val chapter = DraftChapter(title = "第一章", content = "正文")
            val book = BookDraft(title = "书", chapters = listOf(chapter))
            library.save(book)
            val store = AssistantStore(root, book.id)
            val saved = store.load()
            val first = saved.sessions.first().copy(turns = listOf(AssistantTurn(chapterId = chapter.id,
                chapterTitle = chapter.title, prompt = "问题", variants = listOf("回答"))))
            store.save(saved.copy(sessions = listOf(first), expandedGroups = setOf(chapter.id),
                prompts = mapOf("多行预览" to "第一行\n第二行\n第三行\n第四行"),
                context = AssistantContext(summaries = setOf(chapter.id))))
            val editor = EditorPanel {}.apply { libraryRoot = root; open(book) }
            val panel = AssistantPanel(editor, SessionModel(root), library.shelfData)
            panel.size = Dimension(360, 526)
            repeat(3) { panel.doLayout(); panel.descendants().filterIsInstance<Container>().forEach { it.doLayout() } }
            val prompt = panel.descendants().filterIsInstance<JTextComponent>().single { it.name == "assistant.prompt" }
            val answer = panel.descendants().single { it.name == "assistant.answer.${first.turns.first().id}" }
            val quick = panel.descendants().filterIsInstance<StudioButton>().single { it.name == "assistant.quickPrompts" }
            assertEquals("快捷提示词", quick.toolTipText)
            assertEquals("bolt", quick.iconName)
            val row = quick.parent
            for (w in listOf(260, 349, 350, 390, 399, 400, 620)) {
                row.setSize(w, 40)
                row.doLayout()
                val buttons = row.components.filterIsInstance<StudioButton>()
                assertEquals(6, buttons.size)
                for (button in buttons) {
                    assertTrue(java.awt.Rectangle(row.size).contains(button.bounds))
                    assertFalse(buttons.any { it !== button && it.bounds.intersects(button.bounds) })
                }
            }
            val body = row.components.single { it.name == "assistant.body" }
            var closed = false
            AssistantModelProfiles(root).write(ProfileCatalog(templates = listOf(
                AiTemplate(TemplateType.QUICK, "自定名称", "自定内容"))))
            val popup = panel.quickPromptContent { closed = true }
            val buttons = popup.descendants().filterIsInstance<StudioButton>().toList()
            assertEquals(2, buttons.count { it.text == "插入" })
            assertTrue(buttons.any { it.text == "自定名称" })
            assertFalse(buttons.any { it.text.startsWith("库 · ") || it.text == "续写正文" })
            assertTrue(popup.preferredSize.height >= 400)
            assertTrue(popup.preferredSize.width >= 480)
            val toggle = popup.descendants().filterIsInstance<StudioButton>().single { it.text == "多行预览" }
            val card = toggle.parent.parent as WidthAware
            val collapsed = card.heightFor(420)
            toggle.doClick(0)
            assertEquals(collapsed + 40, card.heightFor(420))
            toggle.doClick(0)
            assertEquals(collapsed, card.heightFor(420))
            val save = popup.descendants().filterIsInstance<StudioButton>().single { it.text == "保存输入为提示词" }
            save.setSize(176, 32)
            save.isEnabled = true
            for (target in listOf(body, save)) for (scale in listOf(1.0, 1.25, 1.5, 1.75, 2.0)) {
                val image = java.awt.image.BufferedImage(400, 100, java.awt.image.BufferedImage.TYPE_INT_ARGB)
                val g = image.createGraphics()
                g.scale(scale, scale)
                g.clipRect(0, 0, target.width, target.height)
                target.paint(g)
                g.dispose()
                val y = (target.height * scale / 2).toInt()
                val fill = image.getRGB((8 * scale).toInt(), y)
                assertTrue("Left edge at $scale", (0 until 9)
                    .any { x -> val pixel = image.getRGB(x, y); pixel != fill && pixel ushr 24 == 255 })
                assertTrue("Right edge at $scale", ((target.width * scale).toInt() - 9 until (target.width * scale).toInt())
                    .any { x -> val pixel = image.getRGB(x, y); pixel != fill && pixel ushr 24 == 255 })
            }
            assertTrue(prompt.height >= 40)
            assertTrue(answer.height > 0)
            assertTrue(panel.descendants().all { it.width >= 0 && it.height >= 0 })
            popup.descendants().filterIsInstance<StudioButton>().single { it.text == "自定名称" }.doClick(0)
            assertFalse(closed)
            popup.descendants().filterIsInstance<StudioButton>().first { it.text == "插入" }.doClick(0)
            assertTrue(closed)
            assertTrue(prompt.text.startsWith("第一行"))
            val tabs = panel.descendants().filterIsInstance<StudioTabs>().first()
            tabs.dispatchEvent(java.awt.event.MouseEvent(tabs, java.awt.event.MouseEvent.MOUSE_CLICKED,
                0L, 0, tabs.width - 4, 12, 1, false))
            val switches = panel.descendants().filterIsInstance<javax.swing.JToggleButton>().associateBy { it.text }
            assertEquals(setOf("流式输出", "防截断", "生成正文时同时生成梗概", "尾部衔接"), switches.keys)
            val fields = panel.descendants().filterIsInstance<javax.swing.JSpinner>().associateBy { it.name }
            assertEquals(setOf("衔接段数", "每轮文风抽样条数", "记忆检索条数", "梗概字数下限", "梗概字数上限",
                "正文字数下限", "正文字数上限"), fields.keys)
            val tail = fields.getValue("衔接段数")
            assertFalse(tail.parent.isVisible)
            switches.getValue("尾部衔接").doClick(0)
            assertTrue(tail.parent.isVisible)
            tail.value = 4
            fields.getValue("记忆检索条数").value = 9
            fields.getValue("每轮文风抽样条数").value = 0
            switches.getValue("生成正文时同时生成梗概").doClick(0)
            assertFalse(panel.descendants().filterIsInstance<StudioButton>().any { it.text == "保存输入为提示词" })
            panel.descendants().filterIsInstance<StudioButton>().single { it.name == "assistant.saveGeneration" }.doClick(0)
            assertEquals(0, tabs.activeIndex)
            val context = AssistantStore(root, book.id).load().context
            assertEquals(setOf(chapter.id), context.summaries)
            assertTrue(context.tailEnabled)
            assertEquals(4, context.tailParagraphs)
            val reopened = SessionModel(root)
            assertEquals(9, reopened.memoryLimit)
            assertEquals(0, reopened.styleSampleLimit)
            assertTrue(reopened.automaticSummary)
        }
    }

    private fun Container.descendants(): Sequence<Component> = sequence {
        for (child in components) { yield(child); if (child is Container) yieldAll(child.descendants()) }
    }

    @Test fun generationSettingsPreserveLegacyTailAndValidateWordRanges() = SwingUtilities.invokeAndWait {
        setupUi()
        val old = Json.decodeFromString<AssistantContext>("""{"tailParagraphs":5}""")
        assertTrue(old.tailEnabled)
        assertFalse(Json.decodeFromString<AssistantContext>("""{"tailParagraphs":0}""").tailEnabled)
        val config = SessionModel().apply { temperature = 1.2; maxTokens = 2048 }
        val form = GenerationSettingsForm(config, old)
        form.addShortcuts({}, {}, {})
        val page = form.page {}
        val switches = page.descendants().filterIsInstance<javax.swing.JToggleButton>().associateBy { it.text }
        val fields = page.descendants().filterIsInstance<javax.swing.JSpinner>().associateBy { it.name }
        assertTrue(switches.getValue("尾部衔接").isSelected)
        assertEquals(6, fields.getValue("记忆检索条数").value)
        for (w in listOf(360, 456, 900)) {
            page.size = Dimension(w, 960)
            repeat(3) { page.doLayout(); page.descendants().filterIsInstance<Container>().forEach { it.doLayout() } }
            for (field in fields.values) assertTrue(field.width >= 90)
            val image = java.awt.image.BufferedImage(w, page.height, java.awt.image.BufferedImage.TYPE_INT_RGB)
            val g = image.createGraphics()
            page.printAll(g)
            g.dispose()
            javax.imageio.ImageIO.write(image, "png", java.io.File("build/generation-settings-$w.png"))
        }
        switches.getValue("尾部衔接").doClick(0)
        fields.getValue("梗概字数下限").value = 700
        assertThrows(IllegalArgumentException::class.java) { form.save(old) }
        assertEquals(0, config.summaryMinWords)
        fields.getValue("梗概字数上限").value = 0
        val saved = form.save(old)
        assertFalse(saved.tailEnabled)
        assertEquals(5, saved.tailParagraphs)
        assertEquals(700, config.summaryMinWords)
        assertEquals(1.2, config.temperature, 0.0)
        assertEquals(2048, config.maxTokens)
    }

    @Test fun modelPreferencesPersistWithoutSecretsAndExternalChangesArePreserved() {
        val root = temp.newFolder().toPath()
        val model = SessionModel(root).apply {
            name = "本机模型"; base = "http://127.0.0.1:8000/v1"; key = "generation-private-secret"
            embeddingModel = "向量模型"; embeddingKey = "embedding-private-secret"; styleSampleLimit = 7
            streaming = false; automaticSummary = false
        }
        model.persist()
        val content = Files.readString(root.resolve("model-settings.json"))
        assertFalse(content.contains("generation-private-secret"))
        assertFalse(content.contains("embedding-private-secret"))
        val reopened = SessionModel(root)
        assertEquals(model.name, reopened.name)
        assertEquals(model.base, reopened.base)
        assertEquals("", reopened.key)
        assertEquals("", reopened.embeddingKey)
        assertEquals(7, reopened.styleSampleLimit)
        assertFalse(reopened.streaming)
        assertFalse(reopened.automaticSummary)
        val changed = content.replace("本机模型", "外部模型")
        Files.writeString(root.resolve("model-settings.json"), changed)
        assertThrows(IllegalArgumentException::class.java) { model.persist() }
        assertEquals(changed, Files.readString(root.resolve("model-settings.json")))
    }

    @Test fun styleSamplesUseValidSummaryTagsAndKeepUnrelatedProfilesOutOfPrompt() {
        val root = temp.newFolder().toPath()
        val store = AssistantStyles(root)
        store.load()
        store.save(StyleSampleLibrary(tags = listOf("全局标签"), samples = listOf(
            StyleSample(profile = "悬疑", title = "紧张", text = "紧张样本正文", tags = listOf("紧张")),
            StyleSample(profile = "悬疑", title = "闲适", text = "闲适样本正文", tags = listOf("闲适")),
            StyleSample(profile = "童话", title = "紧张", text = "其他文风不得发送", tags = listOf("紧张")))))
        val chapter = DraftChapter(title = "章", summary = "雾里有人。")
        val segment = summaryTagSegments(chapter.summary).single()
        val entries = replaceSummaryTagSelection(chapter.id, chapter.summary, emptyList(), segment, listOf("紧张"))
        val prompt = styleSampleContext(root, "悬疑", chapter, entries, 3)
        assertTrue(prompt.contains("紧张样本正文"))
        assertFalse(prompt.contains("闲适样本正文"))
        assertFalse(prompt.contains("其他文风不得发送"))
        assertEquals(listOf("全局标签", "紧张", "闲适").sorted(), assistantTagCandidates(root, "悬疑"))
        val stale = entries.map { it.copy(summaryHash = "过期") }
        assertFalse(styleSampleContext(root, "悬疑", chapter, stale, 3).contains("本章句段"))
    }

    @Test fun contextIncludesOnlyApprovedDraftPartsAndTailDoesNotDuplicateSelectedContent() {
        val volume = DraftVolume(title = "上卷")
        val a = DraftChapter(volumeId = volume.id, title = "渡口", summary = "甲梗概", content = "第一段\n\n第二段\n\n第三段")
        val b = DraftChapter(volumeId = volume.id, title = "归来", summary = "乙梗概", content = "隐藏正文", order = 1)
        val outline = DraftOutline(title = "主角", content = "人物设定")
        val book = BookDraft(title = "回乡", volumes = listOf(volume), chapters = listOf(a, b), outlines = listOf(outline))
        val context = AssistantContext(summaries = setOf(b.id), outlines = setOf(outline.id), volumeSummaries = setOf(volume.id), tailParagraphs = 1)
        val selected = context.text(book, ShelfMeta(volumeSummaries = mapOf(volume.id to "全卷梗概")), a)
        assertTrue(selected.contains("乙梗概"))
        assertTrue(selected.contains("全卷梗概"))
        assertTrue(selected.contains("人物设定"))
        assertFalse(selected.contains("第三段"))
        assertFalse(selected.contains("甲梗概"))
        assertFalse(selected.contains("隐藏正文"))
        assertFalse(selected.contains("第一段"))
        val all = context.copy(contents = setOf(a.id)).text(book, ShelfMeta(), a)
        assertEquals(1, Regex("第三段").findAll(all).count())
        assertTrue(chapterTailContext(book, b, 1).contains("第三段"))
        assertFalse(chapterTailContext(book, b, 1).contains("第一段"))
        assertEquals("", chapterTailContext(book, a, 3))
    }

    @Test fun generatedReplyCannotWriteAfterChapterBookOrContentChanges() {
        val chapter = DraftChapter(title = "起", content = "旧稿", summary = "旧梗概")
        val book = BookDraft(title = "书", chapters = listOf(chapter))
        val target = AssistantTarget(book.id, chapter.id, chapter.content, chapter.summary)
        assertTrue(target.matches(book.copy(title = "改书名"), chapter.copy(title = "改章名")))
        assertFalse(target.matches(book.copy(id = com.lianwenqi.sync.newId()), chapter))
        assertFalse(target.matches(book, chapter.copy(id = com.lianwenqi.sync.newId())))
        assertFalse(target.matches(book, chapter.copy(content = "新稿")))
        assertFalse(target.matches(book, chapter.copy(summary = "新梗概")))
    }

    @Test fun localConversationPersistsVariantsAndPromptsWithoutTouchingDraftAndRejectsExternalEdits() {
        val root = temp.newFolder().toPath()
        val book = BookDraft(title = "书")
        val store = AssistantStore(root, book.id)
        val initial = store.load()
        val turn = AssistantTurn(prompt = "续写", variants = listOf("第一版", "第二版"), active = 1, request = "上下文", log = "200")
        val saved = initial.copy(sessions = listOf(initial.sessions.first().copy(turns = listOf(turn))), prompts = mapOf("常用" to "保持悬念"))
        store.save(saved)
        assertEquals(saved, AssistantStore(root, book.id).load())
        assertEquals("第二版", saved.sessions.first().turns.first().reply)
        val file = root.resolve("assistant/${book.id}.json")
        val changed = Files.readString(file).replace("保持悬念", "外部改动")
        Files.writeString(file, changed)
        assertThrows(IllegalArgumentException::class.java) { store.save(initial) }
        assertEquals(changed, Files.readString(file))
        assertFalse(Files.exists(root.resolve("books")))
    }

    @Test fun realVectorsAreStoredAndRankedByCosineSimilarity() {
        val root = temp.newFolder().toPath()
        val book = BookDraft(title = "书")
        val index = MemoryIndex("embedding-model", "https://example.test/v1", listOf(
            MemoryChunk("a", "渡口", "甲", listOf(1.0, 0.0)), MemoryChunk("b", "归来", "乙", listOf(0.0, 1.0))))
        AssistantMemory(root, book.id).save(index)
        assertEquals(index, AssistantMemory(root, book.id).load())
        val query = listOf(0.9, 0.1)
        assertEquals("a", rankMemory(index.chunks.reversed(), query, 1).single().first.id)
        assertEquals(listOf("a", "b"), rankMemory(index.chunks, query, 6).map { it.first.id })
        assertThrows(IllegalArgumentException::class.java) { cosineSimilarity(query, listOf(1.0)) }
        assertThrows(IllegalArgumentException::class.java) { cosineSimilarity(listOf(Double.NaN), listOf(1.0)) }
    }

    @Test fun streamingParsersPreserveChineseReasoningAndTruncation() {
        val parser = AssistantStreamParser(Api.Chat)
        parser.event("""{"choices":[{"delta":{"reasoning_content":"考虑"}}]}""")
        parser.event("""{"choices":[{"delta":{"content":"渡"}}]}""")
        parser.event("""{"choices":[{"delta":{"content":"口"},"finish_reason":"length"}]}""")
        assertEquals(AssistantAnswer("渡口", "考虑", true), parser.event("[DONE]"))
        val responses = AssistantStreamParser(Api.Responses)
        responses.event("""{"type":"response.output_text.delta","delta":"旧信"}""")
        responses.event("""{"type":"response.incomplete"}""")
        assertEquals(AssistantAnswer("旧信", truncated = true), responses.result())
    }

    @Test fun proxyCacheLabelsUseStoredProtocolAndDistinguishMissingFromZero() {
        fun label(api: Api, usage: String) = cacheRateText(AssistantTurn(prompt = "测试",
            log = "接口 https://example.org/v1/${api.route}\n用量 $usage\n推理\n"))
        assertEquals("缓存读取 1500 / 2000 · 命中率 75%", label(Api.Anthropic,
            """{"input_tokens":100,"cache_read_input_tokens":1500,"cache_creation_input_tokens":400}"""))
        assertEquals("缓存读取 1500 / 2000 · 命中率 75%", label(Api.Chat,
            """{"prompt_tokens":2000,"cache_read_input_tokens":1500,"cache_creation_input_tokens":400}"""))
        assertEquals("缓存读取 0 / 2000 · 命中率 0%", label(Api.Responses,
            """{"prompt_tokens":2000,"prompt_cache_hit_tokens":0}"""))
        assertEquals("缓存读取 40 · 命中率未知", label(Api.Chat, """{"cached_tokens":40}"""))
        assertEquals("缓存读取未知 · 命中率未知", label(Api.Chat, """{"prompt_tokens":2000}"""))
        assertEquals("缓存读取 400 · 数据异常", label(Api.Chat, """{"prompt_tokens":20,"cached_tokens":400}"""))
    }

    @Test fun streamUsagePreservesSplitCountersAndVendorDetailsWithoutSummingSnapshots() {
        val chat = AssistantStreamParser(Api.Chat)
        chat.event("""{"usage":{"prompt_tokens":100,"prompt_tokens_details":{"cached_tokens":40,"extra":"keep"}}}""")
        chat.event("""{"choices":null,"usage":{"prompt_tokens":100,"completion_tokens":3,"prompt_tokens_details":{"cached_tokens":40}}}""")
        chat.event("""{"choices":[],"usage":{"prompt_tokens":0,"completion_tokens":7,"prompt_tokens_details":{"cached_tokens":0,"audio_tokens":2}}}""")
        chat.event("""{"usage":{"prompt_tokens_details":null}}""")
        chat.event("""{"usage":{}}""")
        chat.event("""{"usage":null}""")
        assertEquals(Json.parseToJsonElement("""{"prompt_tokens":100,"completion_tokens":7,
            "prompt_tokens_details":{"cached_tokens":40,"extra":"keep","audio_tokens":2}}"""),
            Json.parseToJsonElement(chat.event("[DONE]").usage))

        val responses = AssistantStreamParser(Api.Responses)
        responses.event("""{"usage":{"input_tokens":100,"input_tokens_details":{"cached_tokens":40}}}""")
        responses.event("""{"type":"response.completed","response":{"usage":{"output_tokens":7}}}""")
        assertEquals(Json.parseToJsonElement("""{"input_tokens":100,"input_tokens_details":{"cached_tokens":40},"output_tokens":7}"""),
            Json.parseToJsonElement(responses.result().usage))

        val anthropic = AssistantStreamParser(Api.Anthropic)
        anthropic.event("""{"type":"message_start","message":{"usage":{"input_tokens":60,"cache_read_input_tokens":40}}}""")
        anthropic.event("""{"type":"message_delta","usage":{"cache_read_input_tokens":0,"output_tokens":7}}""")
        assertEquals(Json.parseToJsonElement("""{"input_tokens":60,"cache_read_input_tokens":40,"output_tokens":7}"""),
            Json.parseToJsonElement(anthropic.result().usage))
    }

    @Test fun transportRunsStreamingAndEmbeddingRequestsAgainstLocalServerOnly() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var request: JsonObject? = null
        val generation = server.createContext("/v1/chat/completions") { exchange ->
            request = Json.parseToJsonElement(exchange.requestBody.readAllBytes().toString(Charsets.UTF_8)).jsonObject
            val bytes = "data: {\"choices\":[{\"delta\":{\"content\":\"渡口\"}}]}\n\ndata: [DONE]\n\n".toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/event-stream")
            exchange.sendResponseHeaders(200, bytes.size.toLong()); exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/v1/responses", generation.handler)
        server.createContext("/v1/messages", generation.handler)
        server.createContext("/v1/embeddings") { exchange ->
            val body = Json.parseToJsonElement(exchange.requestBody.readAllBytes().toString(Charsets.UTF_8)).jsonObject
            assertEquals("向量模型", body.getValue("model").jsonPrimitive.content)
            assertEquals(listOf("查询"), body.getValue("input").jsonArray.map { it.jsonPrimitive.content })
            val bytes = """{"data":[{"index":0,"embedding":[0.5,1.0]}]}""".toByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong()); exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}/v1"
            val messages = listOf("system" to "风格", "user" to "上一轮", "assistant" to "回答", "user" to "继续")
            val received = runAssistantRequest(HttpClient.newHttpClient(), Api.Chat,
                Api.Chat.requestMessages(base, "模型", "", messages, true), AssistantJob(), true) {}
            assertEquals("渡口", received.content)
            assertEquals(messages.map { it.first }, request!!.getValue("messages").jsonArray.map { it.jsonObject.getValue("role").jsonPrimitive.content })
            assertTrue(request!!.getValue("stream").jsonPrimitive.boolean)
            assertTrue(request!!.getValue("stream_options").jsonObject.getValue("include_usage").jsonPrimitive.boolean)
            val client = HttpClient.newHttpClient()
            for (api in Api.entries) {
                val response = client.send(api.requestMessages(base, "模型", "", messages, streaming = api != Api.Chat),
                    java.net.http.HttpResponse.BodyHandlers.discarding())
                assertEquals(200, response.statusCode())
                assertFalse("stream_options" in request!!)
            }
            assertEquals(listOf(listOf(0.5, 1.0)), runEmbeddings(HttpClient.newHttpClient(), embeddingRequest(base, "向量模型", "", listOf("查询")), AssistantJob()))
        } finally { server.stop(0) }
    }
}
