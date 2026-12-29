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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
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
            item { BackupCard(vm.backup, history.isNotEmpty()) }
            item { GymsCard(vm) }
            item { TimerSettingsCard(vm) }
            item {
                val context = LocalContext.current
                Text(
                    "Illustrations : Workout Guide par Bryl Lim, d'après Everkinetic (CC BY-SA 4.0), recadrées et recolorées",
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
        SettingRow("Notifications", if (notifications) "Autorisées" else "À autoriser", notifications) {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
        SettingRow("Batterie", if (battery) "Sans restriction" else "À autoriser", battery) {
            context.startActivity(
                if (battery) Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                else Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app),
            )
        }
        SettingRow("Réglages de l'app (Xiaomi : démarrage auto)", "Ouvrir", true) {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
        }
        SoftButton(
            if (rest == null) "Tester la sonnerie (10 s)" else "Verrouille le téléphone, ça va sonner…",
            Modifier.fillMaxWidth().padding(top = 12.dp),
        ) { if (rest == null) vm.rest.start(10) }
    }
}

@Composable
private fun SettingRow(label: String, value: String, ok: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    Text(value, style = MaterialTheme.typography.labelLarge, color = if (ok) Accent else MaterialTheme.colorScheme.error)
}
