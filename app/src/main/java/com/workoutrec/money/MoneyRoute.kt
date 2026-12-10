package com.workoutrec.money

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.workoutrec.AppContainer
import com.workoutrec.log.shownData
import com.workoutrec.log.shownSyncStatus
import com.workoutrec.log.zone
import com.workoutrec.workout.DisplayModel
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Money tab's first screen (feature 004 US4). */
@Composable
fun MoneyRoute(
    container: AppContainer,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {},
) {
    val data = container.shownData() ?: return
    val zone = (container.shownSyncStatus() ?: return).zone()
    val payments = data.payments
    val summary = data.moneySummary
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    // FR-010: opening Money downloads when the data is older than 5 minutes.
    LaunchedEffect(Unit) { container.moneyRefresher.onOpen() }

    val note = BalanceNoteState(waiting = data.waitingCount > 0)
    MoneyScreen(
        state = MoneyState(
            balance = summary?.balance,
            note = note,
            downloadedAt = summary?.downloadedAt,
            error = summary?.error ?: MoneyError.NONE,
            payments = payments,
            totals = DisplayModel.totals(payments),
        ),
        zone = zone,
        onAdd = { adding = true },
        onRefresh = {
            scope.launch {
                refreshing = true
                try {
                    // A pull is a sync first: the form step after it repairs typed-over durations and the
                    // balance (feature 007 FR-011), so the download then shows the repaired balance.
                    withContext(Dispatchers.Default) {
                        container.diagnosticLog.write("money pulled to refresh")
                        container.syncScheduler.runNow()
                    }
                    container.moneyRefresher.refresh()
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
        // The last payment is the usual one: start from its values (contracts/screens.md "Payment dialog").
        val last = payments.firstOrNull()
        PaymentDialog(
            today = LocalDate.now(zone),
            defaultWorkouts = last?.workouts?.roundToInt()?.takeIf { it >= 1 } ?: 1,
            defaultSum = last?.sumHundredths,
            onSave = { date, workouts, sum ->
                adding = false
                scope.launch {
                    container.workoutRepository.addPayment(date, workouts, sum)
                    container.syncScheduler.requestSync()
                }
            },
            onDismiss = { adding = false },
        )
    }
}
