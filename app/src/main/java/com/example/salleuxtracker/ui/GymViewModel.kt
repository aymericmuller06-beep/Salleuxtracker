package com.example.salleuxtracker.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.salleuxtracker.SalleuxApp
import com.example.salleuxtracker.data.Exercise
import com.example.salleuxtracker.data.ExerciseDraft
import com.example.salleuxtracker.data.GymRepository
import com.example.salleuxtracker.data.HevyFormatException
import com.example.salleuxtracker.data.HevyMatch
import com.example.salleuxtracker.data.HevyWorkout
import com.example.salleuxtracker.data.ImportResult
import com.example.salleuxtracker.data.MachineSetting
import com.example.salleuxtracker.data.SetType
import com.example.salleuxtracker.data.Suggestion
import com.example.salleuxtracker.data.matchHevy
import com.example.salleuxtracker.data.newExercise
import com.example.salleuxtracker.data.parseHevy
import java.io.IOException
import java.text.Collator
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class GymViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SalleuxApp
    private val repo = app.repository
    val rest = app.rest
    val sound = app.sound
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

    private val prefs = application.getSharedPreferences("profile", Context.MODE_PRIVATE)
    private val _name = MutableStateFlow(prefs.getString("name", null))

    /** Prénom affiché à l'accueil : null = jamais demandé, vide = refusé. */
    val name = _name.asStateFlow()
    fun setName(name: String) {
        _name.value = name.trim()
        prefs.edit { putString("name", name.trim()) }
    }
    private val _openFolders = MutableStateFlow(prefs.getStringSet("folders", null).orEmpty().toSet())
    val openFolders = _openFolders.asStateFlow()
    fun toggleFolder(name: String) {
        _openFolders.update { if (name in it) it - name else it + name }
        prefs.edit { putStringSet("folders", _openFolders.value) }
    }

    val exercises = repo.exercises.map { list ->
        val collator = Collator.getInstance(Locale.FRENCH)
        list.sortedWith { a, b -> collator.compare(a.name, b.name) }
    }.flowOn(Dispatchers.Default).state(emptyList())

    /** Ce qui a déjà été lu dans la base, parmi les trois listes suivantes. */
    private val loaded = MutableStateFlow(emptySet<String>())
    private fun <T> Flow<T>.marked(name: String) = onEach { loaded.update { it + name } }
    val routines = repo.routines.marked("routines").state(emptyList())
    val history = repo.history.marked("history").state(emptyList())
    val active = repo.active.marked("active").state(null)

    /** Faux tant que la base n'a pas été lue : évite d'afficher « Aucune routine » au lancement. Passe par les listes partagées, pour ne lire la base qu'une fois. */
    val ready = combine(routines, history, active, loaded) { _, _, _, done -> done.size == 3 }.state(false)

    init {
        // Les records de reps et de durée n'existaient pas : les séances déjà faites sont recalculées une fois.
        if (!prefs.getBoolean("allRecords", false)) write {
            refreshRecords()
            prefs.edit { putBoolean("allRecords", true) }
        }
    }

    fun finished(id: Long) = repo.finished(id)
    fun loggedSets(exerciseId: Long) = repo.loggedSets(exerciseId)
    fun createExercise(name: String, muscle: String, equipment: String) = write(true) { createExercise(name, muscle, equipment) }

    fun factors(exerciseId: Long) = repo.factors(exerciseId)
    fun setFactor(workoutExerciseId: Long, factor: Double) = write { setFactor(workoutExerciseId, factor) }
    fun setMachineSettings(exerciseId: Long, settings: List<MachineSetting>) = write(true) { setMachineSettings(exerciseId, settings) }

    suspend fun loadRoutine(id: Long) = repo.routine(id)
    fun saveRoutine(id: Long, name: String, items: List<ExerciseDraft>) = write(true) { saveRoutine(id, name, items) }
    fun duplicateRoutine(id: Long) = write(true) { duplicateRoutine(id) }
    fun routineFromWorkout(id: Long, name: String) = write(true) { routineFromWorkout(id, name) }
    fun saveFolder(old: String?, name: String, routines: List<Long>) {
        if (old != null && old in openFolders.value) toggleFolder(old)
        if (name !in openFolders.value) toggleFolder(name)
        write(true) { saveFolder(old, name, routines) }
    }
    fun setFolder(routineId: Long, folder: String) = write(true) { setFolder(routineId, folder) }
    fun deleteFolder(name: String) = write(true) { deleteFolder(name) }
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
    fun closeEdit(id: Long) = write(true) { closeEdit(id) }
    fun deleteWorkout(id: Long) = write(true) { deleteWorkout(id) }
    fun discardActive(id: Long) {
        rest.stop()
        write { deleteWorkout(id) }
    }

    fun clearHistory() = write(true) { clearHistory() }
    fun clearAll() = write(true) { clearAll() }

    data class HevyDraft(val workouts: List<HevyWorkout>, val matches: List<HevyMatch>)
    private val _hevy = MutableStateFlow<HevyDraft?>(null)
    val hevy = _hevy.asStateFlow()
    private val _hevyError = MutableStateFlow<String?>(null)
    val hevyError = _hevyError.asStateFlow()

    /** Lit un export Hevy et prépare la correspondance des exercices ; rien n'est encore enregistré. */
    fun openHevy(uri: Uri) {
        viewModelScope.launch {
            try {
                _hevy.value = withContext(Dispatchers.Default) {
                    val text = app.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: throw IOException()
                    val workouts = parseHevy(text, ZoneId.systemDefault())
                    if (workouts.isEmpty()) throw HevyFormatException("Ce fichier ne contient aucune séance.")
                    HevyDraft(workouts, matchHevy(workouts, repo.exercises.first()))
                }
            } catch (e: HevyFormatException) {
                _hevyError.value = e.message
            } catch (_: IOException) {
                _hevyError.value = "Impossible d'ouvrir ce fichier."
            } catch (_: SecurityException) {
                _hevyError.value = "Impossible d'ouvrir ce fichier."
            }
        }
    }

    /** [exercise] null = créer l'exercice Hevy tel quel. */
    fun matchHevy(title: String, exercise: Exercise?) = _hevy.update { draft ->
        draft?.copy(matches = draft.matches.map { if (it.title == title) it.copy(target = exercise ?: newExercise(title, it.target.muscle), sure = true) else it })
    }

    fun importHevy(routines: Boolean, onDone: (ImportResult) -> Unit) {
        val draft = _hevy.value ?: return
        write(true) { onDone(importHevy(draft.workouts, draft.matches.associate { it.title to it.target }, routines)) }
    }
    fun closeHevy() { _hevy.value = null }
    fun dismissHevyError() { _hevyError.value = null }

    fun renameWorkout(id: Long, name: String) = write { renameWorkout(id, name) }
    fun setWorkoutNote(id: Long, note: String) = write { setWorkoutNote(id, note) }
    fun setExerciseNote(id: Long, note: String) = write { setExerciseNote(id, note) }
    fun addExercises(workoutId: Long, ids: List<Long>) = write { addExercises(workoutId, ids) }
    fun replaceExercise(id: Long, exerciseId: Long) = write { replaceExercise(id, exerciseId) }
    fun moveExercise(id: Long, delta: Int) = write { moveExercise(id, delta) }
    fun linkSuperset(id: Long, other: Long) = write { linkSuperset(id, other) }
    fun unlinkSuperset(id: Long) = write { unlinkSuperset(id) }
    fun removeExercise(id: Long) = write { removeExercise(id) }
    fun addSet(workoutExerciseId: Long) = write { addSet(workoutExerciseId) }
    fun deleteSet(id: Long) = write { deleteSet(id) }
    fun setWeight(id: Long, weight: Double?) = write { setWeight(id, weight) }
    fun setReps(id: Long, reps: Int?) = write { setReps(id, reps) }
    fun setType(id: Long, type: SetType) = write { setType(id, type) }
    fun setRest(workoutExerciseId: Long, seconds: Int) = write { setRest(workoutExerciseId, seconds) }
    fun uncheck(id: Long) = write { uncheck(id) }
    fun startTimer(id: Long) = write { startTimer(id) }
    fun stopTimer(id: Long) = write { stopTimer(id) }
    fun setTimer(id: Long, seconds: Int?) = write { setTimer(id, seconds) }

    /** [resting] faux quand on modifie une séance passée. */
    fun check(id: Long, suggestion: Suggestion, resting: Boolean) = write {
        val seconds = check(id, suggestion.weight, suggestion.reps)
        if (resting && seconds > 0) rest.start(seconds)
    }
}
