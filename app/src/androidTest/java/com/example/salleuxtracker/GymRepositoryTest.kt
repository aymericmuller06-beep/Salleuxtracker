package com.example.salleuxtracker

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.salleuxtracker.backup.*
import com.example.salleuxtracker.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Base en mémoire : ne touche pas aux données de l'app installée. */
@RunWith(AndroidJUnit4::class)
class GymRepositoryTest {
    private val db = newDb()
    private val repo = GymRepository(db)

    private fun newDb() = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java,
    ).addCallback(AppDatabase.Seed).build()

    @After fun close() = db.close()

    private suspend fun GymRepository.snap() = snapshot(exercises.first())

    @Test fun fullWorkoutCycle() = runBlocking {
        val (a, b) = repo.exercises.first().map { it.id }
        val routine = repo.saveRoutine(
            0, "Push",
            listOf(ExerciseDraft(b, sets = listOf(SetDraft(weight = 40.0, reps = 8), SetDraft(weight = 40.0, reps = 8))), ExerciseDraft(a, sets = listOf(SetDraft()))),
        )
        val id = repo.startWorkout(routine, now = 1_000)
        assertEquals("une seule séance active", id, repo.startWorkout(null, now = 2_000))

        var active = repo.active.first()!!
        assertEquals(listOf(b, a), active.full.sortedExercises.map { it.exercise.id })
        val first = active.full.sortedExercises[0].sortedSets
        assertEquals(listOf(40.0, 40.0), first.map { it.targetWeight })

        repo.setWeight(first[0].id, 50.0)
        repo.check(first[0].id, weight = 40.0, reps = 8)
        active = repo.active.first()!!
        assertEquals("la saisie prime sur la suggestion", 400.0, active.full.volume, 0.0)

        repo.finishWorkout(id, updateRoutine = true, now = 9_000)
        assertNull(repo.active.first())
        val done = repo.history.first().single()
        assertEquals("seul l'exercice réalisé est gardé", listOf(b), done.exercises.map { it.exercise.id })
        assertEquals("charge reportée, le reste de la routine intact", listOf(50.0, 40.0), repo.routine(routine)!!.sortedItems[0].sortedSets.map { it.weight })
        assertEquals(2, repo.routine(routine)!!.items.size)

        repo.startWorkout(routine, now = 10_000)
        active = repo.active.first()!!
        assertEquals(50.0, active.previous[b]!!.single().weight!!, 0.0)
        val next = active.full.sortedExercises[0].sortedSets[0]
        repo.check(next.id, 55.0, 8)
        assertEquals(setOf(next.id), repo.active.first()!!.prs)
        repo.finishWorkout(active.full.workout.id, now = 12_000)
        assertTrue(repo.history.first().first().doneSets.single().pr)
    }

    @Test fun reorderReplaceDuplicateAndRepeat() = runBlocking {
        val ids = repo.exercises.first().map { it.id }.take(4)
        val w = repo.startWorkout(null)
        repo.addExercises(w, ids.take(3))
        repo.moveExercise(repo.active.first()!!.full.sortedExercises[2].item.id, -1)
        repo.replaceExercise(repo.active.first()!!.full.sortedExercises[0].item.id, ids[3])
        assertEquals(listOf(ids[3], ids[2], ids[1]), repo.active.first()!!.full.sortedExercises.map { it.exercise.id })
        repo.active.first()!!.full.exercises.forEach { e -> e.sets.forEach { repo.check(it.id, 20.0, 5) } }
        repo.finishWorkout(w)

        val routine = repo.routineFromWorkout(w, "Copie")!!
        repo.duplicateRoutine(routine)
        assertEquals(listOf("Copie", "Copie (copie)"), repo.routines.first().map { it.routine.name })
        repo.deleteRoutine(routine)
        assertEquals(1, repo.history.first().size)

        repo.repeatWorkout(w)
        assertEquals(listOf(20.0, 20.0, 20.0), repo.active.first()!!.full.sortedExercises.map { it.sets.single().targetWeight })
    }

    @Test fun sameEffortOnDifferentPulleys() = runBlocking {
        val pulley = repo.exercises.first().first { it.name == "Tirage horizontal" }.id
        suspend fun card() = repo.active.first()!!.full.exercises.single()
        val a = repo.startWorkout(null, now = 1_000)
        repo.addGym("A", a)
        repo.addExercises(a, listOf(pulley))
        repo.check(card().sets.single().id, 10.0, 10)
        repo.finishWorkout(a, now = 2_000)

        val b = repo.startWorkout(null, now = 3_000)
        val gym = repo.addGym("B", b)
        repo.addExercises(b, listOf(pulley))
        repo.setPulley(gym, pulley, .5, all = false)
        assertEquals("10 kg chez A = 20 kg affichés chez B", 20.0, repo.active.first()!!.previous[pulley]!!.single().weight!!, 0.0)
        repo.check(card().sets.single().id, 20.0, 10)
        assertEquals(emptySet<Long>(), repo.active.first()!!.prs)
        assertEquals(100.0, repo.active.first()!!.full.volume, 0.0)
        repo.finishWorkout(b, now = 4_000)

        repo.deleteGym(gym)
        assertEquals("le poids réel reste", 100.0, repo.history.first().first().volume, 0.0)
    }

    @Test fun oldBackupGetsNewExercisesWithoutDuplicates() = runBlocking {
        val old = Exercise(7, "Développé couché", "Pectoraux", "Barre")
        repo.restore(Snapshot(listOf(old), emptyList(), emptyList()))
        val all = repo.exercises.first()
        assertEquals(302, all.size)
        assertEquals(listOf(old), all.filter { it.name == old.name })
    }

    /** Faux Google Sheets : applique le lot de requêtes puis resert les valeurs comme la vraie API. */
    private class FakeGoogle : Transport {
        val sheets = mutableMapOf(0 to ("Feuille 1" to JSONArray()))
        override fun request(method: String, url: String, body: String?): String {
            if (method == "GET" && "values:batchGet" in url) {
                val ranges = JSONArray()
                SheetTab.entries.forEach { tab ->
                    val rows = sheets.values.first { it.first == tab.title }.second
                    val values = JSONArray()
                    for (r in 0 until rows.length()) {
                        val cells = rows.getJSONObject(r).getJSONArray("values")
                        val row = (0 until cells.length()).map { cells.getJSONObject(it).optJSONObject("userEnteredValue")?.let { v -> v.opt("numberValue") ?: v.get("stringValue") } ?: "" }
                        values.put(JSONArray(row.dropLastWhile { it == "" }))
                    }
                    ranges.put(JSONObject().put("values", values))
                }
                return JSONObject().put("valueRanges", ranges).toString()
            }
            if (method == "GET") {
                val list = JSONArray()
                sheets.forEach { (id, s) -> list.put(JSONObject().put("properties", JSONObject().put("sheetId", id).put("title", s.first))) }
                return JSONObject().put("sheets", list).toString()
            }
            val requests = JSONObject(body!!).getJSONArray("requests")
            for (i in 0 until requests.length()) {
                val request = requests.getJSONObject(i)
                request.optJSONObject("addSheet")?.getJSONObject("properties")?.let { sheets[it.getInt("sheetId")] = it.getString("title") to JSONArray() }
                request.optJSONObject("deleteSheet")?.let { sheets.remove(it.getInt("sheetId")) }
                request.optJSONObject("updateCells")?.let {
                    val id = it.getJSONObject("range").getInt("sheetId")
                    sheets[id] = sheets.getValue(id).first to it.getJSONArray("rows")
                }
            }
            return "{}"
        }
    }

    @Test fun backupRestoresEverythingOnNewPhone() = runBlocking {
        val custom = repo.createExercise("Curl maison", "Biceps", "Autre")
        val routine = repo.saveRoutine(0, "Bras", listOf(ExerciseDraft(custom, 60, "Strict", listOf(SetDraft(SetType.WARMUP, 7.5, 15), SetDraft(weight = 12.5, reps = 10)))))
        val w = repo.startWorkout(routine, now = 1_798_460_000_000)
        repo.active.first()!!.full.exercises.single().sets.forEach { repo.check(it.id, it.targetWeight, it.targetReps) }
        repo.setWorkoutNote(w, "Bonne séance")
        repo.finishWorkout(w, now = 1_798_463_600_000)

        val google = FakeGoogle()
        val api = SheetsApi(google)
        val codec = SheetsCodec()
        repeat(2) { api.write("x", codec.encode(repo.snap())) }
        assertEquals(SheetTab.entries.map { it.title }.toSet(), google.sheets.values.map { it.first }.toSet())

        val otherDb = newDb()
        val other = GymRepository(otherDb)
        other.restore(codec.decode(api.read("x")))
        assertEquals(codec.encode(repo.snap()), codec.encode(other.snap()))
        assertEquals("Bonne séance", other.history.first().single().workout.note)
        otherDb.close()
    }
}
