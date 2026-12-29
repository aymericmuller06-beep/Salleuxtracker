package com.example.salleuxtracker

import com.example.salleuxtracker.backup.*
import com.example.salleuxtracker.data.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class SheetsCodecTest {
    private val codec = SheetsCodec(ZoneId.of("Europe/Paris"))
    private val curl = com.example.salleuxtracker.curl.copy(settings = "Hauteur : 6\nSiège : 3")
    private val snapshot = Snapshot(
        listOf(bench, curl),
        listOf(
            RoutineFull(
                Routine(3, "Push", "Ancien programme"),
                listOf(
                    RoutineExerciseFull(
                        RoutineExercise(0, 3, 1, 0, 120, "Tempo lent", superset = 1), bench,
                        listOf(RoutineSet(0, 0, 0, SetType.WARMUP, 20.0, 12), RoutineSet(0, 0, 1, SetType.NORMAL, null, null)),
                    ),
                ),
            ),
        ),
        listOf(
            workout(
                7, 1_798_460_000_000, bench to listOf(set(0, 62.5, 10, pr = true), set(1, 60.0, 8, SetType.FAILURE)), curl to listOf(set(0, null, 15)),
                note = "123", routineId = 3,
            ).let { w -> w.copy(exercises = w.exercises.map { it.copy(item = it.item.copy(loadFactor = .5, superset = 2)) }) },
            workout(8, 1_798_560_000_000),
        ),
    )

    /** Google renvoie des nombres décimaux et omet les cellules vides en fin de ligne. */
    private fun asGoogle(rows: List<Row>) = rows.map { r -> r.map { if (it is Number) it.toDouble() else it ?: "" }.dropLastWhile { it == "" } }

    @Test fun roundTripIsLossless() =
        assertEquals(snapshot, codec.decode(codec.encode(snapshot).mapValues { asGoogle(it.value) }))

    /** Les dernières colonnes ont été ajoutées après coup. */
    @Test fun olderBackupStillReads() {
        val old = codec.encode(snapshot).mapValues { (tab, rows) -> asGoogle(rows.map { it.dropLast(tab.added) }) }
        val result = codec.decode(old)
        assertEquals("", result.exercises.last().settings)
        assertEquals(listOf(1.0, 1.0), result.workouts.first().exercises.map { it.item.loadFactor })
        assertEquals("" to 0, result.routines.single().let { it.routine.folder to it.items.single().item.superset })
        assertEquals(snapshot.workouts.map { it.doneSets }, result.workouts.map { it.doneSets })
    }

    @Test fun atMostOneBackupPerDay() {
        val hour = 3_600_000L
        val now = 1_798_460_000_000
        assertEquals("jamais copié", 5_000, backupDelay(0, now))
        assertEquals(23 * hour, backupDelay(now - hour, now))
        assertEquals(5_000, backupDelay(now - 30 * hour, now))
        assertEquals("horloge reculée", 24 * hour, backupDelay(now + 90 * hour, now))
    }

    @Test fun rowsMatchHeaders() = codec.encode(snapshot).forEach { (tab, rows) ->
        rows.forEach { assertEquals(tab.title, tab.header.size, it.size) }
    }

    @Test fun damagedRowIsReportedNotDropped() {
        val data = codec.encode(snapshot).toMutableMap()
        data[SheetTab.SETS] = data.getValue(SheetTab.SETS).map { row -> row.toMutableList().also { it[6] = "lourd" } }
        val error = assertThrows(BackupFormatException::class.java) { codec.decode(data) }
        assertTrue(error.message!!, "ligne 2" in error.message!!)
    }
}
