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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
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
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Écran d'ouverture : le logo se dessine. [onDone] à la fin de l'animation, ou dès qu'on touche l'écran. */
@Composable
fun LoadingScreen(onDone: () -> Unit) {
    val image = ImageVector.vectorResource(R.drawable.ic_logo)
    val logo = remember(image) { LogoStrokes(image) }
    val color = colorResource(R.color.logo)
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        time.animateTo(LOGO_MS, tween(LOGO_MS.toInt(), easing = LinearEasing))
        delay(250)
        onDone()
    }
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .clickable(interactionSource = null, indication = null, onClickLabel = "Passer", onClick = onDone)
            .semantics { contentDescription = "Salleux tracker" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.width(260.dp).aspectRatio(LOGO_WIDTH / LOGO_HEIGHT)) { drawLogo(logo, time.value, color) }
    }
}

internal const val LOGO_MS = 2520f
internal const val LOGO_WIDTH = 726f
internal const val LOGO_HEIGHT = 536f
private const val THICK = 13f

/** Les traits de ic_logo.xml, dans l'ordre du dessin d'origine. */
internal class LogoStrokes(image: ImageVector) {
    private val all = paths(image.root)
    val swoosh = all[0]
    val hull = all[1]
    val target = all.subList(2, 8)
    val salleux = all.subList(8, 13)
    val tracker = all.subList(13, all.size)
    val swooshLine = PathMeasure().apply { setPath(swoosh, false) }
    val hullLine = PathMeasure().apply { setPath(hull, false) }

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

// Le rythme, en millisecondes, relevé sur l'animation d'origine.
private val swooshPace = arrayOf(
    0f to 0f, 120f to .13f, 200f to .159f, 280f to .2f, 360f to .259f, 440f to .347f, 520f to .476f,
    600f to .642f, 680f to .775f, 760f to .867f, 840f to .928f, 920f to .969f, 1000f to 1f,
)
private val wordDrop = arrayOf(1130f to -900f, 1240f to -164f, 1310f to 0f, 1350f to -14f, 1400f to 0f)
private val ballHop = arrayOf(1300f to 0f, 1340f to -40f, 1400f to -42f, 1480f to 0f)
private val targetX = arrayOf(
    1480f to 716f, 1560f to 754f, 1640f to 677f, 1720f to 485f, 1800f to 174f, 1880f to 93f, 1960f to 118f,
    2040f to 181f, 2120f to 268f, 2200f to 359f, 2280f to 436f, 2360f to 513f, 2440f to 528f,
)
private val targetY = arrayOf(
    1480f to 377f, 1560f to 430f, 1640f to 479f, 1720f to 490f, 1800f to 479f, 1880f to 479f, 1960f to 484f,
    2040f to 490f, 2120f to 498f, 2200f to 503f, 2280f to 500f, 2360f to 494f, 2440f to 489f,
)
private val targetScale = arrayOf(1480f to .5f, 1560f to .7f, 1640f to 1.15f, 2300f to 1.15f, 2440f to 1f)
private val hullPace = arrayOf(1590f to 0f, 1640f to .06f, 1720f to .3f, 1800f to .72f, 1880f to .9f, 1960f to 1f)

/** Poussière à l'impact du mot : départ, puis vitesse, en unités du logo par seconde. */
private val dust = List(12) {
    val left = it < 6
    val x = if (left) 135f + it * 14f else 640f + (it - 6) * 16f
    Offset(x, if (left) 400f else 380f) to Offset((it % 6 - 2.5f) * 90f, -260f - (it * 53 % 170))
}

internal fun DrawScope.drawLogo(logo: LogoStrokes, t: Float, color: Color) = withTransform({
    scale(size.width / LOGO_WIDTH, size.width / LOGO_WIDTH, Offset.Zero)
    // 12 et 70 : origine du dessin. Le reste le centre à l'œil, son poids étant en bas à gauche.
    translate(-12f + 21f, -70f - 31f)
}) {
    val stroke = Stroke(THICK, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun line(path: Path) = drawPath(path, color, style = stroke)
    fun part(measure: PathMeasure, from: Float, to: Float) {
        if (to > from) line(Path().also { measure.getSegment(measure.length * from, measure.length * to, it, true) })
    }

    val drawn = track(t, *swooshPace).coerceIn(0f, 1f)
    // La bille mène le trait : il s'arrête à son bord.
    val ball = t < 1480f
    val tip = logo.swooshLine.getPosition(logo.swooshLine.length * drawn)
    if (ball) {
        part(logo.swooshLine, 0f, drawn - 26f / logo.swooshLine.length)
        val center = tip + Offset(0f, track(t, *ballHop))
        // Son ouverture tourne avec le chemin parcouru.
        val start = drawn * 1440f + if (t > 1300f) (t - 1300f) else 0f
        drawArc(color, start, 310f, false, center - Offset(26f, 26f), Size(52f, 52f), style = Stroke(11f, cap = StrokeCap.Round))
        drawCircle(color, 10f, center)
        if (t > 1300f) part(logo.swooshLine, .9f, 1f)
    } else line(logo.swoosh)

    if (t > 1130f) translate(top = track(t, *wordDrop)) { logo.salleux.forEach(::line) }

    val age = (t - 1310f) / 1000f
    if (age in 0f..<.28f) dust.forEachIndexed { i, (from, speed) ->
        drawCircle(color, (6f + i * 5 % 4 * 1.5f) * (1 - age / .28f), from + speed * age + Offset(0f, 900f * age * age))
    }

    part(logo.hullLine, 1 - track(t, *hullPace).coerceIn(0f, 1f), 1f)

    if (!ball) {
        val x = track(t, *targetX)
        val scale = track(t, *targetScale)
        // La cible découvre « Tracker » en revenant vers la droite.
        if (t >= 2440f) logo.tracker.forEach(::line)
        else if (t > 1880f) clipRect(right = x - 40f * scale, top = 400f, bottom = 640f) { logo.tracker.forEach(::line) }
        withTransform({
            translate(x - 528f, track(t, *targetY) - 489f)
            scale(scale, scale, Offset(528f, 489f))
        }) { logo.target.forEach(::line) }
    }
}
