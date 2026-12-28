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
import com.workoutrec.AppContainer
import com.workoutrec.R
import com.workoutrec.log.shownData
import com.workoutrec.log.shownSyncStatus
import com.workoutrec.log.zone
import com.workoutrec.workout.DisplayModel
import com.workoutrec.workout.ExerciseSearch
import com.workoutrec.workout.History
import com.workoutrec.workout.data.PhoneData
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Exercises tab's first screen with the add dialog (feature 004 US3). */
@Composable
fun ExercisesRoute(container: AppContainer, onOpen: (String) -> Unit, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) {
    val data = container.shownData() ?: return
    val zone = (container.shownSyncStatus() ?: return).zone()
    val exercises = data.exercises
    val lastDates = remember(data.sets, zone) { DisplayModel.lastLoggedDates(data.sets, zone) }
    val scope = rememberCoroutineScope()
    var adding by rememberSaveable { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    ExercisesScreen(
        exercises = exercises,
        onOpen = onOpen,
        onAdd = { adding = true },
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
    if (adding) {
        ExerciseDialog(
            title = stringResource(R.string.exercise_add_title),
            initialName = "",
            initialGroup = "",
            groups = exercises.map { it.muscleGroup }.filter { it.isNotBlank() }.distinct(),
            check = { name, group -> ExerciseRules.check(name, group, exercises) },
            similar = { name, group -> ExerciseSearch.similarForCreate(name, group, data.pickable) },
            lastDates = lastDates,
            onUseExisting = { existing ->
                adding = false
                onOpen(existing)
            },
            onSave = { name, group ->
                adding = false
                scope.launch {
                    container.workoutRepository.addExercise(name, group)
                    container.syncScheduler.requestSync()
                }
            },
            onDismiss = { adding = false },
        )
    }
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
