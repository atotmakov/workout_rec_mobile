package com.workoutrec.workout

import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/** Result of a forgiving picker search: strong matches first, then looser similar matches. */
data class ExerciseSearchResult(
    val matches: List<Exercise>,
    val similar: List<Exercise>,
    /** True when the trimmed query already equals an existing exercise name (ignoring case). */
    val hasExactNameMatch: Boolean,
)

/**
 * Forgiving, locale-friendly exercise matching (word-order independent, Russian `ё`/`е` folded,
 * punctuation/hyphens ignored, muscle-group aware, with light typo tolerance).
 */
object ExerciseSearch {

    private const val MAX_SIMILAR_SEARCH = 5
    private const val MAX_SIMILAR_CREATE = 3

    /** Lowercase, Russian `ё` → `е`, non-alphanumeric → single space. */
    fun normalize(text: String): String {
        val sb = StringBuilder(text.length)
        var lastSpace = true
        for (ch in text.lowercase(Locale.ROOT)) {
            val mapped = if (ch == 'ё') 'е' else ch
            if (mapped.isLetterOrDigit()) {
                sb.append(mapped)
                lastSpace = false
            } else if (!lastSpace) {
                sb.append(' ')
                lastSpace = true
            }
        }
        return sb.toString().trim()
    }

    /** Normalized text with all spaces removed (so "pullup" matches "Pull-up"). */
    fun compact(text: String): String = normalize(text).replace(" ", "")

    fun tokens(text: String): List<String> = normalize(text).split(' ').filter { it.isNotEmpty() }

    /**
     * Searches [exercises] for [query].
     * - [ExerciseSearchResult.matches]: every query token matches the name or muscle group (or compact match).
     * - [ExerciseSearchResult.similar]: partial token overlap or close edit distance on name.
     */
    fun search(query: String, exercises: List<Exercise>, allExercises: List<Exercise> = exercises): ExerciseSearchResult {
        val trimmed = query.trim()
        val hasExact = allExercises.any { it.name.trim().equals(trimmed, ignoreCase = true) }
        val qTokens = tokens(trimmed)
        val qCompact = compact(trimmed)
        if (qTokens.isEmpty()) {
            return ExerciseSearchResult(matches = exercises, similar = emptyList(), hasExactNameMatch = hasExact)
        }

        val strong = mutableListOf<Pair<Int, Exercise>>()
        val loose = mutableListOf<Pair<Int, Exercise>>()

        for (exercise in exercises) {
            val nameTokens = tokens(exercise.name)
            val groupTokens = tokens(exercise.muscleGroup)
            val allTokens = nameTokens + groupTokens
            val nameCompact = compact(exercise.name)

            val allInName = qTokens.all { qt -> nameTokens.any { it.contains(qt) } }
            val compactInName = qCompact.length >= 3 && nameCompact.contains(qCompact)
            val allInNameOrGroup = qTokens.all { qt -> allTokens.any { it.contains(qt) } }

            when {
                allInName || compactInName -> {
                    val rank = when {
                        normalize(exercise.name) == normalize(trimmed) || nameCompact == qCompact -> 0
                        nameTokens.firstOrNull()?.startsWith(qTokens.first()) == true -> 1
                        else -> 2
                    }
                    strong += rank to exercise
                }
                allInNameOrGroup -> strong += 3 to exercise
                else -> {
                    val simScore = similarityScore(qTokens, qCompact, nameTokens, nameCompact)
                    if (simScore != null) loose += simScore to exercise
                }
            }
        }

        return ExerciseSearchResult(
            matches = strong.sortedBy { it.first }.map { it.second },
            similar = loose.sortedBy { it.first }.take(MAX_SIMILAR_SEARCH).map { it.second },
            hasExactNameMatch = hasExact,
        )
    }

    /**
     * Finds existing exercises similar to [name] being created/renamed so the user can pick an
     * existing one instead of creating an accidental duplicate. Exact case-insensitive duplicates
     * are excluded (those are handled by `ExerciseRules.check`).
     */
    fun similarForCreate(
        name: String,
        muscleGroup: String,
        exercises: List<Exercise>,
        excluding: String? = null,
    ): List<Exercise> {
        val trimmed = name.trim()
        val qTokens = tokens(trimmed)
        val qCompact = compact(trimmed)
        if (qCompact.length < 2) return emptyList()
        if (exercises.any { it.name != excluding && it.name.trim().equals(trimmed, ignoreCase = true) }) return emptyList()
        val normGroup = normalize(muscleGroup)

        val candidates = mutableListOf<Pair<Int, Exercise>>()
        for (exercise in exercises) {
            if (exercise.name == excluding) continue
            if (exercise.name.trim().equals(trimmed, ignoreCase = true)) continue

            val nameTokens = tokens(exercise.name)
            val nameCompact = compact(exercise.name)
            val sameGroup = normGroup.isNotEmpty() && normalize(exercise.muscleGroup) == normGroup

            val score = when {
                nameCompact == qCompact || normalize(exercise.name) == normalize(trimmed) -> 0
                qCompact.length >= 4 && (nameCompact.contains(qCompact) || qCompact.contains(nameCompact)) -> 10
                qTokens.all { qt -> nameTokens.any { it.contains(qt) } } -> 15
                else -> similarityScore(qTokens, qCompact, nameTokens, nameCompact)?.let { 20 + it }
            }
            if (score != null) {
                val adjusted = if (sameGroup) score - 5 else score
                candidates += adjusted to exercise
            }
        }

        return candidates.sortedBy { it.first }.take(MAX_SIMILAR_CREATE).map { it.second }
    }

    /**
     * Character ranges in [text] that match any token of [query], folding case and Russian `ё`/`е`.
     * Used to highlight matched words in picker search results.
     */
    fun matchRanges(text: String, query: String): List<IntRange> {
        val qTokens = tokens(query).filter { it.length >= 2 }.ifEmpty { tokens(query) }
        if (qTokens.isEmpty()) return emptyList()
        val folded = buildString(text.length) {
            for (ch in text.lowercase(Locale.ROOT)) append(if (ch == 'ё') 'е' else ch)
        }
        val ranges = mutableListOf<IntRange>()
        for (token in qTokens) {
            var start = 0
            while (true) {
                val idx = folded.indexOf(token, start)
                if (idx < 0) break
                ranges += idx until (idx + token.length)
                start = idx + token.length
            }
        }
        if (ranges.isEmpty()) return emptyList()
        val sorted = ranges.sortedBy { it.first }
        val merged = mutableListOf(sorted.first())
        for (next in sorted.drop(1)) {
            val last = merged.last()
            if (next.first <= last.last + 1) {
                merged[merged.lastIndex] = last.first..maxOf(last.last, next.last)
            } else {
                merged += next
            }
        }
        return merged
    }

    private fun similarityScore(
        qTokens: List<String>,
        qCompact: String,
        nameTokens: List<String>,
        nameCompact: String,
    ): Int? {
        // Shared meaningful token (e.g. "press" in "press incline" vs "Bench press")
        val meaningful = qTokens.filter { it.length >= 3 }
        val sharedCount = meaningful.count { qt -> nameTokens.any { nt -> nt.contains(qt) || (nt.length >= 3 && qt.contains(nt)) } }
        if (sharedCount > 0) return 10 - sharedCount.coerceAtMost(5)

        // Fuzzy typo tolerance on individual tokens (e.g. "bnech" -> "bench")
        var bestDistance: Int? = null
        for (qt in qTokens) {
            val maxDist = maxEditDistance(qt.length)
            if (maxDist == 0) continue
            for (nt in nameTokens) {
                if (abs(nt.length - qt.length) > maxDist) continue
                val d = levenshtein(qt, nt, maxDist)
                if (d <= maxDist && (bestDistance == null || d < bestDistance)) bestDistance = d
            }
        }
        if (bestDistance != null) return 20 + bestDistance

        // Whole compact string typo tolerance (e.g. "pulup" -> "pullup")
        val maxWhole = maxEditDistance(qCompact.length)
        if (maxWhole > 0 && abs(nameCompact.length - qCompact.length) <= maxWhole) {
            val d = levenshtein(qCompact, nameCompact, maxWhole)
            if (d <= maxWhole) return 25 + d
        }
        return null
    }

    private fun maxEditDistance(length: Int): Int = when {
        length >= 6 -> 2
        length >= 4 -> 1
        else -> 0
    }

    /** Bounded Damerau-Levenshtein distance (adjacent swap counts as 1 typo). */
    private fun levenshtein(a: String, b: String, limit: Int): Int {
        if (a == b) return 0
        if (abs(a.length - b.length) > limit) return limit + 1
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) {
            var rowMin = dp[i][0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var value = min(min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    value = min(value, dp[i - 2][j - 2] + 1)
                }
                dp[i][j] = value
                if (value < rowMin) rowMin = value
            }
            if (rowMin > limit) return limit + 1
        }
        return dp[a.length][b.length]
    }
}
