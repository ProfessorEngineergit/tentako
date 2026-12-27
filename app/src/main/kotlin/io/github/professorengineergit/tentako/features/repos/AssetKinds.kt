package io.github.professorengineergit.tentako.features.repos

/** the endings of a release's files, to look at one kind when there are many */
internal object AssetKinds {
    private const val MANY = 8
    private val double = Regex("\\.tar\\.[a-z0-9]{1,4}$")

    /** null when what follows the last dot is part of a version */
    fun kind(name: String): String? {
        val low = name.lowercase()
        double.find(low)?.let { return it.value.drop(1) }
        return low.substringAfterLast('.', "").takeIf { end -> end.length in 1..12 && end.all { it.isLetterOrDigit() } && end.any { it.isLetter() } }
    }

    /** most frequent first, empty when a filter would not help */
    fun of(names: List<String>): List<Pair<String, Int>> =
        if (names.size <= MANY) emptyList()
        else names.mapNotNull(::kind).groupingBy { it }.eachCount().toList().sortedWith(compareBy({ -it.second }, { it.first })).takeIf { it.size > 1 }.orEmpty()
}
