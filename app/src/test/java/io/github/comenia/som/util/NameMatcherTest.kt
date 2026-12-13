package io.github.comenia.som.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NameMatcherTest {
    @Test
    fun sameNameIgnoringSpacesAndSymbols() {
        assertEquals(1.0, NameMatcher.similarity("이디야커피 춘천거두점", "이디야커피춘천거두점"), 0.0001)
        assertEquals(1.0, NameMatcher.similarity("HOT 바닐라빈 딥라떼", "hot 바닐라빈(딥라떼)"), 0.0001)
    }

    @Test
    fun similarNamesScoreHigh() {
        assertTrue(NameMatcher.similarity("이디야커피 춘천거두점", "이디야 춘천거두점") >= 0.6)
    }

    @Test
    fun differentNamesScoreLow() {
        assertTrue(NameMatcher.similarity("이디야커피 춘천거두점", "메가커피 강남점") < 0.6)
    }

    @Test
    fun bestPicksClosest() {
        val stores = listOf("메가커피 강남점", "이디야커피 춘천거두점")
        assertEquals("이디야커피 춘천거두점", NameMatcher.best("이디야 춘천거두점", stores) { it })
        assertNull(NameMatcher.best("스타벅스 홍대점", stores) { it })
    }
}
