package com.example.salleuxtracker

import com.example.salleuxtracker.data.Exercise
import com.example.salleuxtracker.data.Gym
import com.example.salleuxtracker.data.Metric
import com.example.salleuxtracker.data.PULLEY
import com.example.salleuxtracker.data.Period
import com.example.salleuxtracker.data.PulleyScale
import com.example.salleuxtracker.data.Record
import com.example.salleuxtracker.data.SetType
import com.example.salleuxtracker.data.Suggestion
import com.example.salleuxtracker.data.WorkoutFull
import com.example.salleuxtracker.data.catalog
import com.example.salleuxtracker.data.change
import com.example.salleuxtracker.data.convertLoad
import com.example.salleuxtracker.data.findRecords
import com.example.salleuxtracker.data.muscleLoad
import com.example.salleuxtracker.data.muscles
import com.example.salleuxtracker.data.pulleyFactor
import com.example.salleuxtracker.data.rankExercises
import com.example.salleuxtracker.data.recentRecords
import com.example.salleuxtracker.data.secondaryMuscles
import com.example.salleuxtracker.data.slices
import com.example.salleuxtracker.data.suggestion
import com.example.salleuxtracker.data.topLifts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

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
        assertEquals(emptySet<Long>(), findRecords(here, best))
        assertEquals(setOf(1L), findRecords(workout(1, 0, row to listOf(set(0, 22.5, 10, id = 1))).onPulley(.5), best))
        assertEquals("la routine est en kilos réels", Suggestion(20.0, null), suggestion(0, listOf(set(0, null, null, done = false).copy(targetWeight = 10.0)), emptyList(), .5))
    }

    @Test fun convertingToAnotherPulleyIsNeverARecord() {
        for (factor in listOf(.33, .45, .5, .7, 1.8)) for (kg in 5..80) {
            val shown = convertLoad(kg.toDouble(), 1.0, factor)
            val w = workout(1, 0, row to listOf(set(0, shown, 10, id = 1))).onPulley(factor)
            if (shown >= 12.5) assertEquals("$kg kg × $factor", emptySet<Long>(), findRecords(w, listOf(Record(row.id, kg.toDouble(), kg * (1 + 10 / 30.0)))))
        }
        assertEquals("même poulie : rien n'est arrondi", 6.8, convertLoad(6.8, .5, .5), 0.0)
    }

    @Test fun exerciseSettingBeatsGymSetting() {
        val gym = Gym(1, "Centre", .5)
        val scales = listOf(PulleyScale(1, 7, .8), PulleyScale(2, 8, .9))
        assertEquals(.8, pulleyFactor(gym, 7, scales), 0.0)
        assertEquals(.5, pulleyFactor(gym, 8, scales), 0.0)
    }

    @Test fun periodsCoverEveryDayOnce() {
        for (period in Period.entries) {
            val s = slices(emptyList(), period, today, ZoneOffset.UTC)
            assertEquals(today, s.last().to)
            s.zipWithNext { a, b -> assertEquals(a.to.plusDays(1), b.from) }
        }
        val history = listOf("2026-12-29", "2026-12-23", "2026-12-22", "2027-01-02").map { workout(1, at(it), bench to listOf(set(0, 50.0, 10))) }
        val week = slices(history, Period.WEEK, today, ZoneOffset.UTC)
        assertEquals(listOf(1, 0, 0, 0, 0, 0, 1), week.map { it.workouts.size })
        assertEquals(1000.0, Metric.VOLUME.of(week.flatMap { it.workouts }), 0.0)
        assertEquals(20.0, Metric.REPS.of(week.flatMap { it.workouts }), 0.0)
        assertEquals(50, change(100.0, 150.0))
        assertNull(change(0.0, 150.0))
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

        val curl = named("Spider curl")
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
        assertTrue(top.contains("Course à pied"))
    }

    @Test fun liftsAndRecords() {
        val history = listOf(
            workout(2, at("2026-12-28"), bench to listOf(set(0, 60.0, 1, pr = true), set(1, 62.0, 1, pr = true))),
            workout(1, at("2026-12-20"), bench to listOf(set(0, 50.0, 1))),
        )
        assertEquals(listOf(50.0, 62.0), topLifts(history).single().points)
        assertEquals(62.0, recentRecords(history).single().weight, 0.0)
        assertEquals(PULLEY, row.equipment)
    }
}
