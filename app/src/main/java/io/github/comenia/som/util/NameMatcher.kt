package io.github.comenia.som.util

/** 이름이 거의 같은지 판단한다 (매장/메뉴 자동 연결용). */
object NameMatcher {

    /** 공백·괄호·특수문자를 없애고 소문자로 바꾼다. */
    fun normalize(name: String): String =
        name.lowercase().filter { it.isLetterOrDigit() }

    private fun bigrams(s: String): List<String> =
        if (s.length < 2) listOf(s) else (0 until s.length - 1).map { s.substring(it, it + 2) }

    /** 0.0 ~ 1.0 유사도 (글자 2개씩 묶어 겹치는 비율, Dice 계수) */
    fun similarity(a: String, b: String): Double {
        val x = normalize(a)
        val y = normalize(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        val bx = bigrams(x).groupingBy { it }.eachCount().toMutableMap()
        val by = bigrams(y)
        var common = 0
        for (g in by) {
            val c = bx[g] ?: 0
            if (c > 0) {
                common++
                bx[g] = c - 1
            }
        }
        return 2.0 * common / (bigrams(x).size + by.size)
    }

    /** [candidates] 중 [name] 과 가장 비슷한 것. [threshold] 미만이면 null. */
    fun <T> best(name: String, candidates: List<T>, threshold: Double = 0.6, nameOf: (T) -> String): T? =
        candidates
            .map { it to similarity(name, nameOf(it)) }
            .filter { it.second >= threshold }
            .maxByOrNull { it.second }
            ?.first
}
