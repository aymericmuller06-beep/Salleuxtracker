package com.example.salleuxtracker.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** 1RM estimé (formule d'Epley). */
fun oneRepMax(weight: Double, reps: Int): Double = when {
    reps <= 0 -> 0.0
    reps == 1 -> weight
    else -> weight * (1 + reps / 30.0)
}

/** Poids à afficher sur une poulie [to] pour le même effort que [weight] sur une poulie [from], au quart de kilo près. */
fun convertLoad(weight: Double, from: Double, to: Double): Double =
    if (from == to) weight else Math.round(weight * from / to * 4) / 4.0

data class Suggestion(val weight: Double?, val reps: Int?)

/**
 * Valeurs proposées pour une série vide : l'objectif de la routine, sinon la même série de la dernière
 * séance, sinon la série validée juste avant. Toujours en poids affiché ; [factor] est celui de la poulie.
 */
fun suggestion(index: Int, sets: List<WorkoutSet>, previous: List<WorkoutSet>, factor: Double = 1.0): Suggestion {
    val set = sets[index]
    val last = previous.getOrNull(index)
    val before = sets.getOrNull(index - 1)?.takeIf { it.done }
    return Suggestion(
        weight = set.targetWeight?.let { convertLoad(it, 1.0, factor) } ?: last?.weight ?: before?.weight,
        reps = set.targetReps ?: last?.reps ?: before?.reps,
    )
}

/** Ce qui fait le record : la charge, ou le nombre de reps (la durée pour un exercice au temps). */
enum class RecordKind { WEIGHT, REPS }

private fun WorkoutExerciseFull.toRecord(s: WorkoutSet) = (s.reps ?: 0).let { reps ->
    Record(exercise.id, load(s), oneRepMax(load(s), reps), if (load(s) == 0.0) reps else 0, reps)
}

private fun Record.max(o: Record) =
    Record(exerciseId, maxOf(weight, o.weight), maxOf(oneRm, o.oneRm), maxOf(bare, o.bare), maxOf(longest, o.longest))

private fun Exercise.recordKind(new: Record, best: Record): RecordKind? {
    // D'une poulie à l'autre, l'arrondi du poids affiché ne doit pas passer pour un record.
    val margin = if (equipment == PULLEY) 1.01 else 1.0
    return when {
        effort == Effort.TIMER || muscle == STRETCH -> null
        effort != Effort.REPS -> RecordKind.REPS.takeIf { best.longest in 1..<new.longest }
        new.weight > best.weight * margin + 1e-6 -> RecordKind.WEIGHT
        new.weight > 0 -> RecordKind.REPS.takeIf { new.oneRm > best.oneRm * margin + 1e-6 }
        // Sans charge, les reps ne se comparent que si l'exercice n'a jamais été lesté.
        else -> RecordKind.REPS.takeIf { best.weight == 0.0 && best.bare in 1..<new.bare }
    }
}

/**
 * Séries validées, hors échauffement, qui battent la charge max, le 1RM estimé ou, sans charge, les reps ou la durée,
 * y compris ceux établis plus tôt dans la séance. Un exercice sans historique n'a pas de record à battre.
 */
fun findRecords(workout: WorkoutFull, records: List<Record>): Map<Long, RecordKind> {
    val best = records.associateBy { it.exerciseId }.toMutableMap()
    val result = mutableMapOf<Long, RecordKind>()
    workout.sortedExercises.forEach { e ->
        e.workSets.filter { (it.reps ?: 0) > 0 }.forEach { s ->
            val record = best[e.exercise.id] ?: return@forEach
            val new = e.toRecord(s)
            e.exercise.recordKind(new, record)?.let {
                result[s.id] = it
                best[e.exercise.id] = record.max(new)
            }
        }
    }
    return result
}

/** Records de tout l'historique, donné du plus ancien au plus récent : séries concernées, par séance. */
fun allRecords(workouts: List<WorkoutFull>): Map<Long, Map<Long, RecordKind>> {
    val best = mutableMapOf<Long, Record>()
    return workouts.associate { w ->
        val found = findRecords(w, best.values.toList())
        w.exercises.forEach { e ->
            e.workSets.filter { (it.reps ?: 0) > 0 }.forEach { s -> best.merge(e.exercise.id, e.toRecord(s), Record::max) }
        }
        w.workout.id to found
    }
}

data class ExerciseSession(val workoutId: Long, val startedAt: Long, val sets: List<LoggedSet>) {
    val bestWeight = sets.maxOf { it.weight ?: 0.0 }
    val bestReps = sets.maxOf { it.reps ?: 0 }
    val best1rm = sets.maxOf { oneRepMax(it.weight ?: 0.0, it.reps ?: 0) }
}

/** Regroupe par séance, dans l'ordre chronologique. */
fun List<LoggedSet>.toSessions() =
    groupBy { it.workoutId }.map { (id, sets) -> ExerciseSession(id, sets.first().startedAt, sets) }

internal fun monday(date: LocalDate) = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

data class Week(val monday: LocalDate, val workouts: Int, val volume: Double, val durationMs: Long, val sets: Int)

/** Les [count] dernières semaines, de la plus ancienne à la semaine en cours. */
fun weeks(history: List<WorkoutFull>, today: LocalDate, zone: ZoneId, count: Int = 8): List<Week> {
    val byWeek = history.groupBy { monday(Instant.ofEpochMilli(it.workout.startedAt).atZone(zone).toLocalDate()) }
    return (count - 1 downTo 0).map { ago ->
        val start = monday(today).minusWeeks(ago.toLong())
        val list = byWeek[start].orEmpty()
        Week(start, list.size, list.sumOf { it.volume }, list.sumOf { it.durationMs }, list.sumOf { it.doneSets.size })
    }
}

/** Semaines consécutives avec au moins une séance ; la semaine en cours ne casse pas la série tant qu'elle dure. */
fun weekStreak(startTimes: List<Long>, today: LocalDate, zone: ZoneId): Int {
    val active = startTimes.map { ChronoUnit.WEEKS.between(monday(Instant.ofEpochMilli(it).atZone(zone).toLocalDate()), monday(today)) }.toSet()
    var week = if (0L in active) 0L else 1L
    var streak = 0
    while (week in active) { streak++; week++ }
    return streak
}

/** Accepte la virgule comme le point ; null si vide ou invalide. */
fun parseWeight(text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }

fun formatWeight(value: Double): String =
    String.format(Locale.FRANCE, "%.2f", value).trimEnd('0').trimEnd(',')

fun Exercise?.formatSet(weight: Double?, reps: Int?): String = if (this == null) formatSet(weight, reps) else formatSet(weight, reps, effort, load)

fun formatSet(weight: Double?, reps: Int?, effort: Effort = Effort.REPS, load: Load = Load.KG): String {
    val count = reps ?: 0
    return when {
        effort == Effort.TIMER -> formatClock(count.toLong())
        load == Load.NONE || weight == null || weight == 0.0 -> "$count ${effort.unit}"
        load == Load.INCLINE -> "$count ${effort.unit} · pente ${formatWeight(weight)} %"
        load == Load.LEVEL -> "$count ${effort.unit} · niveau ${formatWeight(weight)}"
        effort == Effort.REPS -> "${formatWeight(weight)} kg × $count"
        else -> "${formatWeight(weight)} kg · $count ${effort.unit}"
    }
}

fun formatClock(seconds: Long): String {
    val s = seconds.coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
