package com.example.salleuxtracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.WorkoutFull
import com.example.salleuxtracker.ui.theme.Accent
import com.example.salleuxtracker.ui.theme.OnPrimary
import com.example.salleuxtracker.ui.theme.Primary
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRENCH)

/** Mois affiché, avec un rond plein les jours d'entraînement ; en toucher un ouvre la séance. */
@Composable
fun MonthCalendar(history: List<WorkoutFull>, modifier: Modifier = Modifier, onOpen: (Long) -> Unit) {
    val byDay = remember(history) {
        history.groupBy { Instant.ofEpochMilli(it.workout.startedAt).atZone(ZoneId.systemDefault()).toLocalDate() }
    }
    val today = LocalDate.now()
    val oldest = byDay.keys.minOrNull()?.let { ChronoUnit.MONTHS.between(YearMonth.from(it), YearMonth.from(today)).toInt() }?.coerceAtLeast(0) ?: 0
    var ago by rememberSaveable { mutableIntStateOf(0) }
    var choosing by remember { mutableStateOf<List<WorkoutFull>?>(null) }
    val month = YearMonth.from(today).minusMonths(ago.toLong())
    val count = byDay.filterKeys { YearMonth.from(it) == month }.values.sumOf { it.size }
    AppCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ ago++ }, enabled = ago < oldest) { AppIcon(R.drawable.ic_previous, "Mois précédent") }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(monthFormat.format(month).replaceFirstChar { it.titlecase(Locale.FRENCH) }, style = MaterialTheme.typography.titleMedium)
                Text("$count séance${if (count > 1) "s" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton({ ago-- }, enabled = ago > 0) { AppIcon(R.drawable.ic_next, "Mois suivant") }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            listOf("L", "M", "M", "J", "V", "S", "D").forEach {
                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val offset = month.atDay(1).dayOfWeek.value - 1
        for (week in 0 until (offset + month.lengthOfMonth() + 6) / 7) {
            Row(Modifier.fillMaxWidth()) {
                for (column in 0..6) {
                    val number = week * 7 + column - offset + 1
                    Box(Modifier.weight(1f).height(44.dp), contentAlignment = Alignment.Center) {
                        if (number in 1..month.lengthOfMonth()) {
                            val day = month.atDay(number)
                            Day(day, day == today, byDay[day].orEmpty()) { list ->
                                if (list.size == 1) onOpen(list.single().workout.id) else choosing = list
                            }
                        }
                    }
                }
            }
        }
    }
    choosing?.let { list ->
        AlertDialog(
            onDismissRequest = { choosing = null },
            title = { Text(formatDate(list.first().workout.startedAt, "EEEE d MMMM")) },
            text = {
                Column {
                    list.asReversed().forEach { w ->
                        TextButton({ choosing = null; onOpen(w.workout.id) }) { Text("${formatDate(w.workout.startedAt, "HH:mm")} · ${w.workout.name}") }
                    }
                }
            },
            confirmButton = { TextButton({ choosing = null }) { Text("Fermer") } },
        )
    }
}

@Composable
private fun Day(day: LocalDate, today: Boolean, workouts: List<WorkoutFull>, onClick: (List<WorkoutFull>) -> Unit) {
    val done = workouts.isNotEmpty()
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(if (done) Primary else Color.Transparent)
            .then(if (today) Modifier.border(2.dp, Accent, CircleShape) else Modifier)
            .then(
                if (done) Modifier.clickable { onClick(workouts) }.semantics { contentDescription = "Séance : ${workouts.joinToString { it.workout.name }}" }
                else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text("${day.dayOfMonth}", style = MaterialTheme.typography.labelLarge, color = if (done) OnPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
