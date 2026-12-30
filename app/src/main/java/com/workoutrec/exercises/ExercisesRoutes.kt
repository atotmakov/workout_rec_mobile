package com.workoutrec.exercises

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.workoutrec.AppContainer
import com.workoutrec.R
import com.workoutrec.log.PickerRoute
import com.workoutrec.log.shownData
import com.workoutrec.log.shownSyncStatus
import com.workoutrec.log.startLogging
import com.workoutrec.log.zone
import com.workoutrec.nav.TabRoutes
import com.workoutrec.workout.DisplayModel
import com.workoutrec.workout.ExerciseSearch
import com.workoutrec.workout.History
import com.workoutrec.workout.data.PhoneData
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Keep the picker on this tab's stack until the user confirms a plan (feature 008). */
fun NavGraphBuilder.exerciseLibrary(
    nav: NavController,
    container: AppContainer,
    actions: @Composable () -> Unit = {},
) {
    composable(TabRoutes.EXERCISES) {
        ExercisesRoute(
            container,
            onOpen = { nav.navigate(TabRoutes.exercise(it)) },
            onAdd = { nav.navigate(TabRoutes.addExercise(it)) },
            actions = actions,
        )
    }
    composable(
        TabRoutes.ADD_EXERCISE,
        arguments = listOf(navArgument("query") { type = NavType.StringType; defaultValue = "" }),
    ) { entry ->
        PickerRoute(
            container,
            onBack = { nav.popBackStack() },
            onStart = nav::startLogging,
            initialQuery = entry.arguments?.getString("query").orEmpty(),
        )
    }
}

/** The Exercises tab's first screen (feature 004 US3). */
@Composable
fun ExercisesRoute(
    container: AppContainer,
    onOpen: (String) -> Unit,
    onAdd: (String) -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {},
) {
    val data = container.shownData() ?: return
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    ExercisesScreen(
        exercises = data.exercises,
        onOpen = onOpen,
        onAdd = onAdd,
        // Pulling down re-reads the drills tab with a sync (spec US3 scenario 4).
        onRefresh = {
            scope.launch {
                refreshing = true
                try {
                    withContext(Dispatchers.Default) {
                        container.diagnosticLog.write("exercises pulled to refresh")
                        container.syncScheduler.runNow()
                    }
                } finally {
                    refreshing = false
                }
            }
        },
        modifier = modifier,
        refreshing = refreshing,
        actions = actions,
    )
}

/** One exercise with rename and delete (feature 004 US3 scenarios 5–9). */
@Composable
fun ExerciseDetailRoute(
    container: AppContainer,
    name: String,
    onBack: () -> Unit,
    onLogToday: (String) -> Unit,
    onRenamed: (String) -> Unit,
    actions: @Composable () -> Unit = {},
) {
    val data = container.shownData() ?: return
    val zone = (container.shownSyncStatus() ?: return).zone()
    val scope = rememberCoroutineScope()
    var renaming by rememberSaveable { mutableStateOf(false) }
    // Renamed or deleted, the exercise is gone from the data a moment before this screen closes:
    // until then it stays as it was, instead of an empty screen.
    val latest = remember { mutableStateOf<PhoneData?>(null) }
    if (latest.value == null || data.exercises.any { it.name == name }) latest.value = data
    val shown = latest.value ?: return
    val exercise = shown.exercises.firstOrNull { it.name == name } ?: return
    val lastTime = remember(shown.sets, name, zone) { History.lastTime(shown.sets, name, LocalDate.now(zone), zone) }
    val record = remember(shown.sets, name, zone) { History.record(shown.sets, name, zone) }
    ExerciseDetailScreen(
        exercise = exercise,
        lastTime = lastTime,
        record = record,
        onLogToday = { onLogToday(name) },
        onRename = { renaming = true },
        onDelete = {
            scope.launch {
                container.workoutRepository.deleteExercise(name)
                container.syncScheduler.requestSync()
            }
            onBack()
        },
        onBack = onBack,
        actions = actions,
    )
    if (renaming) {
        val all = shown.exercises
        val lastDates = remember(shown.sets, zone) { DisplayModel.lastLoggedDates(shown.sets, zone) }
        ExerciseDialog(
            title = stringResource(R.string.exercise_rename_title),
            initialName = exercise.name,
            initialGroup = exercise.muscleGroup,
            groups = all.map { it.muscleGroup }.filter { it.isNotBlank() }.distinct(),
            check = { newName, group -> ExerciseRules.check(newName, group, all, renaming = name) },
            similar = { newName, group -> ExerciseSearch.similarForCreate(newName, group, shown.pickable, excluding = name) },
            lastDates = lastDates,
            onSave = { newName, group ->
                renaming = false
                scope.launch {
                    container.workoutRepository.renameExercise(name, newName, group)
                    container.syncScheduler.requestSync()
                    if (newName != name) onRenamed(newName)
                }
            },
            onDismiss = { renaming = false },
        )
    }
}
