package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.Macros

/** A searchable food: from the bundled database or your own list. */
data class FoodItem(
    val id: String,
    val name: String,
    val category: String,
    val per100: Macros,
    val servingGrams: Double? = null,
    val servingName: String? = null,
    val mine: Boolean = false,
)

object FoodSearch {
    private val splitter = Regex("[\\s,()/-]+")

    private fun words(s: String) = s.lowercase().split(splitter).filter { it.isNotBlank() }

    private fun isCjk(c: Char) = Character.UnicodeScript.of(c.code) == Character.UnicodeScript.HAN

    /**
     * Every query word must start a word of the name (English), or appear anywhere in it
     * (Chinese, which has no spaces). Plain foods rank first: your own foods, then names that start
     * with the query, then short names with few commas ("Rice, white, cooked" before
     * "Rice, white, long-grain, enriched, parboiled, cooked").
     */
    fun search(foods: List<FoodItem>, query: String, limit: Int = 40): List<FoodItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val qWords = words(q)
        return foods.asSequence()
            .mapNotNull { f ->
                val name = f.name.lowercase()
                val nameWords = words(name)
                val ok = qWords.all { w ->
                    if (w.any(::isCjk)) name.contains(w) else nameWords.any { it.startsWith(w) }
                }
                if (!ok) return@mapNotNull null
                var score = 0.0
                if (f.mine) score += 100
                if (name.startsWith(q)) score += 50
                if (nameWords.firstOrNull()?.let { first -> qWords.any { first == it || first == it + "s" } } == true) score += 25
                score -= name.count { it == ',' } * 6
                score -= name.length * 0.15
                f to score
            }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
            .toList()
    }

    /** Parses one line of the bundled database: id, name, category, kcal, protein, carbs, fat, serving grams, serving name. */
    fun parseLine(line: String): FoodItem? {
        val c = line.split('\t')
        if (c.size < 7) return null
        return FoodItem(
            id = c[0],
            name = c[1],
            category = c[2],
            per100 = Macros(c[3].toDoubleOrNull() ?: return null, c[4].toDoubleOrNull() ?: 0.0, c[5].toDoubleOrNull() ?: 0.0, c[6].toDoubleOrNull() ?: 0.0),
            servingGrams = c.getOrNull(7)?.toDoubleOrNull(),
            servingName = c.getOrNull(8)?.takeIf { it.isNotBlank() },
        )
    }
}
