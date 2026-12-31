package com.example.salleuxtracker.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.WorkoutFull
import com.example.salleuxtracker.data.formatSet
import com.example.salleuxtracker.data.muscleLoad
import com.example.salleuxtracker.data.recentRecords
import com.example.salleuxtracker.ui.theme.Accent
import com.example.salleuxtracker.ui.theme.Background
import com.example.salleuxtracker.ui.theme.OnPrimary
import com.example.salleuxtracker.ui.theme.Primary
import com.example.salleuxtracker.ui.theme.PrimaryDark
import com.example.salleuxtracker.ui.theme.RecordColor
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Format story, en pixels : l'image est la même sur tous les téléphones. */
internal const val SHARE_WIDTH = 1080
internal const val SHARE_HEIGHT = 1920
private const val SHARED_RECORDS = 3

/** Aperçu de l'image de la séance, puis menu de partage d'Android. */
@Composable
fun ShareScreen(vm: GymViewModel, id: Long, onBack: () -> Unit) {
    val history by vm.history.collectAsStateWithLifecycle()
    val workout = history.find { it.workout.id == id }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    Screen(
        "Partager la séance", onBack = onBack,
        bottomBar = {
            Column(Modifier.navigationBarsPadding().padding(16.dp)) {
                if (failed) Text("L'image n'a pas pu être enregistrée. Libère un peu d'espace et réessaie.", Modifier.padding(bottom = 12.dp), color = MaterialTheme.colorScheme.error)
                PrimaryButton("Partager l'image", Modifier.fillMaxWidth(), R.drawable.ic_share, enabled = workout != null && !busy) {
                    busy = true
                    scope.launch {
                        failed = try {
                            context.shareImage(layer.toImageBitmap().asAndroidBitmap())
                            false
                        } catch (_: IOException) {
                            true
                        } finally {
                            busy = false
                        }
                    }
                }
            }
        },
    ) { padding ->
        if (workout == null) return@Screen
        Box(Modifier.fillMaxSize().padding(padding).padding(16.dp, 4.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.fitted().clip(MaterialTheme.shapes.large).drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                },
            ) { ShareCard(workout) }
        }
    }
}

/** Mesure le contenu à la taille de l'image, et l'affiche réduit à la place disponible. */
private fun Modifier.fitted() = layout { measurable, constraints ->
    val scale = minOf(constraints.maxWidth / SHARE_WIDTH.toFloat(), constraints.maxHeight / SHARE_HEIGHT.toFloat())
    val image = measurable.measure(Constraints.fixed(SHARE_WIDTH, SHARE_HEIGHT))
    layout((SHARE_WIDTH * scale).toInt(), (SHARE_HEIGHT * scale).toInt()) {
        image.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}

private suspend fun Context.shareImage(image: Bitmap) {
    val file = withContext(Dispatchers.IO) {
        val folder = File(cacheDir, "partage").apply { mkdirs() }
        File(folder, "seance.png").also { f ->
            f.outputStream().use { if (!image.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("Image non enregistrée") }
        }
    }
    val uri = FileProvider.getUriForFile(this, "$packageName.partage", file)
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // Donne aussi l'accès au menu de partage, pour sa vignette.
    send.clipData = ClipData.newRawUri(null, uri)
    startActivity(Intent.createChooser(send, null))
}

/** L'image elle-même, dessinée sur 360 × 640 dp quels que soient l'écran et la taille de texte du téléphone. */
@Composable
internal fun ShareCard(w: WorkoutFull) = CompositionLocalProvider(LocalDensity provides Density(SHARE_WIDTH / 360f, 1f)) {
    val muted = OnPrimary.copy(alpha = .7f)
    val records = recentRecords(listOf(w), Int.MAX_VALUE)
    val load = muscleLoad(listOf(w))
    Column(
        Modifier.size(360.dp, 640.dp).background(Brush.verticalGradient(listOf(Primary, PrimaryDark, Background))).padding(28.dp, 32.dp),
    ) {
        Image(painterResource(R.drawable.ic_logo), null, Modifier.size(82.dp, 52.dp))
        Text(
            w.workout.name, Modifier.padding(top = 18.dp), style = MaterialTheme.typography.headlineLarge,
            color = OnPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text(formatDate(w.workout.startedAt, "EEEE d MMMM yyyy"), style = MaterialTheme.typography.bodyMedium, color = muted)
        Row(Modifier.fillMaxWidth().padding(top = 18.dp)) {
            ShareStat("Volume", formatVolume(w.volume), Modifier.weight(1.2f))
            ShareStat("Durée", formatDuration(w.durationMs), Modifier.weight(1f))
            ShareStat("Séries", "${w.doneSets.size}", Modifier.weight(.6f))
        }
        Spacer(Modifier.weight(1f))
        // Sans record, la silhouette prend la place.
        if (load.isNotEmpty()) {
            BodyMap(load, height = if (records.isEmpty()) 290.dp else 200.dp, legend = false)
            Text(
                load.take(4).joinToString(" · ") { it.first }, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp),
                style = MaterialTheme.typography.labelLarge, color = OnPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.weight(1f))
        if (records.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(R.drawable.ic_crown, null, Modifier.size(20.dp), RecordColor)
                Text(
                    if (records.size == 1) "1 record battu" else "${records.size} records battus", Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.titleMedium, color = RecordColor,
                )
            }
            records.take(SHARED_RECORDS).forEach { r ->
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(r.exercise.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = OnPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(r.exercise.formatSet(r.weight, r.reps), style = MaterialTheme.typography.titleSmall, color = OnPrimary)
                }
            }
        }
    }
}

@Composable
private fun ShareStat(label: String, value: String, modifier: Modifier) = Column(modifier) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = OnPrimary.copy(alpha = .7f))
    Text(value, style = MaterialTheme.typography.titleLarge, color = Accent, maxLines = 1)
}
