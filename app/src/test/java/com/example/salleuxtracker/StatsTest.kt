package com.example.salleuxtracker

import com.example.salleuxtracker.data.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class StatsTest {
    private fun at(day: String) = LocalDate.parse(day).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test fun oneRepMaxUsesEpley() {
        assertEquals(100.0, oneRepMax(100.0, 1), 0.001)
        assertEquals(133.333, oneRepMax(100.0, 10), 0.001)
        assertEquals(0.0, oneRepMax(100.0, 0), 0.001)
    }

    @Test fun weightParsingAndFormatting() {
        assertEquals(82.5, parseWeight("82,5")!!, 0.0)
        assertEquals(82.5, parseWeight("82.5")!!, 0.0)
        assertNull(parseWeight(""))
        assertNull(parseWeight(","))
        assertEquals("100", formatWeight(100.0))
        assertEquals("82,5", formatWeight(82.5))
        assertEquals("0", formatWeight(0.0))
    }

    @Test fun clock() {
        assertEquals("1:05", formatClock(65))
        assertEquals("1:01:01", formatClock(3661))
        assertEquals("0:00", formatClock(-3))
    }

    @Test fun suggestionPriority() {
        val previous = listOf(set(0, 60.0, 8))
        val sets = listOf(set(0, 65.0, 7), set(1, null, null, done = false))
        assertEquals(Suggestion(60.0, 8), suggestion(0, sets, previous))
        assertEquals("série d'avant", Suggestion(65.0, 7), suggestion(1, sets, previous))
        val target = sets.map { it.copy(targetWeight = 70.0) }
        assertEquals("la routine prime", Suggestion(70.0, 8), suggestion(0, target, previous))
    }

    @Test fun recordsIgnoreWarmupAndFirstTime() {
        val w = workout(
            1, 0,
            bench to listOf(set(0, 200.0, 5, SetType.WARMUP, id = 1), set(1, 100.0, 5, id = 2), set(2, 105.0, 5, id = 3), set(3, 105.0, 5, id = 4), set(4, 90.0, 20, id = 5)),
            curl to listOf(set(0, 30.0, 10, id = 6)),
        )
        // 105 kg bat la charge max ; 90×20 bat le 1RM estimé (150 contre 122,5).
        assertEquals(mapOf(3L to RecordKind.WEIGHT, 5L to RecordKind.REPS), findRecords(w, listOf(Record(bench.id, 100.0, 120.0))))
    }

    @Test fun timedExercisesHaveNoVolumeButATimeRecord() {
        val plank = Exercise(9, "Planche", "Abdos", "Poids du corps")
        val w = workout(1, 0, plank to listOf(set(0, 10.0, 60, id = 1)), bench to listOf(set(0, 50.0, 10, id = 2)))
        assertEquals(500.0, w.volume, 0.0)
        assertEquals(mapOf(1L to RecordKind.REPS), findRecords(w, listOf(Record(plank.id, 5.0, 5.0, longest = 59))))
        assertEquals("pas plus long", emptyMap<Long, RecordKind>(), findRecords(w, listOf(Record(plank.id, 5.0, 5.0, longest = 60))))
        assertEquals("60 s", formatSet(null, 60, plank.effort))
        assertEquals("50 kg × 10", formatSet(50.0, 10, bench.effort))
    }

    @Test fun bodyweightRecords() {
        val pull = Exercise(8, "Tractions", "Dos", "Poids du corps")
        val w = workout(1, 0, pull to listOf(set(0, null, 20, SetType.WARMUP, id = 1), set(1, null, 12, id = 2), set(2, 0.0, 12, id = 3), set(3, 5.0, 6, id = 4), set(4, null, 15, id = 5)))
        assertEquals(mapOf(2L to RecordKind.REPS, 4L to RecordKind.WEIGHT), findRecords(w, listOf(Record(pull.id, 0.0, 0.0, bare = 10, longest = 10))))
        assertEquals("première fois", emptyMap<Long, RecordKind>(), findRecords(w, emptyList()))
    }

    @Test fun weeklyTotalsAndStreak() {
        val history = listOf("2026-12-28", "2027-01-03", "2027-01-04", "2026-12-14").map { workout(1, at(it), bench to listOf(set(0, 50.0, 10))) }
        val result = weeks(history, LocalDate.parse("2027-01-05"), ZoneOffset.UTC, 4)
        assertEquals(listOf(1, 0, 2, 1), result.map { it.workouts })
        assertEquals(1000.0, result[2].volume, 0.0)
        val starts = history.map { it.workout.startedAt }
        assertEquals(2, weekStreak(starts, LocalDate.parse("2027-01-05"), ZoneOffset.UTC))
        assertEquals("la semaine en cours ne casse rien", 2, weekStreak(starts, LocalDate.parse("2027-01-12"), ZoneOffset.UTC))
        assertEquals(0, weekStreak(starts, LocalDate.parse("2027-01-19"), ZoneOffset.UTC))
    }
}
