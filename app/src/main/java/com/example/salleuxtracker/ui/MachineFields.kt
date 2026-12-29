package com.example.salleuxtracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.Exercise
import com.example.salleuxtracker.data.MachineSetting
import com.example.salleuxtracker.data.WorkoutExerciseFull
import com.example.salleuxtracker.data.formatWeight
import com.example.salleuxtracker.data.machineSettings
import com.example.salleuxtracker.data.parseWeight
import com.example.salleuxtracker.ui.theme.Accent

@Composable
private fun Chip(icon: Int?, onClick: (() -> Unit)?, content: @Composable () -> Unit) = Row(
    Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 40.dp).padding(horizontal = 14.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    icon?.let { AppIcon(it, null, Modifier.size(18.dp), Accent) }
    content()
}

/** Bandeau des réglages d'une machine (hauteur, siège…), gardés d'une séance à l'autre. [onChange] null = lecture seule. */
@Composable
fun MachineSettings(exercise: Exercise, onChange: ((List<MachineSetting>) -> Unit)?) {
    val settings = exercise.machineSettings
    if (settings.isEmpty() && onChange == null) return
    // -1 = nouveau, null = fermé.
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        settings.forEachIndexed { i, s ->
            Chip(null, onChange?.let { { editing = i } }) {
                Text(s.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(s.value, style = MaterialTheme.typography.titleSmall, color = Accent)
            }
        }
        if (onChange != null) {
            Chip(R.drawable.ic_tune, { editing = -1 }) {
                Text(if (settings.isEmpty()) "Ajouter un réglage de machine" else "Ajouter", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    val index = editing
    if (index != null && onChange != null) {
        val old = settings.getOrNull(index)
        SettingDialog(old, { editing = null }, old?.let { { onChange(settings - it) } }) { new ->
            onChange(if (old == null) settings + new else settings.map { if (it === old) new else it })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingDialog(old: MachineSetting?, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (MachineSetting) -> Unit) {
    var name by rememberSaveable { mutableStateOf(old?.name ?: "Hauteur") }
    var value by rememberSaveable { mutableStateOf(old?.value.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Réglage de la machine") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Hauteur", "Siège", "Dossier", "Appui", "Amplitude").forEach { FilterChip(it == name, { name = it }, { Text(it) }) }
                }
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Réglage") }, singleLine = true)
                OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth(), label = { Text("Valeur") }, placeholder = { Text("6") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton({ onDismiss(); onSave(MachineSetting(name.trim(), value.trim())) }, enabled = name.isNotBlank() && value.isNotBlank()) { Text("Enregistrer") }
        },
        dismissButton = {
            Row {
                onDelete?.let { TextButton({ onDismiss(); it() }) { Text("Supprimer", color = MaterialTheme.colorScheme.error) } }
                TextButton(onDismiss) { Text("Annuler") }
            }
        },
    )
}

private fun factorLabel(factor: Double) = if (factor == 1.0) "Poids habituels" else "20 kg ici = ${formatWeight(20 * factor)} kg d'habitude"

/** Une autre poulie n'affiche pas les mêmes kilos pour le même effort : dit à combien ils correspondent. */
@Composable
fun WeightMatchButton(vm: GymViewModel, full: WorkoutExerciseFull) {
    var open by rememberSaveable { mutableStateOf(false) }
    val factor = full.item.loadFactor
    Row(Modifier.padding(vertical = 4.dp)) {
        Chip(R.drawable.ic_scale, { open = true }) {
            Text(if (factor == 1.0) "Correspondance de poids" else factorLabel(factor), style = MaterialTheme.typography.labelLarge)
        }
    }
    if (open) WeightMatchDialog(vm, full) { open = false }
}

@Composable
private fun WeightMatchDialog(vm: GymViewModel, full: WorkoutExerciseFull, onDismiss: () -> Unit) {
    val exercise = full.exercise
    val used by remember(exercise.id) { vm.factors(exercise.id) }.collectAsStateWithLifecycle(emptyList())
    val options = (listOf(1.0) + used).distinct()
    var here by rememberSaveable { mutableStateOf("20") }
    var usual by rememberSaveable { mutableStateOf("") }
    val from = parseWeight(here) ?: 0.0
    val to = parseWeight(usual) ?: 0.0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Correspondance de poids") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Cette poulie n'affiche pas les mêmes poids que d'habitude pour le même effort ? Indique à combien ils correspondent : tes charges proposées, records et volume en tiendront compte.",
                    Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                options.forEach { f ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.setFactor(full.item.id, f); onDismiss() }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(f == full.item.loadFactor, null)
                        Text(factorLabel(f), Modifier.padding(start = 12.dp))
                    }
                }
                Text("Nouvelle correspondance", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, color = Accent)
                MatchRow("Affiché ici", here) { here = it }
                MatchRow("Comme d'habitude", usual) { usual = it }
            }
        },
        confirmButton = { TextButton({ vm.setFactor(full.item.id, to / from); onDismiss() }, enabled = from > 0 && to > 0) { Text("Enregistrer") } },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun MatchRow(label: String, value: String, onChange: (String) -> Unit) = Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f))
    NumberField(value, "0", "$label, en kilos", true, Modifier.width(88.dp), onChange)
    Text("kg")
}
