package com.workoutrec.exercises

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import com.workoutrec.AppContainer
import com.workoutrec.R
import com.workoutrec.Routes
import com.workoutrec.log.LogRoutes
import com.workoutrec.log.PickerRoute
import com.workoutrec.log.PickerTags
import com.workoutrec.log.PlanTags
import com.workoutrec.monitoring.MonitoringSettings
import com.workoutrec.monitoring.SharedPreferencesStore
import com.workoutrec.nav.Tab
import com.workoutrec.nav.TabRoutes
import com.workoutrec.nav.mainTabs
import com.workoutrec.nav.selectTab
import com.workoutrec.workout.Exercise
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = SharedAddExerciseTest.TestApp::class)
class SharedAddExerciseTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    // Exercise real Room persistence and sync scheduling without starting production monitoring.
    class TestApp : Application(), Configuration.Provider {
        override val workManagerConfiguration get() = Configuration.Builder().build()
    }

    private val container by lazy {
        val app = ApplicationProvider.getApplicationContext<TestApp>()
        val store = SharedPreferencesStore(app.getSharedPreferences("exercise-test", 0))
        store.put(MonitoringSettings.KEY, false)
        AppContainer(app, MonitoringSettings(store))
    }
    private lateinit var nav: NavHostController

    private fun openLibrary() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = TabRoutes.MAIN) {
                mainTabs(
                    today = {
                        composable(Routes.HOME) {}
                        composable(
                            LogRoutes.LOGGING,
                            arguments = listOf(navArgument("sets") { type = NavType.IntType }),
                        ) {}
                    },
                    exercises = { exerciseLibrary(nav, container) },
                    history = { composable(LogRoutes.WORKOUTS) {} },
                    money = { composable(TabRoutes.MONEY) {} },
                )
            }
        }
        compose.runOnIdle { nav.selectTab(Tab.EXERCISES, reselect = false) }
    }

    private fun seed(vararg exercises: Exercise) = runBlocking {
        container.workoutRepository.replaceCaches(exercises.toList(), emptyList())
        withTimeout(5_000) {
            container.phoneData.first { it?.pickable?.size == exercises.size }
            container.syncStatus.first { it != null }
        }
    }

    @Test
    fun libraryAddOpensPickerWithEditableSearchAndPlansExistingExercise() {
        seed(Exercise("Bench press", "Chest"), Exercise("Squat", "Legs"))
        openLibrary()
        compose.onNodeWithTag(ExercisesTags.SEARCH).performTextInput("press")
        compose.onNodeWithTag(ExercisesTags.ADD).performClick()
        compose.onNodeWithTag(PickerTags.SEARCH).assertTextContains("press")
        compose.onNodeWithTag(PickerTags.item("Bench press")).performClick()
        compose.onNodeWithTag(PlanTags.DIALOG).assertExists()
        compose.onNodeWithTag(PlanTags.OK).performClick()
        compose.runOnIdle {
            assertEquals(LogRoutes.LOGGING, nav.currentDestination?.route)
            assertEquals("Bench press", nav.currentBackStackEntry?.arguments?.getString("exercise"))
            assertEquals(Routes.HOME, nav.previousBackStackEntry?.destination?.route)
        }
        assertEquals(0, runBlocking { container.workoutRepository.exerciseChangesNow().size })
    }

    @Test
    fun firstExerciseCanBeCreatedWithoutLeavingPicker() {
        seed()
        compose.setContent {
            PickerRoute(container, onBack = {}, onStart = { _, _ -> })
        }
        compose.onNodeWithText(compose.activity.getString(R.string.picker_add_exercises)).performClick()
        compose.onNodeWithTag(ExercisesTags.NAME).performTextInput("  Plank  ")
        compose.onNodeWithTag(ExercisesTags.SAVE).performClick()
        compose.onNodeWithTag(PlanTags.DIALOG).assertExists()
        compose.onNodeWithText(compose.activity.getString(R.string.plan_cancel)).performClick()
        compose.waitUntil(5_000) { container.phoneData.value?.pickable == listOf(Exercise("Plank", "")) }
        assertEquals(1, runBlocking { container.workoutRepository.exerciseChangesNow().size })
        assertEquals(0, container.phoneData.value!!.sets.size)
    }

    @Test
    fun librarySearchSurvivesBackAndSpecialCharacters() {
        seed(Exercise("Row", "Back"))
        openLibrary()
        val query = "Жим A/B & C + 50%"
        compose.onNodeWithTag(ExercisesTags.SEARCH).performTextInput(query)
        compose.onNodeWithTag(ExercisesTags.ADD).performClick()
        compose.onNodeWithTag(PickerTags.SEARCH).assertTextContains(query)
        compose.onNodeWithTag(PickerTags.CLEAR).performClick()
        compose.runOnIdle { nav.popBackStack() }
        compose.onNodeWithTag(ExercisesTags.SEARCH).assertTextContains(query)
    }

    @Test
    fun libraryPickerUsesActiveGroupAndPreventsHiddenDuplicates() {
        seed(Exercise("Row", "Back"), Exercise("Squat", "Legs"))
        openLibrary()
        compose.onNodeWithTag(ExercisesTags.ADD).performClick()
        compose.onNodeWithTag(PickerTags.chip("Back")).performClick()
        compose.onNodeWithTag(PickerTags.SEARCH).performTextInput("  SQUAT ")
        compose.onNodeWithTag(PickerTags.CREATE).assertDoesNotExist()
        compose.onNodeWithTag(PickerTags.CLEAR).performClick()
        compose.onNodeWithTag(PickerTags.SEARCH).performTextInput("  Cable row ")
        compose.onNodeWithTag(PickerTags.CREATE).performClick()
        compose.onNodeWithTag(ExercisesTags.GROUP).assertTextContains("Back")
        compose.onNodeWithTag(ExercisesTags.NAME).assertTextContains("Cable row")
        compose.onNodeWithTag(ExercisesTags.useSimilar("Row")).performClick()
        compose.onNodeWithTag(PlanTags.DIALOG).assertExists()
        assertEquals(0, runBlocking { container.workoutRepository.exerciseChangesNow().size })
    }
}
