package com.workoutrec.flicker

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.workoutrec.workout.Exercise
import com.workoutrec.workout.LogRow
import com.workoutrec.workout.Reps
import com.workoutrec.workout.SetKey
import com.workoutrec.workout.Weight
import com.workoutrec.workout.data.WorkoutDatabase
import com.workoutrec.workout.data.WorkoutRepository
import java.util.Collections
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A sync moves a set from the waiting table to the downloaded rows in one transaction. Screens must
 * never see it half done: the set twice, or not at all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RepositoryFlickerTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), WorkoutDatabase::class.java).build()
    private var lastId = ""
    private val repository = WorkoutRepository(db.dao(), newId = { "p${System.nanoTime()}".also { lastId = it } })

    @After
    fun tearDown() = db.close()

    @Test
    fun `a set being synced is never shown twice or lost`() = runBlocking {
        val drills = listOf(Exercise("squat", "legs"))
        val seen = Collections.synchronizedList(mutableListOf<Int>())
        val watching = launch(Dispatchers.Default) { repository.displaySets.collect { seen += it.size } }
        val wrong = mutableListOf<String>()
        val rows = mutableListOf<LogRow>()
        repeat(40) { i ->
            val key = SetKey(1_000_000L + i, "squat", Weight.ofHundredths(4000), Reps(5))
            repository.confirmSet(key)
            withTimeout(5_000) { repository.displaySets.first { it.size == i + 1 } }
            delay(20)
            seen.clear()
            rows += LogRow(i + 2, key)
            repository.commit(drills, rows.toList(), listOf(lastId), emptyList())
            delay(40)
            seen.toList().filter { it != i + 1 }.forEach { wrong += "sync ${i + 1} showed $it sets" }
        }
        watching.cancel()
        assertEquals(emptyList<String>(), wrong)
    }
}
