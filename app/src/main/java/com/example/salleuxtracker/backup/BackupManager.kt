package com.example.salleuxtracker.backup

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.salleuxtracker.SalleuxApp
import com.example.salleuxtracker.data.GymRepository
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class BackupState(
    val sheetId: String? = null,
    val lastSync: Long = 0,
    val error: String? = null,
    val busy: Boolean = false,
    /** Sauvegarde trouvée sur le compte, en attente du choix de l'utilisateur. */
    val found: String? = null,
) {
    val connected get() = sheetId != null
}

private const val DAY_MS = 24 * 3600 * 1000L

/** Attente avant la prochaine copie : un jour après la dernière, ou presque tout de suite si elle est plus ancienne. */
internal fun backupDelay(lastSync: Long, now: Long): Long = (lastSync + DAY_MS - now).coerceIn(5_000, DAY_MS)

class NeedsConsentException(val intent: PendingIntent) : Exception("Reconnecte ton compte Google.")

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
    addOnCanceledListener { c.cancel() }
}

/**
 * Copie de la base vers Google Sheets, à sens unique : le téléphone fait foi. Le fichier n'est relu
 * que sur demande, pour restaurer.
 */
class BackupManager(private val context: Context, private val repo: GymRepository) {
    private val prefs = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
    private val auth by lazy { Identity.getAuthorizationClient(context) }
    private val lock = Mutex()
    private val codec = SheetsCodec()

    private val _state = MutableStateFlow(
        BackupState(prefs.getString("sheetId", null), prefs.getLong("lastSync", 0), prefs.getString("error", null)),
    )
    val state = _state.asStateFlow()

    private fun save(change: (BackupState) -> BackupState) {
        _state.update(change)
        val s = _state.value
        prefs.edit { putString("sheetId", s.sheetId).putLong("lastSync", s.lastSync).putString("error", s.error) }
    }

    private suspend fun token(): String {
        val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file"))).build()
        return auth.authorize(request).await().tokenOrConsent()
    }

    private fun AuthorizationResult.tokenOrConsent(): String {
        if (hasResolution()) throw NeedsConsentException(pendingIntent!!)
        return accessToken ?: throw IOException("Google n'a pas fourni d'accès.")
    }

    private suspend fun <T> withApi(block: suspend (SheetsApi) -> T): T {
        val token = token()
        return try {
            block(SheetsApi(GoogleTransport(token)))
        } catch (e: HttpException) {
            if (e.code != 401) throw e
            auth.clearToken(ClearTokenRequest.builder().setToken(token).build()).await()
            block(SheetsApi(GoogleTransport(token())))
        }
    }

    /** Renvoie l'écran de consentement à ouvrir, ou null si c'est terminé. */
    suspend fun connect(): PendingIntent? {
        var consent: PendingIntent? = null
        guarded {
            try {
                // Un appareil neuf ne doit jamais écraser une sauvegarde existante sans qu'on lui demande.
                val found = withApi { it.findBackup() }
                if (found != null) _state.update { it.copy(found = found) } else {
                    val id = withApi { it.create() }
                    save { it.copy(sheetId = id) }
                    sync()
                }
            } catch (e: NeedsConsentException) {
                consent = e.intent
            }
        }
        return consent
    }

    /** Retour de l'écran de consentement. */
    suspend fun onConsent(data: Intent?): PendingIntent? {
        var granted = false
        guarded {
            auth.getAuthorizationResultFromIntent(data)
            granted = true
        }
        return if (granted) connect() else null
    }

    fun dismissFound() = _state.update { it.copy(found = null) }

    suspend fun replaceFound() = guarded {
        val id = _state.value.found ?: return@guarded
        save { it.copy(sheetId = id, found = null) }
        sync()
    }

    suspend fun restore(sheetId: String) = guarded {
        lock.withLock {
            val snapshot = codec.decode(withApi { it.read(sheetId) })
            if (snapshot.exercises.isEmpty()) throw BackupFormatException("Cette sauvegarde est vide.")
            repo.restore(snapshot)
            save { it.copy(sheetId = sheetId, found = null, error = null) }
        }
    }

    suspend fun syncNow() = guarded { sync() }

    /** Lève une exception en cas d'échec. */
    suspend fun sync() = lock.withLock {
        val id = _state.value.sheetId ?: return@withLock
        val data = codec.encode(repo.snapshot(repo.exercises.first()))
        withApi { it.write(id, data) }
        save { it.copy(lastSync = System.currentTimeMillis(), error = null) }
    }

    fun fail(e: Throwable) = save { it.copy(error = message(e)) }

    fun disconnect() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        save { BackupState() }
    }

    /** Programme une sauvegarde, au plus une par jour ; attend le réseau si besoin et regroupe les changements d'ici là. */
    fun requestSync() {
        if (!_state.value.connected) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<BackupWorker>()
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .setInitialDelay(backupDelay(_state.value.lastSync, System.currentTimeMillis()), TimeUnit.MILLISECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build(),
        )
    }

    private suspend fun guarded(block: suspend () -> Unit) {
        _state.update { it.copy(busy = true, error = null) }
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(e)
        } finally {
            _state.update { it.copy(busy = false) }
        }
    }

    private fun message(e: Throwable) = when {
        e is NeedsConsentException || e is BackupFormatException || e is IllegalStateException -> e.message
        e is HttpException && e.code == 404 -> "Le fichier de sauvegarde est introuvable. Déconnecte puis reconnecte Google."
        e is HttpException && e.code == 403 -> "Google refuse l'accès. Vérifie que les API Drive et Sheets sont activées. (403)"
        e is HttpException -> "Google a renvoyé une erreur (${e.code})."
        e is ApiException && e.statusCode == CommonStatusCodes.CANCELED -> "Connexion annulée."
        e is ApiException && (e.statusCode == CommonStatusCodes.DEVELOPER_ERROR || "28444" in e.message.orEmpty()) ->
            "Google ne reconnaît pas l'app. Dans Google Cloud, vérifie le client OAuth de type Android (nom du package et SHA-1), puis attends quelques minutes."
        e is ApiException -> "Connexion Google impossible. Détail : ${e.message}"
        e is IOException -> "Pas de connexion internet."
        else -> e.message ?: "Erreur inattendue."
    }

    companion object {
        private const val WORK = "backup"
        fun url(sheetId: String) = "https://docs.google.com/spreadsheets/d/$sheetId"
    }
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val backup = (applicationContext as SalleuxApp).backup
        return try {
            backup.sync()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            backup.fail(e)
            val temporary = e is IOException && (e !is HttpException || e.code == 429 || e.code >= 500)
            if (temporary) Result.retry() else Result.failure()
        }
    }
}
