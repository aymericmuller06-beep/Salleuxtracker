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
import com.example.salleuxtracker.data.Profile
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
    val connected: Boolean = false,
    val folderId: String? = null,
    /** Fichier de la copie de la semaine. */
    val weekId: String? = null,
    val lastSync: Long = 0,
    val lastArchive: Long = 0,
    val error: String? = null,
    val busy: Boolean = false,
    /** Sauvegardes à proposer à l'utilisateur, de la plus récente à la plus ancienne. */
    val found: List<BackupFile>? = null,
)

class NeedsConsentException(val intent: PendingIntent) : Exception("Reconnecte ton compte Google.")

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
    addOnCanceledListener { c.cancel() }
}

/**
 * Copies de la base dans un dossier Google Drive, à sens unique : le téléphone fait foi. Elles ne sont relues
 * que sur demande, pour restaurer.
 */
class BackupManager(private val context: Context, private val repo: GymRepository, private val profile: Profile) {
    private val prefs = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
    private val auth by lazy { Identity.getAuthorizationClient(context) }
    private val lock = Mutex()
    private val codec = SheetsCodec()

    private val _state = MutableStateFlow(
        prefs.getString("sheetId", null).let { week ->
            BackupState(
                prefs.getBoolean("connected", week != null), prefs.getString("folderId", null), week,
                prefs.getLong("lastSync", 0), prefs.getLong("lastArchive", 0), prefs.getString("error", null),
            )
        },
    )
    val state = _state.asStateFlow()

    private fun save(change: (BackupState) -> BackupState) {
        _state.update(change)
        val s = _state.value
        prefs.edit {
            putBoolean("connected", s.connected).putString("folderId", s.folderId).putString("sheetId", s.weekId)
                .putLong("lastSync", s.lastSync).putLong("lastArchive", s.lastArchive).putString("error", s.error)
        }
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
                val found = if (_state.value.connected) emptyList() else copies()
                if (found.isNotEmpty()) _state.update { it.copy(found = found) } else {
                    save { it.copy(connected = true) }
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

    private suspend fun copies() = withApi { it.backups() }.filter { it.savedAt > 0 }.sortedByDescending { it.savedAt }

    /** Liste les sauvegardes disponibles, pour en restaurer une. */
    suspend fun browse() = guarded {
        val found = copies()
        check(found.isNotEmpty()) { "Aucune sauvegarde sur ton Drive." }
        _state.update { it.copy(found = found) }
    }

    /** Garde les données du téléphone : la copie de la semaine est remplacée, les archives restent. */
    suspend fun replaceFound() = guarded {
        save { it.copy(connected = true, found = null) }
        sync(force = true)
    }

    suspend fun restore(file: BackupFile) = guarded {
        lock.withLock {
            val snapshot = codec.decode(withApi { it.read(file.id) })
            if (snapshot.exercises.isEmpty()) throw BackupFormatException("Cette sauvegarde est vide.")
            repo.restore(snapshot)
            profile.restoreName(file.name)
            save { it.copy(connected = true, found = null, error = null) }
        }
    }

    suspend fun syncNow() = guarded { sync(force = true) }

    /** Rafraîchit les copies trop anciennes, ou au moins celle de la semaine si [force]. Lève une exception en cas d'échec. */
    suspend fun sync(force: Boolean = false) = lock.withLock {
        if (!_state.value.connected) return@withLock
        val snapshot = repo.snapshot(repo.exercises.first())
        // Un téléphone vide n'a rien à sauver, et ne doit pas chasser de vraies sauvegardes.
        if (snapshot.workouts.isEmpty() && snapshot.routines.isEmpty()) {
            check(!force) { "Rien à sauvegarder pour l'instant." }
            return@withLock
        }
        val data = codec.encode(snapshot)
        val copies = withApi { it.refresh(data, System.currentTimeMillis(), _state.value.weekId, force, profile.name.value.orEmpty()) }
        save { it.copy(folderId = copies.folderId, weekId = copies.weekId, lastSync = copies.weekAt, lastArchive = copies.archiveAt, error = null) }
    }

    fun fail(e: Throwable) = save { it.copy(error = message(e)) }

    fun disconnect() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        save { BackupState() }
    }

    /** À appeler quand l'app est utilisée : ne programme une copie que si l'une d'elles est trop ancienne ; attend le réseau si besoin. */
    fun requestSync() {
        val s = _state.value
        val now = System.currentTimeMillis()
        if (!s.connected || !(due(s.lastSync, WEEK_MS, now) || due(s.lastArchive, ARCHIVE_MS, now))) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<BackupWorker>()
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .setInitialDelay(5, TimeUnit.SECONDS)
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
        e is HttpException && e.code == 404 -> "Cette sauvegarde est introuvable sur ton Drive. Réessaie."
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
        fun url(folderId: String) = "https://drive.google.com/drive/folders/$folderId"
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
