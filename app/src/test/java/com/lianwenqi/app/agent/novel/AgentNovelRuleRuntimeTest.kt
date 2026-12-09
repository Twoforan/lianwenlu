package com.lianwenqi.app.agent.novel

import com.lianwenqi.app.agent.rules.AgentPreferenceRule
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentNovelRuleRuntimeTest {
    private val worldOnly = listOf(AgentNovelTarget.WORLD)
    private val characterOnly = listOf(AgentNovelTarget.CHARACTERS)
    private val fingerprint = AgentNovelExtractionPlans.fingerprint("规则初版")
    private val changedFingerprint = AgentNovelExtractionPlans.fingerprint("规则修改版")
    private val customProfile = AgentNovelRuleProfile(categories = listOf(
        AgentNovelCategoryRule(
            category = "地理",
            fields = listOf("位置", "地貌"),
            requiredFields = listOf("位置"),
            allowedTitles = listOf("长安"),
            allowAdditionalFields = false
        ),
        AgentNovelCategoryRule(
            category = "功法",
            fields = listOf("效果"),
            requiredFields = listOf("效果"),
            allowedTitles = listOf("照夜诀"),
            allowAdditionalFields = false
        )
    ))
    private val geography = item("地理", "长安", "位置" to "位于河畔", "地貌" to "城外有平原")
    private val technique = item("功法", "照夜诀", "效果" to "夜间视物")

    @Test fun newSessionWithoutEnabledRulesFreezesDefaultsWithoutCallingCompiler() {
        val spec = fixture().spec
        val disabled = activeRule().copy(enabled = false)
        val saved = mutableListOf<String>()
        val session = AgentNovelRuleSession(spec, globalRules = { listOf(disabled) },
            fileText = { error("没有规则文件时不得读取原文作为规则") })

        val profile = runBlocking {
            session.prepare(saved = "", allowCompile = true,
                request = { error("没有有效规则时不得调用编译模型") }, save = { saved += it })
        }

        assertEquals(AgentNovelRules.defaultProfile(worldOnly), profile)
        assertEquals(1, saved.size)
        assertEquals(profile, AgentNovelRuleRuntime.read(saved.single(), session.fingerprint, worldOnly))
    }

    @Test fun newSessionCompilesEnabledRulesOnlyOnceAndFreezesResult() {
        val spec = fixture().spec
        val requests = mutableListOf<String>()
        val saved = mutableListOf<String>()
        val expected = customProfile.copy(statePolicy = AgentNovelRules.INITIAL_PUBLIC)
        val session = AgentNovelRuleSession(spec, globalRules = { listOf(activeRule()) },
            fileText = { error("没有规则文件时不得读取文件") })

        runBlocking {
            val profile = session.prepare(saved = "", allowCompile = true,
                request = { prompt ->
                    requests += prompt
                    Json.encodeToString(AgentNovelRuleProfile.serializer(), expected)
                }, save = { saved += it })
            val again = session.prepare(saved = saved.single(), allowCompile = false,
                request = { error("同一任务不得重新编译已冻结的规则") },
                save = { error("已冻结配置不应重复保存") })
            assertEquals(expected, profile)
            assertEquals(expected, again)
        }

        assertEquals(1, requests.size)
        assertTrue(requests.single().contains(activeRule().content))
        assertEquals(1, saved.size)
        assertEquals(expected, AgentNovelRuleRuntime.read(saved.single(), session.fingerprint, worldOnly))
    }

    @Test fun savedSessionRestoresFrozenProfileWithoutRecompilingOrSaving() {
        val spec = fixture().spec
        val rules = listOf(activeRule())
        val sourceFingerprint = AgentNovelRules.fingerprint(spec.targets, spec.request, rules, emptyList())
        val encoded = AgentNovelRuleRuntime.encode(sourceFingerprint, customProfile)
        val session = AgentNovelRuleSession(spec, globalRules = { rules },
            fileText = { error("未选择规则文件") })

        val restored = runBlocking {
            session.prepare(encoded, allowCompile = false,
                request = { error("恢复应读取已冻结配置，不能再次调用模型") },
                save = { error("读取已有配置不应产生新保存") })
        }

        assertEquals(customProfile, restored)
        assertEquals(sourceFingerprint, session.fingerprint)
    }

    @Test fun globalRuleChangesDuringCompilationPreventCheckpointSave() {
        var current = listOf(activeRule())
        var compiled = 0
        var saved = 0
        val session = AgentNovelRuleSession(fixture().spec, globalRules = { current },
            fileText = { error("未选择规则文件") })

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                session.prepare(saved = "", allowCompile = true,
                    request = {
                        compiled++
                        current = current.map { rule -> rule.copy(updatedAt = rule.updatedAt + 1) }
                        Json.encodeToString(AgentNovelRuleProfile.serializer(), customProfile)
                    }, save = { saved++ })
            }
        }

        assertEquals(1, compiled)
        assertEquals(0, saved)
    }

    @Test fun ruleFileChangesDuringCompilationPreventCheckpointSaveEvenAtSameLength() {
        var ruleText = "只拆地理"
        val source = AgentNovelSource("rules.txt", "规则.txt", ruleText.length,
            AgentNovelExtractionPlans.fingerprint(ruleText))
        val spec = fixture().spec.copy(ruleSources = listOf(source))
        var compiled = 0
        var saved = 0
        val session = AgentNovelRuleSession(spec, globalRules = { emptyList() }, fileText = { path ->
            assertEquals(source.path, path)
            ruleText
        })

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                session.prepare(saved = "", allowCompile = true,
                    request = { prompt ->
                        compiled++
                        assertTrue(prompt.contains(source.name))
                        assertTrue(prompt.contains(ruleText))
                        ruleText = "只拆功法"
                        assertEquals(source.length, ruleText.length)
                        Json.encodeToString(AgentNovelRuleProfile.serializer(), customProfile)
                    }, save = { saved++ })
            }
        }

        assertEquals(1, compiled)
        assertEquals(0, saved)
    }

    @Test fun changedSourcesRejectSavedSessionBeforeAnyCompilationOrSave() {
        val spec = fixture().spec
        val oldRules = listOf(activeRule())
        val sourceFingerprint = AgentNovelRules.fingerprint(spec.targets, spec.request, oldRules, emptyList())
        val encoded = AgentNovelRuleRuntime.encode(sourceFingerprint, customProfile)
        val changed = oldRules.map { it.copy(content = "只保留世界观", updatedAt = 2L) }
        val session = AgentNovelRuleSession(spec, globalRules = { changed },
            fileText = { error("未选择规则文件") })

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                session.prepare(encoded, allowCompile = true,
                    request = { error("来源变化时不能重新编译来覆盖旧任务") },
                    save = { error("来源变化时不能保存配置") })
            }
        }
    }

    @Test fun restoredSessionChecksLiveRulesBeforeFurtherProcessing() {
        val spec = fixture().spec
        var current = listOf(activeRule())
        val sourceFingerprint = AgentNovelRules.fingerprint(spec.targets, spec.request, current, emptyList())
        val session = AgentNovelRuleSession(spec, globalRules = { current },
            fileText = { error("未选择规则文件") })
        runBlocking {
            session.prepare(AgentNovelRuleRuntime.encode(sourceFingerprint, customProfile), allowCompile = false,
                request = { error("恢复不得重新编译") }, save = { error("恢复不得重复保存") })
            session.checkCurrent()
        }
        current = current.map { it.copy(enabled = false, updatedAt = 2L) }

        assertThrows(IllegalArgumentException::class.java) { runBlocking { session.checkCurrent() } }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                session.prepare(saved = "", allowCompile = true,
                    request = { error("规则变化后不得再次编译") }, save = { error("规则变化后不得保存") })
            }
        }
    }

    @Test fun recoveryWithoutFrozenProfileCannotSilentlyCompileANewOne() {
        val session = AgentNovelRuleSession(fixture().spec, globalRules = { listOf(activeRule()) },
            fileText = { error("未选择规则文件") })

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                session.prepare(saved = "", allowCompile = false,
                    request = { error("缺失冻结配置不能在恢复时重新编译") },
                    save = { error("缺失冻结配置不能保存默认结果") })
            }
        }
    }

    @Test fun frozenRuleProfileRoundTripsCustomCategoriesAndStatePolicy() {
        val profile = customProfile.copy(
            statePolicy = AgentNovelRules.THROUGH_CHAPTER,
            throughChapter = 12,
            instruction = "保留地理和功法为独立分类"
        )
        val encoded = AgentNovelRuleRuntime.encode(fingerprint, profile)

        assertEquals(profile, AgentNovelRuleRuntime.read(encoded, fingerprint, worldOnly))
    }

    @Test fun changedRuleFingerprintCannotRestoreFrozenProfile() {
        val encoded = AgentNovelRuleRuntime.encode(fingerprint, customProfile)

        assertThrows(IllegalArgumentException::class.java) {
            AgentNovelRuleRuntime.read(encoded, changedFingerprint, worldOnly)
        }
    }

    @Test fun frozenProfileCannotExpandChangedTargetSelection() {
        val encoded = AgentNovelRuleRuntime.encode(fingerprint, customProfile)

        assertThrows(IllegalArgumentException::class.java) {
            AgentNovelRuleRuntime.read(encoded, fingerprint, characterOnly)
        }
    }

    @Test fun parsingPreservesIndependentCustomCategoriesAndTheirFields() {
        val expected = listOf(geography, technique)

        assertEquals(expected, parse(expected))
        AgentNovelRuleRuntime.validateItems(expected, customProfile)
    }

    @Test fun customCategoriesRequireAnExplicitProfileAndWorldSelection() {
        assertThrows(IllegalArgumentException::class.java) {
            AgentNovelExtractionLogic.parseExtraction(extractionJson(listOf(geography)), worldOnly)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AgentNovelExtractionLogic.parseExtraction(extractionJson(listOf(geography)), characterOnly, customProfile)
        }
    }

    @Test fun explicitCategoryListRejectsDefaultWorldAndUnlistedCustomCategories() {
        for (category in listOf("WORLD", "风俗")) {
            assertThrows(IllegalArgumentException::class.java) {
                parse(listOf(geography.copy(category = category)))
            }
        }
    }

    @Test fun titleWhitelistRejectsUnlistedPlacesAndCharacters() {
        assertThrows(IllegalArgumentException::class.java) {
            parse(listOf(geography.copy(title = "洛阳")))
        }
        val people = AgentNovelRuleProfile(categories = listOf(AgentNovelCategoryRule(
            category = "CHARACTER",
            fields = listOf("身份"),
            requiredFields = listOf("身份"),
            allowedTitles = listOf("沈砚"),
            allowAdditionalFields = false
        )))
        val allowed = item("CHARACTER", "沈砚", "身份" to "客卿")
        assertEquals(listOf(allowed), AgentNovelExtractionLogic.parseExtraction(
            extractionJson(listOf(allowed)), characterOnly, people
        ))
        assertThrows(IllegalArgumentException::class.java) {
            AgentNovelExtractionLogic.parseExtraction(
                extractionJson(listOf(allowed.copy(title = "路人"))), characterOnly, people
            )
        }
    }

    @Test fun eachExtractedItemMustContainItsRequiredFields() {
        val missing = geography.copy(fields = listOf(AgentNovelExtractedField("地貌", "平原")))

        assertThrows(IllegalArgumentException::class.java) { parse(listOf(missing)) }
        assertEquals(listOf(item("地理", "长安", "位置" to "原文未说明")),
            parse(listOf(item("地理", "长安", "位置" to "原文未说明"))))
    }

    @Test fun closedFieldSetRejectsUnexpectedFieldsWithoutDroppingThem() {
        val extra = geography.copy(fields = geography.fields + AgentNovelExtractedField("历史", "古都"))

        assertThrows(IllegalArgumentException::class.java) { parse(listOf(extra)) }
    }

    @Test fun openFieldSetAllowsAdditionalFactsAndAbsentObjectsNeedNotBeInvented() {
        val open = customProfile.copy(categories = customProfile.categories.map { it.copy(allowAdditionalFields = true) })
        val extra = geography.copy(fields = geography.fields + AgentNovelExtractedField("历史", "古都"))

        assertEquals(listOf(extra), AgentNovelExtractionLogic.parseExtraction(extractionJson(listOf(extra)), worldOnly, open))
        assertTrue(parse(emptyList()).isEmpty())
    }

    @Test fun runtimeRevalidatesTypedItemsBeforeTheyCanBePersisted() {
        for (invalid in invalidItems()) {
            assertThrows(IllegalArgumentException::class.java) {
                AgentNovelRuleRuntime.validateItems(listOf(invalid), customProfile)
            }
        }
    }

    @Test fun v3CheckpointRoundTripsCustomItemsBasesAndCompletedAnalysis() {
        val fixture = fixture()
        val items = listOf(geography, technique)
        val saved = checkpoint(fixture, items)
        val encoded = AgentNovelCheckpointCodec.encode(saved)
        val restored = AgentNovelCheckpointCodec.readOrNull(encoded, fixture.spec, fixture.batch, fixture.text,
            rulesFingerprint = fingerprint, profile = customProfile)

        assertNotNull(restored)
        assertEquals(3, restored!!.version)
        assertEquals(saved, restored)
        assertEquals(items, restored.items)
        assertEquals(listOf("地理", "功法"), restored.outlineBases.map { it.category })
        assertEquals(fingerprint, restored.rulesFingerprint)
        assertTrue(restored.extractionComplete)
    }

    @Test fun v3CheckpointKeepsPartialAnalysisCursorWithoutPretendingExtractionIsComplete() {
        val fixture = fixture()
        val saved = checkpoint(fixture, listOf(geography), cursor = 5, complete = false)
        val restored = AgentNovelCheckpointCodec.readOrNull(AgentNovelCheckpointCodec.encode(saved),
            fixture.spec, fixture.batch, fixture.text, fingerprint, customProfile)

        assertEquals(saved, restored)
        assertEquals(5, restored!!.analysisCursor)
        assertFalse(restored.extractionComplete)
    }

    @Test fun v3CheckpointRejectsChangedOrOmittedRuleFingerprint() {
        val fixture = fixture()
        val encoded = AgentNovelCheckpointCodec.encode(checkpoint(fixture, listOf(geography)))

        assertThrows(IllegalArgumentException::class.java) {
            AgentNovelCheckpointCodec.readOrNull(encoded, fixture.spec, fixture.batch, fixture.text,
                changedFingerprint, customProfile)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AgentNovelCheckpointCodec.readOrNull(encoded, fixture.spec, fixture.batch, fixture.text)
        }
    }

    @Test fun checkpointRecoveryRevalidatesCategoriesTitlesAndFieldContract() {
        val fixture = fixture()
        for (invalid in invalidItems()) {
            val encoded = AgentNovelCheckpointCodec.encode(checkpoint(fixture, listOf(invalid)))
            assertThrows(IllegalArgumentException::class.java) {
                AgentNovelCheckpointCodec.readOrNull(encoded, fixture.spec, fixture.batch, fixture.text,
                    fingerprint, customProfile)
            }
        }
    }

    @Test fun checkpointRecoveryRejectsAnalysisCursorOutsideOriginalBatch() {
        val fixture = fixture()
        for (cursor in listOf(-1, fixture.text.length + 1)) {
            val encoded = AgentNovelCheckpointCodec.encode(checkpoint(fixture, listOf(geography), cursor))
            assertThrows(IllegalArgumentException::class.java) {
                AgentNovelCheckpointCodec.readOrNull(encoded, fixture.spec, fixture.batch, fixture.text,
                    fingerprint, customProfile)
            }
        }
    }

    @Test fun initialPublicSectionsPreserveIndentedChineseChaptersAndPreludeVerbatim() {
        assertSections(listOf(
            "序言：作者的话。\n",
            "\t第一章 初见\n沈砚是客卿。\n",
            "　第二章 旧城\n他来到旧城。\n",
            "  第三章 揭晓\n身份发生变化。\n"
        ))
    }

    @Test fun initialPublicSectionsRecognizeEnglishCaseAndCrLfIndentation() {
        assertSections(listOf(
            "Preface\r\n",
            "\tCHAPTER 1 Dawn\r\nA guest arrives.\r\n",
            "　Chapter 2 Night\r\nA meeting occurs.\r\n",
            "  chapter 3 Reveal\r\nA secret appears.\r\n"
        ))
    }

    @Test fun initialPublicSectionsRecognizeArabicChapterNumbersAndChineseHeadingUnits() {
        assertSections(listOf(
            "第1章 初见\n人物首次公开。\n",
            "\t第2回 再会\n人物再次出现。\n",
            "　第3节 揭晓\n后来的状态。\n"
        ))
    }

    @Test fun ordinaryNarrativeDoesNotInventSectionsAndUpdateKeepsWholeBatch() {
        val narrative = "沈砚说第一章只是卷名。\n这里提到 Chapter 2 的读书感想。\n"
        assertEquals(listOf(0 until narrative.length), AgentNovelRuleRuntime.sections(narrative, firstAppearance = true))
        val chapters = "第一章 初见\n正文。\n第二章 再会\n正文。\n"
        assertEquals(listOf(0 until chapters.length), AgentNovelRuleRuntime.sections(chapters, firstAppearance = false))
        assertTrue(AgentNovelRuleRuntime.sections("", firstAppearance = true).isEmpty())
    }

    @Test fun updateAndInitialPublicDoNotApplyAnImplicitChapterCutoff() {
        val text = "没有章节标题的原文。"
        assertEquals(text.length, AgentNovelRuleRuntime.analysisEnd(text, customProfile))
        assertEquals(text.length, AgentNovelRuleRuntime.analysisEnd(text,
            customProfile.copy(statePolicy = AgentNovelRules.INITIAL_PUBLIC)))
    }

    @Test fun throughChapterStopsAtTheNextChineseChapterAndIncludesPrelude() {
        val allowed = "序言。\n\t第一章 初见\n最初资料。\n　第二章 旧城\n本章资料。\n"
        val later = "  第三章 揭晓\n后文身份不得进入分析。\n"

        assertEquals(allowed.length, AgentNovelRuleRuntime.analysisEnd(allowed + later, through(2)))
    }

    @Test fun throughChapterRecognizesChineseNumeralsBeyondTen() {
        val numbers = listOf("一", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二", "十三")
        val chapters = numbers.map { "第${it}章 标题\n本章资料。\n" }
        val text = chapters.joinToString("")

        assertEquals(chapters.take(12).sumOf { it.length }, AgentNovelRuleRuntime.analysisEnd(text, through(12)))
    }

    @Test fun throughChapterStopsReliablyAtEnglishNumberedBoundary() {
        val allowed = "Preface\r\n\tChapter 1 Dawn\r\nInitial fact.\r\n　CHAPTER 2 Night\r\nKnown fact.\r\n"
        val later = "  chapter 3 Reveal\r\nFuture identity.\r\n"

        assertEquals(allowed.length, AgentNovelRuleRuntime.analysisEnd(allowed + later, through(2)))
    }

    @Test fun throughChapterCanIncludeTheLastReliablyNumberedChapter() {
        val text = "第1章 初见\n资料。\n第2章 再会\n最后资料。\n"

        assertEquals(text.length, AgentNovelRuleRuntime.analysisEnd(text, through(2)))
    }

    @Test fun throughChapterRejectsSourcesStartingAfterChapterOneInsteadOfCountingHeadings() {
        for (text in listOf(
            "第五章 起点\n资料。\n第六章 后续\n资料。\n第七章 结尾\n资料。\n",
            "Chapter 5 Start\nFact.\nChapter 6 Later\nFact.\nChapter 7 End\nFact.\n"
        )) {
            assertThrows(IllegalArgumentException::class.java) { AgentNovelRuleRuntime.analysisEnd(text, through(2)) }
        }
    }

    @Test fun throughChapterRejectsMissingNumbersWithinRequestedBaseline() {
        for (text in listOf(
            "第一章 起点\n资料。\n第三章 漏章\n资料。\n第四章 后续\n资料。\n",
            "Chapter 1 Start\nFact.\nChapter 3 Missing\nFact.\nChapter 4 Later\nFact.\n"
        )) {
            assertThrows(IllegalArgumentException::class.java) { AgentNovelRuleRuntime.analysisEnd(text, through(3)) }
        }
    }

    @Test fun throughChapterRejectsDuplicateOrOutOfOrderNumbersBeforeCutoff() {
        for (numbers in listOf(listOf(1, 2, 2, 3, 4), listOf(1, 3, 2, 4))) {
            val text = numbers.joinToString("") { "第${it}章 标题\n资料。\n" }
            assertThrows(IllegalArgumentException::class.java) { AgentNovelRuleRuntime.analysisEnd(text, through(3)) }
        }
    }

    @Test fun throughChapterRejectsUnnumberedSourceOrBaselineAbsentFromSource() {
        assertThrows(IllegalArgumentException::class.java) {
            AgentNovelRuleRuntime.analysisEnd("开端\n没有可靠章号的正文。\n结尾\n后文资料。\n", through(2))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AgentNovelRuleRuntime.analysisEnd("第一章 起点\n资料。\n第二章 后续\n资料。\n", through(3))
        }
    }

    @Test fun legacyV1WithoutNewFieldsRestoresAppendOnlyItemsAndDefaults() {
        val fixture = fixture("沈砚是客卿。", characterOnly)
        val items = listOf(item("CHARACTER", "沈砚", "身份" to "客卿"))
        val encoded = legacyCheckpoint(fixture, items, version = 1)
        assertFalse(encoded.contains("rulesFingerprint"))
        assertFalse(encoded.contains("analysisCursor"))
        assertFalse(encoded.contains("extractionComplete"))
        assertFalse(encoded.contains("outlineBases"))
        val restored = AgentNovelCheckpointCodec.readOrNull(encoded, fixture.spec, fixture.batch, fixture.text)!!

        assertEquals(1, restored.version)
        assertEquals(items, restored.items)
        assertTrue(restored.outlineBases.isEmpty())
        assertEquals("", restored.rulesFingerprint)
        assertEquals(0, restored.analysisCursor)
        assertTrue(restored.extractionComplete)
    }

    @Test fun legacyV2WithoutRuleFieldsPreservesFieldReplacementBases() {
        val fixture = fixture("沈砚是客卿。", characterOnly)
        val items = listOf(item("CHARACTER", "沈砚", "身份" to "客卿"))
        val encoded = legacyCheckpoint(fixture, items, version = 2)
        assertFalse(encoded.contains("rulesFingerprint"))
        assertFalse(encoded.contains("analysisCursor"))
        assertFalse(encoded.contains("extractionComplete"))
        val restored = AgentNovelCheckpointCodec.readOrNull(encoded, fixture.spec, fixture.batch, fixture.text)!!

        assertEquals(2, restored.version)
        assertEquals(items, restored.items)
        assertEquals(listOf(AgentNovelOutlineBase("CHARACTER", "沈砚", 17L, fingerprint, listOf("身份"))), restored.outlineBases)
        assertEquals("", restored.rulesFingerprint)
        assertEquals(0, restored.analysisCursor)
        assertTrue(restored.extractionComplete)
    }

    @Test fun legacyCheckpointsCannotBeReusedAsRuleBoundV3Results() {
        val fixture = fixture("沈砚是客卿。", characterOnly)
        val items = listOf(item("CHARACTER", "沈砚", "身份" to "客卿"))
        for (version in listOf(1, 2)) {
            assertThrows(IllegalArgumentException::class.java) {
                AgentNovelCheckpointCodec.readOrNull(legacyCheckpoint(fixture, items, version),
                    fixture.spec, fixture.batch, fixture.text, rulesFingerprint = fingerprint)
            }
        }
    }

    private fun activeRule() = AgentPreferenceRule(
        id = 1L, content = "按地理和功法分类，仅初始设定", enabled = true, createdAt = 1L, updatedAt = 1L
    )

    private fun parse(items: List<AgentNovelExtractedItem>): List<AgentNovelExtractedItem> =
        AgentNovelExtractionLogic.parseExtraction(extractionJson(items), worldOnly, customProfile)

    private fun item(category: String, title: String, vararg fields: Pair<String, String>) =
        AgentNovelExtractedItem(category, title, fields.map { AgentNovelExtractedField(it.first, it.second) })

    private fun invalidItems(): List<AgentNovelExtractedItem> = listOf(
        geography.copy(category = "WORLD"),
        geography.copy(category = "风俗"),
        geography.copy(title = "洛阳"),
        geography.copy(fields = listOf(AgentNovelExtractedField("地貌", "平原"))),
        geography.copy(fields = geography.fields + AgentNovelExtractedField("历史", "古都"))
    )

    private fun extractionJson(items: List<AgentNovelExtractedItem>): String = buildJsonObject {
        put("items", buildJsonArray {
            items.forEach { item -> add(buildJsonObject {
                put("category", item.category)
                put("title", item.title)
                put("fields", buildJsonArray {
                    item.fields.forEach { field -> add(buildJsonObject {
                        put("name", field.name)
                        put("value", field.value)
                    }) }
                })
            }) }
        })
    }.toString()

    private fun through(chapter: Int) = customProfile.copy(
        statePolicy = AgentNovelRules.THROUGH_CHAPTER, throughChapter = chapter
    )

    private fun assertSections(expected: List<String>) {
        val text = expected.joinToString("")
        val ranges = AgentNovelRuleRuntime.sections(text, firstAppearance = true)
        assertEquals(expected, ranges.map { text.substring(it.first, it.last + 1) })
        assertEquals("每个原文字符应按序保留一次，章节边界不能重叠或漏字",
            (0 until text.length).toList(), ranges.flatMap { it.toList() })
    }

    private data class BatchFixture(val spec: AgentNovelExtractionSpec, val batch: AgentNovelBatch, val text: String)

    private fun fixture(text: String = "长安位于河畔。照夜诀可以夜间视物。", targets: List<String> = worldOnly): BatchFixture {
        val source = AgentNovelSource("fixture.txt", "原文.txt", text.length, AgentNovelExtractionPlans.fingerprint(text))
        return BatchFixture(AgentNovelExtractionSpec(1L, targets, listOf(source)),
            AgentNovelBatch(0, 0, text.length, "第一批"), text)
    }

    private fun checkpoint(
        fixture: BatchFixture,
        items: List<AgentNovelExtractedItem>,
        cursor: Int = fixture.text.length,
        complete: Boolean = true
    ): AgentNovelBatchCheckpoint = AgentNovelCheckpointCodec.create(
        spec = fixture.spec,
        batch = fixture.batch,
        text = fixture.text,
        items = items,
        outlineBases = items.map { AgentNovelOutlineBase(it.category, it.title, null, null) },
        rulesFingerprint = fingerprint,
        analysisCursor = cursor,
        extractionComplete = complete
    )

    /** Explicit old-wire fixtures omit rule fields instead of serializing today's default values. */
    private fun legacyCheckpoint(fixture: BatchFixture, items: List<AgentNovelExtractedItem>, version: Int): String = buildJsonObject {
        // The original v1 format could also omit version and rely on its default value.
        if (version == 2) put("version", 2)
        put("bookId", fixture.spec.bookId)
        put("targets", JsonArray(fixture.spec.targets.map { JsonPrimitive(it) }))
        put("sourceIndex", fixture.batch.sourceIndex)
        put("start", fixture.batch.start)
        put("end", fixture.batch.end)
        put("title", fixture.batch.title)
        put("sourceFingerprint", fixture.spec.sources.single().fingerprint)
        put("textFingerprint", AgentNovelExtractionPlans.fingerprint(fixture.text))
        put("items", Json.parseToJsonElement(extractionJson(items)).jsonObject.getValue("items"))
        if (version == 2) put("outlineBases", buildJsonArray {
            items.forEach { item -> add(buildJsonObject {
                put("category", item.category)
                put("title", item.title)
                put("outlineId", 17L)
                put("contentFingerprint", fingerprint)
                put("replaceableFields", JsonArray(item.fields.map { JsonPrimitive(it.name) }))
            }) }
        })
    }.toString()
}
