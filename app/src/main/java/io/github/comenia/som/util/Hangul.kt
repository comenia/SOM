package io.github.comenia.som.util

/** 한글 초성 검색. */
object Hangul {
    private const val BASE = 0xAC00
    private const val LAST = 0xD7A3
    private val CHOSEONG = charArrayOf(
        'ㄱ', 'ㄲ', 'ㄴ', 'ㄷ', 'ㄸ', 'ㄹ', 'ㅁ', 'ㅂ', 'ㅃ', 'ㅅ',
        'ㅆ', 'ㅇ', 'ㅈ', 'ㅉ', 'ㅊ', 'ㅋ', 'ㅌ', 'ㅍ', 'ㅎ',
    )
    private val CHOSEONG_SET = CHOSEONG.toSet()

    /** 완성형 한글 글자의 초성. 한글이 아니면 null. */
    fun choseong(c: Char): Char? =
        if (c.code in BASE..LAST) CHOSEONG[(c.code - BASE) / (21 * 28)] else null

    private fun charMatches(nameChar: Char, queryChar: Char): Boolean =
        nameChar == queryChar || (queryChar in CHOSEONG_SET && choseong(nameChar) == queryChar)

    /**
     * [name] 에 [query] 가 들어 있는지. 공백·기호·대소문자는 무시하고,
     * 검색어의 자음(ㄱ, ㄴ …)은 그 초성으로 시작하는 글자와 맞는 것으로 본다.
     * 예: "ㅇㅁㄹㅋㄴ", "아메ㄹ", "아이스ㅇㅁ" 모두 "아이스 아메리카노"에 맞음.
     */
    fun matches(name: String, query: String): Boolean {
        val q = NameMatcher.normalize(query)
        if (q.isEmpty()) return true
        val n = NameMatcher.normalize(name)
        if (q.length > n.length) return false
        for (start in 0..n.length - q.length) {
            var ok = true
            for (i in q.indices) {
                if (!charMatches(n[start + i], q[i])) { ok = false; break }
            }
            if (ok) return true
        }
        return false
    }
}
