package com.example.salleuxtracker.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/** Enregistré par son nom dans la base et par [label] dans Google Sheets. */
enum class SetType(val label: String, val short: String) {
    NORMAL("Normale", ""),
    WARMUP("Échauffement", "É"),
    DROP("Dégressive", "D"),
    FAILURE("À l'échec", "X"),
}

@Entity(tableName = "exercises")
data class Exercise(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val muscle: String,
    val equipment: String,
    val custom: Boolean = false,
)

@Entity(tableName = "routines")
data class Routine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
)

@Entity(
    tableName = "routine_exercises",
    foreignKeys = [
        ForeignKey(Routine::class, ["id"], ["routineId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Exercise::class, ["id"], ["exerciseId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("routineId"), Index("exerciseId")],
)
data class RoutineExercise(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val routineId: Long,
    val exerciseId: Long,
    val position: Int,
    val restSeconds: Int,
    @ColumnInfo(defaultValue = "") val note: String = "",
)

@Entity(
    tableName = "routine_sets",
    foreignKeys = [
        ForeignKey(RoutineExercise::class, ["id"], ["routineExerciseId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("routineExerciseId")],
)
data class RoutineSet(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val routineExerciseId: Long,
    val position: Int,
    val type: SetType = SetType.NORMAL,
    val weight: Double? = null,
    val reps: Int? = null,
)

/** [finishedAt] null = séance en cours (une seule à la fois). */
@Entity(tableName = "workouts")
data class Workout(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val startedAt: Long,
    val finishedAt: Long? = null,
    @ColumnInfo(defaultValue = "") val note: String = "",
    val routineId: Long? = null,
    val gymId: Long? = null,
)

/** Une salle. [pulleyFactor] : kilos réels pour 1 kg affiché sur ses poulies, sauf réglage propre à un exercice. */
@Entity(tableName = "gyms")
data class Gym(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val pulleyFactor: Double = 1.0,
)

/** Réglage d'une poulie pour un exercice donné, prioritaire sur [Gym.pulleyFactor]. */
@Entity(
    tableName = "pulley_scales",
    primaryKeys = ["gymId", "exerciseId"],
    foreignKeys = [
        ForeignKey(Gym::class, ["id"], ["gymId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Exercise::class, ["id"], ["exerciseId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("exerciseId")],
)
data class PulleyScale(val gymId: Long, val exerciseId: Long, val factor: Double)

@Entity(
    tableName = "workout_exercises",
    foreignKeys = [
        ForeignKey(Workout::class, ["id"], ["workoutId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Exercise::class, ["id"], ["exerciseId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("workoutId"), Index("exerciseId")],
)
data class WorkoutExercise(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: Long,
    val exerciseId: Long,
    val position: Int,
    val restSeconds: Int,
    @ColumnInfo(defaultValue = "") val note: String = "",
    /** Kilos réels pour 1 kg affiché ; différent de 1 seulement sur certaines poulies. */
    @ColumnInfo(defaultValue = "1") val loadFactor: Double = 1.0,
)

@Entity(
    tableName = "workout_sets",
    foreignKeys = [
        ForeignKey(WorkoutExercise::class, ["id"], ["workoutExerciseId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("workoutExerciseId")],
)
data class WorkoutSet(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutExerciseId: Long,
    val position: Int,
    /** Poids affiché sur la machine ; voir [WorkoutExercise.loadFactor]. */
    val weight: Double? = null,
    val reps: Int? = null,
    val done: Boolean = false,
    @ColumnInfo(defaultValue = "NORMAL") val type: SetType = SetType.NORMAL,
    /** Objectifs repris de la routine, en kilos réels. */
    val targetWeight: Double? = null,
    val targetReps: Int? = null,
    /** Record battu, calculé à la fin de la séance. */
    @ColumnInfo(defaultValue = "0") val pr: Boolean = false,
)

data class RoutineExerciseFull(
    @Embedded val item: RoutineExercise,
    @Relation(parentColumn = "exerciseId", entityColumn = "id") val exercise: Exercise,
    @Relation(parentColumn = "id", entityColumn = "routineExerciseId") val sets: List<RoutineSet>,
) {
    val sortedSets get() = sets.sortedBy { it.position }
}

data class RoutineFull(
    @Embedded val routine: Routine,
    @Relation(entity = RoutineExercise::class, parentColumn = "id", entityColumn = "routineId")
    val items: List<RoutineExerciseFull>,
) {
    val sortedItems get() = items.sortedBy { it.item.position }
}

data class WorkoutExerciseFull(
    @Embedded val item: WorkoutExercise,
    @Relation(parentColumn = "exerciseId", entityColumn = "id") val exercise: Exercise,
    @Relation(parentColumn = "id", entityColumn = "workoutExerciseId") val sets: List<WorkoutSet>,
) {
    val sortedSets get() = sets.sortedBy { it.position }
    /** Séries validées, hors échauffement. */
    val workSets get() = sortedSets.filter { it.done && it.type != SetType.WARMUP }

    /** Kilos réellement soulevés. */
    fun load(set: WorkoutSet) = (set.weight ?: 0.0) * item.loadFactor
}

data class WorkoutFull(
    @Embedded val workout: Workout,
    @Relation(entity = WorkoutExercise::class, parentColumn = "id", entityColumn = "workoutId")
    val exercises: List<WorkoutExerciseFull>,
) {
    val sortedExercises get() = exercises.sortedBy { it.item.position }
    val doneSets get() = exercises.flatMap { it.sets }.filter { it.done }

    /** Hors échauffement et hors exercices chronométrés. */
    val volume get() = exercises.filter { it.exercise.effort == Effort.REPS }.sumOf { e -> e.workSets.sumOf { e.load(it) * (it.reps ?: 0) } }
    val durationMs get() = (workout.finishedAt ?: workout.startedAt) - workout.startedAt
}

/** Une série terminée (hors échauffement), en kilos réels, avec la date de sa séance. */
data class LoggedSet(val workoutId: Long, val startedAt: Long, val weight: Double?, val reps: Int?)

/** Contenu d'une routine en cours d'édition. */
data class SetDraft(val type: SetType = SetType.NORMAL, val weight: Double? = null, val reps: Int? = 10)
data class ExerciseDraft(
    val exerciseId: Long,
    val restSeconds: Int = DEFAULT_REST_SECONDS,
    val note: String = "",
    val sets: List<SetDraft> = List(3) { SetDraft() },
)

/** Tout ce qui part dans la sauvegarde. */
data class Snapshot(
    val exercises: List<Exercise>, val routines: List<RoutineFull>, val workouts: List<WorkoutFull>,
    val gyms: List<Gym> = emptyList(), val scales: List<PulleyScale> = emptyList(),
)
