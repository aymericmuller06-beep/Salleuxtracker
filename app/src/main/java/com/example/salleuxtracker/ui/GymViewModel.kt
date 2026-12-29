package com.example.salleuxtracker.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.salleuxtracker.SalleuxApp
import com.example.salleuxtracker.data.ExerciseDraft
import com.example.salleuxtracker.data.GymRepository
import com.example.salleuxtracker.data.SetType
import com.example.salleuxtracker.data.Suggestion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.Collator
import java.util.Locale

class GymViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SalleuxApp
    private val repo = app.repository
    val rest = app.rest
    val backup = app.backup

    // Les écritures passent une par une, dans l'ordre des actions, et survivent à la fermeture de l'écran.
    private val writes = Mutex()
    private fun write(sync: Boolean = false, block: suspend GymRepository.() -> Unit) {
        app.scope.launch {
            writes.withLock { repo.block() }
            if (sync) backup.requestSync()
        }
    }

    private fun <T> Flow<T>.state(initial: T) =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val exercises = repo.exercises.map { list ->
        val collator = Collator.getInstance(Locale.FRENCH)
        list.sortedWith { a, b -> collator.compare(a.name, b.name) }
    }.state(emptyList())
    val routines = repo.routines.state(emptyList())
    val history = repo.history.state(emptyList())
    val active = repo.active.state(null)

    /** Faux tant que la base n'a pas été lue : évite d'afficher « Aucune routine » au lancement. */
    val ready = combine(repo.routines, repo.history, repo.active) { _, _, _ -> true }.state(false)

    fun finished(id: Long) = repo.finished(id)
    fun loggedSets(exerciseId: Long) = repo.loggedSets(exerciseId)
    fun createExercise(name: String, muscle: String, equipment: String) = write(true) { createExercise(name, muscle, equipment) }

    val gyms = repo.gyms.state(emptyList())
    val scales = repo.scales.state(emptyList())
    fun addGym(name: String, workoutId: Long? = null) = write(true) { addGym(name, workoutId) }
    fun renameGym(id: Long, name: String) = write(true) { renameGym(id, name) }
    fun deleteGym(id: Long) = write(true) { deleteGym(id) }
    fun setWorkoutGym(workoutId: Long, gymId: Long?) = write { setWorkoutGym(workoutId, gymId) }
    fun setPulley(gymId: Long, exerciseId: Long, factor: Double, all: Boolean) = write(true) { setPulley(gymId, exerciseId, factor, all) }

    suspend fun loadRoutine(id: Long) = repo.routine(id)
    fun saveRoutine(id: Long, name: String, items: List<ExerciseDraft>) = write(true) { saveRoutine(id, name, items) }
    fun duplicateRoutine(id: Long) = write(true) { duplicateRoutine(id) }
    fun routineFromWorkout(id: Long, name: String) = write(true) { routineFromWorkout(id, name) }
    fun deleteRoutine(id: Long) = write(true) { deleteRoutine(id) }

    fun startWorkout(routineId: Long?) = write { startWorkout(routineId) }
    fun repeatWorkout(id: Long) = write { repeatWorkout(id) }
    fun finishWorkout(id: Long, updateRoutine: Boolean, onDone: () -> Unit) {
        rest.stop()
        write(true) {
            finishWorkout(id, updateRoutine)
            onDone()
        }
    }
    fun closeEdit(id: Long) = write(true) { cleanWorkout(id) }
    fun deleteWorkout(id: Long) = write(true) { deleteWorkout(id) }
    fun discardActive(id: Long) {
        rest.stop()
        write { deleteWorkout(id) }
    }

    fun renameWorkout(id: Long, name: String) = write { renameWorkout(id, name) }
    fun setWorkoutNote(id: Long, note: String) = write { setWorkoutNote(id, note) }
    fun setExerciseNote(id: Long, note: String) = write { setExerciseNote(id, note) }
    fun addExercises(workoutId: Long, ids: List<Long>) = write { addExercises(workoutId, ids) }
    fun replaceExercise(id: Long, exerciseId: Long) = write { replaceExercise(id, exerciseId) }
    fun moveExercise(id: Long, delta: Int) = write { moveExercise(id, delta) }
    fun removeExercise(id: Long) = write { removeExercise(id) }
    fun addSet(workoutExerciseId: Long) = write { addSet(workoutExerciseId) }
    fun deleteSet(id: Long) = write { deleteSet(id) }
    fun setWeight(id: Long, weight: Double?) = write { setWeight(id, weight) }
    fun setReps(id: Long, reps: Int?) = write { setReps(id, reps) }
    fun setType(id: Long, type: SetType) = write { setType(id, type) }
    fun setRest(workoutExerciseId: Long, seconds: Int) = write { setRest(workoutExerciseId, seconds) }
    fun uncheck(id: Long) = write { uncheck(id) }
    fun check(id: Long, suggestion: Suggestion, restSeconds: Int) {
        write { check(id, suggestion.weight, suggestion.reps) }
        if (restSeconds > 0) rest.start(restSeconds)
    }
}
