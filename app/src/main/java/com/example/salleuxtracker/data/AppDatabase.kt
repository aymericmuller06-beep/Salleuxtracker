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
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

data class Record(val exerciseId: Long, val weight: Double, val oneRm: Double)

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
        """SELECT we.exerciseId AS exerciseId, MAX(s.weight * we.loadFactor) AS weight,
        MAX(s.weight * we.loadFactor * CASE WHEN s.reps = 1 THEN 1 ELSE 1 + s.reps / 30.0 END) AS oneRm
        FROM workout_sets s
        JOIN workout_exercises we ON we.id = s.workoutExerciseId
        JOIN workouts w ON w.id = we.workoutId
        WHERE w.finishedAt IS NOT NULL AND w.startedAt < :before
        AND s.done = 1 AND s.type != 'WARMUP' AND s.weight > 0 AND s.reps > 0
        GROUP BY we.exerciseId""",
    )
    suspend fun records(before: Long): List<Record>

    // Routines
    @Transaction @Query("SELECT * FROM routines ORDER BY id") fun routines(): Flow<List<RoutineFull>>
    @Transaction @Query("SELECT * FROM routines ORDER BY id") suspend fun allRoutines(): List<RoutineFull>
    @Transaction @Query("SELECT * FROM routines WHERE id = :id") suspend fun routine(id: Long): RoutineFull?
    @Insert suspend fun insert(routine: Routine): Long
    @Update suspend fun update(routine: Routine)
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

    // Salles
    @Query("SELECT * FROM gyms ORDER BY id") fun gyms(): Flow<List<Gym>>
    @Query("SELECT * FROM gyms ORDER BY id") suspend fun allGyms(): List<Gym>
    @Query("SELECT * FROM pulley_scales ORDER BY gymId, exerciseId") fun scales(): Flow<List<PulleyScale>>
    @Query("SELECT * FROM pulley_scales ORDER BY gymId, exerciseId") suspend fun allScales(): List<PulleyScale>
    @Insert suspend fun insert(gym: Gym): Long
    @Upsert suspend fun upsert(scale: PulleyScale)
    @Query("DELETE FROM pulley_scales WHERE gymId = :gymId") suspend fun clearScales(gymId: Long)
    @Query("UPDATE gyms SET name = :name WHERE id = :id") suspend fun renameGym(id: Long, name: String)
    @Query("UPDATE gyms SET pulleyFactor = :factor WHERE id = :id") suspend fun setPulleyFactor(id: Long, factor: Double)
    @Query("UPDATE workouts SET gymId = NULL WHERE gymId = :id") suspend fun leaveGym(id: Long)
    @Query("DELETE FROM gyms WHERE id = :id") suspend fun deleteGym(id: Long)
    @Query("DELETE FROM gyms") suspend fun clearGyms()
    @Query("UPDATE workouts SET gymId = :gymId WHERE id = :id") suspend fun setWorkoutGym(id: Long, gymId: Long?)
    @Query("SELECT gymId FROM workouts ORDER BY startedAt DESC LIMIT 1") suspend fun lastGymId(): Long?

    /** Recopie les réglages de poulie sur un exercice de séance, toute une séance ou toutes celles d'une salle (0 = non concerné). */
    @Query(
        """UPDATE workout_exercises SET loadFactor = CASE
            WHEN exerciseId IN (SELECT id FROM exercises WHERE equipment = '$PULLEY') THEN COALESCE(
                (SELECT p.factor FROM pulley_scales p JOIN workouts w ON w.gymId = p.gymId
                    WHERE w.id = workout_exercises.workoutId AND p.exerciseId = workout_exercises.exerciseId),
                (SELECT g.pulleyFactor FROM gyms g JOIN workouts w ON w.gymId = g.id WHERE w.id = workout_exercises.workoutId), 1)
            ELSE 1 END
        WHERE id = :itemId OR workoutId = :workoutId OR workoutId IN (SELECT id FROM workouts WHERE gymId = :gymId)""",
    )
    suspend fun refreshFactors(itemId: Long, workoutId: Long, gymId: Long)
}

@Database(
    entities = [
        Exercise::class, Routine::class, RoutineExercise::class, RoutineSet::class,
        Workout::class, WorkoutExercise::class, WorkoutSet::class, Gym::class, PulleyScale::class,
    ],
    version = 3,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): GymDao

    companion object {
        fun create(context: Context) = Room.databaseBuilder(context, AppDatabase::class.java, "salleux.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3).addCallback(Seed).build()
    }

    /** Ajoute les exercices fournis qui manquent, à chaque ouverture : une mise à jour de l'app enrichit aussi les bases existantes. */
    object Seed : Callback() {
        override fun onOpen(db: SupportSQLiteDatabase) {
            db.beginTransaction()
            try {
                catalog.forEach {
                    db.execSQL(
                        "INSERT INTO exercises (name, muscle, equipment, custom) SELECT ?, ?, ?, 0 WHERE NOT EXISTS (SELECT 1 FROM exercises WHERE name = ?)",
                        arrayOf<Any>(it.name, it.muscle, it.equipment, it.name),
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }
}
