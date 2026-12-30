package com.example.salleuxtracker.ui

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.salleuxtracker.R
import com.example.salleuxtracker.backup.BackupFile
import com.example.salleuxtracker.backup.BackupManager
import com.example.salleuxtracker.backup.CopyKind
import com.example.salleuxtracker.rest.Notifications
import com.example.salleuxtracker.rest.WorkoutService
import com.example.salleuxtracker.ui.theme.Accent
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(vm: GymViewModel) {
    val history by vm.history.collectAsStateWithLifecycle()
    BackupPicker(vm.backup, history.isNotEmpty())
    Screen("Profil") { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { NameCard(vm) }
            item { BackupCard(vm.backup) }
            item { SoundCard(vm) }
            item { TimerSettingsCard() }
            item {
                val context = LocalContext.current
                Text(
                    "Illustrations : Workout Guide par Bryl Lim, d'après Everkinetic, et Open Exercise Art par Alex Mollard (CC BY-SA 4.0), Exercise Atlas par Jakob Daugaard et contributeurs (CC BY-NC 4.0), recadrées, recolorées et parfois adaptées",
                    Modifier.fillMaxWidth().clickable {
                        context.startActivity(Intent(Intent.ACTION_VIEW, "https://github.com/bryllim/workout-guide".toUri()))
                    }.padding(12.dp),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
            item { DataCard(vm, history.size) }
        }
    }
}

@Composable
private fun NameCard(vm: GymViewModel) {
    val name by vm.name.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    AppCard(onClick = { editing = true }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_person)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(name?.ifEmpty { null } ?: "Ton prénom", style = MaterialTheme.typography.titleMedium)
                Text("Affiché sur l'accueil", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("Modifier", style = MaterialTheme.typography.labelLarge, color = Accent)
        }
    }
    if (editing) NameDialog("Comment tu t'appelles ?", "Enregistrer", name.orEmpty(), { editing = false }, "Prénom", onConfirm = vm::setName)
}

@Composable
private fun BackupCard(backup: BackupManager) {
    val state by backup.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    // Le lanceur peut avoir à rouvrir un second écran de consentement.
    var reopen: (PendingIntent) -> Unit = {}
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        scope.launch { backup.onConsent(result.data)?.let { reopen(it) } }
    }
    reopen = { launcher.launch(IntentSenderRequest.Builder(it.intentSender).build()) }

    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GoogleBadge()
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Sauvegarde Google Drive", style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        state.busy -> "En cours…"
                        !state.connected -> "Un dossier sur ton Drive : une copie rafraîchie chaque semaine, et deux archives espacées de deux semaines."
                        state.lastSync == 0L -> "Connecté"
                        else -> "Copie de la semaine : ${formatDate(state.lastSync, "d MMM, HH:mm")}\nDernière archive : ${formatDate(state.lastArchive, "d MMM")}"
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.connected) {
                MenuButton(
                    "Options de sauvegarde",
                    listOf(
                        "Se reconnecter à Google" to { scope.launch { backup.connect()?.let { reopen(it) } }; Unit },
                        "Déconnecter" to { backup.disconnect() },
                    ),
                )
            }
        }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
        state.error?.let { Text(it, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!state.connected) {
                GoogleButton(Modifier.weight(1f), enabled = !state.busy) {
                    scope.launch { backup.connect()?.let { reopen(it) } }
                }
            } else {
                state.folderId?.let { id -> SoftButton("Ouvrir") { context.startActivity(Intent(Intent.ACTION_VIEW, BackupManager.url(id).toUri())) } }
                PrimaryButton("Sauvegarder", Modifier.weight(1f), enabled = !state.busy) { scope.launch { backup.syncNow() } }
            }
        }
    }

}

/** Choix d'une sauvegarde : à la première connexion, ou pour revenir à d'anciennes semaines. */
@Composable
private fun BackupPicker(backup: BackupManager, hasLocalData: Boolean) {
    val state by backup.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<BackupFile?>(null) }
    state.found?.let { files ->
        AlertDialog(
            onDismissRequest = backup::dismissFound,
            title = { Text(if (state.connected) "Restaurer une sauvegarde" else "Sauvegardes trouvées") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Choisis celle qui remplacera les données de ce téléphone." +
                            if (state.connected) "" else " Ou garde les données du téléphone : la copie de la semaine sera remplacée, les archives restent.",
                        Modifier.padding(bottom = 8.dp),
                    )
                    files.forEach { file ->
                        Column(
                            Modifier.fillMaxWidth().clickable(!state.busy, role = Role.Button) { if (hasLocalData) confirm = file else scope.launch { backup.restore(file) } }
                                .padding(vertical = 12.dp),
                        ) {
                            Text(formatDate(file.savedAt, "d MMMM yyyy, HH:mm"), style = MaterialTheme.typography.titleSmall, color = Accent)
                            Text(if (file.kind == CopyKind.WEEK) "Copie de la semaine" else "Archive", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                    state.error?.let { Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { if (!state.connected) TextButton({ scope.launch { backup.replaceFound() } }, enabled = !state.busy) { Text("Garder le téléphone") } },
            dismissButton = { TextButton(backup::dismissFound) { Text("Annuler") } },
        )
    }
    confirm?.let { file ->
        ConfirmDialog(
            "Remplacer les données du téléphone ?",
            "Tu reviens au ${formatDate(file.savedAt, "d MMMM yyyy").lowercase()}. Les séances et routines qui ne sont pas dans cette sauvegarde seront perdues.",
            "Restaurer", { confirm = null },
        ) { scope.launch { backup.restore(file) } }
    }
}

/** Revenir en arrière ou repartir de zéro : tout en bas, à l'écart des réglages courants. */
@Composable
private fun DataCard(vm: GymViewModel, workouts: Int) {
    val active by vm.active.collectAsStateWithLifecycle()
    val state by vm.backup.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    val free = active == null
    val red = MaterialTheme.colorScheme.error
    AppCard {
        Text("Mes données", style = MaterialTheme.typography.titleMedium)
        ActionRow(R.drawable.ic_history, "Restaurer d'anciennes semaines", Modifier.padding(top = 8.dp), enabled = free && state.connected && !state.busy) {
            scope.launch { vm.backup.browse() }
        }
        val hint = when {
            !free -> "Termine la séance en cours pour restaurer ou supprimer tes données."
            !state.connected -> "Connecte Google plus haut pour pouvoir restaurer."
            state.busy -> "En cours…"
            else -> null
        }
        hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = red) }
        if (workouts > 0) ActionRow(R.drawable.ic_delete, "Supprimer toutes mes séances", enabled = free, color = red) { confirm = "history" }
        ActionRow(R.drawable.ic_delete, "Tout effacer", enabled = free, color = red) { confirm = "all" }
    }
    val copy = " Seule une sauvegarde Google permettra de revenir en arrière, tant qu'elle n'a pas été remplacée par une plus récente."
    when (confirm) {
        "history" -> DeleteDialog(
            "Supprimer tes $workouts séance(s) ?", "Tes routines et tes exercices sont conservés.$copy", "Supprimer", { confirm = null }, vm::clearHistory,
        )
        "all" -> DeleteDialog(
            "Tout effacer ?", "Séances, routines, réglages de machine et exercices que tu as créés seront supprimés.$copy", "Tout effacer", { confirm = null }, vm::clearAll,
        )
    }
}

/** Il faut réécrire OUI : un appui de trop ne doit rien effacer. */
@Composable
private fun DeleteDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    val sure = typed.trim().equals("oui", ignoreCase = true)
    val red = MaterialTheme.colorScheme.error
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = red) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text)
                OutlinedTextField(
                    typed, { typed = it }, label = { Text("Écris OUI pour confirmer") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
            }
        },
        confirmButton = { TextButton({ onDismiss(); onConfirm() }, enabled = sure) { Text(confirm, color = if (sure) red else red.copy(alpha = .4f)) } },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}

/** Le son de fin de repos : celui du téléphone ou un fichier, et la lecture dans les écouteurs. */
@Composable
private fun SoundCard(vm: GymViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by vm.sound.settings.collectAsStateWithLifecycle()
    val playing by vm.sound.playing.collectAsStateWithLifecycle()
    val rest by vm.rest.state.collectAsStateWithLifecycle()
    var failed by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { failed = !vm.sound.choose(uri) }
    }
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_music)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Son de fin de repos", style = MaterialTheme.typography.titleMedium)
                Text(
                    settings.name ?: "Son de notification du téléphone", maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (settings.name != null) MenuButton("Options du son", listOf("Remettre le son du téléphone" to vm.sound::useDefault))
        }
        if (failed) Text(
            "Ce fichier ne contient pas de son lisible, ou dépasse 30 Mo.", Modifier.padding(top = 10.dp),
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
        )
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton("Choisir un fichier", Modifier.weight(1f)) { failed = false; picker.launch(arrayOf("audio/*", "application/ogg")) }
            SoftButton(if (playing) "Arrêter" else "Écouter") { if (playing) vm.sound.stop() else vm.sound.preview() }
        }
        SwitchRow(R.drawable.ic_headphones, "Dans les écouteurs", "Par-dessus ta musique, même en silencieux", settings.headphones, vm.sound::setHeadphones)
        SoftButton(
            if (rest == null) "Tester en vrai (10 s)" else "Verrouille le téléphone, ça va sonner…",
            Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            if (rest == null) {
                vm.rest.start(10)
                WorkoutService.start(context)
            }
        }
    }
}

private fun batteryUnrestricted(context: Context) =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

@SuppressLint("BatteryLife")
@Composable
private fun TimerSettingsCard() {
    val context = LocalContext.current
    var notifications by remember { mutableStateOf(Notifications.allowed(context)) }
    var battery by remember { mutableStateOf(batteryUnrestricted(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notifications = Notifications.allowed(context)
        battery = batteryUnrestricted(context)
    }
    val app = "package:${context.packageName}".toUri()
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_timer)
            Column(Modifier.padding(start = 12.dp)) {
                Text("Chrono en arrière-plan", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Pour qu'il sonne à coup sûr, téléphone verrouillé.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        SwitchRow(R.drawable.ic_bell, "Notifications", "Affiche le chrono et sa sonnerie", notifications) {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
        SwitchRow(R.drawable.ic_battery, "Batterie sans restriction", "Android ne coupe pas le chrono", battery) {
            context.startActivity(
                if (battery) Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                else Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app),
            )
        }
        ActionRow(R.drawable.ic_tune, "Réglages de l'app (Xiaomi : démarrage auto)") {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
        }
    }
}

@Composable
private fun ActionRow(
    @DrawableRes icon: Int, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit,
) = Row(
    modifier.fillMaxWidth().alpha(if (enabled) 1f else .4f).clip(MaterialTheme.shapes.medium).clickable(enabled, role = Role.Button, onClick = onClick).padding(vertical = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
) {
    AppIcon(icon, null, Modifier.size(22.dp), if (color == MaterialTheme.colorScheme.onSurface) Accent else color)
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = color)
    AppIcon(R.drawable.ic_next, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Pour une autorisation d'Android, [onClick] ne peut qu'ouvrir l'écran du système : [on] suit au retour. */
@Composable
private fun SwitchRow(@DrawableRes icon: Int, label: String, detail: String, on: Boolean, onClick: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onClick).padding(vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
) {
    AppIcon(icon, null, Modifier.size(22.dp), Accent)
    Column(Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(on, null)
}
