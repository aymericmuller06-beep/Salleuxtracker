package com.example.salleuxtracker.rest

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.core.content.edit
import androidx.core.net.toUri
import com.example.salleuxtracker.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** [name] : nom du fichier choisi, null pour le son de notification du téléphone. */
data class SoundSettings(val name: String?, val headphones: Boolean)

/** Qui joue la fin du repos, et comment. */
enum class SoundRoute {
    /** Android, avec la notification et le son du téléphone. */
    SYSTEM,

    /** L'app, au volume des notifications : muet si le téléphone est en silencieux. */
    NOTIFICATION,

    /** L'app, dans les écouteurs et par-dessus la musique, même en silencieux. */
    HEADPHONES,
}

/** [allowed] : Android laisse l'app jouer un son maintenant. Sinon, seule la notification peut sonner. */
fun soundRoute(allowed: Boolean, plugged: Boolean, settings: SoundSettings) = when {
    !allowed -> SoundRoute.SYSTEM
    plugged && settings.headphones -> SoundRoute.HEADPHONES
    settings.name != null -> SoundRoute.NOTIFICATION
    else -> SoundRoute.SYSTEM
}

/** Le son de fin de repos : son choix, et sa lecture quand la notification ne suffit pas. */
class RestSound(private val context: Context, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("sound", Context.MODE_PRIVATE)
    private val audio = context.getSystemService(AudioManager::class.java)
    // Hors sauvegarde Android : un gros fichier prendrait la place des séances.
    private val file = File(context.noBackupFilesDir, "rest_sound")

    private val _settings = MutableStateFlow(SoundSettings(prefs.getString("name", null)?.takeIf { file.exists() }, prefs.getBoolean("headphones", true)))
    val settings = _settings.asStateFlow()

    private val _playing = MutableStateFlow(false)
    /** Le service reste en vie tant que le son joue : sans lui, Android le couperait. */
    val playing = _playing.asStateFlow()

    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var limit: Job? = null

    fun setHeadphones(on: Boolean) {
        prefs.edit { putBoolean("headphones", on) }
        _settings.update { it.copy(headphones = on) }
    }

    /** Copie le fichier dans l'app, pour qu'il marche encore s'il est déplacé ou supprimé. Faux s'il est illisible ou trop lourd. */
    suspend fun choose(uri: Uri): Boolean {
        val name = withContext(Dispatchers.IO) {
            val copy = File(context.noBackupFilesDir, "rest_sound.tmp")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    copy.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_BYTES) throw IOException("trop lourd")
                            output.write(buffer, 0, read)
                        }
                    }
                } ?: return@withContext null
                if (!hasAudio(copy)) return@withContext null
                val label = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
                if (copy.renameTo(file)) label ?: "Ton fichier" else null
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            } finally {
                copy.delete()
            }
        } ?: return false
        stop()
        prefs.edit { putString("name", name) }
        _settings.update { it.copy(name = name) }
        return true
    }

    private fun hasAudio(file: File): Boolean {
        val data = MediaMetadataRetriever()
        return try {
            data.setDataSource(file.path)
            data.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null
        } catch (_: RuntimeException) {
            false
        } finally {
            data.release()
        }
    }

    fun useDefault() {
        stop()
        file.delete()
        prefs.edit { remove("name") }
        _settings.update { it.copy(name = null) }
    }

    /** Joue la fin du repos si c'est à l'app de le faire ; faux si la notification doit sonner elle-même. */
    fun play(): Boolean {
        // En arrière-plan, Android 17 ne laisse jouer que les apps dont le service a été lancé écran ouvert.
        val allowed = (WorkoutService.running || Build.VERSION.SDK_INT < 37) && audio.mode == AudioManager.MODE_NORMAL
        val device = headphones()
        val route = soundRoute(allowed, device != null, settings.value)
        if (route == SoundRoute.SYSTEM) return false
        start(device.takeIf { route == SoundRoute.HEADPHONES }, sources())
        return true
    }

    /** Fait entendre le réglage actuel, app ouverte. */
    fun preview() = start(headphones().takeIf { settings.value.headphones }, sources())

    fun stop() {
        limit?.cancel()
        player?.release()
        player = null
        focus?.let(audio::abandonAudioFocusRequest)
        focus = null
        _playing.value = false
    }

    /** Du préféré au dernier recours : le téléphone peut n'avoir aucun son de notification. */
    private fun sources() = listOfNotNull(
        file.takeIf { settings.value.name != null }?.toUri(),
        Settings.System.DEFAULT_NOTIFICATION_URI,
        "android.resource://${context.packageName}/${R.raw.rest_done}".toUri(),
    )

    private fun start(device: AudioDeviceInfo?, sources: List<Uri>) {
        stop()
        val source = sources.firstOrNull() ?: return
        val attributes = AudioAttributes.Builder()
            .setUsage(if (device != null) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        _playing.value = true
        val next = MediaPlayer()
        player = next
        try {
            next.setAudioAttributes(attributes)
            next.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
            next.setDataSource(context, source)
            if (device != null) next.setPreferredDevice(device)
            next.setOnPreparedListener {
                if (player !== next) return@setOnPreparedListener
                // La musique baisse le temps du son, puis remonte.
                focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()
                    .also(audio::requestAudioFocus)
                next.start()
                limit = scope.launch {
                    delay(MAX_MS)
                    stop()
                }
            }
            next.setOnCompletionListener { if (player === next) stop() }
            next.setOnErrorListener { _, _, _ ->
                if (player === next) start(device, sources.drop(1))
                true
            }
            next.prepareAsync()
        } catch (_: IOException) {
            start(device, sources.drop(1))
        } catch (_: RuntimeException) {
            start(device, sources.drop(1))
        }
    }

    /** Les écouteurs où sort la musique, s'il y en a. */
    private fun headphones(): AudioDeviceInfo? {
        val plugged = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.type in HEADPHONES }
        if (Build.VERSION.SDK_INT < 33) return plugged.firstOrNull()
        val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
        val used = audio.getAudioDevicesForAttributes(media).map { it.type }
        return plugged.find { it.type in used }
    }

    private companion object {
        /** Au-delà, on coupe : on peut choisir une chanson entière. */
        const val MAX_MS = 8_000L
        const val MAX_BYTES = 30L * 1024 * 1024
        // Une enceinte Bluetooth a le même type que des écouteurs : Android ne les distingue pas.
        val HEADPHONES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID,
        )
    }
}
