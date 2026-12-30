package com.example.salleuxtracker

import com.example.salleuxtracker.data.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class HevyImportTest {
    private val all = catalog.mapIndexed { i, c -> Exercise(i + 1L, c.name, c.muscle, c.equipment) }
    private val header = "\"title\",\"start_time\",\"end_time\",\"description\",\"exercise_title\",\"superset_id\",\"exercise_notes\",\"set_index\",\"set_type\",\"weight_kg\",\"reps\",\"distance_km\",\"duration_seconds\",\"rpe\""
    private val csv = """$header
"Push","22 Dec 2026, 18:05","22 Dec 2026, 19:10","Top, ""vraiment""
bien","Bench Press (Barbell)",,"Coudes",0,"warmup",20,12,,,
"Push","22 Dec 2026, 18:05","22 Dec 2026, 19:10","Top, ""vraiment""
bien","Bench Press (Barbell)",,"Coudes",1,"normal",62.5,8,,,8.5
"Push","22 Dec 2026, 18:05","22 Dec 2026, 19:10","Top, ""vraiment""
bien","Treadmill",,"",0,"normal",,,2.5,900,
"Push","20 Dec 2026, 18:00","20 Dec 2026, 19:00","","Bench Press (Barbell)",,"",0,"failure",60,8,,,
"Push","20 Dec 2026, 18:00","20 Dec 2026, 19:00","","Bench Press (Barbell)",,"",0,"dropset",40,8,,,
"""

    @Test fun readsWorkouts() {
        val (first, second) = parseHevy(csv, ZoneOffset.UTC)
        assertEquals("numérotation qui repart = nouveau bloc", 2, first.exercises.size)
        assertEquals(listOf(SetType.FAILURE, SetType.DROP), first.exercises.map { it.sets.single().type })
        assertEquals("Top, \"vraiment\"\nbien", second.note)
        assertEquals(65 * 60_000L, second.end - second.start)
        assertEquals(listOf(HevySet(SetType.WARMUP, 20.0, 12, null, null), HevySet(SetType.NORMAL, 62.5, 8, null, null)), second.exercises[0].sets)
        val run = all.first { it.name == "Course sur tapis" }
        assertEquals("2,5 km" to listOf(SetDraft(SetType.NORMAL, null, 15)), second.exercises[1].toDraft(run))
    }

    @Test fun poundsSemicolonsAndErrors() {
        val lbs = "title;start_time;exercise_title;weight_lbs;reps\nA;2026-12-22 18:05:00;Squat (Barbell);225;5"
        assertEquals(102.06, parseHevy(lbs, ZoneOffset.UTC).single().exercises.single().sets.single().weight!!, 0.0)
        assertThrows(HevyFormatException::class.java) { parseHevy("date,weight\n1,2", ZoneOffset.UTC) }
        val bad = assertThrows(HevyFormatException::class.java) { parseHevy(lbs.replace("2026-12-22 18:05:00", "hier"), ZoneOffset.UTC) }
        assertTrue("ligne" in bad.message!!.lowercase())
    }

    @Test fun datesInBothLanguages() {
        val expected = LocalDateTime.of(2026, 8, 9, 18, 5)
        listOf("9 Aug 2026, 18:05", "9 août 2026, 18:05", "9 août 2026 à 18:05", "Aug 9, 2026, 6:05 PM", "2026-08-09 18:05:00").forEach { assertEquals(it, expected, parseHevyDate(it)) }
        listOf("janv.", "févr.", "mars", "avr.", "mai", "juin", "juil.", "août", "sept.", "oct.", "nov.", "déc.").forEachIndexed { i, m ->
            assertEquals(m, LocalDateTime.of(2026, i + 1, 1, 7, 0), parseHevyDate("1 $m 2026, 07:00"))
        }
        assertNull(parseHevyDate("32 Dec 2026, 18:05"))
        assertNull(parseHevyDate("1 Foo 2026, 18:05"))
    }

    private fun match(title: String, timed: Boolean = false) = matchHevy(
        listOf(HevyWorkout("", "", 0, 0, listOf(HevyExercise(title, "", listOf(HevySet(SetType.NORMAL, null, if (timed) null else 8, if (timed) 60 else null, null)))))), all,
    ).single()

    @Test fun recognisesCommonExercises() {
        val expected = mapOf(
            "Bench Press (Barbell)" to "Développé couché", "Développé Couché (Barre)" to "Développé couché", "Développé Couché (Haltères)" to "Développé couché haltères",
            "Incline Bench Press (Dumbbell)" to "Développé couché incliné haltères", "Squat (Barbell)" to "Squat", "Lat Pulldown (Cable)" to "Tirage vertical",
            "Seated Cable Row - V Grip (Cable)" to "Tirage horizontal", "Lateral Raise (Dumbbell)" to "Élévations latérales haltères", "Lateral Raise (Cable)" to "Élévations latérales poulie",
            "Leg Extension (Machine)" to "Leg extension", "Leg Press (Machine)" to "Presse à cuisses", "Presse à Cuisses (Machine)" to "Presse à cuisses",
            "Romanian Deadlift (Barbell)" to "Soulevé de terre roumain", "Deadlift (Barbell)" to "Soulevé de terre", "Pull Up" to "Tractions", "Pull Up (Weighted)" to "Tractions lestées",
            "Triceps Rope Pushdown" to "Extension triceps corde", "Bicep Curl (Dumbbell)" to "Curl haltères", "Hammer Curl (Dumbbell)" to "Curl marteau haltères",
            "Face Pull" to "Face pull", "Hip Thrust (Barbell)" to "Hip thrust", "Butterfly (Pec Deck)" to "Pec deck", "Seated Leg Curl (Machine)" to "Leg curl assis",
            "Shoulder Press (Dumbbell)" to "Développé épaules haltères assis", "Bulgarian Split Squat" to "Fentes bulgares", "T Bar Row" to "Rowing T-bar",
            "Développé couché incliné (Haltères)" to "Développé couché incliné haltères", "Spider Curl (Barbell)" to "Spider curl", "Spider Curl (Dumbbell)" to "Spider curl haltères", "Hip Thrust (Machine)" to "Hip thrust machine",
            "Skullcrusher (Barbell)" to "Skull crusher barre", "Skullcrusher (Dumbbell)" to "Skull crusher haltères", "Reverse Grip Lat Pulldown (Cable)" to "Tirage vertical supination",
            "Développé Couché Incliné (Barre)" to "Développé couché incliné", "Single Arm Lat Pulldown (Cable)" to "Tirage unilatéral à la poulie",
            "Tirage vertical unilatéral (Câble)" to "Tirage unilatéral à la poulie", "Preacher Curl (Machine)" to "Curl pupitre machine", "Preacher Curl (Barbell)" to "Curl pupitre barre",
        )
        val wrong = expected.mapNotNull { (title, name) -> match(title).let { m -> if (m.target.name == name) null else "$title → ${m.target.name}" } }
        assertEquals(emptyList<String>(), wrong)
        assertEquals("Rameur", match("Rowing Machine", timed = true).target.name)
        assertEquals("Planche", match("Plank", timed = true).target.name)
        assertEquals("Échauffement", match("Warm Up", timed = true).target.name)
        listOf("Crunch (Machine)", "Spider Curl (Cable)").forEach { assertTrue(it, match(it).target.custom) }
        val unknown = match("Zercher Machin Truc (Barbell)")
        assertFalse(unknown.sure)
        assertEquals(Triple(0L, "Barre", true), Triple(unknown.target.id, unknown.target.equipment, unknown.target.custom))
    }

    @Test fun recordsAreRecomputedAcrossHistory() {
        val a = workout(1, 0, bench to listOf(set(0, 100.0, 5, id = 1)))
        val b = workout(2, 1, bench to listOf(set(0, 90.0, 5, id = 2)))
        val c = workout(3, 2, bench to listOf(set(0, 95.0, 5, id = 3)))
        assertEquals(mapOf(1L to emptySet(), 2L to emptySet(), 3L to emptySet<Long>()), allRecords(listOf(a, b, c)).mapValues { it.value.keys })
        assertEquals("sans la première séance, 95 kg redevient un record", mapOf(2L to emptySet(), 3L to setOf(3L)), allRecords(listOf(b, c)).mapValues { it.value.keys })
    }
}
