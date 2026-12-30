package com.example.salleuxtracker.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.salleuxtracker.R
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * Écran d'ouverture : le logo se construit, puis se défait et recommence tant que l'app n'est pas prête ([ready]).
 * [onDone] une fois le logo entier et l'app prête, ou dès qu'on touche l'écran.
 */
@Composable
fun LoadingScreen(ready: Boolean, onDone: () -> Unit) {
    val loaded by rememberUpdatedState(ready)
    val image = ImageVector.vectorResource(R.drawable.ic_logo)
    val logo = remember(image) { LogoStrokes(image) }
    val color = colorResource(R.color.logo)
    val background = colorResource(R.color.opening)
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            time.play(LOGO_DRAWN)
            delay(200)
            if (loaded) break
            time.snapTo(LOGO_LEAVES)
            time.play(LOGO_END)
            time.snapTo(0f)
        }
        onDone()
    }
    Box(
        Modifier.fillMaxSize().background(background)
            .clickable(interactionSource = null, indication = null, onClickLabel = "Passer", onClick = onDone)
            .semantics { contentDescription = "Salleux tracker" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.width(280.dp).aspectRatio(LOGO_WIDTH / LOGO_HEIGHT)) { drawLogo(logo, time.value, color, background) }
    }
}

/** Avance jusqu'à [end], au rythme de l'animation d'origine. */
private suspend fun Animatable<Float, *>.play(end: Float) {
    animateTo(end, tween((end - value).toInt(), easing = LinearEasing))
}

/** Le logo est entier de [LOGO_DRAWN] à [LOGO_LEAVES], et a disparu à [LOGO_END] : millisecondes de l'animation d'origine. */
internal const val LOGO_DRAWN = 3040f
internal const val LOGO_LEAVES = 3840f
internal const val LOGO_END = 5400f
internal const val LOGO_WIDTH = 940f
internal const val LOGO_HEIGHT = 596f

private const val THICK = 22.2f
private const val NECK = 1651f
private const val NECK_STEP = 6f

/** Les traits de ic_logo.xml, dans l'ordre du fichier. */
internal class LogoStrokes(image: ImageVector) {
    private val all = paths(image.root)
    /** La barre, de son bout droit jusqu'au bout du S. Les traits 1 à 4 sont ses poids, qu'on place nous-mêmes le long d'elle. */
    val bar = PathMeasure().apply { setPath(all[0], false) }
    // Un seul tracé par groupe : en transparence, les traits qui se croisent ne s'additionnent pas.
    val word = joined(5, 11)
    val tracker = joined(11, 24)
    val target = joined(24, 30)

    /** Le haut du S, d'où part la partie qui balance : positions et directions tous les [NECK_STEP]. */
    private val neck = generateSequence(NECK) { it + NECK_STEP }.takeWhile { it < bar.length }.plus(bar.length)
        .map { it to bar.getTangent(it).let { t -> atan2(t.y, t.x) } }.toList()

    /** Position à la distance [at] du bout droit ; [bend] degrés de torsion au bout du S. */
    fun point(at: Float, bend: Float): Offset {
        val s = at.coerceIn(0f, bar.length)
        if (s <= NECK) return bar.getPosition(s)
        return bentNeck(s, bend).last()
    }

    /** Le haut du S jusqu'à la distance [end], replié ou déplié en gardant sa longueur. */
    fun bentNeck(end: Float, bend: Float): List<Offset> {
        val twist = bend * PI.toFloat() / 180 / (bar.length - NECK)
        var at = bar.getPosition(NECK)
        val points = mutableListOf(at)
        for (i in 1..neck.lastIndex) {
            val (from, a) = neck[i - 1]
            val (to, b) = neck[i]
            if (from >= end) break
            val step = minOf(to, end) - from
            val angle = (a + b) / 2 + twist * (from + step / 2 - NECK)
            at += Offset(cos(angle), sin(angle)) * step
            points += at
        }
        return points
    }

    private fun joined(from: Int, to: Int) = Path().apply { all.subList(from, to).forEach(::addPath) }

    private fun paths(node: VectorNode): List<Path> = when (node) {
        is VectorPath -> listOf(node.pathData.toPath())
        is VectorGroup -> node.flatMap(::paths)
    }
}

/** Valeur au temps [t] entre des points (temps, valeur), en passant en douceur par chacun. */
private fun track(t: Float, vararg points: Pair<Float, Float>): Float {
    if (t <= points.first().first) return points.first().second
    if (t >= points.last().first) return points.last().second
    val i = points.indexOfLast { it.first <= t }
    fun slope(k: Int): Float {
        if (k == 0 || k == points.lastIndex) return 0f
        val before = points[k].second - points[k - 1].second
        val after = points[k + 1].second - points[k].second
        // À plat sur les paliers et les sommets : la courbe ne dépasse jamais ses points.
        if (before * after <= 0) return 0f
        return (points[k + 1].second - points[k - 1].second) / (points[k + 1].first - points[k - 1].first)
    }
    val (t0, a) = points[i]
    val (t1, b) = points[i + 1]
    val d = t1 - t0
    val u = (t - t0) / d
    val u2 = u * u
    val u3 = u2 * u
    return (2 * u3 - 3 * u2 + 1) * a + (u3 - 2 * u2 + u) * d * slope(i) + (3 * u2 - 2 * u3) * b + (u3 - u2) * d * slope(i + 1)
}

// Le rythme, en millisecondes, relevé image par image sur l'animation d'origine.
private val wordY = arrayOf(
    80f to -212f, 240f to -223f, 400f to -231f, 480f to -184f, 560f to -75f, 640f to 16f, 720f to -20f, 800f to 5f, 960f to 0f,
    4720f to 0f, 4880f to 21f, 4960f to -36f, 5040f to -140f, 5120f to -192f, 5200f to -212f,
)
private val wordStretch = arrayOf(
    240f to 1f, 400f to .96f, 480f to 1.07f, 560f to 1.18f, 640f to .9f, 720f to 1.1f, 800f to 1.02f, 960f to 1f,
    4720f to 1f, 4880f to .88f, 4960f to 1.2f, 5040f to 1.1f, 5200f to 1f,
)
private val wordAlpha = arrayOf(40f to 0f, 160f to .78f, 240f to 1f, 5120f to 1f, 5200f to .66f, 5320f to 0f)

/** Bouts de la barre, en distance le long du trait : le droit part de 0, le gauche va s'enrouler en S. */
private val barRight = arrayOf(
    560f to 270f, 640f to 207f, 720f to 56f, 800f to 7f, 880f to 0f,
    4000f to 0f, 4160f to 9f, 4240f to 20f, 4320f to 43f, 4400f to 80f, 4480f to 111f, 4560f to 132f, 4640f to 142f, 4800f to 150f, 4960f to 147f, 5080f to 320f,
)
private val barLeft = arrayOf(
    560f to 390f, 640f to 461f, 720f to 539f, 800f to 591f, 880f to 676f, 960f to 793f, 1040f to 912f, 1120f to 1124f, 1200f to 1321f,
    1280f to 1471f, 1360f to 1592f, 1440f to 1688f, 1520f to 1745f, 1600f to 1796f, 1680f to 1835f, 1760f to 1858.1f,
    4000f to 1858.1f, 4080f to 1838f, 4160f to 1778f, 4240f to 1676f, 4320f to 1471f, 4400f to 1166f, 4480f to 885f, 4560f to 733f,
    4640f to 635f, 4720f to 598f, 4800f to 583f, 4960f to 585f, 5080f to 400f,
)
private val barY = arrayOf(
    560f to 30f, 640f to 18f, 720f to -15f, 800f to 5f, 880f to 0f,
    4720f to 0f, 4880f to 16f, 4960f to -8f, 5080f to -22f,
)
private val barScale = arrayOf(560f to 0f, 640f to .6f, 720f to 1f, 4960f to 1f, 5040f to .45f, 5080f to 0f)

/** Balancement du bout du S, en degrés. */
private val swing = arrayOf(
    1440f to -10f, 1600f to -20f, 1680f to -12f, 1760f to 6f, 1840f to 28f, 1920f to 35f, 2000f to 24f, 2080f to -10f, 2160f to -22f,
    2240f to -21f, 2320f to -14f, 2400f to -4f, 2480f to 7f, 2560f to 14f, 2640f to 12f, 2720f to 3f, 2840f to -4f, 3040f to 0f,
)

private val targetX = arrayOf(
    560f to 1330f, 640f to 1158f, 720f to 948f, 800f to 834f, 880f to 771f, 960f to 738f, 1040f to 719f, 1200f to 686f,
    1360f to 636f, 1440f to 605f, 1520f to 590f, 1680f to 592f, 2000f to 590f,
)
private val targetY = arrayOf(
    560f to 860f, 640f to 802f, 720f to 745f, 800f to 716f, 880f to 688f, 960f to 667f, 1040f to 649f, 1200f to 615f,
    1320f to 604f, 1440f to 615f, 1520f to 633f, 1600f to 641f, 2000f to 641f,
)
private val targetScale = arrayOf(720f to 2.05f, 1280f to 2f, 1360f to 1.9f, 1520f to 1.55f, 1680f to 1.45f, 2000f to 1.28f)
private val TARGET = Offset(824.8f, 642.9f)

/** Poussière soulevée par le mot : départ, chemin parcouru et taille. */
private val dust = List(16) {
    val side = if (it % 2 == 0) -1 else 1
    val k = it / 2 / 7f
    Triple(Offset(690f + side * (120f + 130f * k), 505f), Offset(side * (30f + 190f * k), -28f * (1 - k) - it * 37 % 30), 42f + it * 23 % 28)
}

/** Nuage qui cache la cible et découvre « Tracker » : centre et rayon. */
private val cloud = listOf(
    Triple(405f, 640f, 66f), Triple(470f, 596f, 56f), Triple(530f, 588f, 54f), Triple(612f, 590f, 70f), Triple(700f, 588f, 58f),
    Triple(775f, 602f, 58f), Triple(836f, 642f, 66f), Triple(470f, 680f, 54f), Triple(552f, 696f, 56f), Triple(640f, 700f, 60f),
    Triple(735f, 688f, 58f), Triple(520f, 640f, 70f), Triple(630f, 640f, 76f), Triple(735f, 640f, 70f),
)
private val puffs = listOf(Triple(300f, 612f, 17f), Triple(322f, 626f, 15f), Triple(283f, 632f, 15f), Triple(268f, 690f, 11f), Triple(318f, 722f, 14f), Triple(337f, 706f, 14f))

private fun circles(all: List<Triple<Float, Float, Float>>) = Path().apply {
    all.forEach { (x, y, r) -> if (r > 0) addOval(Rect(Offset(x, y), r)) }
}

/** Le logo au temps [t] de l'animation, en [color] sur [background]. */
internal fun DrawScope.drawLogo(logo: LogoStrokes, t: Float, color: Color, background: Color) = withTransform({
    scale(size.width / LOGO_WIDTH, size.width / LOGO_WIDTH, Offset.Zero)
    translate(-130f, -122f) // origine du dessin dans ic_logo.xml
}) {
    fun line(path: Path, width: Float = THICK, alpha: Float = 1f) =
        drawPath(path, color, alpha, Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))

    if (t in 640f..1720f) {
        val out = track(t, 640f to .1f, 720f to .55f, 880f to .75f, 1200f to 1f, 1720f to 1.1f)
        val fade = track(t, 640f to .2f, 1040f to .16f, 1360f to .08f, 1720f to 0f)
        drawPath(circles(dust.map { (from, way, r) -> (from + way * out).let { Triple(it.x, it.y, r * (.4f + .6f * out)) } }), color, fade)
    }

    if (t < 2060f && t > 560f) withTransform({
        translate(track(t, *targetX) - TARGET.x, track(t, *targetY) - TARGET.y)
        track(t, *targetScale).let { scale(it, it, TARGET) }
    }) { line(logo.target, 13.6f) }

    if (t > 2300f) {
        val shown = track(t, 3840f to 1f, 3920f to .7f, 4000f to .22f, 4080f to 0f)
        line(logo.tracker, 16.7f, shown)
        line(logo.target, 13.6f, shown)
    }

    val size = track(t, *barScale)
    if (size > 0f) translate(top = track(t, *barY)) {
        val right = track(t, *barRight)
        val left = track(t, *barLeft)
        val bend = track(t, *swing)
        val thick = THICK * (.4f + .6f * size)
        line(Path().also { path ->
            logo.bar.getSegment(right, minOf(left, NECK), path, true)
            if (left > NECK) logo.bentNeck(left, bend).forEach { p -> path.lineTo(p.x, p.y) }
        }, thick)
        // Les poids, perpendiculaires à la barre, à distance fixe de chaque bout.
        fun plate(at: Float, half: Float, angle: Float) {
            val p = logo.point(at, bend)
            val across = Offset(-sin(angle), cos(angle)) * (half * size)
            drawLine(color, p - across, p + across, thick, StrokeCap.Round)
        }
        // Parallèles entre eux, même dans les virages.
        val curl = (logo.point(left, bend) - logo.point(left - 60f, bend)).let { atan2(it.y, it.x) }
        plate(right + 21.3f * size, 32f, 0f)
        plate(right + 55.6f * size, 51.6f, 0f)
        plate(left - 21.5f * size, 27f, curl)
        plate(left - 55.6f * size, 43f, curl)
    }

    val visible = track(t, *wordAlpha)
    if (visible > 0f) withTransform({
        translate(top = track(t, *wordY))
        track(t, *wordStretch).let { scale(1 / it, it, Offset(690f, 520f)) }
    }) { line(logo.word, alpha = visible) }

    if (t in 2020f..2500f) {
        fun grown(all: List<Triple<Float, Float, Float>>, start: Float, end: Float) = circles(all.mapIndexed { i, (x, y, r) ->
            val lag = i * 5 % 7 * 7f
            Triple(x, y, r * track(t, start + lag to 0f, start + 60 + lag to 1.04f, start + 130 + lag to 1f, end + lag to 1f, end + 110 + lag to 0f))
        })
        // Contour d'abord, puis l'intérieur par-dessus : il ne reste que le bord du nuage.
        listOf(grown(puffs, 2080f, 2320f), grown(cloud, 2020f, 2320f)).forEach {
            drawPath(it, color, style = Stroke(20f))
            drawPath(it, background)
        }
        val curls = track(t, 2110f to 0f, 2160f to .8f, 2250f to .8f, 2310f to 0f)
        if (curls > 0f) listOf(Triple(402f, 180f, 38f), Triple(560f, 190f, 28f), Triple(600f, 200f, 22f), Triple(838f, 290f, 38f)).forEachIndexed { i, (x, start, r) ->
            drawArc(color, start, if (i == 2) 140f else 100f, false, Offset(x - r, (if (i in 1..2) 625f else 640f) - r), Size(r * 2, r * 2), curls, Stroke(8f, cap = StrokeCap.Round))
        }
    }
}
