package io.github.comenia.som.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HangulTest {
    @Test
    fun plainText() {
        assertTrue(Hangul.matches("아이스 아메리카노", "아메리카노"))
        assertTrue(Hangul.matches("아이스 아메리카노", "아이스아메"))
        assertTrue(Hangul.matches("HOT 바닐라라떼", "hot"))
        assertFalse(Hangul.matches("아이스 아메리카노", "라떼"))
    }

    @Test
    fun choseongOnly() {
        assertTrue(Hangul.matches("아이스 아메리카노", "ㅇㅁㄹㅋㄴ"))
        assertTrue(Hangul.matches("바닐라라떼", "ㅂㄴㄹ"))
        assertFalse(Hangul.matches("바닐라라떼", "ㄱㄴ"))
    }

    @Test
    fun mixed() {
        assertTrue(Hangul.matches("아이스 아메리카노", "아메ㄹ"))
        assertTrue(Hangul.matches("아이스 아메리카노", "ㅇㅇㅅ 아메"))
    }

    @Test
    fun emptyQueryMatchesAll() {
        assertTrue(Hangul.matches("무엇이든", " "))
    }
}
