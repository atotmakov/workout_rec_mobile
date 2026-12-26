package com.workoutrec.log

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.workoutrec.R
import com.workoutrec.workout.InvalidReason
import com.workoutrec.workout.LastTime
import com.workoutrec.workout.Record
import com.workoutrec.workout.SetKey
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Test tags of contracts/screens.md "Exercise logging". */
object LoggingTags {
    const val SCREEN = "exercise_logging"
    const val TITLE = "logging_title"
    const val ADD_SET = "add_set"
    const val LAST_TIME = "last_time"
    const val RECORD = "record"

    /** True on a weight or reps field whose value is a suggestion from last time. */
    val Suggested = SemanticsPropertyKey<Boolean>("suggested")
    fun row(i: Int) = "set_row_$i"
    fun previous(i: Int) = "set_previous_$i"
    fun weight(i: Int) = "set_weight_$i"
    fun reps(i: Int) = "set_reps_$i"
    fun weightMinus(i: Int) = "set_weight_minus_$i"
    fun weightPlus(i: Int) = "set_weight_plus_$i"
    fun repsMinus(i: Int) = "set_reps_minus_$i"
    fun repsPlus(i: Int) = "set_reps_plus_$i"
    fun confirm(i: Int) = "set_confirm_$i"
    fun done(i: Int) = "set_done_$i"
}

interface LoggingActions {
    fun onWeightChange(index: Int, text: String)
    fun onRepsChange(index: Int, text: String)
    fun onStepWeight(index: Int, direction: Int)
    fun onStepReps(index: Int, direction: Int)
    fun onConfirm(index: Int)
    fun onAddSet()
    fun onEditDone(index: Int) {}
}

/**
 * Concept C v2: record + Add set at top, aligned Today vs Previous sets feed in the middle,
 * and a pinned thumb-friendly input deck at the bottom for the active set.
 */
@Composable
fun ExerciseLoggingScreen(
    state: LoggingState,
    actions: LoggingActions,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
) {
    val locale = LocalConfiguration.current.locales[0]
    var selectedRow by rememberSaveable(state.exercise) { mutableIntStateOf(0) }
    val activeIndex = if (state.rows.isNotEmpty()) selectedRow.coerceIn(0, state.rows.lastIndex) else -1
    val prevSets = state.lastTime?.sets.orEmpty()
    val todayCount = state.done.size + state.rows.size
    val totalRows = maxOf(todayCount, prevSets.size)

    Column(modifier.fillMaxSize().imePadding().testTag(LoggingTags.SCREEN)) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "top_summary") {
                TopSummaryRow(
                    record = state.record,
                    hasHistory = state.lastTime != null || state.record != null,
                    locale = locale,
                    onAddSet = actions::onAddSet,
                )
            }
            item(key = "header") { header() }
            item(key = "divider") {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            item(key = "column_headers") {
                SetsColumnHeader(lastTime = state.lastTime, locale = locale)
            }
            items(count = totalRows, key = { "comparison_$it" }) { idx ->
                val prev = prevSets.getOrNull(idx)
                val showPrevColumn = prevSets.isNotEmpty()
                when {
                    idx < state.done.size -> DoneComparisonRow(
                        setNumber = idx + 1,
                        done = state.done[idx],
                        previous = prev,
                        showPrevColumn = showPrevColumn,
                        locale = locale,
                        onClick = { actions.onEditDone(idx) },
                        rowTag = LoggingTags.done(idx),
                        prevTag = LoggingTags.previous(idx),
                    )
                    idx < todayCount -> {
                        val rowIndex = idx - state.done.size
                        PlannedComparisonRow(
                            setNumber = idx + 1,
                            row = state.rows[rowIndex],
                            isCurrent = rowIndex == activeIndex,
                            previous = prev,
                            showPrevColumn = showPrevColumn,
                            locale = locale,
                            onClick = { selectedRow = rowIndex },
                            rowTag = LoggingTags.row(rowIndex),
                            prevTag = LoggingTags.previous(idx),
                        )
                    }
                    else -> PreviousOnlyComparisonRow(
                        setNumber = idx + 1,
                        previous = prev,
                        locale = locale,
                        prevTag = LoggingTags.previous(idx),
                    )
                }
            }
        }
        if (activeIndex >= 0) {
            BottomInputDeck(
                activeIndex = activeIndex,
                currentSetNumber = state.done.size + activeIndex + 1,
                totalTodaySets = todayCount,
                row = state.rows[activeIndex],
                actions = actions,
            )
        }
    }
}

@Composable
private fun TopSummaryRow(
    record: Record?,
    hasHistory: Boolean,
    locale: Locale,
    onAddSet: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.weight(1f)) {
            if (record != null) {
                RecordCard(record = record, locale = locale)
            } else if (!hasHistory) {
                Text(
                    text = stringResource(R.string.logging_first_time),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(LoggingTags.LAST_TIME),
                )
            }
        }
        FilledTonalButton(
            onClick = onAddSet,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.testTag(LoggingTags.ADD_SET),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.logging_add_set), maxLines = 1)
        }
    }
}

@Composable
private fun RecordCard(record: Record, locale: Locale) {
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.semantics(mergeDescendants = true) {}.testTag(LoggingTags.RECORD),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = stringResource(R.string.logging_record_short, record.weight.format(locale), record.reps.value),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            record.date?.let { date ->
                Text(
                    text = date.format(dateFormat),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SetsColumnHeader(lastTime: LastTime?, locale: Locale) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.logging_today_sets).uppercase(locale),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
        lastTime?.let { previous ->
            val shortDate = formatShortDay(previous.date, locale)
            Text(
                text = stringResource(R.string.logging_prev_sets, shortDate).uppercase(locale),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.End,
                modifier = Modifier.testTag(LoggingTags.LAST_TIME),
            )
        }
    }
}

@Composable
private fun DoneComparisonRow(
    setNumber: Int,
    done: DoneSet,
    previous: SetKey?,
    showPrevColumn: Boolean,
    locale: Locale,
    onClick: () -> Unit,
    rowTag: String,
    prevTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}.testTag(rowTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }
            Column {
                Text(
                    text = stringResource(R.string.logging_set_label, setNumber),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = setText(done.key, locale),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        if (showPrevColumn) {
            PreviousSetCell(previous = previous, locale = locale, tag = prevTag)
        }
    }
}

@Composable
private fun PlannedComparisonRow(
    setNumber: Int,
    row: SetRowState,
    isCurrent: Boolean,
    previous: SetKey?,
    showPrevColumn: Boolean,
    locale: Locale,
    onClick: () -> Unit,
    rowTag: String,
    prevTag: String,
) {
    val accent = MaterialTheme.colorScheme.primary
    val container = if (isCurrent) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface
    val preview = if (row.weightText.isNotBlank() && row.repsText.isNotBlank()) {
        stringResource(R.string.set_draft_weight_reps, row.weightText, row.repsText)
    } else {
        stringResource(R.string.logging_empty_value)
    }
    val valueColor = if (row.weightSuggested && row.repsSuggested) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(container)
            .then(
                if (isCurrent) {
                    Modifier.drawBehind {
                        drawRect(color = accent, topLeft = Offset.Zero, size = Size(4.dp.toPx(), size.height))
                    }
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(start = if (isCurrent) 12.dp else 8.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
            .testTag(rowTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .border(
                        width = if (isCurrent) 2.dp else 1.5.dp,
                        color = if (isCurrent) accent else MaterialTheme.colorScheme.outline,
                        shape = CircleShape,
                    ),
            )
            Column {
                Text(
                    text = stringResource(
                        if (isCurrent) R.string.logging_set_current_label else R.string.logging_set_label,
                        setNumber,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isCurrent) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (isCurrent) FontWeight.Medium else FontWeight.Normal,
                )
                Text(
                    text = preview,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    color = valueColor,
                )
            }
        }
        if (showPrevColumn) {
            PreviousSetCell(previous = previous, locale = locale, tag = prevTag)
        }
    }
}

@Composable
private fun PreviousOnlyComparisonRow(
    setNumber: Int,
    previous: SetKey?,
    locale: Locale,
    prevTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
            }
            Column {
                Text(
                    text = stringResource(R.string.logging_set_label, setNumber),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                )
                Text(
                    text = stringResource(R.string.logging_empty_value),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
            }
        }
        PreviousSetCell(previous = previous, locale = locale, tag = prevTag)
    }
}

@Composable
private fun PreviousSetCell(previous: SetKey?, locale: Locale, tag: String) {
    val text = previous?.let { setText(it, locale) } ?: stringResource(R.string.logging_empty_value)
    val color = if (previous != null) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = color,
        textAlign = TextAlign.End,
        modifier = Modifier.testTag(tag),
    )
}

@Composable
private fun BottomInputDeck(
    activeIndex: Int,
    currentSetNumber: Int,
    totalTodaySets: Int,
    row: SetRowState,
    actions: LoggingActions,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.logging_current_of, currentSetNumber, totalTodaySets),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StepButton(minus = true, label = stringResource(R.string.weight_minus), tag = LoggingTags.weightMinus(activeIndex)) {
                        actions.onStepWeight(activeIndex, -1)
                    }
                    NumberField(
                        value = row.weightText,
                        label = stringResource(R.string.logging_weight),
                        keyboard = KeyboardType.Decimal,
                        tag = LoggingTags.weight(activeIndex),
                        modifier = Modifier.weight(1f),
                        suggested = row.weightSuggested,
                    ) { actions.onWeightChange(activeIndex, it) }
                    StepButton(minus = false, label = stringResource(R.string.weight_plus), tag = LoggingTags.weightPlus(activeIndex)) {
                        actions.onStepWeight(activeIndex, +1)
                    }
                }
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StepButton(minus = true, label = stringResource(R.string.reps_minus), tag = LoggingTags.repsMinus(activeIndex)) {
                        actions.onStepReps(activeIndex, -1)
                    }
                    NumberField(
                        value = row.repsText,
                        label = stringResource(R.string.logging_reps),
                        keyboard = KeyboardType.Number,
                        tag = LoggingTags.reps(activeIndex),
                        modifier = Modifier.weight(1f),
                        suggested = row.repsSuggested,
                    ) { actions.onRepsChange(activeIndex, it) }
                    StepButton(minus = false, label = stringResource(R.string.reps_plus), tag = LoggingTags.repsPlus(activeIndex)) {
                        actions.onStepReps(activeIndex, +1)
                    }
                }
            }
            listOfNotNull(row.weightError?.let { weightError(it) }, row.repsError?.let { repsError(it) }).forEach {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = { actions.onConfirm(activeIndex) },
                enabled = row.canConfirm,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(LoggingTags.confirm(activeIndex)),
            ) {
                Text(stringResource(R.string.logging_log_set, currentSetNumber))
            }
        }
    }
}

@Composable
private fun formatShortDay(date: LocalDate, locale: Locale): String {
    val formatter = remember(locale) {
        val pattern = DateFormat.getBestDateTimePattern(locale, "MMMd")
        DateTimeFormatter.ofPattern(pattern, locale)
    }
    return date.format(formatter)
}

@Composable
private fun NumberField(
    value: String,
    label: String,
    keyboard: KeyboardType,
    tag: String,
    modifier: Modifier,
    suggested: Boolean,
    onChange: (String) -> Unit,
) {
    // Suggested values (from last time) are gray until changed or confirmed (FR-012).
    val color = if (suggested) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f) else MaterialTheme.colorScheme.onSurface
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        textStyle = LocalTextStyle.current.copy(color = color),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = modifier.testTag(tag).semantics { this[LoggingTags.Suggested] = suggested },
    )
}

/** "Last time, 9 Jan 2026: 40 × 6   40 × 8" or "First time"; "Record: 40 kg × 8" (FR-011). Used on ExerciseDetailScreen. */
@Composable
fun LastTimeAndRecord(lastTime: LastTime?, record: Record?, locale: Locale) {
    val text = if (lastTime == null) {
        stringResource(R.string.logging_first_time)
    } else {
        val date = lastTime.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
        stringResource(R.string.logging_last_time, date, lastTime.sets.map { setText(it, locale) }.joinToString("   "))
    }
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag(LoggingTags.LAST_TIME))
    record?.let {
        Text(
            stringResource(R.string.logging_record, it.weight.format(locale), it.reps.value),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag(LoggingTags.RECORD),
        )
    }
}

/** − / + button used for sets, weight and reps (FR-003, FR-004). */
@Composable
fun StepButton(minus: Boolean, label: String, tag: String, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, modifier = Modifier.testTag(tag).semantics { contentDescription = label }) {
        Text(if (minus) "−" else "+", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun weightError(reason: InvalidReason): String = stringResource(
    when (reason) {
        InvalidReason.EMPTY -> R.string.error_empty
        InvalidReason.NEGATIVE -> R.string.error_weight_negative
        InvalidReason.TOO_MANY_DECIMALS -> R.string.error_too_many_decimals
        InvalidReason.TOO_LARGE -> R.string.error_too_large
        else -> R.string.error_not_a_number
    },
)

@Composable
private fun repsError(reason: InvalidReason): String = stringResource(
    when (reason) {
        InvalidReason.EMPTY -> R.string.error_empty
        InvalidReason.NOT_WHOLE -> R.string.error_reps_not_whole
        InvalidReason.TOO_SMALL -> R.string.error_reps_too_small
        InvalidReason.TOO_LARGE -> R.string.error_too_large
        else -> R.string.error_not_a_number
    },
)
