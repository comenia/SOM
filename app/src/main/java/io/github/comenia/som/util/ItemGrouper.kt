package io.github.comenia.som.util

/**
 * 플랫폼마다 따로 있는 메뉴(또는 옵션)를 "같은 품목"끼리 묶는다.
 *
 * 1. 공백·기호·대소문자를 뺀 이름이 같으면 묶는다.
 * 2. 괄호 속 내용을 빼고 이름이 같으면 묶는다. 예: "이디야워터" = "이디야워터(500ml)",
 *    "아이스콘 초코(1box)" = "아이스콘 초코(케이스)".
 *    단, 같은 플랫폼에 그런 이름이 둘 이상 있으면(예: "아메리카노(R)"와 "아메리카노(L)") 묶지 않는다.
 * 3. 남은 묶음끼리 이름이 아주 비슷하고(유사도 [fuzzyThreshold] 이상),
 *    서로 겹치는 플랫폼이 없고, HOT/ICE·숫자(사이즈, 개수)가 같으면 묶는다.
 *    점수가 높은 쌍부터 묶는다.
 *
 * 같은 플랫폼 안에서 이름이 같은 항목(예: 여러 옵션그룹에 있는 "샷 추가")은 한 품목이 된다.
 */
object ItemGrouper {

    const val DEFAULT_FUZZY_THRESHOLD = 0.85

    fun <T> group(
        items: List<T>,
        nameOf: (T) -> String,
        platformOf: (T) -> Any,
        fuzzyThreshold: Double = DEFAULT_FUZZY_THRESHOLD,
    ): List<List<T>> {
        // 1단계: 같은 이름
        val exact = LinkedHashMap<String, MutableList<T>>()
        for (item in items) {
            val key = NameMatcher.normalize(nameOf(item)).ifEmpty { nameOf(item) }
            exact.getOrPut(key) { mutableListOf() }.add(item)
        }
        val exactGroups = exact.entries.map { (key, list) ->
            Group(key, list.map(platformOf).toMutableSet(), list.toMutableList())
        }

        // 2단계: 괄호 속 내용만 다른 이름
        val byBase = LinkedHashMap<String, MutableList<Group<T>>>()
        for (g in exactGroups) {
            val base = NameMatcher.normalize(stripBrackets(nameOf(g.items.first()))).ifEmpty { g.key }
            g.base = base
            byBase.getOrPut(base) { mutableListOf() }.add(g)
        }
        val groups = ArrayList<Group<T>>()
        for (bucket in byBase.values) {
            val platformLists = bucket.flatMap { it.platforms }
            if (bucket.size > 1 && platformLists.size == platformLists.toSet().size) {
                val first = bucket.first()
                bucket.drop(1).forEach { first.platforms.addAll(it.platforms); first.items.addAll(it.items) }
                groups.add(first)
            } else {
                groups.addAll(bucket)
            }
        }

        // 3단계: 비슷한 이름 (플랫폼이 겹치지 않는 묶음끼리만)
        val candidates = ArrayList<Triple<Int, Int, Double>>()
        for (i in groups.indices) {
            for (j in i + 1 until groups.size) {
                val a = groups[i]
                val b = groups[j]
                if (a.platforms.any { it in b.platforms }) continue
                if (a.signature != b.signature) continue
                // 괄호만 다른데 2단계에서 묶지 않은 것은 사이즈 등이 섞여 애매한 경우라 그대로 둔다
                if (a.base == b.base) continue
                val score = NameMatcher.similarity(a.key, b.key)
                if (score >= fuzzyThreshold) candidates.add(Triple(i, j, score))
            }
        }
        candidates.sortByDescending { it.third }
        val parent = IntArray(groups.size) { it }
        fun root(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            return r
        }
        for ((i, j, _) in candidates) {
            val ri = root(i)
            val rj = root(j)
            if (ri == rj) continue
            val a = groups[ri]
            val b = groups[rj]
            if (a.platforms.any { it in b.platforms }) continue
            a.platforms.addAll(b.platforms)
            a.items.addAll(b.items)
            parent[rj] = ri
        }
        return groups.indices.filter { root(it) == it }.map { groups[it].items }
    }

    private class Group<T>(val key: String, val platforms: MutableSet<Any>, val items: MutableList<T>) {
        val signature: String = signatureOf(key)
        var base: String = key
    }

    private val digits = Regex("\\d+")
    private val brackets = Regex("[(\\[{（][^)\\]}）]*[)\\]}）]")

    internal fun stripBrackets(name: String): String = brackets.replace(name, " ")

    /** 이름이 비슷해도 다른 품목으로 봐야 하는 표시: HOT/ICE, 숫자 */
    internal fun signatureOf(normalized: String): String {
        val ice = normalized.contains("ice") || normalized.contains("아이스")
        val hot = normalized.contains("hot") || normalized.contains("핫")
        val nums = digits.findAll(normalized).joinToString(",") { it.value }
        return "$ice/$hot/$nums"
    }
}
