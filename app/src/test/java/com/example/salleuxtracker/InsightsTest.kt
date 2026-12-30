package com.example.salleuxtracker

import com.example.salleuxtracker.data.Exercise
import com.example.salleuxtracker.data.MuscleSets
import com.example.salleuxtracker.data.PULLEY
import com.example.salleuxtracker.data.Record
import com.example.salleuxtracker.data.Routine
import com.example.salleuxtracker.data.RoutineExercise
import com.example.salleuxtracker.data.RoutineExerciseFull
import com.example.salleuxtracker.data.RoutineFull
import com.example.salleuxtracker.data.RoutineSet
import com.example.salleuxtracker.data.SetType
import com.example.salleuxtracker.data.Span
import com.example.salleuxtracker.data.Suggestion
import com.example.salleuxtracker.data.WorkIndex
import com.example.salleuxtracker.data.WorkoutFull
import com.example.salleuxtracker.data.catalog
import com.example.salleuxtracker.data.change
import com.example.salleuxtracker.data.convertLoad
import com.example.salleuxtracker.data.findRecords
import com.example.salleuxtracker.data.lastComparison
import com.example.salleuxtracker.data.muscleLoad
import com.example.salleuxtracker.data.muscleSets
import com.example.salleuxtracker.data.muscles
import com.example.salleuxtracker.data.previousSpan
import com.example.salleuxtracker.data.rankExercises
import com.example.salleuxtracker.data.recentRecords
import com.example.salleuxtracker.data.recentWeeks
import com.example.salleuxtracker.data.recentWorkouts
import com.example.salleuxtracker.data.routineWorkouts
import com.example.salleuxtracker.data.secondaryMuscles
import com.example.salleuxtracker.data.slices
import com.example.salleuxtracker.data.suggestion
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightsTest {
    private val all = catalog.mapIndexed { i, c -> Exercise(i + 1L, c.name, c.muscle, c.equipment) }
    private fun named(name: String) = all.first { it.name == name }
    private val row = named("Tirage horizontal")
    private val today = LocalDate.parse("2026-12-29")
    private val now = at("2026-12-29")
    private fun at(day: String) = LocalDate.parse(day).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun WorkoutFull.onPulley(factor: Double) = copy(exercises = exercises.map { it.copy(item = it.item.copy(loadFactor = factor)) })

    @Test fun pulleyCountsRealWeight() {
        val here = workout(1, 0, row to listOf(set(0, 20.0, 10, id = 1))).onPulley(.5)
        assertEquals(100.0, here.volume, 0.0)
        // 20 kg affichés = 10 kg réels : pas un record face à 10 kg ailleurs, mais 22,5 en est un.
        val best = listOf(Record(row.id, 10.0, 10 * (1 + 10 / 30.0)))
        assertEquals(emptySet<Long>(), findRecords(here, best).keys)
        assertEquals(setOf(1L), findRecords(workout(1, 0, row to listOf(set(0, 22.5, 10, id = 1))).onPulley(.5), best).keys)
        assertEquals("la routine est en kilos réels", Suggestion(20.0, null), suggestion(0, listOf(set(0, null, null, done = false).copy(targetWeight = 10.0)), emptyList(), .5))
    }

    @Test fun convertingToAnotherPulleyIsNeverARecord() {
        for (factor in listOf(.33, .45, .5, .7, 1.8)) for (kg in 5..80) {
            val shown = convertLoad(kg.toDouble(), 1.0, factor)
            val w = workout(1, 0, row to listOf(set(0, shown, 10, id = 1))).onPulley(factor)
            if (shown >= 12.5) assertEquals("$kg kg × $factor", emptySet<Long>(), findRecords(w, listOf(Record(row.id, kg.toDouble(), kg * (1 + 10 / 30.0)))).keys)
        }
        assertEquals("même poulie : rien n'est arrondi", 6.8, convertLoad(6.8, .5, .5), 0.0)
    }

    @Test fun spansCoverEveryDayOnce() {
        val history = listOf("2026-12-29", "2026-12-28", "2026-12-22", "2026-12-24", "2026-11-29", "2026-11-30").mapIndexed { i, d -> workout(i + 1L, at(d), bench to listOf(set(0, 50.0, 10))) }
        for (span in Span.entries) for (old in listOf(emptyList(), listOf(workout(9, at("2025-01-31"), bench to listOf(set(0, 50.0, 10)))))) {
            val s = slices(history + old, span, today, ZoneOffset.UTC)
            s.zipWithNext { a, b -> assertEquals(a.to.plusDays(1), b.from) }
            assertTrue(today in s.last().from..s.last().to || span != Span.ALL)
            if (span == Span.ALL) assertEquals((history + old).size, s.sumOf { it.workouts.size })
        }
        assertEquals(listOf(1, 1, 0, 0, 0, 0, 0), slices(history, Span.WEEK, today, ZoneOffset.UTC).map { it.workouts.size })
        assertEquals(31, slices(history, Span.MONTH, today, ZoneOffset.UTC).size)
        assertEquals("mardi : jusqu'au mardi d'avant", listOf(3L), previousSpan(history, Span.WEEK, today, ZoneOffset.UTC).map { it.workout.id })
        assertEquals("le 29 : jusqu'au 29", listOf(5L), previousSpan(history, Span.MONTH, today, ZoneOffset.UTC).map { it.workout.id })
        assertEquals(50, change(100.0, 150.0))
        assertNull(change(0.0, 150.0))
    }

    @Test fun workIndex() {
        fun session(kg: Double, reps: Int) = workout(1, 0, bench to listOf(set(0, kg, reps)))
        val usual = session(50.0, 10)
        val index = WorkIndex(listOf(usual, usual, session(50.0, 20)))
        assertEquals(100.0, index.of(listOf(usual)), 1e-6)
        assertEquals("les séances s'additionnent", 200.0, index.of(listOf(usual, usual)), 1e-6)
        assertEquals("durée 1, reps 2, volume 2", 500 / 3.0, index.of(listOf(session(50.0, 20))), 1e-6)
        assertEquals("chrono oublié : plafonné", 500 / 3.0, index.of(listOf(usual.copy(workout = usual.workout.copy(finishedAt = 90_000_000)))), 1e-6)
        assertEquals(0.0, WorkIndex(emptyList()).of(listOf(usual)), 0.0)
    }

    @Test fun muscleRecapCountsHelpersAsHalf() {
        val w = workout(1, 0, bench to listOf(set(0, 20.0, 10, SetType.WARMUP), set(1, 50.0, 10), set(2, 50.0, 10)))
        assertEquals(mapOf("Pectoraux" to 2.0, "Triceps" to 1.0, "Épaules" to 1.0), muscleLoad(listOf(w)).toMap())
        all.forEach { e -> secondaryMuscles(e).forEach { assertTrue(e.name, it in muscles && it != e.muscle) } }
    }

    @Test fun suggestionsFollowTheUser() {
        val fresh = rankExercises(all, emptyList(), emptyList(), now)
        assertEquals("sans historique, les plus populaires", "Développé couché", fresh.first().name)
        assertEquals(all.size, fresh.toSet().size)

        val curl = named("Curl pupitre barre")
        val hack = named("Hack squat")
        val leg = named("Leg extension")
        val history = listOf(
            workout(3, at("2026-12-28"), curl to listOf(set(0, 10.0, 10))),
            workout(2, at("2026-12-26"), curl to listOf(set(0, 10.0, 10))),
            workout(1, at("2026-12-20"), hack to listOf(set(0, 80.0, 10)), leg to listOf(set(0, 40.0, 10))),
        )
        assertEquals("le plus pratiqué", curl, rankExercises(all, history, emptyList(), now).first())
        val during = rankExercises(all, history, emptyList(), now, current = setOf(hack.id))
        assertEquals("fait dans la même séance", leg, during.first())
        assertEquals("déjà choisi", hack, during.last())
        assertEquals("Quadriceps", rankExercises(all, history, emptyList(), now, setOf(hack.id), hack).first().muscle)
    }

    @Test fun popularNamesExist() {
        val top = rankExercises(all, emptyList(), emptyList(), now).take(51).map { it.name }
        assertTrue(top.contains("Course sur tapis"))
    }

    @Test fun routineRecap() {
        val item = RoutineExerciseFull(RoutineExercise(0, 3, bench.id, 0, 90), bench, listOf(RoutineSet(0, 0, 0, SetType.WARMUP), RoutineSet(0, 0, 1), RoutineSet(0, 0, 2)))
        val push = RoutineFull(Routine(3, "Push "), listOf(item))
        assertEquals(listOf(MuscleSets("Pectoraux", 2.0, 0.0), MuscleSets("Triceps", 0.0, 1.0), MuscleSets("Épaules", 0.0, 1.0)), muscleSets(push))
        val sets = bench to listOf(set(0, 50.0, 10))
        val history = listOf(workout(4, 400, sets, routineId = 8), workout(3, 300, sets, routineId = 3), workout(2, 200, sets), workout(1, 100, sets).let { it.copy(workout = it.workout.copy(name = "Pull")) })
        assertEquals("par lien, ou par nom sans lien ; de la plus ancienne à la plus récente", listOf(2L, 3L), routineWorkouts(history, push.routine).map { it.workout.id })
    }

    @Test fun recentAverages() {
        val history = listOf("2026-12-28", "2026-12-02", "2026-12-01", "2026-11-01").mapIndexed { i, d -> workout(4L - i, at(d), bench to listOf(set(0, 60.0, 8))) }
        assertEquals("28 jours, bornes comprises", listOf(4L, 3L), recentWorkouts(history, today, ZoneOffset.UTC).map { it.workout.id })
        assertEquals(4.0, recentWeeks(history, today, ZoneOffset.UTC), 0.0)
        assertEquals("débutant : au moins une semaine", 1.0, recentWeeks(history.take(1), today, ZoneOffset.UTC), 0.0)
        assertEquals(4L to 3L, lastComparison(history)!!.let { (a, b) -> a.workout.id to b.workout.id })
        assertNull(lastComparison(history.take(1)))
    }

    @Test fun liftsAndRecords() {
        val history = listOf(
            workout(2, at("2026-12-28"), bench to listOf(set(0, 60.0, 1, pr = true), set(1, 62.0, 1, pr = true))),
            workout(1, at("2026-12-20"), bench to listOf(set(0, 50.0, 1))),
        )
        assertEquals(62.0, recentRecords(history).single().weight, 0.0)
        assertEquals(PULLEY, row.equipment)
    }
}
