package com.example.salleuxtracker.rest

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.example.salleuxtracker.SalleuxApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Maintient l'app en vie pendant la séance et affiche la notification permanente. S'arrête avec la séance. */
class WorkoutService : LifecycleService() {
    override fun onCreate() {
        super.onCreate()
        val app = application as SalleuxApp
        ServiceCompat.startForeground(
            this, Notifications.WORKOUT_ID, Notifications.workout(this, null, app.rest.state.value),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        lifecycleScope.launch {
            combine(app.repository.active, app.rest.state) { active, rest -> active to rest }.collectLatest { (active, rest) ->
                if (active == null) {
                    ServiceCompat.stopForeground(this@WorkoutService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    val manager = getSystemService(NotificationManager::class.java)
                    manager.notify(Notifications.WORKOUT_ID, Notifications.workout(this@WorkoutService, active, rest))
                    // Seule la barre a besoin d'être redessinée ; collectLatest arrête la boucle dès que l'état change.
                    while (rest != null && rest.leftMs > 1000) {
                        delay(1000)
                        manager.notify(Notifications.WORKOUT_ID, Notifications.workout(this@WorkoutService, active, rest))
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_STICKY
    }

    companion object {
        /** À appeler quand l'app est au premier plan. */
        fun start(context: Context) = ContextCompat.startForegroundService(context, Intent(context, WorkoutService::class.java))
    }
}
