package com.example.salleuxtracker.backup

import com.example.salleuxtracker.data.Exercise
import com.example.salleuxtracker.data.Routine
import com.example.salleuxtracker.data.RoutineExercise
import com.example.salleuxtracker.data.RoutineExerciseFull
import com.example.salleuxtracker.data.RoutineFull
import com.example.salleuxtracker.data.RoutineSet
import com.example.salleuxtracker.data.SetType
import com.example.salleuxtracker.data.Snapshot
import com.example.salleuxtracker.data.Workout
import com.example.salleuxtracker.data.WorkoutExercise
import com.example.salleuxtracker.data.WorkoutExerciseFull
import com.example.salleuxtracker.data.WorkoutFull
import com.example.salleuxtracker.data.WorkoutSet
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Une cellule vaut un nombre, un texte, ou null si elle est vide. */
typealias Row = List<Any?>

/** Onglets du fichier : lisibles par un humain, et suffisants pour tout restaurer. */
enum class SheetTab(val id: Int, val title: String, val header: List<String>) {
    SETS(
        101, "Séries",
        listOf("Date", "Séance", "Exercice", "Muscle", "Série", "Type", "Poids (kg)", "Reps", "Record", "Note", "Repos (s)", "Ordre", "ID séance", "ID exercice"),
    ),
    WORKOUTS(102, "Séances", listOf("Début", "Fin", "Séance", "Durée (min)", "Volume (kg)", "Séries", "Note", "ID séance", "ID routine")),
    ROUTINES(
        103, "Routines",
        listOf("Routine", "Exercice", "Série", "Type", "Poids (kg)", "Reps", "Repos (s)", "Note", "Ordre", "ID routine", "ID exercice"),
    ),
    EXERCISES(104, "Exercices", listOf("Exercice", "Muscle", "Matériel", "Perso", "ID exercice")),
}

class BackupFormatException(message: String) : Exception(message)

class SheetsCodec(private val zone: ZoneId = ZoneId.systemDefault()) {
    private val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private fun date(millis: Long) = format.format(Instant.ofEpochMilli(millis).atZone(zone))
    private fun yes(value: Boolean) = if (value) "oui" else null

    /** Lignes de chaque onglet, sans l'en-tête. */
    fun encode(s: Snapshot): Map<SheetTab, List<Row>> = mapOf(
        SheetTab.SETS to s.workouts.flatMap { w ->
            w.sortedExercises.flatMapIndexed { order, e ->
                e.sortedSets.mapIndexed { i, set ->
                    listOf(
                        date(w.workout.startedAt), w.workout.name, e.exercise.name, e.exercise.muscle, i + 1, set.type.label,
                        set.weight, set.reps, yes(set.pr), e.item.note.ifEmpty { null }, e.item.restSeconds, order + 1,
                        w.workout.id, e.exercise.id,
                    )
                }
            }
        },
        SheetTab.WORKOUTS to s.workouts.map { w ->
            listOf(
                date(w.workout.startedAt), date(w.workout.finishedAt!!), w.workout.name, w.durationMs / 60_000, w.volume,
                w.doneSets.size, w.workout.note.ifEmpty { null }, w.workout.id, w.workout.routineId,
            )
        },
        SheetTab.ROUTINES to s.routines.flatMap { r ->
            r.sortedItems.flatMapIndexed { order, e ->
                e.sortedSets.mapIndexed { i, set ->
                    listOf(
                        r.routine.name, e.exercise.name, i + 1, set.type.label, set.weight, set.reps, e.item.restSeconds,
                        e.item.note.ifEmpty { null }, order + 1, r.routine.id, e.exercise.id,
                    )
                }
            }
        },
        SheetTab.EXERCISES to s.exercises.map { listOf(it.name, it.muscle, it.equipment, yes(it.custom), it.id) },
    )

    private inner class Reader(val tab: SheetTab, val row: Row, val line: Int) {
        private fun cell(column: String) = row.getOrNull(tab.header.indexOf(column).also { require(it >= 0) { column } })?.takeIf { it != "" }
        private fun fail(column: String): Nothing =
            throw BackupFormatException("Onglet « ${tab.title} », ligne $line : « $column » est illisible.")

        fun textOrNull(column: String) = cell(column)?.let { if (it is Double && it % 1 == 0.0) it.toLong().toString() else it.toString() }
        fun text(column: String) = textOrNull(column) ?: fail(column)
        fun doubleOrNull(column: String): Double? = cell(column)?.let {
            (it as? Number)?.toDouble() ?: it.toString().replace(',', '.').toDoubleOrNull() ?: fail(column)
        }
        fun longOrNull(column: String) = doubleOrNull(column)?.toLong()
        fun long(column: String) = longOrNull(column) ?: fail(column)
        fun int(column: String) = long(column).toInt()
        fun yes(column: String) = textOrNull(column) == "oui"
        fun type() = SetType.entries.find { it.label == text("Type") } ?: fail("Type")
        fun date(column: String) = try {
            LocalDateTime.parse(text(column), format).atZone(zone).toInstant().toEpochMilli()
        } catch (_: java.time.DateTimeException) { fail(column) }

        fun exercise(byId: Map<Long, Exercise>) = byId[long("ID exercice")] ?: fail("ID exercice")
    }

    /** Lève [BackupFormatException] plutôt que d'ignorer une ligne : rien ne doit disparaître en silence. */
    fun decode(tabs: Map<SheetTab, List<Row>>): Snapshot {
        fun read(tab: SheetTab) = tabs[tab].orEmpty().mapIndexed { i, row -> Reader(tab, row, i + 2) }.filter { r -> r.row.any { it != null && it != "" } }

        val exercises = read(SheetTab.EXERCISES).map {
            Exercise(it.long("ID exercice"), it.text("Exercice"), it.text("Muscle"), it.text("Matériel"), it.yes("Perso"))
        }
        val byId = exercises.associateBy { it.id }

        val routines = read(SheetTab.ROUTINES).groupBy { it.long("ID routine") }.map { (id, rows) ->
            RoutineFull(
                Routine(id, rows.first().text("Routine")),
                rows.groupBy { it.int("Ordre") }.toSortedMap().values.mapIndexed { position, group ->
                    val first = group.first()
                    val exercise = first.exercise(byId)
                    RoutineExerciseFull(
                        RoutineExercise(0, id, exercise.id, position, first.int("Repos (s)"), first.textOrNull("Note").orEmpty()),
                        exercise,
                        group.sortedBy { it.int("Série") }.mapIndexed { i, r ->
                            RoutineSet(0, 0, i, r.type(), r.doubleOrNull("Poids (kg)"), r.longOrNull("Reps")?.toInt())
                        },
                    )
                },
            )
        }

        val sets = read(SheetTab.SETS).groupBy { it.long("ID séance") }
        val workouts = read(SheetTab.WORKOUTS).map { w ->
            val id = w.long("ID séance")
            WorkoutFull(
                Workout(id, w.text("Séance"), w.date("Début"), w.date("Fin"), w.textOrNull("Note").orEmpty(), w.longOrNull("ID routine")),
                sets[id].orEmpty().groupBy { it.int("Ordre") }.toSortedMap().values.mapIndexed { position, group ->
                    val first = group.first()
                    val exercise = first.exercise(byId)
                    WorkoutExerciseFull(
                        WorkoutExercise(0, id, exercise.id, position, first.int("Repos (s)"), first.textOrNull("Note").orEmpty()),
                        exercise,
                        group.sortedBy { it.int("Série") }.mapIndexed { i, r ->
                            WorkoutSet(
                                0, 0, i, r.doubleOrNull("Poids (kg)"), r.longOrNull("Reps")?.toInt(), done = true, type = r.type(), pr = r.yes("Record"),
                            )
                        },
                    )
                },
            )
        }
        return Snapshot(exercises, routines, workouts)
    }
}
