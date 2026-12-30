package com.example.salleuxtracker.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.WARM_UP
import com.example.salleuxtracker.data.WorkoutFull
import com.example.salleuxtracker.data.catalogByName
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LOGO_ALPHA = .09f
/** Le logo passe deux fois plus vite ici qu'à l'ouverture de l'app. */
private const val LOGO_SPEED = 2
private const val FADE_MS = 1_500
/** Chemin parcouru vers le bas par un dessin pendant sa vie, en dp. */
private const val DRIFT = 75f
/** Un dessin à la fois par place ; chacune a ses tailles, en dp, pour qu'il y ait toujours un grand, un moyen et un petit. */
private val places = listOf(165f..205f, 85f..115f, 125f..155f)
/** Étalés sur toute une vie : quand le premier s'efface, le dernier se dessine encore. */
private const val STAGGER_MS = 4_000
/** Suffisant pour des mouvements aussi lents ; chaque image compte pour la batterie. */
private const val CASCADE_FPS = 24
/** Finesse du dessin par rapport à l'écran : si pâle, la différence ne se voit pas, et le calcul est deux fois plus léger. */
private const val ART_SCALE = .7f
private const val MAX_ART_PX = 450

/** Pour une app encore vide, et pour compléter un historique trop court. */
private val defaultArts = listOf("bench-press", "deadlift", "pull-up", "squat", "bicep-curl", "overhead-press", "kettlebell-swing", "lat-pulldown")

/** Les dessins à montrer : d'abord les exercices des dernières séances. */
internal fun backgroundArts(history: List<WorkoutFull>): List<String> {
    val mine = history.asSequence().take(10).flatMap { it.sortedExercises }.map { it.exercise.name }
        .filter { it != WARM_UP }.distinct().mapNotNull { catalogByName[it]?.slug }.toList()
    return if (mine.size >= 4) mine else (mine + defaultArts).distinct()
}

private val muscleOf by lazy { catalogByName.values.associate { it.slug to it.muscle } }

/** Les dessins à tour de rôle, sans jamais en montrer deux qui se ressemblent : ceux d'un même muscle sont souvent des variantes. */
internal class ArtQueue(arts: List<String>) {
    private val waiting = arts.toMutableList()

    /** Le prochain dessin, d'un autre muscle que ceux déjà à l'écran ([shown]). */
    fun next(shown: Collection<String>): String {
        val muscles = shown.map { muscleOf[it] }
        fun fits(slug: String) = slug !in shown && muscleOf[slug] !in muscles
        val art = waiting.firstOrNull(::fits) ?: return defaultArts.filter(::fits).random()
        waiting.remove(art)
        waiting.add(art)
        return art
    }
}

/** Un dessin du fond : sa taille et sa position de départ, en dp, et où il en est de sa vie. */
internal class Floating(val spot: Spot, val sketch: Sketch) {
    val picture = sketch.image.asImageBitmap()
    /** Les grands se dessinent plus lentement. */
    val drawMs = 6_000 + (spot.side * 20).roundToInt()
    private val holdMs = Random.nextInt(1_200, 3_200)
    val lifeMs = drawMs + holdMs + FADE_MS
    var age by mutableIntStateOf(0)
        private set
    /** Où il est maintenant, glissade comprise. */
    val now get() = spot.copy(y = spot.y + DRIFT * age / lifeMs)
    val shown get() = 1f - FastOutSlowInEasing.transform(((age - drawMs - holdMs) / FADE_MS.toFloat()).coerceIn(0f, 1f))
    /** Les petits, comme plus loin, sont plus pâles. */
    val alpha = .13f + .06f * ((spot.side - 80f) / 125f).coerceIn(0f, 1f)

    fun live(to: Int) {
        if (age < drawMs) sketch.advance(FastOutSlowInEasing.transform((to / drawMs.toFloat()).coerceAtMost(1f)))
        age = to
    }
}

internal data class Spot(val x: Float, val y: Float, val side: Float) {
    /** Espace libre entre deux dessins, négatif s'ils se chevauchent. */
    fun gap(other: Spot) = hypot(x + side / 2 - other.x - other.side / 2, y + side / 2 - other.y - other.side / 2) - (side + other.side) / 2
}

/** Un endroit au hasard dans [width] × [height], glissade comprise, sans gêner [others] si possible. */
internal fun randomSpot(sizes: ClosedFloatingPointRange<Float>, width: Float, height: Float, others: List<Spot>, random: Random = Random): Spot {
    val side = (sizes.start + random.nextFloat() * (sizes.endInclusive - sizes.start)).coerceAtMost(minOf(width, height - DRIFT)).coerceAtLeast(1f)
    val tries = List(30) { Spot(random.nextFloat() * (width - side).coerceAtLeast(0f), random.nextFloat() * (height - DRIFT - side).coerceAtLeast(0f), side) }
    fun room(spot: Spot) = others.minOfOrNull(spot::gap) ?: 0f
    return tries.firstOrNull { room(it) >= 0f } ?: tries.maxBy(::room)
}

/**
 * Fond de l'accueil : le logo se construit une fois, puis des exercices de toutes tailles se dessinent en cascade, glissent et s'effacent.
 * Ne tourne que visible : rien ne bouge sur un autre onglet, app en arrière-plan ou écran éteint, ni une fois défilé hors de l'écran.
 */
@Composable
fun HomeBackground(history: List<WorkoutFull>, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val image = ImageVector.vectorResource(R.drawable.ic_logo)
    val logo = remember(image) { LogoStrokes(image) }
    val color = colorResource(R.color.logo)
    val background = MaterialTheme.colorScheme.background
    val arts by rememberUpdatedState(remember(history) { ArtQueue(backgroundArts(history).shuffled()) })

    var visible by remember { mutableStateOf(false) }
    var logoTime by remember { mutableFloatStateOf(0f) }
    var logoDone by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier.clipToBounds().onGloballyPositioned { visible = !it.boundsInRoot().isEmpty }) {
        val width = maxWidth.value
        val height = maxHeight.value
        val density = LocalDensity.current.density
        // Gardés pendant une pause : l'animation reprend où elle en était.
        val floating = remember(width, height) { mutableStateMapOf<Int, Floating>() }
        // Le dessin de chaque place, retenu dès son choix : deux places qui se préparent en même temps ne prennent pas le même.
        val chosen = remember(floating) { mutableMapOf<Int, String>() }
        /** Temps restant avant le prochain dessin de chaque place. */
        val waits = remember(floating) { IntArray(places.size) { it * STAGGER_MS } }
        LaunchedEffect(visible, floating, lifecycle) {
            if (!visible) return@LaunchedEffect
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                // Animations coupées dans les réglages du téléphone : le logo entier, immobile.
                if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) {
                    floating.clear()
                    chosen.clear()
                    logoDone = false
                    logoTime = LOGO_DRAWN
                    return@repeatOnLifecycle
                }
                if (!logoDone) {
                    frames(0, LOGO_DRAWN.toInt() / LOGO_SPEED, 60) { logoTime = it.toFloat() * LOGO_SPEED }
                    delay(2_500L / LOGO_SPEED)
                    frames(LOGO_LEAVES.toInt() / LOGO_SPEED, LOGO_END.toInt() / LOGO_SPEED, 60) { logoTime = it.toFloat() * LOGO_SPEED }
                    logoDone = true
                }
                fun prepare(place: Int) = launch {
                    val slug = arts.next(chosen.values).also { chosen[place] = it }
                    val spot = randomSpot(places[place], width, height, floating.values.map { it.now })
                    val px = (spot.side * density * ART_SCALE).roundToInt().coerceIn(1, MAX_ART_PX)
                    try {
                        val sketch = withContext(Dispatchers.Default) { Sketch(artPath(readArt(context, slug), px), px) }
                        floating[place] = Floating(spot, sketch)
                    } finally {
                        if (place !in floating) chosen.remove(place)
                    }
                }
                // Une seule horloge pour tous les dessins : chacun la sienne, ils se réveilleraient en décalé et l'écran serait redessiné à chaque fois.
                // Un simple minuteur : attendre l'image suivante de l'écran en ferait dessiner une de plus à chaque fois.
                var last = SystemClock.uptimeMillis()
                while (true) {
                    delay(1000L / CASCADE_FPS)
                    val now = SystemClock.uptimeMillis()
                    val passed = (now - last).toInt().coerceAtMost(200)
                    last = now
                    places.indices.forEach { place ->
                        val drawing = floating[place]
                        when {
                            drawing == null -> if (place !in chosen) {
                                waits[place] -= passed
                                if (waits[place] <= 0) prepare(place)
                            }
                            drawing.age < drawing.lifeMs -> drawing.live((drawing.age + passed).coerceAtMost(drawing.lifeMs))
                            else -> {
                                floating.remove(place)
                                chosen.remove(place)
                                waits[place] = Random.nextInt(200, 1_200)
                            }
                        }
                    }
                }
            }
        }
        // L'opacité porte sur le calque entier : les traits qui se croisent ne s'additionnent pas.
        if (!logoDone) Box(Modifier.fillMaxWidth().align(Alignment.Center).graphicsLayer { alpha = LOGO_ALPHA; clip = true }.padding(24.dp, 32.dp)) {
            // Le dessin déborde de son cadre : la marge évite de le rogner.
            Canvas(Modifier.fillMaxWidth().aspectRatio(LOGO_WIDTH / LOGO_HEIGHT)) { drawLogo(logo, logoTime, color, background) }
        }
        // Une seule toile pour tous : à chaque étape, elle seule est redessinée.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            floating.values.forEach {
                val side = (it.spot.side * density).roundToInt()
                translate(it.spot.x * density, it.now.y * density) {
                    drawImage(it.picture, dstSize = IntSize(side, side), alpha = it.alpha * it.shown, colorFilter = ColorFilter.tint(color))
                }
            }
        }
    }
}

/** Appelle [onFrame] avec le temps, de [from] à [to] ms, à [fps] images par seconde au plus même sur un écran à 120 Hz. */
private suspend fun frames(from: Int, to: Int, fps: Int, onFrame: (Int) -> Unit) {
    val start = withFrameMillis { it } - from
    var last = from - 1
    while (last < to) {
        last = withFrameMillis { (it - start).toInt() }.coerceAtMost(to)
        onFrame(last)
        // Un peu moins que l'intervalle voulu : l'image suivante de l'écran fait le reste.
        if (last < to) delay(1000L / fps - 5)
    }
}

/**
 * Un dessin d'exercice qui apparaît le long de ses contours. Chaque étape n'ajoute que le bout de trait nouveau à [image] :
 * le coût ne dépend pas de la complexité du dessin.
 */
internal class Sketch(path: Path, px: Int) {
    val image: Bitmap = createBitmap(px, px, Bitmap.Config.ALPHA_8)
    private val canvas = Canvas(image)
    // Le pinceau ne pose que ce qui existe dans le dessin : large, il remplit les traits sans en déborder.
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = BitmapShader(render(path, px), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        style = Paint.Style.STROKE
        strokeWidth = px * .022f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val whole = Paint().apply { shader = brush.shader }
    private val contours = buildList {
        val measure = PathMeasure(path, false)
        do {
            val length = measure.length
            if (length > 0f) add(PathMeasure(Path().also { measure.getSegment(0f, length, it, true) }, false))
        } while (measure.nextContour())
    }
    private val lengths = FloatArray(contours.size) { contours[it].length }
    private val total = lengths.sum()
    private var done = 0f
    private val piece = Path()

    /** Avance le dessin jusqu'à [progress], de 0 à 1. */
    fun advance(progress: Float) {
        // Plusieurs mains à la fois : le dessin prend forme partout, sans qu'un seul trait file trop vite.
        for (hand in 0 until HANDS) {
            val from = total * hand / HANDS
            trace(from + total / HANDS * done, from + total / HANDS * progress)
        }
        done = progress
        // Le cœur des grandes zones pleines, hors de portée du pinceau, se remplit à la fin.
        if (progress >= 1f) whole.alpha = 255 else if (progress > .8f) whole.alpha = 24 else return
        canvas.drawPaint(whole)
    }

    private fun trace(from: Float, to: Float) {
        var start = 0f
        for (i in contours.indices) {
            val end = start + lengths[i]
            if (end > from && start < to) {
                piece.rewind()
                contours[i].getSegment(maxOf(from - start, 0f), minOf(to - start, lengths[i]), piece, true)
                canvas.drawPath(piece, brush)
            }
            start = end
        }
    }

    private companion object {
        const val HANDS = 4
    }
}
