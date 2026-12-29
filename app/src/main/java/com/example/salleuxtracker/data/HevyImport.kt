package com.example.salleuxtracker.data

import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneId

class HevyFormatException(message: String) : Exception(message)

data class HevySet(val type: SetType, val weight: Double?, val reps: Int?, val seconds: Int?, val km: Double?)
data class HevyExercise(val title: String, val note: String, val sets: List<HevySet>, val superset: Int = 0)
data class HevyWorkout(val title: String, val note: String, val start: Long, val end: Long, val exercises: List<HevyExercise>)

/** Exercice de l'app associé à un exercice Hevy ; [target] sans id = à créer. [sure] faux = à vérifier par l'utilisateur. */
data class HevyMatch(val title: String, val sets: Int, val target: Exercise, val sure: Boolean)

data class ImportResult(val imported: Int, val skipped: Int, val corrected: Int = 0)

private val accents = Regex("\\p{Mn}+")
private fun String.plain() = Normalizer.normalize(this, Normalizer.Form.NFD).replace(accents, "").lowercase()

/** Champs entre guillemets, qui peuvent contenir séparateurs, guillemets doublés et retours à la ligne. */
internal fun parseCsv(text: String): List<List<String>> {
    val source = text.removePrefix("\uFEFF")
    val header = source.lineSequence().firstOrNull().orEmpty()
    val separator = listOf(',', ';', '\t').maxBy { c -> header.count { it == c } }
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var i = 0
    fun endField() { row += field.toString(); field.clear() }
    fun endRow() {
        endField()
        if (row.any { it.isNotBlank() }) rows += row
        row = mutableListOf()
    }
    while (i < source.length) {
        val c = source[i]
        when {
            quoted && c == '"' && source.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
            c == '"' -> quoted = !quoted
            quoted -> field.append(c)
            c == separator -> endField()
            c == '\n' -> endRow()
            c != '\r' -> field.append(c)
        }
        i++
    }
    endRow()
    return rows
}

private val months = listOf(
    listOf("jan"), listOf("fev", "feb"), listOf("mar"), listOf("avr", "apr"), listOf("mai", "may"), listOf("juin", "jun"),
    listOf("juil", "jul"), listOf("aou", "aug"), listOf("sep"), listOf("oct"), listOf("nov"), listOf("dec"),
)
private val dayFirst = Regex("""(\d{1,2})\s+([a-z]+)\.?,?\s+(\d{4})\D+(\d{1,2}):(\d{2})(?::\d{2})?\s*([ap]m)?""")
private val monthFirst = Regex("""([a-z]+)\.?\s+(\d{1,2}),?\s+(\d{4})\D+(\d{1,2}):(\d{2})(?::\d{2})?\s*([ap]m)?""")
private val iso = Regex("""(\d{4})-(\d{2})-(\d{2})[t ](\d{2}):(\d{2}).*""")

/** « 29 déc. 2026, 10:23 », « 29 Dec 2026, 10:23 », « Dec 29, 2026, 10:23 AM » ou « 2026-12-29 10:23:00 ». */
internal fun parseHevyDate(text: String): LocalDateTime? {
    val t = text.plain().replace('\u202F', ' ').replace('\u00A0', ' ').trim()
    fun date(year: String, month: Int, day: String, hour: String, minute: String, half: String): LocalDateTime? = try {
        val h = hour.toInt().let { if (half == "pm" && it < 12) it + 12 else if (half == "am" && it == 12) 0 else it }
        LocalDateTime.of(year.toInt(), month, day.toInt(), h, minute.toInt())
    } catch (_: DateTimeException) { null }
    fun month(name: String) = months.indexOfFirst { list -> list.any { name.startsWith(it) } } + 1
    iso.matchEntire(t)?.destructured?.let { (y, m, d, h, min) -> return date(y, m.toInt(), d, h, min, "") }
    dayFirst.matchEntire(t)?.destructured?.let { (d, m, y, h, min, half) -> return date(y, month(m), d, h, min, half) }
    monthFirst.matchEntire(t)?.destructured?.let { (m, d, y, h, min, half) -> return date(y, month(m), d, h, min, half) }
    return null
}

/** Lit l'export « workout_data.csv » de Hevy, une ligne par série. Une ligne illisible arrête tout : rien ne se perd en silence. */
fun parseHevy(text: String, zone: ZoneId): List<HevyWorkout> {
    val rows = parseCsv(text)
    val header = rows.firstOrNull().orEmpty().map { it.trim().lowercase() }
    if ("exercise_title" !in header || "start_time" !in header) {
        throw HevyFormatException("Ce fichier n'est pas un export de séances Hevy. Dans Hevy, choisis « Exporter les entraînements ».")
    }
    class Line(val number: Int, val cells: List<String>) {
        fun text(column: String) = cells.getOrNull(header.indexOf(column).takeIf { it >= 0 } ?: cells.size)?.trim().orEmpty()
        fun number(column: String): Double? = text(column).takeIf { it.isNotEmpty() }?.let {
            it.replace(',', '.').toDoubleOrNull() ?: throw HevyFormatException("Ligne $number : « $column » est illisible ($it).")
        }
        fun date(column: String) = parseHevyDate(text(column))?.atZone(zone)?.toInstant()?.toEpochMilli()
        val key = text("start_time") to text("title")
    }
    val lines = rows.drop(1).mapIndexed { i, cells -> Line(i + 2, cells) }
    return lines.groupBy { it.key }.values.map { group ->
        val first = group.first()
        val start = first.date("start_time") ?: throw HevyFormatException("Ligne ${first.number} : la date « ${first.text("start_time")} » est illisible.")
        // Un nouvel exercice commence quand le nom change ou que la numérotation des séries repart.
        val blocks = mutableListOf<MutableList<Line>>()
        group.filter { it.text("exercise_title").isNotEmpty() }.forEach { line ->
            val last = blocks.lastOrNull()?.last()
            val index = line.number("set_index")
            val restarts = index != null && last != null && index <= (last.number("set_index") ?: -1.0)
            if (last == null || last.text("exercise_title") != line.text("exercise_title") || restarts) blocks += mutableListOf(line) else blocks.last() += line
        }
        HevyWorkout(
            first.text("title").ifEmpty { "Séance Hevy" }, first.text("description"), start, (first.date("end_time") ?: start).coerceAtLeast(start),
            blocks.map { block ->
                HevyExercise(
                    block.first().text("exercise_title"), block.first().text("exercise_notes"),
                    block.map { line ->
                        val type = line.text("set_type").lowercase()
                        HevySet(
                            when {
                                "warm" in type -> SetType.WARMUP
                                "drop" in type -> SetType.DROP
                                "fail" in type -> SetType.FAILURE
                                else -> SetType.NORMAL
                            },
                            line.number("weight_kg") ?: line.number("weight_lbs")?.let { Math.round(it * 0.45359237 * 100) / 100.0 },
                            line.number("reps")?.toInt(), line.number("duration_seconds")?.toInt()?.takeIf { it > 0 },
                            (line.number("distance_km") ?: line.number("distance_miles")?.times(1.609344))?.takeIf { it > 0 },
                        )
                    },
                    // Hevy numérote à partir de 0 ; ici, 0 veut dire aucun.
                    block.first().number("superset_id")?.toInt()?.plus(1) ?: 0,
                )
            },
        )
    }.sortedBy { it.start }
}

private val ignored = setOf("de", "du", "des", "la", "le", "les", "l", "d", "a", "au", "aux", "en", "un", "une", "avec", "sur", "the", "with", "on", "to", "an")
private val synonyms = mapOf(
    "barbell" to "barre", "bar" to "barre", "dumbbell" to "haltere", "cable" to "poulie", "corde" to "rope", "bras" to "arm", "unilateral" to "single arm", "unilaterale" to "single arm", "jambe" to "leg", "one" to "single",
    "inclinee" to "incline", "declinee" to "decline", "inversee" to "inverse", "band" to "elastique", "banded" to "elastique", "bande" to "elastique",
    "weighted" to "leste", "assisted" to "assiste", "lestee" to "leste", "assistee" to "assiste",
    "flye" to "fly", "pullup" to "pull up", "chinup" to "chin up", "pushup" to "push up", "situp" to "sit up", "skullcrusher" to "skull crusher",
)
private val equipmentWords = mapOf(
    "barre" to "Barre", "haltere" to "Haltères", "kettlebell" to "Kettlebell", "poulie" to "Poulie", "elastique" to "Élastique", "machine" to "Machine", "smith" to "Machine",
)

/** Mots qui changent le mouvement : un titre qui en contient un ne va jamais vers un exercice qui l'ignore. */
private val decisive = setOf("incline", "decline", "single", "inverse", "reverse", "smith", "leste", "assiste", "spider")

private fun words(text: String): Set<String> = text.plain().split(Regex("[^a-z0-9]+")).asSequence().filter { it.isNotEmpty() && it !in ignored }
    .map { if (it.length > 3) it.removeSuffix("s") else it }.flatMap { (synonyms[it] ?: it).split(" ") }.toSet()

/** Autres noms courants dans Hevy, par slug du catalogue. */
private val hevyNames = mapOf(
    "incline-dumbbell-press" to listOf("Incline bench press (Dumbbell)", "Développé couché incliné (Haltères)"),
    "decline-dumbbell-press" to listOf("Decline bench press (Dumbbell)", "Développé couché décliné (Haltères)"),
    "incline-bench-press" to listOf("Développé couché incliné (Barre)", "Incline bench press"),
    "decline-bench-press" to listOf("Développé couché décliné (Barre)", "Decline bench press"),
    "single-arm-cable-row" to listOf("Single arm lat pulldown (Cable)", "Tirage vertical unilatéral (Poulie)", "Tirage vertical à un bras (Poulie)", "Tirage horizontal à un bras (Poulie)"),
    "incline-dumbbell-row" to listOf("Chest supported incline row (Dumbbell)"),
    "machine-hip-thrust" to listOf("Hip thrust (Machine)"),
    "bulgarian-split-squat" to listOf("Squat bulgare"),
    "skull-crusher" to listOf("Barre au front (Barre)", "Skullcrusher (Barbell)"),
    "dumbbell-skull-crusher" to listOf("Barre au front (Haltères)", "Skullcrusher (Dumbbell)"),
    "machine-preacher-curl" to listOf("Preacher curl (Machine)", "Curl au pupitre (Machine)", "Curl pupitre (Machine)"),
    "barbell-preacher-curl" to listOf("Preacher curl (Barbell)", "Curl au pupitre (Barre)", "Curl pupitre (Barre)"),
    "warm-up" to listOf("Warm up"),
    "t-bar-row" to listOf("T bar row"),
    "leg-extension" to listOf("Extension des jambes (Machine)"),
    "seated-leg-curl" to listOf("Curl jambes assis (Machine)", "Flexion des jambes assis (Machine)"),
    "lying-leg-curl" to listOf("Curl jambes allongé (Machine)", "Flexion des jambes allongé (Machine)"),
    "leg-press" to listOf("Presse à jambes (Machine)", "Leg press horizontal (Machine)"),
    "lat-pulldown" to listOf("Tirage poitrine (Poulie)", "Lat pulldown (Machine)"),
    "seated-row" to listOf("Seated cable row - V grip (Cable)", "Seated cable row - bar grip", "Rowing assis (Poulie)", "Tirage assis (Poulie)"),
    "seated-dumbbell-press" to listOf("Shoulder press (Dumbbell)", "Seated shoulder press (Dumbbell)", "Développé épaules assis (Haltères)"),
    "overhead-press" to listOf("Shoulder press (Barbell)", "Développé militaire debout (Barre)"),
    "machine-shoulder-press" to listOf("Seated shoulder press (Machine)", "Shoulder press (Machine)", "Développé épaules assis (Machine)"),
    "tricep-pushdown" to listOf("Triceps pushdown", "Extension des triceps (Poulie)"),
    "rope-tricep-pushdown" to listOf("Triceps rope pushdown", "Extension des triceps à la corde (Poulie)"),
    "pec-deck" to listOf("Butterfly (Pec Deck)", "Butterfly (Machine)", "Chest fly (Machine)", "Papillon (Pec deck)", "Écarté (Machine)"),
    "machine-chest-press" to listOf("Chest press (Machine)", "Développé couché (Machine)", "Développé pectoraux (Machine)"),
    "cable-fly" to listOf("Cable fly crossovers", "Chest fly (Cable)", "Écarté à la poulie vis-à-vis"),
    "dumbbell-fly" to listOf("Chest fly (Dumbbell)"),
    "one-arm-dumbbell-row" to listOf("Dumbbell row", "Rowing à un bras (Haltère)"),
    "barbell-row" to listOf("Bent over row (Barbell)", "Rowing buste penché (Barre)"),
    "machine-row" to listOf("Seated row (Machine)", "Iso-lateral row (Machine)", "Rowing assis (Machine)"),
    "bicep-curl" to listOf("Biceps curl (Dumbbell)", "Curl biceps (Haltères)"),
    "ez-bar-curl" to listOf("Biceps curl (Barbell)", "EZ bar biceps curl", "Curl biceps (Barre)"),
    "cable-curl" to listOf("Biceps curl (Cable)", "Curl biceps (Poulie)"),
    "incline-dumbbell-curl" to listOf("Seated incline curl (Dumbbell)", "Curl incliné assis (Haltères)"),
    "reverse-pec-deck" to listOf("Rear delt reverse fly (Machine)", "Oiseau (Machine)"),
    "cable-rear-delt-fly" to listOf("Rear delt reverse fly (Cable)"),
    "rear-delt-fly" to listOf("Rear delt reverse fly (Dumbbell)"),
    "straight-arm-pulldown" to listOf("Straight arm lat pulldown (Cable)"),
    "leg-press-calf-raise" to listOf("Calf press (Machine)"),
    "lateral-raise" to listOf("Élévation latérale (Haltères)"),
    "hip-abduction-machine" to listOf("Abduction des hanches (Machine)"),
    "hip-adduction-machine" to listOf("Adduction des hanches (Machine)"),
    "running" to listOf("Treadmill", "Tapis de course", "Course"),
    "rowing" to listOf("Rowing machine", "Rameur"),
    "cycling" to listOf("Stationary bike", "Vélo d'appartement"),
    "stair-climber" to listOf("Stair machine", "Escalier"),
)

/**
 * Associe chaque exercice Hevy au plus ressemblant de l'app, d'après les mots de son nom français, de son nom anglais
 * et de son matériel. Un exercice chronométré ne peut correspondre qu'à un exercice chronométré.
 */
fun matchHevy(workouts: List<HevyWorkout>, exercises: List<Exercise>): List<HevyMatch> {
    class Candidate(val exercise: Exercise) {
        val catalog = catalogByName[exercise.name]
        val equipment = equipmentWords.entries.find { it.value == exercise.equipment }?.key
        val names = listOfNotNull(exercise.name, catalog?.slug).map { words(it) - setOfNotNull(equipment) }
        val aliases = hevyNames[catalog?.slug].orEmpty().map(::words)
        fun score(title: Set<String>): Double {
            val stated = title.any { it in equipmentWords }
            val named = names.map { if (stated) it + setOfNotNull(equipment) else it } + aliases
            val best = named.maxOf { n -> if (n.isEmpty() || title.isEmpty()) 0.0 else 2.0 * n.count { it in title } / (n.size + title.size) }
            if (best > .99) return best
            val known = named.flatten().toSet()
            // Un crunch à la machine n'est pas un crunch au sol, un développé incliné n'est pas un développé couché.
            val other = title.any { it in decisive && it !in known } || (stated && title.none { equipmentWords[it] == exercise.equipment })
            return if (other) best * .5 else best
        }
    }
    val candidates = exercises.map(::Candidate)
    return workouts.flatMap { it.exercises }.groupBy { it.title }.map { (title, list) ->
        val sets = list.flatMap { it.sets }
        val timed = sets.none { (it.reps ?: 0) > 0 } && sets.any { it.seconds != null }
        val words = words(title)
        val best = candidates.filter { (it.exercise.effort != Effort.REPS) == timed }.map { it.exercise to it.score(words) }.maxByOrNull { it.second }
        val score = best?.second ?: 0.0
        val same = exercises.find { it.name.equals(title, ignoreCase = true) && (it.custom || (it.effort != Effort.REPS) == timed) }
        when {
            same != null -> HevyMatch(title, sets.size, same, true)
            score >= .6 -> HevyMatch(title, sets.size, best!!.first, score > .99)
            else -> HevyMatch(title, sets.size, newExercise(title, best?.first?.muscle?.takeIf { score >= .35 }), false)
        }
    }.sortedWith(compareBy({ it.sure }, { -it.sets }))
}

/** L'exercice Hevy tel quel, à créer dans l'app. */
fun newExercise(title: String, muscle: String?) = Exercise(
    name = title, muscle = muscle ?: "Autre", equipment = words(title).firstNotNullOfOrNull { equipmentWords[it] } ?: "Autre", custom = true,
)

/** Contenu d'un exercice importé : la durée va dans les séries d'un exercice chronométré, sinon dans la note, comme la distance. */
internal fun HevyExercise.toDraft(target: Exercise): Pair<String, List<SetDraft>> {
    val extra = sets.mapNotNull { s ->
        listOfNotNull(
            s.km?.let { "${formatWeight(it)} km" }, s.seconds?.takeIf { target.effort == Effort.REPS }?.let { formatClock(it.toLong()) },
        ).joinToString(" en ").ifEmpty { null }
    }
    val drafts = sets.map { s ->
        val count = when (target.effort) {
            Effort.REPS -> s.reps
            Effort.SEC, Effort.TIMER -> s.seconds ?: s.reps
            Effort.MIN -> s.seconds?.let { ((it + 30) / 60).coerceAtLeast(1) } ?: s.reps
        }
        SetDraft(s.type, s.weight, count)
    }
    return listOfNotNull(note.ifEmpty { null }, extra.joinToString(" · ").ifEmpty { null }).joinToString("\n") to drafts
}
