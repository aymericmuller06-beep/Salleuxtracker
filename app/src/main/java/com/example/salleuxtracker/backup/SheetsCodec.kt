package com.example.salleuxtracker.backup

import com.example.salleuxtracker.data.Exercise
import com.example.salleuxtracker.data.Gym
import com.example.salleuxtracker.data.PulleyScale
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

/**
 * Onglets du fichier : lisibles par un humain, et suffisants pour tout restaurer. Les [added] dernières colonnes
 * manquent dans les sauvegardes plus anciennes.
 */
enum class SheetTab(val id: Int, val title: String, val header: List<String>, val added: Int = 0) {
    SETS(
        101, "Séries",
        listOf("Date", "Séance", "Exercice", "Muscle", "Série", "Type", "Poids (kg)", "Reps", "Record", "Note", "Repos (s)", "Ordre", "ID séance", "ID exercice", "Coef. poulie"), 1,
    ),
    WORKOUTS(102, "Séances", listOf("Début", "Fin", "Séance", "Durée (min)", "Volume (kg)", "Séries", "Note", "ID séance", "ID routine", "Salle", "ID salle"), 2),
    ROUTINES(
        103, "Routines",
        listOf("Routine", "Exercice", "Série", "Type", "Poids (kg)", "Reps", "Repos (s)", "Note", "Ordre", "ID routine", "ID exercice"),
    ),
    EXERCISES(104, "Exercices", listOf("Exercice", "Muscle", "Matériel", "Perso", "ID exercice")),

    /** Une ligne par salle, puis une par exercice réglé à part. */
    GYMS(105, "Salles", listOf("Salle", "Exercice", "Coef. poulie", "ID salle", "ID exercice"), 5);

    val optional get() = added == header.size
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
                        w.workout.id, e.exercise.id, e.item.loadFactor,
                    )
                }
            }
        },
        SheetTab.WORKOUTS to s.workouts.map { w ->
            listOf(
                date(w.workout.startedAt), date(w.workout.finishedAt!!), w.workout.name, w.durationMs / 60_000, w.volume,
                w.doneSets.size, w.workout.note.ifEmpty { null }, w.workout.id, w.workout.routineId,
                s.gyms.find { it.id == w.workout.gymId }?.name, w.workout.gymId,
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
        SheetTab.GYMS to s.gyms.flatMap { g ->
            listOf(listOf(g.name, null, g.pulleyFactor, g.id, null)) + s.scales.filter { it.gymId == g.id }.map { p ->
                listOf(g.name, s.exercises.find { it.id == p.exerciseId }?.name, p.factor, g.id, p.exerciseId)
            }
        },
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
        fun factor() = (doubleOrNull("Coef. poulie") ?: 1.0).also { if (it <= 0) fail("Coef. poulie") }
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

        val (scaleRows, gymRows) = read(SheetTab.GYMS).partition { it.longOrNull("ID exercice") != null }
        val gyms = gymRows.map { Gym(it.long("ID salle"), it.text("Salle"), it.factor()) }
        val gymIds = gyms.map { it.id }.toSet()
        val scales = scaleRows.filter { it.long("ID salle") in gymIds }.map { PulleyScale(it.long("ID salle"), it.exercise(byId).id, it.factor()) }

        val sets = read(SheetTab.SETS).groupBy { it.long("ID séance") }
        val workouts = read(SheetTab.WORKOUTS).map { w ->
            val id = w.long("ID séance")
            WorkoutFull(
                Workout(id, w.text("Séance"), w.date("Début"), w.date("Fin"), w.textOrNull("Note").orEmpty(), w.longOrNull("ID routine"), w.longOrNull("ID salle")?.takeIf { it in gymIds }),
                sets[id].orEmpty().groupBy { it.int("Ordre") }.toSortedMap().values.mapIndexed { position, group ->
                    val first = group.first()
                    val exercise = first.exercise(byId)
                    WorkoutExerciseFull(
                        WorkoutExercise(0, id, exercise.id, position, first.int("Repos (s)"), first.textOrNull("Note").orEmpty(), first.factor()),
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
        return Snapshot(exercises, routines, workouts, gyms, scales)
    }
}
