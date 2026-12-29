package com.example.salleuxtracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.Effort
import com.example.salleuxtracker.data.Exercise
import com.example.salleuxtracker.data.MACHINE
import com.example.salleuxtracker.data.ExerciseSession
import com.example.salleuxtracker.data.effort
import com.example.salleuxtracker.data.equipments
import com.example.salleuxtracker.data.formatSet
import com.example.salleuxtracker.data.formatWeight
import com.example.salleuxtracker.data.muscles
import com.example.salleuxtracker.data.rankExercises
import com.example.salleuxtracker.data.toSessions
import java.text.Normalizer
import kotlin.math.abs

private val accents = Regex("\\p{Mn}+")
private fun String.searchable() = Normalizer.normalize(this, Normalizer.Form.NFD).replace(accents, "").lowercase()

private const val SUGGESTED = 12

/**
 * Liste avec recherche et filtre, les exercices les plus probables d'abord ; [selected] non null = mode sélection multiple.
 * [current] et [replacing] : voir [rankExercises].
 */
@Composable
private fun ExerciseList(
    vm: GymViewModel, modifier: Modifier, query: String, onQuery: (String) -> Unit,
    current: Set<Long>, replacing: Exercise?, selected: List<Long>?, onClick: (Exercise) -> Unit,
) {
    val exercises by vm.exercises.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val routines by vm.routines.collectAsStateWithLifecycle()
    var muscle by rememberSaveable { mutableStateOf<String?>(null) }
    val ranked = remember(exercises, history, routines, current, replacing) {
        rankExercises(exercises, history, routines, System.currentTimeMillis(), current, replacing)
    }
    val browsing = query.isBlank() && muscle == null
    val shown = remember(ranked, query, muscle) {
        val text = query.searchable().trim()
        val words = text.split(" ").filter { it.isNotBlank() }
        val found = ranked.filter { e ->
            val all = "${e.name} ${e.muscle} ${e.equipment}".searchable()
            (muscle == null || e.muscle == muscle) && words.all { it in all }
        }
        when {
            browsing -> found.take(SUGGESTED) + exercises.filter { it !in found.take(SUGGESTED) }
            // Le nom qui commence par la recherche passe devant.
            text.isNotEmpty() -> found.sortedBy { if (it.name.searchable().startsWith(text)) 0 else 1 }
            else -> found
        }
    }
    // Une liste neuve à chaque recherche ou filtre : on repart toujours du haut.
    val listState = rememberSaveable(query, muscle, saver = LazyListState.Saver) { LazyListState() }
    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            query, onQuery, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true,
            placeholder = { Text("Rechercher un exercice") }, leadingIcon = { AppIcon(R.drawable.ic_search, null) },
            trailingIcon = if (query.isEmpty()) null else { { IconButton({ onQuery("") }) { AppIcon(R.drawable.ic_close, "Effacer") } } },
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            muscles.forEach { m -> FilterChip(muscle == m, { muscle = if (muscle == m) null else m }, { Text(m) }) }
        }
        LazyColumn(Modifier.weight(1f), listState) {
            if (shown.isEmpty() && exercises.isNotEmpty()) {
                item { EmptyState("Aucun résultat", "Tu peux créer ton propre exercice avec le bouton +.") }
            }
            itemsIndexed(shown, key = { _, e -> e.id }) { i, e ->
                if (browsing && i == 0) ListTitle(if (replacing == null) "Pour toi" else "À la place")
                if (browsing && i == SUGGESTED) ListTitle("Tous les exercices")
                ListItem(
                    headlineContent = { Text(e.name) },
                    leadingContent = { ExercisePreview(e, 56.dp) },
                    supportingContent = { Text("${e.muscle} · ${e.equipment}") },
                    trailingContent = selected?.let { { Checkbox(e.id in it, onCheckedChange = null) } },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { onClick(e) },
                )
            }
        }
    }
}

@Composable
private fun ListTitle(text: String) =
    Text(text, Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

/** [current] : exercices déjà présents. [single] : un appui choisit l'exercice et ferme aussitôt. */
@Composable
fun ExercisePicker(
    vm: GymViewModel, current: Set<Long>, replacing: Exercise? = null, single: Boolean = replacing != null,
    title: String = if (single) "Remplacer par" else "Ajouter", onDismiss: () -> Unit, onPick: (List<Long>) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(listOf<Long>()) }
    var creating by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = onDismiss)
    Screen(
        title, Modifier.imePadding(), onBack = onDismiss, backIcon = R.drawable.ic_close,
        actions = {
            IconButton({ creating = true }) { AppIcon(R.drawable.ic_add, "Créer un exercice") }
            if (!single) {
                PrimaryButton(
                    if (selected.isEmpty()) "Ajouter" else "Ajouter (${selected.size})", Modifier.padding(end = 8.dp), enabled = selected.isNotEmpty(),
                ) { onPick(selected) }
            }
        },
    ) { padding ->
        ExerciseList(vm, Modifier.padding(padding), query, { query = it }, current, replacing, selected.takeUnless { single }) { e ->
            if (single) onPick(listOf(e.id)) else selected = if (e.id in selected) selected - e.id else selected + e.id
        }
    }
    // La recherche mène droit au nouvel exercice.
    if (creating) CreateExerciseDialog(vm, query, { creating = false }) { query = it }
}

@Composable
private fun CreateExerciseDialog(vm: GymViewModel, initial: String, onDismiss: () -> Unit, onCreated: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    var muscle by rememberSaveable { mutableStateOf(muscles.first()) }
    var equipment by rememberSaveable { mutableStateOf(equipments.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nouvel exercice") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nom") }, singleLine = true)
                ChipChoice("Muscle", muscles, muscle) { muscle = it }
                ChipChoice("Matériel", equipments, equipment) { equipment = it }
            }
        },
        confirmButton = {
            TextButton({ vm.createExercise(name, muscle, equipment); onDismiss(); onCreated(name.trim()) }, enabled = name.isNotBlank()) { Text("Créer") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun ChipChoice(label: String, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Text(label, style = MaterialTheme.typography.labelLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(it == selected, { onSelect(it) }, { Text(it) }) }
    }
}

@Composable
fun ExerciseDetailScreen(vm: GymViewModel, id: Long, onBack: () -> Unit) {
    val exercises by vm.exercises.collectAsStateWithLifecycle()
    val logged by remember(id) { vm.loggedSets(id) }.collectAsStateWithLifecycle(null)
    val sessions = remember(logged) { logged?.toSessions() }
    val exercise = exercises.find { it.id == id }
    Screen(exercise?.name.orEmpty(), onBack = onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            if (exercise != null) {
                item {
                    ExerciseIllustration(exercise, Modifier.padding(horizontal = 16.dp))
                    Row(Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(exercise.muscle)
                        Pill(exercise.equipment)
                    }
                    if (exercise.equipment == MACHINE) {
                        Column(Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp)) { MachineSettings(exercise) { vm.setMachineSettings(exercise.id, it) } }
                    }
                }
            }
            if (sessions == null) return@LazyColumn
            if (sessions.isEmpty()) {
                item { EmptyState("Pas encore de données", "Ta progression s'affichera ici après ta première séance avec cet exercice.") }
                return@LazyColumn
            }
            val effort = exercise?.effort ?: Effort.REPS
            val weighted = effort == Effort.REPS && sessions.any { it.bestWeight > 0 }
            item {
                Row(Modifier.fillMaxWidth().padding(16.dp)) {
                    if (weighted) {
                        Stat("Charge max", "${formatWeight(sessions.maxOf { it.bestWeight })} kg", Modifier.weight(1f))
                        Stat("1RM estimé", "${formatWeight(sessions.maxOf { it.best1rm })} kg", Modifier.weight(1f))
                    } else {
                        Stat("Maximum", exercise.formatSet(null, sessions.maxOf { it.bestReps }), Modifier.weight(1f))
                    }
                    Stat("Séances", "${sessions.size}", Modifier.weight(1f))
                }
            }
            if (sessions.size >= 2) {
                item {
                    if (weighted) ProgressChart("1RM estimé par séance", sessions, { it.best1rm }) { "${formatWeight(it)} kg" }
                    else ProgressChart("Meilleure série par séance", sessions, { it.bestReps.toDouble() }) { exercise.formatSet(null, it.toInt()) }
                }
            }
            items(sessions.asReversed(), key = { it.workoutId }) { s ->
                HorizontalDivider()
                Column(Modifier.padding(16.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(formatDate(s.startedAt, "EEEE d MMMM yyyy"), style = MaterialTheme.typography.titleSmall)
                    Text(s.sets.joinToString("  ·  ") { exercise.formatSet(it.weight, it.reps) }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Courbe à une série ; toucher un point affiche sa valeur (la dernière par défaut). */
@Composable
private fun ProgressChart(
    title: String, sessions: List<ExerciseSession>, value: (ExerciseSession) -> Double, format: (Double) -> String,
) {
    val points = sessions.takeLast(20)
    val values = points.map(value)
    var picked by remember(points.size) { mutableIntStateOf(points.lastIndex) }
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val low = values.min()
    val high = values.max()
    Column(Modifier.padding(16.dp, 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(format(values[picked]), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            Text(formatDate(points[picked].startedAt, "d MMM yyyy"), color = muted)
        }
        Canvas(
            Modifier.fillMaxWidth().height(160.dp).padding(vertical = 8.dp)
                .semantics { contentDescription = "$title, de ${format(values.first())} à ${format(values.last())}" }
                .pointerInput(points.size) {
                    detectTapGestures { tap ->
                        val pad = 8.dp.toPx()
                        val step = (size.width - 2 * pad) / points.lastIndex
                        picked = points.indices.minBy { abs(pad + it * step - tap.x) }
                    }
                },
        ) {
            val pad = 8.dp.toPx()
            fun at(i: Int) = Offset(
                pad + i * (size.width - 2 * pad) / points.lastIndex,
                if (high == low) size.height / 2
                else (pad + (size.height - 2 * pad) * (1 - (values[i] - low) / (high - low))).toFloat(),
            )
            listOf(pad, size.height - pad).forEach { drawLine(grid, Offset(0f, it), Offset(size.width, it), 1.dp.toPx()) }
            val x = at(picked).x
            drawLine(muted, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            val path = Path().apply {
                points.indices.forEach { i -> at(i).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
            }
            drawPath(path, line, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            points.indices.forEach { i ->
                val r = if (i == picked) 6.dp else 4.dp
                drawCircle(surface, (r + 2.dp).toPx(), at(i))
                drawCircle(line, r.toPx(), at(i))
            }
        }
        Text(
            if (low == high) "Stable à ${format(low)}" else "De ${format(low)} (min) à ${format(high)} (max)",
            style = MaterialTheme.typography.labelMedium, color = muted,
        )
    }
}
