package com.example.salleuxtracker.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.pow

private fun WorkoutFull.date(zone: ZoneId): LocalDate = Instant.ofEpochMilli(workout.startedAt).atZone(zone).toLocalDate()

enum class Span(val label: String) { WEEK("Semaine"), MONTH("Mois"), ALL("Tout") }

data class Slice(val from: LocalDate, val to: LocalDate, val workouts: List<WorkoutFull>)

/**
 * Barres du graphique, dans l'ordre : les jours de la semaine ou du mois en cours, ou tout l'historique, par semaine
 * sur les six premiers mois puis par mois.
 */
fun slices(history: List<WorkoutFull>, span: Span, today: LocalDate, zone: ZoneId): List<Slice> {
    val first = history.minOfOrNull { it.date(zone) }?.coerceAtMost(today) ?: today
    val byWeek = ChronoUnit.WEEKS.between(monday(first), monday(today)) < 26
    val (start, end) = when (span) {
        Span.WEEK -> monday(today) to monday(today).plusDays(6)
        Span.MONTH -> today.withDayOfMonth(1) to today.withDayOfMonth(today.lengthOfMonth())
        Span.ALL -> (if (byWeek) monday(first) else first.withDayOfMonth(1)) to today
    }
    fun next(day: LocalDate) = if (span != Span.ALL) day.plusDays(1) else if (byWeek) day.plusWeeks(1) else day.plusMonths(1)
    val dated = history.map { it.date(zone) to it }
    return generateSequence(start, ::next).takeWhile { it <= end }.map { from ->
        val to = next(from).minusDays(1)
        Slice(from, to, dated.filter { it.first in from..to }.map { it.second })
    }.toList()
}

/** La semaine ou le mois d'avant, arrêté au même jour : une période entamée ne se compare pas à une période entière. */
fun previousSpan(history: List<WorkoutFull>, span: Span, today: LocalDate, zone: ZoneId): List<WorkoutFull> {
    val range = when (span) {
        Span.WEEK -> monday(today).minusWeeks(1)..today.minusWeeks(1)
        Span.MONTH -> today.withDayOfMonth(1).minusMonths(1)..today.minusMonths(1)
        Span.ALL -> return emptyList()
    }
    return history.filter { it.date(zone) in range }
}

/**
 * Indice de travail : durée, reps et volume à parts égales, chacun rapporté à la séance habituelle (médiane) de
 * l'utilisateur. Une séance habituelle vaut donc 100, et les séances s'additionnent.
 */
class WorkIndex(history: List<WorkoutFull>) {
    private val metrics = listOf(Metric.DURATION, Metric.REPS, Metric.VOLUME)
    private val usual = metrics.associateWith { m ->
        history.map { m.of(listOf(it)) }.filter { it > 0 }.sorted().let { it.getOrNull(it.size / 2) }
    }

    // Un chrono oublié ou une saisie erronée ne pèse pas plus de trois séances.
    fun of(workouts: List<WorkoutFull>): Double = workouts.sumOf { w ->
        metrics.sumOf { m -> usual[m]?.let { (m.of(listOf(w)) / it).coerceAtMost(3.0) } ?: 0.0 } / metrics.size * 100
    }
}

enum class Metric {
    VOLUME, DURATION, REPS;

    fun of(workouts: List<WorkoutFull>): Double = when (this) {
        VOLUME -> workouts.sumOf { it.volume }
        DURATION -> workouts.sumOf { it.durationMs }.toDouble()
        REPS -> workouts.sumOf { w -> w.exercises.filter { it.exercise.effort == Effort.REPS }.sumOf { e -> e.workSets.sumOf { it.reps ?: 0 } } }.toDouble()
    }
}

/** Évolution en %, ou null sans point de comparaison. */
fun change(before: Double, now: Double): Int? = if (before <= 0) null else Math.round((now - before) / before * 100).toInt()

/** Muscles qui aident sur les mouvements composés, déduits du nom de l'exercice. */
fun secondaryMuscles(exercise: Exercise): List<String> {
    val name = exercise.name.lowercase(Locale.FRENCH)
    fun has(vararg words: String) = words.any { it in name }
    if (has("scapulaire")) return emptyList()
    return when (exercise.muscle) {
        "Pectoraux" -> if (has("développé", "dips", "pompes")) listOf("Triceps", "Épaules") else emptyList()
        "Dos" -> when {
            has("soulevé", "rack pull", "lombaire", "superman") -> listOf("Ischios", "Fessiers")
            has("rowing", "tirage", "tractions") -> listOf("Biceps")
            else -> emptyList()
        }
        "Épaules" -> when {
            has("développé", "press", "pompes") -> listOf("Triceps")
            has("face pull", "oiseau", "arrière", "menton", "inversé") -> listOf("Dos")
            else -> emptyList()
        }
        "Biceps" -> if (has("marteau")) listOf("Avant-bras") else emptyList()
        "Triceps" -> if (has("dips", "pompes", "développé")) listOf("Pectoraux", "Épaules") else emptyList()
        "Quadriceps" -> if (has("squat", "fentes", "presse", "montées", "descente", "soulevé")) listOf("Fessiers") else emptyList()
        "Ischios" -> if (has("soulevé", "good morning")) listOf("Fessiers", "Dos") else emptyList()
        "Fessiers" -> when {
            has("squat", "fentes") -> listOf("Quadriceps")
            has("soulevé", "hip thrust", "pont fessier", "swing", "pull-through", "lombaire", "hyperextension") -> listOf("Ischios")
            else -> emptyList()
        }
        else -> emptyList()
    }
}

/** Séries où le muscle est visé ([direct]) et où il ne fait qu'aider ([support], comptées pour moitié). */
data class MuscleSets(val muscle: String, val direct: Double, val support: Double) {
    val total get() = direct + support
}

/** Séries par muscle, du plus au moins travaillé, pour des exercices et leur nombre de séries hors échauffement. */
fun musclesOf(work: List<Pair<Exercise, Int>>): List<MuscleSets> {
    val direct = mutableMapOf<String, Double>()
    val support = mutableMapOf<String, Double>()
    work.filter { (e, _) -> e.muscle != CARDIO && e.muscle != STRETCH }.forEach { (e, sets) ->
        direct.merge(e.muscle, sets.toDouble(), Double::plus)
        secondaryMuscles(e).forEach { support.merge(it, sets / 2.0, Double::plus) }
    }
    return (direct.keys + support.keys).map { MuscleSets(it, direct[it] ?: 0.0, support[it] ?: 0.0) }.filter { it.total > 0 }.sortedByDescending { it.total }
}

fun muscleSets(workouts: List<WorkoutFull>) = musclesOf(workouts.flatMap { it.exercises }.map { it.exercise to it.workSets.size })

/** Ce que prévoit une routine. */
fun muscleSets(routine: RoutineFull) = musclesOf(routine.items.map { e -> e.exercise to e.sets.count { it.type != SetType.WARMUP } })

fun muscleLoad(workouts: List<WorkoutFull>): List<Pair<String, Double>> = muscleSets(workouts).map { it.muscle to it.total }

private const val RECENT_DAYS = 28L

/** Séances des quatre dernières semaines. */
fun recentWorkouts(history: List<WorkoutFull>, today: LocalDate, zone: ZoneId): List<WorkoutFull> =
    history.filter { it.date(zone) in today.minusDays(RECENT_DAYS - 1)..today }

/** Semaines sur lesquelles faire une moyenne : quatre, ou moins si la première séance est plus récente. [history] non vide. */
fun recentWeeks(history: List<WorkoutFull>, today: LocalDate, zone: ZoneId): Double =
    (ChronoUnit.DAYS.between(history.minOf { it.date(zone) }, today) + 1).coerceIn(7, RECENT_DAYS) / 7.0

/** Séances d'une routine, de la plus ancienne à la plus récente ; une séance sans routine (importée) est reconnue à son nom. */
fun routineWorkouts(history: List<WorkoutFull>, routine: Routine): List<WorkoutFull> = history.filter {
    it.workout.routineId == routine.id || (it.workout.routineId == null && it.workout.name.trim().equals(routine.name.trim(), ignoreCase = true))
}.sortedBy { it.workout.startedAt }

/** Dernière séance et la précédente du même genre : même routine, ou même nom. [history] va du plus récent au plus ancien. */
fun lastComparison(history: List<WorkoutFull>): Pair<WorkoutFull, WorkoutFull>? {
    val last = history.firstOrNull() ?: return null
    val same = history.drop(1).firstOrNull {
        if (last.workout.routineId != null) it.workout.routineId == last.workout.routineId
        else last.workout.name != FREE_WORKOUT && it.workout.name == last.workout.name
    }
    return same?.let { last to it }
}

data class RecentRecord(val exercise: Exercise, val weight: Double, val reps: Int, val at: Long)

/** Derniers records : le meilleur de chaque exercice par séance. */
fun recentRecords(history: List<WorkoutFull>, count: Int = 5): List<RecentRecord> =
    history.asSequence().flatMap { w ->
        w.sortedExercises.mapNotNull { e ->
            e.workSets.filter { it.pr }.maxWithOrNull(compareBy({ oneRepMax(e.load(it), it.reps ?: 0) }, { it.reps ?: 0 }))
                ?.let { RecentRecord(e.exercise, e.load(it), it.reps ?: 0, w.workout.startedAt) }
        }
    }.take(count).toList()

/** Repères de poids total soulevé ; [of] complète « le poids… ». */
data class Milestone(val kg: Double, val name: String, val of: String)

val milestones = listOf(
    Milestone(70.0, "Lave-linge", "d'un lave-linge"),
    Milestone(500.0, "Piano à queue", "d'un piano à queue"),
    Milestone(1_000.0, "Petite voiture", "d'une petite voiture"),
    Milestone(6_000.0, "Éléphant d'Afrique", "d'un éléphant d'Afrique"),
    Milestone(12_000.0, "Bus", "d'un bus"),
    Milestone(56_000.0, "Char Leclerc", "d'un char Leclerc"),
    Milestone(150_000.0, "Baleine bleue", "d'une baleine bleue"),
    Milestone(780_000.0, "Fusée Ariane 5", "d'une fusée Ariane 5"),
    Milestone(10_100_000.0, "Tour Eiffel", "de la tour Eiffel"),
)

/** Les plus pratiqués en salle, dans l'ordre : sert tant que l'app ne connaît pas encore l'utilisateur. */
private val popular = listOf(
    "Développé couché", "Tirage vertical", "Squat", "Presse à cuisses", "Développé couché haltères", "Tirage horizontal",
    "Élévations latérales haltères", "Leg extension", "Soulevé de terre roumain", "Curl haltères", "Extension triceps corde",
    "Développé couché incliné haltères", "Leg curl assis", "Développé épaules haltères assis", "Tractions", "Hip thrust", "Écarté poulie haute vis-à-vis",
    "Curl marteau haltères", "Soulevé de terre", "Extension triceps poulie", "Pec deck", "Développé machine", "Rowing haltère unilatéral", "Rowing barre",
    "Développé militaire", "Face pull", "Curl barre", "Mollets debout", "Développé couché incliné", "Dips", "Leg curl allongé", "Curl poulie",
    "Développé épaules machine", "Élévations latérales poulie", "Rowing machine", "Fentes bulgares", "Hack squat", "Crunch poulie",
    "Fentes marchées", "Abduction machine", "Pec deck inversé", "Curl pupitre machine", "Mollets assis", "Skull crusher barre", "Planche",
    "Relevé de jambes", "Adduction machine", "Crunch", "Pompes", "Marche inclinée sur tapis", "Course sur tapis",
).withIndex().associate { (i, name) -> name to 1 - i / 60.0 }

/**
 * Exercices du plus au moins probable. Le score additionne : la pratique récente (moitié moins de poids tous les
 * 45 jours), les exercices déjà faits dans les mêmes séances que [current], la présence dans une routine, et la
 * popularité, renforcée pour le matériel préféré et les muscles de la séance. À score égal, l'ordre reçu est gardé.
 *
 * [current] : exercices déjà choisis, relégués à la fin. [replacing] : exercice à remplacer, ce qui favorise son muscle.
 */
fun rankExercises(
    exercises: List<Exercise>, history: List<WorkoutFull>, routines: List<RoutineFull>, now: Long,
    current: Set<Long> = emptySet(), replacing: Exercise? = null,
): List<Exercise> {
    val usage = mutableMapOf<Long, Double>()
    val together = mutableMapOf<Long, Double>()
    val equipment = mutableMapOf<String, Double>()
    history.forEach { w ->
        val weight = 0.5.pow((now - w.workout.startedAt).coerceAtLeast(0) / 86_400_000.0 / 45)
        val done = w.exercises.map { it.exercise }.distinctBy { it.id }
        val overlap = if (current.isEmpty()) 0.0 else done.count { it.id in current } / current.size.toDouble()
        done.forEach {
            usage.merge(it.id, weight, Double::plus)
            together.merge(it.id, weight * overlap, Double::plus)
            equipment.merge(it.equipment, weight, Double::plus)
        }
    }
    val total = equipment.values.sum()
    val planned = routines.flatMap { r -> r.items.map { it.item.exerciseId }.distinct() }.groupingBy { it }.eachCount()
    val muscles = exercises.filter { it.id in current }.groupingBy { it.muscle }.eachCount()
    fun score(e: Exercise): Double {
        val taste = if (total > 0) (equipment[e.equipment] ?: 0.0) / total else 0.0
        val focus = if (current.isEmpty()) 0.0 else (muscles[e.muscle] ?: 0) / current.size.toDouble()
        // Un exercice créé par l'utilisateur est là pour servir.
        val base = if (e.custom) 1.0 else popular[e.name] ?: 0.05
        return 2 * (usage[e.id] ?: 0.0) + 4 * (together[e.id] ?: 0.0) + 0.5 * (planned[e.id] ?: 0) + base * (1 + taste + focus) +
            (if (e.muscle == replacing?.muscle) 1_000 else 0) - (if (e.id in current) 10_000 else 0)
    }
    return exercises.map { it to score(it) }.sortedByDescending { it.second }.map { it.first }
}
