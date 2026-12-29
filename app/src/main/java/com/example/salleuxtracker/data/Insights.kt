package com.example.salleuxtracker.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.pow

private fun WorkoutFull.date(zone: ZoneId): LocalDate = Instant.ofEpochMilli(workout.startedAt).atZone(zone).toLocalDate()

/** Période glissante qui finit aujourd'hui, découpée en [bars] tranches de [days] jours. */
enum class Period(val label: String, val bars: Int, val days: Int) {
    WEEK("7 jours", 7, 1), MONTH("30 jours", 10, 3), QUARTER("3 mois", 13, 7), YEAR("1 an", 13, 28);

    val span get() = bars * days
}

data class Slice(val from: LocalDate, val to: LocalDate, val workouts: List<WorkoutFull>)

/** Tranches de la période, de la plus ancienne à la plus récente. */
fun slices(history: List<WorkoutFull>, period: Period, today: LocalDate, zone: ZoneId): List<Slice> {
    val start = today.minusDays(period.span - 1L)
    val byIndex = history.groupBy { Math.floorDiv(ChronoUnit.DAYS.between(start, it.date(zone)), period.days.toLong()).toInt() }
    return List(period.bars) { i ->
        val from = start.plusDays(i * period.days.toLong())
        Slice(from, from.plusDays(period.days - 1L), byIndex[i].orEmpty())
    }
}

enum class Metric(val label: String) {
    VOLUME("Volume"), DURATION("Durée"), SETS("Séries"), REPS("Reps");

    fun of(workouts: List<WorkoutFull>): Double = when (this) {
        VOLUME -> workouts.sumOf { it.volume }
        DURATION -> workouts.sumOf { it.durationMs }.toDouble()
        SETS -> workouts.sumOf { w -> w.exercises.sumOf { it.workSets.size } }.toDouble()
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

/** Séries par muscle, du plus au moins travaillé ; un muscle secondaire compte pour une demi-série. */
fun muscleLoad(workouts: List<WorkoutFull>): List<Pair<String, Double>> {
    val load = mutableMapOf<String, Double>()
    workouts.flatMap { it.exercises }.filter { it.exercise.muscle != CARDIO && it.exercise.muscle != STRETCH }.forEach { e ->
        val sets = e.workSets.size.toDouble()
        load.merge(e.exercise.muscle, sets, Double::plus)
        secondaryMuscles(e.exercise).forEach { load.merge(it, sets / 2, Double::plus) }
    }
    return load.toList().filter { it.second > 0 }.sortedByDescending { it.second }
}

/** Progression du 1RM estimé (kilos réels) sur un exercice, séance après séance. */
data class Lift(val exercise: Exercise, val points: List<Double>)

/** Les exercices chargés les plus pratiqués, avec au moins deux séances. [history] va du plus récent au plus ancien. */
fun topLifts(history: List<WorkoutFull>, count: Int = 3): List<Lift> =
    history.asReversed().flatMap { it.exercises }.filter { it.exercise.effort == Effort.REPS }.groupBy { it.exercise.id }.values
        .map { list -> Lift(list.first().exercise, list.map { e -> e.workSets.maxOfOrNull { oneRepMax(e.load(it), it.reps ?: 0) } ?: 0.0 }.filter { it > 0 }) }
        .filter { it.points.size >= 2 }.sortedByDescending { it.points.size }.take(count)

data class RecentRecord(val exercise: Exercise, val weight: Double, val reps: Int, val at: Long)

/** Derniers records : le meilleur de chaque exercice par séance. */
fun recentRecords(history: List<WorkoutFull>, count: Int = 5): List<RecentRecord> =
    history.asSequence().flatMap { w ->
        w.sortedExercises.mapNotNull { e ->
            e.workSets.filter { it.pr }.maxByOrNull { oneRepMax(e.load(it), it.reps ?: 0) }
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
