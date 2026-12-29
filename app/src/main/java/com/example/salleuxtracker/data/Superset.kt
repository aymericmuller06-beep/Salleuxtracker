package com.example.salleuxtracker.data

/** Exercice d'une liste ordonnée. Ceux d'un même superset se suivent, partagent un numéro non nul et un seul repos. */
interface Linkable<T> {
    val superset: Int
    val restSeconds: Int
    fun linked(superset: Int, restSeconds: Int = this.restSeconds): T
}

/** Découpe la liste : un bloc par superset, un bloc par exercice seul. */
fun <T> List<T>.blocks(superset: (T) -> Int): List<List<T>> {
    val result = mutableListOf<MutableList<T>>()
    forEach { e ->
        val last = result.lastOrNull()
        if (last != null && superset(e) != 0 && superset(last.last()) == superset(e)) last += e else result += mutableListOf(e)
    }
    return result
}

private fun <T : Linkable<T>> List<T>.blockOf(index: Int) = blocks { it.superset }.let { blocks ->
    var end = 0
    blocks.indexOfFirst { end += it.size; index < end }
}

/** Met [other] en superset avec [index], juste après lui et avec son repos. */
fun <T : Linkable<T>> List<T>.link(index: Int, other: Int): List<T> {
    if (index !in indices || other !in indices || blockOf(index) == blockOf(other)) return this
    val block = blocks { it.superset }[blockOf(index)]
    val number = if (block.size > 1) block.first().superset else maxOf { it.superset } + 1
    val rest = this[index].restSeconds
    val added = this[other]
    return filterIndexed { i, _ -> i != other }.flatMap { e ->
        when {
            block.none { it === e } -> listOf(e)
            e === block.last() -> listOf(e.linked(number, rest), added.linked(number, rest))
            else -> listOf(e.linked(number, rest))
        }
    }
}

/** Défait le superset de [index]. */
fun <T : Linkable<T>> List<T>.unlink(index: Int): List<T> {
    val block = blocks { it.superset }.getOrNull(blockOf(index)) ?: return this
    return map { e -> if (block.any { it === e }) e.linked(0) else e }
}

/** Déplace d'un cran le bloc de [index], sans jamais couper un superset. */
fun <T : Linkable<T>> List<T>.moveBlock(index: Int, delta: Int): List<T> {
    val blocks = blocks { it.superset }.toMutableList()
    val from = blockOf(index)
    if (from < 0 || from + delta !in blocks.indices) return this
    blocks.add(from + delta, blocks.removeAt(from))
    return blocks.flatten()
}

/**
 * Repos à lancer une fois la série [set] validée. En superset, seulement quand tous les exercices ont fini ce tour :
 * un seul chrono, à la fin.
 */
fun restAfter(workout: WorkoutFull, set: Long): Int {
    val block = workout.blocks.find { b -> b.any { e -> e.sets.any { it.id == set } } } ?: return 0
    val item = block.first { e -> e.sets.any { it.id == set } }
    val round = item.sortedSets.indexOfFirst { it.id == set }
    return if (block.all { it.sortedSets.getOrNull(round)?.done != false }) item.item.restSeconds else 0
}

fun Exercise.newDraft() = if (effort == Effort.TIMER) ExerciseDraft(id, sets = listOf(SetDraft(reps = null))) else ExerciseDraft(id)

/** Même nombre de séries et même repos ; les kilos et la note étaient ceux de l'exercice [old]. */
fun ExerciseDraft.replacedBy(new: Exercise, old: Exercise) =
    if (new.effort == old.effort) copy(exerciseId = new.id, note = "", sets = sets.map { it.copy(weight = null) })
    else new.newDraft().copy(restSeconds = restSeconds, superset = if (new.effort == Effort.TIMER) 0 else superset)
