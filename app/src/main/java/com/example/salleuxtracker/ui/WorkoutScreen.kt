package com.example.salleuxtracker.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.ActiveWorkout
import com.example.salleuxtracker.data.PULLEY
import com.example.salleuxtracker.data.WorkoutExerciseFull
import com.example.salleuxtracker.data.WorkoutSet
import com.example.salleuxtracker.data.effort
import com.example.salleuxtracker.data.formatClock
import com.example.salleuxtracker.data.formatSet
import com.example.salleuxtracker.data.formatWeight
import com.example.salleuxtracker.data.parseWeight
import com.example.salleuxtracker.data.suggestion
import com.example.salleuxtracker.ui.theme.Accent
import com.example.salleuxtracker.ui.theme.Forest
import com.example.salleuxtracker.ui.theme.ForestDark
import com.example.salleuxtracker.ui.theme.Gold

/** Séance en cours. */
@Composable
fun WorkoutScreen(vm: GymViewModel, onClose: () -> Unit, onFinished: (Long) -> Unit) {
    val active by vm.active.collectAsStateWithLifecycle()
    val state = active ?: return Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val workout = state.full
    val id = workout.workout.id

    WorkoutEditor(
        vm, state, editing = false, title = workout.workout.name, onBack = onClose,
        action = { PrimaryButton("Terminer") { focus.clearFocus(); dialog = "finish" } },
        bottomBar = { RestBar(vm) },
        header = {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                val now = rememberNow(1000, System::currentTimeMillis)
                Stat("Durée", formatClock((now - workout.workout.startedAt) / 1000), Modifier.weight(1f))
                Stat("Volume", formatVolume(workout.volume), Modifier.weight(1f))
                Stat("Séries", "${workout.doneSets.size}/${workout.exercises.sumOf { it.sets.size }}", Modifier.weight(1f))
            }
        },
        footer = {
            TextButton({ dialog = "discard" }, Modifier.fillMaxWidth()) {
                Text("Abandonner la séance", color = MaterialTheme.colorScheme.error)
            }
        },
    )

    when {
        dialog == "finish" && workout.doneSets.isNotEmpty() -> FinishDialog(state, { dialog = null }) { updateRoutine ->
            dialog = null
            vm.finishWorkout(id, updateRoutine) { onFinished(id) }
        }
        dialog == "finish" -> ConfirmDialog(
            "Aucune série validée", "Coche au moins une série pour enregistrer la séance, ou abandonne-la.",
            "Abandonner", { dialog = null }, "Continuer",
        ) { vm.discardActive(id); onClose() }
        dialog == "discard" -> ConfirmDialog(
            "Abandonner la séance ?", "Tout ce que tu as saisi pendant cette séance sera perdu.",
            "Abandonner", { dialog = null }, "Continuer",
        ) { vm.discardActive(id); onClose() }
    }
}

@Composable
private fun FinishDialog(state: ActiveWorkout, onDismiss: () -> Unit, onFinish: (Boolean) -> Unit) {
    var update by rememberSaveable { mutableStateOf(true) }
    val undone = state.full.exercises.sumOf { it.sets.size } - state.full.doneSets.size
    val fromRoutine = state.full.workout.routineId != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Terminer la séance ?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (undone > 0) "$undone série(s) non validée(s) ne seront pas enregistrées." else "Toutes tes séries sont validées, bien joué !")
                if (fromRoutine) {
                    Row(Modifier.clickable { update = !update }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(update, null, Modifier.padding(end = 12.dp))
                        Text("Mettre à jour les poids et reps de la routine")
                    }
                }
            }
        },
        confirmButton = { TextButton({ onFinish(fromRoutine && update) }) { Text("Enregistrer") } },
        dismissButton = { TextButton(onDismiss) { Text("Continuer") } },
    )
}

/** Modification d'une séance déjà enregistrée. */
@Composable
fun EditWorkoutScreen(vm: GymViewModel, id: Long, onClose: () -> Unit) {
    val data by remember(id) { vm.finished(id) }.collectAsStateWithLifecycle(null)
    val state = data ?: return Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
    val focus = LocalFocusManager.current
    fun close() {
        focus.clearFocus()
        vm.closeEdit(id)
        onClose()
    }
    BackHandler(onBack = ::close)
    WorkoutEditor(
        vm, state, editing = true, title = "Modifier la séance", onBack = ::close,
        action = { PrimaryButton("OK", onClick = ::close) },
        header = {
            NoteField("name$id", state.full.workout.name, "Nom de la séance") { if (it.isNotBlank()) vm.renameWorkout(id, it.trim()) }
        },
    )
}

@Composable
private fun WorkoutEditor(
    vm: GymViewModel, state: ActiveWorkout, editing: Boolean, title: String, onBack: () -> Unit,
    action: @Composable () -> Unit, header: @Composable () -> Unit,
    bottomBar: @Composable () -> Unit = {}, footer: @Composable () -> Unit = {},
) {
    // "add", ou l'id de l'exercice à remplacer.
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val workout = state.full

    picking?.let { mode ->
        val replacing = workout.exercises.find { "${it.item.id}" == mode }?.exercise
        ExercisePicker(vm, workout.exercises.map { it.exercise.id }.toSet(), replacing, onDismiss = { picking = null }) { ids ->
            if (mode == "add") vm.addExercises(workout.workout.id, ids) else vm.replaceExercise(mode.toLong(), ids.first())
            picking = null
        }
        return
    }

    Screen(
        title, Modifier.imePadding(), onBack = onBack,
        actions = { action(); Box(Modifier.width(8.dp)) }, bottomBar = bottomBar,
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding), state = listState,
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                header()
                GymButton(vm, workout.workout)
                NoteField(workout.workout.id, workout.workout.note, "Ajouter une note de séance…") { vm.setWorkoutNote(workout.workout.id, it) }
            }
            if (workout.exercises.isEmpty()) {
                item(key = "empty") { EmptyState("C'est parti", "Ajoute un premier exercice pour commencer.") }
            }
            val exercises = workout.sortedExercises
            itemsIndexed(exercises, key = { _, e -> e.item.id }) { i, exercise ->
                ExerciseCard(
                    vm, exercise, state, editing, first = i == 0, last = i == exercises.lastIndex,
                    onReplace = { picking = "${exercise.item.id}" },
                )
            }
            item(key = "actions") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineButton("Ajouter un exercice", Modifier.fillMaxWidth(), R.drawable.ic_add) { picking = "add" }
                    footer()
                }
            }
        }
    }
}

@Composable
private fun ExerciseCard(
    vm: GymViewModel, full: WorkoutExerciseFull, state: ActiveWorkout, editing: Boolean,
    first: Boolean, last: Boolean, onReplace: () -> Unit,
) {
    var confirmRemove by remember { mutableStateOf(false) }
    val sets = full.sortedSets
    val id = full.item.id
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 8.dp),
    ) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            ExercisePreview(full.exercise)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(full.exercise.name, style = MaterialTheme.typography.titleMedium, color = Accent)
                Text("${full.exercise.muscle} · ${full.exercise.equipment}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            MenuButton(
                "Options de ${full.exercise.name}",
                buildList {
                    if (!first) add("Monter" to { vm.moveExercise(id, -1) })
                    if (!last) add("Descendre" to { vm.moveExercise(id, 1) })
                    add("Remplacer l'exercice" to onReplace)
                    add("Retirer" to { confirmRemove = true })
                },
            )
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            NoteField(id, full.item.note, "Ajouter une note…") { vm.setExerciseNote(id, it) }
            if (!editing) RestMenu(full.item.restSeconds) { vm.setRest(id, it) }
            if (full.exercise.equipment == PULLEY) PulleyButton(vm, state.full.workout, full)
        }
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            HeaderCell("Série", Modifier.width(48.dp))
            HeaderCell(if (editing) "" else "Précédent", Modifier.weight(1f))
            HeaderCell("Kg", Modifier.width(76.dp))
            HeaderCell(full.exercise.effort.header, Modifier.width(62.dp))
            HeaderCell("", Modifier.width(52.dp))
        }
        sets.forEachIndexed { index, set ->
            key(set.id) { SetRow(vm, full, index, sets, state.previous[full.exercise.id].orEmpty(), set.id in state.prs || (editing && set.pr), editing) }
        }
        SoftButton("Ajouter une série", Modifier.fillMaxWidth().padding(16.dp, 8.dp), R.drawable.ic_add) { vm.addSet(id) }
    }
    if (confirmRemove) {
        ConfirmDialog(
            "Retirer l'exercice ?", "${full.exercise.name} et ses séries seront retirés de cette séance.",
            "Retirer", { confirmRemove = false },
        ) { vm.removeExercise(id) }
    }
}

@Composable
private fun SetRow(
    vm: GymViewModel, full: WorkoutExerciseFull, index: Int, sets: List<WorkoutSet>, previous: List<WorkoutSet>, pr: Boolean, editing: Boolean,
) {
    val set = sets[index]
    val hint = suggestion(index, sets, previous, full.item.loadFactor)
    val focus = LocalFocusManager.current
    val label = "${full.exercise.name}, série ${index + 1}"
    Row(
        Modifier.fillMaxWidth().background(if (set.done) ForestDark else Color.Transparent).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SetBadge(sets.map { it.type }, index, { vm.setType(set.id, it) }) { vm.deleteSet(set.id) }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (pr) AppIcon(R.drawable.ic_trophy, "Record battu", Modifier.size(18.dp).padding(end = 2.dp), Gold)
            Text(
                previous.getOrNull(index)?.let { formatSet(it.weight, it.reps, full.exercise.effort) } ?: if (pr) "Record" else if (editing) "" else "–",
                textAlign = TextAlign.Center, maxLines = 1,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        NumberField(
            set.weight?.let(::formatWeight).orEmpty(), hint.weight?.let(::formatWeight) ?: "0", "$label, poids", true,
            Modifier.width(76.dp),
        ) { vm.setWeight(set.id, parseWeight(it)) }
        NumberField(
            set.reps?.toString().orEmpty(), hint.reps?.toString() ?: "0", "$label, répétitions", false,
            Modifier.width(62.dp),
        ) { vm.setReps(set.id, it.toIntOrNull()) }
        FilledIconToggleButton(
            checked = set.done,
            onCheckedChange = { checked ->
                focus.clearFocus()
                if (checked) vm.check(set.id, hint, if (editing) 0 else full.item.restSeconds) else vm.uncheck(set.id)
            },
            enabled = set.done || (set.reps ?: hint.reps ?: 0) > 0,
            modifier = Modifier.width(52.dp).semantics { contentDescription = "Valider $label" },
            shape = RoundedCornerShape(14.dp),
            colors = IconButtonDefaults.filledIconToggleButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                checkedContainerColor = Forest,
                checkedContentColor = Color.White,
            ),
        ) { AppIcon(R.drawable.ic_check, null) }
    }
}

/** Le temps de repos restant, sous forme de barre qui se vide. */
@Composable
private fun RestBar(vm: GymViewModel) {
    val timer by vm.rest.state.collectAsStateWithLifecycle()
    val rest = timer ?: return
    val now = rememberNow(100, SystemClock::elapsedRealtime)
    val left = (rest.endsAt - now).coerceAtLeast(0)
    Row(
        Modifier.navigationBarsPadding().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).height(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            Box(Modifier.fillMaxWidth((left.toFloat() / rest.totalMs).coerceIn(0f, 1f)).fillMaxHeight().background(Forest))
            Text(formatClock((left + 999) / 1000), Modifier.align(Alignment.Center), style = MaterialTheme.typography.titleLarge, color = Color.White)
        }
        IconButton(vm.rest::stop) { AppIcon(R.drawable.ic_close, "Passer le repos", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Séance en cours : barre claire et pleine, à l'opposé des cartes sombres de l'accueil. Elle se vide pendant le repos. */
@Composable
fun ActiveWorkoutBar(vm: GymViewModel, onOpen: () -> Unit) {
    val active by vm.active.collectAsStateWithLifecycle()
    val full = active?.full ?: return
    val timer by vm.rest.state.collectAsStateWithLifecycle()
    val now = rememberNow(250, System::currentTimeMillis)
    val rest = timer
    Box(
        Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(if (rest == null) Accent else Accent.copy(alpha = .55f))
            .clickable(onClickLabel = "Reprendre la séance", onClick = onOpen),
    ) {
        if (rest != null) Box(Modifier.fillMaxWidth(rest.fraction).fillMaxHeight().background(Accent))
        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (rest == null) full.workout.name else "Repos", Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium, color = OnBar, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                formatClock(rest?.let { (it.leftMs + 999) / 1000 } ?: ((now - full.workout.startedAt) / 1000)),
                Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.titleLarge, color = OnBar,
            )
            AppIcon(R.drawable.ic_play, null, tint = OnBar)
        }
    }
}

private val OnBar = Color(0xFF06281A)
