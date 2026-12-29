package com.example.salleuxtracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.salleuxtracker.data.HevyMatch
import com.example.salleuxtracker.data.ImportResult

/** Vérification avant import : ce que contient le fichier, et à quel exercice de l'app correspond chacun des siens. */
@Composable
fun ImportScreen(vm: GymViewModel, onClose: () -> Unit) {
    val state by vm.hevy.collectAsStateWithLifecycle()
    val exercises by vm.exercises.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    var routines by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ImportResult?>(null) }
    val draft = state
    if (draft == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    fun close() { onClose(); vm.closeHevy() }
    picking?.let { title ->
        ExercisePicker(vm, emptySet(), single = true, title = title, onDismiss = { picking = null }) { ids ->
            exercises.find { it.id == ids.first() }?.let { vm.matchHevy(title, it) }
            picking = null
        }
        return
    }
    BackHandler { if (!busy) close() }
    Screen("Import Hevy", onBack = { if (!busy) close() }, actions = {
        PrimaryButton("Importer", Modifier.padding(end = 8.dp), enabled = !busy) {
            busy = true
            vm.importHevy(routines) { result = it }
        }
    }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                HeroCard {
                    Text("${draft.workouts.size} séances", style = MaterialTheme.typography.headlineSmall)
                    Text("Du ${formatDate(draft.workouts.first().start, "d MMM yyyy")} au ${formatDate(draft.workouts.last().start, "d MMM yyyy")}")
                    Text("Les séances déjà dans l'app ne sont pas doublées : leurs exercices sont corrigés selon la liste ci-dessous.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                }
            }
            item {
                Row(Modifier.fillMaxWidth().clickable { routines = !routines }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(routines, null, Modifier.padding(end = 12.dp))
                    Text("Recréer mes routines à partir des séances que je refais souvent")
                }
            }
            val (sure, unsure) = draft.matches.partition { it.sure }
            if (unsure.isNotEmpty()) {
                item { Section("À vérifier (${unsure.size})", "Touche un exercice pour changer sa correspondance.") }
                items(unsure, key = { it.title }) { m -> MatchRow(m, { picking = m.title }) { vm.matchHevy(m.title, null) } }
            }
            if (sure.isNotEmpty()) {
                item { Section("Reconnus (${sure.size})", null) }
                items(sure, key = { it.title }) { m -> MatchRow(m, { picking = m.title }) { vm.matchHevy(m.title, null) } }
            }
        }
    }
    result?.let { r ->
        AlertDialog(
            onDismissRequest = ::close,
            title = { Text(if (r.imported + r.corrected > 0) "C'est importé !" else "Rien de nouveau") },
            text = { Text(
                    "${r.imported} séance(s) ajoutée(s)." + (if (r.corrected > 0) "\n${r.corrected} séance(s) déjà présente(s) remise(s) sur les bons exercices." else "") +
                        if (r.skipped > r.corrected) "\n${r.skipped - r.corrected} déjà présente(s), inchangée(s)." else "",
                ) },
            confirmButton = { TextButton(::close) { Text("OK") } },
        )
    }
}

@Composable
private fun Section(title: String, text: String?) = Column(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    text?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun MatchRow(m: HevyMatch, onPick: () -> Unit, onCreate: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = onPick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        ExerciseThumb(m.target)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(m.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if (m.target.id == 0L) "Nouvel exercice" else m.target.name, style = MaterialTheme.typography.titleSmall)
            Text("${m.target.muscle} · ${m.target.equipment} · ${m.sets} séries", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        MenuButton("Options de ${m.title}", listOf("Choisir un exercice" to onPick, "Créer tel quel" to onCreate))
    }
