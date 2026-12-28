package com.workoutrec.log

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.workoutrec.R
import com.workoutrec.workout.Exercise
import com.workoutrec.workout.ExerciseSearch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Test tags of contracts/screens.md "Exercise picker". */
object PickerTags {
    const val SCREEN = "exercise_picker"
    const val SEARCH = "exercise_search"
    const val CLEAR = "exercise_search_clear"
    const val RECENT = "exercise_recent"
    const val EMPTY = "exercise_list_empty"
    const val CREATE = "exercise_create_from_search"
    fun chip(group: String) = "exercise_chip_$group"
    fun groupHeader(group: String) = "exercise_group_$group"
    fun item(name: String) = "exercise_item_$name"
    fun recentItem(name: String) = "exercise_recent_item_$name"
}

/**
 * Exercises of the drills tab with muscle-group filter chips, forgiving search (any word order,
 * Russian `ё`/`е`, muscle groups, typo similarity), last-logged date cues, and direct creation.
 */
@Composable
fun ExercisePicker(
    exercises: List<Exercise>,
    recent: List<String>,
    onPick: (String) -> Unit,
    /** The list is empty: go to the Exercises tab, where exercises are added. */
    onAddExercises: () -> Unit,
    modifier: Modifier = Modifier,
    /** Most recent workout date per exercise, for memory cues. */
    lastDates: Map<String, LocalDate> = emptyMap(),
    /** Opens the New Exercise dialog pre-filled from the search query & active group chip. */
    onCreateExercise: ((initialName: String, initialGroup: String) -> Unit)? = null,
    initialQuery: String = "",
    initialGroup: String? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var selectedGroup by rememberSaveable { mutableStateOf(initialGroup) }
    val otherLabel = stringResource(R.string.picker_other_group)
    val byName = remember(exercises) { exercises.associateBy { it.name } }
    val groupNames = remember(exercises, otherLabel) {
        exercises.map { it.muscleGroup.ifBlank { otherLabel } }.distinct()
    }
    // Reset chip selection if that group no longer exists.
    val activeGroup = selectedGroup?.takeIf { it in groupNames }

    Column(modifier.fillMaxSize().testTag(PickerTags.SCREEN)) {
        if (exercises.isEmpty()) {
            Column(Modifier.padding(16.dp).testTag(PickerTags.EMPTY)) {
                Text(stringResource(R.string.picker_empty))
                TextButton(onClick = onAddExercises) { Text(stringResource(R.string.picker_add_exercises)) }
            }
            return@Column
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.picker_search_hint)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { query = "" }, modifier = Modifier.testTag(PickerTags.CLEAR)) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.picker_clear_search))
                    }
                }
            } else {
                null
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag(PickerTags.SEARCH),
        )

        if (groupNames.size > 1) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "chip:all") {
                    FilterChip(
                        selected = activeGroup == null,
                        onClick = { selectedGroup = null },
                        label = { Text(stringResource(R.string.picker_all_groups)) },
                        leadingIcon = if (activeGroup == null) {
                            { Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else {
                            null
                        },
                        modifier = Modifier.testTag(PickerTags.chip("all")),
                    )
                }
                items(groupNames, key = { "chip:$it" }) { group ->
                    val selected = activeGroup == group
                    FilterChip(
                        selected = selected,
                        onClick = { selectedGroup = if (selected) null else group },
                        label = { Text(group) },
                        leadingIcon = if (selected) {
                            { Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else {
                            null
                        },
                        modifier = Modifier.testTag(PickerTags.chip(group)),
                    )
                }
            }
        }

        val scoped = remember(exercises, activeGroup, otherLabel) {
            if (activeGroup == null) exercises else exercises.filter { it.muscleGroup.ifBlank { otherLabel } == activeGroup }
        }
        val trimmed = query.trim()

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        ) {
            if (trimmed.isNotEmpty()) {
                val result = ExerciseSearch.search(trimmed, scoped, allExercises = exercises)
                if (result.matches.isNotEmpty()) {
                    item(key = "header:matches") { Header(stringResource(R.string.picker_matches)) }
                    items(result.matches, key = { "match:${it.name}" }) { exercise ->
                        PickerExerciseRow(
                            exercise = exercise,
                            showGroupPrefix = activeGroup == null,
                            highlightQuery = trimmed,
                            emphasize = result.matches.size <= 3,
                            lastDate = lastDates[exercise.name],
                            locale = locale,
                            tag = PickerTags.item(exercise.name),
                            onClick = { onPick(exercise.name) },
                        )
                    }
                } else {
                    item(key = "no_exact") {
                        Text(
                            text = stringResource(R.string.picker_no_exact_match, trimmed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        )
                    }
                }
                if (result.similar.isNotEmpty()) {
                    item(key = "header:similar") {
                        Header(stringResource(R.string.picker_similar), muted = true)
                    }
                    items(result.similar, key = { "similar:${it.name}" }) { exercise ->
                        PickerExerciseRow(
                            exercise = exercise,
                            showGroupPrefix = activeGroup == null,
                            highlightQuery = null,
                            emphasize = false,
                            lastDate = lastDates[exercise.name],
                            locale = locale,
                            tag = PickerTags.item(exercise.name),
                            onClick = { onPick(exercise.name) },
                        )
                    }
                }
                if (!result.hasExactNameMatch && onCreateExercise != null) {
                    item(key = "create_from_search") {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        CreateExerciseCard(
                            query = trimmed,
                            onClick = {
                                val group = activeGroup?.takeUnless { it == otherLabel }.orEmpty()
                                onCreateExercise(trimmed, group)
                            },
                        )
                    }
                }
            } else if (activeGroup != null) {
                item(key = "header:filtered") {
                    Header(
                        text = pluralStringResource(R.plurals.picker_group_count, scoped.size, activeGroup, scoped.size),
                        tag = PickerTags.groupHeader(activeGroup),
                    )
                }
                items(scoped, key = { "filtered:${it.name}" }) { exercise ->
                    PickerExerciseRow(
                        exercise = exercise,
                        showGroupPrefix = false,
                        highlightQuery = null,
                        emphasize = false,
                        lastDate = lastDates[exercise.name],
                        locale = locale,
                        tag = PickerTags.item(exercise.name),
                        onClick = { onPick(exercise.name) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            } else {
                val recentShown = recent.mapNotNull { byName[it] }
                if (recentShown.isNotEmpty()) {
                    item(key = "recent_block") {
                        Column(Modifier.testTag(PickerTags.RECENT)) {
                            Header(stringResource(R.string.picker_recent))
                            recentShown.forEach { exercise ->
                                PickerExerciseRow(
                                    exercise = exercise,
                                    showGroupPrefix = true,
                                    highlightQuery = null,
                                    emphasize = false,
                                    lastDate = lastDates[exercise.name],
                                    locale = locale,
                                    tag = PickerTags.recentItem(exercise.name),
                                    onClick = { onPick(exercise.name) },
                                )
                            }
                            HorizontalDivider(
                                modifier = Modifier.padding(top = 6.dp),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                    }
                }
                val groups = exercises.groupBy { it.muscleGroup.ifBlank { otherLabel } }
                groups.forEach { (group, items) ->
                    item(key = "group:$group") { Header(group, tag = PickerTags.groupHeader(group)) }
                    items(items, key = { "item:${it.name}" }) { exercise ->
                        PickerExerciseRow(
                            exercise = exercise,
                            showGroupPrefix = false,
                            highlightQuery = null,
                            emphasize = false,
                            lastDate = lastDates[exercise.name],
                            locale = locale,
                            tag = PickerTags.item(exercise.name),
                            onClick = { onPick(exercise.name) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(text: String, muted: Boolean = false, tag: String? = null) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(top = 14.dp, bottom = 4.dp)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
    )
}

@Composable
private fun PickerExerciseRow(
    exercise: Exercise,
    showGroupPrefix: Boolean,
    highlightQuery: String?,
    emphasize: Boolean,
    lastDate: LocalDate?,
    locale: Locale,
    tag: String,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val displayTitle = if (showGroupPrefix && exercise.muscleGroup.isNotBlank()) {
        stringResource(R.string.picker_group_exercise, exercise.muscleGroup, exercise.name)
    } else {
        exercise.name
    }
    val annotated = remember(displayTitle, highlightQuery, primary) {
        if (highlightQuery.isNullOrBlank()) {
            null
        } else {
            val ranges = ExerciseSearch.matchRanges(displayTitle, highlightQuery)
            if (ranges.isEmpty()) {
                null
            } else {
                buildAnnotatedString {
                    var cursor = 0
                    for (r in ranges) {
                        if (r.first > cursor) append(displayTitle.substring(cursor, r.first))
                        withStyle(SpanStyle(color = primary, fontWeight = FontWeight.SemiBold)) {
                            append(displayTitle.substring(r.first, r.last + 1))
                        }
                        cursor = r.last + 1
                    }
                    if (cursor < displayTitle.length) append(displayTitle.substring(cursor))
                }
            }
        }
    }
    val dateCue = lastDate?.let { formatPickerDate(it, locale) }

    val rowContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = if (emphasize) 12.dp else 4.dp, vertical = 10.dp)
                .testTag(tag),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (annotated != null) {
                Text(text = annotated, style = MaterialTheme.typography.bodyLarge)
            } else {
                Text(text = displayTitle, style = MaterialTheme.typography.bodyLarge)
            }
            if (dateCue != null) {
                Text(
                    text = dateCue,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = stringResource(R.string.picker_not_logged_yet),
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }
        }
    }

    if (emphasize) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        ) { rowContent() }
    } else {
        rowContent()
    }
}

@Composable
private fun CreateExerciseCard(query: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(PickerTags.CREATE),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.picker_create_exercise, query),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = stringResource(R.string.picker_create_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                )
            }
        }
    }
}

/** Short date memory cue like "Oct 13" / "13 окт.". */
@Composable
fun formatPickerDate(date: LocalDate, locale: Locale): String {
    val formatter = remember(locale) {
        val pattern = DateFormat.getBestDateTimePattern(locale, "MMMd")
        DateTimeFormatter.ofPattern(pattern, locale)
    }
    return date.format(formatter)
}
