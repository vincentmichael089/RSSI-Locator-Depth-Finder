package io.github.vincentmichael089.rssidepth.ui.capture

/**
 * Joins point numbers for display: "2", "1 and 2", "1, 2 and 3". [andWord] comes from a string
 * resource so the wording can be translated; the list is shown in ascending order, without repeats.
 */
fun joinPointNumbers(points: List<Int>, andWord: String): String {
    val sorted = points.distinct().sorted().map { it.toString() }
    return when (sorted.size) {
        0 -> ""
        1 -> sorted[0]
        else -> sorted.dropLast(1).joinToString(", ") + " " + andWord + " " + sorted.last()
    }
}
