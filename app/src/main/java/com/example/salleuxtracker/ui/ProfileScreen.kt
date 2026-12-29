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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.salleuxtracker.R
import com.example.salleuxtracker.backup.BackupManager
import com.example.salleuxtracker.rest.Notifications
import com.example.salleuxtracker.ui.theme.Accent
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(vm: GymViewModel) {
    val history by vm.history.collectAsStateWithLifecycle()
    Screen("Profil") { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { NameCard(vm) }
            item { BackupCard(vm.backup, history.isNotEmpty()) }
            item { DataCard(vm, history.size) }
            item { TimerSettingsCard(vm) }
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
private fun BackupCard(backup: BackupManager, hasLocalData: Boolean) {
    val state by backup.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var confirmRestore by rememberSaveable { mutableStateOf<String?>(null) }

    // Le lanceur peut avoir à rouvrir un second écran de consentement.
    var reopen: (PendingIntent) -> Unit = {}
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        scope.launch { backup.onConsent(result.data)?.let { reopen(it) } }
    }
    reopen = { launcher.launch(IntentSenderRequest.Builder(it.intentSender).build()) }

    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_cloud)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Sauvegarde Google Sheets", style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        state.busy -> "En cours…"
                        !state.connected -> "Copie tes séances et routines dans un tableur de ton Drive, une fois par jour au plus."
                        state.lastSync == 0L -> "Connecté"
                        else -> "Dernière copie : ${formatDate(state.lastSync, "d MMM, HH:mm")}"
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val sheetId = state.sheetId
            if (sheetId != null) {
                MenuButton(
                    "Options de sauvegarde",
                    listOf(
                        "Restaurer depuis le fichier" to { confirmRestore = sheetId },
                        "Se reconnecter à Google" to { scope.launch { backup.connect()?.let { reopen(it) } }; Unit },
                        "Déconnecter" to { backup.disconnect() },
                    ),
                )
            }
        }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
        state.error?.let { Text(it, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val sheetId = state.sheetId
            if (sheetId == null) {
                GoogleButton(Modifier.weight(1f), enabled = !state.busy) {
                    scope.launch { backup.connect()?.let { reopen(it) } }
                }
            } else {
                SoftButton("Ouvrir") { context.startActivity(Intent(Intent.ACTION_VIEW, BackupManager.url(sheetId).toUri())) }
                PrimaryButton("Sauvegarder", Modifier.weight(1f), enabled = !state.busy) { scope.launch { backup.syncNow() } }
            }
        }
    }

    state.found?.takeIf { it != state.sheetId }?.let { id ->
        AlertDialog(
            onDismissRequest = backup::dismissFound,
            title = { Text("Sauvegarde trouvée") },
            text = {
                Text(
                    "Ton Drive contient déjà une sauvegarde Salleux tracker.\n\n« Restaurer » remplace les données de ce téléphone par le fichier." +
                        "\n« Écraser » remplace le fichier par les données de ce téléphone.",
                )
            },
            confirmButton = { TextButton({ if (hasLocalData) confirmRestore = id else scope.launch { backup.restore(id) } }) { Text("Restaurer") } },
            dismissButton = {
                Row {
                    TextButton(backup::dismissFound) { Text("Annuler") }
                    TextButton({ scope.launch { backup.replaceFound() } }) { Text("Écraser") }
                }
            },
        )
    }
    confirmRestore?.let { id ->
        ConfirmDialog(
            "Remplacer les données du téléphone ?", "Les séances et routines qui ne sont pas dans le fichier Google Sheets seront perdues.",
            "Restaurer", { confirmRestore = null },
        ) { scope.launch { backup.restore(id) } }
    }
}

/** Importer depuis Hevy, ou repartir de zéro. */
@Composable
private fun DataCard(vm: GymViewModel, workouts: Int) {
    val active by vm.active.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::openHevy) }
    val free = active == null
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_history)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Mes données", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Dans Hevy : Profil, Paramètres, Exporter les entraînements. Puis choisis ce fichier ici.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Certains gestionnaires de fichiers ne reconnaissent pas le type CSV.
        ActionRow(R.drawable.ic_download, "Importer depuis Hevy", Modifier.padding(top = 8.dp)) { file.launch(arrayOf("*/*")) }
        if (workouts > 0) {
            ActionRow(R.drawable.ic_history, "Supprimer toutes mes séances", enabled = free) { confirm = "history" }
        }
        ActionRow(R.drawable.ic_delete, "Tout effacer", enabled = free, color = MaterialTheme.colorScheme.error) { confirm = "all" }
        if (!free) {
            Text("Termine la séance en cours pour supprimer tes données.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val copy = " C'est définitif, et la prochaine copie Google Sheets sera vidée aussi."
    when (confirm) {
        "history" -> ConfirmDialog(
            "Supprimer tes $workouts séance(s) ?", "Tes routines et tes exercices sont conservés.$copy", "Supprimer", { confirm = null },
        ) { vm.clearHistory() }
        "all" -> ConfirmDialog(
            "Tout effacer ?", "Séances, routines, réglages de machine et exercices que tu as créés seront supprimés.$copy", "Tout effacer", { confirm = null },
        ) { vm.clearAll() }
    }
}

private fun batteryUnrestricted(context: Context) =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

@SuppressLint("BatteryLife")
@Composable
private fun TimerSettingsCard(vm: GymViewModel) {
    val context = LocalContext.current
    var notifications by remember { mutableStateOf(Notifications.allowed(context)) }
    var battery by remember { mutableStateOf(batteryUnrestricted(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notifications = Notifications.allowed(context)
        battery = batteryUnrestricted(context)
    }
    val rest by vm.rest.state.collectAsStateWithLifecycle()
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
        SoftButton(
            if (rest == null) "Tester la sonnerie (10 s)" else "Verrouille le téléphone, ça va sonner…",
            Modifier.fillMaxWidth().padding(top = 12.dp),
        ) { if (rest == null) vm.rest.start(10) }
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

/** Reflète une autorisation d'Android : seul l'écran du système, ouvert au toucher, peut la changer. */
@Composable
private fun SwitchRow(@DrawableRes icon: Int, label: String, detail: String, on: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch) { onClick() }.padding(vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
) {
    AppIcon(icon, null, Modifier.size(22.dp), Accent)
    Column(Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(on, null)
}
