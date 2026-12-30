package com.workoutrec.log

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavController
import com.workoutrec.AppContainer
import com.workoutrec.R
import com.workoutrec.Routes
import com.workoutrec.exercises.ExerciseDialog
import com.workoutrec.exercises.ExerciseRules
import com.workoutrec.monitoring.ProfileTarget
import com.workoutrec.monitoring.ScreenProfile
import com.workoutrec.sync.RefreshPolicy
import com.workoutrec.sync.SyncStatus
import com.workoutrec.workout.DayStatusRules
import com.workoutrec.workout.DisplayModel
import com.workoutrec.workout.DisplaySet
import com.workoutrec.workout.ExerciseSearch
import com.workoutrec.workout.History
import com.workoutrec.workout.Parsed
import com.workoutrec.workout.Reps
import com.workoutrec.workout.SetValues
import com.workoutrec.workout.Weight
import com.workoutrec.workout.data.PhoneData
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Navigation routes of the logging screens (contracts/screens.md "Navigation"). */
object LogRoutes {
    /** Feature 004: [picker] with an exercise opens its plan sets dialog at once ("Log today"). */
    const val PICKER = "picker?exercise={exercise}"
    fun picker(exercise: String? = null) = if (exercise == null) "picker" else "picker?exercise=${android.net.Uri.encode(exercise)}"
    const val WORKOUTS = "workouts"
    const val PAST_WORKOUT = "past-workout"
    const val DAY = "day/{date}"
    fun day(date: LocalDate) = "day/$date"
    const val LOGGING = "log/{exercise}?sets={sets}"
    fun logging(exercise: String, sets: Int) = "log/${android.net.Uri.encode(exercise)}?sets=$sets"
}

/** From either picker, Back after logging returns directly to today's workout. */
fun NavController.startLogging(exercise: String, sets: Int) {
    navigate(LogRoutes.logging(exercise, sets)) { popUpTo(Routes.HOME) }
}

/** Signs in again when sync needs it; `MainActivity` provides it for every screen's sync icon. */
val LocalSyncSignIn = staticCompositionLocalOf<() -> Unit> { {} }

/** The top-bar sync icon with this phone's sync state (redesign brief 1a). */
@Composable
fun SyncStatusAction(container: AppContainer) {
    val status = container.shownSyncStatus() ?: return
    val data = container.shownData() ?: return
    val scope = rememberCoroutineScope()
    SyncStatusButton(
        pendingCount = data.waitingCount,
        phase = status.phase,
        lastSuccessAt = status.lastSuccessAt,
        zone = status.zone(),
        onSyncNow = {
            scope.launch {
                // Off the main thread: a sync parses the whole log (research R7).
                withContext(Dispatchers.Default) {
                    container.diagnosticLog.write("sync now tapped")
                    container.syncScheduler.runNow()
                }
            }
        },
        onSignIn = LocalSyncSignIn.current,
    )
}

/** The phone's data as it is right now, from the first frame on; null only before the first read. */
@Composable
fun AppContainer.shownData(): PhoneData? = phoneData.collectAsState().value

/** The sync status, like [shownData]. */
@Composable
fun AppContainer.shownSyncStatus(): SyncStatus? = syncStatus.collectAsState().value

/** Day grouping uses the spreadsheet's time zone once known (research R8). */
fun SyncStatus.zone(): ZoneId =
    sheet?.timeZone?.let { tz -> try { ZoneId.of(tz) } catch (e: DateTimeException) { null } } ?: ZoneId.systemDefault()

/** Today's workout as the main screen content (FR-000). */
@Composable
fun TodayRoute(
    container: AppContainer,
    onAddExercise: () -> Unit,
    onOpenExercise: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Feature 003 FR-011: opening Today until its first frame; leaving earlier drops the profile.
    val openProfile = remember { ScreenProfile { container.monitoring.beginProfile(ProfileTarget.TODAY_OPEN) }.also { it.entered() } }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        openProfile.shown()
    }
    DisposableEffect(Unit) { onDispose { openProfile.left() } }
    val data = container.shownData() ?: return
    val status = container.shownSyncStatus() ?: return
    val zone = status.zone()
    val groups = remember(data.sets, zone) { DisplayModel.today(data.sets, LocalDate.now(zone), zone) }
    // Research R7: on start and resume, sync when sets wait or the last sync is 5+ minutes old.
    LifecycleResumeEffect(Unit) {
        val waiting = DisplayModel.pendingCount(data.pending)
        if (RefreshPolicy.shouldSync(status.lastSuccessAt, System.currentTimeMillis(), waiting)) container.syncScheduler.requestSync()
        onPauseOrDispose {}
    }
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    val refresh: () -> Unit = {
        scope.launch {
            refreshing = true
            try {
                // Off the main thread: a sync parses the whole log (research R7).
                withContext(Dispatchers.Default) {
                    container.diagnosticLog.write("pulled to refresh")
                    container.syncScheduler.runNow()
                }
            } finally {
                refreshing = false
            }
        }
    }
    // Feature 006 US1: today's Paid/Free, saved at once and sent with the next sync.
    TodayScreen(
        groups, onAddExercise, onOpenExercise, modifier, refreshing = refreshing, onRefresh = refresh,
        header = {
            SyncNoticeList(data.notices, onDismiss = { id -> scope.launch { container.workoutRepository.dismissNotice(id) } })
        },
        today = LocalDate.now(zone),
        statuses = data.statusByDate,
        onDayStatus = { status ->
            scope.launch {
                container.workoutRepository.setStatus(LocalDate.now(zone), status)
                container.syncScheduler.requestSync()
            }
        },
    )
}

/** The History tab's first screen (feature 004 US2); [actions] are the sync icon and the avatar. */
@Composable
fun WorkoutsRoute(
    container: AppContainer,
    onOpenDay: (LocalDate) -> Unit,
    onPastWorkout: () -> Unit,
    actions: @Composable () -> Unit,
) {
    val data = container.shownData() ?: return
    val zone = (container.shownSyncStatus() ?: return).zone()
    val days = remember(data.sets, zone, data.statuses) { DisplayModel.pastDays(data.sets, LocalDate.now(zone), zone, data.statuses) }
    HistoryScreen(days, onOpenDay, onPastWorkout, actions = actions)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayRoute(container: AppContainer, date: LocalDate, onBack: () -> Unit) {
    val data = container.shownData() ?: return
    val zone = (container.shownSyncStatus() ?: return).zone()
    val groups = remember(data.sets, date, zone) { DisplayModel.day(data.sets, date, zone) }
    // Feature 006 US3: the day's status, the same stored value Today's control shows.
    val dayStatus = remember(data.statusByDate, date) { DayStatusRules.shown(date, data.statusByDate) }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<DisplaySet?>(null) }
    val locale = LocalConfiguration.current.locales[0]
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))) },
                navigationIcon = { TextButton(onClick = onBack) { Text("←") } },
                actions = { SyncStatusAction(container) },
            )
        },
    ) { padding ->
        DayDetailScreen(
            groups, onEditSet = { editing = it }, modifier = Modifier.padding(padding), status = dayStatus,
            onStatus = { changed ->
                scope.launch {
                    container.workoutRepository.setStatus(date, changed)
                    container.syncScheduler.requestSync()
                }
            },
        )
    }
    editing?.let { set -> EditSetRoute(container, set, zone, onDone = { editing = null }) }
}

/** The edit dialog wired to the repository; invalid values keep the dialog open (FR-004). */
@Composable
fun EditSetRoute(container: AppContainer, set: DisplaySet, zone: ZoneId, onDone: () -> Unit) {
    val exercises = container.shownData()?.pickable ?: return
    val scope = rememberCoroutineScope()
    EditSetDialog(
        set = set,
        exercises = exercises,
        zone = zone,
        onSave = { exercise, weightText, repsText ->
            val weight = (Weight.parse(weightText) as? Parsed.Ok)?.value
            val reps = (Reps.parse(repsText) as? Parsed.Ok)?.value
            if (weight != null && reps != null) {
                scope.launch {
                    container.workoutRepository.editSet(set.ref, SetValues(exercise, weight, reps))
                    container.syncScheduler.requestSync()
                }
                onDone()
            }
        },
        onDelete = {
            scope.launch {
                container.workoutRepository.deleteSet(set.ref)
                container.syncScheduler.requestSync()
            }
            onDone()
        },
        onDismiss = onDone,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickerRoute(
    container: AppContainer,
    onBack: () -> Unit,
    onStart: (exercise: String, sets: Int) -> Unit,
    preselected: String? = null,
    initialQuery: String = "",
) {
    val data = container.shownData() ?: return
    val zone = (container.shownSyncStatus() ?: return).zone()
    val scope = rememberCoroutineScope()
    val sets = data.sets
    val lastDates = remember(sets, zone) { DisplayModel.lastLoggedDates(sets, zone) }
    var picked by rememberSaveable { mutableStateOf(preselected) }
    var creatingName by rememberSaveable { mutableStateOf<String?>(null) }
    var creatingGroup by rememberSaveable { mutableStateOf("") }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.picker_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text("←") } },
                actions = { SyncStatusAction(container) },
            )
        },
    ) { padding ->
        ExercisePicker(
            exercises = data.pickable,
            recent = remember(sets) { DisplayModel.recentExercises(sets) },
            onPick = { picked = it },
            initialQuery = initialQuery,
            modifier = Modifier.padding(padding),
            lastDates = lastDates,
            onCreateExercise = { initialName, initialGroup ->
                creatingName = initialName
                creatingGroup = initialGroup
            },
        )
    }
    creatingName?.let { initialName ->
        ExerciseDialog(
            title = stringResource(R.string.exercise_add_title),
            initialName = initialName,
            initialGroup = creatingGroup,
            groups = data.exercises.map { it.muscleGroup }.filter { it.isNotBlank() }.distinct(),
            check = { name, group -> ExerciseRules.check(name, group, data.exercises) },
            similar = { name, group -> ExerciseSearch.similarForCreate(name, group, data.pickable) },
            lastDates = lastDates,
            onUseExisting = { existing ->
                creatingName = null
                picked = existing
            },
            onSave = { name, group ->
                creatingName = null
                scope.launch {
                    container.workoutRepository.addExercise(name, group)
                    container.syncScheduler.requestSync()
                }
                picked = name
            },
            onDismiss = { creatingName = null },
        )
    }
    picked?.let { exercise ->
        val initial = remember(sets, exercise, zone) {
            History.prefill(History.lastTime(sets, exercise, LocalDate.now(zone), zone)).plannedCount
        }
        PlanSetsDialog(initial = initial, onConfirm = { onStart(exercise, it); picked = null }, onDismiss = { picked = null })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoggingRoute(container: AppContainer, exercise: String, plannedSets: Int, onBack: () -> Unit) {
    val zone = (container.shownSyncStatus() ?: return).zone()
    val viewModel: ExerciseLoggingViewModel = viewModel(
        key = "logging:$exercise",
        factory = viewModelFactory {
            initializer {
                ExerciseLoggingViewModel(
                    exercise = exercise,
                    store = container.workoutRepository,
                    requestSync = container.syncScheduler::requestSync,
                    zone = { zone },
                )
            }
        },
    )
    var planned by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!planned && plannedSets > 0) viewModel.plan(plannedSets)
        planned = true
    }
    val state by viewModel.state.collectAsState()
    var editing by remember { mutableStateOf<DisplaySet?>(null) }
    editing?.let { set -> EditSetRoute(container, set, zone, onDone = { editing = null }) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(exercise) },
                navigationIcon = { TextButton(onClick = onBack) { Text("←") } },
                actions = { SyncStatusAction(container) },
            )
        },
    ) { padding ->
        // "First time with this exercise" and no rows would flash before the phone's data.
        if (!state.loaded) return@Scaffold
        ExerciseLoggingScreen(
            state = state,
            actions = object : LoggingActions {
                override fun onWeightChange(index: Int, text: String) = viewModel.setWeight(index, text)
                override fun onRepsChange(index: Int, text: String) = viewModel.setReps(index, text)
                override fun onStepWeight(index: Int, direction: Int) = viewModel.stepWeight(index, direction)
                override fun onStepReps(index: Int, direction: Int) = viewModel.stepReps(index, direction)
                override fun onConfirm(index: Int) = viewModel.confirm(index)
                override fun onAddSet() = viewModel.addSet()
                override fun onEditDone(index: Int) { editing = state.done.getOrNull(index)?.set }
            },
            modifier = Modifier.padding(padding),
        )
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PastWorkoutRoute(container: AppContainer, onDone: () -> Unit) {
    val data = container.shownData() ?: return
    val zone = (container.shownSyncStatus() ?: return).zone()
    val viewModel: PastWorkoutViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                PastWorkoutViewModel(container.workoutRepository, container.syncScheduler::requestSync, zone = { zone })
            }
        },
    )
    val state by viewModel.state.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.past_workout_title)) },
                navigationIcon = { TextButton(onClick = onDone) { Text("←") } },
                actions = { SyncStatusAction(container) },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            if (state.date == null) {
                PastWorkoutDialog(
                    initialDate = LocalDate.now(zone).minusDays(1),
                    onStart = { date, start, duration, dayStatus -> viewModel.setup(date, start, duration, dayStatus) },
                    onDismiss = onDone,
                    statuses = data.statusByDate,
                )
            } else {
                PastWorkoutEditor(
                    state = state,
                    exercises = data.pickable,
                    onAddSet = viewModel::addSet,
                    onRemoveSet = viewModel::removeSet,
                    onSave = { if (viewModel.save()) onDone() },
                    onCancel = { viewModel.cancel(); onDone() },
                    zone = zone,
                )
            }
        }
    }
}
