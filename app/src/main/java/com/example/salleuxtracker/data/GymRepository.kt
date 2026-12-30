package com.example.salleuxtracker.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

const val DEFAULT_REST_SECONDS = 90
const val FREE_WORKOUT = "Séance libre"

data class ActiveWorkout(
    val full: WorkoutFull,
    /** Dernières séries réalisées, par id d'exercice, converties en poids affichés sur la poulie du jour. */
    val previous: Map<Long, List<WorkoutSet>> = emptyMap(),
    /** Séries qui battent un record, par id. */
    val prs: Map<Long, RecordKind> = emptyMap(),
)

class GymRepository(private val db: AppDatabase) {
    private val dao = db.dao()

    val exercises = dao.exercises()
    val routines = dao.routines()
    val history = dao.history()
    val active: Flow<ActiveWorkout?> = dao.activeWorkout().map { full ->
        full?.let {
            val previous = it.exercises.distinctBy { e -> e.exercise.id }.associate { e ->
                val last = dao.previousExercise(e.exercise.id)
                e.exercise.id to last?.sortedSets.orEmpty().map { s ->
                    s.copy(weight = s.weight?.let { w -> convertLoad(w, last!!.item.loadFactor, e.item.loadFactor) })
                }
            }
            ActiveWorkout(it, previous, findRecords(it, dao.records(it.workout.startedAt)))
        }
    }

    /** Séance terminée, ouverte pour modification. */
    fun finished(id: Long): Flow<ActiveWorkout?> = dao.workoutFlow(id).map { it?.let { w -> ActiveWorkout(w, prs = findRecords(w, dao.records(w.workout.startedAt))) } }

    fun loggedSets(exerciseId: Long) = dao.loggedSets(exerciseId)
    suspend fun createExercise(name: String, muscle: String, equipment: String) =
        dao.insert(Exercise(name = name.trim(), muscle = muscle, equipment = equipment, custom = true))

    /** Correspondances déjà utilisées sur cet exercice. */
    fun factors(exerciseId: Long) = dao.factors(exerciseId)
    suspend fun setFactor(workoutExerciseId: Long, factor: Double) = dao.setFactor(workoutExerciseId, factor)
    suspend fun setMachineSettings(exerciseId: Long, settings: List<MachineSetting>) = dao.setSettings(exerciseId, settings.encoded())

    // Routines

    suspend fun routine(id: Long) = dao.routine(id)
    suspend fun deleteRoutine(id: Long) = dao.deleteRoutine(id)

    /** Crée la routine si [id] vaut 0, sinon remplace son contenu. */
    suspend fun saveRoutine(id: Long, name: String, items: List<ExerciseDraft>): Long = db.withTransaction {
        val routineId = if (id == 0L) dao.insert(Routine(name = name)) else id.also { dao.renameRoutine(it, name) }
        dao.clearRoutine(routineId)
        items.forEachIndexed { i, e ->
            val itemId = dao.insert(
                RoutineExercise(routineId = routineId, exerciseId = e.exerciseId, position = i, restSeconds = e.restSeconds, note = e.note, superset = e.superset),
            )
            dao.insertRoutineSets(
                e.sets.mapIndexed { p, s ->
                    RoutineSet(routineExerciseId = itemId, position = p, type = s.type, weight = s.weight, reps = s.reps)
                },
            )
        }
        routineId
    }

    suspend fun duplicateRoutine(id: Long) = dao.routine(id)?.let { r ->
        val copy = saveRoutine(0, "${r.routine.name} (copie)", r.sortedItems.map { it.toDraft() })
        dao.setFolder(listOf(copy), r.routine.folder)
    }

    /** Range exactement ces routines dans [name] ; [old] est le nom actuel du dossier s'il existe déjà. */
    suspend fun saveFolder(old: String?, name: String, routines: List<Long>) = db.withTransaction {
        old?.let { dao.clearFolder(it) }
        dao.setFolder(routines, name.trim())
    }
    suspend fun setFolder(routineId: Long, folder: String) = dao.setFolder(listOf(routineId), folder)
    suspend fun deleteFolder(name: String) = dao.clearFolder(name)

    suspend fun routineFromWorkout(workoutId: Long, name: String) = dao.workout(workoutId)?.let { w ->
        saveRoutine(0, name, w.sortedExercises.map { it.toDraft() })
    }

    // Séances

    /** Démarre une séance ; sans effet si une autre est déjà en cours. */
    suspend fun startWorkout(routineId: Long?, now: Long = System.currentTimeMillis()): Long {
        val routine = routineId?.let { dao.routine(it) }
        return start(routine?.routine?.name ?: FREE_WORKOUT, routineId, routine?.sortedItems.orEmpty().map { it.toDraft() }, now)
    }

    /** Relance une séance passée avec les mêmes exercices et charges. */
    suspend fun repeatWorkout(workoutId: Long, now: Long = System.currentTimeMillis()): Long? = dao.workout(workoutId)?.let { w ->
        start(w.workout.name, null, w.sortedExercises.map { it.toDraft() }, now)
    }

    private suspend fun start(name: String, routineId: Long?, items: List<ExerciseDraft>, now: Long): Long = db.withTransaction {
        dao.activeId()?.let { return@withTransaction it }
        val id = dao.insert(Workout(name = name, startedAt = now, routineId = routineId))
        items.forEach { addExercise(id, it) }
        id
    }

    suspend fun addExercises(workoutId: Long, exerciseIds: List<Long>) = db.withTransaction {
        exerciseIds.forEach { id ->
            val previous = dao.previousExercise(id)?.sortedSets.orEmpty().map { SetDraft(it.type, null, null) }
            addExercise(workoutId, ExerciseDraft(id, sets = previous.ifEmpty { listOf(SetDraft(reps = null)) }))
        }
    }

    private suspend fun addExercise(workoutId: Long, draft: ExerciseDraft) {
        val id = dao.insert(
            WorkoutExercise(
                workoutId = workoutId, exerciseId = draft.exerciseId, position = dao.nextExercisePosition(workoutId),
                restSeconds = draft.restSeconds, note = draft.note, superset = draft.superset,
                loadFactor = dao.lastFactor(draft.exerciseId) ?: 1.0,
            ),
        )
        dao.insertSets(
            draft.sets.mapIndexed { i, s ->
                WorkoutSet(workoutExerciseId = id, position = i, type = s.type.takeIf { it != SetType.FAILURE } ?: SetType.NORMAL, targetWeight = s.weight, targetReps = s.reps)
            },
        )
    }

    suspend fun removeExercise(id: Long) = dao.deleteWorkoutExercise(id)
    suspend fun replaceExercise(id: Long, exerciseId: Long) = db.withTransaction {
        dao.replaceExercise(id, exerciseId)
        dao.setFactor(id, dao.lastFactor(exerciseId) ?: 1.0)
    }
    suspend fun setExerciseNote(id: Long, note: String) = dao.setExerciseNote(id, note)
    suspend fun setWorkoutNote(id: Long, note: String) = dao.setWorkoutNote(id, note)
    suspend fun renameWorkout(id: Long, name: String) = dao.renameWorkout(id, name)

    private suspend fun arrange(id: Long, change: List<WorkoutExercise>.(Int) -> List<WorkoutExercise>) = db.withTransaction {
        val list = dao.siblings(id)
        dao.updateWorkoutExercises(list.change(list.indexOfFirst { it.id == id }).mapIndexed { i, e -> e.copy(position = i) })
    }

    /** Déplace l'exercice, ou son superset entier, d'un cran vers le haut (-1) ou le bas (+1). */
    suspend fun moveExercise(id: Long, delta: Int) = arrange(id) { moveBlock(it, delta) }
    suspend fun linkSuperset(id: Long, other: Long) = arrange(id) { i -> link(i, indexOfFirst { it.id == other }) }
    suspend fun unlinkSuperset(id: Long) = arrange(id) { unlink(it) }

    suspend fun addSet(workoutExerciseId: Long) = db.withTransaction {
        dao.insertSets(
            listOf(WorkoutSet(workoutExerciseId = workoutExerciseId, position = dao.nextSetPosition(workoutExerciseId))),
        )
    }

    suspend fun deleteSet(id: Long) = dao.deleteSet(id)
    suspend fun setWeight(id: Long, weight: Double?) = dao.setWeight(id, weight)
    suspend fun setReps(id: Long, reps: Int?) = dao.setReps(id, reps)
    suspend fun setType(id: Long, type: SetType) = dao.setType(id, type)
    suspend fun setRest(workoutExerciseId: Long, seconds: Int) = dao.setRest(workoutExerciseId, seconds)

    /** Valide la série et renvoie le repos à lancer, en secondes ; 0 = aucun. */
    suspend fun check(id: Long, weight: Double?, reps: Int?): Int = db.withTransaction {
        dao.check(id, weight, reps)
        dao.workoutOfSet(id)?.let { dao.workout(it) }?.let { restAfter(it, id) } ?: 0
    }
    suspend fun uncheck(id: Long) = dao.uncheck(id)
    suspend fun startTimer(id: Long, now: Long = System.currentTimeMillis()) = dao.startTimer(id, now)
    suspend fun stopTimer(id: Long, now: Long = System.currentTimeMillis()) = dao.stopTimer(id, now)

    /** Corrige la durée ; null remet le chrono à zéro. */
    suspend fun setTimer(id: Long, seconds: Int?) = dao.setTimer(id, seconds)

    /** Enregistre la séance en ne gardant que les séries validées. */
    suspend fun finishWorkout(id: Long, updateRoutine: Boolean = false, now: Long = System.currentTimeMillis()) = db.withTransaction {
        dao.stopTimers(id, now)
        val full = dao.workout(id) ?: return@withTransaction
        if (updateRoutine) updateRoutineLoads(full)
        dao.markRecords(id, findRecords(full, dao.records(full.workout.startedAt)).keys.toList())
        cleanWorkout(id)
        dao.markFinished(id, now)
    }

    /** Retire les séries non validées et les exercices vides. */
    suspend fun cleanWorkout(id: Long) = db.withTransaction {
        dao.deleteUndoneSets(id)
        dao.deleteEmptyExercises(id)
    }

    /** Fin de modification d'une séance passée : ses records et ceux d'après ont pu changer. */
    suspend fun closeEdit(id: Long) = db.withTransaction {
        cleanWorkout(id)
        refreshRecords()
    }

    /** Reporte dans la routine les charges réalisées, sans toucher à sa structure. */
    private suspend fun updateRoutineLoads(workout: WorkoutFull) {
        val routine = workout.workout.routineId?.let { dao.routine(it) } ?: return
        val performed = workout.sortedExercises.toMutableList()
        routine.sortedItems.forEach { item ->
            val match = performed.firstOrNull { it.exercise.id == item.exercise.id } ?: return@forEach
            performed.remove(match)
            val done = match.sets.filter { it.done }.associateBy { it.position }
            dao.updateRoutineSets(item.sets.mapNotNull { s -> done[s.position]?.let { s.copy(weight = it.weight?.times(match.item.loadFactor), reps = it.reps) } })
        }
    }

    suspend fun deleteWorkout(id: Long) = db.withTransaction {
        dao.deleteWorkout(id)
        refreshRecords()
    }

    /** Recalcule les records : retirer ou insérer une séance passée change ceux d'après. */
    suspend fun refreshRecords() = db.withTransaction {
        val workouts = dao.allFinished()
        val records = allRecords(workouts)
        workouts.forEach { w ->
            val ids = records.getValue(w.workout.id).keys
            if (ids != w.exercises.flatMap { it.sets }.filter { it.pr }.map { it.id }.toSet()) dao.markRecords(w.workout.id, ids.toList())
        }
    }

    // Données

    suspend fun clearHistory() = dao.clearWorkouts()

    /** Revient à une app neuve. */
    suspend fun clearAll() = db.withTransaction {
        dao.clearWorkouts()
        dao.clearRoutines()
        dao.clearCustomExercises()
        dao.clearSettings()
    }

    /**
     * Ajoute les séances Hevy absentes de l'app, et redonne à celles déjà importées l'exercice choisi pour chaque titre.
     * [targets] : exercice de chaque titre Hevy, créé s'il n'a pas d'id.
     */
    suspend fun importHevy(workouts: List<HevyWorkout>, targets: Map<String, Exercise>, withRoutines: Boolean): ImportResult = db.withTransaction {
        val byTitle = targets.mapValues { (_, e) -> if (e.id != 0L) e else e.copy(id = dao.insert(e)) }
        val known = dao.allFinished().associateBy { it.workout.startedAt / 60_000 }
        val corrected = correctImported(workouts, known, byTitle)
        val fresh = workouts.filter { it.start / 60_000 !in known }
        val ids = fresh.map { w ->
            val id = dao.insert(Workout(name = w.title, startedAt = w.start, finishedAt = w.end, note = w.note))
            w.exercises.forEachIndexed { i, e ->
                val target = byTitle.getValue(e.title)
                val (note, sets) = e.toDraft(target)
                val itemId = dao.insert(WorkoutExercise(workoutId = id, exerciseId = target.id, position = i, restSeconds = DEFAULT_REST_SECONDS, note = note, superset = e.superset))
                dao.insertSets(sets.mapIndexed { p, s -> WorkoutSet(workoutExerciseId = itemId, position = p, weight = s.weight, reps = s.reps, done = true, type = s.type) })
            }
            id
        }
        refreshRecords()
        if (withRoutines) {
            val names = dao.allRoutines().map { it.routine.name }.toSet()
            // Faites au moins deux fois, dont une dans les deux derniers mois de l'export.
            val recent = (fresh.maxOfOrNull { it.start } ?: 0) - 60L * 24 * 3600 * 1000
            fresh.zip(ids).groupBy { it.first.title }.filter { (name, list) -> name !in names && list.size >= 2 && list.last().first.start >= recent }
                .forEach { (name, list) -> routineFromWorkout(list.last().second, name) }
        }
        ImportResult(fresh.size, workouts.size - fresh.size, corrected)
    }

    /** Une séance modifiée depuis dans l'app (exercices ou séries différents) n'est pas touchée. Les routines tirées de ces séances suivent. */
    private suspend fun correctImported(workouts: List<HevyWorkout>, known: Map<Long, WorkoutFull>, byTitle: Map<String, Exercise>): Int {
        val changes = workouts.mapNotNull { w ->
            val mine = known[w.start / 60_000]?.sortedExercises ?: return@mapNotNull null
            val same = mine.size == w.exercises.size && mine.zip(w.exercises).all { (a, b) -> a.sortedSets.map { it.weight } == b.sets.map { it.weight } }
            if (same) Triple(w.title, mine, w.exercises.map { byTitle.getValue(it.title).id to it.superset }) else null
        }
        var corrected = 0
        changes.forEach { (_, mine, target) ->
            val items = mine.zip(target).filter { (e, t) -> e.item.exerciseId != t.first || (e.item.superset == 0 && t.second != 0) }
            if (items.isEmpty()) return@forEach
            corrected++
            dao.updateWorkoutExercises(items.map { (e, t) -> e.item.copy(exerciseId = t.first, superset = e.item.superset.takeIf { it != 0 } ?: t.second) })
        }
        dao.allRoutines().forEach { r ->
            val items = r.sortedItems.map { it.item }
            val source = changes.lastOrNull { (title, mine, _) -> title == r.routine.name && mine.map { it.item.exerciseId } == items.map { it.exerciseId } } ?: return@forEach
            dao.updateRoutineExercises(items.zip(source.third) { e, t -> e.copy(exerciseId = t.first, superset = e.superset.takeIf { it != 0 } ?: t.second) })
        }
        return corrected
    }

    // Sauvegarde

    suspend fun snapshot(exercises: List<Exercise>) = db.withTransaction {
        Snapshot(exercises, dao.allRoutines(), dao.allFinished())
    }

    /** Remplace toutes les données locales. Tout ou rien. */
    suspend fun restore(s: Snapshot) = db.withTransaction {
        check(dao.activeId() == null) { "Termine la séance en cours avant de restaurer." }
        dao.clearWorkouts()
        dao.clearRoutines()
        dao.clearExercises()
        dao.insertExercises(s.exercises)
        s.routines.forEach { r ->
            dao.insert(r.routine)
            r.items.forEach { e ->
                val id = dao.insert(e.item.copy(id = 0))
                dao.insertRoutineSets(e.sets.map { it.copy(id = 0, routineExerciseId = id) })
            }
        }
        s.workouts.forEach { w ->
            dao.insert(w.workout)
            w.exercises.forEach { e ->
                val id = dao.insert(e.item.copy(id = 0))
                dao.insertSets(e.sets.map { it.copy(id = 0, workoutExerciseId = id) })
            }
        }
        // Une sauvegarde ancienne peut précéder des changements du catalogue.
        alignCatalog(db.openHelper.writableDatabase)
    }
}

fun RoutineExerciseFull.toDraft() =
    ExerciseDraft(item.exerciseId, item.restSeconds, item.note, sortedSets.map { SetDraft(it.type, it.weight, it.reps) }, item.superset)

/** Une routine s'utilise dans toutes les salles : ses poids sont en kilos réels. */
private fun WorkoutExerciseFull.toDraft() =
    ExerciseDraft(item.exerciseId, item.restSeconds, item.note, sortedSets.map { SetDraft(it.type, it.weight?.times(item.loadFactor), it.reps) }, item.superset)
