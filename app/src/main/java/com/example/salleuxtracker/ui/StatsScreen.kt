package com.example.salleuxtracker.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.Metric
import com.example.salleuxtracker.data.RecentRecord
import com.example.salleuxtracker.data.Slice
import com.example.salleuxtracker.data.Span
import com.example.salleuxtracker.data.WorkIndex
import com.example.salleuxtracker.data.WorkoutFull
import com.example.salleuxtracker.data.change
import com.example.salleuxtracker.data.formatSet
import com.example.salleuxtracker.data.lastComparison
import com.example.salleuxtracker.data.milestones
import com.example.salleuxtracker.data.muscleSets
import com.example.salleuxtracker.data.previousSpan
import com.example.salleuxtracker.data.recentRecords
import com.example.salleuxtracker.data.recentWeeks
import com.example.salleuxtracker.data.recentWorkouts
import com.example.salleuxtracker.data.slices
import com.example.salleuxtracker.data.weekStreak
import com.example.salleuxtracker.data.weeks
import com.example.salleuxtracker.ui.theme.Accent
import com.example.salleuxtracker.ui.theme.CardColor
import com.example.salleuxtracker.ui.theme.Gold
import com.example.salleuxtracker.ui.theme.OnPrimary
import com.example.salleuxtracker.ui.theme.Primary
import com.example.salleuxtracker.ui.theme.RecordColor
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.launch

/** Page d'accueil : l'accueil, puis de quoi ajuster les prochaines séances. */
@Composable
fun StatsScreen(vm: GymViewModel, onTrain: () -> Unit, onResume: () -> Unit, onCalendar: () -> Unit, onExercise: (Long) -> Unit) {
    val name by vm.name.collectAsStateWithLifecycle()
    val active by vm.active.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    if (name == null) NameDialog("Comment tu t'appelles ?", "C'est moi", onDismiss = { vm.setName("") }, label = "Prénom", dismiss = "Plus tard", onConfirm = vm::setName)
    val history by vm.history.collectAsStateWithLifecycle()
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
            item { WorkCard(history, today, zone) }
            lastComparison(history)?.let { (last, before) -> item { ComparisonCard(last, before) } }
            item {
                val load = remember(history, today) {
                    val weeks = recentWeeks(history, today, zone)
                    muscleSets(recentWorkouts(history, today, zone)).map { it.copy(direct = it.direct / weeks, support = it.support / weeks) }
                }
                WeeklyMuscleCard(load)
            }
            item {
                val records = remember(history) { recentRecords(history) }
                if (records.isNotEmpty()) RecordsCard(records, onExercise)
            }
            item { YearCard(history, today, zone) }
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
    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        HomeBackground(history, Modifier.matchParentSize())
        Column {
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
        }
    }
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
    if (streak > 0) {
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(R.drawable.ic_fire, null, Modifier.size(20.dp), Gold)
            Text(if (streak == 1) "1 semaine active" else "$streak semaines d'affilée", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge)
        }
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH)
private fun label(slice: Slice) =
    if (slice.from == slice.to) "Le ${dayFormat.format(slice.from)}" else "${dayFormat.format(slice.from)} – ${dayFormat.format(slice.to)}"

private fun signed(percent: Int) = when {
    percent > 0 -> "▲ +$percent %"
    percent < 0 -> "▼ $percent %"
    else -> "= stable"
}

@Composable
private fun Kpi(label: String, value: String, detail: String, color: Color, modifier: Modifier) = Column(modifier) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.titleMedium)
    Text(detail, style = MaterialTheme.typography.labelMedium, color = color)
}

/** Dernière séance, face à la même la fois d'avant. */
@Composable
private fun ComparisonCard(last: WorkoutFull, before: WorkoutFull) = AppCard {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    fun density(w: WorkoutFull) = if (w.durationMs < 60_000) 0.0 else w.volume / (w.durationMs / 60_000.0)
    @Composable
    fun Cell(label: String, value: String, change: Int?) = Kpi(
        label, value, change?.let(::signed).orEmpty(),
        when { change == null || change == 0 -> muted; change > 0 -> Accent; else -> Gold }, Modifier.weight(1f),
    )
    Text("${last.workout.name} : ta dernière séance", style = MaterialTheme.typography.titleMedium)
    Text("Face à celle du ${formatDate(before.workout.startedAt, "d MMMM").lowercase(Locale.FRENCH)}", style = MaterialTheme.typography.bodySmall, color = muted)
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Cell("Volume", formatVolume(last.volume), change(before.volume, last.volume))
        Cell("Reps", "${Metric.REPS.of(listOf(last)).toInt()}", change(Metric.REPS.of(listOf(before)), Metric.REPS.of(listOf(last))))
        Cell("Densité", "${Math.round(density(last))} kg/min", change(density(before), density(last)))
    }
}

/** Barres d'un indice de travail ; toucher une barre la choisit, la retoucher annule (-1). */
@Composable
fun IndexBars(values: List<Double>, labels: List<String>, picked: Int, gap: Dp, onPick: (Int) -> Unit) {
    val max = values.max().coerceAtLeast(1.0)
    Row(Modifier.fillMaxWidth().height(140.dp).padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
        values.forEachIndexed { i, value ->
            val height by animateFloatAsState((value / max).toFloat().coerceAtLeast(.03f), tween(600), label = "barre")
            Box(
                Modifier.weight(1f).fillMaxHeight().clickable { onPick(if (picked == i) -1 else i) }
                    .semantics { contentDescription = "${labels[i]} : ${Math.round(value)}" },
                contentAlignment = Alignment.BottomCenter,
            ) {
                val on = value > 0 && (picked == -1 || picked == i)
                Box(
                    Modifier.fillMaxWidth().fillMaxHeight(height).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(if (on) Accent else OnPrimary.copy(alpha = .2f)),
                )
            }
        }
    }
}

/** Les trois composantes de l'indice. */
@Composable
private fun WorkStats(workouts: List<WorkoutFull>) = Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Stat("Durée", formatDuration(Metric.DURATION.of(workouts).toLong()), Modifier.weight(1f))
    Stat("Reps", "%,d".format(Locale.FRANCE, Metric.REPS.of(workouts).toInt()), Modifier.weight(1f))
    Stat("Volume", formatVolume(Metric.VOLUME.of(workouts)), Modifier.weight(1.2f))
}

private const val ROUTINE_SESSIONS = 12

/** Indice de travail des dernières séances d'une routine, une barre par séance. [workouts] va de la plus ancienne à la plus récente. */
@Composable
fun RoutineWorkCard(workouts: List<WorkoutFull>) = HeroCard {
    val soft = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .8f)
    Text("Indice de travail", style = MaterialTheme.typography.titleMedium)
    if (workouts.isEmpty()) {
        Text("Le suivi commencera après ta première séance avec cette routine.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = soft)
        return@HeroCard
    }
    Text("100 = niveau moyen de cette routine", style = MaterialTheme.typography.bodySmall, color = soft)
    val all = remember(workouts) { WorkIndex(workouts).let { index -> workouts.map { index.of(listOf(it)) } } }
    val shown = workouts.takeLast(ROUTINE_SESSIONS)
    val values = all.takeLast(ROUTINE_SESSIONS)
    var picked by rememberSaveable(workouts.size) { mutableIntStateOf(-1) }
    val at = if (picked == -1) shown.lastIndex else picked
    val before = all.getOrNull(all.size - shown.size + at - 1)
    val trend = before?.let { change(it, values[at]) }
    Text("${Math.round(values[at])}", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.displaySmall)
    Text(
        formatDate(shown[at].workout.startedAt, "d MMMM") + (trend?.let { " · ${signed(it)} vs la fois d'avant" }).orEmpty(),
        style = MaterialTheme.typography.bodyMedium, color = if ((trend ?: 0) > 0) Accent else soft,
    )
    if (shown.size > 1) IndexBars(values, shown.map { formatDate(it.workout.startedAt, "d MMMM") }, picked, 6.dp) { picked = it }
    WorkStats(listOf(shown[at]))
}

private const val DAYS = "LMMJVSD"

/** Indice de travail de la semaine, du mois ou depuis le début ; toucher une barre affiche son détail. */
@Composable
private fun WorkCard(history: List<WorkoutFull>, today: LocalDate, zone: ZoneId) = HeroCard {
    var span by rememberSaveable { mutableStateOf(Span.WEEK) }
    var picked by rememberSaveable(span) { mutableIntStateOf(-1) }
    val index = remember(history) { WorkIndex(history) }
    val bars = remember(history, span, today) { slices(history, span, today, zone) }
    val before = remember(history, span, today) { previousSpan(history, span, today, zone) }
    val values = remember(bars, index) { bars.map { index.of(it.workouts) } }
    val slice = bars.getOrNull(picked)
    val shownWorkouts = slice?.workouts ?: bars.flatMap { it.workouts }
    val total = values.sum()
    val soft = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .8f)
    // Le chiffre défile jusqu'à sa valeur.
    val shown by animateFloatAsState((if (slice == null) total else values[picked]).toFloat(), tween(700), label = "indice")

    Text("Indice de travail", style = MaterialTheme.typography.titleMedium)
    Text("100 = niveau de séance moyen pour un jour", style = MaterialTheme.typography.bodySmall, color = soft)
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Span.entries.forEach { FilterChip(it == span, { span = it }, { Text(it.label) }) }
    }
    Text("${Math.round(shown)}", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.displaySmall)
    val trend = change(index.of(before), total)
    Text(
        when {
            slice != null -> label(slice)
            span == Span.ALL -> "soit ${Math.round(total / (ChronoUnit.DAYS.between(bars.first().from, today) / 7 + 1))} par semaine en moyenne"
            trend == null -> if (span == Span.WEEK) "cette semaine" else "ce mois-ci"
            else -> signed(trend) + if (span == Span.WEEK) " vs la semaine dernière au même jour" else " vs le mois dernier au même jour"
        },
        style = MaterialTheme.typography.bodyMedium, color = if (slice == null && (trend ?: 0) > 0) Accent else soft,
    )
    val gap = if (bars.size > 14) 2.dp else 6.dp
    IndexBars(values, bars.map(::label), picked, gap) { picked = it }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
        val small = MaterialTheme.typography.labelSmall
        if (span == Span.WEEK) bars.forEachIndexed { i, bar ->
            Text("${DAYS[i]}", Modifier.weight(1f), textAlign = TextAlign.Center, style = small, color = if (bar.from == today) Accent else soft)
        } else {
            Text(dayFormat.format(bars.first().from), Modifier.weight(1f), style = small, color = soft)
            Text(if (span == Span.ALL) "Aujourd'hui" else dayFormat.format(bars.last().to), style = small, color = soft)
        }
    }
    WorkStats(shownWorkouts)
}

/** Bilan de l'année : poids total soulevé, comparé à des objets de plus en plus lourds. */
@Composable
private fun YearCard(all: List<WorkoutFull>, today: LocalDate, zone: ZoneId) = AppCard {
    val history = remember(all, today.year) { all.filter { Instant.ofEpochMilli(it.workout.startedAt).atZone(zone).year == today.year } }
    Text("Depuis le début de l'année, tu as soulevé", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val total = remember(history) { history.sumOf { it.volume } }
    val reached = milestones.lastOrNull { it.kg <= total }
    val next = milestones.firstOrNull { it.kg > total }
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
private fun RecordsCard(records: List<RecentRecord>, onExercise: (Long) -> Unit) = AppCard {
    Text("Derniers records", style = MaterialTheme.typography.titleMedium)
    records.forEach { r ->
        Row(
            Modifier.fillMaxWidth().clickable { onExercise(r.exercise.id) }.padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(R.drawable.ic_crown, null, tint = RecordColor)
            Column(Modifier.weight(1f)) {
                Text(r.exercise.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatDate(r.at, "d MMMM"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(r.exercise.formatSet(r.weight, r.reps), style = MaterialTheme.typography.titleSmall)
        }
    }
}
