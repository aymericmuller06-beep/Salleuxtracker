package com.example.salleuxtracker

import android.app.Application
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
import org.robolectric.annotation.Config

/** Base en mémoire : ne touche pas aux données de l'app installée. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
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
        assertEquals(setOf(next.id), repo.active.first()!!.prs.keys)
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
        val bench = repo.exercises.first().first { it.name == "Développé couché" }.id
        val a = repo.startWorkout(null, now = 1_000)
        repo.addExercises(a, listOf(pulley))
        repo.check(card().sets.single().id, 10.0, 10)
        repo.finishWorkout(a, now = 2_000)

        val b = repo.startWorkout(null, now = 3_000)
        repo.addExercises(b, listOf(pulley))
        repo.setFactor(card().item.id, .5)
        assertEquals("10 kg chez A = 20 kg affichés chez B", 20.0, repo.active.first()!!.previous[pulley]!!.single().weight!!, 0.0)
        repo.check(card().sets.single().id, 20.0, 10)
        assertEquals(emptySet<Long>(), repo.active.first()!!.prs.keys)
        assertEquals(100.0, repo.active.first()!!.full.volume, 0.0)
        repo.finishWorkout(b, now = 4_000)

        repo.startWorkout(null, now = 5_000)
        repo.addExercises(repo.active.first()!!.full.workout.id, listOf(pulley))
        assertEquals("la dernière correspondance est reprise", .5, card().item.loadFactor, 0.0)
        assertEquals(listOf(.5, 1.0), repo.factors(pulley).first())
        repo.replaceExercise(card().item.id, bench)
        assertEquals("pas sur un autre exercice", 1.0, card().item.loadFactor, 0.0)
    }

    /** La requête SQL et le calcul en mémoire doivent dire la même chose. */
    @Test fun repsRecordsAndEditing() = runBlocking {
        val pull = repo.exercises.first().first { it.name == "Tractions" }.id
        suspend fun session(start: Long, reps: Int): Long {
            val w = repo.startWorkout(null, now = start)
            repo.addExercises(w, listOf(pull))
            repo.check(repo.active.first()!!.full.exercises.single().sets.single().id, null, reps)
            return w
        }
        val first = session(1_000, 8)
        repo.finishWorkout(first, now = 2_000)
        val second = session(3_000, 10)
        assertEquals(listOf(RecordKind.REPS), repo.active.first()!!.prs.values.toList())
        repo.finishWorkout(second, now = 4_000)
        assertTrue(repo.history.first().first().doneSets.single().pr)

        repo.setReps(repo.finished(first).first()!!.full.doneSets.single().id, 12)
        repo.closeEdit(first)
        assertEquals("corriger la première séance retire le record de la seconde", 0, repo.history.first().sumOf { w -> w.doneSets.count { it.pr } })
    }

    @Test fun machineSettingsAreKept() = runBlocking {
        val id = repo.exercises.first().first { it.equipment == "Machine" }.id
        repo.setMachineSettings(id, listOf(MachineSetting("Hauteur", "6"), MachineSetting("Siège : bas\n", " cran 3 ")))
        val saved = repo.exercises.first().single { it.id == id }
        assertEquals(listOf(MachineSetting("Hauteur", "6"), MachineSetting("Siège bas", "cran 3")), saved.machineSettings)
        repo.setMachineSettings(id, emptyList())
        assertEquals(emptyList<MachineSetting>(), repo.exercises.first().single { it.id == id }.machineSettings)
    }

    @Test fun hevyImportThenDeletion() = runBlocking {
        val day = 24 * 3_600_000L
        fun push(n: Int, kg: Double) = HevyWorkout("Push", "", n * day, n * day + 3_600_000, listOf(
            HevyExercise("Bench Press (Barbell)", "", listOf(HevySet(SetType.NORMAL, kg, 8, null, null))),
            HevyExercise("Truc maison", "", listOf(HevySet(SetType.NORMAL, 5.0, 8, null, null))),
        ))
        val file = listOf(push(1, 60.0), push(2, 50.0), push(3, 55.0))
        val targets = matchHevy(file, repo.exercises.first()).associate { it.title to it.target }
        assertEquals(ImportResult(3, 0), repo.importHevy(file, targets, withRoutines = true))
        assertEquals("relancer n'ajoute rien", ImportResult(0, 3), repo.importHevy(file, matchHevy(file, repo.exercises.first()).associate { it.title to it.target }, true))
        assertEquals(311, repo.exercises.first().size)
        assertEquals("Push", repo.routines.first().single().routine.name)
        assertEquals(55.0, repo.routines.first().single().sortedItems[0].sets.single().weight!!, 0.0)
        assertEquals(0, repo.history.first().sumOf { w -> w.doneSets.count { it.pr } })

        repo.deleteWorkout(repo.history.first().last().workout.id)
        assertEquals("sans les 60 kg, 55 kg est un record", 1, repo.history.first().first().doneSets.count { it.pr })
        repo.clearHistory()
        assertEquals(0 to 1, repo.history.first().size to repo.routines.first().size)
        repo.clearAll()
        assertEquals(310 to 0, repo.exercises.first().size to repo.routines.first().size)
    }

    /** Le cas réel : plusieurs exercices Hevy réunis à tort, à séparer en réimportant le même fichier. */
    @Test fun importingAgainCorrectsExercises() = runBlocking {
        val day = 24 * 3_600_000L
        fun sets(kg: Double) = listOf(HevySet(SetType.NORMAL, kg, 8, null, null))
        val file = (1..2).map { n ->
            HevyWorkout("Pull", "", n * day, n * day + 3_600_000, listOf(
                HevyExercise("A", "", sets(70.0)), HevyExercise("B", "", sets(54.0), superset = 1), HevyExercise("C", "", sets(20.0), superset = 1),
            ))
        }
        val (a, b, c) = repo.exercises.first().filter { it.equipment != PULLEY }
        repo.importHevy(file, mapOf("A" to a, "B" to a, "C" to c), withRoutines = true)
        val edited = repo.history.first().last()
        repo.setWeight(edited.sortedExercises[0].sets.single().id, 71.0)

        val right = mapOf("A" to a, "B" to b, "C" to c)
        assertEquals("la séance retouchée à la main reste telle quelle", ImportResult(0, 2, 1), repo.importHevy(file, right, true))
        assertEquals(listOf(a.id, b.id, c.id), repo.history.first().first().sortedExercises.map { it.exercise.id })
        assertEquals(listOf(a.id, a.id, c.id), repo.history.first().last().sortedExercises.map { it.exercise.id })
        val routine = repo.routines.first().single()
        assertEquals(listOf(a.id, b.id, c.id), routine.sortedItems.map { it.exercise.id })
        assertEquals(listOf(1, 2), routine.blocks.map { it.size })
        assertEquals(ImportResult(0, 2, 0), repo.importHevy(file, right, true))
    }

    @Test fun supersetRestsOnceAtTheEnd() = runBlocking {
        val ids = repo.exercises.first().map { it.id }.take(4)
        val routine = repo.saveRoutine(0, "Bras", ids.map { ExerciseDraft(it, sets = List(2) { SetDraft() }) }.link(1, 3))
        val w = repo.startWorkout(routine)
        suspend fun full() = repo.active.first()!!.full
        assertEquals(listOf(listOf(ids[0]), listOf(ids[1], ids[3]), listOf(ids[2])), full().blocks.map { b -> b.map { it.exercise.id } })
        val (x, y) = full().blocks[1]
        repo.setRest(x.item.id, 60)
        repo.setRest(y.item.id, 60)
        assertEquals("premier exercice fait : pas de chrono", 0, repo.check(x.sortedSets[0].id, 10.0, 10))
        assertEquals("tour fini", 60, repo.check(y.sortedSets[0].id, 10.0, 10))
        assertEquals("dans l'autre ordre aussi", 0, repo.check(y.sortedSets[1].id, 10.0, 10))
        assertEquals(60, repo.check(x.sortedSets[1].id, 10.0, 10))
        assertEquals("exercice seul", DEFAULT_REST_SECONDS, repo.check(full().blocks[0].single().sortedSets[0].id, 10.0, 10))

        repo.moveExercise(y.item.id, -1)
        assertEquals("le superset bouge en entier", listOf(ids[1], ids[3], ids[0], ids[2]), full().sortedExercises.map { it.exercise.id })
        repo.unlinkSuperset(x.item.id)
        assertEquals(4, full().blocks.size)
        repo.linkSuperset(x.item.id, full().sortedExercises.last().item.id)
        repo.finishWorkout(w)
        repo.repeatWorkout(w)
        assertEquals("ids[2] n'a pas été fait", listOf(ids[1], ids[3], ids[0]), full().sortedExercises.map { it.exercise.id })
    }

    @Test fun warmUpIsOnlyATimer() = runBlocking {
        val warmUp = repo.exercises.first().single { it.name == WARM_UP }
        val w = repo.startWorkout(null, now = 0)
        repo.addExercises(w, listOf(warmUp.id))
        suspend fun set() = repo.active.first()!!.full.exercises.single().sets.single()
        repo.startTimer(set().id, now = 10_000)
        repo.stopTimer(set().id, now = 100_000)
        assertEquals(90 to true, set().reps to set().done)
        repo.startTimer(set().id, now = 200_000)
        repo.finishWorkout(w, now = 210_000)
        val done = repo.history.first().single()
        assertEquals("reprend à 1:30, arrêté par la fin de séance", "1:40", done.doneSets.single().let { formatSet(it.weight, it.reps, Effort.TIMER) })
        assertEquals(0.0, done.volume, 0.0)
        assertEquals(emptyList<Any>(), muscleLoad(listOf(done)))
    }

    @Test fun folders() = runBlocking {
        val item = listOf(ExerciseDraft(repo.exercises.first().first().id))
        val (a, b, c) = listOf("Push", "Pull", "Legs").map { repo.saveRoutine(0, it, item) }
        suspend fun folders() = repo.routines.first().associate { it.routine.name to it.routine.folder }
        repo.saveFolder(null, "Ancien", listOf(a, b))
        repo.saveRoutine(a, "Push 2", item)
        assertEquals("modifier une routine la laisse dans son dossier", mapOf("Push 2" to "Ancien", "Pull" to "Ancien", "Legs" to ""), folders())
        repo.saveFolder("Ancien", "Archives", listOf(a, c))
        assertEquals(mapOf("Push 2" to "Archives", "Pull" to "", "Legs" to "Archives"), folders())
        repo.deleteFolder("Archives")
        assertEquals(setOf(""), folders().values.toSet())
    }

    /** Vraie base v3 sur disque, avec les anciens noms, ouverte par l'app : Room vérifie aussi le schéma obtenu. */
    @Test fun version3DataIsUpgraded() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = context.getDatabasePath("salleux.db").apply { parentFile!!.mkdirs() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null).use { v3 ->
            val schema = JSONObject(java.io.File("schemas/com.example.salleuxtracker.data.AppDatabase/3.json").readText()).getJSONObject("database")
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                fun run(sql: String) = v3.execSQL(sql.replace("\${TABLE_NAME}", e.getString("tableName")))
                run(e.getString("createSql"))
                e.optJSONArray("indices")?.let { for (n in 0 until it.length()) run(it.getJSONObject(n).getString("createSql")) }
            }
            schema.getJSONArray("setupQueries").let { for (i in 0 until it.length()) v3.execSQL(it.getString(i)) }
            listOf(
                "INSERT INTO exercises VALUES (1,'Curl pupitre','Biceps','Machine',0),(2,'Leg curl','Ischios','Machine',0),(3,'Leg curl allongé','Ischios','Machine',0),(4,'Échauffement','Autre','Autre',1),(5,'Mon exo','Dos','Autre',1)",
                "INSERT INTO workouts VALUES (1,'A',1000,2000,'',NULL,NULL)",
                "INSERT INTO workout_exercises VALUES (1,1,4,0,90,'1:57:30',1),(2,1,1,1,90,'4:28',1),(3,1,2,2,90,'',1),(4,1,3,3,90,'',1),(5,1,4,4,90,'4:08',1),(6,1,4,5,90,'Vélo 5:00',1)",
                "INSERT INTO workout_sets SELECT id,id,0,NULL,CASE WHEN exerciseId=4 THEN NULL ELSE 8 END,1,'NORMAL',NULL,NULL,0 FROM workout_exercises",
                "INSERT INTO routines VALUES (1,'A')",
                "INSERT INTO routine_exercises VALUES (1,1,4,0,90,'6:47')",
            ).forEach(v3::execSQL)
            v3.version = 3
        }
        val upgraded = AppDatabase.create(context)
        val r = GymRepository(upgraded)
        val all = r.exercises.first()
        assertEquals("catalogue + mon exo", 311, all.size)
        assertEquals("Curl pupitre machine", all.single { it.id == 1L }.name)
        val items = r.history.first().single().sortedExercises
        assertEquals("doublons réunis", listOf(4L, 1L, 3L, 3L, 4L, 4L), items.map { it.exercise.id })
        assertEquals(listOf(7050, 8, 8, 8, 248, null), items.map { it.sets.single().reps })
        assertEquals("une vraie note reste", listOf("", "4:28", "", "", "", "Vélo 5:00"), items.map { it.item.note })
        assertEquals(CARDIO to false, items[0].exercise.let { it.muscle to it.custom })
        assertEquals("", r.routines.first().single().items.single().item.note)
        upgraded.close()
    }

    @Test fun oldBackupGetsNewExercisesWithoutDuplicates() = runBlocking {
        val old = Exercise(7, "Développé couché", "Pectoraux", "Barre")
        repo.restore(Snapshot(listOf(old), emptyList(), emptyList()))
        val all = repo.exercises.first()
        assertEquals(310, all.size)
        assertEquals(listOf(old), all.filter { it.name == old.name })
    }

    /** Faux Google Sheets : applique le lot de requêtes puis resert les valeurs comme la vraie API. */
    private class FakeGoogle : Transport {
        val sheets = mutableMapOf(0 to ("Feuille 1" to JSONArray()))
        /** Fichiers de Drive, par id. */
        val files = linkedMapOf<String, JSONObject>()
        val written = mutableListOf<String>()
        var failWrites = false

        private fun drive(method: String, url: String, body: String?): String {
            val id = url.substringAfter("/files", "").substringBefore('?').trim('/')
            val sent = body?.let(::JSONObject)
            if (method == "POST") {
                val new = "f${files.size + 1}"
                files[new] = sent!!.put("id", new)
                return JSONObject().put("id", new).toString()
            }
            if (method == "PATCH") {
                val file = files.getValue(id)
                sent!!.keys().forEach { k ->
                    if (k == "appProperties") sent.getJSONObject(k).let { p -> p.keys().forEach { file.getJSONObject(k).put(it, p.get(it)) } } else file.put(k, sent.get(k))
                }
                url.substringAfter("addParents=", "").substringBefore('&').takeIf { it.isNotEmpty() }?.let { file.put("parents", JSONArray().put(it)) }
                return "{}"
            }
            if (id.isNotEmpty()) return files.getValue(id).toString()
            val marker = java.net.URLDecoder.decode(url, "UTF-8").substringAfter("key='").substringBefore("'")
            return JSONObject().put("files", JSONArray(files.values.filter { !it.optBoolean("trashed") && it.getJSONObject("appProperties").has(marker) })).toString()
        }

        override fun request(method: String, url: String, body: String?): String {
            if ("/drive/" in url) return drive(method, url, body)
            if (method == "POST") {
                if (failWrites) throw java.io.IOException("coupure")
                written += url.substringAfter("spreadsheets/").substringBefore(':')
            }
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

    /** Une copie par semaine, deux archives à deux semaines d'écart, pendant dix semaines d'usage quotidien. */
    @Test fun backupsRotate() = runBlocking {
        val day = 24 * 3_600_000L
        val start = 1_798_460_000_000
        val google = FakeGoogle()
        val api = SheetsApi(google)
        val data = SheetsCodec().encode(repo.snap())
        google.files["old"] = JSONObject().put("id", "old").put("name", "Salleux tracker").put("modifiedTime", "2026-12-28T10:00:00.000Z")
            .put("parents", JSONArray().put("root")).put("appProperties", JSONObject().put(SheetsApi.MARKER, "1"))
        assertTrue(api.backups().single().legacy)

        var last = api.refresh(data, start, "old", force = false)
        assertEquals("l'ancien fichier devient la copie de la semaine, dans le dossier", "old" to last.folderId, last.weekId to google.files.getValue("old").getJSONArray("parents").getString(0))
        for (d in 1..70) {
            val now = start + d * day
            last = api.refresh(data, now, last.weekId, force = false)
            val files = api.backups()
            assertEquals(1, files.count { it.kind == CopyKind.WEEK })
            val archives = files.filter { it.kind == CopyKind.ARCHIVE }.map { (now - it.savedAt) / day }.sorted()
            assertEquals(if (d < 14) 1 else 2, archives.size)
            assertTrue("jour $d : $archives", archives.first() < 14 && archives.last() < 28)
            assertTrue(now - last.weekAt < 7 * day)
        }
        assertEquals("onze copies de la semaine, six archives", 11 to 6, google.written.count { it == "old" } to google.written.count { it != "old" })
        assertEquals("un seul dossier", 1, google.files.values.count { it.getJSONObject("appProperties").has(SheetsApi.FOLDER) })

        api.refresh(data, start + 70 * day + 1, last.weekId, force = true)
        assertEquals("à la demande : seulement la copie de la semaine", 18, google.written.size)
    }

    @Test fun interruptedArchiveIsReusedAndOldOnesKept() = runBlocking {
        val day = 24 * 3_600_000L
        val google = FakeGoogle()
        val api = SheetsApi(google)
        val data = SheetsCodec().encode(repo.snap())
        val week = api.refresh(data, 100 * day, null, false).weekId
        api.refresh(data, 114 * day, week, false)
        google.failWrites = true
        repeat(3) { runCatching { api.refresh(data, 128 * day, week, false) } }
        assertEquals("deux archives complètes, une seule inachevée", listOf(0L, 100 * day, 114 * day), api.backups().filter { it.kind == CopyKind.ARCHIVE }.map { it.savedAt }.sorted())
        google.failWrites = false
        api.refresh(data, 129 * day, week, false)
        assertEquals(listOf(114 * day, 129 * day), api.backups().filter { it.kind == CopyKind.ARCHIVE }.map { it.savedAt }.sorted())
    }

    @Test fun backupKeepsTheFirstName() = runBlocking {
        val api = SheetsApi(FakeGoogle())
        val data = SheetsCodec().encode(repo.snap())
        val week = api.refresh(data, 1_798_460_000_000, null, true).weekId
        assertEquals("sauvegarde d'avant, sans prénom", setOf(""), api.backups().map { it.name }.toSet())
        api.refresh(data, 1_798_460_001_000, week, true, "Zoé")
        val saved = api.backups().single { it.kind == CopyKind.WEEK }.name

        val profile = Profile(InstrumentationRegistry.getInstrumentation().targetContext)
        profile.restoreName("")
        assertEquals("toujours à demander", null, profile.name.value)
        profile.setName("")
        profile.restoreName(saved)
        assertEquals("Zoé", profile.name.value)
        profile.restoreName("Autre")
        assertEquals("celui du téléphone est gardé", "Zoé", profile.name.value)
        assertEquals("Zoé", Profile(InstrumentationRegistry.getInstrumentation().targetContext).name.value)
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
