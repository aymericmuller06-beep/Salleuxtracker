package com.example.salleuxtracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.Exercise
import com.example.salleuxtracker.data.Gym
import com.example.salleuxtracker.data.Workout
import com.example.salleuxtracker.data.WorkoutExerciseFull
import com.example.salleuxtracker.data.formatWeight
import com.example.salleuxtracker.data.parseWeight
import com.example.salleuxtracker.data.pulleyFactor

/** Salle de la séance ; toucher pour en changer. */
@Composable
fun GymButton(vm: GymViewModel, workout: Workout) {
    val gyms by vm.gyms.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton({ open = true }, contentPadding = PaddingValues(0.dp)) {
        AppIcon(R.drawable.ic_place, null, Modifier.size(18.dp))
        Text(gyms.find { it.id == workout.gymId }?.name ?: "Choisir la salle", Modifier.padding(start = 6.dp))
    }
    if (open) GymDialog(vm, workout) { open = false }
}

/** [onDone] reçoit vrai si une salle a été choisie. */
@Composable
private fun GymDialog(vm: GymViewModel, workout: Workout, onDone: (Boolean) -> Unit) {
    val gyms by vm.gyms.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    fun pick(id: Long?) {
        vm.setWorkoutGym(workout.id, id)
        onDone(id != null)
    }
    AlertDialog(
        onDismissRequest = { onDone(false) },
        title = { Text("Où t'entraînes-tu ?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                gyms.forEach { g -> GymChoice(g.name, g.id == workout.gymId) { pick(g.id) } }
                if (gyms.isNotEmpty()) GymChoice("Aucune salle", workout.gymId == null) { pick(null) }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        name, { name = it }, Modifier.weight(1f), singleLine = true,
                        label = { Text("Nouvelle salle") }, placeholder = { Text("Basic-Fit Centre") },
                    )
                    IconButton({ vm.addGym(name, workout.id); onDone(true) }, enabled = name.isNotBlank()) { AppIcon(R.drawable.ic_add, "Ajouter la salle") }
                }
            }
        },
        confirmButton = { TextButton({ onDone(false) }) { Text("Fermer") } },
    )
}

@Composable
private fun GymChoice(label: String, selected: Boolean, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, null)
        Text(label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
    }

/** Équivalence de la poulie pour cet exercice ; demande d'abord la salle si elle manque. */
@Composable
fun PulleyButton(vm: GymViewModel, workout: Workout, full: WorkoutExerciseFull) {
    val gyms by vm.gyms.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    val factor = full.item.loadFactor
    TextButton({ open = true }, contentPadding = PaddingValues(0.dp)) {
        Text(if (factor == 1.0) "Régler la poulie" else "Poulie : 20 kg affichés = ${formatWeight(20 * factor)} kg réels")
    }
    if (!open) return
    val gym = gyms.find { it.id == workout.gymId }
    if (gym == null) GymDialog(vm, workout) { chosen -> open = chosen }
    else PulleyDialog(vm, gym, gyms, full.exercise) { open = false }
}

@Composable
private fun PulleyDialog(vm: GymViewModel, gym: Gym, gyms: List<Gym>, exercise: Exercise, onDismiss: () -> Unit) {
    val scales by vm.scales.collectAsStateWithLifecycle()
    val others = gyms - gym
    // Null = kilos réels.
    var reference by rememberSaveable { mutableStateOf(others.firstOrNull()?.id) }
    fun factorOf(id: Long?) = gyms.find { it.id == id }?.let { pulleyFactor(it, exercise.id, scales) } ?: 1.0
    val current = pulleyFactor(gym, exercise.id, scales)
    var here by rememberSaveable { mutableStateOf("20") }
    var there by rememberSaveable { mutableStateOf(formatWeight(20 * current / factorOf(reference))) }
    var all by rememberSaveable { mutableStateOf(false) }
    val from = parseWeight(here) ?: 0.0
    val to = parseWeight(there) ?: 0.0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Poulie à ${gym.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Pour le même effort sur « ${exercise.name} », quels poids sont affichés ?")
                PulleyRow(gym.name, here) { here = it }
                PulleyRow(others.find { it.id == reference }?.name ?: "Poids réel", there) { there = it }
                if (others.isNotEmpty()) {
                    Text("Comparer avec", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (others.map { it.id to it.name } + (null to "Poids réel")).forEach { (id, name) ->
                            FilterChip(id == reference, {
                                reference = id
                                there = formatWeight(from * current / factorOf(id))
                            }, { Text(name) })
                        }
                    }
                }
                Row(Modifier.clickable { all = !all }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(all, null, Modifier.padding(end = 12.dp))
                    Text("Pareil pour toutes les poulies de cette salle")
                }
                Text(
                    "Tes records et ton volume compteront le poids réel, y compris pour tes séances déjà faites ici.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton({ vm.setPulley(gym.id, exercise.id, to * factorOf(reference) / from, all); onDismiss() }, enabled = from > 0 && to > 0) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun PulleyRow(label: String, value: String, onChange: (String) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
    NumberField(value, "0", "$label, poids affiché", true, Modifier.width(88.dp), onChange)
    Text("kg")
}

/** Liste des salles, dans le profil. */
@Composable
fun GymsCard(vm: GymViewModel) {
    val gyms by vm.gyms.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_place)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("Mes salles", style = MaterialTheme.typography.titleMedium)
                Text(
                    "20 kg à la poulie ne se valent pas partout : règle l'équivalence depuis un exercice à la poulie, pendant ta séance.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        gyms.forEach { g ->
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(g.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                MenuButton("Options de ${g.name}", listOf("Renommer" to { renaming = g.id }, "Supprimer" to { deleting = g.id }))
            }
        }
        SoftButton("Ajouter une salle", Modifier.fillMaxWidth().padding(top = 12.dp), R.drawable.ic_add) { adding = true }
    }
    if (adding) NameDialog("Nouvelle salle", "Ajouter", onDismiss = { adding = false }) { vm.addGym(it) }
    gyms.find { it.id == renaming }?.let { g ->
        NameDialog("Renommer la salle", "Renommer", g.name, { renaming = null }) { vm.renameGym(g.id, it) }
    }
    gyms.find { it.id == deleting }?.let { g ->
        ConfirmDialog(
            "Supprimer « ${g.name} » ?", "Ses réglages de poulie seront perdus. Tes séances et leurs poids réels sont conservés.",
            "Supprimer", { deleting = null },
        ) { vm.deleteGym(g.id) }
    }
}
