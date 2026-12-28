package com.example.salleuxtracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.RoutineFull
import com.example.salleuxtracker.data.SetType
import com.example.salleuxtracker.data.WorkoutFull
import com.example.salleuxtracker.data.effort
import com.example.salleuxtracker.data.formatSet
import com.example.salleuxtracker.data.weekStreak
import com.example.salleuxtracker.data.weeks
import com.example.salleuxtracker.ui.theme.Accent
import com.example.salleuxtracker.ui.theme.CardColor
import com.example.salleuxtracker.ui.theme.Forest
import com.example.salleuxtracker.ui.theme.ForestDeep
import com.example.salleuxtracker.ui.theme.Gold
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun TrainScreen(vm: GymViewModel, onWorkout: () -> Unit, onEditRoutine: (Long) -> Unit) {
    val routines by vm.routines.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val active by vm.active.collectAsStateWithLifecycle()
    val free = active == null
    var toDelete by remember { mutableStateOf<RoutineFull?>(null) }

    Screen("Séance") { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { WeekStrip(history) }
            item {
                StartCard(free) {
                    vm.startWorkout(null)
                    onWorkout()
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Mes routines", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton({ onEditRoutine(0) }) { Text("Nouvelle") }
                }
            }
            if (routines.isEmpty()) {
                item { EmptyState("Aucune routine", "Crée une routine (Push, Pull, Jambes…) pour lancer ta séance en un geste.") }
            }
            items(routines, key = { it.routine.id }) { r ->
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.routine.name, style = MaterialTheme.typography.titleLarge)
                            Text(
                                "${r.items.size} exercices · ${r.items.sumOf { it.sets.size }} séries",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        MenuButton(
                            "Options de ${r.routine.name}",
                            listOf(
                                "Modifier" to { onEditRoutine(r.routine.id) },
                                "Dupliquer" to { vm.duplicateRoutine(r.routine.id) },
                                "Supprimer" to { toDelete = r },
                            ),
                        )
                    }
                    Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        ThumbStack(r.sortedItems.map { it.exercise }, Modifier.weight(1f))
                        PlayButton("Démarrer ${r.routine.name}", free) {
                            vm.startWorkout(r.routine.id)
                            onWorkout()
                        }
                    }
                }
            }
        }
    }
    toDelete?.let { r ->
        ConfirmDialog(
            "Supprimer « ${r.routine.name} » ?", "Tes séances déjà enregistrées sont conservées.", "Supprimer", { toDelete = null },
        ) { vm.deleteRoutine(r.routine.id) }
    }
}

/** Les sept jours de la semaine, cochés quand il y a eu une séance. */
@Composable
private fun WeekStrip(history: List<WorkoutFull>) = Column(Modifier.padding(vertical = 4.dp)) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val week = weeks(history, today, zone, 1).single()
    val streak = weekStreak(history.map { it.workout.startedAt }, today, zone)
    val trained = history.map { Instant.ofEpochMilli(it.workout.startedAt).atZone(zone).toLocalDate() }.toSet()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf("L", "M", "M", "J", "V", "S", "D").forEachIndexed { i, letter ->
            val day = week.monday.plusDays(i.toLong())
            val done = day in trained
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(letter, style = MaterialTheme.typography.labelMedium, color = if (day == today) Accent else MaterialTheme.colorScheme.onSurfaceVariant)
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(if (done) Forest else CardColor)
                        .then(if (day == today) Modifier.border(2.dp, Accent, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) AppIcon(R.drawable.ic_check, "Séance faite", Modifier.size(20.dp), Color.White)
                    else Text("${day.dayOfMonth}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (week.workouts > 0) {
        Text(
            "${week.workouts} séance${if (week.workouts > 1) "s" else ""} · ${formatVolume(week.volume)} · ${formatDuration(week.durationMs)}" +
                if (streak > 1) " · $streak semaines d'affilée" else "",
            Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Nouvelle séance libre ; éteinte pendant une séance. */
@Composable
private fun StartCard(enabled: Boolean, onStart: () -> Unit) {
    val text: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Nouvelle séance", style = MaterialTheme.typography.headlineSmall)
                Text(
                    if (enabled) "Séance libre, sans routine" else "Termine d'abord la séance en cours",
                    Modifier.padding(top = 4.dp, end = 12.dp), style = MaterialTheme.typography.bodyMedium,
                )
            }
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(if (enabled) Color.White else MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) { AppIcon(R.drawable.ic_add, null, Modifier.size(28.dp), if (enabled) ForestDeep else MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    if (enabled) HeroCard(Modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onStart), text)
    else AppCard(Modifier.alpha(.45f).semantics { disabled() }, content = text)
}

@Composable
private fun PlayButton(description: String, enabled: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(52.dp).alpha(if (enabled) 1f else .35f).clip(CircleShape)
        .background(if (enabled) Forest else MaterialTheme.colorScheme.surfaceContainerHighest)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { AppIcon(R.drawable.ic_play, description, tint = Color.White) }

@Composable
private fun WorkoutStats(w: WorkoutFull) = Row(Modifier.fillMaxWidth()) {
    Stat("Durée", formatDuration(w.durationMs), Modifier.weight(1f))
    Stat("Volume", formatVolume(w.volume), Modifier.weight(1f))
    Stat("Séries", "${w.doneSets.size}", Modifier.weight(.7f))
    Stat("Records", "${w.doneSets.count { it.pr }}", Modifier.weight(.7f))
}

/** Journal : une ligne par séance, datée à gauche et regroupée par mois. */
@Composable
fun HistoryScreen(vm: GymViewModel, onOpen: (Long) -> Unit) {
    val history by vm.history.collectAsStateWithLifecycle()
    Screen("Historique") { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            history.groupBy { formatDate(it.workout.startedAt, "MMMM yyyy") }.forEach { (month, workouts) ->
                item(key = month) {
                    Row(Modifier.fillMaxWidth().padding(16.dp, 16.dp, 16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(month, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Accent)
                        Text("${workouts.size} séance${if (workouts.size > 1) "s" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(workouts, key = { it.workout.id }) { HistoryRow(it) { onOpen(it.workout.id) } }
            }
        }
    }
}

@Composable
private fun HistoryRow(w: WorkoutFull, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp, 14.dp)) {
    Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(formatDate(w.workout.startedAt, "EEE"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatDate(w.workout.startedAt, "d"), style = MaterialTheme.typography.headlineMedium)
    }
    Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(w.workout.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val records = w.doneSets.count { it.pr }
            if (records > 0) {
                AppIcon(R.drawable.ic_trophy, "Records", Modifier.size(16.dp), Gold)
                Text("$records", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge, color = Gold)
            }
        }
        Text(
            "${formatDuration(w.durationMs)} · ${formatVolume(w.volume)} · ${w.doneSets.size} séries",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ThumbStack(w.sortedExercises.map { it.exercise }, size = 40.dp)
    }
}

@Composable
fun WorkoutDetailScreen(
    vm: GymViewModel, id: Long, onBack: () -> Unit, onExercise: (Long) -> Unit, onEdit: () -> Unit, onWorkout: () -> Unit,
) {
    val history by vm.history.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf(false) }
    var naming by rememberSaveable { mutableStateOf(false) }
    val active by vm.active.collectAsStateWithLifecycle()
    val workout = history.find { it.workout.id == id }
    Screen(
        workout?.workout?.name.orEmpty(), onBack = onBack,
        actions = {
            MenuButton(
                "Options de la séance",
                listOf(
                    "Refaire cette séance" to { vm.repeatWorkout(id); onWorkout() },
                    "Enregistrer comme routine" to { naming = true },
                    "Modifier" to onEdit,
                    "Supprimer" to { confirm = true },
                ),
                disabled = if (active == null) emptySet() else setOf("Refaire cette séance"),
            )
        },
    ) { padding ->
        if (workout == null) return@Screen
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                HeroCard {
                    Text(formatDate(workout.workout.startedAt), Modifier.padding(bottom = 12.dp), color = Accent)
                    WorkoutStats(workout)
                    if (workout.workout.note.isNotBlank()) Text(workout.workout.note, Modifier.padding(top = 12.dp))
                }
            }
            items(workout.sortedExercises, key = { it.item.id }) { e ->
                AppCard(onClick = { onExercise(e.exercise.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ExerciseThumb(e.exercise, size = 48.dp)
                        Text(e.exercise.name, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
                    }
                    if (e.item.note.isNotBlank()) Text(e.item.note, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    var number = 0
                    e.sortedSets.forEach { s ->
                        if (s.type != SetType.WARMUP) number++
                        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(s.type.short.ifEmpty { "$number" }, Modifier.width(28.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatSet(s.weight, s.reps, e.exercise.effort), Modifier.weight(1f))
                            if (s.pr) {
                                AppIcon(R.drawable.ic_trophy, null, Modifier.padding(end = 4.dp).size(16.dp), Gold)
                                Text("Record", style = MaterialTheme.typography.labelMedium, color = Gold)
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirm) {
        ConfirmDialog("Supprimer cette séance ?", "Elle disparaîtra aussi de ta progression.", "Supprimer", { confirm = false }) {
            onBack()
            vm.deleteWorkout(id)
        }
    }
    if (naming) {
        var name by rememberSaveable { mutableStateOf(workout?.workout?.name.orEmpty()) }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Nouvelle routine") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Nom") }, singleLine = true) },
            confirmButton = { TextButton({ vm.routineFromWorkout(id, name.trim()); naming = false }, enabled = name.isNotBlank()) { Text("Créer") } },
            dismissButton = { TextButton({ naming = false }) { Text("Annuler") } },
        )
    }
}
