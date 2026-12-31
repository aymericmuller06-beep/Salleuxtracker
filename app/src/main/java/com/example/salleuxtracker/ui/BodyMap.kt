package com.example.salleuxtracker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.MuscleSets
import com.example.salleuxtracker.data.formatWeight
import com.example.salleuxtracker.ui.theme.Accent
import com.example.salleuxtracker.ui.theme.FieldColor

/** Une forme de la silhouette, lissée ; [muscle] null = peau. */
private class Shape(val muscle: String?, val path: Path)

/**
 * Moitié droite du corps, sur une grille 200 × 400 centrée en x = 100 ; l'autre moitié est son miroir.
 * Une ligne = la vue (F face, B dos), le muscle, puis les points du contour.
 */
private val skin = listOf(
    "100,45 108,46 109,58 127,66 141,73 141,98 136,120 130,143 129,160 133,178 136,200 136,224 133,252 128,276 127,292 130,312 126,340 121,364 122,376 128,385 111,387 109,374 109,342 106,312 107,290 104,260 101,216 100,214",
    "133,69 145,73 152,85 156,106 160,128 167,150 171,172 173,188 177,200 175,213 168,216 164,203 160,186 153,165 147,142 142,120 137,100",
)
private val muscleShapes = """
    F Dos 110,57 114,62 127,67 116,69 106,65
    F Épaules 131,69 141,71 149,80 152,96 148,104 142,97 138,87 132,78
    F Pectoraux 102,74 115,71 128,73 135,84 138,96 131,107 117,111 103,107
    F Biceps 141,101 148,107 152,103 156,121 157,137 151,141 146,130 142,115
    F Avant-bras 151,145 158,141 164,151 168,170 169,185 163,186 157,170 151,156
    F Abdos 102,114 113,114 114,120 113,126 102,126
    F Abdos 102,129 113,129 114,135 113,141 102,141
    F Abdos 102,144 113,144 114,150 113,156 102,156
    F Abdos 102,159 113,159 114,172 109,190 102,198
    F Abdos 117,114 131,109 129,130 126,146 127,162 130,178 122,170 117,152 116,132
    F Quadriceps 114,198 125,186 133,200 134,225 131,250 126,272 119,266 115,245 112,220
    F Quadriceps 110,240 115,254 118,272 115,284 109,280 106,260
    F Adducteurs 102,212 109,204 111,224 109,238 105,250 102,230
    F Mollets 120,300 127,305 128,322 123,346 119,345 118,320
    F Mollets 109,302 115,310 115,335 112,346 109,325
    B Dos 101,52 107,55 112,63 128,68 119,78 111,96 104,118 101,120
    B Dos 121,82 137,95 138,106 134,122 128,144 118,150 109,152 106,136 107,118 113,97
    B Dos 102,126 105,146 110,157 124,153 128,166 118,173 105,182 101,176
    B Épaules 131,69 141,71 149,80 152,96 147,101 139,92 124,80
    B Triceps 141,99 147,105 152,100 157,120 158,136 152,141 146,130 142,115
    B Avant-bras 151,145 158,141 164,151 168,170 169,185 163,186 157,170 151,156
    B Fessiers 102,187 116,177 129,175 134,188 135,204 126,214 110,215 102,208
    B Ischios 119,219 133,213 134,235 130,260 125,280 120,272 118,245
    B Ischios 105,220 116,219 115,245 114,270 110,282 107,262 104,238
    B Mollets 119,293 128,298 129,314 126,334 121,340 118,315
    B Mollets 108,293 116,293 116,315 115,336 111,336 108,314
""".trimIndent().lines().filter { it.isNotBlank() }.map { it.split(" ", limit = 3) }

/** Courbe fermée passant par tous les points. */
private fun smooth(p: List<Offset>) = Path().apply {
    fun at(i: Int) = p[i.mod(p.size)]
    moveTo(p[0].x, p[0].y)
    p.indices.forEach { i ->
        val a = at(i) + (at(i + 1) - at(i - 1)) * .17f
        val b = at(i + 1) - (at(i + 2) - at(i)) * .17f
        cubicTo(a.x, a.y, b.x, b.y, at(i + 1).x, at(i + 1).y)
    }
    close()
}

private fun both(muscle: String?, points: String): List<Shape> {
    val half = points.split(" ").map { xy -> xy.split(",").let { Offset(it[0].toFloat(), it[1].toFloat()) } }
    return listOf(half, half.map { Offset(200 - it.x, it.y) }).map { Shape(muscle, smooth(it)) }
}

private fun view(side: String) = skin.flatMap { both(null, it) } + muscleShapes.filter { it[0] == side }.flatMap { both(it[1], it[2]) }
private val front by lazy { view("F") }
private val back by lazy { view("B") }

@Composable
private fun Body(shapes: List<Shape>, load: Map<String, Double>, max: Double, modifier: Modifier) {
    val skin = colorResource(R.color.body)
    val idle = colorResource(R.color.body_idle)
    val low = colorResource(R.color.body_low)
    val high = Accent
    Canvas(modifier.aspectRatio(.4f)) { withTransform({
        scale(size.height / 400, size.height / 400, Offset.Zero)
        translate(-20f, 0f)
    }) {
        drawOval(skin, Offset(85.5f, 9f), Size(29f, 38f))
        shapes.forEach { s ->
            val value = s.muscle?.let { load[it] } ?: 0.0
            drawPath(s.path, if (s.muscle == null) skin else if (value <= 0) idle else lerp(low, high, (value / max).toFloat()))
        }
    } }
}

/** Le corps de face et de dos : plus un muscle a travaillé, plus il est clair. */
@Composable
fun BodyMap(load: List<Pair<String, Double>>, modifier: Modifier = Modifier, height: Dp = 270.dp, legend: Boolean = true) {
    val max = load.maxOfOrNull { it.second } ?: 1.0
    val map = load.toMap()
    Column(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            contentDescription = if (load.isEmpty()) "Aucun muscle travaillé" else "Muscles travaillés : " + load.joinToString { it.first }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.height(height), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Body(front, map, max, Modifier)
            Body(back, map, max, Modifier)
        }
        if (legend) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val small = MaterialTheme.typography.labelSmall
            Text("Peu", style = small, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.width(90.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Brush.horizontalGradient(listOf(colorResource(R.color.body_low), Accent))))
            Text("Beaucoup", style = small, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Séries hebdomadaires par muscle généralement conseillées : 10 au moins, 20 au plus. */
private const val WEEKLY_GOAL = 10.0

private val mainMuscles = listOf("Pectoraux", "Dos", "Épaules", "Biceps", "Triceps", "Quadriceps", "Ischios", "Fessiers", "Mollets", "Abdos")

private fun half(sets: Double) = Math.round(sets * 2) / 2.0

/** Séries par muscle et par semaine, en moyenne ; ceux sous l'objectif sont repliés. */
@Composable
fun WeeklyMuscleCard(load: List<MuscleSets>) = AppCard {
    var all by rememberSaveable { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val support = colorResource(R.color.support)
    Text("Séries par muscle et par semaine", style = MaterialTheme.typography.titleMedium)
    Text("Moyenne sur un mois", style = MaterialTheme.typography.bodySmall, color = muted)
    BodyMap(load.map { it.muscle to it.total }, Modifier.padding(top = 12.dp))
    val (reached, below) = (load + (mainMuscles - load.map { it.muscle }.toSet()).map { MuscleSets(it, 0.0, 0.0) }).partition { half(it.total) >= WEEKLY_GOAL }
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        @Composable
        fun Key(color: Color, text: String) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
            Text(text, Modifier.padding(end = 10.dp), style = MaterialTheme.typography.labelMedium, color = muted)
        }
        Key(Accent, "Muscle visé")
        Key(support, "En soutien")
    }
    if (reached.isEmpty()) Text("Aucun muscle n'atteint 10 séries par semaine.", Modifier.padding(top = 10.dp), color = muted)
    (if (all) reached + below else reached).forEach { m ->
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(m.muscle, Modifier.width(96.dp), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                HalfBar(m, 0.0, support, Modifier.weight(1f))
                HalfBar(m, WEEKLY_GOAL, support, Modifier.weight(1f))
            }
            Text(formatWeight(half(m.total)), Modifier.width(44.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.labelLarge)
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 96.dp, end = 44.dp, top = 4.dp)) {
        val small = MaterialTheme.typography.labelSmall
        Text("0", Modifier.weight(1f), style = small, color = muted)
        Text("10", style = small, color = muted)
        Text("20", Modifier.weight(1f), textAlign = TextAlign.End, style = small, color = muted)
    }
    if (below.isNotEmpty()) SoftButton(if (all) "Réduire" else "Voir les ${below.size} autres muscles", Modifier.fillMaxWidth().padding(top = 10.dp)) { all = !all }
}

/** Dix séries de la barre à partir de [from] : le travail direct d'abord, le soutien à sa suite. */
@Composable
private fun HalfBar(m: MuscleSets, from: Double, support: Color, modifier: Modifier) = Box(modifier.height(10.dp).clip(RoundedCornerShape(4.dp)).background(FieldColor)) {
    fun part(sets: Double) = ((sets - from) / WEEKLY_GOAL).toFloat().coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth(part(m.total)).fillMaxHeight().background(support))
    Box(Modifier.fillMaxWidth(part(m.direct)).fillMaxHeight().background(Accent))
}

/** Récap des muscles : le corps, puis les séries par muscle. */
@Composable
fun MuscleCard(load: List<Pair<String, Double>>) = AppCard {
    Text("Muscles travaillés", style = MaterialTheme.typography.titleMedium)
    BodyMap(load, Modifier.padding(top = 12.dp))
    if (load.isEmpty()) {
        Text(
            "Rien sur cette période.", Modifier.fillMaxWidth().padding(top = 12.dp),
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return@AppCard
    }
    val max = load.first().second
    val total = load.sumOf { it.second }
    load.forEach { (muscle, sets) ->
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(muscle, Modifier.width(96.dp), style = MaterialTheme.typography.bodyMedium)
            Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(FieldColor)) {
                Box(Modifier.fillMaxWidth((sets / max).toFloat()).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Accent))
            }
            Text(formatWeight(sets), Modifier.width(44.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.labelLarge)
            Text(
                "${Math.round(sets / total * 100)} %", Modifier.width(48.dp), textAlign = TextAlign.End,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
