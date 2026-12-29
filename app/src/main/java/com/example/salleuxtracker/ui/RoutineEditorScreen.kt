package com.example.salleuxtracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.Effort
import com.example.salleuxtracker.data.Exercise
import com.example.salleuxtracker.data.ExerciseDraft
import com.example.salleuxtracker.data.Load
import com.example.salleuxtracker.data.MACHINE
import com.example.salleuxtracker.data.MachineSetting
import com.example.salleuxtracker.data.SetDraft
import com.example.salleuxtracker.data.SetType
import com.example.salleuxtracker.data.blocks
import com.example.salleuxtracker.data.effort
import com.example.salleuxtracker.data.formatWeight
import com.example.salleuxtracker.data.link
import com.example.salleuxtracker.data.load
import com.example.salleuxtracker.data.newDraft
import com.example.salleuxtracker.data.replacedBy
import com.example.salleuxtracker.data.moveBlock
import com.example.salleuxtracker.data.parseWeight
import com.example.salleuxtracker.data.toDraft
import com.example.salleuxtracker.data.unlink

private val draftsSaver = listSaver<List<ExerciseDraft>, String>(
    save = { list ->
        list.flatMap { e ->
            listOf("${e.exerciseId}", "${e.restSeconds}", "${e.superset}", e.note, "${e.sets.size}") +
                e.sets.flatMap { listOf(it.type.name, it.weight?.toString().orEmpty(), it.reps?.toString().orEmpty()) }
        }
    },
    restore = { flat ->
        val it = flat.iterator()
        buildList {
            while (it.hasNext()) {
                val id = it.next().toLong()
                val rest = it.next().toInt()
                val superset = it.next().toInt()
                val note = it.next()
                val sets = List(it.next().toInt()) { _ -> SetDraft(SetType.valueOf(it.next()), it.next().toDoubleOrNull(), it.next().toIntOrNull()) }
                add(ExerciseDraft(id, rest, note, sets, superset))
            }
        }
    },
)

private fun <T> List<T>.with(index: Int, value: T) = toMutableList().also { it[index] = value }
private fun <T> List<T>.without(index: Int) = filterIndexed { i, _ -> i != index }

@Composable
fun RoutineEditorScreen(vm: GymViewModel, id: Long, onClose: () -> Unit) {
    val exercises by vm.exercises.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var items by rememberSaveable(stateSaver = draftsSaver) { mutableStateOf(emptyList()) }
    var loaded by rememberSaveable { mutableStateOf(id == 0L) }
    var changed by rememberSaveable { mutableStateOf(false) }
    // -1 = ajouter, sinon la place de l'exercice à remplacer ; null = fermé.
    var picking by rememberSaveable { mutableStateOf<Int?>(null) }
    var linking by rememberSaveable { mutableStateOf<Int?>(null) }
    var confirmLeave by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(id) {
        if (loaded) return@LaunchedEffect
        vm.loadRoutine(id)?.let { r ->
            name = r.routine.name
            items = r.sortedItems.map { it.toDraft() }
        }
        loaded = true
    }
    fun edit(new: List<ExerciseDraft>) {
        items = new
        changed = true
    }

    picking?.let { index ->
        fun exercise(id: Long) = exercises.first { it.id == id }
        val old = items.getOrNull(index)
        ExercisePicker(vm, items.map { it.exerciseId }.toSet(), old?.let { exercise(it.exerciseId) }, single = old != null, onDismiss = { picking = null }) { ids ->
            edit(
                if (old == null) items + ids.map { exercise(it).newDraft() }
                else items.with(index, old.replacedBy(exercise(ids.first()), exercise(old.exerciseId))),
            )
            picking = null
        }
        return
    }

    val blocks = items.withIndex().toList().blocks { it.value.superset }
    linking?.let { index ->
        val free = blocks.filter { it.size == 1 }.map { it.single() }.filter { it.index != index }
            .mapNotNull { (i, d) -> exercises.find { it.id == d.exerciseId }?.takeIf { it.effort != Effort.TIMER }?.let { i to it } }
        PartnerDialog(free, { linking = null }) { edit(items.link(index, it)) }
    }

    fun leave() = if (changed) confirmLeave = true else onClose()
    BackHandler(onBack = ::leave)
    Screen(
        if (id == 0L) "Nouvelle routine" else "Routine", Modifier.imePadding(), onBack = ::leave,
        actions = {
            PrimaryButton("Enregistrer", Modifier.padding(end = 8.dp), enabled = loaded && name.isNotBlank() && items.isNotEmpty()) {
                vm.saveRoutine(id, name.trim(), items)
                onClose()
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedTextField(
                    name, { name = it; changed = true }, Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.medium,
                    label = { Text("Nom de la routine") }, placeholder = { Text("Push, Pull, Jambes…") },
                )
            }
            itemsIndexed(blocks) { b, block ->
                val first = block.first().index
                val moves = buildList {
                    if (b > 0) add("Monter" to { edit(items.moveBlock(first, -1)) })
                    if (b < blocks.lastIndex) add("Descendre" to { edit(items.moveBlock(first, 1)) })
                }
                @Composable
                fun Card(i: Int, item: ExerciseDraft, actions: List<Pair<String, () -> Unit>>) = DraftCard(
                    item, exercises.find { it.id == item.exerciseId }, actions + ("Remplacer l'exercice" to { picking = i }) + ("Retirer" to { edit(items.without(i)) }), inSuperset = block.size > 1, onSettings = { vm.setMachineSettings(item.exerciseId, it) },
                    // Relit la liste courante : deux champs peuvent changer entre deux recompositions.
                    onChange = { change -> edit(items.with(i, change(items[i]))) },
                )
                if (block.size == 1) {
                    val item = block.single().value
                    val timer = exercises.find { it.id == item.exerciseId }?.effort == Effort.TIMER
                    Card(first, item, if (timer) moves else moves + ("Mettre en superset" to { linking = first }))
                } else SupersetCard(
                    moves + listOf("Ajouter un exercice" to { linking = first }, "Défaire le superset" to { edit(items.unlink(first)) }),
                    footer = {
                        Box(Modifier.padding(horizontal = 10.dp)) {
                            RestMenu(block.first().value.restSeconds, "Repos en fin de superset") { rest ->
                                val range = block.first().index..block.last().index
                                edit(items.mapIndexed { i, e -> if (i in range) e.copy(restSeconds = rest) else e })
                            }
                        }
                    },
                ) { block.forEach { (i, item) -> Card(i, item, emptyList()) } }
            }
            item {
                OutlineButton("Ajouter des exercices", Modifier.fillMaxWidth(), R.drawable.ic_add) { picking = -1 }
            }
        }
    }
    if (confirmLeave) {
        ConfirmDialog(
            "Quitter sans enregistrer ?", "Tes modifications seront perdues.", "Quitter", { confirmLeave = false }, "Continuer", onClose,
        )
    }
}

@Composable
private fun DraftCard(
    item: ExerciseDraft, exercise: Exercise?, menu: List<Pair<String, () -> Unit>>, inSuperset: Boolean, onSettings: (List<MachineSetting>) -> Unit,
    onChange: ((ExerciseDraft) -> ExerciseDraft) -> Unit,
) = Column(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 8.dp),
) {
    val name = exercise?.name.orEmpty()
    val timer = exercise?.effort == Effort.TIMER
    fun changeSet(index: Int, change: (SetDraft) -> SetDraft) = onChange { it.copy(sets = it.sets.with(index, change(it.sets[index]))) }
    Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        exercise?.let { ExercisePreview(it) }
        Text(name, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        MenuButton("Options de $name", menu)
    }
    Column(Modifier.padding(horizontal = 16.dp)) {
        NoteField(item.exerciseId, item.note, "Ajouter une note…") { note -> onChange { it.copy(note = note) } }
        if (timer) Text("Un simple chrono, à lancer pendant la séance.", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else if (!inSuperset) RestMenu(item.restSeconds) { rest -> onChange { it.copy(restSeconds = rest) } }
        if (exercise?.equipment == MACHINE) MachineSettings(exercise, onSettings)
    }
    if (timer) return@Column
    val load = exercise?.load ?: Load.KG
    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        HeaderCell("Série", Modifier.width(48.dp))
        if (load != Load.NONE) HeaderCell(load.header, Modifier.weight(1f))
        HeaderCell((exercise?.effort ?: Effort.REPS).header, Modifier.weight(1f))
    }
    item.sets.forEachIndexed { i, set ->
        Row(Modifier.padding(horizontal = 16.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            SetBadge(item.sets.map { it.type }, i, { type -> changeSet(i) { it.copy(type = type) } }) {
                // Un exercice garde toujours au moins une série.
                if (item.sets.size > 1) onChange { it.copy(sets = it.sets.without(i)) }
            }
            if (load != Load.NONE) NumberField(set.weight?.let(::formatWeight).orEmpty(), "–", "$name, série ${i + 1}, ${load.header}", true, Modifier.weight(1f)) { text ->
                changeSet(i) { it.copy(weight = parseWeight(text)) }
            }
            NumberField(set.reps?.toString().orEmpty(), "–", "$name, série ${i + 1}, répétitions", false, Modifier.weight(1f)) { text ->
                changeSet(i) { it.copy(reps = text.toIntOrNull()) }
            }
        }
    }
    SoftButton("Ajouter une série", Modifier.fillMaxWidth().padding(16.dp, 8.dp), R.drawable.ic_add) {
        onChange { it.copy(sets = it.sets + it.sets.last().copy(type = SetType.NORMAL)) }
    }
}
