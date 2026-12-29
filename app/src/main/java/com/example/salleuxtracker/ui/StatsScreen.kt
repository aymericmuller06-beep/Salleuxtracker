package com.example.salleuxtracker.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.Lift
import com.example.salleuxtracker.data.Metric
import com.example.salleuxtracker.data.Period
import com.example.salleuxtracker.data.RecentRecord
import com.example.salleuxtracker.data.Slice
import com.example.salleuxtracker.data.WorkoutFull
import com.example.salleuxtracker.data.change
import com.example.salleuxtracker.data.formatSet
import com.example.salleuxtracker.data.formatWeight
import com.example.salleuxtracker.data.milestones
import com.example.salleuxtracker.data.muscleLoad
import com.example.salleuxtracker.data.recentRecords
import com.example.salleuxtracker.data.slices
import com.example.salleuxtracker.data.topLifts
import com.example.salleuxtracker.data.weekStreak
import com.example.salleuxtracker.data.weeks
import com.example.salleuxtracker.ui.theme.Accent
import com.example.salleuxtracker.ui.theme.CardColor
import com.example.salleuxtracker.ui.theme.Gold
import com.example.salleuxtracker.ui.theme.OnPrimary
import com.example.salleuxtracker.ui.theme.Primary
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Page d'accueil : tout ce qui donne envie d'y retourner. */
@Composable
fun StatsScreen(vm: GymViewModel, onTrain: () -> Unit, onResume: () -> Unit, onCalendar: () -> Unit, onExercise: (Long) -> Unit) {
    val name by vm.name.collectAsStateWithLifecycle()
    val active by vm.active.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    if (name == null) NameDialog("Comment tu t'appelles ?", "C'est moi", onDismiss = { vm.setName("") }, label = "Prénom", dismiss = "Plus tard", onConfirm = vm::setName)
    val history by vm.history.collectAsStateWithLifecycle()
    var period by rememberSaveable { mutableStateOf(Period.MONTH) }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    Screen("", glow = false) { padding -> BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        // Le premier écran est réservé à l'accueil ; les stats commencent juste dessous.
        val firstScreen = maxOf(maxHeight - 8.dp, 440.dp)
        LazyColumn(
            Modifier.fillMaxSize(), list,
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(Modifier.fillMaxWidth().height(firstScreen), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    Welcome(name.orEmpty(), history, today, zone, active != null, Modifier.weight(1f), if (active == null) onTrain else onResume)
                    WeekStrip(history, onCalendar)
                    Row(
                        Modifier.align(Alignment.CenterHorizontally).clip(CircleShape).clickable { scope.launch { list.animateScrollToItem(1) } }.padding(16.dp, 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Voir les stats", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        AppIcon(R.drawable.ic_next, null, Modifier.size(18.dp).rotate(90f), MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (history.isEmpty()) {
                item { AppCard { Text("Volume, records, muscles travaillés : ta première séance allume cette page.") } }
                item { AppCard { BodyMap(emptyList()) } }
                return@LazyColumn
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Period.entries.forEach { FilterChip(it == period, { period = it }, { Text(it.label) }) }
                }
            }
            item { TrendCard(history, period, today, zone) }
            item {
                val load = remember(history, period, today) { muscleLoad(slices(history, period, today, zone).flatMap { it.workouts }) }
                MuscleCard(load, forgotten = period != Period.WEEK)
            }
            item { LifetimeCard(history) }
            item {
                val lifts = remember(history) { topLifts(history) }
                if (lifts.isNotEmpty()) LiftsCard(lifts, onExercise)
            }
            item {
                val records = remember(history) { recentRecords(history) }
                if (records.isNotEmpty()) RecordsCard(records, onExercise)
            }
        }
    } }
}

private fun daysAgo(days: Long) = when (days) {
    0L -> "aujourd'hui"
    1L -> "hier"
    else -> "il y a $days jours"
}

@Composable
private fun Welcome(
    name: String, history: List<WorkoutFull>, today: LocalDate, zone: ZoneId, running: Boolean, modifier: Modifier, onStart: () -> Unit,
) = Column(modifier.fillMaxWidth()) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Spacer(Modifier.weight(1f))
    Text(if (name.isEmpty()) "Bienvenue" else "Bienvenue,", style = MaterialTheme.typography.headlineSmall, color = soft)
    if (name.isNotEmpty()) Text(name, style = MaterialTheme.typography.displayMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    val last = history.firstOrNull()?.workout
    Text(
        when {
            running -> "Ta séance est en cours."
            last == null -> "Prêt pour ta première séance ?"
            else -> {
                val day = Instant.ofEpochMilli(last.startedAt).atZone(zone).toLocalDate()
                "Dernière séance : ${last.name}, ${daysAgo(ChronoUnit.DAYS.between(day, today).coerceAtLeast(0))}."
            }
        },
        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge, color = soft, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.weight(1f))
    PrimaryButton(if (running) "Reprendre la séance" else "Lancer une séance", Modifier.fillMaxWidth(), R.drawable.ic_play, onClick = onStart)
}

private fun plural(count: Int, word: String) = "$count $word${if (count > 1) "s" else ""}"

/** Les sept jours de la semaine, cochés quand il y a eu une séance ; ouvre le calendrier. */
@Composable
private fun WeekStrip(history: List<WorkoutFull>, onCalendar: () -> Unit) = Column(
    Modifier.clip(MaterialTheme.shapes.medium).clickable(history.isNotEmpty(), "Ouvrir le calendrier", onClick = onCalendar).padding(vertical = 4.dp),
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val week = weeks(history, today, zone, 1).single()
    val streak = weekStreak(history.map { it.workout.startedAt }, today, zone)
    val trained = history.map { Instant.ofEpochMilli(it.workout.startedAt).atZone(zone).toLocalDate() }.toSet()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf("L", "M", "M", "J", "V", "S", "D").forEachIndexed { i, letter ->
            val day = week.monday.plusDays(i.toLong())
            val done = day in trained
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(letter, style = MaterialTheme.typography.labelMedium, color = if (day == today) Accent else MaterialTheme.colorScheme.onSurfaceVariant)
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(if (done) Primary else CardColor)
                        .then(if (day == today) Modifier.border(2.dp, Accent, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) AppIcon(R.drawable.ic_check, "Séance faite", Modifier.size(20.dp), OnPrimary)
                    else Text("${day.dayOfMonth}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (history.isNotEmpty()) {
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (streak > 0) {
                AppIcon(R.drawable.ic_fire, null, Modifier.size(20.dp), Gold)
                Text(if (streak == 1) "1 semaine active" else "$streak semaines d'affilée", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge)
            }
            Text(
                "${plural(week.workouts, "séance")} cette semaine", Modifier.weight(1f).padding(start = if (streak > 0) 12.dp else 0.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            AppIcon(R.drawable.ic_next, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun format(metric: Metric, value: Double) = when (metric) {
    Metric.VOLUME -> formatVolume(value)
    Metric.DURATION -> formatDuration(value.toLong())
    Metric.SETS, Metric.REPS -> "%,d".format(Locale.FRANCE, Math.round(value))
}

private val dayFormat = DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH)
private fun label(slice: Slice) =
    if (slice.from == slice.to) "Le ${dayFormat.format(slice.from)}" else "${dayFormat.format(slice.from)} – ${dayFormat.format(slice.to)}"

/** Total de la période comparé à la précédente ; toucher une barre affiche sa valeur. */
@Composable
private fun TrendCard(history: List<WorkoutFull>, period: Period, today: LocalDate, zone: ZoneId) = HeroCard {
    var metric by rememberSaveable { mutableStateOf(Metric.VOLUME) }
    var picked by rememberSaveable(period) { mutableIntStateOf(-1) }
    val bars = remember(history, period, today) { slices(history, period, today, zone) }
    val before = remember(history, period, today) { slices(history, period, today.minusDays(period.span.toLong()), zone).flatMap { it.workouts } }
    val now = bars.flatMap { it.workouts }
    val values = bars.map { metric.of(it.workouts) }
    val total = values.sum()
    val slice = bars.getOrNull(picked)
    val soft = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .8f)
    // Le chiffre défile jusqu'à sa valeur.
    val shown by animateFloatAsState((if (slice == null) total else values[picked]).toFloat(), tween(700), label = "total")

    Text(slice?.let(::label) ?: "${metric.label} · ${period.label}", style = MaterialTheme.typography.bodyMedium, color = soft)
    Text(format(metric, shown.toDouble()), style = MaterialTheme.typography.displaySmall)
    val trend = change(metric.of(before), total)
    Text(
        when {
            slice != null -> plural(slice.workouts.size, "séance")
            trend == null -> plural(now.size, "séance")
            else -> "${plural(now.size, "séance")} · ${if (trend >= 0) "▲ +" else "▼ "}$trend % vs période précédente"
        },
        style = MaterialTheme.typography.bodyMedium, color = if (slice == null && (trend ?: 0) > 0) Accent else soft,
    )
    val max = values.max().coerceAtLeast(1.0)
    Row(Modifier.fillMaxWidth().height(130.dp).padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        bars.forEachIndexed { i, bar ->
            val height by animateFloatAsState((values[i] / max).toFloat().coerceAtLeast(.03f), tween(600), label = "barre")
            Column(
                Modifier.weight(1f).fillMaxHeight().clickable { picked = if (picked == i) -1 else i }
                    .semantics { contentDescription = "${label(bar)} : ${format(metric, values[i])}" },
                verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val on = values[i] > 0 && (picked == -1 || picked == i)
                Box(
                    Modifier.fillMaxWidth(.8f).fillMaxHeight(height).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(if (on) Accent else OnPrimary.copy(alpha = .2f)),
                )
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(dayFormat.format(bars.first().from), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = soft)
        Text("Aujourd'hui", style = MaterialTheme.typography.labelSmall, color = soft)
    }
    Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Metric.entries.forEach { FilterChip(it == metric, { metric = it }, { Text(it.label) }) }
    }
}

/** Depuis le début : poids total soulevé, comparé à des objets de plus en plus lourds. */
@Composable
private fun LifetimeCard(history: List<WorkoutFull>) = AppCard {
    val total = remember(history) { history.sumOf { it.volume } }
    val reached = milestones.lastOrNull { it.kg <= total }
    val next = milestones.firstOrNull { it.kg > total }
    Text("Depuis le début, tu as soulevé", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(formatVolume(total), style = MaterialTheme.typography.headlineLarge, color = Accent)
    if (reached != null) {
        val times = (total / reached.kg).toInt()
        Text(if (times < 2) "Plus que le poids ${reached.of} !" else "$times fois le poids ${reached.of} !", style = MaterialTheme.typography.titleMedium)
    }
    if (next != null) {
        val progress by animateFloatAsState((total / next.kg).toFloat(), tween(900), label = "palier")
        Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            Box(Modifier.fillMaxWidth(progress).height(8.dp).clip(CircleShape).background(Accent))
        }
        Text(
            "Prochain palier : ${next.name}, ${formatVolume(next.kg)}", Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Stat("Séances", "${history.size}", Modifier.weight(1f))
        Stat("Temps", formatDuration(history.sumOf { it.durationMs }), Modifier.weight(1f))
        Stat("Records", "${history.sumOf { w -> w.doneSets.count { it.pr } }}", Modifier.weight(1f))
    }
}

@Composable
private fun LiftsCard(lifts: List<Lift>, onExercise: (Long) -> Unit) = AppCard {
    Text("Ta force", style = MaterialTheme.typography.titleMedium)
    Text("1RM estimé, depuis ta première séance", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    lifts.forEach { lift ->
        Row(
            Modifier.fillMaxWidth().clickable { onExercise(lift.exercise.id) }.padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            ExerciseThumb(lift.exercise, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Text(lift.exercise.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val gain = change(lift.points.first(), lift.points.last()) ?: 0
                Text(
                    "${formatWeight(Math.round(lift.points.last() * 2) / 2.0)} kg · ${if (gain >= 0) "+" else ""}$gain %",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Sparkline(lift.points.takeLast(20), Modifier.width(84.dp).height(36.dp))
        }
    }
}

@Composable
private fun Sparkline(values: List<Double>, modifier: Modifier) {
    val line = Accent
    val card = CardColor
    Canvas(modifier) {
        val low = values.min()
        val range = values.max() - low
        val pad = 5.dp.toPx()
        fun at(i: Int) = Offset(
            pad + i * (size.width - 2 * pad) / values.lastIndex,
            if (range == 0.0) size.height / 2 else pad + ((size.height - 2 * pad) * (1 - (values[i] - low) / range)).toFloat(),
        )
        val path = Path().apply { values.indices.forEach { i -> at(i).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
        drawPath(path, line, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(card, 6.dp.toPx(), at(values.lastIndex))
        drawCircle(line, 4.dp.toPx(), at(values.lastIndex))
    }
}

@Composable
private fun RecordsCard(records: List<RecentRecord>, onExercise: (Long) -> Unit) = AppCard {
    Text("Derniers records", style = MaterialTheme.typography.titleMedium)
    records.forEach { r ->
        Row(
            Modifier.fillMaxWidth().clickable { onExercise(r.exercise.id) }.padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(R.drawable.ic_trophy, null, tint = Gold)
            Column(Modifier.weight(1f)) {
                Text(r.exercise.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatDate(r.at, "d MMMM"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(formatSet(r.weight, r.reps), style = MaterialTheme.typography.titleSmall)
        }
    }
}
