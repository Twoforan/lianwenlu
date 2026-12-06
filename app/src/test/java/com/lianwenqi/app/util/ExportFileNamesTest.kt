package com.lianwenqi.app.util

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportFileNamesTest {
    @Test
    fun safeNameKeepsExistingCleaningLengthAndFallbackRules() {
        assertEquals("a_b_c_d_e_f_g_h_i_j_k", ExportFileNames.safeName("a/b\\c:d*e?f\"g<h>i|j k"))
        assertEquals("x".repeat(60), ExportFileNames.safeName("x".repeat(80)))
        assertEquals("untitled", ExportFileNames.safeName(""))
    }

    @Test
    fun cleanedTagCollisionsReceiveDistinctJsonNames() {
        val tags = listOf("a/b", "a:b", "a?b", "a\\b")
        val names = ExportFileNames.outlineTagJsonNames(tags)

        assertEquals(listOf("a_b.json", "a_b_2.json", "a_b_3.json", "a_b_4.json"), names)
        assertDistinctSafeNames(tags.size, names)
    }

    @Test
    fun filenameAllocationTreatsCaseVariantsAsCollisions() {
        val names = ExportFileNames.outlineTagJsonNames(listOf("Plot", "plot", "PLOT"))

        assertEquals(listOf("Plot.json", "plot_2.json", "PLOT_3.json"), names)
        assertDistinctSafeNames(3, names)
    }

    @Test
    fun longTagsRemainUniqueAfterTruncationAndLeaveRoomForSuffixes() {
        val prefix = "长".repeat(60)
        val tags = listOf(prefix + "甲", prefix + "乙", prefix + "丙")
        val names = ExportFileNames.outlineTagJsonNames(tags)

        assertEquals(listOf("$prefix.json", "${prefix.take(58)}_2.json", "${prefix.take(58)}_3.json"), names)
        assertDistinctSafeNames(tags.size, names)
    }

    @Test
    fun generatedNamesDoNotStealNaturalNumericSuffixesEvenIfTheyAppearLater() {
        val tags = listOf("a/b", "a:b", "a_b_2", "a_b_3", "a_b_4", "a?b", "a_b_2", "A_B_6")
        val names = ExportFileNames.outlineTagJsonNames(tags)

        assertEquals(
            listOf("a_b.json", "a_b_5.json", "a_b_2.json", "a_b_3.json", "a_b_4.json", "a_b_7.json", "a_b_2_2.json", "A_B_6.json"),
            names
        )
        assertDistinctSafeNames(tags.size, names)
    }

    @Test
    fun truncatedSuffixNamesAlsoRespectNaturalNames() {
        val prefix = "x".repeat(60)
        val tags = listOf(prefix + "first", prefix + "second", prefix.take(58) + "_2", prefix.take(58) + "_3")
        val names = ExportFileNames.outlineTagJsonNames(tags)

        assertEquals(
            listOf("$prefix.json", "${prefix.take(58)}_4.json", "${prefix.take(58)}_2.json", "${prefix.take(58)}_3.json"),
            names
        )
        assertDistinctSafeNames(tags.size, names)
    }

    @Test
    fun repeatedSequenceStaysUniqueAndDeterministicThroughThreeDigitSuffixes() {
        val tags = List(150) { "x".repeat(60) + it }
        val names = ExportFileNames.outlineTagJsonNames(tags)

        assertEquals(names, ExportFileNames.outlineTagJsonNames(tags))
        assertEquals("${"x".repeat(56)}_100.json", names[99])
        assertDistinctSafeNames(tags.size, names)
    }

    @Test
    fun truncationKeepsUnicodePairsIntactWhenSuffixLengthChanges() {
        val emoji = "\uD83D\uDE00"
        assertEquals("x".repeat(59), ExportFileNames.safeName("x".repeat(59) + emoji))
        val tags = List(12) { emoji.repeat(40) + it }
        val names = ExportFileNames.outlineTagJsonNames(tags)

        assertEquals("${emoji.repeat(30)}.json", names.first())
        assertEquals("${emoji.repeat(28)}_10.json", names[9])
        assertDistinctSafeNames(tags.size, names)
    }

    @Test
    fun blankTagsUseUnclassifiedFallbackWithoutOverwritingOtherNames() {
        val tags = listOf("", " \t ", "未分类", "未分类_2")
        val names = ExportFileNames.outlineTagJsonNames(tags)

        assertEquals(listOf("未分类.json", "未分类_3.json", "未分类_4.json", "未分类_2.json"), names)
        assertDistinctSafeNames(tags.size, names)
        assertTrue(ExportFileNames.outlineTagJsonNames(emptyList()).isEmpty())
    }

    private fun assertDistinctSafeNames(expectedCount: Int, names: List<String>) {
        assertEquals(expectedCount, names.size)
        assertEquals(expectedCount, names.map { it.lowercase(Locale.ROOT) }.toSet().size)
        names.forEach { name ->
            assertTrue(name.endsWith(".json"))
            assertTrue("suffix must fit within the existing stem length limit", name.removeSuffix(".json").length <= 60)
            assertFalse(name.contains('/'))
            assertFalse(name.contains('\\'))
        }
    }
}
