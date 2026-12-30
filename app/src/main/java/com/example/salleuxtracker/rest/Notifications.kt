package com.example.salleuxtracker.rest

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.salleuxtracker.MainActivity
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.ActiveWorkout

object Notifications {
    const val WORKOUT_ID = 1
    private const val REST_DONE_ID = 2
    private const val WORKOUT_CHANNEL = "workout"
    // Le son d'un canal est figé à sa création : en changer demande un nouveau canal.
    private const val REST_CHANNEL = "rest_default"
    private const val REST_SILENT_CHANNEL = "rest_silent"

    fun allowed(context: Context) = manager(context).areNotificationsEnabled() && (
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    fun createChannels(context: Context) {
        manager(context).deleteNotificationChannel("rest_done")
        manager(context).createNotificationChannels(channels())
    }

    private fun channels() = listOf(
        // Importance normale mais muette : une importance basse serait masquée de l'écran verrouillé.
        NotificationChannel(WORKOUT_CHANNEL, "Séance en cours", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Chrono de la séance et du repos, visible sur l'écran verrouillé"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        },
        restChannel(REST_CHANNEL, "Fin du repos", "Son du téléphone et vibration quand le temps de repos est écoulé").apply {
            setSound(
                Settings.System.DEFAULT_NOTIFICATION_URI,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
        },
        restChannel(REST_SILENT_CHANNEL, "Fin du repos, son joué par l'app", "Quand tu as choisi ton propre son, ou que tu portes des écouteurs").apply { setSound(null, null) },
    )

    private fun restChannel(id: String, name: String, about: String) = NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
        description = about
        enableVibration(true)
        vibrationPattern = longArrayOf(0, 350, 150, 350)
        setShowBadge(true)
        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
    }

    private fun openWorkout(context: Context) = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).putExtra(MainActivity.OPEN_WORKOUT, true)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Volontairement minimale : pendant le repos, un titre, le décompte (animé par le système) et une barre qui se vide. */
    fun workout(context: Context, active: ActiveWorkout?, rest: Rest?): Notification {
        val builder = NotificationCompat.Builder(context, WORKOUT_CHANNEL)
            .setSmallIcon(R.drawable.ic_logo_mark)
            .setColor(context.getColor(R.color.notification))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openWorkout(context))
            // Android 16 : pastille avec le chrono dans la barre d'état et en tête de l'écran verrouillé.
            .setRequestPromotedOngoing(true)
            .setShowWhen(true)
            .setUsesChronometer(true)
        if (rest != null) {
            builder.setContentTitle("Repos")
                .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
                .setWhen(System.currentTimeMillis() + rest.leftMs)
                .setChronometerCountDown(true)
                .setProgress(1000, (rest.fraction * 1000).toInt(), false)
        } else {
            builder.setContentTitle(active?.full?.workout?.name ?: "Séance en cours")
                .setCategory(NotificationCompat.CATEGORY_WORKOUT)
                .setWhen(active?.full?.workout?.startedAt ?: System.currentTimeMillis())
        }
        return builder.build()
    }

    /** [silent] : l'app joue déjà le son elle-même. */
    fun showRestDone(context: Context, silent: Boolean) {
        if (!allowed(context)) return
        manager(context).notify(
            REST_DONE_ID,
            NotificationCompat.Builder(context, if (silent) REST_SILENT_CHANNEL else REST_CHANNEL)
                .setSmallIcon(R.drawable.ic_logo_mark)
                .setColor(context.getColor(R.color.notification))
                .setContentTitle("Repos terminé, à toi !")
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(openWorkout(context))
                .setAutoCancel(true)
                .setTimeoutAfter(120_000)
                .build(),
        )
    }

    fun cancelRestDone(context: Context) = manager(context).cancel(REST_DONE_ID)
}
