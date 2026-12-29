package com.example.salleuxtracker

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.salleuxtracker.data.AppDatabase
import com.example.salleuxtracker.data.MIGRATION_1_2
import com.example.salleuxtracker.data.MIGRATION_2_3
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun version1DataSurvives() {
        helper.createDatabase("migration-test", 1).use {
            it.execSQL("INSERT INTO exercises VALUES (1, 'Squat', 'Quadriceps', 'Barre', 0)")
            it.execSQL("INSERT INTO routines VALUES (1, 'Jambes')")
            it.execSQL("INSERT INTO routine_exercises VALUES (5, 1, 1, 0, 3, 8, 120)")
            it.execSQL("INSERT INTO workouts VALUES (1, 'Jambes', 1000, 2000)")
            it.execSQL("INSERT INTO workout_exercises VALUES (9, 1, 1, 0, 8, 120)")
            it.execSQL("INSERT INTO workout_sets VALUES (1, 9, 0, 100.5, 8, 1)")
        }
        val db = helper.runMigrationsAndValidate("migration-test", 2, true, MIGRATION_1_2)
        fun text(sql: String) = db.query(sql).use { it.moveToFirst(); it.getString(0) }
        assertEquals("3", text("SELECT COUNT(*) FROM routine_sets WHERE routineExerciseId = 5 AND reps = 8 AND type = 'NORMAL'"))
        assertEquals("120", text("SELECT restSeconds FROM routine_exercises WHERE id = 5"))
        assertEquals("100.5|8|8|NORMAL", text("SELECT weight || '|' || reps || '|' || targetReps || '|' || type FROM workout_sets WHERE workoutExerciseId = 9"))
        assertEquals("1", text("SELECT COUNT(*) FROM workout_exercises"))
        db.close()
        helper.runMigrationsAndValidate("migration-test", 3, true, MIGRATION_2_3).use { v3 ->
            v3.query("SELECT loadFactor FROM workout_exercises").use { it.moveToFirst(); assertEquals(1.0, it.getDouble(0), 0.0) }
        }
    }
}
