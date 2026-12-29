package com.example.salleuxtracker.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

const val DEFAULT_REST_SECONDS = 90

data class ActiveWorkout(
    val full: WorkoutFull,
    /** Dernières séries réalisées, par id d'exercice, converties en poids affichés sur la poulie du jour. */
    val previous: Map<Long, List<WorkoutSet>> = emptyMap(),
    /** Ids des séries qui battent un record. */
    val prs: Set<Long> = emptySet(),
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
    fun finished(id: Long): Flow<ActiveWorkout?> = dao.workoutFlow(id).map { it?.let { w -> ActiveWorkout(w) } }

    fun loggedSets(exerciseId: Long) = dao.loggedSets(exerciseId)
    suspend fun createExercise(name: String, muscle: String, equipment: String) =
        dao.insert(Exercise(name = name.trim(), muscle = muscle, equipment = equipment, custom = true))

    // Salles

    val gyms = dao.gyms()
    val scales = dao.scales()

    /** Crée une salle et, si besoin, y rattache la séance [workoutId]. */
    suspend fun addGym(name: String, workoutId: Long? = null): Long = db.withTransaction {
        val id = dao.insert(Gym(name = name.trim()))
        workoutId?.let { setWorkoutGym(it, id) }
        id
    }
    suspend fun renameGym(id: Long, name: String) = dao.renameGym(id, name.trim())

    /** Les séances faites dans cette salle gardent leurs équivalences de poids. */
    suspend fun deleteGym(id: Long) = db.withTransaction {
        dao.leaveGym(id)
        dao.deleteGym(id)
    }
    suspend fun setWorkoutGym(workoutId: Long, gymId: Long?) = db.withTransaction {
        dao.setWorkoutGym(workoutId, gymId)
        dao.refreshFactors(0, workoutId, 0)
    }

    /** Règle une poulie, ou toutes celles de la salle ; les séances déjà faites dans cette salle suivent. */
    suspend fun setPulley(gymId: Long, exerciseId: Long, factor: Double, all: Boolean) = db.withTransaction {
        if (all) {
            dao.clearScales(gymId)
            dao.setPulleyFactor(gymId, factor)
        } else {
            dao.upsert(PulleyScale(gymId, exerciseId, factor))
        }
        dao.refreshFactors(0, 0, gymId)
    }

    // Routines

    suspend fun routine(id: Long) = dao.routine(id)
    suspend fun deleteRoutine(id: Long) = dao.deleteRoutine(id)

    /** Crée la routine si [id] vaut 0, sinon remplace son contenu. */
    suspend fun saveRoutine(id: Long, name: String, items: List<ExerciseDraft>): Long = db.withTransaction {
        val routineId = if (id == 0L) dao.insert(Routine(name = name)) else id.also { dao.update(Routine(it, name)) }
        dao.clearRoutine(routineId)
        items.forEachIndexed { i, e ->
            val itemId = dao.insert(
                RoutineExercise(routineId = routineId, exerciseId = e.exerciseId, position = i, restSeconds = e.restSeconds, note = e.note),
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
        saveRoutine(0, "${r.routine.name} (copie)", r.sortedItems.map { it.toDraft() })
    }

    suspend fun routineFromWorkout(workoutId: Long, name: String) = dao.workout(workoutId)?.let { w ->
        saveRoutine(0, name, w.sortedExercises.map { it.toDraft() })
    }

    // Séances

    /** Démarre une séance ; sans effet si une autre est déjà en cours. */
    suspend fun startWorkout(routineId: Long?, now: Long = System.currentTimeMillis()): Long {
        val routine = routineId?.let { dao.routine(it) }
        return start(routine?.routine?.name ?: "Séance libre", routineId, routine?.sortedItems.orEmpty().map { it.toDraft() }, now)
    }

    /** Relance une séance passée avec les mêmes exercices et charges. */
    suspend fun repeatWorkout(workoutId: Long, now: Long = System.currentTimeMillis()): Long? = dao.workout(workoutId)?.let { w ->
        start(w.workout.name, null, w.sortedExercises.map { it.toDraft() }, now)
    }

    private suspend fun start(name: String, routineId: Long?, items: List<ExerciseDraft>, now: Long): Long = db.withTransaction {
        dao.activeId()?.let { return@withTransaction it }
        val id = dao.insert(Workout(name = name, startedAt = now, routineId = routineId, gymId = dao.lastGymId()))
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
                restSeconds = draft.restSeconds, note = draft.note,
            ),
        )
        dao.insertSets(
            draft.sets.mapIndexed { i, s ->
                WorkoutSet(workoutExerciseId = id, position = i, type = s.type, targetWeight = s.weight, targetReps = s.reps)
            },
        )
        dao.refreshFactors(id, 0, 0)
    }

    suspend fun removeExercise(id: Long) = dao.deleteWorkoutExercise(id)
    suspend fun replaceExercise(id: Long, exerciseId: Long) = db.withTransaction {
        dao.replaceExercise(id, exerciseId)
        dao.refreshFactors(id, 0, 0)
    }
    suspend fun setExerciseNote(id: Long, note: String) = dao.setExerciseNote(id, note)
    suspend fun setWorkoutNote(id: Long, note: String) = dao.setWorkoutNote(id, note)
    suspend fun renameWorkout(id: Long, name: String) = dao.renameWorkout(id, name)

    /** Déplace l'exercice d'un cran vers le haut (-1) ou le bas (+1). */
    suspend fun moveExercise(id: Long, delta: Int) = db.withTransaction {
        val list = dao.siblings(id).toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in list.indices) return@withTransaction
        list.add(to, list.removeAt(from))
        dao.updateWorkoutExercises(list.mapIndexed { i, e -> e.copy(position = i) })
    }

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
    suspend fun check(id: Long, weight: Double?, reps: Int?) = dao.check(id, weight, reps)
    suspend fun uncheck(id: Long) = dao.uncheck(id)

    /** Enregistre la séance en ne gardant que les séries validées. */
    suspend fun finishWorkout(id: Long, updateRoutine: Boolean = false, now: Long = System.currentTimeMillis()) = db.withTransaction {
        val full = dao.workout(id) ?: return@withTransaction
        if (updateRoutine) updateRoutineLoads(full)
        dao.markRecords(id, findRecords(full, dao.records(full.workout.startedAt)).toList())
        cleanWorkout(id)
        dao.markFinished(id, now)
    }

    /** Retire les séries non validées et les exercices vides. */
    suspend fun cleanWorkout(id: Long) = db.withTransaction {
        dao.deleteUndoneSets(id)
        dao.deleteEmptyExercises(id)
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

    suspend fun deleteWorkout(id: Long) = dao.deleteWorkout(id)

    // Sauvegarde

    suspend fun snapshot(exercises: List<Exercise>) = db.withTransaction {
        Snapshot(exercises, dao.allRoutines(), dao.allFinished(), dao.allGyms(), dao.allScales())
    }

    /** Remplace toutes les données locales. Tout ou rien. */
    suspend fun restore(s: Snapshot) = db.withTransaction {
        check(dao.activeId() == null) { "Termine la séance en cours avant de restaurer." }
        dao.clearWorkouts()
        dao.clearRoutines()
        dao.clearGyms()
        dao.clearExercises()
        dao.insertExercises(s.exercises)
        s.gyms.forEach { dao.insert(it) }
        s.scales.forEach { dao.upsert(it) }
        // Une sauvegarde ancienne peut précéder l'ajout de certains exercices.
        val names = s.exercises.map { it.name }.toSet()
        dao.insertExercises(catalog.filter { it.name !in names }.map { Exercise(name = it.name, muscle = it.muscle, equipment = it.equipment) })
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
    }
}

fun RoutineExerciseFull.toDraft() =
    ExerciseDraft(item.exerciseId, item.restSeconds, item.note, sortedSets.map { SetDraft(it.type, it.weight, it.reps) })

/** Une routine s'utilise dans toutes les salles : ses poids sont en kilos réels. */
private fun WorkoutExerciseFull.toDraft() =
    ExerciseDraft(item.exerciseId, item.restSeconds, item.note, sortedSets.map { SetDraft(it.type, it.weight?.times(item.loadFactor), it.reps) })
