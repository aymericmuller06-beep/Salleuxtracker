package com.example.salleuxtracker

import android.app.Application
import com.example.salleuxtracker.backup.BackupManager
import com.example.salleuxtracker.data.AppDatabase
import com.example.salleuxtracker.data.GymRepository
import com.example.salleuxtracker.data.Profile
import com.example.salleuxtracker.rest.Notifications
import com.example.salleuxtracker.rest.RestSound
import com.example.salleuxtracker.rest.RestTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class SalleuxApp : Application() {
    /** Vit aussi longtemps que le processus : indépendant des écrans. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val repository by lazy { GymRepository(AppDatabase.create(this)) }
    val profile by lazy { Profile(this) }
    val sound by lazy { RestSound(this, scope) }
    val rest by lazy { RestTimer(this, scope) }
    val backup by lazy { BackupManager(this, repository, profile) }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
    }
}
