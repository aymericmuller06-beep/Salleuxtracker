package com.example.salleuxtracker.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** v5 : plus de salles, la correspondance de poids suffit ; réglages de machine. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) = listOf(
        "ALTER TABLE exercises ADD COLUMN settings TEXT NOT NULL DEFAULT ''",
        "DROP TABLE pulley_scales",
        "DROP TABLE gyms",
        """CREATE TABLE workouts_new (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, startedAt INTEGER NOT NULL,
            finishedAt INTEGER, note TEXT NOT NULL DEFAULT '', routineId INTEGER)""",
        "INSERT INTO workouts_new SELECT id, name, startedAt, finishedAt, note, routineId FROM workouts",
        "DROP TABLE workouts",
        "ALTER TABLE workouts_new RENAME TO workouts",
    ).forEach(db::execSQL)
}

/** v4 : dossiers de routines, supersets et chrono d'échauffement. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) = listOf(
        "ALTER TABLE routines ADD COLUMN folder TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE routine_exercises ADD COLUMN superset INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE workout_exercises ADD COLUMN superset INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE workout_sets ADD COLUMN timerStart INTEGER",
    ).forEach(db::execSQL)
}

/** v3 : salles et équivalence des poulies. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) = listOf(
        "CREATE TABLE gyms (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, pulleyFactor REAL NOT NULL)",
        """CREATE TABLE pulley_scales (gymId INTEGER NOT NULL, exerciseId INTEGER NOT NULL, factor REAL NOT NULL,
            PRIMARY KEY(gymId, exerciseId),
            FOREIGN KEY(gymId) REFERENCES gyms(id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY(exerciseId) REFERENCES exercises(id) ON UPDATE NO ACTION ON DELETE CASCADE)""",
        "CREATE INDEX index_pulley_scales_exerciseId ON pulley_scales (exerciseId)",
        "ALTER TABLE workouts ADD COLUMN gymId INTEGER",
        "ALTER TABLE workout_exercises ADD COLUMN loadFactor REAL NOT NULL DEFAULT 1",
    ).forEach(db::execSQL)
}

/** v2 : types de série, notes, records, et objectifs poids/reps série par série. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) = listOf(
        "ALTER TABLE workouts ADD COLUMN note TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE workouts ADD COLUMN routineId INTEGER",

        "ALTER TABLE workout_sets ADD COLUMN type TEXT NOT NULL DEFAULT 'NORMAL'",
        "ALTER TABLE workout_sets ADD COLUMN targetWeight REAL",
        "ALTER TABLE workout_sets ADD COLUMN targetReps INTEGER",
        "ALTER TABLE workout_sets ADD COLUMN pr INTEGER NOT NULL DEFAULT 0",
        """UPDATE workout_sets SET targetReps =
            (SELECT targetReps FROM workout_exercises e WHERE e.id = workout_sets.workoutExerciseId)""",

        """CREATE TABLE workout_exercises_new (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            workoutId INTEGER NOT NULL, exerciseId INTEGER NOT NULL, position INTEGER NOT NULL,
            restSeconds INTEGER NOT NULL, note TEXT NOT NULL DEFAULT '',
            FOREIGN KEY(workoutId) REFERENCES workouts(id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY(exerciseId) REFERENCES exercises(id) ON UPDATE NO ACTION ON DELETE CASCADE)""",
        """INSERT INTO workout_exercises_new (id, workoutId, exerciseId, position, restSeconds)
            SELECT id, workoutId, exerciseId, position, restSeconds FROM workout_exercises""",
        "DROP TABLE workout_exercises",
        "ALTER TABLE workout_exercises_new RENAME TO workout_exercises",
        "CREATE INDEX index_workout_exercises_workoutId ON workout_exercises (workoutId)",
        "CREATE INDEX index_workout_exercises_exerciseId ON workout_exercises (exerciseId)",

        """CREATE TABLE routine_exercises_new (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            routineId INTEGER NOT NULL, exerciseId INTEGER NOT NULL, position INTEGER NOT NULL,
            restSeconds INTEGER NOT NULL, note TEXT NOT NULL DEFAULT '',
            FOREIGN KEY(routineId) REFERENCES routines(id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY(exerciseId) REFERENCES exercises(id) ON UPDATE NO ACTION ON DELETE CASCADE)""",
        """INSERT INTO routine_exercises_new (id, routineId, exerciseId, position, restSeconds)
            SELECT id, routineId, exerciseId, position, restSeconds FROM routine_exercises""",
        """CREATE TABLE routine_sets (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            routineExerciseId INTEGER NOT NULL, position INTEGER NOT NULL, type TEXT NOT NULL,
            weight REAL, reps INTEGER,
            FOREIGN KEY(routineExerciseId) REFERENCES routine_exercises(id) ON UPDATE NO ACTION ON DELETE CASCADE)""",
        """WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < 99)
            INSERT INTO routine_sets (routineExerciseId, position, type, reps)
            SELECT r.id, n.i, 'NORMAL', r.reps FROM routine_exercises r JOIN n ON n.i < r.sets""",
        "DROP TABLE routine_exercises",
        "ALTER TABLE routine_exercises_new RENAME TO routine_exercises",
        "CREATE INDEX index_routine_exercises_routineId ON routine_exercises (routineId)",
        "CREATE INDEX index_routine_exercises_exerciseId ON routine_exercises (exerciseId)",
        "CREATE INDEX index_routine_sets_routineExerciseId ON routine_sets (routineExerciseId)",
    ).forEach(db::execSQL)
}
