package com.example.salleuxtracker.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.Effort
import com.example.salleuxtracker.data.MACHINE
import com.example.salleuxtracker.data.MuscleSets
import com.example.salleuxtracker.data.RecordKind
import com.example.salleuxtracker.data.RoutineExerciseFull
import com.example.salleuxtracker.data.RoutineFull
import com.example.salleuxtracker.data.SetType
import com.example.salleuxtracker.data.WorkoutExerciseFull
import com.example.salleuxtracker.data.WorkoutFull
import com.example.salleuxtracker.data.allRecords
import com.example.salleuxtracker.data.effort
import com.example.salleuxtracker.data.formatSet
import com.example.salleuxtracker.data.formatWeight
import com.example.salleuxtracker.data.muscleLoad
import com.example.salleuxtracker.data.muscleSets
import com.example.salleuxtracker.data.routineWorkouts
import com.example.salleuxtracker.ui.theme.Accent
import com.example.salleuxtracker.ui.theme.OnPrimary
import com.example.salleuxtracker.ui.theme.Primary
import com.example.salleuxtracker.ui.theme.PrimaryDeep
import com.example.salleuxtracker.ui.theme.RecordColor

@Composable
fun TrainScreen(vm: GymViewModel, onWorkout: () -> Unit, onEditRoutine: (Long) -> Unit) {
    val routines by vm.routines.collectAsStateWithLifecycle()
    val active by vm.active.collectAsStateWithLifecycle()
    val free = active == null
    val history by vm.history.collectAsStateWithLifecycle()
    val open by vm.openFolders.collectAsStateWithLifecycle()
    val folders = routines.map { it.routine.folder }.filter { it.isNotEmpty() }.distinct()
    var toDelete by remember { mutableStateOf<RoutineFull?>(null) }
    var toMove by remember { mutableStateOf<RoutineFull?>(null) }
    // Dossier en cours d'édition ; vide = nouveau.
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var preview by rememberSaveable { mutableStateOf<Long?>(null) }
    var preselected by remember { mutableStateOf<Long?>(null) }

    Screen("Séance") { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                StartCard(free) {
                    vm.startWorkout(null)
                    onWorkout()
                }
            }
            item {
                Text("Mes routines", Modifier.padding(top = 8.dp, bottom = 10.dp), style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton("Routine", Modifier.weight(1f), R.drawable.ic_add) { onEditRoutine(0) }
                    if (routines.isNotEmpty()) SoftButton("Dossier", Modifier.weight(1f), R.drawable.ic_folder) { folder = "" }
                }
            }
            if (routines.isEmpty()) {
                item { EmptyState("Aucune routine", "Crée une routine (Push, Pull, Jambes…) pour lancer ta séance en un geste.") }
            }
            fun LazyListScope.cards(list: List<RoutineFull>) = items(list, key = { it.routine.id }) { r ->
                AppCard(onClick = { preview = r.routine.id }) {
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
                                "Ranger dans un dossier" to { toMove = r },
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
            cards(routines.filter { it.routine.folder.isEmpty() })
            folders.forEach { name ->
                val list = routines.filter { it.routine.folder == name }
                item(key = "dossier $name") {
                    FolderRow(name, list, name in open, { vm.toggleFolder(name) }, { folder = name }) { vm.deleteFolder(name) }
                }
                if (name in open) cards(list)
            }
        }
    }
    toDelete?.let { r ->
        ConfirmDialog(
            "Supprimer « ${r.routine.name} » ?", "Tes séances déjà enregistrées sont conservées.", "Supprimer", { toDelete = null },
        ) { vm.deleteRoutine(r.routine.id) }
    }
    routines.find { it.routine.id == preview }?.let { r ->
        RoutinePreview(r, history, free, { preview = null }, { onEditRoutine(r.routine.id) }) {
            vm.startWorkout(r.routine.id)
            onWorkout()
        }
    }
    toMove?.let { r ->
        MoveDialog(r, folders, { toMove = null }, { vm.setFolder(r.routine.id, it) }) { preselected = r.routine.id; folder = "" }
    }
    folder?.let { old ->
        FolderDialog(old, routines, preselected, { folder = null; preselected = null }) { name, ids -> vm.saveFolder(old.ifEmpty { null }, name, ids) }
    }
}

/** Contenu d'une routine, avant de la lancer. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoutinePreview(r: RoutineFull, history: List<WorkoutFull>, free: Boolean, onDismiss: () -> Unit, onEdit: () -> Unit, onStart: () -> Unit) = ModalBottomSheet(
    onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(r.routine.name, style = MaterialTheme.typography.headlineMedium)
        Text(
            "${r.items.size} exercices · ${r.items.sumOf { it.sets.size }} séries", Modifier.padding(bottom = 12.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RoutineMuscles(remember(r) { muscleSets(r) })
            RoutineWorkCard(remember(history, r.routine) { routineWorkouts(history, r.routine) })
            r.blocks.forEach { block ->
                if (block.size == 1) PlannedExercise(block.single()) else SupersetCard { block.forEach { PlannedExercise(it) } }
            }
        }
        Row(Modifier.padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton("Modifier", icon = R.drawable.ic_edit) { onDismiss(); onEdit() }
            PrimaryButton(if (free) "Démarrer" else "Séance déjà en cours", Modifier.weight(1f), R.drawable.ic_play, free) { onDismiss(); onStart() }
        }
    }
}

/** Ce que la routine fait travailler, en séries prévues. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutineMuscles(load: List<MuscleSets>) {
    if (load.isEmpty()) return
    val (targeted, support) = load.partition { it.direct > 0 }
    AppCard {
        Text("Ce qu'elle travaille", style = MaterialTheme.typography.titleMedium)
        BodyMap(load.map { it.muscle to it.total }, Modifier.padding(vertical = 12.dp), 190.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            targeted.sortedByDescending { it.direct }.forEach { Pill("${it.muscle} · ${formatWeight(it.direct)} série${if (it.direct > 1) "s" else ""}") }
        }
        if (support.isNotEmpty()) Text(
            "En soutien : ${support.joinToString { it.muscle.lowercase() }}", Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PlannedExercise(e: RoutineExerciseFull) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = .5f)).padding(12.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    ExercisePreview(e.exercise)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(e.exercise.name, style = MaterialTheme.typography.titleSmall)
        if (e.exercise.effort == Effort.TIMER) Text("Chrono", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else e.sortedSets.forEach { s ->
            val done = if (s.reps == null && s.weight == null) "libre" else e.exercise.formatSet(s.weight, s.reps)
            val type = if (s.type == SetType.NORMAL) "" else " · ${s.type.label.lowercase()}"
            Text(done + type, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (e.item.note.isNotBlank()) Text(e.item.note, style = MaterialTheme.typography.bodySmall)
        if (e.exercise.equipment == MACHINE) MachineSettings(e.exercise, null)
    }
}

@Composable
private fun FolderRow(name: String, routines: List<RoutineFull>, open: Boolean, onToggle: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer)
        .clickable(onClickLabel = if (open) "Replier" else "Dérouler", onClick = onToggle).padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val angle by animateFloatAsState(if (open) 90f else 0f, label = "dossier")
    AppIcon(R.drawable.ic_folder, null, tint = Accent)
    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
        Text(name, style = MaterialTheme.typography.titleMedium)
        Text(
            routines.joinToString(" · ") { it.routine.name }, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    AppIcon(R.drawable.ic_next, null, Modifier.rotate(angle), MaterialTheme.colorScheme.onSurfaceVariant)
    MenuButton("Options du dossier $name", listOf("Modifier le dossier" to onEdit, "Supprimer le dossier (garde les routines)" to onDelete))
}

/** Nom du dossier et routines qu'il contient. */
@Composable
private fun FolderDialog(old: String, routines: List<RoutineFull>, preselected: Long?, onDismiss: () -> Unit, onSave: (String, List<Long>) -> Unit) {
    var name by rememberSaveable { mutableStateOf(old) }
    var picked by rememberSaveable {
        mutableStateOf(routines.filter { (old.isNotEmpty() && it.routine.folder == old) || it.routine.id == preselected }.map { it.routine.id })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (old.isEmpty()) "Nouveau dossier" else "Dossier") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, Modifier.padding(bottom = 8.dp), label = { Text("Nom") }, singleLine = true)
                routines.forEach { r ->
                    val id = r.routine.id
                    Row(
                        Modifier.fillMaxWidth().toggleable(id in picked, role = Role.Checkbox) { on -> picked = if (on) picked + id else picked - id }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(id in picked, null, Modifier.padding(end = 12.dp))
                        Text(r.routine.name)
                    }
                }
            }
        },
        confirmButton = { TextButton({ onDismiss(); onSave(name.trim(), picked) }, enabled = name.isNotBlank() && picked.isNotEmpty()) { Text("Enregistrer") } },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun MoveDialog(r: RoutineFull, folders: List<String>, onDismiss: () -> Unit, onMove: (String) -> Unit, onNew: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Ranger « ${r.routine.name} »") },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            @Composable
            fun Choice(text: String, onClick: () -> Unit) =
                Text(text, Modifier.fillMaxWidth().clickable { onDismiss(); onClick() }.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
            folders.filter { it != r.routine.folder }.forEach { Choice(it) { onMove(it) } }
            if (r.routine.folder.isNotEmpty()) Choice("Aucun dossier") { onMove("") }
            Choice("Nouveau dossier…", onNew)
        }
    },
    confirmButton = {},
    dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
)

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
                Modifier.size(56.dp).clip(CircleShape).background(if (enabled) OnPrimary else MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) { AppIcon(R.drawable.ic_add, null, Modifier.size(28.dp), if (enabled) PrimaryDeep else MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    if (enabled) HeroCard(Modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onStart), text)
    else AppCard(Modifier.alpha(.45f).semantics { disabled() }, content = text)
}

@Composable
private fun PlayButton(description: String, enabled: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(52.dp).alpha(if (enabled) 1f else .35f).clip(CircleShape)
        .background(if (enabled) Primary else MaterialTheme.colorScheme.surfaceContainerHighest)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { AppIcon(R.drawable.ic_play, description, tint = OnPrimary) }

@Composable
private fun WorkoutStats(w: WorkoutFull) = Row(Modifier.fillMaxWidth()) {
    Stat("Durée", formatDuration(w.durationMs), Modifier.weight(1f))
    Stat("Volume", formatVolume(w.volume), Modifier.weight(1f))
    Stat("Séries", "${w.doneSets.size}", Modifier.weight(.7f))
    Stat("Records", "${w.doneSets.count { it.pr }}", Modifier.weight(.7f))
}

/** Calendrier, puis journal : une ligne par séance, datée à gauche et regroupée par mois. */
@Composable
fun HistoryScreen(vm: GymViewModel, onOpen: (Long) -> Unit) {
    val history by vm.history.collectAsStateWithLifecycle()
    var toDelete by remember { mutableStateOf<WorkoutFull?>(null) }
    toDelete?.let { w ->
        ConfirmDialog(
            "Supprimer « ${w.workout.name} » ?", "Séance du ${formatDate(w.workout.startedAt, "d MMMM")}. Elle disparaîtra aussi de ta progression.",
            "Supprimer", { toDelete = null },
        ) { vm.deleteWorkout(w.workout.id) }
    }
    Screen("Historique") { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "calendar") { MonthCalendar(history, Modifier.padding(16.dp, 4.dp), onOpen) }
            history.groupBy { formatDate(it.workout.startedAt, "MMMM yyyy") }.forEach { (month, workouts) ->
                item(key = month) {
                    Row(Modifier.fillMaxWidth().padding(16.dp, 16.dp, 16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(month, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Accent)
                        Text("${workouts.size} séance${if (workouts.size > 1) "s" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(workouts, key = { it.workout.id }) { HistoryRow(it, { toDelete = it }) { onOpen(it.workout.id) } }
            }
        }
    }
}

@Composable
private fun HistoryRow(w: WorkoutFull, onDelete: () -> Unit, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = "Supprimer la séance", onLongClick = onDelete, onClick = onClick).padding(16.dp, 14.dp),
) {
    Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(formatDate(w.workout.startedAt, "EEE"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatDate(w.workout.startedAt, "d"), style = MaterialTheme.typography.headlineMedium)
    }
    Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(w.workout.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val records = w.doneSets.count { it.pr }
            if (records > 0) {
                AppIcon(R.drawable.ic_crown, "Records", Modifier.size(16.dp), RecordColor)
                Text("$records", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge, color = RecordColor)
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
    vm: GymViewModel, id: Long, onBack: () -> Unit, onExercise: (Long) -> Unit, onEdit: () -> Unit, onWorkout: () -> Unit, onShare: () -> Unit,
) {
    val history by vm.history.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf(false) }
    var naming by rememberSaveable { mutableStateOf(false) }
    val active by vm.active.collectAsStateWithLifecycle()
    val workout = history.find { it.workout.id == id }
    val records = remember(history, id) { allRecords(history.asReversed())[id].orEmpty() }
    Screen(
        workout?.workout?.name.orEmpty(), onBack = onBack,
        actions = {
            if (workout != null) IconButton(onShare) { AppIcon(R.drawable.ic_share, "Partager la séance", tint = Accent) }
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
            val load = muscleLoad(listOf(workout))
            if (load.isNotEmpty()) item { MuscleCard(load) }
            items(workout.blocks, key = { it.first().item.id }) { block ->
                if (block.size == 1) DoneExercise(block.single(), records, onExercise)
                else SupersetCard { block.forEach { DoneExercise(it, records, onExercise) } }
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
        NameDialog("Nouvelle routine", "Créer", workout?.workout?.name.orEmpty(), { naming = false }) { vm.routineFromWorkout(id, it) }
    }
}

@Composable
private fun DoneExercise(e: WorkoutExerciseFull, records: Map<Long, RecordKind>, onExercise: (Long) -> Unit) = AppCard(onClick = { onExercise(e.exercise.id) }) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ExerciseThumb(e.exercise, size = 48.dp)
        Text(e.exercise.name, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
    }
    if (e.item.note.isNotBlank()) Text(e.item.note, color = MaterialTheme.colorScheme.onSurfaceVariant)
    var number = 0
    e.sortedSets.forEach { s ->
        if (s.type != SetType.WARMUP) number++
        val record = records[s.id]
        Row(
            Modifier.padding(top = 4.dp).fillMaxWidth().clip(MaterialTheme.shapes.small)
                .background(if (record != null) RecordColor.copy(alpha = .3f) else Color.Transparent).padding(6.dp, 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(s.type.short.ifEmpty { "$number" }, Modifier.width(28.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            val real = if (e.item.loadFactor == 1.0 || s.weight == null) "" else " (${formatWeight(e.load(s))} kg d'habitude)"
            Text(e.exercise.formatSet(s.weight, s.reps))
            Text(real)
            if (record != null) AppIcon(R.drawable.ic_crown, "Record", Modifier.padding(start = 6.dp).size(18.dp), RecordColor)
        }
    }
}
