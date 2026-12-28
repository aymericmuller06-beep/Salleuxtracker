package com.example.salleuxtracker

import com.example.salleuxtracker.data.*

val bench = Exercise(1, "Développé couché", "Pectoraux", "Barre")
val curl = Exercise(60, "Curl maison", "Biceps", "Autre", custom = true)

fun set(position: Int, weight: Double?, reps: Int?, type: SetType = SetType.NORMAL, pr: Boolean = false, id: Long = 0, done: Boolean = true) =
    WorkoutSet(id, 0, position, weight, reps, done, type, pr = pr)

fun workout(id: Long, start: Long, vararg exercises: Pair<Exercise, List<WorkoutSet>>, note: String = "", routineId: Long? = null) = WorkoutFull(
    Workout(id, "Push", start, start + 3_600_000, note, routineId),
    exercises.mapIndexed { i, (e, sets) -> WorkoutExerciseFull(WorkoutExercise(0, id, e.id, i, 90, if (i == 0) "Coudes serrés" else ""), e, sets) },
)
