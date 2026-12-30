package com.lianwenqi.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NameGeneratorTest {

    private val maleGivenCharacters = setOf(
        "辰", "轩", "毅", "霆", "皓", "晨", "泽", "宇", "衡", "霄", "衍", "烬", "朔", "屿",
        "骞", "璟", "昱", "渊", "澈", "野", "砚", "凌", "尘", "啸", "峥", "谦", "牧", "钧"
    )
    private val femaleGivenCharacters = setOf(
        "婉", "清", "语", "宁", "颜", "昭", "琳", "汐", "栀", "绾", "茵", "晚", "若", "微",
        "雪", "瑶", "筝", "笙", "菱", "菁", "茗", "妤", "皎", "棠", "歌", "霓", "萦"
    )

    @Test
    fun personName_supportsTwoThreeAndFourCharacters() {
        listOf(2, 3, 4).forEach { length ->
            repeat(100) {
                assertEquals(length, NameGenerator.personName(gender = 0, length = length).length)
            }
        }
    }

    @Test
    fun personName_keepsGenderPoolsForRequestedLength() {
        listOf(2, 3, 4).forEach { length ->
            val male = NameGenerator.personName(gender = 1, length = length).drop(1)
            val female = NameGenerator.personName(gender = 2, length = length).drop(1)
            assertEquals(length - 1, male.length)
            assertEquals(length - 1, female.length)
            assertTrue(male.all { it.toString() in maleGivenCharacters })
            assertTrue(female.all { it.toString() in femaleGivenCharacters })
        }
    }

    @Test
    fun placeName_supportsTwoThreeAndFourCharactersWithNaturalSuffixOrder() {
        repeat(100) {
            assertEquals(2, NameGenerator.placeName(length = 2).length)
            val threeCharacterName = NameGenerator.placeName(length = 3)
            assertTrue(threeCharacterName.last().toString() in setOf("内", "外", "畔", "境"))
            val fourCharacterName = NameGenerator.placeName(length = 4)
            assertEquals(4, fourCharacterName.length)
            assertTrue(fourCharacterName.endsWith("之内") || fourCharacterName.endsWith("之外") ||
                fourCharacterName.endsWith("之畔") || fourCharacterName.endsWith("之境"))
        }
    }

    @Test
    fun nameLists_keepRequestedCountAndDistinctValues() {
        listOf(2, 3, 4).forEach { length ->
            val people = NameGenerator.personNames(count = 20, gender = 1, length = length)
            val places = NameGenerator.placeNames(count = 20, length = length)
            assertEquals(20, people.size)
            assertEquals(people.size, people.toSet().size)
            assertTrue(people.all { it.length == length })
            assertEquals(20, places.size)
            assertEquals(places.size, places.toSet().size)
            assertTrue(places.all { it.length == length })
        }
    }

    @Test
    fun defaultAndLegacyCallsKeepRandomLengthBehavior() {
        repeat(100) {
            assertTrue(NameGenerator.personName().length in 2..3)
            assertTrue(NameGenerator.personName(1).length in 2..3)
            assertTrue(NameGenerator.personName(2).length in 2..3)
            assertTrue(NameGenerator.placeName().length in 2..4)
        }
        val people = NameGenerator.personNames(12, 2)
        val places = NameGenerator.placeNames(12)
        assertEquals(12, people.size)
        assertEquals(12, places.size)
        assertEquals(people.size, people.toSet().size)
        assertEquals(places.size, places.toSet().size)
        assertTrue(people.all { it.length in 2..3 })
        assertTrue(places.all { it.length in 2..4 })
    }

    @Test
    fun emptyListsStayEmpty() {
        assertTrue(NameGenerator.personNames(count = 0, length = 4).isEmpty())
        assertTrue(NameGenerator.placeNames(count = 0, length = 3).isEmpty())
    }
}
