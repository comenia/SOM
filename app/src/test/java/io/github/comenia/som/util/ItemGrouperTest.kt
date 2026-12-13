package io.github.comenia.som.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ItemGrouperTest {
    private data class Item(val platform: String, val name: String)

    private fun group(vararg items: Item): Set<Set<Item>> =
        ItemGrouper.group(items.toList(), { it.name }, { it.platform }).map { it.toSet() }.toSet()

    @Test
    fun sameNameIgnoringSpacing() {
        val a = Item("배민", "(HOT) 바닐라 라떼")
        val b = Item("쿠팡", "HOT 바닐라라떼")
        assertEquals(setOf(setOf(a, b)), group(a, b))
    }

    @Test
    fun hotAndIceStaySeparate() {
        val a = Item("배민", "HOT 아메리카노")
        val b = Item("쿠팡", "ICE 아메리카노")
        assertEquals(2, group(a, b).size)
    }

    @Test
    fun differentNumbersStaySeparate() {
        val a = Item("배민", "아메리카노 2잔 세트")
        val b = Item("쿠팡", "아메리카노 3잔 세트")
        assertEquals(2, group(a, b).size)
    }

    @Test
    fun similarNamesOnDifferentPlatformsMerge() {
        val a = Item("배민", "토피넛 딥 라떼")
        val b = Item("쿠팡", "토피넛딥라떼(R)")
        val c = Item("땡겨요", "토피넛 딥라떼")
        assertEquals(setOf(setOf(a, b, c)), group(a, b, c))
    }

    @Test
    fun similarNamesOnSamePlatformStaySeparate() {
        val a = Item("배민", "딸기 요거트 스무디")
        val b = Item("배민", "딸기 요거트 스무디R")
        assertEquals(2, group(a, b).size)
    }

    @Test
    fun sameOptionInManyGroupsBecomesOne() {
        val a = Item("배민", "샷 추가")
        val b = Item("배민", "샷추가")
        val c = Item("쿠팡", "샷 추가")
        assertEquals(setOf(setOf(a, b, c)), group(a, b, c))
    }

    @Test
    fun differentItemsStaySeparate() {
        val a = Item("배민", "아메리카노")
        val b = Item("쿠팡", "카페라떼")
        assertEquals(2, group(a, b).size)
    }

    @Test
    fun bracketSuffixOnlyDiffers() {
        val a = Item("배민", "이디야워터")
        val b = Item("쿠팡", "이디야워터(500ml)")
        val c = Item("땡겨요", "이디야워터")
        assertEquals(setOf(setOf(a, b, c)), group(a, b, c))
        val d = Item("배민", "아이스콘 초코(1box)")
        val e = Item("쿠팡", "아이스콘 초코(케이스)")
        assertEquals(setOf(setOf(d, e)), group(d, e))
    }

    @Test
    fun bracketSizesOnSamePlatformStaySeparate() {
        val a = Item("배민", "아메리카노(R)")
        val b = Item("배민", "아메리카노(L)")
        val c = Item("쿠팡", "아메리카노")
        assertEquals(3, group(a, b, c).size)
    }
}
