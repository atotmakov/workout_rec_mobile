package com.workoutrec.log

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workoutrec.workout.DisplaySet
import com.workoutrec.workout.History
import com.workoutrec.workout.InvalidReason
import com.workoutrec.workout.LastTime
import com.workoutrec.workout.LiveSetTime
import com.workoutrec.workout.Parsed
import com.workoutrec.workout.Record
import com.workoutrec.workout.Reps
import com.workoutrec.workout.SetKey
import com.workoutrec.workout.SetRef
import com.workoutrec.workout.SheetTime
import com.workoutrec.workout.SyncState
import com.workoutrec.workout.Weight
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What the logging screen needs from the phone data. */
interface LoggingStore {
    val displaySets: Flow<List<DisplaySet>>
    suspend fun confirmSet(key: SetKey): String
}

/** A set row being filled (contracts/screens.md "Exercise logging"). */
data class SetRowState(
    val weightText: String,
    val repsText: String,
    val weightError: InvalidReason?,
    val repsError: InvalidReason?,
    val canConfirm: Boolean,
    /** Pre-filled from last time and not changed yet; shown in the "suggested" style (FR-012). */
    val weightSuggested: Boolean = false,
    val repsSuggested: Boolean = false,
)

/** A set of this exercise already logged today. */
data class DoneSet(val key: SetKey, val syncState: SyncState, val set: DisplaySet? = null)

data class LoggingState(
    val exercise: String,
    val done: List<DoneSet>,
    val rows: List<SetRowState>,
    val lastTime: LastTime? = null,
    val record: Record? = null,
    /** Default for the plan dialog: last time's set count, or 3 (FR-012). */
    val suggestedSetCount: Int = 3,
    /** False until the phone's data arrived; nothing else is meaningful before. */
    val loaded: Boolean = true,
)

/** Logging sets of one exercise (US1, US3; FR-003–FR-006, FR-011, FR-012). Unconfirmed rows live only here (FR-003). */
class ExerciseLoggingViewModel(
    private val exercise: String,
    private val store: LoggingStore,
    private val requestSync: () -> Unit,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {

    private data class Draft(
        val weight: String,
        val reps: String,
        val weightSuggested: Boolean = false,
        val repsSuggested: Boolean = false,
    )

    /** What only this screen knows. One value, so a confirmed row and its done set change together. */
    private data class Local(val drafts: List<Draft> = emptyList(), val saving: List<SetKey> = emptyList())

    private val local = MutableStateFlow(Local())

    /** The latest display sets, kept for timing, pre-fill and copying the last done set. */
    private var latestSets: List<DisplaySet> = emptyList()

    /** A plan made before the phone data arrived; applied on the first emission so it gets pre-filled. */
    private var loaded = false
    private var waitingPlan: Int? = null

    val state: StateFlow<LoggingState> = combine(store.displaySets, local) { sets, _ ->
        latestSets = sets
        if (!loaded) {
            loaded = true
            waitingPlan?.let { waitingPlan = null; applyPlan(it) }
        }
        val lastTime = lastTime(sets)
        // The plan above may just have changed it.
        val local = local.value
        LoggingState(
            exercise = exercise,
            done = doneToday(sets, local.saving),
            rows = local.drafts.map { it.toRow() },
            lastTime = lastTime,
            record = History.record(sets, exercise, zone()),
            suggestedSetCount = History.prefill(lastTime).plannedCount,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LoggingState(exercise, emptyList(), emptyList(), loaded = false))

    /** Planned rows, pre-filled from last time (FR-012). */
    fun plan(count: Int) {
        if (loaded) applyPlan(count) else waitingPlan = count
    }

    private fun applyPlan(count: Int) {
        val prefill = History.prefill(lastTime(latestSets))
        setDrafts(List(count.coerceIn(MIN_SETS, MAX_SETS)) { i ->
            prefill.valuesFor(i)?.let { (weight, reps) -> Draft(weight.format(locale()), reps.value.toString(), true, true) }
                ?: Draft("", "")
        })
    }

    private fun setDrafts(drafts: List<Draft>) {
        local.value = local.value.copy(drafts = drafts)
    }

    /** A new row copying the previous row, or the last done set when no rows are left. */
    fun addSet() {
        val previous = local.value.drafts.lastOrNull()
            ?: doneToday(latestSets).lastOrNull()?.let { Draft(it.key.weight.format(locale()), it.key.reps.value.toString()) }
            ?: Draft("", "")
        setDrafts(local.value.drafts + previous)
    }

    fun setWeight(index: Int, text: String) = update(index) { it.copy(weight = text, weightSuggested = false) }

    fun setReps(index: Int, text: String) = update(index) { it.copy(reps = text, repsSuggested = false) }

    /** From an empty or invalid field the stepper starts at the minimum (0 kg, 1 rep). */
    fun stepWeight(index: Int, direction: Int) = update(index) { draft ->
        val current = (Weight.parse(draft.weight) as? Parsed.Ok)?.value ?: Weight.ZERO
        draft.copy(weight = current.step(direction).format(locale()), weightSuggested = false)
    }

    fun stepReps(index: Int, direction: Int) = update(index) { draft ->
        val current = (Reps.parse(draft.reps) as? Parsed.Ok)?.value ?: Reps(Reps.MIN)
        draft.copy(reps = current.step(direction).value.toString(), repsSuggested = false)
    }

    /** Saves the set at once with its confirm time (FR-005, FR-006) and asks for a sync. */
    fun confirm(index: Int) {
        val draft = local.value.drafts.getOrNull(index) ?: return
        val weight = (Weight.parse(draft.weight) as? Parsed.Ok)?.value ?: return
        val reps = (Reps.parse(draft.reps) as? Parsed.Ok)?.value ?: return
        val time = LiveSetTime.next(clockMillis(), latestSets.maxOfOrNull { it.key.time })
        val key = SetKey(time, exercise, weight, reps)
        // The row turns into a done set at once; the store has the set only a moment later.
        local.value = local.value.let { Local(it.drafts.filterIndexed { i, _ -> i != index }, it.saving + key) }
        // Keep the next set's time unique even before the store emits the saved set.
        latestSets = latestSets + DisplaySet(key, SyncState.NOT_SYNCED, SetRef.Pending("", key))
        viewModelScope.launch {
            store.confirmSet(key)
            requestSync()
            // From here on the store shows it; kept here, it would come back after a delete.
            withTimeoutOrNull(SAVED_SHOWN_MS) { store.displaySets.first { sets -> sets.any { it.key == key } } }
            local.value = local.value.let { it.copy(saving = it.saving - key) }
        }
    }

    private fun update(index: Int, change: (Draft) -> Draft) {
        setDrafts(local.value.drafts.mapIndexed { i, draft -> if (i == index) change(draft) else draft })
    }

    private fun today() = SheetTime.workoutDay(Instant.ofEpochMilli(clockMillis()).epochSecond, zone())

    private fun lastTime(sets: List<DisplaySet>): LastTime? = History.lastTime(sets, exercise, today(), zone())

    /** Today's sets, with the ones still being [saving]; those can't be edited yet ([DoneSet.set] is null). */
    private fun doneToday(sets: List<DisplaySet>, saving: List<SetKey> = emptyList()): List<DoneSet> {
        val today = today()
        val stored = sets.filter { it.key.exercise == exercise && SheetTime.workoutDay(it.key.time, zone()) == today }
            .map { DoneSet(it.key, it.syncState, it) }
        val known = stored.mapTo(mutableSetOf()) { it.key }
        return (stored + saving.filter { it !in known }.map { DoneSet(it, SyncState.NOT_SYNCED) }).sortedBy { it.key.time }
    }

    private fun Draft.toRow(): SetRowState {
        val weightError = (Weight.parse(weight) as? Parsed.Invalid)?.reason
        val repsError = (Reps.parse(reps) as? Parsed.Invalid)?.reason
        return SetRowState(
            weightText = weight,
            repsText = reps,
            // An empty field is not an error to show; it only blocks confirming.
            weightError = weightError.takeIf { it != InvalidReason.EMPTY },
            repsError = repsError.takeIf { it != InvalidReason.EMPTY },
            canConfirm = weightError == null && repsError == null,
            weightSuggested = weightSuggested,
            repsSuggested = repsSuggested,
        )
    }

    private fun locale(): Locale = Locale.getDefault()

    private companion object {
        const val MIN_SETS = 1
        const val MAX_SETS = 20
        const val SAVED_SHOWN_MS = 2_000L
    }
}
