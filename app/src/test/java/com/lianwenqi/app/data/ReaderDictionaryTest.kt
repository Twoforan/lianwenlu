package com.lianwenqi.app.data

import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ReaderDictionaryTest {
    private val dictionaryFile = File("src/main/assets/dictionary/chinese.lwd")
    private val mappingFile = File("src/main/assets/dictionary/simplified.map")

    private fun dictionary(): ReaderDictionary {
        assertTrue("dictionary asset is missing", dictionaryFile.isFile)
        return ReaderDictionary(open = { dictionaryFile.inputStream() })
    }

    private fun simplifiedDictionary(): ReaderDictionary {
        assertTrue("simplification asset is missing", mappingFile.isFile)
        val simplifier = ReaderDictionarySimplifier { mappingFile.inputStream() }
        return ReaderDictionary(open = { dictionaryFile.inputStream() }, simplify = simplifier::simplify)
    }

    @Test
    fun commonWordHasSimplifiedDefinitionAndStrokes() {
        val entry = dictionary().lookup("山")
        assertNotNull(entry)
        assertEquals("shān", entry!!.pinyin.single())
        assertEquals(3, entry.strokes)
        assertTrue(entry.glosses.any { it.contains("地层") })
        assertFalse(entry.glosses.any { it.contains('繁') || it.contains('體') })
    }

    @Test
    fun commonPhraseAndSupplementalDefinitionsAreAvailable() {
        assertTrue(dictionary().lookup("晨曦")!!.glosses.any { it.contains("清晨的阳光") })
        assertTrue(dictionary().lookup("静")!!.glosses.any { it.contains("没有声响") })
        assertTrue(dictionary().lookup("斑驳")!!.glosses.any { it.contains("色彩混杂") })
    }

    @Test
    fun multiPronunciationEntryKeepsAllReadings() {
        val entry = dictionary().lookup("重")
        assertNotNull(entry)
        assertTrue(entry!!.pinyin.contains("zhòng"))
        assertTrue(entry.pinyin.contains("chóng"))
    }

    @Test
    fun traditionalInputIsNormalizedToSimplifiedLookup() {
        val entry = simplifiedDictionary().lookup("閱讀")
        assertNotNull(entry)
        assertEquals("阅览诵读", entry!!.glosses.single())
        val simplifier = ReaderDictionarySimplifier { mappingFile.inputStream() }
        assertEquals("阅读", simplifier.simplify("閱讀"))
        assertEquals("乾隆", simplifier.simplify("乾隆"))
        assertEquals("乾清宫", simplifier.simplify("乾清宮"))
        assertEquals("干燥", simplifier.simplify("乾燥"))
        assertEquals(" 《乾》 ", simplifier.simplify(" 《乾》 "))
        assertEquals("随着", simplifier.simplify("隨著"))
        assertEquals("着急", simplifier.simplify("著急"))
        assertEquals("著名的原著", simplifier.simplify("著名的原著"))
        assertEquals("一本著名的思想著作", simplifier.simplify("一本著名的思想著作"))
        assertEquals("对著作的评价", simplifier.simplify("對著作的評價"))
    }

    @Test
    fun commonProseHasDefinitionsAndExtractionMarkersAreRemoved() {
        val reader = simplifiedDictionary()
        assertEquals("zuòzhě", reader.lookup("作者")!!.pinyin.single())
        assertTrue(reader.lookup("皎潔")!!.glosses.single().contains("月光"))
        assertTrue(reader.lookup("和")!!.glosses.any { it.startsWith("〔数学〕") })
        for (word in listOf("和", "齿", "著", "怀")) {
            val meanings = reader.lookup(word)!!.glosses
            assertTrue(meanings.isNotEmpty())
            assertTrue(meanings.none { "Template:" in it || "^‡" in it || "^⁜" in it })
        }
    }

    @Test
    fun singleCharacterAndPhraseUseTheSameSimplifiedSpellingAndReading() {
        val reader = simplifiedDictionary()
        val qian = reader.lookup("乾")!!
        assertEquals(11, qian.strokes)
        assertEquals(listOf("qián"), qian.pinyin)
        assertFalse("qián" in reader.lookup("干")!!.pinyin)
        assertEquals(reader.lookup("干燥"), reader.lookup("《乾燥》"))
        assertEquals(reader.lookup("乾清宫"), reader.lookup("乾清宮"))
        assertEquals("夜晚的景色。", reader.lookup("夜色")!!.glosses.single())
        assertEquals("yèsè", reader.lookup("夜色")!!.pinyin.single())
        assertTrue(reader.lookup("阅")!!.supplemental)
        assertFalse(reader.lookup("阅读")!!.supplemental)
        assertTrue(reader.lookup("人群")!!.glosses.single().contains("人"))
    }

    @Test
    fun malformedMapIsRejectedAndInvalidQueryNeverOpensDictionary() {
        for (mapping in listOf("", "bad row", "a\t")) {
            assertTrue(runCatching { ReaderDictionarySimplifier { mapping.byteInputStream() } }.isFailure)
        }
        val dictionary = ReaderDictionary(open = { error("invalid query opened dictionary") })
        assertNull(dictionary.lookup(" 。 "))
        assertNull(dictionary.lookup("𠀀".repeat(17)))
        assertEquals("𠀀".repeat(16), ReaderDictionary.term("𠀀".repeat(16)))
        assertEquals(listOf("𠀀", "山"), ReaderDictionary.characters("𠀀山𠀀"))
        assertEquals("hē", simplifiedDictionary().lookup("𠀀")!!.pinyin.single())
    }

    @Test
    fun pronunciationOnlyEntryAndMissingWordAreDistinguished() {
        val pronunciationOnly = dictionary().lookup("㐀")
        assertNotNull(pronunciationOnly)
        assertEquals("qiū", pronunciationOnly!!.pinyin.single())
        assertTrue(pronunciationOnly.glosses.isEmpty())
        assertNull(dictionary().lookup("不存在的字词"))
    }

    @Test
    fun termTrimsPunctuationAndCharactersAreDistinctIdeographs() {
        assertEquals("晨曦", ReaderDictionary.term("  “晨曦。” "))
        assertNull(ReaderDictionary.term("山".repeat(17)))
        assertEquals(listOf("晨", "曦"), ReaderDictionary.characters("晨曦晨"))
        assertTrue(ReaderDictionary.characters("晨曦").none { it == "晨曦" })
    }

    @Test
    fun supplementaryPlaneAndCorruptResourceAreHandled() {
        assertEquals("𠀀", ReaderDictionary.term("𠀀"))
        val broken = ReaderDictionary(open = { ByteArrayInputStream(byteArrayOf(1, 2, 3)) })
        try {
            broken.lookup("山")
            fail("corrupt dictionary must fail")
        } catch (_: Exception) {
            // The caller converts this into an offline read error in the dialog.
        }
    }
}
