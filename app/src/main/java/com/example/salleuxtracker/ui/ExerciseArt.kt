package com.example.salleuxtracker.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.Exercise
import com.example.salleuxtracker.data.catalogByName
import com.example.salleuxtracker.ui.theme.Background
import com.example.salleuxtracker.ui.theme.CardColor
import com.example.salleuxtracker.ui.theme.OnPrimary
import com.example.salleuxtracker.ui.theme.exerciseColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val STROKE_PX = .9f

/** Dessins déjà rendus, en blanc sur transparent ; bornés à 24 Mo. */
private val rendered = object : LruCache<String, ImageBitmap>(24 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024 + 1
}

internal fun readArt(context: Context, slug: String) = context.assets.open("exercises/$slug.txt").bufferedReader().use { it.readText().trim() }

/** Le tracé [data] d'un dessin, ajusté à un carré de [px] pixels. */
internal fun artPath(data: String, px: Int): Path {
    val path = PathParser().parsePathString(data).toPath().asAndroidPath().apply { fillType = Path.FillType.EVEN_ODD }
    val bounds = RectF().also { path.computeBounds(it, true) }
    path.transform(Matrix().apply { setRectToRect(bounds, RectF(1f, 1f, px - 1f, px - 1f), Matrix.ScaleToFit.CENTER) })
    return path
}

internal fun render(path: Path, px: Int): Bitmap {
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
    // Le léger contour garde le trait lisible en petit. En deux passes : FILL_AND_STROKE boucherait les vides du dessin.
    val outline = Paint(fill).apply {
        style = Paint.Style.STROKE
        strokeWidth = STROKE_PX
    }
    val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    Canvas(bitmap).apply {
        drawPath(path, fill)
        drawPath(path, outline)
    }
    return bitmap
}

/** Null tant que le dessin n'est pas prêt, ou si l'exercice n'en a pas. */
@Composable
private fun rememberArt(name: String, size: Dp): ImageBitmap? {
    val slug = catalogByName[name]?.slug ?: return null
    val context = LocalContext.current.applicationContext
    val px = with(LocalDensity.current) { size.roundToPx() }
    val key = "$slug/$px"
    return produceState(rendered.get(key), key) {
        value = rendered.get(key) ?: withContext(Dispatchers.Default) { render(artPath(readArt(context, slug), px), px).asImageBitmap() }.also { rendered.put(key, it) }
    }.value
}

@Composable
private fun tint(exercise: Exercise) = lerp(exerciseColor(exercise), OnPrimary, .85f)

/** Vignette d'un exercice, sur la couleur de son groupe musculaire. */
@Composable
fun ExerciseThumb(exercise: Exercise, modifier: Modifier = Modifier, size: Dp = 56.dp) {
    val color = exerciseColor(exercise)
    val art = rememberArt(exercise.name, size - 8.dp)
    Box(
        modifier.size(size).clip(RoundedCornerShape(size / 4))
            .background(Brush.linearGradient(listOf(lerp(CardColor, color, .85f), lerp(CardColor, color, .5f)))),
        contentAlignment = Alignment.Center,
    ) {
        when {
            art != null -> Image(art, null, Modifier.size(size - 8.dp), colorFilter = ColorFilter.tint(tint(exercise)))
            exercise.name !in catalogByName -> AppIcon(R.drawable.ic_fitness, null, Modifier.size(size / 2), tint(exercise))
        }
    }
}

/** Rangée de vignettes, pour résumer une routine ou une séance. */
@Composable
fun ThumbStack(exercises: List<Exercise>, modifier: Modifier = Modifier, size: Dp = 44.dp, max: Int = 4) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        exercises.take(max).forEach { ExerciseThumb(it, size = size) }
        if (exercises.size > max) {
            Text("+${exercises.size - max}", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

@Composable
fun ExerciseIllustration(exercise: Exercise, modifier: Modifier = Modifier) {
    val color = exerciseColor(exercise)
    val art = rememberArt(exercise.name, 210.dp)
    Box(
        modifier.fillMaxWidth().height(240.dp).clip(MaterialTheme.shapes.large)
            .background(Brush.radialGradient(listOf(lerp(Background, color, .5f), lerp(Background, color, .14f)))),
        contentAlignment = Alignment.Center,
    ) {
        if (art != null) Image(art, "Illustration : ${exercise.name}", Modifier.size(210.dp), colorFilter = ColorFilter.tint(tint(exercise)))
        else if (exercise.name !in catalogByName) AppIcon(R.drawable.ic_fitness, null, Modifier.size(96.dp), tint(exercise))
    }
}

/** Vignette qui montre l'illustration en grand quand on la touche. */
@Composable
fun ExercisePreview(exercise: Exercise, size: Dp = 48.dp) {
    var open by rememberSaveable { mutableStateOf(false) }
    ExerciseThumb(exercise, Modifier.clip(RoundedCornerShape(size / 4)).clickable(onClickLabel = "Voir le mouvement") { open = true }, size)
    if (open) {
        Dialog({ open = false }) {
            Column(
                Modifier.clip(MaterialTheme.shapes.extraLarge).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExerciseIllustration(exercise)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(exercise.name, style = MaterialTheme.typography.titleMedium)
                        Text("${exercise.muscle} · ${exercise.equipment}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SoftButton("Fermer") { open = false }
                }
            }
        }
    }
}
