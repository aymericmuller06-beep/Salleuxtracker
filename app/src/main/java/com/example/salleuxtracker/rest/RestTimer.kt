package com.example.salleuxtracker.rest

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.edit
import com.example.salleuxtracker.SalleuxApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** [endsAt] est exprimé en temps [SystemClock.elapsedRealtime]. */
data class Rest(val endsAt: Long, val totalMs: Long) {
    val leftMs get() = endsAt - SystemClock.elapsedRealtime()

    /** Part du repos restante, de 1 à 0. */
    val fraction get() = (leftMs.toFloat() / totalMs).coerceIn(0f, 1f)
}

/**
 * Chrono de repos. Deux mécanismes garantissent la sonnerie écran éteint : un wakelock le temps du repos,
 * et une alarme exacte si le système a tout de même tué le processus. Le premier arrivé gagne.
 */
class RestTimer(private val app: SalleuxApp, private val scope: CoroutineScope) {
    private val prefs = app.getSharedPreferences("rest", Context.MODE_PRIVATE)
    private val alarms = app.getSystemService(AlarmManager::class.java)
    private val wakeLock = app.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "salleux:rest").apply { setReferenceCounted(false) }
    private var job: Job? = null

    private val _state = MutableStateFlow<Rest?>(null)
    val state = _state.asStateFlow()

    init {
        // Reprise après un arrêt du processus ; une valeur incohérente vient d'avant un redémarrage du téléphone.
        val saved = Rest(prefs.getLong("endsAt", 0), prefs.getLong("total", 0))
        if (saved.leftMs in -60_000..saved.totalMs) schedule(saved)
    }

    fun start(seconds: Int) {
        Notifications.cancelRestDone(app)
        app.sound.stop()
        schedule(Rest(SystemClock.elapsedRealtime() + seconds * 1000L, seconds * 1000L))
    }

    /** Allonge ou raccourcit le repos en cours ; le raccourcir au-delà de ce qui reste le termine, sans sonner. */
    @Synchronized
    fun adjust(seconds: Int) {
        val rest = _state.value ?: return
        val delta = seconds * 1000L
        if (rest.leftMs + delta <= 0) stop() else schedule(Rest(rest.endsAt + delta, rest.totalMs + delta))
    }

    @Synchronized
    fun stop() {
        job?.cancel()
        alarms.cancel(alarmIntent())
        prefs.edit { clear() }
        _state.value = null
        if (wakeLock.isHeld) wakeLock.release()
    }

    @Synchronized
    private fun schedule(rest: Rest) {
        job?.cancel()
        prefs.edit { putLong("endsAt", rest.endsAt).putLong("total", rest.totalMs) }
        val left = rest.leftMs.coerceAtLeast(0)
        wakeLock.acquire(left + 10_000)
        val type = AlarmManager.ELAPSED_REALTIME_WAKEUP
        if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(type, rest.endsAt, alarmIntent())
        else alarms.setAndAllowWhileIdle(type, rest.endsAt, alarmIntent())
        _state.value = rest
        job = scope.launch {
            delay(left)
            finish()
        }
    }

    /** Sonne si le repos est réellement terminé ; sans effet s'il l'a déjà été ou s'il a été prolongé. */
    fun finish() {
        val played = synchronized(this) {
            val rest = _state.value ?: return
            if (rest.leftMs > 500) return
            // Avant de rendre la main au service, qui s'arrête sans séance, ni repos, ni son en cours.
            val played = app.sound.play()
            _state.value = null
            prefs.edit { clear() }
            alarms.cancel(alarmIntent())
            played
        }
        Notifications.showRestDone(app, silent = played)
    }

    private fun alarmIntent() = PendingIntent.getBroadcast(
        app, 0, Intent(app, RestReceiver::class.java).setAction(ACTION_DONE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val ACTION_DONE = "rest.DONE"
    }
}

/** Reçoit l'alarme de fin. */
class RestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == RestTimer.ACTION_DONE) (context.applicationContext as SalleuxApp).rest.finish()
    }
}
