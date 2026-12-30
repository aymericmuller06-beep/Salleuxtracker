package com.example.salleuxtracker.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** [bare] : plus grand nombre de reps sans charge. [longest] : plus grand nombre de reps, secondes ou minutes, avec ou sans charge. */
data class Record(val exerciseId: Long, val weight: Double, val oneRm: Double, val bare: Int = 0, val longest: Int = 0)

@Dao
interface GymDao {
    // Exercices
    @Query("SELECT * FROM exercises") fun exercises(): Flow<List<Exercise>>
    @Insert suspend fun insert(exercise: Exercise): Long
    @Insert suspend fun insertExercises(exercises: List<Exercise>)
    @Query("DELETE FROM exercises") suspend fun clearExercises()

    @Query(
        """SELECT w.id AS workoutId, w.startedAt AS startedAt, s.weight * we.loadFactor AS weight, s.reps AS reps
        FROM workout_sets s
        JOIN workout_exercises we ON we.id = s.workoutExerciseId
        JOIN workouts w ON w.id = we.workoutId
        WHERE we.exerciseId = :exerciseId AND w.finishedAt IS NOT NULL AND s.done = 1 AND s.type != 'WARMUP'
        ORDER BY w.startedAt, we.position, s.position""",
    )
    fun loggedSets(exerciseId: Long): Flow<List<LoggedSet>>

    /** Meilleures performances, en kilos réels, des séances terminées avant [before]. */
    @Query(
        """SELECT we.exerciseId AS exerciseId, MAX(COALESCE(s.weight, 0) * we.loadFactor) AS weight,
        MAX(COALESCE(s.weight, 0) * we.loadFactor * CASE WHEN s.reps = 1 THEN 1 ELSE 1 + s.reps / 30.0 END) AS oneRm,
        MAX(CASE WHEN COALESCE(s.weight, 0) = 0 THEN s.reps ELSE 0 END) AS bare, MAX(s.reps) AS longest
        FROM workout_sets s
        JOIN workout_exercises we ON we.id = s.workoutExerciseId
        JOIN workouts w ON w.id = we.workoutId
        WHERE w.finishedAt IS NOT NULL AND w.startedAt < :before
        AND s.done = 1 AND s.type != 'WARMUP' AND s.reps > 0
        GROUP BY we.exerciseId""",
    )
    suspend fun records(before: Long): List<Record>

    // Routines
    @Transaction @Query("SELECT * FROM routines ORDER BY id") fun routines(): Flow<List<RoutineFull>>
    @Transaction @Query("SELECT * FROM routines ORDER BY id") suspend fun allRoutines(): List<RoutineFull>
    @Transaction @Query("SELECT * FROM routines WHERE id = :id") suspend fun routine(id: Long): RoutineFull?
    @Insert suspend fun insert(routine: Routine): Long
    @Query("UPDATE routines SET name = :name WHERE id = :id") suspend fun renameRoutine(id: Long, name: String)
    @Query("UPDATE routines SET folder = :folder WHERE id IN (:ids)") suspend fun setFolder(ids: List<Long>, folder: String)
    @Query("UPDATE routines SET folder = '' WHERE folder = :folder") suspend fun clearFolder(folder: String)
    @Update suspend fun updateRoutineExercises(items: List<RoutineExercise>)
    @Insert suspend fun insert(item: RoutineExercise): Long
    @Insert suspend fun insertRoutineSets(sets: List<RoutineSet>)
    @Update suspend fun updateRoutineSets(sets: List<RoutineSet>)
    @Query("DELETE FROM routine_exercises WHERE routineId = :id") suspend fun clearRoutine(id: Long)
    @Query("DELETE FROM routines WHERE id = :id") suspend fun deleteRoutine(id: Long)
    @Query("DELETE FROM routines") suspend fun clearRoutines()

    // Séances
    @Transaction @Query("SELECT * FROM workouts WHERE finishedAt IS NULL LIMIT 1")
    fun activeWorkout(): Flow<WorkoutFull?>
    @Query("SELECT id FROM workouts WHERE finishedAt IS NULL LIMIT 1") suspend fun activeId(): Long?
    @Transaction @Query("SELECT * FROM workouts WHERE id = :id") fun workoutFlow(id: Long): Flow<WorkoutFull?>
    @Transaction @Query("SELECT * FROM workouts WHERE id = :id") suspend fun workout(id: Long): WorkoutFull?
    @Transaction @Query("SELECT * FROM workouts WHERE finishedAt IS NOT NULL ORDER BY startedAt DESC")
    fun history(): Flow<List<WorkoutFull>>
    @Transaction @Query("SELECT * FROM workouts WHERE finishedAt IS NOT NULL ORDER BY startedAt")
    suspend fun allFinished(): List<WorkoutFull>
    @Insert suspend fun insert(workout: Workout): Long
    @Insert suspend fun insert(item: WorkoutExercise): Long
    @Insert suspend fun insertSets(sets: List<WorkoutSet>)
    @Query("DELETE FROM workouts WHERE id = :id") suspend fun deleteWorkout(id: Long)
    @Query("DELETE FROM workouts") suspend fun clearWorkouts()
    @Query("DELETE FROM exercises WHERE custom = 1") suspend fun clearCustomExercises()
    @Query("UPDATE workouts SET note = :note WHERE id = :id") suspend fun setWorkoutNote(id: Long, note: String)
    @Query("UPDATE workouts SET name = :name WHERE id = :id") suspend fun renameWorkout(id: Long, name: String)
    @Query("DELETE FROM workout_exercises WHERE id = :id") suspend fun deleteWorkoutExercise(id: Long)
    @Query("SELECT * FROM workout_exercises WHERE workoutId = (SELECT workoutId FROM workout_exercises WHERE id = :id) ORDER BY position")
    suspend fun siblings(id: Long): List<WorkoutExercise>
    @Update suspend fun updateWorkoutExercises(items: List<WorkoutExercise>)
    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM workout_exercises WHERE workoutId = :id")
    suspend fun nextExercisePosition(id: Long): Int
    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM workout_sets WHERE workoutExerciseId = :id")
    suspend fun nextSetPosition(id: Long): Int
    @Query("UPDATE workout_exercises SET restSeconds = :seconds WHERE id = :id")
    suspend fun setRest(id: Long, seconds: Int)
    @Query("UPDATE workout_exercises SET note = :note WHERE id = :id") suspend fun setExerciseNote(id: Long, note: String)
    @Query("UPDATE workout_exercises SET exerciseId = :exerciseId WHERE id = :id")
    suspend fun replaceExercise(id: Long, exerciseId: Long)

    @Query("UPDATE workout_sets SET weight = :weight WHERE id = :id") suspend fun setWeight(id: Long, weight: Double?)
    @Query("UPDATE workout_sets SET reps = :reps WHERE id = :id") suspend fun setReps(id: Long, reps: Int?)
    @Query("UPDATE workout_sets SET type = :type WHERE id = :id") suspend fun setType(id: Long, type: SetType)
    @Query("UPDATE workout_sets SET done = 0 WHERE id = :id") suspend fun uncheck(id: Long)
    @Query("SELECT we.workoutId FROM workout_exercises we JOIN workout_sets s ON s.workoutExerciseId = we.id WHERE s.id = :setId")
    suspend fun workoutOfSet(setId: Long): Long?

    /** Lance le chrono, à la suite du temps déjà compté. */
    @Query("UPDATE workout_sets SET timerStart = :now - COALESCE(reps, 0) * 1000, done = 0 WHERE id = :id") suspend fun startTimer(id: Long, now: Long)
    @Query("UPDATE workout_sets SET reps = MAX((:now - timerStart) / 1000, 1), done = 1, timerStart = NULL WHERE id = :id AND timerStart IS NOT NULL")
    suspend fun stopTimer(id: Long, now: Long)
    @Query("UPDATE workout_sets SET reps = :seconds, done = :seconds IS NOT NULL, timerStart = NULL WHERE id = :id") suspend fun setTimer(id: Long, seconds: Int?)
    @Query(
        """UPDATE workout_sets SET reps = MAX((:now - timerStart) / 1000, 1), done = 1, timerStart = NULL
        WHERE timerStart IS NOT NULL AND workoutExerciseId IN (SELECT id FROM workout_exercises WHERE workoutId = :workoutId)""",
    )
    suspend fun stopTimers(workoutId: Long, now: Long)
    @Query("UPDATE workout_sets SET pr = (id IN (:ids)) WHERE workoutExerciseId IN (SELECT id FROM workout_exercises WHERE workoutId = :workoutId)")
    suspend fun markRecords(workoutId: Long, ids: List<Long>)

    /** Valide la série ; les champs laissés vides prennent les valeurs suggérées. */
    @Query(
        """UPDATE workout_sets SET done = 1, weight = COALESCE(weight, :weight), reps = COALESCE(reps, :reps)
        WHERE id = :id""",
    )
    suspend fun check(id: Long, weight: Double?, reps: Int?)
    @Query("DELETE FROM workout_sets WHERE id = :id") suspend fun deleteSet(id: Long)

    @Query(
        """DELETE FROM workout_sets WHERE done = 0 AND workoutExerciseId IN
        (SELECT id FROM workout_exercises WHERE workoutId = :workoutId)""",
    )
    suspend fun deleteUndoneSets(workoutId: Long)
    @Query(
        """DELETE FROM workout_exercises WHERE workoutId = :workoutId
        AND id NOT IN (SELECT workoutExerciseId FROM workout_sets)""",
    )
    suspend fun deleteEmptyExercises(workoutId: Long)
    @Query("UPDATE workouts SET finishedAt = :now WHERE id = :id") suspend fun markFinished(id: Long, now: Long)

    /** Cet exercice, tel que réalisé dans la dernière séance terminée qui le contient. */
    @Transaction
    @Query(
        """SELECT we.* FROM workout_exercises we JOIN workouts w ON w.id = we.workoutId
        WHERE we.exerciseId = :exerciseId AND w.finishedAt IS NOT NULL
        ORDER BY w.startedAt DESC, we.position LIMIT 1""",
    )
    suspend fun previousExercise(exerciseId: Long): WorkoutExerciseFull?

    // Correspondances de poids et réglages
    /** Celle de la dernière séance terminée : on retrouve en général la même poulie. */
    @Query(
        """SELECT we.loadFactor FROM workout_exercises we JOIN workouts w ON w.id = we.workoutId
        WHERE we.exerciseId = :exerciseId AND w.finishedAt IS NOT NULL ORDER BY w.startedAt DESC, we.position LIMIT 1""",
    )
    suspend fun lastFactor(exerciseId: Long): Double?
    @Query("SELECT DISTINCT loadFactor FROM workout_exercises WHERE exerciseId = :exerciseId ORDER BY loadFactor") fun factors(exerciseId: Long): Flow<List<Double>>
    @Query("UPDATE workout_exercises SET loadFactor = :factor WHERE id = :id") suspend fun setFactor(id: Long, factor: Double)
    @Query("UPDATE exercises SET settings = :settings WHERE id = :id") suspend fun setSettings(id: Long, settings: String)
    @Query("UPDATE exercises SET settings = ''") suspend fun clearSettings()
}

@Database(
    entities = [
        Exercise::class, Routine::class, RoutineExercise::class, RoutineSet::class,
        Workout::class, WorkoutExercise::class, WorkoutSet::class,
    ],
    version = 5,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): GymDao

    companion object {
        fun create(context: Context) = Room.databaseBuilder(context, AppDatabase::class.java, "salleux.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).addCallback(Seed).build()
    }

    /** À chaque ouverture : une mise à jour de l'app enrichit et corrige aussi les bases existantes. */
    object Seed : Callback() {
        override fun onOpen(db: SupportSQLiteDatabase) {
            db.beginTransaction()
            try {
                alignCatalog(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }
}

/** Aligne les exercices fournis sur le catalogue : anciens noms, doublons, manquants. Rejouable sans effet. */
internal fun alignCatalog(db: SupportSQLiteDatabase) {
    renamed.forEach { (old, new) ->
        val from = "(SELECT id FROM exercises WHERE name = ? AND custom = 0)"
        val to = "(SELECT id FROM exercises WHERE name = ?)"
        db.execSQL("UPDATE exercises SET name = ? WHERE name = ? AND custom = 0 AND NOT EXISTS (SELECT 1 FROM exercises WHERE name = ?)", arrayOf<Any>(new, old, new))
        // Les deux existent : tout passe sur celui qui reste.
        listOf("workout_exercises", "routine_exercises").forEach { table ->
            db.execSQL("UPDATE $table SET exerciseId = $to WHERE exerciseId = $from", arrayOf<Any>(new, old))
        }
        db.execSQL("DELETE FROM exercises WHERE name = ? AND custom = 0", arrayOf<Any>(old))
    }
    db.execSQL("UPDATE exercises SET custom = 0 WHERE name = '$WARM_UP'")
    catalog.forEach {
        db.execSQL(
            "UPDATE exercises SET muscle = ?1, equipment = ?2 WHERE name = ?3 AND custom = 0 AND (muscle != ?1 OR equipment != ?2)",
            arrayOf<Any>(it.muscle, it.equipment, it.name),
        )
        db.execSQL(
            "INSERT INTO exercises (name, muscle, equipment, custom) SELECT ?1, ?2, ?3, 0 WHERE NOT EXISTS (SELECT 1 FROM exercises WHERE name = ?1)",
            arrayOf<Any>(it.name, it.muscle, it.equipment),
        )
    }
    // L'échauffement importé avait sa durée (« 4:28 ») dans la note : elle va dans le chrono.
    val duration = "note GLOB '*[0-9]:[0-9][0-9]' AND note NOT GLOB '*[^0-9:]*' AND exerciseId = (SELECT id FROM exercises WHERE name = '$WARM_UP')"
    db.execSQL(
        """UPDATE workout_sets SET weight = NULL, reps = (SELECT CASE
            WHEN note GLOB '*:*:*' THEN CAST(note AS INTEGER) * 3600 + CAST(substr(note, instr(note, ':') + 1) AS INTEGER) * 60
            ELSE CAST(note AS INTEGER) * 60 END + CAST(substr(note, -2) AS INTEGER)
            FROM workout_exercises e WHERE e.id = workout_sets.workoutExerciseId)
        WHERE reps IS NULL AND workoutExerciseId IN (SELECT id FROM workout_exercises WHERE $duration)""",
    )
    db.execSQL("UPDATE workout_exercises SET note = '' WHERE $duration AND id IN (SELECT workoutExerciseId FROM workout_sets WHERE reps > 0)")
    db.execSQL("UPDATE routine_exercises SET note = '' WHERE $duration")
}
