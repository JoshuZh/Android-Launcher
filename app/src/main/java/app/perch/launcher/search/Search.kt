package app.perch.launcher.search

import java.text.Normalizer

/** Ranks app names against a query. Higher is better; null means no match. */
object Search {
    fun score(query: String, label: String): Int? {
        val q = normalize(query)
        val name = normalize(label)
        if (q.isEmpty() || name.isEmpty()) return null
        val words = name.split(' ')
        val initials = words.joinToString("") { it.take(1) }
        val squashed = name.replace(" ", "")
        val tight = q.replace(" ", "")
        return when {
            name == q -> 1000
            name.startsWith(q) -> 900 - name.length
            words.any { it.startsWith(q) } -> 800 - name.length
            tight.length > 1 && initials.startsWith(tight) -> 700 - name.length
            squashed.startsWith(tight) -> 650 - name.length
            squashed.contains(tight) -> 600 - name.length
            tight.length >= 3 && oneTypoFromPrefix(tight, squashed) -> 400 - name.length
            tight.length >= 3 && isSubsequence(tight, squashed) -> 300 - name.length
            else -> null
        }
    }

    /** Matches in order, breaking near ties by how often the app is opened. */
    fun <T> rank(query: String, items: List<T>, label: (T) -> String, use: (T) -> Double): List<T> =
        items.mapNotNull { item ->
            score(query, label(item))?.let { item to it + use(item).coerceAtMost(50.0) }
        }.sortedWith(compareByDescending<Pair<T, Double>> { it.second }.thenBy { label(it.first).lowercase() })
            .map { it.first }

    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()

    private fun isSubsequence(q: String, name: String): Boolean {
        var i = 0
        name.forEach { if (i < q.length && it == q[i]) i++ }
        return i == q.length
    }

    /** One wrong, missing, extra or swapped letter, compared with the start of the name. */
    private fun oneTypoFromPrefix(q: String, name: String): Boolean {
        val i = q.indices.firstOrNull { it >= name.length || q[it] != name[it] } ?: return true
        if (i == 0) return false
        val rest = name.drop(i)
        return rest.drop(1).startsWith(q.drop(i + 1)) || // wrong letter
            rest.startsWith(q.drop(i + 1)) || // extra letter
            rest.drop(1).startsWith(q.drop(i)) || // missing letter
            (i + 1 < q.length && rest.startsWith("${q[i + 1]}${q[i]}${q.drop(i + 2)}")) // swapped pair
    }
}
