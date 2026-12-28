package com.workoutrec.workout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseSearchTest {

    private val exercises = listOf(
        Exercise("Bench press", "Chest"),
        Exercise("Incline dumbbell press", "Chest"),
        Exercise("Dips", "Chest"),
        Exercise("Bent-over row", "Back"),
        Exercise("Pull-up", "Back"),
        Exercise("Lat pulldown", "Back"),
        Exercise("Squat", "Legs"),
        Exercise("Leg press", "Legs"),
        Exercise("Жим лёжа", "Грудь"),
        Exercise("Жим гантелей на наклонной", "Грудь"),
    )

    @Test
    fun `matches words in any order and puts partial overlaps in similar`() {
        val res = ExerciseSearch.search("press incline", exercises)
        assertEquals(listOf("Incline dumbbell press"), res.matches.map { it.name })
        assertTrue(res.similar.map { it.name }.containsAll(listOf("Bench press", "Leg press")))
        assertFalse(res.hasExactNameMatch)
    }

    @Test
    fun `normalizes Russian yo to ye and ignores hyphens`() {
        assertEquals(listOf("Жим лёжа"), ExerciseSearch.search("жим лежа", exercises).matches.map { it.name })
        assertEquals(listOf("Жим гантелей на наклонной"), ExerciseSearch.search("наклонной жим", exercises).matches.map { it.name })
        assertEquals(listOf("Pull-up"), ExerciseSearch.search("pullup", exercises).matches.map { it.name })
    }

    @Test
    fun `searches across muscle group as well as name`() {
        val res = ExerciseSearch.search("back", exercises)
        assertEquals(listOf("Bent-over row", "Pull-up", "Lat pulldown"), res.matches.map { it.name })
    }

    @Test
    fun `finds close typo matches in similar`() {
        val res = ExerciseSearch.search("bnech", exercises)
        assertTrue(res.matches.isEmpty())
        assertEquals(listOf("Bench press"), res.similar.map { it.name })
    }

    @Test
    fun `similarForCreate surfaces near-duplicates and shared-word exercises without blocking`() {
        assertEquals(
            listOf("Pull-up"),
            ExerciseSearch.similarForCreate("Pullup", "Back", exercises).map { it.name },
        )
        assertEquals(
            "Жим лёжа",
            ExerciseSearch.similarForCreate("Жим лежа", "Грудь", exercises).first().name,
        )
        val benchSimilar = ExerciseSearch.similarForCreate("Barbell bench", "Chest", exercises).map { it.name }
        assertEquals("Bench press", benchSimilar.first())
    }

    @Test
    fun `similarForCreate skips exact case-insensitive match and renamed self`() {
        assertTrue(ExerciseSearch.similarForCreate("bench press", "Chest", exercises).isEmpty())
        val renamingBench = ExerciseSearch.similarForCreate("Bench", "Chest", exercises, excluding = "Bench press")
        assertFalse(renamingBench.any { it.name == "Bench press" })
    }

    @Test
    fun `matchRanges highlights folded Russian yo and reversed tokens`() {
        val ranges = ExerciseSearch.matchRanges("Incline dumbbell press", "press incline")
        assertEquals(listOf(0..6, 17..21), ranges)
        val ruRanges = ExerciseSearch.matchRanges("Жим лёжа", "лежа")
        assertEquals(listOf(4..7), ruRanges)
    }
}
