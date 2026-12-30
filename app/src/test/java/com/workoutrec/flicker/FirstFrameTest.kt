package com.workoutrec.flicker

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.workoutrec.AppContainer
import com.workoutrec.exercises.ExercisesRoute
import com.workoutrec.exercises.ExercisesTags
import com.workoutrec.log.HistoryTags
import com.workoutrec.log.WorkoutsRoute
import com.workoutrec.monitoring.MonitoringSettings
import com.workoutrec.monitoring.SharedPreferencesStore
import com.workoutrec.workout.Exercise
import com.workoutrec.workout.LogRow
import com.workoutrec.workout.Reps
import com.workoutrec.workout.SetKey
import com.workoutrec.workout.Weight
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A tab opens on the phone's data: its "nothing here yet" text must not flash before the list. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FirstFrameTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var container: AppContainer

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        container = AppContainer(context, MonitoringSettings(SharedPreferencesStore(context.getSharedPreferences("test", Context.MODE_PRIVATE))))
        runBlocking {
            container.workoutRepository.replaceCaches(
                listOf(Exercise("squat", "legs")),
                listOf(LogRow(2, SetKey(1_760_000_000, "squat", Weight.ofHundredths(4000), Reps(5)))),
            )
            withTimeout(5_000) { container.phoneData.first { it?.sets?.isNotEmpty() == true } }
            withTimeout(5_000) { container.syncStatus.first { it != null } }
        }
    }

    /** The first frame, before any database answer can reach the screen. */
    private fun firstFrame(content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { compose.activity.setContent { content() } }
    }

    private fun SemanticsNodeInteraction.assertNotShown() = assertDoesNotExist()

    @Test
    fun `history opens on its days`() {
        firstFrame { WorkoutsRoute(container, onOpenDay = {}, onPastWorkout = {}, actions = {}) }
        compose.onNodeWithTag(HistoryTags.PAST_WORKOUT).assertExists()
        compose.onNodeWithTag(HistoryTags.EMPTY).assertNotShown()
    }

    @Test
    fun `exercises opens on its list`() {
        firstFrame { ExercisesRoute(container, onOpen = {}, onAdd = {}) }
        compose.onNodeWithTag(ExercisesTags.SCREEN).assertExists()
        compose.onNodeWithTag(ExercisesTags.EMPTY).assertNotShown()
    }
}
